package com.coderGtm.yantra.secret

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.shiro.ShiroPuppyView
import com.google.android.material.button.MaterialButton
import kotlin.math.abs
import kotlin.random.Random

/**
 * Secret Command 1 (`gravity`): Accelerometer-driven 2D physics tumbling simulation where
 * visible terminal output lines detach into bouncy physical tiles tilting with the phone!
 */
class GravityChaosDialogFragment : DialogFragment(), SensorEventListener {

    private var physicsView: GravityChaosCanvasView? = null
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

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
        val resolved = ThemeRegistry.resolveActivePalette(app.prefs)

        val lines = arguments?.getStringArrayList(ARG_LINES)?.takeIf { it.isNotEmpty() }
            ?: arrayListOf("\$shiro> gravity", "Warning: Newton laws suspended!", "Tilt phone or drag cards!", "Shiro refuses to float!")

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(resolved.background)
        }

        val view = GravityChaosCanvasView(ctx).apply {
            setPalette(resolved.promptAccent, resolved.stdout)
            setInitialLines(lines)
            staticMode = app.prefs.disableBlinkingCursor
        }
        physicsView = view
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val shiroWatcher = ShiroPuppyView(ctx).apply {
            staticMode = app.prefs.disableBlinkingCursor
            setState(ShiroPuppyView.ShiroState.HAPPY_PET)
            onPuppyTapped = {
                view.impulseAll()
                ShiroSoundEngine.playShiroBark(false)
            }
        }
        root.addView(
            shiroWatcher,
            FrameLayout.LayoutParams(dp(84), dp(84)).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                setMargins(dp(16), 0, 0, dp(24))
            },
        )

        val restoreBtn = MaterialButton(ctx).apply {
            text = "Restore Gravity"
            setOnClickListener { dismiss() }
        }
        root.addView(
            restoreBtn,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(36), dp(18), 0)
            },
        )

        sensorManager = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        return root
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.let { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
        physicsView?.startLoop()
    }

    override fun onPause() {
        physicsView?.stopLoop()
        sensorManager?.unregisterListener(this)
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroyView() {
        physicsView?.stopLoop()
        sensorManager?.unregisterListener(this)
        ShiroSoundEngine.releaseAll()
        physicsView = null
        super.onDestroyView()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        if (ev.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            // Map phone tilt cleanly to screen 2D acceleration (x inverted, y downwards)
            val gx = -ev.values[0] * 145f
            val gy = (ev.values[1].coerceAtLeast(-2f)) * 145f + 220f
            physicsView?.setGravity(gx, gy)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val TAG = "GravityChaosDialog"
        private const val ARG_LINES = "lines"

        fun newInstance(snapshotLines: List<String>): GravityChaosDialogFragment {
            return GravityChaosDialogFragment().apply {
                arguments = bundleOf(ARG_LINES to ArrayList(snapshotLines.takeLast(14)))
            }
        }
    }
}

class GravityChaosCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class PhysicsBlock(
        val text: String,
        var x: Float,
        var y: Float,
        var w: Float,
        var h: Float,
        var vx: Float,
        var vy: Float,
        var angle: Float,
        var vAngle: Float,
    )

    var staticMode: Boolean = false
    private val blocks = mutableListOf<PhysicsBlock>()
    private var rawLines: List<String> = emptyList()
    private var initializedBounds = false

    private var gx: Float = 0f
    private var gy: Float = 980f
    private var animator: ValueAnimator? = null
    private var lastMs: Long = 0L

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF151C24.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4FC3F7.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        isFakeBoldText = true
    }
    private val workRect = RectF()

    fun setPalette(accent: Int, fg: Int) {
        borderPaint.color = accent
        textPaint.color = fg
    }

    fun setInitialLines(lines: List<String>) {
        rawLines = lines
        initializedBounds = false
    }

    fun setGravity(newGx: Float, newGy: Float) {
        gx = newGx
        gy = newGy
    }

    fun impulseAll() {
        for (b in blocks) {
            b.vy -= Random.nextFloat() * 650f + 350f
            b.vx += (Random.nextFloat() - 0.5f) * 500f
            b.vAngle = (Random.nextFloat() - 0.5f) * 140f
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!initializedBounds && w > 0 && h > 0) {
            spawnBlocks(w.toFloat(), h.toFloat())
        }
    }

    private fun spawnBlocks(w: Float, h: Float) {
        blocks.clear()
        initializedBounds = true
        rawLines.forEachIndexed { idx, line ->
            val label = line.trim().ifEmpty { "\$shiro>" }.take(44)
            val measuredW = (textPaint.measureText(label) + 42f).coerceIn(180f, w * 0.86f)
            val boxH = 68f
            blocks.add(
                PhysicsBlock(
                    text = label,
                    x = (idx % 2) * (w * 0.22f) + 32f,
                    y = 90f + idx * (boxH + 14f).coerceAtMost(h * 0.7f),
                    w = measuredW,
                    h = boxH,
                    vx = (Random.nextFloat() - 0.5f) * 260f,
                    vy = Random.nextFloat() * 120f,
                    angle = (Random.nextFloat() - 0.5f) * 12f,
                    vAngle = (Random.nextFloat() - 0.5f) * 45f,
                ),
            )
        }
    }

    fun startLoop() {
        if (staticMode || animator?.isRunning == true) return
        lastMs = System.currentTimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastMs).coerceIn(1L, 40L)) / 1000f
                lastMs = now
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

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            for (b in blocks) {
                val cx = b.x + b.w * 0.5f
                val cy = b.y + b.h * 0.5f
                val dx = cx - event.x
                val dy = cy - event.y
                if (abs(dx) < 260f && abs(dy) < 260f) {
                    b.vx += dx * 2.5f
                    b.vy += dy * 2.5f - 280f
                }
            }
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun step(dt: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        for (b in blocks) {
            b.vx += gx * dt
            b.vy += gy * dt
            b.vx *= 0.992f
            b.vy *= 0.992f
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.angle += b.vAngle * dt
            b.vAngle *= 0.985f

            if (b.x < 12f) {
                b.x = 12f
                b.vx = abs(b.vx) * 0.68f
            } else if (b.x + b.w > w - 12f) {
                b.x = w - 12f - b.w
                b.vx = -abs(b.vx) * 0.68f
            }
            if (b.y < 12f) {
                b.y = 12f
                b.vy = abs(b.vy) * 0.68f
            } else if (b.y + b.h > h - 24f) {
                b.y = h - 24f - b.h
                b.vy = -abs(b.vy) * 0.62f
                b.vx *= 0.94f
                b.angle *= 0.90f
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (b in blocks) {
            canvas.save()
            canvas.translate(b.x + b.w * 0.5f, b.y + b.h * 0.5f)
            canvas.rotate(b.angle)
            workRect.set(-b.w * 0.5f, -b.h * 0.5f, b.w * 0.5f, b.h * 0.5f)
            canvas.drawRoundRect(workRect, 14f, 14f, boxPaint)
            canvas.drawRoundRect(workRect, 14f, 14f, borderPaint)
            canvas.drawText(b.text, -b.w * 0.5f + 18f, 11f, textPaint)
            canvas.restore()
        }
    }
}
