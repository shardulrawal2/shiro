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
import android.view.animation.DecelerateInterpolator
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcadeFluxBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.effects.ShiroKonfetti

/**
 * Novel Game 2: Flux Circuit (`play flux`).
 * Tactile neon laser-conduit rotation logic puzzle with smooth BFS power tracing & spring turns.
 */
class FluxCircuitDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeFluxBinding? = null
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
        _binding = DialogArcadeFluxBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.fluxTitleText.setTextColor(resolved.promptAccent)
        val density = resources.displayMetrics.density
        val boardPx = minOf(
            (290f * density).toInt(),
            (resources.displayMetrics.widthPixels - (84f * density).toInt()).coerceAtLeast((210f * density).toInt()),
        )
        binding.fluxCanvasView.layoutParams = binding.fluxCanvasView.layoutParams.apply {
            width = boardPx
            height = boardPx
        }
        binding.fluxCanvasView.applyColors(
            source = resolved.promptAccent,
            energized = resolved.success,
            warning = resolved.warning,
        )

        fun refreshHud() {
            val eng = binding.fluxCanvasView.engine
            binding.fluxHudBadge.text =
                "Grid #${eng.level} • Nodes: ${eng.poweredSinks}/${eng.totalSinksCount()} • Moves: ${eng.moves} • Solved: ${prefs.fluxSolvedCount}"
            binding.fluxMuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
            binding.fluxNewBtn.text = if (eng.isSolved) "Next Circuit" else "New Circuit"
        }

        binding.fluxCanvasView.onRotated = { poweredNow, solved ->
            refreshHud()
            if (solved) {
                prefs.fluxSolvedCount += 1
                if (binding.fluxCanvasView.engine.currentStreak > prefs.fluxBestStreak) {
                    prefs.fluxBestStreak = binding.fluxCanvasView.engine.currentStreak
                }
                refreshHud()
                binding.fluxStatusText.text =
                    "CIRCUIT ENERGIZED in ${binding.fluxCanvasView.engine.moves} moves! Streak: ${binding.fluxCanvasView.engine.currentStreak}"
                ShiroKonfetti.burstCelebration(binding.fluxKonfetti)
                ShiroSoundEngine.playArcadeWin(prefs.arcadeMuted)
                ShiroSoundEngine.triggerHaptic(requireContext(), 45L, 180)
            } else {
                ShiroSoundEngine.playWordleFlip(poweredNow.coerceIn(0, 5), prefs.arcadeMuted)
                ShiroSoundEngine.triggerHaptic(requireContext(), 12L, 95)
            }
        }

        binding.fluxNewBtn.setOnClickListener {
            val nextLvl = if (binding.fluxCanvasView.engine.isSolved) {
                binding.fluxCanvasView.engine.level + 1
            } else {
                binding.fluxCanvasView.engine.level
            }
            binding.fluxCanvasView.loadLevel(nextLvl)
            binding.fluxStatusText.text = "Tap conduit tiles to route photon power to all green capacitors."
            refreshHud()
        }

        binding.fluxMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            refreshHud()
        }
        binding.fluxCloseBtn.setOnClickListener { dismiss() }
        refreshHud()
    }

    override fun onPause() {
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroyView() {
        ShiroSoundEngine.releaseAll()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "FluxDialog"
    }
}

class FluxCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    val engine = FluxCircuitEngine(size = 5)
    var onRotated: ((Int, Boolean) -> Unit)? = null

    private var sourceColor = Color.parseColor("#4FC3F7")
    private var energizedColor = Color.parseColor("#00E676")
    private var warningColor = Color.parseColor("#FFD54F")

    private var rotAnimCell: Pair<Int, Int>? = null
    private var rotAnimOffsetDeg: Float = 0f
    private var rotAnimator: ValueAnimator? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#080A0F") }
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#121822") }
    private val tileBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.parseColor("#232B3A")
    }
    private val conduitGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val conduitCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun applyColors(source: Int, energized: Int, warning: Int) {
        sourceColor = source
        energizedColor = energized
        warningColor = warning
        invalidate()
    }

    fun loadLevel(lvl: Int) {
        rotAnimator?.cancel()
        rotAnimCell = null
        engine.generateLevel(lvl)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val cellSize = width.toFloat() / engine.size
            if (cellSize <= 0f) return true
            val c = (event.x / cellSize).toInt().coerceIn(0, engine.size - 1)
            val r = (event.y / cellSize).toInt().coerceIn(0, engine.size - 1)
            if (engine.rotateTile(r, c)) {
                rotAnimator?.cancel()
                rotAnimCell = r to c
                rotAnimator = ValueAnimator.ofFloat(-90f, 0f).apply {
                    duration = 160L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        rotAnimOffsetDeg = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
                invalidate()
                onRotated?.invoke(engine.poweredSinks, engine.isSolved)
            }
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val dp = resources.displayMetrics.density
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 18f * dp, 18f * dp, bgPaint)

        val cell = minOf(w, h) / engine.size
        val inset = 4f * dp
        conduitGlowPaint.strokeWidth = 10f * dp
        conduitCorePaint.strokeWidth = 3.8f * dp

        for (r in 0 until engine.size) {
            for (c in 0 until engine.size) {
                val left = c * cell + inset
                val top = r * cell + inset
                val right = (c + 1) * cell - inset
                val bottom = (r + 1) * cell - inset
                val cx = (left + right) * 0.5f
                val cy = (top + bottom) * 0.5f
                val arm = (right - left) * 0.5f

                val tile = engine.grid[r][c]
                val lit = engine.energized[r][c]

                rect.set(left, top, right, bottom)
                tilePaint.color = if (lit) Color.parseColor("#16212E") else Color.parseColor("#111620")
                canvas.drawRoundRect(rect, 10f * dp, 10f * dp, tilePaint)
                tileBorderPaint.color = when {
                    tile.role == FluxCircuitEngine.CellRole.SOURCE -> sourceColor
                    tile.role == FluxCircuitEngine.CellRole.SINK && lit -> energizedColor
                    lit -> Color.parseColor("#2A4A62")
                    else -> Color.parseColor("#232B3A")
                }
                canvas.drawRoundRect(rect, 10f * dp, 10f * dp, tileBorderPaint)

                canvas.save()
                if (rotAnimCell == (r to c) && rotAnimOffsetDeg != 0f) {
                    canvas.rotate(rotAnimOffsetDeg, cx, cy)
                }

                val mask = tile.effectiveMask()
                val beamColor = when {
                    engine.isSolved -> energizedColor
                    lit -> sourceColor
                    else -> Color.parseColor("#334155")
                }

                fun drawArm(dx: Float, dy: Float) {
                    if (lit) {
                        conduitGlowPaint.color = beamColor
                        conduitGlowPaint.alpha = 72
                        canvas.drawLine(cx, cy, cx + dx * arm, cy + dy * arm, conduitGlowPaint)
                    }
                    conduitCorePaint.color = beamColor
                    conduitCorePaint.alpha = if (lit) 255 else 185
                    canvas.drawLine(cx, cy, cx + dx * arm, cy + dy * arm, conduitCorePaint)
                }

                if ((mask and FluxCircuitEngine.N) != 0) drawArm(0f, -1f)
                if ((mask and FluxCircuitEngine.E) != 0) drawArm(1f, 0f)
                if ((mask and FluxCircuitEngine.S) != 0) drawArm(0f, 1f)
                if ((mask and FluxCircuitEngine.W) != 0) drawArm(-1f, 0f)

                when (tile.role) {
                    FluxCircuitEngine.CellRole.SOURCE -> {
                        nodePaint.color = sourceColor
                        nodePaint.alpha = 90
                        canvas.drawCircle(cx, cy, 11f * dp, nodePaint)
                        nodePaint.alpha = 255
                        canvas.drawCircle(cx, cy, 6.5f * dp, nodePaint)
                    }
                    FluxCircuitEngine.CellRole.SINK -> {
                        val cColor = if (lit) energizedColor else warningColor
                        nodePaint.color = cColor
                        nodePaint.alpha = if (lit) 95 else 45
                        canvas.drawCircle(cx, cy, 11f * dp, nodePaint)
                        nodePaint.alpha = 255
                        canvas.drawCircle(cx, cy, 5.8f * dp, nodePaint)
                    }
                    FluxCircuitEngine.CellRole.CONDUIT -> {
                        nodePaint.color = beamColor
                        canvas.drawCircle(cx, cy, 2.8f * dp, nodePaint)
                    }
                }
                canvas.restore()
            }
        }
    }
}
