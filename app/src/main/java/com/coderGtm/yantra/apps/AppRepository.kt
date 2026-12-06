package com.coderGtm.yantra.apps

import com.coderGtm.yantra.data.db.AppDao
import com.coderGtm.yantra.data.db.AppEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Manages the in-memory launchable app index with 0 ms optimistic recency promotion
 * and asynchronous Room persistence.
 */
class AppRepository(
    private val appDao: AppDao,
    private val ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _appsFlow = MutableStateFlow<List<AppBlock>>(emptyList())
    val appsFlow: StateFlow<List<AppBlock>> = _appsFlow.asStateFlow()

    suspend fun loadFromDb(sortMode: Int) {
        val entities = withContext(Dispatchers.IO) {
            if (sortMode == SORT_RECENCY) {
                appDao.getVisibleAppsRecency()
            } else {
                appDao.getVisibleAppsAlpha()
            }
        }
        _appsFlow.value = sortApps(entities.map(AppBlock::fromEntity), sortMode)
    }

    suspend fun syncDiscoveredApps(discovered: List<AppEntity>, sortMode: Int) {
        val mergedVisible = withContext(Dispatchers.IO) {
            val existingAll = appDao.getAllApps()
            val existingByKey = LinkedHashMap<String, AppEntity>(existingAll.size)
            val duplicateExistingIds = mutableListOf<Long>()
            for (row in existingAll) {
                val key = "${row.packageName}|${row.activityName}|${row.profileSerial}|${row.shortcutId}"
                if (existingByKey.containsKey(key)) {
                    duplicateExistingIds.add(row.id)
                } else {
                    existingByKey[key] = row
                }
            }

            val dedupedFresh = LinkedHashMap<String, AppEntity>(discovered.size)
            for (fresh in discovered) {
                val key = "${fresh.packageName}|${fresh.activityName}|${fresh.profileSerial}|${fresh.shortcutId}"
                dedupedFresh.putIfAbsent(key, fresh)
            }

            val seenKeys = HashSet<String>(dedupedFresh.size)
            val toInsert = mutableListOf<AppEntity>()
            val toUpdate = mutableListOf<AppEntity>()

            for ((key, fresh) in dedupedFresh) {
                seenKeys.add(key)
                val existing = existingByKey[key]
                if (existing == null) {
                    toInsert.add(fresh)
                } else {
                    val updated = fresh.copy(
                        id = existing.id,
                        launchCount = existing.launchCount,
                        lastLaunchedAt = existing.lastLaunchedAt,
                        isHidden = existing.isHidden,
                    )
                    if (updated != existing) {
                        toUpdate.add(updated)
                    }
                }
            }

            val staleIds = existingByKey
                .filter { (key, entity) -> !entity.isPinnedShortcut && key !in seenKeys }
                .values
                .map { it.id } + duplicateExistingIds

            if (staleIds.isNotEmpty()) {
                appDao.deleteByIds(staleIds)
            }
            if (toInsert.isNotEmpty()) {
                appDao.insertAll(toInsert)
            }
            toUpdate.forEach { appDao.update(it) }

            if (sortMode == SORT_RECENCY) {
                appDao.getVisibleAppsRecency()
            } else {
                appDao.getVisibleAppsAlpha()
            }
        }

        _appsFlow.value = sortApps(mergedVisible.map(AppBlock::fromEntity), sortMode)
    }

    suspend fun upsertPinnedShortcut(shortcutEntity: AppEntity, sortMode: Int): AppBlock {
        val persisted = withContext(Dispatchers.IO) {
            val existing = appDao.getByPackage(shortcutEntity.packageName).firstOrNull {
                it.isPinnedShortcut &&
                    it.shortcutId == shortcutEntity.shortcutId &&
                    it.profileSerial == shortcutEntity.profileSerial
            }
            val merged = if (existing != null) {
                shortcutEntity.copy(
                    id = existing.id,
                    launchCount = existing.launchCount,
                    lastLaunchedAt = existing.lastLaunchedAt,
                    isHidden = existing.isHidden,
                )
            } else {
                shortcutEntity
            }
            val rowId = appDao.upsert(merged)
            val finalId = if (merged.id > 0L) merged.id else rowId
            AppBlock.fromEntity(merged.copy(id = finalId))
        }

        val current = _appsFlow.value.toMutableList()
        val existingIndex = current.indexOfFirst { it.uniqueKey() == persisted.uniqueKey() }
        if (existingIndex >= 0) {
            current[existingIndex] = persisted
        } else if (!persisted.isHidden) {
            current.add(persisted)
        }
        _appsFlow.value = sortApps(current, sortMode)
        return persisted
    }

    suspend fun removePackage(packageName: String, profileSerial: Long, sortMode: Int) {
        withContext(Dispatchers.IO) {
            appDao.deleteByPackageAndProfile(packageName, profileSerial)
        }
        val filtered = _appsFlow.value.filterNot {
            it.packageName == packageName && it.profileSerial == profileSerial
        }
        _appsFlow.value = sortApps(filtered, sortMode)
    }

    fun setAppsForTest(apps: List<AppBlock>, sortMode: Int) {
        _appsFlow.value = sortApps(apps, sortMode)
    }

    /**
     * Promotes target to index 0 optimistically when sortMode == SORT_RECENCY,
     * then persists launch count and timestamp asynchronously on Dispatchers.IO.
     */
    fun recordLaunchOptimistic(
        target: AppBlock,
        sortMode: Int,
        launchedAtMs: Long = System.currentTimeMillis(),
    ) {
        val current = _appsFlow.value
        val updatedItem = target.copy(
            launchCount = target.launchCount + 1,
            lastLaunchedAt = launchedAtMs,
        )

        val nextList = if (sortMode == SORT_RECENCY) {
            buildList(current.size) {
                add(updatedItem)
                current.forEach { existing ->
                    if (existing.uniqueKey() != target.uniqueKey()) {
                        add(existing)
                    }
                }
            }
        } else {
            current.map { existing ->
                if (existing.uniqueKey() == target.uniqueKey()) updatedItem else existing
            }
        }
        _appsFlow.value = nextList

        if (target.id > 0L) {
            ioScope.launch {
                appDao.recordLaunch(target.id, launchedAtMs)
            }
        }
    }

    fun sortApps(apps: List<AppBlock>, sortMode: Int): List<AppBlock> {
        val visible = apps.filterNot { it.isHidden }
        return if (sortMode == SORT_RECENCY) {
            visible.sortedWith(
                compareByDescending<AppBlock> { it.lastLaunchedAt }
                    .thenBy { it.normalizedLabel }
                    .thenBy { it.packageName },
            )
        } else {
            visible.sortedWith(
                compareBy<AppBlock> { it.normalizedLabel }
                    .thenBy { it.packageName },
            )
        }
    }

    companion object {
        const val SORT_ALPHABETICAL = 0
        const val SORT_RECENCY = 1
    }
}
