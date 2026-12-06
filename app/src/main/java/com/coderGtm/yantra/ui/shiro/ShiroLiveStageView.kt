package com.coderGtm.yantra.ui.shiro

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.res.ResourcesCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.coderGtm.yantra.R
import com.coderGtm.yantra.audio.ShiroAudioPool
import com.coderGtm.yantra.audio.ShiroSoundEngine
import kotlin.math.abs
import kotlin.math.sin

/**
 * Full-screen transparent, touch-passthrough live choreography stage layered over SCR-01.
 * Every Shiro interaction (`pet`, `walk`, `cottonball`/`watagashi`, `woof`/`shiro`) enlarges
 * cleanly via SpringAnimation straight out of the top-left 40dp perch across the live terminal.
 */
class ShiroLiveStageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class InteractionMode {
        IDLE,
        PET,
        WALK,
        COTTONBALL,
        WOOF,
    }

    private data class PawMark(val x: Float, val y: Float, var alpha: Float)
    private data class HeartParticle(var x: Float, var y: Float, var vx: Float, var vy: Float, var alpha: Float, val r: Float)
    private data class SparkTrail(var x: Float, var y: Float, var alpha: Float, val r: Float)

    var activeMode: InteractionMode = InteractionMode.IDLE
        private set
    var isChoreographing: Boolean = false
        private set
    var lastPillMessage: String = ""
        private set
    var currentSizePx: Float = 0f
        private set

    var audioPool: ShiroAudioPool? = null
    var staticMode: Boolean = false

    private val drawer = ShiroPuppyCanvasDrawer()
    private val pawMarks = mutableListOf<PawMark>()
    private val heartParticles = mutableListOf<HeartParticle>()
    private val sparkles = mutableListOf<SparkTrail>()

    private var originCx: Float = 80f
    private var originCy: Float = 80f
    private var originSizePx: Float = 110f
    private var targetEnlargedPx: Float = 320f

    private var shiroCx: Float = 80f
    private var shiroCy: Float = 80f
    private var facingRight: Boolean = true
    private var phase: Float = 0f
    private var elapsedSec: Float = 0f
    private var totalDurationSec: Float = 2.0f

    private var cottonVx: Float = 0f
    private var cottonVy: Float = 0f
    private var walkBarkFired: Boolean = false
    private var pawDropAccum: Float = 0f
    private var bounceCount: Int = 0

    private var pillAlpha: Float = 0f
    private var pillText: String = ""
    private var onCompleteCallback: (() -> Unit)? = null

    private var animator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L

    private val sizeHolder = FloatValueHolder(110f)
    private val sizeSpring = SpringAnimation(sizeHolder).apply {
        spring = SpringForce().apply {
            stiffness = 380f
            dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
        }
        addUpdateListener { _, value, _ ->
            currentSizePx = value
            invalidate()
        }
    }

    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E610141C")
    }
    private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#4FC3F7")
    }
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F8FAFC")
        textSize = 36f
        typeface = runCatching { ResourcesCompat.getFont(context, R.font.inter_medium) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    }
    private val pawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7")
    }
    private val pillRect = RectF()

    init {
        isClickable = false
        isFocusable = false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun triggerInteraction(
        mode: InteractionMode,
        perchCx: Float,
        perchCy: Float,
        perchSizePx: Float,
        petCount: Int = 0,
        speechLine: String = "",
        onFinished: (() -> Unit)? = null,
    ) {
        if (mode == InteractionMode.IDLE) return
        cancelChoreography(notifyComplete = false)

        val dp = resources.displayMetrics.density
        originCx = perchCx.coerceAtLeast(36f * dp)
        originCy = perchCy.coerceAtLeast(36f * dp)
        originSizePx = perchSizePx.coerceAtLeast(36f * dp)
        targetEnlargedPx = when (mode) {
            InteractionMode.PET -> 126f * dp
            InteractionMode.COTTONBALL -> 122f * dp
            InteractionMode.WALK -> 118f * dp
            InteractionMode.WOOF -> 120f * dp
            InteractionMode.IDLE -> originSizePx
        }

        activeMode = mode
        isChoreographing = true
        elapsedSec = 0f
        phase = 0f
        facingRight = true
        walkBarkFired = false
        pawDropAccum = 0f
        bounceCount = 0
        pawMarks.clear()
        heartParticles.clear()
        sparkles.clear()
        onCompleteCallback = onFinished

        shiroCx = originCx
        shiroCy = originCy
        currentSizePx = originSizePx
        sizeHolder.value = originSizePx

        pillAlpha = 1f
        when (mode) {
            InteractionMode.PET -> {
                totalDurationSec = 2.0f
                pillText = "\u2665 Shiro happiness +1 (Pets: $petCount)"
                audioPool?.playHappy()
                ShiroSoundEngine.triggerHaptic(context, 28L, 140)
                repeat(8) { i ->
                    heartParticles.add(
                        HeartParticle(
                            x = originCx + 44f * dp + (i - 3.5f) * 14f * dp,
                            y = originCy + 24f * dp,
                            vx = (i - 3.5f) * 28f * dp,
                            vy = -(75f + (i % 3) * 32f) * dp,
                            alpha = 1f,
                            r = (11f + (i % 3) * 3f) * dp,
                        ),
                    )
                }
            }
            InteractionMode.WALK -> {
                totalDurationSec = 3.2f
                pillText = "\uD83D\uDC3E Shiro is out for a walk!"
                ShiroSoundEngine.triggerHaptic(context, 18L, 100)
            }
            InteractionMode.COTTONBALL -> {
                totalDurationSec = 2.75f
                pillText = "\u2601\uFE0F WATAGASHI! Cottonball spin!"
                cottonVx = 560f * dp
                cottonVy = 460f * dp
                audioPool?.playHappy(1.18f)
                ShiroSoundEngine.triggerHaptic(context, 32L, 150)
            }
            InteractionMode.WOOF -> {
                totalDurationSec = 1.9f
                pillText = speechLine.ifEmpty { "Woof! \uD83D\uDC3E" }
                audioPool?.playBark()
                ShiroSoundEngine.triggerHaptic(context, 25L, 140)
            }
            InteractionMode.IDLE -> Unit
        }
        lastPillMessage = pillText

        if (staticMode) {
            // Static frame snap for e-ink displays
            currentSizePx = targetEnlargedPx
            shiroCx = originCx + 48f * dp
            shiroCy = originCy + 48f * dp
            invalidate()
            postDelayed({
                cancelChoreography(notifyComplete = true)
            }, 900L)
            return
        }

        sizeSpring.animateToFinalPosition(targetEnlargedPx)
        lastFrameMs = System.currentTimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 48L)) / 1000f
                lastFrameMs = now
                stepStage(dt)
                invalidate()
            }
            start()
        }
    }

    /**
     * Deterministic physics & choreography stepper (also directly verifiable in Robolectric tests).
     */
    fun stepStage(dt: Float) {
        if (!isChoreographing) return
        elapsedSec += dt
        phase += dt * 7.2f

        val dp = resources.displayMetrics.density
        val w = width.toFloat().coerceAtLeast(360f * dp)
        val h = height.toFloat().coerceAtLeast(700f * dp)
        val returning = elapsedSec >= totalDurationSec - 0.36f

        if (returning) {
            if (sizeSpring.spring.finalPosition != originSizePx) {
                sizeSpring.animateToFinalPosition(originSizePx)
            }
            // Smoothly glide back to top-left perch
            shiroCx += (originCx - shiroCx) * (dt * 11f).coerceIn(0f, 1f)
            shiroCy += (originCy - shiroCy) * (dt * 11f).coerceIn(0f, 1f)
            pillAlpha = ((totalDurationSec - elapsedSec) / 0.36f).coerceIn(0f, 1f)
        } else {
            when (activeMode) {
                InteractionMode.PET, InteractionMode.WOOF -> {
                    val stageX = originCx + 44f * dp
                    val stageY = originCy + 44f * dp
                    shiroCx += (stageX - shiroCx) * (dt * 10f).coerceIn(0f, 1f)
                    shiroCy += (stageY - shiroCy) * (dt * 10f).coerceIn(0f, 1f)
                }
                InteractionMode.WALK -> {
                    val destX = (w * 0.72f).coerceAtLeast(originCx + 120f * dp)
                    val destY = (originCy + 96f * dp).coerceAtMost(h * 0.42f)
                    when {
                        elapsedSec < 1.15f -> {
                            val t = (elapsedSec / 1.15f).coerceIn(0f, 1f)
                            facingRight = true
                            shiroCx = originCx + (destX - originCx) * t
                            shiroCy = originCy + (destY - originCy) * kotlin.math.min(1f, t * 1.8f)
                        }
                        elapsedSec < 1.75f -> {
                            facingRight = false
                            if (!walkBarkFired) {
                                walkBarkFired = true
                                pillText = "Woof! \uD83D\uDC3E"
                                lastPillMessage = pillText
                                audioPool?.playBark(1.12f)
                                ShiroSoundEngine.triggerHaptic(context, 24L, 140)
                            }
                        }
                        else -> {
                            val t = ((elapsedSec - 1.75f) / ((totalDurationSec - 0.36f) - 1.75f)).coerceIn(0f, 1f)
                            facingRight = false
                            shiroCx = destX + (originCx - destX) * t
                            shiroCy = destY + (originCy - destY) * t
                        }
                    }
                    pawDropAccum += dt
                    if (pawDropAccum >= 0.14f) {
                        pawDropAccum = 0f
                        pawMarks.add(PawMark(shiroCx, shiroCy + currentSizePx * 0.28f, alpha = 0.85f))
                    }
                }
                InteractionMode.COTTONBALL -> {
                    shiroCx += cottonVx * dt
                    shiroCy += cottonVy * dt
                    val pad = currentSizePx * 0.36f + 12f * dp
                    val topBound = originCy.coerceAtLeast(pad)
                    val bottomBound = (h - 120f * dp).coerceAtLeast(topBound + 120f * dp)
                    var bounced = false
                    if (shiroCx < pad) {
                        shiroCx = pad
                        cottonVx = abs(cottonVx)
                        bounced = true
                    } else if (shiroCx > w - pad) {
                        shiroCx = w - pad
                        cottonVx = -abs(cottonVx)
                        bounced = true
                    }
                    if (shiroCy < topBound) {
                        shiroCy = topBound
                        cottonVy = abs(cottonVy)
                        bounced = true
                    } else if (shiroCy > bottomBound) {
                        shiroCy = bottomBound
                        cottonVy = -abs(cottonVy)
                        bounced = true
                    }
                    if (bounced) {
                        bounceCount++
                        ShiroSoundEngine.triggerHaptic(context, 14L, 95)
                    }
                    pawDropAccum += dt
                    if (pawDropAccum >= 0.055f) {
                        pawDropAccum = 0f
                        sparkles.add(SparkTrail(shiroCx, shiroCy, alpha = 1f, r = 8f * dp))
                    }
                }
                InteractionMode.IDLE -> Unit
            }
        }

        // Update particles
        val pIter = pawMarks.iterator()
        while (pIter.hasNext()) {
            val m = pIter.next()
            m.alpha -= dt * 0.52f
            if (m.alpha <= 0f) pIter.remove()
        }
        val hIter = heartParticles.iterator()
        while (hIter.hasNext()) {
            val hp = hIter.next()
            hp.x += hp.vx * dt
            hp.y += hp.vy * dt
            hp.alpha -= dt * 0.58f
            if (hp.alpha <= 0f) hIter.remove()
        }
        val sIter = sparkles.iterator()
        while (sIter.hasNext()) {
            val sp = sIter.next()
            sp.alpha -= dt * 1.4f
            if (sp.alpha <= 0f) sIter.remove()
        }

        if (elapsedSec >= totalDurationSec) {
            cancelChoreography(notifyComplete = true)
        }
    }

    fun cancelChoreography(notifyComplete: Boolean = false) {
        animator?.cancel()
        animator = null
        sizeSpring.cancel()
        val cb = onCompleteCallback
        onCompleteCallback = null
        activeMode = InteractionMode.IDLE
        isChoreographing = false
        pawMarks.clear()
        heartParticles.clear()
        sparkles.clear()
        pillAlpha = 0f
        invalidate()
        if (notifyComplete) cb?.invoke()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isChoreographing || activeMode == InteractionMode.IDLE) return

        // Fading paw prints behind walking Shiro
        for (m in pawMarks) {
            pawPaint.alpha = (m.alpha * 170).toInt().coerceIn(0, 170)
            canvas.drawCircle(m.x, m.y, 6f, pawPaint)
        }
        for (sp in sparkles) {
            drawer.drawSparkle(canvas, sp.x, sp.y, sp.r, sp.alpha)
        }

        val state = when (activeMode) {
            InteractionMode.PET -> ShiroPuppyView.ShiroState.HAPPY_PET
            InteractionMode.WALK -> ShiroPuppyView.ShiroState.WALKING
            InteractionMode.COTTONBALL -> ShiroPuppyView.ShiroState.COTTONBALL
            InteractionMode.WOOF -> ShiroPuppyView.ShiroState.HAPPY_PET
            InteractionMode.IDLE -> ShiroPuppyView.ShiroState.IDLE
        }

        val squash = if (activeMode == InteractionMode.PET && !staticMode) {
            1f + 0.08f * sin(phase * 1.5f)
        } else {
            1f
        }
        drawer.drawPortrait(
            canvas = canvas,
            cx = shiroCx,
            cy = shiroCy,
            s = currentSizePx,
            phase = phase,
            state = state,
            staticMode = staticMode,
            facingRight = facingRight,
            showBone = false,
            squashX = squash,
            squashY = 2f - squash,
        )

        for (hp in heartParticles) {
            drawer.drawHeart(canvas, hp.x, hp.y, hp.r, hp.alpha)
        }

        if (pillAlpha > 0.02f && pillText.isNotEmpty() && width > 0) {
            drawGlassPill(canvas)
        }
    }

    private fun drawGlassPill(canvas: Canvas) {
        val dp = resources.displayMetrics.density
        pillTextPaint.textSize = 13f * dp
        val padH = 14f * dp
        val padV = 8f * dp
        val textW = pillTextPaint.measureText(pillText)
        val pillW = (textW + padH * 2f).coerceAtMost(width - 24f * dp)
        val pillH = 34f * dp

        val desiredX = (shiroCx + currentSizePx * 0.42f).coerceAtMost(width - pillW - 12f * dp).coerceAtLeast(12f * dp)
        val desiredY = (shiroCy - pillH * 0.5f).coerceIn(16f * dp, height - pillH - 24f * dp)
        pillRect.set(desiredX, desiredY, desiredX + pillW, desiredY + pillH)

        val a = (pillAlpha * 240).toInt().coerceIn(0, 240)
        pillBgPaint.alpha = a
        pillBorderPaint.alpha = (pillAlpha * 180).toInt().coerceIn(0, 180)
        pillTextPaint.alpha = (pillAlpha * 255).toInt().coerceIn(0, 255)

        val r = pillH * 0.5f
        canvas.drawRoundRect(pillRect, r, r, pillBgPaint)
        canvas.drawRoundRect(pillRect, r, r, pillBorderPaint)
        val fm = pillTextPaint.fontMetrics
        val textBaseline = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(pillText, pillRect.left + padH, textBaseline, pillTextPaint)
    }

    override fun onDetachedFromWindow() {
        cancelChoreography(notifyComplete = false)
        super.onDetachedFromWindow()
    }
}
