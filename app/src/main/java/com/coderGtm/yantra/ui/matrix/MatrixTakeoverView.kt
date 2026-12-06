package com.coderGtm.yantra.ui.matrix

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.coderGtm.yantra.audio.ShiroSoundEngine
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Hardware-accelerated in-place Matrix takeover view layered directly over SCR-01.
 * Choreography:
 * - Stage 1 (0..420 ms): In-place cipher scramble mutating live console & prompt text
 *   every ~40 ms while flashing originalColor -> #FFFFFF -> #00FF41.
 * - Stage 2 (380..850 ms): Staggered column breakaway dropping scrambled lines with trails.
 * - Stage 3 (600 ms+): 3 rapid staggered surge waves within 400 ms flooding all 3 depth layers
 *   across the terminal width with touch-drag deflection waves.
 */
class MatrixTakeoverView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class TakeoverStage {
        IDLE,
        SCRAMBLE,
        BREAKAWAY,
        GUSHED_FLOOD,
    }

    data class SnapshotLine(
        val text: String,
        val xPx: Float,
        val baselineYPx: Float,
        val textSizePx: Float,
        val color: Int,
        val typeface: Typeface = Typeface.MONOSPACE,
    )

    private data class CapturedCell(
        val origChar: Char,
        var currentChar: Char,
        val x: Float,
        var y: Float,
        val textSize: Float,
        val typeface: Typeface,
        val origColor: Int,
        val staggerMs: Long,
        var vy: Float = 0f,
        var detaching: Boolean = false,
        var trailLen: Int = 6,
    )

    private data class GushColumn(
        var x: Float,
        var y: Float,
        var speedPxPerSec: Float,
        var trailLen: Int,
        var depthLayer: Int, // 0=deep bg, 1=mid, 2=fg blazing
        var charOffset: Int,
        var xDeflect: Float = 0f,
    )

    private data class RippleWave(
        val x: Float,
        val y: Float,
        var radius: Float,
        var alpha: Float,
    )

    var staticMode: Boolean = false
    var currentStage: TakeoverStage = TakeoverStage.IDLE
        private set
    var snapshotCellCount: Int = 0
        private set
    val startTimeMs: Long get() = startEpochMs
    val activeFloodColumnsCount: Int get() = floodColumns.size
    val waveSpawnMask: Int get() = spawnedWavesMask

    private val capturedCells = mutableListOf<CapturedCell>()
    private val floodColumns = mutableListOf<GushColumn>()
    private val ripples = mutableListOf<RippleWave>()

    private var startEpochMs: Long = 0L
    private var lastFrameMs: Long = 0L
    private var lastScrambleTickMs: Long = 0L
    private var lastHapticMs: Long = 0L
    private var spawnedWavesMask: Int = 0
    private var animator: ValueAnimator? = null

    private val glyphs = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789ABCDEF".toCharArray()

    private val bgPaint = Paint().apply { color = Color.BLACK }
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        isFakeBoldText = true
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.parseColor("#00F5D4")
    }

    fun startTakeover(lines: List<SnapshotLine>, isStaticMode: Boolean = false) {
        stopTakeover()
        staticMode = isStaticMode
        capturedCells.clear()
        floodColumns.clear()
        ripples.clear()
        spawnedWavesMask = 0

        val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (line in lines) {
            if (line.text.isEmpty()) continue
            measurePaint.textSize = line.textSizePx
            measurePaint.typeface = line.typeface
            var cursorX = line.xPx
            line.text.forEachIndexed { idx, ch ->
                val chStr = ch.toString()
                val advance = measurePaint.measureText(chStr)
                if (!ch.isWhitespace()) {
                    val colBucket = ((cursorX / 22f).toInt() + idx) and 0x7FFFFFFF
                    val stagger = ((colBucket * 37) % 181).toLong() // 0..180ms jagged stagger
                    capturedCells.add(
                        CapturedCell(
                            origChar = ch,
                            currentChar = ch,
                            x = cursorX,
                            y = line.baselineYPx,
                            textSize = line.textSizePx,
                            typeface = line.typeface,
                            origColor = line.color,
                            staggerMs = stagger,
                            trailLen = 5 + (colBucket % 5),
                        ),
                    )
                }
                cursorX += advance
            }
        }
        snapshotCellCount = capturedCells.size

        startEpochMs = System.currentTimeMillis()
        lastFrameMs = startEpochMs
        lastScrambleTickMs = startEpochMs
        currentStage = TakeoverStage.SCRAMBLE

        if (staticMode) {
            // Single clean static Matrix snapshot frame for e-ink displays
            capturedCells.forEach { it.currentChar = randomGlyph() }
            spawnWave(waveIndex = 0)
            spawnWave(waveIndex = 1)
            currentStage = TakeoverStage.GUSHED_FLOOD
            invalidate()
            return
        }

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 45L)) / 1000f
                lastFrameMs = now
                advanceFrame(now, dt)
                invalidate()
            }
            start()
        }
    }

    /**
     * Deterministic frame stepper also callable directly by JVM/Robolectric unit tests.
     */
    fun advanceFrame(nowMs: Long, dtSec: Float) {
        val elapsedMs = (nowMs - startEpochMs).coerceAtLeast(0L)
        currentStage = stageForElapsedMs(elapsedMs)

        // Stage 1 & 2: mutate glyphs every ~40 ms
        if (nowMs - lastScrambleTickMs >= 38L) {
            lastScrambleTickMs = nowMs
            for (c in capturedCells) {
                if (Random.nextFloat() < 0.72f) {
                    c.currentChar = randomGlyph()
                }
            }
            for (col in floodColumns) {
                col.charOffset = (col.charOffset + 1) % glyphs.size
            }
        }

        // Stage 2: Staggered Breakaway (380ms + column stagger 0..180ms)
        val screenH = height.toFloat().coerceAtLeast(1600f)
        for (c in capturedCells) {
            if (!c.detaching && elapsedMs >= 380L + c.staggerMs) {
                c.detaching = true
                c.vy = 260f + (c.staggerMs % 140L).toFloat()
            }
            if (c.detaching) {
                c.vy += 1280f * dtSec
                c.y += c.vy * dtSec
            }
        }

        // Stage 3: Rapid 3-wave gushed flood at 600ms, 760ms, 920ms (all within 400ms)
        if (elapsedMs >= 600L && (spawnedWavesMask and 1) == 0) {
            spawnedWavesMask = spawnedWavesMask or 1
            spawnWave(0)
        }
        if (elapsedMs >= 760L && (spawnedWavesMask and 2) == 0) {
            spawnedWavesMask = spawnedWavesMask or 2
            spawnWave(1)
        }
        if (elapsedMs >= 920L && (spawnedWavesMask and 4) == 0) {
            spawnedWavesMask = spawnedWavesMask or 4
            spawnWave(2)
        }

        // Advance flooding streams
        for (col in floodColumns) {
            col.y += col.speedPxPerSec * dtSec
            col.xDeflect *= 0.88f
            if (col.y - col.trailLen * 30f > screenH) {
                col.y = -Random.nextFloat() * screenH * 0.25f
                col.speedPxPerSec = speedForLayer(col.depthLayer)
            }
        }

        // Ripples
        val rIter = ripples.iterator()
        while (rIter.hasNext()) {
            val r = rIter.next()
            r.radius += 620f * dtSec
            r.alpha -= 1.6f * dtSec
            if (r.alpha <= 0f) rIter.remove()
        }
    }

    private fun spawnWave(waveIndex: Int) {
        val w = width.toFloat().coerceAtLeast(900f)
        val h = height.toFloat().coerceAtLeast(1600f)
        val densityCols = when (waveIndex) {
            0 -> 36
            1 -> 34
            else -> 32
        }
        val stepX = w / densityCols
        for (i in 0 until densityCols) {
            val layer = (i + waveIndex) % 3
            val jitter = Random.nextFloat() * (stepX * 0.65f)
            val startY = when (waveIndex) {
                0 -> -Random.nextFloat() * h * 0.18f
                1 -> -Random.nextFloat() * h * 0.42f - 40f
                else -> -Random.nextFloat() * h * 0.65f - 80f
            }
            floodColumns.add(
                GushColumn(
                    x = (i * stepX + jitter).coerceIn(4f, w - 12f),
                    y = startY,
                    speedPxPerSec = speedForLayer(layer),
                    trailLen = 12 + Random.nextInt(14),
                    depthLayer = layer,
                    charOffset = Random.nextInt(glyphs.size),
                ),
            )
        }
    }

    private fun speedForLayer(layer: Int): Float = when (layer) {
        0 -> Random.nextFloat() * 260f + 560f // Fast deep-emerald bg
        1 -> Random.nextFloat() * 280f + 680f // Dense midground
        else -> Random.nextFloat() * 340f + 840f // Blazing foreground
    }

    private fun randomGlyph(): Char = glyphs[Random.nextInt(glyphs.size)]

    fun stopTakeover() {
        animator?.cancel()
        animator = null
        currentStage = TakeoverStage.IDLE
        capturedCells.clear()
        floodColumns.clear()
        ripples.clear()
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (currentStage == TakeoverStage.IDLE) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                ripples.add(RippleWave(event.x, event.y, radius = 14f, alpha = 1f))
                if (ripples.size > 14) ripples.removeAt(0)
                for (col in floodColumns) {
                    val dx = col.x - event.x
                    val dy = col.y - event.y
                    val dist = hypot(dx, dy)
                    if (dist < 240f && dist > 1f) {
                        val force = (1f - dist / 240f) * 34f
                        col.xDeflect = (dx / dist) * force
                    }
                }
                val now = System.currentTimeMillis()
                if (now - lastHapticMs > 75L) {
                    lastHapticMs = now
                    ShiroSoundEngine.triggerHaptic(context, 10L, 70)
                }
                return true
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (currentStage == TakeoverStage.IDLE) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val elapsedMs = (System.currentTimeMillis() - startEpochMs).coerceAtLeast(0L)

        // Draw Stage 3 dense multi-layer rain behind or overlapping Stage 2 detaching cells
        for (col in floodColumns) {
            val sizePx = when (col.depthLayer) {
                0 -> 20f
                1 -> 27f
                else -> 34f
            }
            val rowStep = sizePx * 1.05f
            rainPaint.textSize = sizePx
            val drawX = col.x + col.xDeflect
            val len = col.trailLen
            for (t in 0 until len) {
                val py = col.y - t * rowStep
                if (py < -sizePx || py > h + sizePx) continue
                val ch = glyphs[(col.charOffset + t * 5) % glyphs.size]
                val rippleHit = ripples.any { rp -> abs(hypot(drawX - rp.x, py - rp.y) - rp.radius) < 55f }

                rainPaint.color = when {
                    rippleHit -> Color.WHITE
                    col.depthLayer == 2 && t == 0 -> Color.parseColor("#E8FFF0")
                    col.depthLayer == 2 -> ColorUtils.blendARGB(
                        Color.parseColor("#00FF41"),
                        Color.parseColor("#003A12"),
                        (t.toFloat() / len).coerceIn(0f, 1f),
                    )
                    col.depthLayer == 1 && t == 0 -> Color.parseColor("#B9FFD0")
                    col.depthLayer == 1 -> ColorUtils.blendARGB(
                        Color.parseColor("#00E63A"),
                        Color.parseColor("#002B0D"),
                        (t.toFloat() / len).coerceIn(0f, 1f),
                    )
                    t == 0 -> Color.parseColor("#35C765")
                    else -> ColorUtils.blendARGB(
                        Color.parseColor("#005A1E"),
                        Color.parseColor("#001407"),
                        (t.toFloat() / len).coerceIn(0f, 1f),
                    )
                }
                canvas.drawText(ch.toString(), drawX, py, rainPaint)
            }
        }

        // Draw Stage 1/2 user terminal characters scrambling & breaking away with phosphor trails
        for (c in capturedCells) {
            if (c.y > h + 260f) continue
            cellPaint.typeface = c.typeface
            cellPaint.textSize = c.textSize

            if (c.detaching) {
                // Trail above falling glyph
                for (t in 1..c.trailLen) {
                    val ty = c.y - t * (c.textSize * 0.92f)
                    if (ty < -c.textSize || ty > h + c.textSize) continue
                    val alpha = (230 * (1f - t.toFloat() / (c.trailLen + 1))).toInt().coerceIn(10, 230)
                    cellPaint.color = Color.argb(alpha, 0, 255, 65)
                    canvas.drawText(glyphs[(t * 7 + c.origChar.code) % glyphs.size].toString(), c.x, ty, cellPaint)
                }
                cellPaint.color = Color.parseColor("#E8FFF0")
                canvas.drawText(c.currentChar.toString(), c.x, c.y, cellPaint)
            } else {
                // Stage 1: origColor -> #FFFFFF flash -> #00FF41
                val flashFrac = (elapsedMs / 420f).coerceIn(0f, 1f)
                cellPaint.color = if (flashFrac < 0.45f) {
                    ColorUtils.blendARGB(c.origColor, Color.WHITE, flashFrac / 0.45f)
                } else {
                    ColorUtils.blendARGB(Color.WHITE, Color.parseColor("#00FF41"), (flashFrac - 0.45f) / 0.55f)
                }
                canvas.drawText(c.currentChar.toString(), c.x, c.y, cellPaint)
            }
        }

        for (r in ripples) {
            ripplePaint.alpha = (r.alpha * 195).toInt().coerceIn(0, 255)
            canvas.drawCircle(r.x, r.y, r.radius, ripplePaint)
        }
    }

    companion object {
        fun stageForElapsedMs(elapsedMs: Long): TakeoverStage = when {
            elapsedMs < 380L -> TakeoverStage.SCRAMBLE
            elapsedMs < 600L -> TakeoverStage.BREAKAWAY
            else -> TakeoverStage.GUSHED_FLOOD
        }
    }
}
