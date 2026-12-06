package com.coderGtm.yantra.arcade

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcadeSnakeBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Polished 60 FPS interpolated neon Canvas Snake dialog with 3 speed tiers, swipes + D-pad,
 * food orb pulse, particle bursts, sound effects, and haptics.
 */
class SnakeDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeSnakeBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogArcadeSnakeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.snakeTitleText.setTextColor(resolved.promptAccent)
        val density = resources.displayMetrics.density
        val boardPx = minOf(
            (280f * density).toInt(),
            (resources.displayMetrics.widthPixels - (84f * density).toInt()).coerceAtLeast((210f * density).toInt()),
        )
        binding.snakeCanvasView.layoutParams = binding.snakeCanvasView.layoutParams.apply {
            width = boardPx
            height = boardPx
        }
        binding.snakeCanvasView.applyTheme(
            bg = resolved.background,
            grid = blendColor(resolved.background, resolved.suggestionsText, 0.14f),
            head = resolved.promptAccent,
            body = resolved.success,
            food = resolved.error,
        )

        fun updateScore(score: Int) {
            if (score > prefs.snakeHighScore) {
                prefs.snakeHighScore = score
            }
            binding.snakeScoreText.text = "Score: $score  Best: ${prefs.snakeHighScore}"
        }

        fun updateSpeedButtons(tier: SnakeEngine.SpeedTier) {
            binding.snakeSpeedChillBtn.alpha = if (tier == SnakeEngine.SpeedTier.CHILL) 1f else 0.55f
            binding.snakeSpeedClassicBtn.alpha = if (tier == SnakeEngine.SpeedTier.CLASSIC) 1f else 0.55f
            binding.snakeSpeedTurboBtn.alpha = if (tier == SnakeEngine.SpeedTier.TURBO) 1f else 0.55f
        }

        fun updateMuteUi() {
            binding.snakeMuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
        }

        updateScore(0)
        updateSpeedButtons(SnakeEngine.SpeedTier.CLASSIC)
        updateMuteUi()

        binding.snakeCanvasView.onEat = { score ->
            updateScore(score)
            ShiroSoundEngine.triggerHaptic(requireContext(), 18L, 120)
            ShiroSoundEngine.playArcadeEat(prefs.arcadeMuted)
        }
        binding.snakeCanvasView.onGameOver = {
            ShiroSoundEngine.triggerHaptic(requireContext(), 90L, 210)
            ShiroSoundEngine.playArcadeLose(prefs.arcadeMuted)
        }

        binding.snakeSpeedChillBtn.setOnClickListener {
            binding.snakeCanvasView.setSpeedTier(SnakeEngine.SpeedTier.CHILL)
            updateSpeedButtons(SnakeEngine.SpeedTier.CHILL)
        }
        binding.snakeSpeedClassicBtn.setOnClickListener {
            binding.snakeCanvasView.setSpeedTier(SnakeEngine.SpeedTier.CLASSIC)
            updateSpeedButtons(SnakeEngine.SpeedTier.CLASSIC)
        }
        binding.snakeSpeedTurboBtn.setOnClickListener {
            binding.snakeCanvasView.setSpeedTier(SnakeEngine.SpeedTier.TURBO)
            updateSpeedButtons(SnakeEngine.SpeedTier.TURBO)
        }

        binding.snakeUpBtn.setOnClickListener { binding.snakeCanvasView.enqueueDirection(0, -1) }
        binding.snakeDownBtn.setOnClickListener { binding.snakeCanvasView.enqueueDirection(0, 1) }
        binding.snakeLeftBtn.setOnClickListener { binding.snakeCanvasView.enqueueDirection(-1, 0) }
        binding.snakeRightBtn.setOnClickListener { binding.snakeCanvasView.enqueueDirection(1, 0) }
        binding.snakePauseBtn.setOnClickListener {
            val paused = binding.snakeCanvasView.togglePause()
            binding.snakePauseBtn.text = if (paused) "Resume" else "Pause"
        }
        binding.snakeRestartBtn.setOnClickListener {
            binding.snakeCanvasView.resetGame()
            binding.snakePauseBtn.text = "Pause"
            updateScore(0)
        }
        binding.snakeMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            updateMuteUi()
        }
        binding.snakeCloseBtn.setOnClickListener { dismiss() }
        binding.snakeCanvasView.startLoop()
    }

    override fun onPause() {
        _binding?.snakeCanvasView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        _binding?.snakeCanvasView?.startLoop()
    }

    override fun onDestroyView() {
        _binding?.snakeCanvasView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        _binding = null
        super.onDestroyView()
    }

    private fun blendColor(a: Int, b: Int, ratio: Float): Int {
        val r = (Color.red(a) * (1f - ratio) + Color.red(b) * ratio).toInt()
        val g = (Color.green(a) * (1f - ratio) + Color.green(b) * ratio).toInt()
        val bl = (Color.blue(a) * (1f - ratio) + Color.blue(b) * ratio).toInt()
        return Color.rgb(r, g, bl)
    }

    companion object {
        const val TAG = "SnakeDialog"
    }
}

class SnakeCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val color: Int,
    )

    val engine = SnakeEngine()
    var onEat: ((Int) -> Unit)? = null
    var onGameOver: (() -> Unit)? = null

    private var frameAnimator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L
    private var tickAccumulatorMs: Float = 0f
    private var pulsePhase: Float = 0f

    private var bgColor: Int = 0xFF0A0F14.toInt()
    private var gridColor: Int = 0xFF1A252F.toInt()
    private var headColor: Int = 0xFF4FC3F7.toInt()
    private var bodyColor: Int = 0xFF00E676.toInt()
    private var foodColor: Int = 0xFFFF5252.toInt()

    private val particles = mutableListOf<Particle>()
    private val workRect = RectF()
    private val bgPaint = Paint()
    private val gridPaint = Paint().apply { strokeWidth = 1.5f }
    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val foodGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foodPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC000000.toInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 44f
        isFakeBoldText = true
    }

    private val swipeDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float,
            ): Boolean {
                val start = e1 ?: return false
                val diffX = e2.x - start.x
                val diffY = e2.y - start.y
                if (abs(diffX) > abs(diffY)) {
                    enqueueDirection(if (diffX > 0) 1 else -1, 0)
                } else {
                    enqueueDirection(0, if (diffY > 0) 1 else -1)
                }
                return true
            }
        },
    )

    fun applyTheme(bg: Int, grid: Int, head: Int, body: Int, food: Int) {
        bgColor = bg
        gridColor = grid
        headColor = head
        bodyColor = body
        foodColor = food
        invalidate()
    }

    fun setSpeedTier(tier: SnakeEngine.SpeedTier) {
        engine.speedTier = tier
    }

    fun enqueueDirection(dx: Int, dy: Int) {
        engine.enqueueDirection(dx, dy)
    }

    fun togglePause(): Boolean {
        engine.paused = !engine.paused
        invalidate()
        return engine.paused
    }

    fun resetGame() {
        engine.reset()
        tickAccumulatorMs = 0f
        particles.clear()
        invalidate()
    }

    fun startLoop() {
        if (frameAnimator?.isRunning == true) return
        lastFrameMs = System.currentTimeMillis()
        frameAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dtMs = (now - lastFrameMs).coerceIn(1L, 50L).toFloat()
                lastFrameMs = now
                pulsePhase += dtMs / 1000f * 4.5f
                updateParticles(dtMs / 1000f)

                if (!engine.paused && !engine.gameOver) {
                    tickAccumulatorMs += dtMs
                    val stepMs = engine.speedTier.tickMs.toFloat()
                    if (tickAccumulatorMs >= stepMs) {
                        tickAccumulatorMs -= stepMs
                        val alive = engine.step()
                        if (engine.ateFoodLastTick) {
                            engine.lastEatenFood?.let { spawnBurst(it.x, it.y) }
                            onEat?.invoke(engine.score)
                        } else if (!alive && engine.gameOver) {
                            onGameOver?.invoke()
                        }
                    }
                }
                invalidate()
            }
            start()
        }
    }

    fun stopLoop() {
        frameAnimator?.cancel()
        frameAnimator = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return swipeDetector.onTouchEvent(event) || super.onTouchEvent(event)
    }

    private fun spawnBurst(gx: Int, gy: Int) {
        if (width <= 0 || height <= 0) return
        val cw = width.toFloat() / engine.cols
        val ch = height.toFloat() / engine.rows
        val cx = (gx + 0.5f) * cw
        val cy = (gy + 0.5f) * ch
        for (i in 0 until 10) {
            val angle = (i * 36.0) * PI / 180.0
            val speed = 80f + (i % 3) * 40f
            particles.add(
                Particle(
                    x = cx,
                    y = cy,
                    vx = (cos(angle) * speed).toFloat(),
                    vy = (sin(angle) * speed).toFloat(),
                    life = 1f,
                    color = if (i % 2 == 0) foodColor else headColor,
                ),
            )
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt * 2.5f
            if (p.life <= 0f) it.remove()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = bgColor
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val cellW = w / engine.cols
        val cellH = h / engine.rows

        // Subtle grid lines
        gridPaint.color = gridColor
        for (c in 1 until engine.cols) {
            val x = c * cellW
            canvas.drawLine(x, 0f, x, h, gridPaint)
        }
        for (r in 1 until engine.rows) {
            val y = r * cellH
            canvas.drawLine(0f, y, w, y, gridPaint)
        }

        // Pulsing neon food orb
        val fx = (engine.food.x + 0.5f) * cellW
        val fy = (engine.food.y + 0.5f) * cellH
        val baseFoodR = minOf(cellW, cellH) * 0.34f
        val pulseR = baseFoodR * (1f + 0.16f * sin(pulsePhase))
        foodGlowPaint.color = Color.argb(90, Color.red(foodColor), Color.green(foodColor), Color.blue(foodColor))
        canvas.drawCircle(fx, fy, pulseR * 1.45f, foodGlowPaint)
        foodPaint.color = foodColor
        canvas.drawCircle(fx, fy, pulseR, foodPaint)

        // Interpolated rounded snake segments
        val interp = if (engine.paused || engine.gameOver) {
            1f
        } else {
            (tickAccumulatorMs / engine.speedTier.tickMs.toFloat()).coerceIn(0f, 1f)
        }

        val curr = engine.snake
        val prev = engine.previousSnake
        for (idx in curr.indices.reversed()) {
            val curPt = curr[idx]
            val prevPt = prev.getOrElse(idx) { curPt }
            val gx = prevPt.x + (curPt.x - prevPt.x) * interp
            val gy = prevPt.y + (curPt.y - prevPt.y) * interp

            val taper = if (idx == 0) 0.90f else (0.86f - (idx * 0.025f)).coerceAtLeast(0.54f)
            val padX = cellW * (1f - taper) * 0.5f
            val padY = cellH * (1f - taper) * 0.5f
            workRect.set(gx * cellW + padX, gy * cellH + padY, (gx + 1f) * cellW - padX, (gy + 1f) * cellH - padY)

            segmentPaint.color = if (idx == 0) headColor else bodyColor
            val corner = minOf(cellW, cellH) * 0.35f
            canvas.drawRoundRect(workRect, corner, corner, segmentPaint)

            if (idx == 0) {
                drawEyes(canvas, workRect)
            }
        }

        // Particles
        for (p in particles) {
            particlePaint.color = p.color
            particlePaint.alpha = (p.life * 255).toInt().coerceIn(0, 255)
            canvas.drawCircle(p.x, p.y, 5f * p.life, particlePaint)
        }

        if (engine.gameOver) {
            canvas.drawRect(0f, 0f, w, h, overlayPaint)
            textPaint.textSize = w * 0.10f
            canvas.drawText("GAME OVER", w / 2f, h * 0.46f, textPaint)
            textPaint.textSize = w * 0.055f
            canvas.drawText("Score: ${engine.score}", w / 2f, h * 0.56f, textPaint)
        } else if (engine.paused) {
            canvas.drawRect(0f, 0f, w, h, overlayPaint)
            textPaint.textSize = w * 0.09f
            canvas.drawText("PAUSED", w / 2f, h * 0.51f, textPaint)
        }
    }

    private fun drawEyes(canvas: Canvas, headRect: RectF) {
        val cx = headRect.centerX()
        val cy = headRect.centerY()
        val off = headRect.width() * 0.22f
        val eyeR = (headRect.width() * 0.14f).coerceAtLeast(2.5f)
        val e1x: Float
        val e1y: Float
        val e2x: Float
        val e2y: Float
        if (engine.dx != 0) {
            val front = cx + engine.dx * off * 0.6f
            e1x = front; e2x = front
            e1y = cy - off; e2y = cy + off
        } else {
            val front = cy + engine.dy * off * 0.6f
            e1y = front; e2y = front
            e1x = cx - off; e2x = cx + off
        }
        canvas.drawCircle(e1x, e1y, eyeR, eyePaint)
        canvas.drawCircle(e2x, e2y, eyeR, eyePaint)
        canvas.drawCircle(e1x + engine.dx * eyeR * 0.3f, e1y + engine.dy * eyeR * 0.3f, eyeR * 0.5f, pupilPaint)
        canvas.drawCircle(e2x + engine.dx * eyeR * 0.3f, e2y + engine.dy * eyeR * 0.3f, eyeR * 0.5f, pupilPaint)
    }
}
