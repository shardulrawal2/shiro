package com.coderGtm.yantra.arcade

import kotlin.math.PI
import kotlin.math.abs
import kotlin.random.Random

/**
 * Pure deterministic physics & state engine for Orbit Deflector (`play orbit`).
 * 3 concentric orbital tracks (0=inner, 1=mid, 2=outer) around a pulsing core.
 */
class OrbitEngine(
    private val rng: Random = Random.Default,
) {
    data class Shard(
        val ring: Int,
        var angleRad: Float,
        val isGolden: Boolean = false,
    )

    data class Mine(
        val ring: Int,
        var angleRad: Float,
        val angularSpeed: Float,
    )

    enum class StepEvent { NONE, SHARD_COLLECTED, GOLDEN_COLLECTED, GRAZE, GAME_OVER }

    var currentRing: Int = 1
        private set
    var displayRing: Float = 1f
        private set
    var angleRad: Float = 0f
        private set
    var spinDir: Int = 1 // +1 CW, -1 CCW
        private set
    var score: Int = 0
        private set
    var multiplier: Int = 1
        private set
    var gameOver: Boolean = false
        private set
    var paused: Boolean = false

    val shards = mutableListOf<Shard>()
    val mines = mutableListOf<Mine>()

    private var hoopStepDir: Int = 1
    private var grazeCooldownSec: Float = 0f

    init {
        reset()
    }

    fun reset() {
        currentRing = 1
        displayRing = 1f
        angleRad = -PI.toFloat() / 2f
        spinDir = 1
        hoopStepDir = 1
        score = 0
        multiplier = 1
        gameOver = false
        paused = false
        grazeCooldownSec = 0f
        shards.clear()
        mines.clear()
        repeat(3) { spawnShardAwayFromPlayer() }
        spawnMineAwayFromPlayer()
        spawnMineAwayFromPlayer()
    }

    fun hopOrbit(targetRing: Int? = null): Int {
        if (gameOver || paused) return currentRing
        if (targetRing != null) {
            currentRing = targetRing.coerceIn(0, 2)
        } else {
            var next = currentRing + hoopStepDir
            if (next > 2) {
                hoopStepDir = -1
                next = 1
            } else if (next < 0) {
                hoopStepDir = 1
                next = 1
            }
            currentRing = next
        }
        return currentRing
    }

    fun reverseSpin(): Int {
        if (gameOver || paused) return spinDir
        spinDir = -spinDir
        return spinDir
    }

    fun step(dtSec: Float): List<StepEvent> {
        if (gameOver || paused) return emptyList()
        val events = mutableListOf<StepEvent>()
        val dt = dtSec.coerceIn(0.001f, 0.05f)
        if (grazeCooldownSec > 0f) grazeCooldownSec = (grazeCooldownSec - dt).coerceAtLeast(0f)

        // Speed scales gently with score
        val baseOmega = 1.65f + (score / 220f).coerceAtMost(1.35f)
        val ringFactor = when (currentRing) {
            0 -> 1.18f
            1 -> 1.0f
            else -> 0.86f
        }
        angleRad = normalizeAngle(angleRad + spinDir * baseOmega * ringFactor * dt)
        displayRing += (currentRing - displayRing) * (dt * 18f).coerceIn(0f, 1f)

        // Rotate mines
        for (m in mines) {
            m.angleRad = normalizeAngle(m.angleRad + m.angularSpeed * dt)
        }

        // Collect shards
        val shardIter = shards.iterator()
        var collected = 0
        while (shardIter.hasNext()) {
            val s = shardIter.next()
            if (s.ring == currentRing && angularDist(angleRad, s.angleRad) < 0.24f) {
                shardIter.remove()
                collected++
                if (s.isGolden) {
                    multiplier = (multiplier + 1).coerceAtMost(8)
                    score += 25 * multiplier
                    events.add(StepEvent.GOLDEN_COLLECTED)
                } else {
                    score += 10 * multiplier
                    events.add(StepEvent.SHARD_COLLECTED)
                }
            }
        }
        repeat(collected) {
            spawnShardAwayFromPlayer()
            val desiredMines = (2 + score / 120).coerceIn(2, 6)
            if (mines.size < desiredMines) {
                spawnMineAwayFromPlayer()
            }
        }

        // Check mine collisions / grazes
        for (m in mines) {
            val dAngle = angularDist(angleRad, m.angleRad)
            if (abs(displayRing - m.ring) < 0.28f && dAngle < 0.165f) {
                gameOver = true
                events.add(StepEvent.GAME_OVER)
                return events
            } else if (m.ring == currentRing && dAngle in 0.17f..0.28f && grazeCooldownSec <= 0f) {
                grazeCooldownSec = 0.75f
                score += 5 * multiplier
                events.add(StepEvent.GRAZE)
            }
        }
        return events
    }

    private fun spawnShardAwayFromPlayer() {
        val ring = rng.nextInt(3)
        val offset = 0.75f + rng.nextFloat() * (2f * PI.toFloat() - 1.5f)
        val isGolden = rng.nextFloat() < 0.18f
        shards.add(Shard(ring = ring, angleRad = normalizeAngle(angleRad + offset), isGolden = isGolden))
    }

    private fun spawnMineAwayFromPlayer() {
        val ring = rng.nextInt(3)
        val offset = PI.toFloat() * (0.65f + rng.nextFloat() * 0.7f)
        val dir = if (rng.nextBoolean()) 1f else -1f
        val speed = dir * (0.35f + rng.nextFloat() * 0.65f)
        mines.add(Mine(ring = ring, angleRad = normalizeAngle(angleRad + offset), angularSpeed = speed))
    }

    companion object {
        fun normalizeAngle(a: Float): Float {
            val twoPi = (2.0 * PI).toFloat()
            var res = a % twoPi
            if (res < 0f) res += twoPi
            return res
        }

        fun angularDist(a: Float, b: Float): Float {
            val twoPi = (2.0 * PI).toFloat()
            val d = abs(normalizeAngle(a) - normalizeAngle(b))
            return minOf(d, twoPi - d)
        }
    }
}
