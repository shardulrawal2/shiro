package com.coderGtm.yantra.ui.matrix

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogMatrixOverlayBinding
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Full-screen interactive Matrix Digital Rain dialog with multi-depth phosphor columns,
 * touch ripple deflection waves, finger haptics, and procedural 128 BPM cyberpunk soundtrack.
 */
class MatrixOverlayDialogFragment : DialogFragment() {

    private var _binding: DialogMatrixOverlayBinding? = null
    private val binding get() = _binding!!

    private var audioEngine: MatrixAudioEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Shiro_FullScreenDialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogMatrixOverlayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs

        ViewCompat.setOnApplyWindowInsetsListener(binding.matrixHudBar) { hud, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            hud.setPadding(16 + bars.left, 16 + bars.top, 16 + bars.right, 16)
            insets
        }

        binding.matrixCanvasView.staticMode = prefs.disableBlinkingCursor
        audioEngine = MatrixAudioEngine(requireContext())

        fun updateSoundButton() {
            binding.matrixSoundBtn.text = if (prefs.matrixMuted) "Sound Off" else "Sound On"
        }
        updateSoundButton()

        binding.matrixSoundBtn.setOnClickListener {
            prefs.matrixMuted = !prefs.matrixMuted
            audioEngine?.setMuted(prefs.matrixMuted)
            updateSoundButton()
        }
        binding.matrixExitBtn.setOnClickListener { dismiss() }
    }

    override fun onResume() {
        super.onResume()
        val prefs = (requireActivity().application as YantraApplication).prefs
        audioEngine?.start(prefs.matrixMuted)
        _binding?.matrixCanvasView?.startLoop()
    }

    override fun onPause() {
        _binding?.matrixCanvasView?.stopLoop()
        audioEngine?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        _binding?.matrixCanvasView?.stopLoop()
        audioEngine?.stop()
        audioEngine = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "MatrixOverlayDialog"
    }
}

class MatrixInteractiveCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class RainColumn(
        var x: Float,
        var y: Float,
        var speedPxPerSec: Float,
        var trailLen: Int,
        var depthLayer: Int, // 0=far dim, 1=mid, 2=near bright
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
        set(value) {
            field = value
            if (value) stopLoop()
            invalidate()
        }

    private val glyphs = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789SHIRO".toCharArray()
    private val columns = mutableListOf<RainColumn>()
    private val ripples = mutableListOf<RippleWave>()

    private var animator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L
    private var lastHapticMs: Long = 0L
    private var frameCount = 0

    private val bgFadePaint = Paint().apply { color = Color.BLACK }
    private val charPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.parseColor("#00F5D4")
    }

    fun startLoop() {
        if (staticMode || animator?.isRunning == true) return
        lastFrameMs = System.currentTimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 50L)) / 1000f
                lastFrameMs = now
                step(dt)
                invalidate()
            }
            start()
        }
    }

    fun stopLoop() {
        animator?.cancel()
        animator = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildColumns(w, h)
    }

    private fun rebuildColumns(w: Int, h: Int) {
        columns.clear()
        if (w <= 0 || h <= 0) return
        val spacing = 26f
        val count = (w / spacing).toInt().coerceIn(20, 64)
        for (i in 0 until count) {
            val layer = i % 3
            val speed = when (layer) {
                0 -> Random.nextFloat() * 140f + 160f
                1 -> Random.nextFloat() * 190f + 240f
                else -> Random.nextFloat() * 230f + 330f
            }
            columns.add(
                RainColumn(
                    x = i * (w.toFloat() / count) + 6f,
                    y = -Random.nextFloat() * h,
                    speedPxPerSec = speed,
                    trailLen = Random.nextInt(10, 22),
                    depthLayer = layer,
                    charOffset = Random.nextInt(glyphs.size),
                ),
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                ripples.add(RippleWave(event.x, event.y, radius = 12f, alpha = 1f))
                if (ripples.size > 16) ripples.removeAt(0)
                deflectColumnsNear(event.x, event.y)
                val now = System.currentTimeMillis()
                if (now - lastHapticMs > 75L) {
                    lastHapticMs = now
                    ShiroSoundEngine.triggerHaptic(context, 12L, 80)
                }
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun deflectColumnsNear(tx: Float, ty: Float) {
        for (col in columns) {
            val dx = col.x - tx
            val dy = col.y - ty
            val dist = hypot(dx, dy)
            if (dist < 220f && dist > 1f) {
                val force = (1f - dist / 220f) * 32f
                col.xDeflect = (dx / dist) * force
            }
        }
    }

    private fun step(dt: Float) {
        val h = height.toFloat().coerceAtLeast(800f)
        frameCount++
        for (col in columns) {
            col.y += col.speedPxPerSec * dt
            col.xDeflect *= 0.90f
            if (frameCount % 4 == 0) {
                col.charOffset = (col.charOffset + 1) % glyphs.size
            }
            if (col.y - col.trailLen * 28f > h) {
                col.y = -Random.nextFloat() * h * 0.45f
            }
        }

        val rIter = ripples.iterator()
        while (rIter.hasNext()) {
            val wave = rIter.next()
            wave.radius += 540f * dt
            wave.alpha -= 1.45f * dt
            if (wave.alpha <= 0f) rIter.remove()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (columns.isEmpty()) rebuildColumns(width, height)

        canvas.drawRect(0f, 0f, w, h, bgFadePaint)

        for (col in columns) {
            val textSize = when (col.depthLayer) {
                0 -> 20f
                1 -> 27f
                else -> 34f
            }
            val rowStep = textSize * 1.05f
            val baseAlpha = when (col.depthLayer) {
                0 -> 115
                1 -> 195
                else -> 255
            }
            charPaint.textSize = textSize
            val drawX = col.x + col.xDeflect

            for (t in 0 until col.trailLen) {
                val py = col.y - t * rowStep
                if (py < -textSize || py > h + textSize) continue

                val ch = glyphs[(col.charOffset + t * 7) % glyphs.size]
                val rippleBoost = ripples.any { r ->
                    val d = hypot(drawX - r.x, py - r.y)
                    kotlin.math.abs(d - r.radius) < 55f
                }

                if (rippleBoost) {
                    charPaint.color = Color.argb(255, 190, 255, 250)
                } else if (t == 0) {
                    charPaint.color = Color.argb(baseAlpha, 225, 255, 235)
                } else {
                    val decay = (1f - t.toFloat() / col.trailLen).coerceIn(0.08f, 1f)
                    val a = (baseAlpha * decay).toInt().coerceIn(12, 255)
                    charPaint.color = Color.argb(a, 0, 255, 70)
                }
                canvas.drawText(ch.toString(), drawX, py, charPaint)
            }
        }

        for (wave in ripples) {
            ripplePaint.alpha = (wave.alpha * 190).toInt().coerceIn(0, 255)
            canvas.drawCircle(wave.x, wave.y, wave.radius, ripplePaint)
        }
    }
}
