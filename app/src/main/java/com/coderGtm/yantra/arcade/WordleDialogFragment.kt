package com.coderGtm.yantra.arcade

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogArcadeWordleBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.effects.ShiroKonfetti

/**
 * Custom 6x5 Wordle board with animated sequential tile flips, spring shake on invalid input,
 * built-in live-colored QWERTY keyboard, SFX, haptics, and persistent streak tracking.
 */
class WordleDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeWordleBinding? = null
    private val binding get() = _binding!!

    private val engine = WordleEngine()
    private val rowLayouts = ArrayList<LinearLayout>(6)
    private val tileViews = Array(6) { ArrayList<TextView>(5) }
    private val keyViews = HashMap<Char, TextView>()
    private var revealing = false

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
        _binding = DialogArcadeWordleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)
        binding.wordleTitleText.setTextColor(resolved.promptAccent)

        buildBoardTiles()
        buildQwertyKeyboard(
            onKey = { ch ->
                if (!revealing && engine.typeLetter(ch)) {
                    ShiroSoundEngine.triggerHaptic(requireContext(), 10L, 90)
                    ShiroSoundEngine.playSoftTap(prefs.arcadeMuted)
                    renderCurrentBoard()
                }
            },
            onBackspace = {
                if (!revealing && engine.backspace()) {
                    ShiroSoundEngine.triggerHaptic(requireContext(), 10L, 80)
                    renderCurrentBoard()
                }
            },
            onEnter = {
                if (!revealing) {
                    handleEnterPress()
                }
            },
        )

        binding.wordleMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            updateHeaderStats()
        }
        binding.wordleNewWordBtn.setOnClickListener {
            revealing = false
            engine.reset()
            binding.wordleMessageText.text = "Guess the 5-letter word in 6 tries."
            renderCurrentBoard()
            renderKeyboardColors()
        }
        binding.wordleCloseBtn.setOnClickListener { dismiss() }

        updateHeaderStats()
        renderCurrentBoard()
        renderKeyboardColors()
    }

    private fun handleEnterPress() {
        val prefs = (requireActivity().application as YantraApplication).prefs
        val row = engine.currentRow
        when (val result = engine.submitCurrentGuess(requireDictionaryMatch = true)) {
            is WordleEngine.SubmitResult.TooShort -> {
                binding.wordleMessageText.text = "Not enough letters."
                shakeRow(row)
                ShiroSoundEngine.triggerHaptic(requireContext(), 45L, 180)
            }
            is WordleEngine.SubmitResult.InvalidWord -> {
                binding.wordleMessageText.text = "Not in word list."
                shakeRow(row)
                ShiroSoundEngine.triggerHaptic(requireContext(), 45L, 180)
            }
            is WordleEngine.SubmitResult.Accepted -> {
                animateRowReveal(result.rowIndex, result.states, prefs.disableBlinkingCursor) {
                    renderKeyboardColors()
                    if (result.won) {
                        prefs.wordlePlayed += 1
                        prefs.wordleWins += 1
                        prefs.wordleStreak += 1
                        if (prefs.wordleStreak > prefs.wordleBestStreak) {
                            prefs.wordleBestStreak = prefs.wordleStreak
                        }
                        updateHeaderStats()
                        binding.wordleMessageText.text = "Solved '${engine.targetWord}' in ${result.rowIndex + 1}/6!"
                        ShiroKonfetti.burstCelebration(binding.wordleKonfetti)
                        ShiroSoundEngine.playArcadeWin(prefs.arcadeMuted)
                        ShiroSoundEngine.triggerHaptic(requireContext(), 55L, 190)
                    } else if (result.lost) {
                        prefs.wordlePlayed += 1
                        prefs.wordleStreak = 0
                        updateHeaderStats()
                        binding.wordleMessageText.text = "Answer: ${engine.targetWord}"
                        ShiroSoundEngine.playArcadeLose(prefs.arcadeMuted)
                    }
                }
            }
        }
    }

    private fun animateRowReveal(
        rowIndex: Int,
        states: List<WordleEngine.LetterState>,
        staticMode: Boolean,
        onComplete: () -> Unit,
    ) {
        val prefs = (requireActivity().application as YantraApplication).prefs
        val tiles = tileViews[rowIndex]
        if (staticMode) {
            tiles.forEachIndexed { col, tv -> styleTile(tv, engine.boardLetters[rowIndex][col], states[col]) }
            onComplete()
            return
        }

        revealing = true
        tiles.forEachIndexed { col, tv ->
            val delayMs = col * 110L
            tv.postDelayed({
                if (_binding == null) return@postDelayed
                ShiroSoundEngine.playWordleFlip(col, prefs.arcadeMuted)
                tv.animate()
                    .rotationX(90f)
                    .setDuration(120L)
                    .withEndAction {
                        if (_binding == null) return@withEndAction
                        styleTile(tv, engine.boardLetters[rowIndex][col], states[col])
                        tv.rotationX = -90f
                        tv.animate()
                            .rotationX(0f)
                            .setDuration(120L)
                            .withEndAction {
                                if (col == tiles.lastIndex) {
                                    revealing = false
                                    onComplete()
                                }
                            }
                            .start()
                    }
                    .start()
            }, delayMs)
        }
    }

    private fun shakeRow(rowIndex: Int) {
        val row = rowLayouts.getOrNull(rowIndex) ?: return
        row.translationX = 18f
        SpringAnimation(row, DynamicAnimation.TRANSLATION_X, 0f).apply {
            spring.stiffness = SpringForce.STIFFNESS_HIGH
            spring.dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY
            start()
        }
    }

    private fun updateHeaderStats() {
        val prefs = (requireActivity().application as YantraApplication).prefs
        binding.wordleStatsText.text = "Wins: ${prefs.wordleWins}  Streak: ${prefs.wordleStreak}"
        binding.wordleMuteBtn.text = if (prefs.arcadeMuted) "MUTED" else "SFX"
    }

    private fun renderCurrentBoard() {
        for (r in 0 until 6) {
            for (c in 0 until 5) {
                styleTile(tileViews[r][c], engine.boardLetters[r][c], engine.boardStates[r][c])
            }
        }
    }

    private fun renderKeyboardColors() {
        keyViews.forEach { (ch, tv) ->
            val st = engine.keyboardStates[ch] ?: WordleEngine.LetterState.UNUSED
            val bg = when (st) {
                WordleEngine.LetterState.CORRECT -> Color.parseColor("#2E7D32")
                WordleEngine.LetterState.PRESENT -> Color.parseColor("#B59F3B")
                WordleEngine.LetterState.ABSENT -> Color.parseColor("#272C32")
                else -> Color.parseColor("#455A64")
            }
            (tv.background as? GradientDrawable)?.setColor(bg)
        }
    }

    private fun styleTile(tv: TextView, letter: Char, state: WordleEngine.LetterState) {
        tv.text = if (letter == ' ') "" else letter.toString()
        val bg = tv.background as? GradientDrawable ?: return
        when (state) {
            WordleEngine.LetterState.UNUSED -> {
                bg.setColor(Color.parseColor("#14191F"))
                bg.setStroke(dp(1), Color.parseColor("#37474F"))
                tv.setTextColor(Color.WHITE)
            }
            WordleEngine.LetterState.PENDING -> {
                bg.setColor(Color.parseColor("#1D242C"))
                bg.setStroke(dp(2), Color.parseColor("#90A4AE"))
                tv.setTextColor(Color.WHITE)
            }
            WordleEngine.LetterState.ABSENT -> {
                bg.setColor(Color.parseColor("#37474F"))
                bg.setStroke(0, Color.TRANSPARENT)
                tv.setTextColor(Color.WHITE)
            }
            WordleEngine.LetterState.PRESENT -> {
                bg.setColor(Color.parseColor("#C59B27"))
                bg.setStroke(0, Color.TRANSPARENT)
                tv.setTextColor(Color.WHITE)
            }
            WordleEngine.LetterState.CORRECT -> {
                bg.setColor(Color.parseColor("#2E7D32"))
                bg.setStroke(0, Color.TRANSPARENT)
                tv.setTextColor(Color.WHITE)
            }
        }
    }

    private fun buildBoardTiles() {
        binding.wordleBoardContainer.removeAllViews()
        rowLayouts.clear()
        val gapPx = dp(4)
        val sizePx = minOf(dp(46), ((resources.displayMetrics.widthPixels - dp(96)) / 5).coerceAtLeast(dp(34)))
        for (r in 0 until 6) {
            tileViews[r].clear()
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (c in 0 until 5) {
                val tv = TextView(requireContext()).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                    background = GradientDrawable().apply { cornerRadius = dp(6).toFloat() }
                }
                val lp = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    setMargins(gapPx / 2, gapPx / 2, gapPx / 2, gapPx / 2)
                }
                row.addView(tv, lp)
                tileViews[r].add(tv)
            }
            binding.wordleBoardContainer.addView(row)
            rowLayouts.add(row)
        }
    }

    private fun buildQwertyKeyboard(
        onKey: (Char) -> Unit,
        onBackspace: () -> Unit,
        onEnter: () -> Unit,
    ) {
        binding.wordleKeyboardContainer.removeAllViews()
        keyViews.clear()
        val rows = listOf("QWERTYUIOP", "ASDFGHJKL", "+ZXCVBNM-")
        val keyH = dp(40)
        val gap = dp(3)

        rows.forEach { spec ->
            val rowLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(4) }
            }
            spec.forEach { sym ->
                val isEnter = sym == '+'
                val isBack = sym == '-'
                val tv = TextView(requireContext()).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isEnter) 10f else 12f)
                    text = when {
                        isEnter -> "ENTER"
                        isBack -> "⌫"
                        else -> sym.toString()
                    }
                    background = GradientDrawable().apply {
                        cornerRadius = dp(6).toFloat()
                        setColor(Color.parseColor("#455A64"))
                    }
                    setOnClickListener {
                        when {
                            isEnter -> onEnter()
                            isBack -> onBackspace()
                            else -> onKey(sym)
                        }
                    }
                }
                val weight = if (isEnter || isBack) 1.55f else 1f
                val lp = LinearLayout.LayoutParams(0, keyH, weight).apply {
                    setMargins(gap / 2, 0, gap / 2, 0)
                }
                rowLayout.addView(tv, lp)
                if (!isEnter && !isBack) {
                    keyViews[sym] = tv
                }
            }
            binding.wordleKeyboardContainer.addView(rowLayout)
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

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
        const val TAG = "WordleDialog"
    }
}
