package com.coderGtm.yantra.secret

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.google.android.material.button.MaterialButton
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Secret Command 2 (`blackhole`): Event horizon vortex pulls visible console fragments along a
 * glowing logarithmic spiral + sub-bass boom + haptic shudder, then clears console on exit.
 */
class BlackHoleOverlayDialogFragment : DialogFragment() {

    private var vortexView: BlackHoleVortexCanvasView? = null
    var onSwallowCompleted: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Shiro_FullScreenDialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val app = requireActivity().application as YantraApplication
        val lines = arguments?.getStringArrayList(ARG_LINES)?.takeIf { it.isNotEmpty() }
            ?: arrayListOf("\$shiro> blackhole", "SINGULARITY DETECTED", "Swallowing scrollback buffer...")

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.BLACK)
        }
        val view = BlackHoleVortexCanvasView(ctx).apply {
            staticMode = app.prefs.disableBlinkingCursor
            setLines(lines)
            onCollapseFinished = {
                onSwallowCompleted?.invoke()
                if (isAdded) dismissAllowingStateLoss()
            }
        }
        vortexView = view
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val skipBtn = MaterialButton(ctx).apply {
            text = "Close"
            setOnClickListener {
                onSwallowCompleted?.invoke()
                dismissAllowingStateLoss()
            }
        }
        root.addView(
            skipBtn,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, (36 * resources.displayMetrics.density).toInt(), (18 * resources.displayMetrics.density).toInt(), 0)
            },
        )
        return root
    }

    override fun onResume() {
        super.onResume()
        ShiroSoundEngine.playSubBassBoom(false)
        ShiroSoundEngine.triggerHaptic(requireContext(), 120L, 220)
        vortexView?.startCollapse()
    }

    override fun onPause() {
        vortexView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroyView() {
        vortexView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        vortexView = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "BlackHoleOverlayDialog"
        private const val ARG_LINES = "lines"

        fun newInstance(snapshotLines: List<String>): BlackHoleOverlayDialogFragment {
            return BlackHoleOverlayDialogFragment().apply {
                arguments = bundleOf(ARG_LINES to ArrayList(snapshotLines.takeLast(14)))
            }
        }
    }
}

class BlackHoleVortexCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class SpiralToken(
        val text: String,
        var angle: Float,
        var radiusFrac: Float,
        var speed: Float,
        var scale: Float = 1f,
    )

    var staticMode: Boolean = false
    var onCollapseFinished: (() -> Unit)? = null

    private val tokens = mutableListOf<SpiralToken>()
    private var animator: ValueAnimator? = null
    private var progress: Float = 0f

    private val bgPaint = Paint().apply { color = Color.BLACK }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val tokenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFE0B2")
        textSize = 32f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun setLines(lines: List<String>) {
        tokens.clear()
        lines.forEachIndexed { idx, line ->
            tokens.add(
                SpiralToken(
                    text = line.trim().take(28).ifEmpty { "\$shiro>" },
                    angle = (idx * 0.85f) + Random.nextFloat() * 0.4f,
                    radiusFrac = 0.25f + (idx.toFloat() / lines.size.coerceAtLeast(1)) * 0.55f,
                    speed = 3.2f + (idx % 3) * 0.9f,
                ),
            )
        }
    }

    fun startCollapse() {
        if (staticMode) {
            progress = 1f
            onCollapseFinished?.invoke()
            return
        }
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2800L
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
                if (progress >= 0.995f) {
                    animator?.cancel()
                    onCollapseFinished?.invoke()
                }
            }
            start()
        }
    }

    fun stopLoop() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = minOf(w, h) * 0.55f

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Glowing accretion disk
        val diskRadius = maxR * (0.48f + 0.14f * sin(progress * PI.toFloat()))
        ringPaint.shader = RadialGradient(
            cx, cy, diskRadius.coerceAtLeast(10f),
            intArrayOf(
                Color.BLACK,
                Color.parseColor("#FF6D00"),
                Color.parseColor("#7C4DFF"),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0.28f, 0.46f, 0.70f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, diskRadius, ringPaint)

        // Spiraling console text pulled into singularity
        val sinkFactor = (1f - progress).coerceIn(0f, 1f)
        for (tok in tokens) {
            val theta = tok.angle + progress * tok.speed * 3.8f
            val r = tok.radiusFrac * maxR * sinkFactor
            val px = cx + cos(theta) * r
            val py = cy + sin(theta) * r
            val rotDeg = Math.toDegrees(atan2((py - cy).toDouble(), (px - cx).toDouble())).toFloat()

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(rotDeg + progress * 180f)
            canvas.scale(sinkFactor.coerceAtLeast(0.05f), sinkFactor.coerceAtLeast(0.05f))
            tokenPaint.alpha = (sinkFactor * 255).toInt().coerceIn(0, 255)
            canvas.drawText(tok.text, 0f, 0f, tokenPaint)
            canvas.restore()
        }

        // Event horizon black core
        val coreR = (minOf(w, h) * 0.14f) * (1f + progress * 0.25f)
        canvas.drawCircle(cx, cy, coreR, horizonPaint)
    }
}
