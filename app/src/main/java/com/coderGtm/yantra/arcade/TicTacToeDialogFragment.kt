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
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcadeTttBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.effects.ShiroKonfetti

/**
 * Custom Canvas Tic-Tac-Toe with glowing stroke-drawn X/O animations, laser winning strike line,
 * Unbeatable Minimax vs Casual AI toggle, W/D/L persistence, and Konfetti on victory.
 */
class TicTacToeDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeTttBinding? = null
    private val binding get() = _binding!!

    private val engine = TicTacToeEngine()
    private var aiTurnPending = false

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
        _binding = DialogArcadeTttBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.tttTitleText.setTextColor(resolved.promptAccent)
        val density = resources.displayMetrics.density
        val boardPx = minOf(
            (260f * density).toInt(),
            (resources.displayMetrics.widthPixels - (96f * density).toInt()).coerceAtLeast((190f * density).toInt()),
        )
        binding.tttCanvasView.layoutParams = binding.tttCanvasView.layoutParams.apply {
            width = boardPx
            height = boardPx
        }
        binding.tttCanvasView.applyTheme(
            xColor = resolved.success,
            oColor = resolved.error,
            gridColor = resolved.suggestionsText,
            laserColor = resolved.warning,
        )

        fun updateScoreboard() {
            binding.tttScoreboardText.text =
                "Wins: ${prefs.tttWins}   Draws: ${prefs.tttDraws}   Losses: ${prefs.tttLosses}"
            binding.tttMuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
        }

        fun updateDifficultyButtons() {
            binding.tttUnbeatableBtn.alpha =
                if (engine.difficulty == TicTacToeEngine.Difficulty.UNBEATABLE) 1f else 0.55f
            binding.tttCasualBtn.alpha =
                if (engine.difficulty == TicTacToeEngine.Difficulty.CASUAL) 1f else 0.55f
        }

        fun handleEndStateIfNeeded() {
            when (engine.outcome) {
                TicTacToeEngine.Outcome.PLAYER_WIN -> {
                    prefs.tttWins += 1
                    updateScoreboard()
                    binding.tttStatusText.text = "YOU WIN!"
                    binding.tttCanvasView.animateLaser(engine.winningLine)
                    ShiroKonfetti.burstCelebration(binding.tttKonfetti)
                    ShiroSoundEngine.playArcadeWin(prefs.arcadeMuted)
                    ShiroSoundEngine.triggerHaptic(requireContext(), 55L, 190)
                }
                TicTacToeEngine.Outcome.AI_WIN -> {
                    prefs.tttLosses += 1
                    updateScoreboard()
                    binding.tttStatusText.text = "Shiro AI wins!"
                    binding.tttCanvasView.animateLaser(engine.winningLine)
                    ShiroSoundEngine.playArcadeLose(prefs.arcadeMuted)
                    ShiroSoundEngine.triggerHaptic(requireContext(), 45L, 160)
                }
                TicTacToeEngine.Outcome.DRAW -> {
                    prefs.tttDraws += 1
                    updateScoreboard()
                    binding.tttStatusText.text = "Draw game."
                    ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
                }
                TicTacToeEngine.Outcome.IN_PROGRESS -> Unit
            }
        }

        binding.tttCanvasView.bindBoard(engine.board)
        binding.tttCanvasView.onCellTapped = { cellIdx ->
            if (!aiTurnPending && engine.playHumanMove(cellIdx)) {
                ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
                ShiroSoundEngine.triggerHaptic(requireContext(), 14L, 100)
                binding.tttCanvasView.animateMove(cellIdx)
                if (engine.outcome != TicTacToeEngine.Outcome.IN_PROGRESS) {
                    handleEndStateIfNeeded()
                } else {
                    aiTurnPending = true
                    binding.tttStatusText.text = "Shiro AI thinking..."
                    binding.tttCanvasView.postDelayed({
                        if (_binding == null) return@postDelayed
                        val aiCell = engine.playAiMove()
                        aiTurnPending = false
                        if (aiCell != null) {
                            ShiroSoundEngine.playWordleFlip(2, prefs.arcadeMuted)
                            binding.tttCanvasView.animateMove(aiCell)
                        }
                        if (engine.outcome != TicTacToeEngine.Outcome.IN_PROGRESS) {
                            handleEndStateIfNeeded()
                        } else {
                            binding.tttStatusText.text = "Your turn (X) — tap any square"
                        }
                    }, 220L)
                }
            }
        }

        binding.tttUnbeatableBtn.setOnClickListener {
            engine.difficulty = TicTacToeEngine.Difficulty.UNBEATABLE
            engine.reset()
            aiTurnPending = false
            binding.tttCanvasView.resetVisuals()
            binding.tttStatusText.text = "Your turn (X) — Unbeatable AI"
            updateDifficultyButtons()
        }
        binding.tttCasualBtn.setOnClickListener {
            engine.difficulty = TicTacToeEngine.Difficulty.CASUAL
            engine.reset()
            aiTurnPending = false
            binding.tttCanvasView.resetVisuals()
            binding.tttStatusText.text = "Your turn (X) — Casual AI"
            updateDifficultyButtons()
        }
        binding.tttPlayAgainBtn.setOnClickListener {
            engine.reset()
            aiTurnPending = false
            binding.tttCanvasView.resetVisuals()
            binding.tttStatusText.text = "Your turn (X) — tap any square"
        }
        binding.tttMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            updateScoreboard()
        }
        binding.tttCloseBtn.setOnClickListener { dismiss() }

        updateScoreboard()
        updateDifficultyButtons()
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
        const val TAG = "TicTacToeDialog"
    }
}

class TicTacToeCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var boardRef: IntArray = IntArray(9)
    private val cellProgress = FloatArray(9) { 1f }
    private var winLine: Triple<Int, Int, Int>? = null
    private var winProgress: Float = 0f

    var onCellTapped: ((Int) -> Unit)? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF37474F.toInt()
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }
    private val xPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E676.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 14f
        strokeCap = Paint.Cap.ROUND
    }
    private val oPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF5252.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 14f
        strokeCap = Paint.Cap.ROUND
    }
    private val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD54F.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
    }
    private val workRect = RectF()

    fun bindBoard(board: IntArray) {
        boardRef = board
        invalidate()
    }

    fun applyTheme(xColor: Int, oColor: Int, gridColor: Int, laserColor: Int) {
        xPaint.color = xColor
        oPaint.color = oColor
        gridPaint.color = gridColor
        laserPaint.color = laserColor
        invalidate()
    }

    fun resetVisuals() {
        cellProgress.fill(1f)
        winLine = null
        winProgress = 0f
        invalidate()
    }

    fun animateMove(cellIdx: Int) {
        cellProgress[cellIdx] = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            addUpdateListener {
                cellProgress[cellIdx] = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun animateLaser(triple: Triple<Int, Int, Int>?) {
        winLine = triple ?: return
        winProgress = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            addUpdateListener {
                winProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP && width > 0 && height > 0) {
            val col = ((event.x / width) * 3f).toInt().coerceIn(0, 2)
            val row = ((event.y / height) * 3f).toInt().coerceIn(0, 2)
            onCellTapped?.invoke(row * 3 + col)
            return true
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cw = w / 3f
        val ch = h / 3f

        // 3x3 Neon Grid Lines
        canvas.drawLine(cw, 16f, cw, h - 16f, gridPaint)
        canvas.drawLine(cw * 2f, 16f, cw * 2f, h - 16f, gridPaint)
        canvas.drawLine(16f, ch, w - 16f, ch, gridPaint)
        canvas.drawLine(16f, ch * 2f, w - 16f, ch * 2f, gridPaint)

        val pad = minOf(cw, ch) * 0.23f
        for (idx in 0 until 9) {
            val mark = boardRef[idx]
            if (mark == TicTacToeEngine.EMPTY) continue
            val r = idx / 3
            val c = idx % 3
            val left = c * cw + pad
            val top = r * ch + pad
            val right = (c + 1) * cw - pad
            val bottom = (r + 1) * ch - pad
            val p = cellProgress[idx].coerceIn(0f, 1f)

            if (mark == TicTacToeEngine.PLAYER_X) {
                val p1 = (p * 2f).coerceIn(0f, 1f)
                val p2 = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
                canvas.drawLine(left, top, left + (right - left) * p1, top + (bottom - top) * p1, xPaint)
                if (p2 > 0f) {
                    canvas.drawLine(right, top, right - (right - left) * p2, top + (bottom - top) * p2, xPaint)
                }
            } else {
                workRect.set(left, top, right, bottom)
                canvas.drawArc(workRect, -90f, 360f * p, false, oPaint)
            }
        }

        winLine?.let { (a, _, c) ->
            if (winProgress > 0f) {
                val ax = (a % 3 + 0.5f) * cw
                val ay = (a / 3 + 0.5f) * ch
                val cx = (c % 3 + 0.5f) * cw
                val cy = (c / 3 + 0.5f) * ch
                canvas.drawLine(ax, ay, ax + (cx - ax) * winProgress, ay + (cy - ay) * winProgress, laserPaint)
            }
        }
    }
}
