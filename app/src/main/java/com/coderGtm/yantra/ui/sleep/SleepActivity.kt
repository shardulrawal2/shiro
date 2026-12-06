package com.coderGtm.yantra.ui.sleep

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.databinding.ActivitySleepBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SCR-14: OLED Minimal Sleep Mode Overlay.
 * While active, CommandDispatcher intercepts incoming commands into sleepQueue until awakened.
 */
class SleepActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySleepBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySleepBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.sleepRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        val app = application as YantraApplication
        app.commandDispatcher.enterSleepMode()

        fun refreshUi() {
            val fmt = SimpleDateFormat("HH:mm", Locale.US)
            binding.sleepClockText.text = fmt.format(Date())
            val queued = app.commandDispatcher.peekSleepQueueSize()
            binding.sleepQueueCountText.text = "Queued commands: $queued"
        }

        refreshUi()
        lifecycleScope.launch {
            while (true) {
                delay(5_000L)
                refreshUi()
            }
        }

        binding.wakeShiroBtn.setOnClickListener { wakeUpAndReturn() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    wakeUpAndReturn()
                }
            },
        )
    }

    private fun wakeUpAndReturn() {
        setResult(RESULT_OK)
        finish()
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, SleepActivity::class.java)
    }
}
