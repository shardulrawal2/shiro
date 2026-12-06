package com.coderGtm.yantra.ui.shiro

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogShiroCompanionBinding
import com.coderGtm.yantra.ui.effects.ShiroKonfetti

/**
 * Interactive glassmorphic companion modal launched by shiro / pet / cottonball / walk / woof
 * or by tapping Shiro inside the cold-launch console banner.
 */
class ShiroCompanionDialogFragment : DialogFragment() {

    private var _binding: DialogShiroCompanionBinding? = null
    private val binding: DialogShiroCompanionBinding get() = _binding!!

    private var muted: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogShiroCompanionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        muted = prefs.arcadeMuted
        binding.companionPuppyView.staticMode = prefs.disableBlinkingCursor

        // Optional Lottie hook if res/raw/shiro_dog exists
        val lottieResId = resources.getIdentifier("shiro_dog", "raw", requireContext().packageName)
        if (lottieResId != 0) {
            binding.companionLottieOptional.setAnimation(lottieResId)
            binding.companionLottieOptional.visibility = View.VISIBLE
            binding.companionPuppyView.visibility = View.GONE
        }

        fun updateStatsUi() {
            val pets = prefs.shiroPetCount
            val heartsFilled = if (pets == 0) 0 else ((pets - 1) % 5) + 1
            val hearts = "\u2665".repeat(heartsFilled) + "\u2661".repeat(5 - heartsFilled)
            binding.companionPetsBadge.text = "Pets: $pets"
            binding.companionHappinessText.text = "Happiness $hearts"
            binding.companionHappinessBar.progress = heartsFilled
        }

        fun updateMuteUi() {
            binding.companionMuteBtn.text = if (muted) "Muted" else "SFX"
        }

        fun doPet() {
            val next = prefs.incrementShiroPetCount()
            updateStatsUi()
            binding.companionPuppyView.setState(ShiroPuppyView.ShiroState.HAPPY_PET)
            ShiroSoundEngine.triggerHaptic(requireContext(), durationMs = 28L, amplitude = 135)
            ShiroSoundEngine.playShiroHappyChime(muted)
            if (next % 5 == 0) {
                binding.companionSpeechBubble.text = "Level Up! $next pets! Best buddy ever!"
                ShiroKonfetti.burstCelebration(binding.companionKonfetti)
                ShiroSoundEngine.playArcadeWin(muted)
            } else {
                val lines = listOf(
                    "Arf! Tail wagging at 60 FPS!",
                    "Woof! Happy cotton-ball wiggles!",
                    "Yip! That felt awesome!",
                    "Bork! Got a biscuit for me?",
                )
                binding.companionSpeechBubble.text = lines[next % lines.size]
            }
        }

        fun doCottonball() {
            binding.companionPuppyView.setState(ShiroPuppyView.ShiroState.COTTONBALL)
            binding.companionSpeechBubble.text = "WATAGASHI! Shiro spun into a fluffy cotton candy ball!"
            ShiroSoundEngine.triggerHaptic(requireContext(), durationMs = 35L, amplitude = 150)
            ShiroSoundEngine.playShiroHappyChime(muted)
        }

        fun doWalk() {
            binding.companionPuppyView.setState(ShiroPuppyView.ShiroState.WALKING)
            binding.companionSpeechBubble.text = "Trotting around your terminal! Stay hydrated, boss!"
            ShiroSoundEngine.triggerHaptic(requireContext(), durationMs = 24L, amplitude = 110)
            ShiroSoundEngine.playShiroBark(muted)
        }

        fun doBark() {
            binding.companionPuppyView.triggerPetBounce(1.16f, 0.86f)
            binding.companionSpeechBubble.text = "WOOF! Ready to launch apps at lightspeed!"
            ShiroSoundEngine.triggerHaptic(requireContext(), durationMs = 30L, amplitude = 160)
            ShiroSoundEngine.playShiroBark(muted)
        }

        updateStatsUi()
        updateMuteUi()

        binding.companionPuppyView.onPuppyTapped = { doPet() }
        binding.companionPetBtn.setOnClickListener { doPet() }
        binding.companionCottonballBtn.setOnClickListener { doCottonball() }
        binding.companionWalkBtn.setOnClickListener { doWalk() }
        binding.companionBarkBtn.setOnClickListener { doBark() }
        binding.companionMuteBtn.setOnClickListener {
            muted = !muted
            prefs.arcadeMuted = muted
            updateMuteUi()
        }
        binding.companionCloseBtn.setOnClickListener { dismiss() }

        when (arguments?.getString(ARG_INITIAL_MODE).orEmpty()) {
            MODE_PET -> binding.companionPuppyView.post {
                updateStatsUi()
                binding.companionPuppyView.setState(ShiroPuppyView.ShiroState.HAPPY_PET)
                ShiroSoundEngine.playShiroHappyChime(muted)
                if (prefs.shiroPetCount > 0 && prefs.shiroPetCount % 5 == 0) {
                    ShiroKonfetti.burstCelebration(binding.companionKonfetti)
                    binding.companionSpeechBubble.text = "Level Up! ${prefs.shiroPetCount} pets! Best buddy ever!"
                } else {
                    binding.companionSpeechBubble.text = "Arf! Thank you for the pets!"
                }
            }
            MODE_COTTONBALL -> binding.companionPuppyView.post { doCottonball() }
            MODE_WALK -> binding.companionPuppyView.post { doWalk() }
            else -> binding.companionPuppyView.post { doBark() }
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
        const val TAG = "ShiroCompanionDialog"
        private const val ARG_INITIAL_MODE = "initial_mode"
        const val MODE_GREET = "greet"
        const val MODE_PET = "pet"
        const val MODE_COTTONBALL = "cottonball"
        const val MODE_WALK = "walk"

        fun newInstance(initialMode: String = MODE_GREET): ShiroCompanionDialogFragment {
            return ShiroCompanionDialogFragment().apply {
                arguments = bundleOf(ARG_INITIAL_MODE to initialMode)
            }
        }
    }
}
