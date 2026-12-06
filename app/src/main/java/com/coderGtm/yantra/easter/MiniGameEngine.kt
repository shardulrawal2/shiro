package com.coderGtm.yantra.easter

import com.coderGtm.yantra.commands.CommandOutcome
import com.coderGtm.yantra.commands.CommandOutputLine
import com.coderGtm.yantra.terminal.ConsoleOutputMode
import java.util.Locale
import kotlin.random.Random

/**
 * Stateful inline terminal mini-game engine supporting Wordle, Tic-Tac-Toe (vs smart Shiro AI),
 * and Hack (15-second terminal password challenge) directly inside `$shiro>`.
 */
class InlineMiniGameSession {

    sealed interface GameState {
        data class Wordle(
            val target: String,
            val attemptsLeft: Int,
            val history: MutableList<String> = mutableListOf(),
        ) : GameState

        data class TicTacToe(
            val board: CharArray = CharArray(9) { ' ' },
        ) : GameState

        data class Hack(
            val targetCode: String,
            val options: List<String>,
            val deadlineMs: Long,
            val startMs: Long,
            val attempts: Int = 0,
        ) : GameState
    }

    @Volatile
    var currentGame: GameState? = null
        private set

    fun isActive(): Boolean = currentGame != null

    fun clear() {
        currentGame = null
    }

    fun startWordle(fixedTarget: String? = null): CommandOutcome {
        val target = (fixedTarget ?: WORDLE_WORDS[Random.nextInt(WORDLE_WORDS.size)])
            .uppercase(Locale.ROOT)
        currentGame = GameState.Wordle(target = target, attemptsLeft = 6)
        return CommandOutcome.ok(
            CommandOutputLine("🐾 SHIRO WORDLE — Guess the 5-letter word (6 tries).", ConsoleOutputMode.WARNING),
            CommandOutputLine("🟩 = exact | 🟨 = wrong spot | ⬛ = not in word", ConsoleOutputMode.STDOUT),
            CommandOutputLine("Type any 5-letter word at \$shiro> or type 'quit' to exit.", ConsoleOutputMode.SUCCESS),
        )
    }

    fun startTicTacToe(): CommandOutcome {
        currentGame = GameState.TicTacToe()
        return CommandOutcome(
            0,
            buildList {
                add(CommandOutputLine("🐾 SHIRO TIC-TAC-TOE — You are X, Shiro is O.", ConsoleOutputMode.WARNING))
                renderBoardLines(CharArray(9) { ' ' }).forEach { add(it) }
                add(CommandOutputLine("Enter 1..9 to play a cell, or 'quit' to exit.", ConsoleOutputMode.SUCCESS))
            },
        )
    }

    fun startHack(nowMs: Long = System.currentTimeMillis(), fixedTarget: String? = null): CommandOutcome {
        val picked = HACK_CANDIDATES.shuffled().take(4).toMutableList()
        val target = (fixedTarget ?: picked.first()).uppercase(Locale.ROOT)
        if (!picked.contains(target)) picked[0] = target
        val shuffled = picked.shuffled()
        currentGame = GameState.Hack(
            targetCode = target,
            options = shuffled,
            deadlineMs = nowMs + 15_000L,
            startMs = nowMs,
        )
        return CommandOutcome(
            0,
            listOf(
                CommandOutputLine("🐾 TERMINAL BREACH (15s timer) — Lock onto the target token!", ConsoleOutputMode.WARNING),
                CommandOutputLine("Candidates: ${shuffled.joinToString("  |  ")}", ConsoleOutputMode.STDOUT),
                CommandOutputLine("Type the token (Hint: starts with '${target.first()}', length ${target.length}) or 'quit':", ConsoleOutputMode.SUCCESS),
            ),
        )
    }

    fun handleInput(rawInput: String, nowMs: Long = System.currentTimeMillis()): CommandOutcome {
        val input = rawInput.trim()
        val state = currentGame ?: return CommandOutcome.error("No active game.")

        if (input.equals("quit", ignoreCase = true) || input.equals("exit", ignoreCase = true)) {
            currentGame = null
            return CommandOutcome.warning("Exited mini-game.")
        }

        return when (state) {
            is GameState.Wordle -> handleWordleTurn(state, input)
            is GameState.TicTacToe -> handleTttTurn(state, input)
            is GameState.Hack -> handleHackTurn(state, input, nowMs)
        }
    }

