package com.coderGtm.yantra.arcade

import kotlin.random.Random

/**
 * Pure procedural & BFS solver engine for Flux Circuit (`play flux`), a rotatable laser conduit
 * logic puzzle guaranteed 100% solvable via randomized spanning-tree generation.
 */
class FluxCircuitEngine(
    val size: Int = 5,
    private val rng: Random = Random.Default,
) {
    enum class CellRole { CONDUIT, SOURCE, SINK }

    data class Tile(
        val r: Int,
        val c: Int,
        val role: CellRole,
        val baseMask: Int, // unrotated N=1, E=2, S=4, W=8 bitmask
        var rotation: Int = 0, // 0..3 quarter-turns clockwise
    ) {
        fun effectiveMask(): Int {
            var m = baseMask
            repeat(rotation and 3) {
                m = rotateMaskCw(m)
            }
            return m
        }
    }

    var level: Int = 1
        private set
    var moves: Int = 0
        private set
    var isSolved: Boolean = false
        private set
    var currentStreak: Int = 0
        private set

    val grid: Array<Array<Tile>> = Array(size) { r ->
        Array(size) { c -> Tile(r, c, CellRole.CONDUIT, 0, 0) }
    }
    val energized: Array<BooleanArray> = Array(size) { BooleanArray(size) }
    private var totalSinks: Int = 0
    var poweredSinks: Int = 0
        private set

    init {
        generateLevel(1)
    }

    fun generateLevel(targetLevel: Int = level) {
        level = targetLevel.coerceAtLeast(1)
        moves = 0
        isSolved = false

        val treeMask = Array(size) { IntArray(size) }
        val visited = Array(size) { BooleanArray(size) }

        val srcR = size / 2
        val srcC = 0

        // Randomized DFS spanning tree to guarantee 100% reachability across all tiles
        val stack = ArrayDeque<Pair<Int, Int>>()
        visited[srcR][srcC] = true
        stack.addLast(srcR to srcC)

        while (stack.isNotEmpty()) {
            val (cr, cc) = stack.last()
            val neighbors = mutableListOf<Triple<Int, Int, Int>>()
            if (cr > 0 && !visited[cr - 1][cc]) neighbors.add(Triple(cr - 1, cc, N))
            if (cc + 1 < size && !visited[cr][cc + 1]) neighbors.add(Triple(cr, cc + 1, E))
            if (cr + 1 < size && !visited[cr + 1][cc]) neighbors.add(Triple(cr + 1, cc, S))
            if (cc > 0 && !visited[cr][cc - 1]) neighbors.add(Triple(cr, cc - 1, W))

            if (neighbors.isEmpty()) {
                stack.removeLast()
            } else {
                val (nr, nc, dir) = neighbors[rng.nextInt(neighbors.size)]
                treeMask[cr][cc] = treeMask[cr][cc] or dir
                treeMask[nr][nc] = treeMask[nr][nc] or opposite(dir)
                visited[nr][nc] = true
                stack.addLast(nr to nc)
            }
        }

        // Designate 3..4 right-side/corner capacitors as SINKs
        val sinkCoords = listOf(
            0 to (size - 1),
            (size - 1) to (size - 1),
            (size / 2) to (size - 1),
            1 to (size - 2),
        ).take(if (level >= 3) 4 else 3).toSet()
        totalSinks = sinkCoords.size

        for (r in 0 until size) {
            for (c in 0 until size) {
                val role = when {
                    r == srcR && c == srcC -> CellRole.SOURCE
                    (r to c) in sinkCoords -> CellRole.SINK
                    else -> CellRole.CONDUIT
                }
                val mask = treeMask[r][c]
                // Leave SOURCE anchored and scramble conduits/sinks non-trivially
                val scramble = if (role == CellRole.SOURCE || isRotationallySymmetric(mask)) {
                    0
                } else {
                    1 + rng.nextInt(3)
                }
                grid[r][c] = Tile(r, c, role, mask, scramble)
            }
        }
        recomputePowerFlow()
        // Guarantee puzzle never starts already solved
        if (isSolved) {
            for (r in 0 until size) {
                for (c in 0 until size) {
                    val t = grid[r][c]
                    if (t.role != CellRole.SOURCE && !isRotationallySymmetric(t.baseMask)) {
                        t.rotation = (t.rotation + 1) and 3
                        break
                    }
                }
                recomputePowerFlow()
                if (!isSolved) break
            }
        }
    }

    fun rotateTile(r: Int, c: Int): Boolean {
        if (r !in 0 until size || c !in 0 until size || isSolved) return false
        val tile = grid[r][c]
        if (tile.role == CellRole.SOURCE) return false
        tile.rotation = (tile.rotation + 1) and 3
        moves++
        recomputePowerFlow()
        if (isSolved) {
            currentStreak++
        }
        return true
    }

    fun loadTestPuzzle(customTiles: Array<Array<Tile>>) {
        moves = 0
        totalSinks = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                grid[r][c] = customTiles[r][c]
                if (grid[r][c].role == CellRole.SINK) totalSinks++
            }
        }
        recomputePowerFlow()
    }

    fun recomputePowerFlow() {
        for (r in 0 until size) {
            for (c in 0 until size) energized[r][c] = false
        }
        val queue = ArrayDeque<Pair<Int, Int>>()
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (grid[r][c].role == CellRole.SOURCE) {
                    energized[r][c] = true
                    queue.addLast(r to c)
                }
            }
        }

        while (queue.isNotEmpty()) {
            val (cr, cc) = queue.removeFirst()
            val mask = grid[cr][cc].effectiveMask()
            checkNeighbor(cr, cc, cr - 1, cc, mask, N, queue)
            checkNeighbor(cr, cc, cr, cc + 1, mask, E, queue)
            checkNeighbor(cr, cc, cr + 1, cc, mask, S, queue)
            checkNeighbor(cr, cc, cr, cc - 1, mask, W, queue)
        }

        var powered = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (grid[r][c].role == CellRole.SINK && energized[r][c]) {
                    powered++
                }
            }
        }
        poweredSinks = powered
        isSolved = totalSinks > 0 && powered == totalSinks
    }

    private fun checkNeighbor(
        cr: Int,
        cc: Int,
        nr: Int,
        nc: Int,
        currMask: Int,
        dir: Int,
        queue: ArrayDeque<Pair<Int, Int>>,
    ) {
        if (nr !in 0 until size || nc !in 0 until size) return
        if ((currMask and dir) == 0 || energized[nr][nc]) return
        val nextMask = grid[nr][nc].effectiveMask()
        if ((nextMask and opposite(dir)) != 0) {
            energized[nr][nc] = true
            queue.addLast(nr to nc)
        }
    }

    fun totalSinksCount(): Int = totalSinks

    companion object {
        const val N = 1
        const val E = 2
        const val S = 4
        const val W = 8

        fun rotateMaskCw(mask: Int): Int =
            ((mask shl 1) and 0xF) or ((mask ushr 3) and 1)

        fun opposite(dir: Int): Int = when (dir) {
            N -> S
            E -> W
            S -> N
            else -> E
        }

        fun isRotationallySymmetric(mask: Int): Boolean =
            mask == 0 || mask == (N or E or S or W)
    }
}
