package com.coderGtm.yantra.arcade

import kotlin.random.Random

/**
 * Pure Kotlin 16x16 Snake game engine supporting turn buffering (max 2 queued inputs),
 * smooth interpolation history, and 3 speed tiers.
 */
class SnakeEngine(
    val cols: Int = 16,
    val rows: Int = 16,
    private val randomPicker: (Int) -> Int = { bound -> Random.nextInt(bound) },
) {
    enum class SpeedTier(val label: String, val tickMs: Long) {
        CHILL("Chill", 200L),
        CLASSIC("Classic", 140L),
        TURBO("Turbo", 90L),
    }

    data class GridPoint(val x: Int, val y: Int)

    var speedTier: SpeedTier = SpeedTier.CLASSIC
    var snake: List<GridPoint> = initialSnake()
        private set
    var previousSnake: List<GridPoint> = snake
        private set
    var food: GridPoint = GridPoint(12, 8)
        private set
    var dx: Int = 1
        private set
    var dy: Int = 0
        private set
    var score: Int = 0
        private set
    var paused: Boolean = false
    var gameOver: Boolean = false
        private set
    var ateFoodLastTick: Boolean = false
        private set
    var lastEatenFood: GridPoint? = null
        private set

    private val turnQueue = ArrayDeque<Pair<Int, Int>>()

    init {
        spawnFood()
    }

    fun reset() {
        snake = initialSnake()
        previousSnake = snake
        dx = 1
        dy = 0
        score = 0
        paused = false
        gameOver = false
        ateFoodLastTick = false
        lastEatenFood = null
        turnQueue.clear()
        spawnFood()
    }

    fun enqueueDirection(newDx: Int, newDy: Int) {
        val lastDir = turnQueue.lastOrNull() ?: (dx to dy)
        if (lastDir.first + newDx == 0 && lastDir.second + newDy == 0) return
        if (lastDir.first == newDx && lastDir.second == newDy) return
        if (turnQueue.size < 2) {
            turnQueue.addLast(newDx to newDy)
        }
    }

    fun step(): Boolean {
        ateFoodLastTick = false
        lastEatenFood = null
        if (paused || gameOver) return false

        turnQueue.removeFirstOrNull()?.let { (ndx, ndy) ->
            dx = ndx
            dy = ndy
        }

        previousSnake = snake
        val head = snake.first()
        val next = GridPoint(head.x + dx, head.y + dy)
        val willEat = next == food
        val bodyToCheck = if (willEat) snake else snake.dropLast(1)
        if (next.x !in 0 until cols || next.y !in 0 until rows || bodyToCheck.contains(next)) {
            gameOver = true
            return false
        }

        val updated = ArrayList<GridPoint>(snake.size + 1)
        updated.add(next)
        if (willEat) {
            updated.addAll(snake)
            score += 10
            ateFoodLastTick = true
            lastEatenFood = next
            snake = updated
            spawnFood()
        } else {
            updated.addAll(snake.dropLast(1))
            snake = updated
        }
        return true
    }

    private fun spawnFood() {
        val freeCells = ArrayList<GridPoint>(cols * rows)
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val pt = GridPoint(x, y)
                if (!snake.contains(pt)) freeCells.add(pt)
            }
        }
        if (freeCells.isNotEmpty()) {
            food = freeCells[randomPicker(freeCells.size).coerceIn(0, freeCells.lastIndex)]
        }
    }

    private fun initialSnake(): List<GridPoint> = listOf(
        GridPoint(8, 8),
        GridPoint(7, 8),
        GridPoint(6, 8),
    )
}
