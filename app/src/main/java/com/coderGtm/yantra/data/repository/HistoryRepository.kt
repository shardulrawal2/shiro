package com.coderGtm.yantra.data.repository

import com.coderGtm.yantra.data.db.CommandHistoryDao
import com.coderGtm.yantra.data.db.CommandHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manages the 500-entry command history ring buffer and up/down cursor traversal.
 */
class HistoryRepository(
    private val dao: CommandHistoryDao,
    private val maxEntries: Int = MAX_HISTORY_SIZE,
) {
    private val entries = mutableListOf<String>()
    private var cursor: Int = -1
    private var loaded = false

    val currentCursor: Int
        get() = cursor

    suspend fun loadIfNeeded() {
        if (loaded) return
        withContext(Dispatchers.IO) {
            val recent = dao.getRecent(maxEntries)
            synchronized(entries) {
                if (!loaded) {
                    entries.clear()
                    entries.addAll(recent.map { it.rawCommand })
                    loaded = true
                }
            }
        }
    }

    suspend fun recordCommand(
        rawCommand: String,
        exitStatus: Int = 0,
        executedAtMs: Long = System.currentTimeMillis(),
    ) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return

        synchronized(entries) {
            entries.add(0, trimmed)
            while (entries.size > maxEntries) {
                entries.removeAt(entries.lastIndex)
            }
            cursor = -1
            loaded = true
        }

        withContext(Dispatchers.IO) {
            dao.insertAndPrune(
                CommandHistoryEntity(
                    rawCommand = trimmed,
                    executedAt = executedAtMs,
                    exitStatus = exitStatus,
                ),
                maxEntries = maxEntries,
            )
        }
    }

    suspend fun getAllRecent(): List<String> {
        loadIfNeeded()
        return synchronized(entries) { entries.toList() }
    }

    /**
     * Moves cursor toward older history (▲). Returns the command at the new cursor,
     * or null when history is empty.
     */
    fun stepUp(): String? {
        synchronized(entries) {
            if (entries.isEmpty()) return null
            if (cursor < entries.lastIndex) {
                cursor++
            }
            return entries[cursor]
        }
    }

    /**
     * Moves cursor toward newer history (▼). Returns "" when cursor returns to -1.
     */
    fun stepDown(): String {
        synchronized(entries) {
            if (cursor <= 0) {
                cursor = -1
                return ""
            }
            cursor--
            return entries[cursor]
        }
    }

    fun resetCursor() {
        synchronized(entries) {
            cursor = -1
        }
    }

    suspend fun clearHistory() {
        synchronized(entries) {
            entries.clear()
            cursor = -1
            loaded = true
        }
        withContext(Dispatchers.IO) {
            dao.clearAll()
        }
    }

    companion object {
        const val MAX_HISTORY_SIZE = 500
    }
}