    private fun handleWordleTurn(state: GameState.Wordle, rawGuess: String): CommandOutcome {
        val guess = rawGuess.uppercase(Locale.ROOT)
        if (guess.length != 5 || !guess.all { it in 'A'..'Z' }) {
            return CommandOutcome.error("Enter a valid 5-letter A–Z word (or 'quit').")
        }

        val eval = evaluateWordleGuess(state.target, guess)
        val formattedRow = "$guess  $eval"
        state.history.add(formattedRow)
        val remaining = state.attemptsLeft - 1

        if (guess == state.target) {
            currentGame = null
            return CommandOutcome(
                0,
                state.history.map { CommandOutputLine(it, ConsoleOutputMode.STDOUT) } +
                    CommandOutputLine("Solved '${state.target}' in ${state.history.size}/6 tries! 🦴", ConsoleOutputMode.SUCCESS),
            )
        }

        if (remaining <= 0) {
            val answer = state.target
            currentGame = null
            return CommandOutcome(
                0,
                state.history.map { CommandOutputLine(it, ConsoleOutputMode.STDOUT) } +
                    CommandOutputLine("Out of tries! Word was '$answer'.", ConsoleOutputMode.ERROR),
            )
        }

        currentGame = state.copy(attemptsLeft = remaining)
        return CommandOutcome(
            0,
            state.history.map { CommandOutputLine(it, ConsoleOutputMode.STDOUT) } +
                CommandOutputLine("Tries left: $remaining", ConsoleOutputMode.WARNING),
        )
    }

    private fun handleTttTurn(state: GameState.TicTacToe, rawMove: String): CommandOutcome {
        val cell = rawMove.toIntOrNull()?.minus(1)
        if (cell == null || cell !in 0..8) {
            return CommandOutcome.error("Enter a cell number 1..9 (or 'quit').")
        }
        if (state.board[cell] != ' ') {
            return CommandOutcome.warning("Cell ${cell + 1} is already taken! Pick an empty cell.")
        }

        val board = state.board.copyOf()
        board[cell] = 'X'

        checkTttWinner(board)?.let { winner ->
            currentGame = null
            return CommandOutcome(
                0,
                renderBoardLines(board) +
                    CommandOutputLine(if (winner == 'X') "You beat Shiro! 🦴" else "Shiro wins! Woof!", ConsoleOutputMode.SUCCESS),
            )
        }
        if (board.none { it == ' ' }) {
            currentGame = null
            return CommandOutcome(
                0,
                renderBoardLines(board) + CommandOutputLine("Draw! Good match.", ConsoleOutputMode.WARNING),
            )
        }

        val aiMove = chooseBestShiroMove(board)
        if (aiMove >= 0) {
            board[aiMove] = 'O'
        }

        checkTttWinner(board)?.let { winner ->
            currentGame = null
            return CommandOutcome(
                0,
                renderBoardLines(board) +
                    CommandOutputLine(if (winner == 'O') "Shiro wins! Arf! 🐾" else "You win!", ConsoleOutputMode.WARNING),
            )
        }
        if (board.none { it == ' ' }) {
            currentGame = null
            return CommandOutcome(
                0,
                renderBoardLines(board) + CommandOutputLine("Draw! Good match.", ConsoleOutputMode.WARNING),
            )
        }

        currentGame = GameState.TicTacToe(board)
        return CommandOutcome(
            0,
            renderBoardLines(board) +
                CommandOutputLine("Shiro played ${aiMove + 1}. Your move (1..9):", ConsoleOutputMode.STDOUT),
        )
    }

    private fun handleHackTurn(state: GameState.Hack, rawInput: String, nowMs: Long): CommandOutcome {
        if (nowMs > state.deadlineMs) {
            currentGame = null
            return CommandOutcome.error("[ACCESS DENIED — 15s TIMER EXPIRED] Target was ${state.targetCode}.")
        }
        val attempt = rawInput.uppercase(Locale.ROOT)
        if (attempt == state.targetCode) {
            val elapsedSec = ((nowMs - state.startMs).coerceAtLeast(100L) / 1000.0)
            currentGame = null
            return CommandOutcome.success(
                String.format(Locale.US, "[ACCESS GRANTED] Cracked '${state.targetCode}' in %.2fs! 🦴", elapsedSec),
            )
        }

        val likeness = state.targetCode.indices.count { i ->
            i < attempt.length && attempt[i] == state.targetCode[i]
        }
        val secsLeft = ((state.deadlineMs - nowMs) / 1000.0).coerceAtLeast(0.0)
        currentGame = state.copy(attempts = state.attempts + 1)
        return CommandOutcome.warning(
            String.format(
                Locale.US,
                "Wrong token '$attempt' — Likeness: $likeness/${state.targetCode.length} (%.1fs left)",
                secsLeft,
            ),
        )
    }

