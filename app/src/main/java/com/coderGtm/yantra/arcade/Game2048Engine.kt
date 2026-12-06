package com.coderGtm.yantra.arcade

import kotlin.random.Random

/**
 * Pure Kotlin 4x4 2048 game engine with single-step Undo, merge animation indices,
 * and 2048 milestone detection.
 */
class Game2048Engine(
    private val randomPicker: (Int) -> Int = { bound -> Random.nextInt(bound) },
    private val valuePicker: () -> Int = { if (Random.nextFloat() < 0.9f) 2 else 4 },
) {
    enum class Direction { UP, DOWN, LEFT, RIGHT }

    data class MoveOutcome(
        val moved: Boolean,
        val mergedIndices: Set<Int>,
        val spawnedIndex: Int?,
        val highestMergeValue: Int,
        val newlyReached2048: Boolean,
        val gameOver: Boolean,
    )

    var grid: IntArray = IntArray(16)
        private set
    var score: Int = 0
        private set
    var canUndo: Boolean = false
        private set
    var reached2048Celebrated: Boolean = false
        private set

    private var prevGrid: IntArray = IntArray(16)
    private var prevScore: Int = 0

    init {
        reset()
    }

    fun reset() {
        grid = IntArray(16)
        score = 0
        canUndo = false
        reached2048Celebrated = false
        spawnRandomTile()
        spawnRandomTile()
    }

    fun loadTestBoard(board: IntArray, initialScore: Int = 0) {
        require(board.size == 16)
        grid = board.copyOf()
        score = initialScore
        canUndo = false
    }

    fun undo(): Boolean {
        if (!canUndo) return false
        grid = prevGrid.copyOf()
        score = prevScore
        canUndo = false
        return true
    }

    fun slide(dir: Direction): MoveOutcome {
        val snapshotGrid = grid.copyOf()
        val snapshotScore = score
        val nextGrid = IntArray(16)
        val mergedIndices = HashSet<Int>()
        var moved = false
        var pointsGained = 0
        var highestMerge = 0

        for (lineIdx in 0 until 4) {
            val lineCoords = lineCoordinates(dir, lineIdx)
            val nonZero = ArrayList<Int>(4)
            for (pos in lineCoords) {
                if (grid[pos] != 0) nonZero.add(grid[pos])
            }
            val merged = IntArray(4)
            var outCursor = 0
            var i = 0
            while (i < nonZero.size) {
                if (i + 1 < nonZero.size && nonZero[i] == nonZero[i + 1]) {
                    val combined = nonZero[i] * 2
                    merged[outCursor] = combined
                    pointsGained += combined
                    if (combined > highestMerge) highestMerge = combined
                    mergedIndices.add(lineCoords[outCursor])
                    outCursor++
                    i += 2
                } else {
                    merged[outCursor] = nonZero[i]
                    outCursor++
                    i += 1
                }
            }
            for (step in 0 until 4) {
                val cellPos = lineCoords[step]
                nextGrid[cellPos] = merged[step]
                if (nextGrid[cellPos] != grid[cellPos]) {
                    moved = true
                }
            }
        }

        if (!moved) {
            return MoveOutcome(
                moved = false,
                mergedIndices = emptySet(),
                spawnedIndex = null,
                highestMergeValue = 0,
                newlyReached2048 = false,
                gameOver = isGameOver(),
            )
        }

        prevGrid = snapshotGrid
        prevScore = snapshotScore
        canUndo = true
        grid = nextGrid
        score += pointsGained
        val spawned = spawnRandomTile()
        val has2048 = grid.any { it >= 2048 }
        val newlyReached2048 = has2048 && !reached2048Celebrated
        if (newlyReached2048) reached2048Celebrated = true

        return MoveOutcome(
            moved = true,
            mergedIndices = mergedIndices,
            spawnedIndex = spawned,
            highestMergeValue = highestMerge,
            newlyReached2048 = newlyReached2048,
            gameOver = isGameOver(),
        )
    }

    fun isGameOver(): Boolean {
        if (grid.any { it == 0 }) return false
        for (r in 0 until 4) {
            for (c in 0 until 4) {
                val v = grid[r * 4 + c]
                if (c + 1 < 4 && grid[r * 4 + (c + 1)] == v) return false
                if (r + 1 < 4 && grid[(r + 1) * 4 + c] == v) return false
            }
        }
        return true
    }

    private fun spawnRandomTile(): Int? {
        val empty = ArrayList<Int>(16)
        for (i in 0 until 16) {
            if (grid[i] == 0) empty.add(i)
        }
        if (empty.isEmpty()) return null
        val chosen = empty[randomPicker(empty.size).coerceIn(0, empty.lastIndex)]
        grid[chosen] = valuePicker()
        return chosen
    }

    private fun lineCoordinates(dir: Direction, lineIdx: Int): IntArray {
        return when (dir) {
            Direction.LEFT -> intArrayOf(lineIdx * 4, lineIdx * 4 + 1, lineIdx * 4 + 2, lineIdx * 4 + 3)
            Direction.RIGHT -> intArrayOf(lineIdx * 4 + 3, lineIdx * 4 + 2, lineIdx * 4 + 1, lineIdx * 4)
            Direction.UP -> intArrayOf(lineIdx, 4 + lineIdx, 8 + lineIdx, 12 + lineIdx)
            Direction.DOWN -> intArrayOf(12 + lineIdx, 8 + lineIdx, 4 + lineIdx, lineIdx)
        }
    }
}
