package com.coderGtm.yantra.arcade

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcadeOrbitBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.effects.ShiroKonfetti
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Novel Game 1: Orbit Deflector (`play orbit`).
 * Real-time 60 FPS concentric gravitational shard collector & graze arcade.
 */
class OrbitDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeOrbitBinding? = null
    private val binding get() = _binding!!

    private var newRecordCelebrated = false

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
        _binding = DialogArcadeOrbitBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.orbitTitleText.setTextColor(resolved.promptAccent)
        val density = resources.displayMetrics.density
        val arenaPx = minOf(
            (290f * density).toInt(),
            (resources.displayMetrics.widthPixels - (84f * density).toInt()).coerceAtLeast((210f * density).toInt()),
        )
        binding.orbitCanvasView.layoutParams = binding.orbitCanvasView.layoutParams.apply {
            width = arenaPx
            height = arenaPx
        }
        binding.orbitCanvasView.applyColors(
            accent = resolved.promptAccent,
            shard = resolved.success,
            mine = resolved.error,
            gold = resolved.warning,
        )

        fun updateScoreUi(score: Int, mult: Int) {
            val prevBest = prefs.orbitHighScore
            if (score > prevBest) {
                prefs.orbitHighScore = score
                if (!newRecordCelebrated && prevBest > 0) {
                    newRecordCelebrated = true
                    ShiroKonfetti.burstGolden(binding.orbitKonfetti)
                }
            }
            binding.orbitScoreBadge.text = "Score: $score • ×$mult • Best: ${prefs.orbitHighScore}"
        }

        fun updateMuteUi() {
            binding.orbitMuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
        }

        updateScoreUi(0, 1)
        updateMuteUi()

        binding.orbitCanvasView.onScoreChanged = { s, m -> updateScoreUi(s, m) }
        binding.orbitCanvasView.onEvent = { ev ->
            when (ev) {
                OrbitEngine.StepEvent.SHARD_COLLECTED -> {
                    ShiroSoundEngine.playArcadeEat(prefs.arcadeMuted)
                    ShiroSoundEngine.triggerHaptic(requireContext(), 12L, 100)
                }
                OrbitEngine.StepEvent.GOLDEN_COLLECTED -> {
                    ShiroSoundEngine.playShiroHappyChime(prefs.arcadeMuted)
                    ShiroSoundEngine.triggerHaptic(requireContext(), 22L, 150)
                    binding.orbitHintText.text = "HYPER SHARD! Multiplier boosted!"
                }
                OrbitEngine.StepEvent.GRAZE -> {
                    ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
                    binding.orbitHintText.text = "CLOSE GRAZE! Bonus points!"
                }
                OrbitEngine.StepEvent.GAME_OVER -> {
                    ShiroSoundEngine.playArcadeLose(prefs.arcadeMuted)
                    ShiroSoundEngine.triggerHaptic(requireContext(), 85L, 210)
                    binding.orbitHintText.text = "Hull breached! Tap Reset or arena to fly again."
                }
                OrbitEngine.StepEvent.NONE -> Unit
            }
        }

        binding.orbitHopBtn.setOnClickListener {
            binding.orbitCanvasView.hopOrbit()
            ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
            ShiroSoundEngine.triggerHaptic(requireContext(), 10L, 90)
        }
        binding.orbitReverseBtn.setOnClickListener {
            binding.orbitCanvasView.reverseSpin()
            ShiroSoundEngine.playWordleFlip(1, prefs.arcadeMuted)
            ShiroSoundEngine.triggerHaptic(requireContext(), 14L, 110)
        }
        binding.orbitRestartBtn.setOnClickListener {
            newRecordCelebrated = false
            binding.orbitHintText.text = "Tap orbit arena to phase-hop rings • Dodge crimson mines"
            binding.orbitCanvasView.restart()
            updateScoreUi(0, 1)
        }
        binding.orbitMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            updateMuteUi()
        }
        binding.orbitCloseBtn.setOnClickListener { dismiss() }
        binding.orbitCanvasView.startLoop()
    }

    override fun onPause() {
        _binding?.orbitCanvasView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        _binding?.orbitCanvasView?.startLoop()
    }

    override fun onDestroyView() {
        _binding?.orbitCanvasView?.stopLoop()
        ShiroSoundEngine.releaseAll()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "OrbitDialog"
    }
}

class OrbitCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private data class TrailDot(val x: Float, val y: Float, var alpha: Float)
    private data class PulseRing(var r: Float, var alpha: Float, val color: Int)
    private data class Star(val xNorm: Float, val yNorm: Float, val size: Float, val alpha: Int)

    var onScoreChanged: ((Int, Int) -> Unit)? = null
    var onEvent: ((OrbitEngine.StepEvent) -> Unit)? = null

    private val engine = OrbitEngine()
    private val trail = mutableListOf<TrailDot>()
    private val pulses = mutableListOf<PulseRing>()
    private val stars = List(38) {
        Star(Random.nextFloat(), Random.nextFloat(), 1.5f + Random.nextFloat() * 2.2f, 45 + Random.nextInt(90))
    }

    private var accentColor = Color.parseColor("#4FC3F7")
    private var shardColor = Color.parseColor("#00E676")
    private var mineColor = Color.parseColor("#FF5252")
    private var goldColor = Color.parseColor("#FFD54F")

    private var animator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L
    private var timeSec: Float = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#080A0F") }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#232B3A")
    }
    private val activeTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val objPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bgRect = RectF()

    fun applyColors(accent: Int, shard: Int, mine: Int, gold: Int) {
        accentColor = accent
        shardColor = shard
        mineColor = mine
        goldColor = gold
        invalidate()
    }

    fun hopOrbit() {
        if (engine.gameOver) {
            restart()
            return
        }
        val next = engine.hopOrbit()
        val r = ringRadius(next)
        pulses.add(PulseRing(r * 0.9f, 0.75f, accentColor))
    }

    fun reverseSpin() {
        engine.reverseSpin()
    }

    fun restart() {
        trail.clear()
        pulses.clear()
        engine.reset()
        invalidate()
    }

    fun startLoop() {
        if (animator?.isRunning == true) return
        lastFrameMs = System.currentTimeMillis()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 48L)) / 1000f
                lastFrameMs = now
                timeSec += dt

                val prevScore = engine.score
                val prevMult = engine.multiplier
                val events = engine.step(dt)
                if (engine.score != prevScore || engine.multiplier != prevMult) {
                    onScoreChanged?.invoke(engine.score, engine.multiplier)
                }
                events.forEach { ev ->
                    onEvent?.invoke(ev)
                    if (ev == OrbitEngine.StepEvent.SHARD_COLLECTED || ev == OrbitEngine.StepEvent.GOLDEN_COLLECTED) {
                        val px = centerX() + cos(engine.angleRad) * ringRadius(engine.displayRing)
                        val py = centerY() + sin(engine.angleRad) * ringRadius(engine.displayRing)
                        pulses.add(
                            PulseRing(
                                r = 12f,
                                alpha = 1f,
                                color = if (ev == OrbitEngine.StepEvent.GOLDEN_COLLECTED) goldColor else shardColor,
                            ),
                        )
                        trail.add(TrailDot(px, py, 1f))
                    }
                }

                // Append continuous photon ribbon
                if (!engine.gameOver) {
                    val r = ringRadius(engine.displayRing)
                    trail.add(TrailDot(centerX() + cos(engine.angleRad) * r, centerY() + sin(engine.angleRad) * r, 0.85f))
                    if (trail.size > 22) trail.removeAt(0)
                }
                val tIter = trail.iterator()
                while (tIter.hasNext()) {
                    val dot = tIter.next()
                    dot.alpha -= dt * 2.2f
                    if (dot.alpha <= 0f) tIter.remove()
                }
                val pIter = pulses.iterator()
                while (pIter.hasNext()) {
                    val p = pIter.next()
                    p.r += dt * 190f
                    p.alpha -= dt * 1.9f
                    if (p.alpha <= 0f) pIter.remove()
                }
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
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (engine.gameOver) {
                restart()
                onScoreChanged?.invoke(0, 1)
            } else {
                hopOrbit()
            }
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun centerX() = width * 0.5f
    private fun centerY() = height * 0.5f
    private fun ringRadius(ring: Number): Float {
        val base = minOf(width, height) * 0.5f
        val frac = 0.34f + ring.toFloat() * 0.24f
        return base * frac
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val dp = resources.displayMetrics.density
        bgRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(bgRect, 18f * dp, 18f * dp, bgPaint)

        for (st in stars) {
            starPaint.alpha = st.alpha
            canvas.drawCircle(st.xNorm * w, st.yNorm * h, st.size, starPaint)
        }

        val cx = centerX()
        val cy = centerY()

        // Orbital tracks
        for (i in 0..2) {
            val r = ringRadius(i)
            canvas.drawCircle(cx, cy, r, trackPaint)
            if (i == engine.currentRing && !engine.gameOver) {
                activeTrackPaint.color = accentColor
                activeTrackPaint.alpha = 90
                canvas.drawCircle(cx, cy, r, activeTrackPaint)
            }
        }

        // Core pulse
        val corePulse = 14f * dp + sin(timeSec * 3.5f) * 2.5f * dp
        corePaint.color = accentColor
        corePaint.alpha = 46
        canvas.drawCircle(cx, cy, corePulse * 1.65f, corePaint)
        corePaint.alpha = 225
        canvas.drawCircle(cx, cy, corePulse, corePaint)

        // Pulse shockwaves
        for (p in pulses) {
            activeTrackPaint.color = p.color
            activeTrackPaint.alpha = (p.alpha * 220).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, p.r, activeTrackPaint)
        }

        // Shards
        for (s in engine.shards) {
            val r = ringRadius(s.ring)
            val sx = cx + cos(s.angleRad) * r
            val sy = cy + sin(s.angleRad) * r
            val c = if (s.isGolden) goldColor else shardColor
            objPaint.color = c
            objPaint.alpha = 70
            canvas.drawCircle(sx, sy, 12f * dp, objPaint)
            objPaint.alpha = 255
            canvas.drawCircle(sx, sy, 6.5f * dp, objPaint)
        }

        // Crimson Mines
        for (m in engine.mines) {
            val r = ringRadius(m.ring)
            val mx = cx + cos(m.angleRad) * r
            val my = cy + sin(m.angleRad) * r
            objPaint.color = mineColor
            objPaint.alpha = 85
            canvas.drawCircle(mx, my, 13f * dp, objPaint)
            objPaint.alpha = 255
            canvas.drawCircle(mx, my, 7.2f * dp, objPaint)
            objPaint.color = Color.WHITE
            canvas.drawCircle(mx, my, 2.5f * dp, objPaint)
        }

        // Ribbon trail
        for ((idx, dot) in trail.withIndex()) {
            val frac = idx.toFloat() / trail.size.coerceAtLeast(1)
            objPaint.color = accentColor
            objPaint.alpha = (dot.alpha * frac * 170).toInt().coerceIn(0, 255)
            canvas.drawCircle(dot.x, dot.y, (3f + 4f * frac) * dp, objPaint)
        }

        // Player photon satellite
        val pr = ringRadius(engine.displayRing)
        val px = cx + cos(engine.angleRad) * pr
        val py = cy + sin(engine.angleRad) * pr
        objPaint.color = if (engine.gameOver) mineColor else Color.WHITE
        objPaint.alpha = 120
        canvas.drawCircle(px, py, 14f * dp, objPaint)
        objPaint.alpha = 255
        canvas.drawCircle(px, py, 8f * dp, objPaint)
    }
}
