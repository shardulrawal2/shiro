package com.coderGtm.yantra.easter

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.ActivityZenFocusBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Secret Mode: Distraction-free Zen Pomodoro focus overlay with breathing indicator.
 */
class ZenFocusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityZenFocusBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityZenFocusBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.zenRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val prefs = (application as YantraApplication).prefs
        val totalMinutes = intent.getIntExtra(EXTRA_MINUTES, DEFAULT_MINUTES).coerceIn(1, 180)
        var remainingSec = totalMinutes * 60
        val fmt = SimpleDateFormat("HH:mm", Locale.US)

        binding.zenExitBtn.setOnClickListener { finish() }

        lifecycleScope.launch {
            var phase = 0
            while (true) {
                binding.zenClockText.text = fmt.format(Date())
                val mins = remainingSec / 60
                val secs = remainingSec % 60
                binding.zenTimerText.text = String.format(Locale.US, "Focus %02d:%02d", mins, secs)
                if (!prefs.disableBlinkingCursor) {
                    val exhale = (phase / 4) % 2 == 1
                    binding.zenBreathText.text = if (exhale) "Exhale slowly..." else "Inhale deeply..."
                    val targetScale = if (exhale) 0.85f else 1.25f
                    binding.zenBreathCircle.animate()
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .setDuration(900L)
                        .setInterpolator(AccelerateDecelerateInterpolator())
                        .start()
                }
                delay(1000L)
                phase++
                if (remainingSec > 0) remainingSec--
            }
        }
    }

    companion object {
        const val EXTRA_MINUTES = "zen_minutes"
        const val DEFAULT_MINUTES = 25

        fun createIntent(context: Context, minutes: Int): Intent =
            Intent(context, ZenFocusActivity::class.java).apply {
                putExtra(EXTRA_MINUTES, minutes.coerceIn(1, 180))
            }
    }
}
