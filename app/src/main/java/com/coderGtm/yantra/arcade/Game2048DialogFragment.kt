package com.coderGtm.yantra.arcade

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcade2048Binding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.effects.ShiroKonfetti
import kotlin.math.abs

/**
 * Polished 4x4 2048 UI with swipe gesture handling, Undo, spring tile merge bounce,
 * sound synthesis, persistent high score, and Konfetti on reaching 2048.
 */
class Game2048DialogFragment : DialogFragment() {

    private var _binding: DialogArcade2048Binding? = null
    private val binding get() = _binding!!

    private val engine = Game2048Engine()
    private val cells = ArrayList<TextView>(16)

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
        _binding = DialogArcade2048Binding.inflate(inflater, container, false)
        return binding.root
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)
        binding.g2048TitleText.setTextColor(resolved.promptAccent)
        val density = resources.displayMetrics.density
        val boardPx = minOf(
            (290f * density).toInt(),
            (resources.displayMetrics.widthPixels - (84f * density).toInt()).coerceAtLeast((210f * density).toInt()),
        )
        binding.g2048BoardGrid.layoutParams = binding.g2048BoardGrid.layoutParams.apply {
            width = boardPx
            height = boardPx
        }
        buildGridCells()

        fun renderBoard(popIndices: Set<Int> = emptySet()) {
            val grid = engine.grid
            for (i in 0 until 16) {
                val tv = cells[i]
                val v = grid[i]
                tv.text = if (v == 0) "" else v.toString()
                val (bgHex, fgHex) = tilePalette(v)
                (tv.background as? GradientDrawable)?.setColor(bgHex)
                tv.setTextColor(fgHex)
                tv.setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    when {
                        v >= 1024 -> 18f
                        v >= 128 -> 21f
                        else -> 24f
                    },
                )
                if (popIndices.contains(i) && !prefs.disableBlinkingCursor) {
                    tv.scaleX = 0.72f
                    tv.scaleY = 0.72f
                    SpringAnimation(tv, DynamicAnimation.SCALE_X, 1f).apply {
                        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
                        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
                        start()
                    }
                    SpringAnimation(tv, DynamicAnimation.SCALE_Y, 1f).apply {
                        spring.stiffness = SpringForce.STIFFNESS_MEDIUM
                        spring.dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
                        start()
                    }
                }
            }

            if (engine.score > prefs.game2048BestScore) {
                prefs.game2048BestScore = engine.score
            }
            binding.g2048ScoreValue.text = engine.score.toString()
            binding.g2048BestValue.text = prefs.game2048BestScore.toString()
            binding.g2048UndoBtn.isEnabled = engine.canUndo
            binding.g2048MuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
        }

        fun handleSwipe(dir: Game2048Engine.Direction) {
            val outcome = engine.slide(dir)
            if (!outcome.moved) return

            val popSet = HashSet<Int>(outcome.mergedIndices)
            outcome.spawnedIndex?.let { popSet.add(it) }
            renderBoard(popSet)

            ShiroSoundEngine.triggerHaptic(requireContext(), if (outcome.mergedIndices.isNotEmpty()) 22L else 10L, 115)
            if (outcome.highestMergeValue > 0) {
                ShiroSoundEngine.playTileMerge(outcome.highestMergeValue, prefs.arcadeMuted)
            } else {
                ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
            }

            if (outcome.newlyReached2048) {
                binding.g2048StatusText.text = "2048 ACHIEVED! Keep pushing or enjoy the win!"
                ShiroKonfetti.burstGolden(binding.g2048Konfetti)
                ShiroSoundEngine.playArcadeWin(prefs.arcadeMuted)
            } else if (outcome.gameOver) {
                binding.g2048StatusText.text = "No moves left! Tap Undo or New Game."
                ShiroSoundEngine.playArcadeLose(prefs.arcadeMuted)
            } else {
                binding.g2048StatusText.text = "Swipe tiles to merge toward 2048!"
            }
        }

        val detector = GestureDetector(
            requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    val start = e1 ?: return false
                    val dx = e2.x - start.x
                    val dy = e2.y - start.y
                    if (abs(dx) < 30f && abs(dy) < 30f) return false
                    if (abs(dx) > abs(dy)) {
                        handleSwipe(if (dx > 0) Game2048Engine.Direction.RIGHT else Game2048Engine.Direction.LEFT)
                    } else {
                        handleSwipe(if (dy > 0) Game2048Engine.Direction.DOWN else Game2048Engine.Direction.UP)
                    }
                    return true
                }
            },
        )
        binding.g2048BoardGrid.setOnTouchListener { _, ev ->
            detector.onTouchEvent(ev)
            true
        }

        binding.g2048UndoBtn.setOnClickListener {
            if (engine.undo()) {
                ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
                binding.g2048StatusText.text = "Stepped back one move."
                renderBoard()
            }
        }
        binding.g2048NewBtn.setOnClickListener {
            engine.reset()
            binding.g2048StatusText.text = "Swipe tiles to merge toward 2048!"
            renderBoard()
        }
        binding.g2048MuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            renderBoard()
        }
        binding.g2048CloseBtn.setOnClickListener { dismiss() }

        renderBoard()
    }

    private fun buildGridCells() {
        cells.clear()
        binding.g2048BoardGrid.removeAllViews()
        val marginPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            4f,
            resources.displayMetrics,
        ).toInt()
        for (r in 0 until 4) {
            for (c in 0 until 4) {
                val tv = TextView(requireContext()).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    background = GradientDrawable().apply {
                        cornerRadius = 14f
                        setColor(Color.parseColor("#242D35"))
                    }
                }
                val lp = GridLayout.LayoutParams(
                    GridLayout.spec(r, 1f),
                    GridLayout.spec(c, 1f),
                ).apply {
                    width = 0
                    height = 0
                    setMargins(marginPx, marginPx, marginPx, marginPx)
                }
                binding.g2048BoardGrid.addView(tv, lp)
                cells.add(tv)
            }
        }
    }

    private fun tilePalette(value: Int): Pair<Int, Int> {
        return when (value) {
            0 -> Color.parseColor("#242E38") to Color.TRANSPARENT
            2 -> Color.parseColor("#EEE4DA") to Color.parseColor("#776E65")
            4 -> Color.parseColor("#EDE0C8") to Color.parseColor("#776E65")
            8 -> Color.parseColor("#F2B179") to Color.WHITE
            16 -> Color.parseColor("#F59563") to Color.WHITE
            32 -> Color.parseColor("#F67C5F") to Color.WHITE
            64 -> Color.parseColor("#F65E3B") to Color.WHITE
            128 -> Color.parseColor("#EDCF72") to Color.parseColor("#1D1B1A")
            256 -> Color.parseColor("#EDCC61") to Color.parseColor("#1D1B1A")
            512 -> Color.parseColor("#EDC850") to Color.parseColor("#1D1B1A")
            1024 -> Color.parseColor("#EDC53F") to Color.parseColor("#1D1B1A")
            2048 -> Color.parseColor("#FFD700") to Color.parseColor("#1D1B1A")
            else -> Color.parseColor("#00F5D4") to Color.parseColor("#0A0F14")
        }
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
        const val TAG = "Game2048Dialog"
    }
}
