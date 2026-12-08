package com.coderGtm.yantra.commands

import com.coderGtm.yantra.data.repository.HistoryRepository
import com.coderGtm.yantra.prefs.YantraPrefs
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Central command router enforcing:
 * - 150 ms duplicate-submit idempotency guard
 * - Sleep-mode commandQueue interception
 * - Single-pass alias expansion
 * - Stealth secret-command routing (never exposed to help/list/suggestions/typo matcher)
 * - Damerau-Levenshtein "Did You Mean?" typo suggestions on unknown commands
 * - Command history + monotonic command counter updates
 */
class CommandDispatcher(
    private val prefs: YantraPrefs,
    private val historyRepository: HistoryRepository,
    private val aliasManager: AliasManager,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val handlers = ConcurrentHashMap<String, CommandHandler>()
    private val secretHandlers = ConcurrentHashMap<String, CommandHandler>()
    private val sleepQueue = ArrayDeque<String>()

    @Volatile
    var isSleeping: Boolean = false
        private set

    private var lastCmdHash: Int = 0
    private var lastExecEpochMs: Long = 0L

    fun register(handler: CommandHandler) {
        handlers[handler.name.lowercase(Locale.ROOT)] = handler
    }

    fun registerAll(list: Iterable<CommandHandler>) {
        list.forEach(::register)
    }

    fun registerSecrets(list: Iterable<CommandHandler>) {
        list.forEach { secretHandlers[it.name.lowercase(Locale.ROOT)] = it }
    }

    fun registeredCommandNames(): Set<String> = handlers.keys.toSet()

    fun registeredSecretNames(): Set<String> = secretHandlers.keys.toSet()

    fun registeredHandlers(): List<CommandHandler> =
        handlers.values.sortedBy { it.name }

    fun findHandler(name: String): CommandHandler? =
        handlers[name.lowercase(Locale.ROOT)]

    fun enterSleepMode() {
        isSleeping = true
    }

    fun exitSleepModeAndDrain(): List<String> {
        isSleeping = false
        synchronized(sleepQueue) {
            val drained = sleepQueue.toList()
            sleepQueue.clear()
            return drained
        }
    }

    fun peekSleepQueueSize(): Int = synchronized(sleepQueue) { sleepQueue.size }

    suspend fun dispatch(
        rawCommand: String,
        ctx: CommandContext,
        bypassDedupe: Boolean = false,
        bypassSleepQueue: Boolean = false,
        onAcceptedForExecution: ((ParsedCommandAST) -> Unit)? = null,
    ): CommandOutcome? {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return null

        val now = clockMs()
        val hash = trimmed.hashCode()
        if (!bypassDedupe && hash == lastCmdHash && (now - lastExecEpochMs) < DEDUPE_WINDOW_MS) {
            return null
        }
        lastCmdHash = hash
        lastExecEpochMs = now

        if (isSleeping && !bypassSleepQueue) {
            synchronized(sleepQueue) {
                sleepQueue.addLast(trimmed)
            }
            return CommandOutcome.warning("Shiro is sleeping. Queued command: $trimmed")
        }

        aliasManager.loadIfNeeded()
        val expanded = aliasManager.expand(trimmed)
        val ast = CommandParser.parse(trimmed, expanded)

        onAcceptedForExecution?.invoke(ast)

        prefs.incrementNumOfCommandsEntered()
        val handler = handlers[ast.primaryToken] ?: secretHandlers[ast.primaryToken]
        val outcome = if (handler == null) {
            val aliasNames = aliasManager.getAllCached().map { it.aliasName }
            val suggestions = CommandTypoMatcher.suggestCommands(
                unknownToken = ast.primaryToken,
                builtInCommands = registeredCommandNames(),
                aliases = aliasNames,
                maxSuggestions = 3,
            )
            val lines = mutableListOf(
                CommandOutputLine("Unknown command: '${ast.primaryToken}'", ConsoleOutputMode.ERROR),
            )
            if (suggestions.isNotEmpty()) {
                lines.add(
                    CommandOutputLine(
                        "Maybe you meant: ${suggestions.joinToString(", ")}",
                        ConsoleOutputMode.WARNING,
                    ),
                )
                withContext(Dispatchers.Main.immediate) {
                    ctx.host.showTypoSuggestionChips(suggestions, ast.rawArgRemainder)
                }
            }
            CommandOutcome(1, lines)
        } else {
            try {
                handler.execute(ctx, ast)
            } catch (e: Exception) {
                CommandOutcome.error(e.message ?: "Command '${ast.primaryToken}' failed.")
            }
        }

        if (!secretHandlers.containsKey(ast.primaryToken) && !isSensitiveHistoryCommand(ast.primaryToken)) {
            historyRepository.recordCommand(trimmed, exitStatus = outcome.exitCode, executedAtMs = now)
        }
        return outcome
    }

    private fun isSensitiveHistoryCommand(primaryToken: String): Boolean =
        primaryToken in SENSITIVE_HISTORY_BLACKLIST

    companion object {
        const val DEDUPE_WINDOW_MS = 150L
        private val SENSITIVE_HISTORY_BLACKLIST = setOf(
            "gupt", "pwgen", "hash", "secscan", "duress", "scrub", "shield", "::?~",
        )
    }
}

/**
 * Provides Shiro-themed animated loading messages for suspending/fetching commands.
 */
object ShiroLoadingIndicator {
    const val FRAME_INTERVAL_MS = 280L

    fun loadingBaseFor(ast: ParsedCommandAST): String? {
        return when (ast.primaryToken) {
            "weather" -> "\uD83D\uDC3E Shiro is sniffing the skies"
            "speedtest" -> "\uD83D\uDC3E Shiro is sprinting across the network"
            "dict", "translate" -> "\uD83D\uDC3E Shiro is digging through the dictionary"
            "location" -> "\uD83D\uDC3E Shiro is tracking your scent"
            "ai" -> "\uD83D\uDC3E Shiro is thinking"
            "quote", "bored", "screentime", "run", "backup" -> "\uD83D\uDC3E Shiro is fetching"
            "bg" -> if (ast.positionalArgs.firstOrNull()?.equals("random", ignoreCase = true) == true) {
                "\uD83D\uDC3E Shiro is fetching"
            } else {
                null
            }
            else -> null
        }
    }

    fun formatFrame(baseMessage: String, step: Int, staticMode: Boolean): String {
        if (staticMode) return "$baseMessage..."
        val dots = when (step % 3) {
            0 -> "."
            1 -> ".."
            else -> "..."
        }
        return "$baseMessage$dots"
    }
}
