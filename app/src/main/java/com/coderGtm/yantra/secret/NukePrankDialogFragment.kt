package com.coderGtm.yantra.secret

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.ui.effects.ShiroKonfetti
import com.coderGtm.yantra.ui.shiro.ShiroPuppyView
import com.google.android.material.button.MaterialButton
import nl.dionsegijn.konfetti.xml.KonfettiView

/**
 * Secret Command 5 (`nuke`): 5-second dramatic red-alert screen-shake countdown -> white flash ->
 * sudden wholesome spotlight revealing Shiro chewing on the detonator bone.
 */
class NukePrankDialogFragment : DialogFragment() {

    private var timer: CountDownTimer? = null
    private var shakeAnimator: ValueAnimator? = null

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

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#180000"))
        }

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        val alertHeader = TextView(ctx).apply {
            text = "CRITICAL SELF-DESTRUCT INITIATED"
            setTextColor(Color.parseColor("#FF5252"))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val countdownTv = TextView(ctx).apply {
            text = "T-5"
            setTextColor(Color.WHITE)
            textSize = 68f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
        }
        val shiroView = ShiroPuppyView(ctx).apply {
            staticMode = app.prefs.disableBlinkingCursor
            visibility = View.GONE
            setState(ShiroPuppyView.ShiroState.HAPPY_PET, withBone = true)
        }
        val captionTv = TextView(ctx).apply {
            text = "Evacuating terminal buffers..."
            setTextColor(Color.parseColor("#FFCDD2"))
            textSize = 14f
            gravity = Gravity.CENTER
        }
        val closeBtn = MaterialButton(ctx).apply {
            text = "Abort"
            setOnClickListener { dismiss() }
        }

        col.addView(alertHeader)
        col.addView(countdownTv)
        col.addView(shiroView, LinearLayout.LayoutParams(dp(200), dp(200)).apply { bottomMargin = dp(10) })
        col.addView(captionTv)
        col.addView(closeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(20) })

        root.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val flashOverlay = View(ctx).apply {
            setBackgroundColor(Color.WHITE)
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        root.addView(flashOverlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val konfetti = KonfettiView(ctx).apply {
            isClickable = false
            isFocusable = false
        }
        root.addView(konfetti, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        var lastSecond = -1
        timer = object : CountDownTimer(5000L, 100L) {
            override fun onTick(millisUntilFinished: Long) {
                val sec = ((millisUntilFinished + 999L) / 1000L).toInt().coerceIn(1, 5)
                if (sec != lastSecond) {
                    lastSecond = sec
                    countdownTv.text = "T-$sec"
                    ShiroSoundEngine.playAlarmBeep(false)
                    ShiroSoundEngine.triggerHaptic(ctx, 45L, 180)
                    if (!app.prefs.disableBlinkingCursor) {
                        shakeAnimator?.cancel()
                        shakeAnimator = ValueAnimator.ofFloat(-18f, 18f, -12f, 12f, 0f).apply {
                            duration = 280L
                            addUpdateListener { col.translationX = it.animatedValue as Float }
                            start()
                        }
                    }
                }
            }

            override fun onFinish() {
                if (!isAdded) return
                // White flash into wholesome Shiro reveal!
                flashOverlay.alpha = 1f
                root.setBackgroundColor(Color.parseColor("#0D151C"))
                alertHeader.text = "FALSE ALARM"
                alertHeader.setTextColor(Color.parseColor("#FFD54F"))
                countdownTv.visibility = View.GONE
                shiroView.visibility = View.VISIBLE
                shiroView.setState(ShiroPuppyView.ShiroState.HAPPY_PET, withBone = true)
                captionTv.text = "Relax. Shiro ate the detonator. \uD83E\uDDB4"
                captionTv.setTextColor(Color.parseColor("#E0F7FA"))
                captionTv.textSize = 16f
                closeBtn.text = "Phew! Good boy"
                ShiroSoundEngine.playShiroBark(false)
                ShiroSoundEngine.triggerHaptic(ctx, 35L, 140)
                ShiroKonfetti.burstCelebration(konfetti)
                flashOverlay.animate().alpha(0f).setDuration(650L).start()
            }
        }.start()

        return root
    }

    override fun onPause() {
        timer?.cancel()
        shakeAnimator?.cancel()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroyView() {
        timer?.cancel()
        timer = null
        shakeAnimator?.cancel()
        shakeAnimator = null
        ShiroSoundEngine.releaseAll()
        super.onDestroyView()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val TAG = "NukePrankDialog"
    }
}
