package com.coderGtm.yantra.arcade

import kotlin.random.Random

/**
 * Pure Kotlin Tic-Tac-Toe engine with Unbeatable Minimax AI & Casual mode,
 * plus winning line coordinates for animated laser strike lines.
 */
class TicTacToeEngine(
    private val randomPicker: (Int) -> Int = { bound -> Random.nextInt(bound) },
) {
    enum class Difficulty { UNBEATABLE, CASUAL }
    enum class Outcome { IN_PROGRESS, PLAYER_WIN, AI_WIN, DRAW }

    val board: IntArray = IntArray(9) // 0=empty, 1=X(player), 2=O(AI)
    var difficulty: Difficulty = Difficulty.UNBEATABLE
    var outcome: Outcome = Outcome.IN_PROGRESS
        private set
    var winningLine: Triple<Int, Int, Int>? = null
        private set

    fun reset() {
        board.fill(0)
        outcome = Outcome.IN_PROGRESS
        winningLine = null
    }

    fun playHumanMove(index: Int): Boolean {
        if (outcome != Outcome.IN_PROGRESS || index !in 0 until 9 || board[index] != 0) return false
        board[index] = PLAYER_X
        updateOutcome()
        return true
    }

    fun playAiMove(): Int? {
        if (outcome != Outcome.IN_PROGRESS) return null
        val available = availableCells()
        if (available.isEmpty()) return null

        val chosen = if (difficulty == Difficulty.CASUAL && randomPicker(100) < 48) {
            available[randomPicker(available.size)]
        } else {
            bestMinimaxMove()
        }
        board[chosen] = AI_O
        updateOutcome()
        return chosen
    }

    private fun bestMinimaxMove(): Int {
        var bestScore = Int.MIN_VALUE
        val bestMoves = mutableListOf<Int>()
        for (cell in availableCells()) {
            board[cell] = AI_O
            val score = minimax(isMaximizing = false, depth = 0)
            board[cell] = 0
            if (score > bestScore) {
                bestScore = score
                bestMoves.clear()
                bestMoves.add(cell)
            } else if (score == bestScore) {
                bestMoves.add(cell)
            }
        }
        return bestMoves[randomPicker(bestMoves.size).coerceIn(0, bestMoves.lastIndex)]
    }

    private fun minimax(isMaximizing: Boolean, depth: Int): Int {
        val win = findWinningTriple(board)
        if (win != null) {
            val winner = board[win.first]
            return if (winner == AI_O) 10 - depth else depth - 10
        }
        val empty = availableCells()
        if (empty.isEmpty()) return 0

        return if (isMaximizing) {
            var best = Int.MIN_VALUE
            for (c in empty) {
                board[c] = AI_O
                best = maxOf(best, minimax(isMaximizing = false, depth = depth + 1))
                board[c] = 0
            }
            best
        } else {
            var best = Int.MAX_VALUE
            for (c in empty) {
                board[c] = PLAYER_X
                best = minOf(best, minimax(isMaximizing = true, depth = depth + 1))
                board[c] = 0
            }
            best
        }
    }

    private fun availableCells(): List<Int> = (0 until 9).filter { board[it] == 0 }

    private fun updateOutcome() {
        val triple = findWinningTriple(board)
        if (triple != null) {
            winningLine = triple
            outcome = if (board[triple.first] == PLAYER_X) Outcome.PLAYER_WIN else Outcome.AI_WIN
        } else if (board.none { it == 0 }) {
            outcome = Outcome.DRAW
        } else {
            outcome = Outcome.IN_PROGRESS
        }
    }

    companion object {
        const val EMPTY = 0
        const val PLAYER_X = 1
        const val AI_O = 2

        val WIN_LINES = listOf(
            Triple(0, 1, 2),
            Triple(3, 4, 5),
            Triple(6, 7, 8),
            Triple(0, 3, 6),
            Triple(1, 4, 7),
            Triple(2, 5, 8),
            Triple(0, 4, 8),
            Triple(2, 4, 6),
        )

        fun findWinningTriple(b: IntArray): Triple<Int, Int, Int>? {
            return WIN_LINES.firstOrNull { (a, c, d) ->
                b[a] != EMPTY && b[a] == b[c] && b[a] == b[d]
            }
        }
    }
}
