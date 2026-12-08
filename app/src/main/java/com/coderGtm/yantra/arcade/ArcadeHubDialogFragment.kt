package com.coderGtm.yantra.arcade

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.DialogArcadeHubBinding
import com.coderGtm.yantra.theme.ThemeRegistry

/**
 * Clean native Arcade Hub chooser launched by `play` with live persistent stats.
 */
class ArcadeHubDialogFragment : DialogFragment() {

    private var _binding: DialogArcadeHubBinding? = null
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
        _binding = DialogArcadeHubBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)

        binding.arcadeHubTitle.setTextColor(resolved.promptAccent)
        binding.orbitHubStats.text = "Best: ${prefs.orbitHighScore} • 3-Ring Graze Reflex"
        binding.fluxHubStats.text = "Solved: ${prefs.fluxSolvedCount} • Streak: ${prefs.fluxBestStreak}"
        binding.snakeHubStats.text = "Best: ${prefs.snakeHighScore} • 3 speeds + swipes"
        binding.g2048HubStats.text = "Best: ${prefs.game2048BestScore} • 4×4 merge + Undo"
        binding.wordleHubStats.text = "Wins: ${prefs.wordleWins} • Streak: ${prefs.wordleStreak}"
        binding.tttHubStats.text = "W ${prefs.tttWins} / D ${prefs.tttDraws} / L ${prefs.tttLosses} • Minimax AI"

        fun updateMuteBtn() {
            binding.arcadeHubMuteBtn.text = if (prefs.arcadeMuted) "SFX OFF" else "SFX ON"
        }
        updateMuteBtn()

        binding.arcadeHubMuteBtn.setOnClickListener {
            prefs.arcadeMuted = !prefs.arcadeMuted
            updateMuteBtn()
        }
        binding.arcadeHubCloseBtn.setOnClickListener { dismiss() }

        binding.cardOrbit.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            OrbitDialogFragment().show(fm, OrbitDialogFragment.TAG)
        }
        binding.cardFlux.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            FluxCircuitDialogFragment().show(fm, FluxCircuitDialogFragment.TAG)
        }

        binding.cardSnake.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            SnakeDialogFragment().show(fm, SnakeDialogFragment.TAG)
        }
        binding.card2048.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            Game2048DialogFragment().show(fm, Game2048DialogFragment.TAG)
        }
        binding.cardWordle.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            WordleDialogFragment().show(fm, WordleDialogFragment.TAG)
        }
        binding.cardTtt.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            TicTacToeDialogFragment().show(fm, TicTacToeDialogFragment.TAG)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "ArcadeHubDialog"
    }
}