    companion object {
        val WORDLE_WORDS: List<String> = listOf(
            "SHIRO", "CODER", "DEBUG", "STACK", "THEME", "LINUX", "SHELL", "SWIFT",
            "PIXEL", "CRISP", "CLOUD", "GRAPH", "QUERY", "TOKEN", "FRAME", "BYTES",
            "CACHE", "PROXY", "WATCH", "SPARK", "FLAME", "GHOST", "BLINK", "STONE",
            "LIGHT", "SMART", "SLEEP", "MUSIC", "ALARM", "NOTES", "ALPHA", "DELTA",
            "SIGMA", "OMEGA", "TRAIN", "HEART", "DREAM", "FOCUS", "BRAIN", "UNITY",
            "STEEL", "WORLD", "EARTH", "TIGER", "PANDA", "PUPPY", "TREAT", "BARKS",
            "ASYNC", "SCOPE", "ARRAY", "CLASS", "VALUE", "BUILD", "DRAFT", "CLEAN",
        )

        val HACK_CANDIDATES: List<String> = listOf(
            "KERNEL", "CIPHER", "DAEMON", "SOCKET", "SHIRO9", "VECTOR", "MATRIX", "BUFFER",
        )

        private val TTT_LINES = arrayOf(
            intArrayOf(0, 1, 2),
            intArrayOf(3, 4, 5),
            intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6),
            intArrayOf(1, 4, 7),
            intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8),
            intArrayOf(2, 4, 6),
        )

        fun evaluateWordleGuess(target: String, guess: String): String {
            val res = CharArray(5) { 'B' }
            val counts = IntArray(26)
            for (i in 0 until 5) {
                if (guess[i] == target[i]) {
                    res[i] = 'G'
                } else {
                    counts[target[i] - 'A']++
                }
            }
            for (i in 0 until 5) {
                if (res[i] == 'B') {
                    val idx = guess[i] - 'A'
                    if (idx in 0 until 26 && counts[idx] > 0) {
                        res[i] = 'Y'
                        counts[idx]--
                    }
                }
            }
            return res.joinToString("") { ch ->
                when (ch) {
                    'G' -> "\uD83D\uDFE9"
                    'Y' -> "\uD83D\uDFE8"
                    else -> "⬛"
                }
            }
        }

        fun checkTttWinner(board: CharArray): Char? {
            for (line in TTT_LINES) {
                val a = board[line[0]]
                if (a != ' ' && a == board[line[1]] && a == board[line[2]]) {
                    return a
                }
            }
            return null
        }

        fun chooseBestShiroMove(board: CharArray): Int {
            // 1. Win if possible
            for (i in 0..8) {
                if (board[i] == ' ') {
                    board[i] = 'O'
                    val win = checkTttWinner(board) == 'O'
                    board[i] = ' '
                    if (win) return i
                }
            }
            // 2. Block player win
            for (i in 0..8) {
                if (board[i] == ' ') {
                    board[i] = 'X'
                    val threat = checkTttWinner(board) == 'X'
                    board[i] = ' '
                    if (threat) return i
                }
            }
            // 3. Center -> Corners -> Any empty
            if (board[4] == ' ') return 4
            listOf(0, 2, 6, 8, 1, 3, 5, 7).firstOrNull { board[it] == ' ' }?.let { return it }
            return -1
        }

        private fun renderBoardLines(board: CharArray): List<CommandOutputLine> {
            fun cell(i: Int): String = if (board[i] == ' ') "${i + 1}" else "${board[i]}"
            return listOf(
                CommandOutputLine("  ${cell(0)} | ${cell(1)} | ${cell(2)}", ConsoleOutputMode.STDOUT),
                CommandOutputLine("  --+---+--", ConsoleOutputMode.COMMAND_ECHO),
                CommandOutputLine("  ${cell(3)} | ${cell(4)} | ${cell(5)}", ConsoleOutputMode.STDOUT),
                CommandOutputLine("  --+---+--", ConsoleOutputMode.COMMAND_ECHO),
                CommandOutputLine("  ${cell(6)} | ${cell(7)} | ${cell(8)}", ConsoleOutputMode.STDOUT),
            )
        }
    }
}
