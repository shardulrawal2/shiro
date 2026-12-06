package com.coderGtm.yantra.easter

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogSnakeGameBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.math.abs
import kotlin.random.Random

/**
 * Built-in responsive Canvas Snake mini-game (`play snake`) with swipe + D-pad controls
 * and persistent local high score.
 */
class SnakeGameDialogFragment : DialogFragment() {

    private var _binding: DialogSnakeGameBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogSnakeGameBinding.inflate(layoutInflater)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.snakeBoardView.applyPalette(
            bg = resolved.background,
            border = resolved.suggestionsText,
            snakeColor = resolved.success,
            foodColor = resolved.error,
        )

        fun updateScoreUi(score: Int) {
            if (score > prefs.snakeHighScore) {
                prefs.snakeHighScore = score
            }
            binding.snakeScoreText.text = "Score: $score  |  Best: ${prefs.snakeHighScore}"
        }

        updateScoreUi(0)
        binding.snakeBoardView.onScoreChanged = ::updateScoreUi
        binding.snakeUpBtn.setOnClickListener { binding.snakeBoardView.setDirection(0, -1) }
        binding.snakeDownBtn.setOnClickListener { binding.snakeBoardView.setDirection(0, 1) }
        binding.snakeLeftBtn.setOnClickListener { binding.snakeBoardView.setDirection(-1, 0) }
        binding.snakeRightBtn.setOnClickListener { binding.snakeBoardView.setDirection(1, 0) }
        binding.snakePauseBtn.setOnClickListener {
            val paused = binding.snakeBoardView.togglePause()
            binding.snakePauseBtn.text = if (paused) "RESUME" else "PAUSE"
        }

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Shiro_AlertDialog)
            .setTitle("Shiro Snake")
            .setView(binding.root)
            .setPositiveButton("Restart") { _, _ ->
                // Managed via custom restart below; close-less restart handled if re-opened
            }
            .setNegativeButton(R.string.close, null)
            .create()

        dialog.setOnShowListener {
            DialogThemeStyler.styleAlertDialog(dialog, 0xFFFFFFFF.toInt())
            dialog.getButton(Dialog.BUTTON_POSITIVE)?.setOnClickListener {
                binding.snakeBoardView.resetGame()
                binding.snakePauseBtn.text = "PAUSE"
                updateScoreUi(0)
            }
            binding.snakeBoardView.startLoop()
        }
        return dialog
    }

    override fun onDestroyView() {
        _binding?.snakeBoardView?.stopLoop()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "SnakeGameDialogFragment"
    }
}

class SnakeBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val cols = 16
    private val rows = 16
    private var snake = mutableListOf(8 to 8, 7 to 8, 6 to 8)
    private var dx = 1
    private var dy = 0
    private var food = 12 to 8
    private var paused = false
    private var gameOver = false

    var onScoreChanged: ((Int) -> Unit)? = null

    private val bgPaint = Paint().apply { color = 0xFF000000.toInt() }
    private val borderPaint = Paint().apply {
        color = 0xFFCFD8DC.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val snakePaint = Paint().apply { color = 0xFF00E676.toInt() }
    private val foodPaint = Paint().apply { color = 0xFFFF5252.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 42f
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!paused && !gameOver) {
                step()
                invalidate()
            }
            handler.postDelayed(this, 160L)
        }
    }

    private val swipeDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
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
                    setDirection(if (diffX > 0) 1 else -1, 0)
                } else {
                    setDirection(0, if (diffY > 0) 1 else -1)
                }
                return true
            }
        },
    )

    fun applyPalette(bg: Int, border: Int, snakeColor: Int, foodColor: Int) {
        bgPaint.color = bg
        borderPaint.color = border
        snakePaint.color = snakeColor
        foodPaint.color = foodColor
        invalidate()
    }

    fun startLoop() {
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, 160L)
    }

    fun stopLoop() {
        handler.removeCallbacks(tickRunnable)
    }

    fun togglePause(): Boolean {
        paused = !paused
        return paused
    }

    fun setDirection(newDx: Int, newDy: Int) {
        if (dx + newDx == 0 && dy + newDy == 0) return
        dx = newDx
        dy = newDy
    }

    fun resetGame() {
        snake = mutableListOf(8 to 8, 7 to 8, 6 to 8)
        dx = 1
        dy = 0
        paused = false
        gameOver = false
        spawnFood()
        invalidate()
    }

    private fun step() {
        val head = snake.first()
        val next = (head.first + dx) to (head.second + dy)
        if (next.first !in 0 until cols || next.second !in 0 until rows || snake.contains(next)) {
            gameOver = true
            return
        }
        snake.add(0, next)
        if (next == food) {
            onScoreChanged?.invoke((snake.size - 3).coerceAtLeast(0))
            spawnFood()
        } else {
            snake.removeAt(snake.lastIndex)
        }
    }

    private fun spawnFood() {
        var candidate = Random.nextInt(cols) to Random.nextInt(rows)
        while (snake.contains(candidate)) {
            candidate = Random.nextInt(cols) to Random.nextInt(rows)
        }
        food = candidate
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        swipeDetector.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val cellW = width.toFloat() / cols
        val cellH = height.toFloat() / rows
        canvas.drawRect(
            food.first * cellW + 2f,
            food.second * cellH + 2f,
            (food.first + 1) * cellW - 2f,
            (food.second + 1) * cellH - 2f,
            foodPaint,
        )
        snake.forEach { (cx, cy) ->
            canvas.drawRect(
                cx * cellW + 2f,
                cy * cellH + 2f,
                (cx + 1) * cellW - 2f,
                (cy + 1) * cellH - 2f,
                snakePaint,
            )
        }
        canvas.drawRect(2f, 2f, width - 2f, height - 2f, borderPaint)
        if (gameOver) {
            canvas.drawText("GAME OVER", width / 2f, height / 2f, textPaint)
        }
    }
}
