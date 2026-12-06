package com.coderGtm.yantra.terminal

import java.util.concurrent.atomic.AtomicLong

object ConsoleOutputMode {
    const val COMMAND_ECHO = 1
    const val SUGGESTION = 2
    const val PROMPT_ACCENT = 3
    const val STDOUT = 4
    const val ERROR = 5
    const val SUCCESS = 6
    const val WARNING = 7
}

enum class ConsoleLineType {
    TEXT,
    SHIRO_BANNER,
}

data class ConsoleLine(
    val id: Long,
    val text: String,
    val mode: Int,
    val isItalic: Boolean = false,
    val isMarkdown: Boolean = false,
    val type: ConsoleLineType = ConsoleLineType.TEXT,
    val secondaryText: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Thread-safe bounded ring buffer holding at most [maxRows] console lines (500 by default).
 */
class ConsoleBuffer(
    private val maxRows: Int = MAX_CONSOLE_ROWS,
) {
    private val idGenerator = AtomicLong(1L)
    private val lines = ArrayDeque<ConsoleLine>(maxRows)

    @Synchronized
    fun append(
        text: String,
        mode: Int = ConsoleOutputMode.STDOUT,
        isItalic: Boolean = false,
        isMarkdown: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
    ): List<ConsoleLine> {
        appendInternal(text, mode, isItalic, isMarkdown, timestampMs)
        return lines.toList()
    }

    @Synchronized
    fun appendBanner(
        title: String,
        subtitle: String,
    ): List<ConsoleLine> {
        val banner = ConsoleLine(
            id = idGenerator.getAndIncrement(),
            text = title,
            mode = ConsoleOutputMode.PROMPT_ACCENT,
            type = ConsoleLineType.SHIRO_BANNER,
            secondaryText = subtitle,
        )
        if (lines.size >= maxRows) {
            lines.removeFirst()
        }
        lines.addLast(banner)
        return lines.toList()
    }

    @Synchronized
    fun appendReturningId(
        text: String,
        mode: Int = ConsoleOutputMode.STDOUT,
        isItalic: Boolean = false,
        isMarkdown: Boolean = false,
        timestampMs: Long = System.currentTimeMillis(),
    ): Pair<Long, List<ConsoleLine>> {
        val inserted = appendInternal(text, mode, isItalic, isMarkdown, timestampMs)
        return inserted.id to lines.toList()
    }

    @Synchronized
    fun updateLineText(id: Long, newText: String): List<ConsoleLine> {
        val idx = lines.indexOfFirst { it.id == id }
        if (idx >= 0) {
            lines[idx] = lines[idx].copy(text = newText)
        }
        return lines.toList()
    }

    @Synchronized
    fun replaceLine(
        id: Long,
        replacements: List<ConsoleLine>,
    ): List<ConsoleLine> {
        val idx = lines.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val before = lines.subList(0, idx).toList()
            val after = lines.subList(idx + 1, lines.size).toList()
            lines.clear()
            before.forEach { lines.addLast(it) }
            replacements.forEach { rep ->
                val assigned = rep.copy(
                    id = idGenerator.getAndIncrement(),
                    mode = rep.mode.coerceIn(ConsoleOutputMode.COMMAND_ECHO, ConsoleOutputMode.WARNING),
                )
                lines.addLast(assigned)
            }
            after.forEach { lines.addLast(it) }
            while (lines.size > maxRows) {
                lines.removeFirst()
            }
        } else {
            replacements.forEach { rep ->
                appendInternal(rep.text, rep.mode, rep.isItalic, rep.isMarkdown, rep.timestampMs)
            }
        }
        return lines.toList()
    }

    @Synchronized
    fun removeLine(id: Long): List<ConsoleLine> {
        val idx = lines.indexOfFirst { it.id == id }
        if (idx >= 0) {
            lines.removeAt(idx)
        }
        return lines.toList()
    }

    private fun appendInternal(
        text: String,
        mode: Int,
        isItalic: Boolean,
        isMarkdown: Boolean,
        timestampMs: Long,
    ): ConsoleLine {
        val line = ConsoleLine(
            id = idGenerator.getAndIncrement(),
            text = text,
            mode = mode.coerceIn(ConsoleOutputMode.COMMAND_ECHO, ConsoleOutputMode.WARNING),
            isItalic = isItalic,
            isMarkdown = isMarkdown,
            timestampMs = timestampMs,
        )
        if (lines.size >= maxRows) {
            lines.removeFirst()
        }
        lines.addLast(line)
        return line
    }

    @Synchronized
    fun clear(): List<ConsoleLine> {
        lines.clear()
        return emptyList()
    }

    @Synchronized
    fun snapshot(): List<ConsoleLine> = lines.toList()

    @Synchronized
    fun size(): Int = lines.size

    companion object {
        const val MAX_CONSOLE_ROWS = 500
    }
}
