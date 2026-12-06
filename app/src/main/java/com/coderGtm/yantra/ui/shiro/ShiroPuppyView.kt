package com.coderGtm.yantra.ui.shiro

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom 60 FPS procedural Bezier Canvas Shiro puppy mascot with SpringAnimation squash/stretch,
 * breathing, blinking eyes, wagging tail, #4FC3F7 collar + gold tag, and interactive moods.
 * Respects [staticMode] cleanly for e-ink / reduced-motion displays.
 */
class ShiroPuppyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    enum class ShiroState {
        IDLE,
        HAPPY_PET,
        COTTONBALL,
        WALKING,
    }

    private data class FloatingHeart(
        var xNorm: Float,
        var yNorm: Float,
        var alpha: Float,
        var sizeFrac: Float,
        var drift: Float,
    )

    var state: ShiroState = ShiroState.IDLE
        private set

    var staticMode: Boolean = false
        set(value) {
            field = value
            if (value) {
                animator?.cancel()
                invalidate()
            } else if (isAttachedToWindow) {
                startLoop()
            }
        }

    var onPuppyTapped: (() -> Unit)? = null

    private var phase: Float = 0f
    private var walkOffsetX: Float = 0f
    private var happyTimer: Float = 0f
    private var showBone: Boolean = false

    private val hearts = mutableListOf<FloatingHeart>()

    private val furPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFDF7")
        style = Paint.Style.FILL
    }
    private val furShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EFECE6")
        style = Paint.Style.FILL
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D7CCC8")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#33000000")
        style = Paint.Style.FILL
    }
    private val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FC3F7")
        style = Paint.Style.FILL
    }
    private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        style = Paint.Style.FILL
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1D1B1A")
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val happyEyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1D1B1A")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val blushPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#99FF8A9E")
        style = Paint.Style.FILL
    }
    private val tonguePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6B81")
        style = Paint.Style.FILL
    }
    private val heartPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF5C8D")
        style = Paint.Style.FILL
    }
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD54F")
        style = Paint.Style.FILL
    }
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFF3E0")
        style = Paint.Style.FILL
    }

    private val workPath = Path()
    private val workRect = RectF()
    private var animator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L

    private val scaleXSpring = SpringAnimation(this, DynamicAnimation.SCALE_X, 1f).apply {
        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
    }
    private val scaleYSpring = SpringAnimation(this, DynamicAnimation.SCALE_Y, 1f).apply {
        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
    }

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            triggerPetBounce()
            onPuppyTapped?.invoke()
        }
    }

    fun setState(newState: ShiroState, withBone: Boolean = false) {
        state = newState
        showBone = withBone
        if (newState == ShiroState.HAPPY_PET) {
            happyTimer = 2.6f
            spawnHearts(5)
            triggerPetBounce()
        } else if (newState == ShiroState.COTTONBALL) {
            triggerPetBounce(0.84f, 1.16f)
        }
        invalidate()
    }

    fun triggerPetBounce(startScaleX: Float = 1.18f, startScaleY: Float = 0.85f) {
        if (staticMode) {
            invalidate()
            return
        }
        scaleXSpring.cancel()
        scaleYSpring.cancel()
        scaleX = startScaleX
        scaleY = startScaleY
        scaleXSpring.animateToFinalPosition(1f)
        scaleYSpring.animateToFinalPosition(1f)
    }

    fun spawnHearts(count: Int = 4) {
        repeat(count) { idx ->
            hearts.add(
                FloatingHeart(
                    xNorm = 0.32f + ((idx % 4) * 0.12f),
                    yNorm = 0.34f - (idx * 0.04f),
                    alpha = 1f,
                    sizeFrac = 0.045f + (idx % 2) * 0.015f,
                    drift = (idx - 1.5f) * 0.08f,
                ),
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!staticMode) {
            startLoop()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        scaleXSpring.cancel()
        scaleYSpring.cancel()
        super.onDetachedFromWindow()
    }

    private fun startLoop() {
        if (animator?.isRunning == true) return
        lastFrameMs = System.currentTimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 64L)) / 1000f
                lastFrameMs = now
                stepPhysics(dt)
                invalidate()
            }
            start()
        }
    }

    private fun stepPhysics(dt: Float) {
        val speed = when (state) {
            ShiroState.IDLE -> 2.4f
            ShiroState.HAPPY_PET -> 6.8f
            ShiroState.COTTONBALL -> 5.2f
            ShiroState.WALKING -> 5.6f
        }
        phase = (phase + dt * speed) % (200f * PI.toFloat())
        if (state == ShiroState.WALKING) {
            walkOffsetX = sin(phase * 0.45f) * 0.08f
        } else {
            walkOffsetX *= 0.88f
        }
        if (happyTimer > 0f) {
            happyTimer -= dt
            if (happyTimer <= 0f && state == ShiroState.HAPPY_PET) {
                state = ShiroState.IDLE
            }
        }
        val iter = hearts.iterator()
        while (iter.hasNext()) {
            val h = iter.next()
            h.yNorm -= dt * 0.24f
            h.xNorm += h.drift * dt * 0.35f
            h.alpha -= dt * 0.55f
            if (h.alpha <= 0f || h.yNorm < -0.1f) {
                iter.remove()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val s = minOf(w, h)
        val cx = w * 0.5f + walkOffsetX * s
        val cy = h * 0.54f
        outlinePaint.strokeWidth = (s * 0.018f).coerceAtLeast(1.5f)
        happyEyePaint.strokeWidth = (s * 0.022f).coerceAtLeast(2f)

        val breath = if (staticMode) 0f else sin(phase) * 0.032f
        val trotBob = if (state == ShiroState.WALKING && !staticMode) kotlin.math.abs(sin(phase * 1.3f)) * s * 0.045f else 0f

        // Ground shadow
        val shadowW = s * 0.26f * (1f - trotBob / (s * 0.35f))
        workRect.set(cx - shadowW, cy + s * 0.24f, cx + shadowW, cy + s * 0.31f)
        canvas.drawOval(workRect, shadowPaint)

        if (state == ShiroState.COTTONBALL) {
            drawCottonballShiro(canvas, cx, cy, s)
            drawFloatingHearts(canvas, w, h, s)
            return
        }

        // Tail wag (drawn behind body)
        val wagFreq = if (state == ShiroState.HAPPY_PET) 2.2f else 1.4f
        val tailSwing = if (staticMode) 0.15f else sin(phase * wagFreq) * (if (state == ShiroState.HAPPY_PET) 0.55f else 0.32f)
        drawWaggingTail(canvas, cx, cy - trotBob, s, tailSwing)

        // Body (fluffy cloud silhouette with breathing squash/stretch)
        canvas.save()
        canvas.translate(cx, cy - trotBob)
        canvas.scale(1f + breath * 0.6f, 1f - breath * 0.6f)

        val bodyRx = s * 0.22f
        val bodyRy = s * 0.19f
        workRect.set(-bodyRx, -bodyRy * 0.15f, bodyRx, bodyRy * 1.45f)
        canvas.drawRoundRect(workRect, s * 0.14f, s * 0.14f, furShadowPaint)
        canvas.drawRoundRect(workRect, s * 0.14f, s * 0.14f, outlinePaint)

        // Legs (trotting when WALKING)
        val legStep = if (state == ShiroState.WALKING && !staticMode) sin(phase * 2.0f) * s * 0.04f else 0f
        drawPaw(canvas, -s * 0.11f + legStep, s * 0.22f, s)
        drawPaw(canvas, s * 0.11f - legStep, s * 0.22f, s)

        // Collar (#4FC3F7) + Gold Tag (#FFD54F)
        workRect.set(-s * 0.145f, -s * 0.025f, s * 0.145f, s * 0.045f)
        canvas.drawRoundRect(workRect, s * 0.03f, s * 0.03f, collarPaint)
        canvas.drawCircle(0f, s * 0.062f, s * 0.034f, tagPaint)
        canvas.drawCircle(-s * 0.01f, s * 0.052f, s * 0.009f, glintPaint)

        // Floppy fluffy ears (subtle ear bounce)
        val earBob = if (staticMode) 0f else sin(phase * 1.1f) * 6f
        drawEar(canvas, -s * 0.175f, -s * 0.19f, s, -28f - earBob, mirror = false)
        drawEar(canvas, s * 0.175f, -s * 0.19f, s, 28f + earBob, mirror = true)

        // Big fluffy cloud head
        val headY = -s * 0.14f
        canvas.drawCircle(-s * 0.12f, headY + s * 0.02f, s * 0.12f, furPaint)
        canvas.drawCircle(s * 0.12f, headY + s * 0.02f, s * 0.12f, furPaint)
        canvas.drawCircle(0f, headY - s * 0.03f, s * 0.155f, furPaint)
        workRect.set(-s * 0.20f, headY - s * 0.145f, s * 0.20f, headY + s * 0.135f)
        canvas.drawRoundRect(workRect, s * 0.16f, s * 0.15f, furPaint)
        canvas.drawRoundRect(workRect, s * 0.16f, s * 0.15f, outlinePaint)

        // Rosy blush cheeks
        if (state == ShiroState.HAPPY_PET) {
            canvas.drawOval(RectF(-s * 0.15f, headY + s * 0.01f, -s * 0.08f, headY + s * 0.055f), blushPaint)
            canvas.drawOval(RectF(s * 0.08f, headY + s * 0.01f, s * 0.15f, headY + s * 0.055f), blushPaint)
        }

        // Expressive Eyes (blink periodically, happy crescent on pet)
        val blinkCycle = phase % 9.5f
        val isBlinking = !staticMode && blinkCycle > 9.15f
        val leftEyeX = -s * 0.072f
        val rightEyeX = s * 0.072f
        val eyeY = headY - s * 0.02f

        if (state == ShiroState.HAPPY_PET) {
            drawHappyCrescentEye(canvas, leftEyeX, eyeY, s * 0.032f)
            drawHappyCrescentEye(canvas, rightEyeX, eyeY, s * 0.032f)
        } else if (isBlinking) {
            canvas.drawLine(leftEyeX - s * 0.025f, eyeY, leftEyeX + s * 0.025f, eyeY, happyEyePaint)
            canvas.drawLine(rightEyeX - s * 0.025f, eyeY, rightEyeX + s * 0.025f, eyeY, happyEyePaint)
        } else {
            val eyeR = s * 0.026f
            canvas.drawCircle(leftEyeX, eyeY, eyeR, eyePaint)
            canvas.drawCircle(rightEyeX, eyeY, eyeR, eyePaint)
            canvas.drawCircle(leftEyeX - eyeR * 0.35f, eyeY - eyeR * 0.35f, eyeR * 0.35f, glintPaint)
            canvas.drawCircle(rightEyeX - eyeR * 0.35f, eyeY - eyeR * 0.35f, eyeR * 0.35f, glintPaint)
        }

        // Cute button nose + puppy smile + tongue
        val noseY = headY + s * 0.025f
        canvas.drawOval(RectF(-s * 0.024f, noseY - s * 0.014f, s * 0.024f, noseY + s * 0.014f), eyePaint)

        if (state == ShiroState.HAPPY_PET) {
            // Happy open mouth + pink tongue
            canvas.drawOval(RectF(-s * 0.022f, noseY + s * 0.022f, s * 0.022f, noseY + s * 0.07f), tonguePaint)
        }
        happyEyePaint.strokeWidth = (s * 0.014f).coerceAtLeast(1.4f)
        workPath.reset()
        workPath.moveTo(-s * 0.038f, noseY + s * 0.032f)
        workPath.quadTo(-s * 0.018f, noseY + s * 0.056f, 0f, noseY + s * 0.024f)
        workPath.quadTo(s * 0.018f, noseY + s * 0.056f, s * 0.038f, noseY + s * 0.032f)
        canvas.drawPath(workPath, happyEyePaint)

        if (showBone) {
            drawDetonatorBone(canvas, s * 0.07f, noseY + s * 0.04f, s * 0.14f)
        }

        canvas.restore()

        // Scrolling paw prints in WALKING mode
        if (state == ShiroState.WALKING && !staticMode) {
            drawWalkingPrints(canvas, cx, cy + s * 0.34f, s)
        }

        drawFloatingHearts(canvas, w, h, s)
    }

    private fun drawCottonballShiro(canvas: Canvas, cx: Float, cy: Float, s: Float) {
        val spinDeg = if (staticMode) 0f else (phase * 58f) % 360f
        canvas.save()
        canvas.translate(cx, cy - s * 0.02f)
        canvas.rotate(spinDeg)

        val puffR = s * 0.24f
        // 8 scalloped cotton-candy lobes
        for (i in 0 until 8) {
            val ang = (i * 45.0) * PI / 180.0
            val lx = (cos(ang) * puffR * 0.56f).toFloat()
            val ly = (sin(ang) * puffR * 0.56f).toFloat()
            canvas.drawCircle(lx, ly, puffR * 0.52f, furPaint)
        }
        canvas.drawCircle(0f, 0f, puffR * 0.85f, furPaint)
        canvas.drawCircle(0f, 0f, puffR * 0.96f, outlinePaint)
        canvas.restore()

        // Cute upright face overlay inside spinning puff
        val bobY = cy - s * 0.02f + (if (staticMode) 0f else sin(phase * 2f) * s * 0.015f)
        drawHappyCrescentEye(canvas, cx - s * 0.065f, bobY - s * 0.02f, s * 0.028f)
        drawHappyCrescentEye(canvas, cx + s * 0.065f, bobY - s * 0.02f, s * 0.028f)
        canvas.drawOval(RectF(cx - s * 0.14f, bobY, cx - s * 0.075f, bobY + s * 0.04f), blushPaint)
        canvas.drawOval(RectF(cx + s * 0.075f, bobY, cx + s * 0.14f, bobY + s * 0.04f), blushPaint)
        canvas.drawOval(RectF(cx - s * 0.02f, bobY + s * 0.01f, cx + s * 0.02f, bobY + s * 0.035f), eyePaint)

        // Orbiting gold sparkles
        if (!staticMode) {
            for (k in 0..3) {
                val a = phase * 1.4f + k * (PI.toFloat() / 2f)
                val sx = cx + cos(a) * s * 0.34f
                val sy = cy - s * 0.02f + sin(a) * s * 0.30f
                drawSparkle(canvas, sx, sy, s * 0.024f)
            }
        }
    }

    private fun drawWaggingTail(canvas: Canvas, cx: Float, cy: Float, s: Float, swingRad: Float) {
        canvas.save()
        canvas.translate(cx - s * 0.19f, cy + s * 0.08f)
        canvas.rotate(Math.toDegrees(swingRad.toDouble()).toFloat() - 25f)
        workPath.reset()
        workPath.moveTo(0f, 0f)
        workPath.quadTo(-s * 0.14f, -s * 0.04f, -s * 0.11f, -s * 0.15f)
        workPath.quadTo(-s * 0.03f, -s * 0.17f, -s * 0.02f, -s * 0.04f)
        workPath.close()
        canvas.drawPath(workPath, furShadowPaint)
        canvas.drawPath(workPath, outlinePaint)
        canvas.restore()
    }

    private fun drawEar(canvas: Canvas, x: Float, y: Float, s: Float, deg: Float, mirror: Boolean) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(deg)
        val dir = if (mirror) 1f else -1f
        workRect.set(-s * 0.055f, -s * 0.095f, s * 0.055f, s * 0.055f)
        canvas.drawOval(workRect, furShadowPaint)
        canvas.drawOval(workRect, outlinePaint)
        canvas.drawCircle(dir * s * 0.01f, -s * 0.02f, s * 0.024f, blushPaint)
        canvas.restore()
    }

    private fun drawPaw(canvas: Canvas, x: Float, y: Float, s: Float) {
        workRect.set(x - s * 0.06f, y - s * 0.04f, x + s * 0.06f, y + s * 0.042f)
        canvas.drawOval(workRect, furPaint)
        canvas.drawOval(workRect, outlinePaint)
    }

    private fun drawHappyCrescentEye(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        workPath.reset()
        workPath.moveTo(cx - radius, cy + radius * 0.25f)
        workPath.quadTo(cx, cy - radius * 0.9f, cx + radius, cy + radius * 0.25f)
        canvas.drawPath(workPath, happyEyePaint)
    }

    private fun drawWalkingPrints(canvas: Canvas, cx: Float, y: Float, s: Float) {
        val prevColor = shadowPaint.color
        for (i in 0..3) {
            val offset = ((phase * 0.22f + i * 0.25f) % 1f)
            val px = cx + s * 0.24f - offset * s * 0.48f
            val alpha = ((1f - offset) * 140).toInt().coerceIn(0, 140)
            shadowPaint.color = Color.argb(alpha, 79, 195, 247)
            canvas.drawCircle(px, y + (if (i % 2 == 0) -s * 0.015f else s * 0.015f), s * 0.018f, shadowPaint)
        }
        shadowPaint.color = prevColor
    }

    private fun drawFloatingHearts(canvas: Canvas, w: Float, h: Float, s: Float) {
        for (heart in hearts) {
            heartPaint.alpha = (heart.alpha * 255).toInt().coerceIn(0, 255)
            val hx = heart.xNorm * w
            val hy = heart.yNorm * h
            val r = heart.sizeFrac * s
            workPath.reset()
            workPath.moveTo(hx, hy + r * 0.8f)
            workPath.cubicTo(hx - r * 1.4f, hy - r * 0.2f, hx - r * 0.6f, hy - r * 1.2f, hx, hy - r * 0.35f)
            workPath.cubicTo(hx + r * 0.6f, hy - r * 1.2f, hx + r * 1.4f, hy - r * 0.2f, hx, hy + r * 0.8f)
            canvas.drawPath(workPath, heartPaint)
        }
        heartPaint.alpha = 255
    }

    private fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        workPath.reset()
        workPath.moveTo(cx, cy - r)
        workPath.lineTo(cx + r * 0.3f, cy - r * 0.3f)
        workPath.lineTo(cx + r, cy)
        workPath.lineTo(cx + r * 0.3f, cy + r * 0.3f)
        workPath.lineTo(cx, cy + r)
        workPath.lineTo(cx - r * 0.3f, cy + r * 0.3f)
        workPath.lineTo(cx - r, cy)
        workPath.lineTo(cx - r * 0.3f, cy - r * 0.3f)
        workPath.close()
        canvas.drawPath(workPath, sparkPaint)
    }

    private fun drawDetonatorBone(canvas: Canvas, x: Float, y: Float, len: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(14f)
        val r = len * 0.16f
        canvas.drawRect(-len * 0.35f, -r * 0.55f, len * 0.35f, r * 0.55f, bonePaint)
        canvas.drawCircle(-len * 0.35f, -r * 0.55f, r, bonePaint)
        canvas.drawCircle(-len * 0.35f, r * 0.55f, r, bonePaint)
        canvas.drawCircle(len * 0.35f, -r * 0.55f, r, bonePaint)
        canvas.drawCircle(len * 0.35f, r * 0.55f, r, bonePaint)
        canvas.restore()
    }
}
