package com.coderGtm.yantra.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.coderGtm.yantra.data.db.AppEntity
import com.coderGtm.yantra.prefs.YantraPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Indexes launchable apps across Personal, Work Profile, and Android 15+ Private Space profiles,
 * handles Chrome pinned PWA shortcuts, and reacts to package install/removal events.
 */
class PackageIndexManager(
    private val context: Context,
    private val appRepository: AppRepository,
    private val prefs: YantraPrefs,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
    private val userManager = appContext.getSystemService(Context.USER_SERVICE) as? UserManager

    private val _packageEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val packageEvents: SharedFlow<String> = _packageEvents.asSharedFlow()

    @Volatile
    private var registered = false

    private val launcherCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            val serial = userManager?.getSerialNumberForUser(user) ?: 0L
            _packageEvents.tryEmit("Package removed: $packageName")
            scope.launch {
                appRepository.removePackage(packageName, serial, prefs.appSortMode)
            }
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            refreshIndexAsync()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            refreshIndexAsync()
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            refreshIndexAsync()
        }

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            refreshIndexAsync()
        }

        override fun onShortcutsChanged(
            packageName: String,
            shortcuts: MutableList<ShortcutInfo>,
            user: UserHandle,
        ) {
            refreshIndexAsync()
        }
    }

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_USER_UNLOCKED -> refreshIndexAsync()
            }
        }
    }

    fun registerCallbacks() {
        if (registered) return
        registered = true
        try {
            launcherApps?.registerCallback(launcherCallback)
        } catch (_: SecurityException) {
            // Ignore if restricted on non-standard environments.
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MY_PACKAGE_REPLACED)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        ContextCompat.registerReceiver(
            appContext,
            systemEventReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun unregisterCallbacks() {
        if (!registered) return
        registered = false
        try {
            launcherApps?.unregisterCallback(launcherCallback)
        } catch (_: Exception) {
            // Ignore cleanup errors.
        }
        try {
            appContext.unregisterReceiver(systemEventReceiver)
        } catch (_: Exception) {
            // Ignore if not registered.
        }
    }

    fun refreshIndexAsync() {
        scope.launch {
            refreshIndex()
        }
    }

    suspend fun refreshIndex() {
        appRepository.loadFromDb(prefs.appSortMode)
        val discovered = queryAllLaunchableEntries()
        if (discovered.isNotEmpty()) {
            appRepository.syncDiscoveredApps(discovered, prefs.appSortMode)
        }
    }

    fun queryAllLaunchableEntries(): List<AppEntity> {
        val la = launcherApps ?: return emptyList()
        val um = userManager ?: return emptyList()
        val myUser = Process.myUserHandle()
        val mySerial = um.getSerialNumberForUser(myUser)
        val seenProfileSerials = HashSet<Long>()
        val deduped = LinkedHashMap<String, AppEntity>()

        val profiles = try {
            um.userProfiles
        } catch (_: SecurityException) {
            listOf(myUser)
        }

        for (userHandle in profiles) {
            val profileSerial = um.getSerialNumberForUser(userHandle)
            if (!seenProfileSerials.add(profileSerial)) {
                continue
            }
            if (isProfileLocked(um, userHandle)) {
                continue
            }

            val isPrimaryUser = userHandle == myUser || profileSerial == mySerial
            val isPrivate = !isPrimaryUser && isPrivateSpaceProfile(la, userHandle)
            val isClone = !isPrimaryUser && !isPrivate && isCloneUserProfile(la, um, userHandle, profileSerial)
            val isWork = !isPrimaryUser && !isPrivate && !isClone

            val activities = try {
                la.getActivityList(null, userHandle)
            } catch (_: SecurityException) {
                emptyList()
            }

            for (info in activities) {
                val component = info.componentName
                if (component.packageName == appContext.packageName) continue
                val label = info.label?.toString()?.trim().orEmpty().ifEmpty { component.packageName }
                val category = AppCategoryMapper.mapCategory(info.applicationInfo)
                val entity = AppEntity(
                    packageName = component.packageName,
                    activityName = component.className,
                    appLabel = label,
                    normalizedLabel = AppBlock.normalizeLabel(label),
                    categoryLabel = category,
                    profileSerial = profileSerial,
                    isWorkProfile = isWork,
                    isPrivateSpace = isPrivate,
                    isCloneProfile = isClone,
                    isPinnedShortcut = false,
                    shortcutId = "",
                )
                val dedupKey = "${entity.packageName}|${entity.activityName}|${entity.profileSerial}|${entity.shortcutId}"
                deduped.putIfAbsent(dedupKey, entity)
            }

            // Query pinned shortcuts (including Chrome PWAs) when launcher holds permission
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                val shortcuts = try {
                    val query = LauncherApps.ShortcutQuery()
                        .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                    la.getShortcuts(query, userHandle).orEmpty()
                } catch (_: SecurityException) {
                    emptyList()
                } catch (_: UnsupportedOperationException) {
                    emptyList()
                }

                for (shortcut in shortcuts) {
                    val label = (shortcut.shortLabel ?: shortcut.longLabel)?.toString()?.trim().orEmpty()
                    val cleanShortcutId = shortcut.id.orEmpty()
                    if (label.isEmpty() || cleanShortcutId.isEmpty()) continue
                    val activityClass = shortcut.activity?.className ?: ""
                    val entity = AppEntity(
                        packageName = shortcut.`package`,
                        activityName = activityClass,
                        appLabel = label,
                        normalizedLabel = AppBlock.normalizeLabel(label),
                        categoryLabel = "Other",
                        profileSerial = profileSerial,
                        isWorkProfile = isWork,
                        isPrivateSpace = isPrivate,
                        isCloneProfile = isClone,
                        isPinnedShortcut = true,
                        shortcutId = cleanShortcutId,
                    )
                    val dedupKey = "${entity.packageName}|${entity.activityName}|${entity.profileSerial}|${entity.shortcutId}"
                    deduped.putIfAbsent(dedupKey, entity)
                }
            }
        }

        return deduped.values.toList()
    }

    suspend fun handleConfirmPinShortcut(intent: Intent): AppBlock? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        if (intent.action != LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT) return null
        val la = launcherApps ?: return null
        val um = userManager ?: return null

        val request = la.getPinItemRequest(intent) ?: return null
        if (!request.isValid || request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
            return null
        }

        val shortcut = request.shortcutInfo ?: return null
        if (!request.accept()) return null

        val userHandle = shortcut.userHandle
        val profileSerial = um.getSerialNumberForUser(userHandle)
        val isPrimaryUser = userHandle == Process.myUserHandle() ||
            profileSerial == um.getSerialNumberForUser(Process.myUserHandle())
        val isPrivate = !isPrimaryUser && isPrivateSpaceProfile(la, userHandle)
        val isClone = !isPrimaryUser && !isPrivate && isCloneUserProfile(la, um, userHandle, profileSerial)
        val isWork = !isPrimaryUser && !isPrivate && !isClone
        val rawLabel = (shortcut.shortLabel ?: shortcut.longLabel)?.toString()?.trim().orEmpty()
            .ifEmpty { shortcut.`package` }

        val entity = AppEntity(
            packageName = shortcut.`package`,
            activityName = shortcut.activity?.className ?: "",
            appLabel = rawLabel,
            normalizedLabel = AppBlock.normalizeLabel(rawLabel),
            categoryLabel = "Other",
            profileSerial = profileSerial,
            isWorkProfile = isWork,
            isPrivateSpace = isPrivate,
            isCloneProfile = isClone,
            isPinnedShortcut = true,
            shortcutId = shortcut.id.orEmpty(),
        )

        val saved = appRepository.upsertPinnedShortcut(entity, prefs.appSortMode)
        _packageEvents.tryEmit("Pinned shortcut added: $rawLabel")
        return saved
    }

    fun resolveUserHandle(profileSerial: Long): UserHandle {
        val um = userManager ?: return Process.myUserHandle()
        return um.userProfiles.firstOrNull {
            um.getSerialNumberForUser(it) == profileSerial
        } ?: Process.myUserHandle()
    }

    private fun isProfileLocked(um: UserManager, userHandle: UserHandle): Boolean {
        return try {
            um.isQuietModeEnabled(userHandle)
        } catch (_: SecurityException) {
            false
        }
    }

    private fun isPrivateSpaceProfile(la: LauncherApps, userHandle: UserHandle): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return try {
                la.getLauncherUserInfo(userHandle)?.userType == "android.os.usertype.profile.PRIVATE"
            } catch (_: SecurityException) {
                false
            }
        }
        return false
    }

    private fun isCloneUserProfile(
        la: LauncherApps,
        um: UserManager,
        userHandle: UserHandle,
        profileSerial: Long,
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val type = try {
                la.getLauncherUserInfo(userHandle)?.userType
            } catch (_: SecurityException) {
                null
            }
            if (type == "android.os.usertype.profile.CLONE") return true
        }
        val isManaged = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { um.isManagedProfile }.getOrDefault(false)
        } else {
            false
        }
        return profileSerial == 999L || (!isManaged && userHandle.hashCode() == 999)
    }
}
