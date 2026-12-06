package com.coderGtm.yantra.commands

import com.coderGtm.yantra.data.db.AliasDao
import com.coderGtm.yantra.data.db.AliasEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

sealed class AliasMutationResult {
    data class Success(val alias: AliasEntity) : AliasMutationResult()
    data class Error(val message: String) : AliasMutationResult()
}

/**
 * Manages user command aliases with single-pass loop-safe expansion and
 * built-in command-name clash rejection.
 */
class AliasManager(
    private val aliasDao: AliasDao,
) {
    private val cache = ConcurrentHashMap<String, AliasEntity>()

    @Volatile
    private var loaded = false

    suspend fun loadIfNeeded() {
        if (loaded) return
        withContext(Dispatchers.IO) {
            val all = aliasDao.getAll()
            cache.clear()
            all.forEach { entity ->
                cache[entity.aliasName.lowercase(Locale.ROOT)] = entity
            }
            loaded = true
        }
    }

    suspend fun reload() {
        loaded = false
        loadIfNeeded()
    }

    fun getAllCached(): List<AliasEntity> =
        cache.values.sortedBy { it.aliasName.lowercase(Locale.ROOT) }

    fun expand(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return trimmed

        val firstTokenEnd = trimmed.indexOfFirst { it.isWhitespace() }
        val firstToken = if (firstTokenEnd < 0) trimmed else trimmed.substring(0, firstTokenEnd)
        val remainder = if (firstTokenEnd < 0) "" else trimmed.substring(firstTokenEnd).trimStart()

        val entry = cache[firstToken.lowercase(Locale.ROOT)] ?: return trimmed
        val expansion = entry.commandExpansion.trim()
        if (expansion.isEmpty()) return trimmed

        // Single-pass expansion prevents self-referencing or cyclic alias infinite loops.
        return if (remainder.isEmpty()) expansion else "$expansion $remainder"
    }

    suspend fun setAlias(
        rawName: String,
        rawExpansion: String,
        builtInCommands: Set<String>,
    ): AliasMutationResult {
        loadIfNeeded()
        val name = rawName.trim()
        val expansion = rawExpansion.trim()

        if (name.isEmpty() || name.any { it.isWhitespace() }) {
            return AliasMutationResult.Error("Alias name must be a single non-empty token.")
        }
        if (expansion.isEmpty()) {
            return AliasMutationResult.Error("Alias command expansion cannot be empty.")
        }

        val normalized = name.lowercase(Locale.ROOT)
        if (normalized in builtInCommands) {
            return AliasMutationResult.Error("Alias name cannot be an existing command name.")
        }

        val now = System.currentTimeMillis()
        val existing = cache[normalized]
        val entity = AliasEntity(
            aliasName = name,
            commandExpansion = expansion,
            isDefault = existing?.isDefault ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )

        withContext(Dispatchers.IO) {
            aliasDao.upsert(entity)
        }
        cache[normalized] = entity
        return AliasMutationResult.Success(entity)
    }

    suspend fun removeAlias(rawName: String): Boolean {
        loadIfNeeded()
        val normalized = rawName.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        val removedFromCache = cache.remove(normalized) != null
        val removedFromDb = withContext(Dispatchers.IO) {
            aliasDao.deleteByName(rawName.trim()) > 0
        }
        return removedFromCache || removedFromDb
    }

    suspend fun sanitizeBuiltInClashes(builtInCommands: Set<String>): List<String> {
        loadIfNeeded()
        val clashes = cache.keys.filter { it in builtInCommands }
        if (clashes.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                clashes.forEach { aliasDao.deleteByName(it) }
            }
            clashes.forEach { cache.remove(it) }
        }
        return clashes
    }
}
