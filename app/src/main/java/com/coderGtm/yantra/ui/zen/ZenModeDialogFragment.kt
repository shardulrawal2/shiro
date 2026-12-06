package com.coderGtm.yantra.ui.zen

import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.Settings
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.databinding.DialogZenModeBinding
import com.coderGtm.yantra.theme.ThemeRegistry
import com.coderGtm.yantra.ui.DialogThemeStyler
import java.util.Locale
import kotlin.math.sin

/**
 * Full-screen Zen Deep Focus Studio with FLAG_KEEP_SCREEN_ON, circular progress ring,
 * breathing pacer (Box 4-4-4-4 / Calm 4-7-8), procedural ambient soundscapes, real DND toggle
 * with filter restoration on exit, task intention banner, and session stats persistence.
 */
class ZenModeDialogFragment : DialogFragment() {

    enum class BreathingPattern { OFF, BOX_4444, CALM_478 }

    private var _binding: DialogZenModeBinding? = null
    private val binding get() = _binding!!

    private var zenAudio: ZenAudioEngine? = null
    private var timer: CountDownTimer? = null

    private var selectedMinutes: Int = 25
    private var totalMillis: Long = 25 * 60_000L
    private var remainingMillis: Long = 25 * 60_000L
    private var running: Boolean = false
    private var breathingPattern: BreathingPattern = BreathingPattern.BOX_4444

    private var dndEnabledByZen: Boolean = false
    private var savedInterruptionFilter: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Shiro_FullScreenDialog)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogZenModeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = requireActivity().application as YantraApplication
        val prefs = app.prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)
        binding.zenStudioTitle.setTextColor(resolved.promptAccent)
        binding.zenRingView.setAccentColor(resolved.promptAccent)

        ViewCompat.setOnApplyWindowInsetsListener(binding.zenRootContainer) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(36 + bars.left, 28 + bars.top, 36 + bars.right, 28 + bars.bottom)
            insets
        }

        selectedMinutes = (arguments?.getInt(ARG_MINUTES) ?: 25).coerceIn(1, 180)
        totalMillis = selectedMinutes * 60_000L
        remainingMillis = totalMillis

        val taskLabel = arguments?.getString(ARG_TASK).orEmpty().trim()
        if (taskLabel.isNotEmpty()) {
            binding.zenIntentionBanner.visibility = View.VISIBLE
            binding.zenIntentionBanner.text = "Focus: $taskLabel"
        }

        zenAudio = ZenAudioEngine()
        binding.zenVolumeSeek.progress = prefs.zenSoundVolume

        fun refreshStats() {
            binding.zenStatsBadge.text =
                "${prefs.zenSessionsCompleted} sessions \u2022 ${prefs.zenTotalMinutes}m"
        }

        fun updatePresetButtons() {
            binding.zenPreset15.alpha = if (selectedMinutes == 15) 1f else 0.55f
            binding.zenPreset25.alpha = if (selectedMinutes == 25) 1f else 0.55f
            binding.zenPreset45.alpha = if (selectedMinutes == 45) 1f else 0.55f
            binding.zenPreset60.alpha = if (selectedMinutes == 60) 1f else 0.55f
        }

        fun updateSoundButtons() {
            val active = ZenAudioEngine.SoundMode.fromId(prefs.zenSoundMode)
            binding.zenSoundOffBtn.alpha = if (active == ZenAudioEngine.SoundMode.OFF) 1f else 0.50f
            binding.zenSoundRainBtn.alpha = if (active == ZenAudioEngine.SoundMode.RAIN) 1f else 0.50f
            binding.zenSoundDroneBtn.alpha = if (active == ZenAudioEngine.SoundMode.DRONE) 1f else 0.50f
            binding.zenSoundChimeBtn.alpha = if (active == ZenAudioEngine.SoundMode.CHIME) 1f else 0.50f
        }

        fun updateBreathButtons() {
            binding.zenBreathOffBtn.alpha = if (breathingPattern == BreathingPattern.OFF) 1f else 0.50f
            binding.zenBreathBoxBtn.alpha = if (breathingPattern == BreathingPattern.BOX_4444) 1f else 0.50f
            binding.zenBreath478Btn.alpha = if (breathingPattern == BreathingPattern.CALM_478) 1f else 0.50f
            binding.zenRingView.setBreathingPattern(breathingPattern)
        }

        fun setDurationMinutes(mins: Int) {
            selectedMinutes = mins
            totalMillis = mins * 60_000L
            remainingMillis = totalMillis
            timer?.cancel()
            startTimer()
            updatePresetButtons()
        }

        binding.zenRingView.onBreathPhaseChanged = { label ->
            _binding?.zenBreathPromptText?.text = label
        }

        binding.zenPreset15.setOnClickListener { setDurationMinutes(15) }
        binding.zenPreset25.setOnClickListener { setDurationMinutes(25) }
        binding.zenPreset45.setOnClickListener { setDurationMinutes(45) }
        binding.zenPreset60.setOnClickListener { setDurationMinutes(60) }

        binding.zenPlayPauseBtn.setOnClickListener {
            if (running) pauseTimer() else startTimer()
        }
        binding.zenResetBtn.setOnClickListener {
            timer?.cancel()
            running = false
            remainingMillis = totalMillis
            binding.zenPlayPauseBtn.text = "Resume"
            updateTimerRing()
        }

        binding.zenDndBtn.setOnClickListener { toggleDnd() }

        fun selectSound(mode: ZenAudioEngine.SoundMode) {
            prefs.zenSoundMode = mode.id
            updateSoundButtons()
            zenAudio?.start(mode, prefs.zenSoundVolume / 100f)
        }
        binding.zenSoundOffBtn.setOnClickListener { selectSound(ZenAudioEngine.SoundMode.OFF) }
        binding.zenSoundRainBtn.setOnClickListener { selectSound(ZenAudioEngine.SoundMode.RAIN) }
        binding.zenSoundDroneBtn.setOnClickListener { selectSound(ZenAudioEngine.SoundMode.DRONE) }
        binding.zenSoundChimeBtn.setOnClickListener { selectSound(ZenAudioEngine.SoundMode.CHIME) }

        binding.zenVolumeSeek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    prefs.zenSoundVolume = progress
                    zenAudio?.volume = progress / 100f
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            },
        )

        binding.zenBreathOffBtn.setOnClickListener {
            breathingPattern = BreathingPattern.OFF
            updateBreathButtons()
        }
        binding.zenBreathBoxBtn.setOnClickListener {
            breathingPattern = BreathingPattern.BOX_4444
            updateBreathButtons()
        }
        binding.zenBreath478Btn.setOnClickListener {
            breathingPattern = BreathingPattern.CALM_478
            updateBreathButtons()
        }

        binding.zenExitBtn.setOnClickListener { dismiss() }

        refreshStats()
        updatePresetButtons()
        updateSoundButtons()
        updateBreathButtons()
        startTimer()
        if (!prefs.disableBlinkingCursor) {
            binding.zenRingView.startHaloLoop()
        }
        val savedSound = ZenAudioEngine.SoundMode.fromId(prefs.zenSoundMode)
        if (savedSound != ZenAudioEngine.SoundMode.OFF) {
            zenAudio?.start(savedSound, prefs.zenSoundVolume / 100f)
        }
    }

    private fun startTimer() {
        timer?.cancel()
        running = true
        binding.zenPlayPauseBtn.text = "Pause"
        timer = object : CountDownTimer(remainingMillis, 250L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingMillis = millisUntilFinished
                updateTimerRing()
            }

            override fun onFinish() {
                remainingMillis = 0L
                running = false
                if (_binding == null) return
                binding.zenPlayPauseBtn.text = "Done"
                updateTimerRing()
                val prefs = (requireActivity().application as YantraApplication).prefs
                prefs.recordZenSession(selectedMinutes)
                binding.zenStatsBadge.text =
                    "${prefs.zenSessionsCompleted} sessions \u2022 ${prefs.zenTotalMinutes}m"
                ShiroSoundEngine.playShiroHappyChime(false)
                ShiroSoundEngine.triggerHaptic(requireContext(), 80L, 180)
                binding.zenBreathPromptText.text = "Session complete! Mind refreshed."
            }
        }.start()
    }

    private fun pauseTimer() {
        timer?.cancel()
        running = false
        binding.zenPlayPauseBtn.text = "Resume"
    }

    private fun updateTimerRing() {
        if (_binding == null) return
        val secs = (remainingMillis / 1000L).coerceAtLeast(0L)
        val mm = secs / 60L
        val ss = secs % 60L
        val formatted = String.format(Locale.US, "%02d:%02d", mm, ss)
        val progress = if (totalMillis > 0L) remainingMillis.toFloat() / totalMillis.toFloat() else 0f
        binding.zenRingView.setTimerState(formatted, progress)
    }

    private fun toggleDnd() {
        val nm = requireContext().getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!nm.isNotificationPolicyAccessGranted) {
            Toast.makeText(requireContext(), "Grant Do Not Disturb access for Zen DND.", Toast.LENGTH_SHORT).show()
            runCatching {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            return
        }
        runCatching {
            if (!dndEnabledByZen) {
                savedInterruptionFilter = nm.currentInterruptionFilter
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                dndEnabledByZen = true
                binding.zenDndBtn.text = "DND: ON"
            } else {
                val restore = savedInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(restore)
                dndEnabledByZen = false
                binding.zenDndBtn.text = "DND: OFF"
            }
        }
    }

    private fun restoreDndIfNeeded() {
        if (!dndEnabledByZen) return
        val ctx = context ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.isNotificationPolicyAccessGranted) {
            runCatching {
                nm.setInterruptionFilter(savedInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        }
        dndEnabledByZen = false
    }

    override fun onPause() {
        _binding?.zenRingView?.stopHaloLoop()
        zenAudio?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        timer?.cancel()
        _binding?.zenRingView?.stopHaloLoop()
        zenAudio?.stop()
        zenAudio = null
        restoreDndIfNeeded()
        dialog?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "ZenModeDialog"
        private const val ARG_MINUTES = "minutes"
        private const val ARG_TASK = "task"

        fun newInstance(minutes: Int = 25, taskName: String = ""): ZenModeDialogFragment {
            return ZenModeDialogFragment().apply {
                bundleOf(ARG_MINUTES to minutes, ARG_TASK to taskName).let { arguments = it }
            }
        }
    }
}

class ZenTimerHaloView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var onBreathPhaseChanged: ((String) -> Unit)? = null

    private var timeText: String = "25:00"
    private var progress: Float = 1f
    private var pattern: ZenModeDialogFragment.BreathingPattern = ZenModeDialogFragment.BreathingPattern.BOX_4444
    private var elapsedBreathSec: Float = 0f
    private var lastBreathLabel: String = ""

    private var accentColor: Int = Color.parseColor("#4FC3F7")
    private var haloAnimator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = Color.parseColor("#182530")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        strokeCap = Paint.Cap.ROUND
        color = accentColor
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#224FC3F7")
    }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(DialogThemeStyler.monoFont(context), Typeface.BOLD)
        fontFeatureSettings = "tnum"
    }
    private val workRect = RectF()

    fun setAccentColor(color: Int) {
        accentColor = color
        arcPaint.color = color
        invalidate()
    }

    fun setTimerState(formatted: String, frac: Float) {
        timeText = formatted
        progress = frac.coerceIn(0f, 1f)
        invalidate()
    }

    fun setBreathingPattern(newPattern: ZenModeDialogFragment.BreathingPattern) {
        pattern = newPattern
        elapsedBreathSec = 0f
        if (newPattern == ZenModeDialogFragment.BreathingPattern.OFF) {
            onBreathPhaseChanged?.invoke("Timer active")
        }
        invalidate()
    }

    fun startHaloLoop() {
        if (haloAnimator?.isRunning == true) return
        lastFrameMs = System.currentTimeMillis()
        haloAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 16_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.currentTimeMillis()
                val dt = ((now - lastFrameMs).coerceIn(1L, 64L)) / 1000f
                lastFrameMs = now
                elapsedBreathSec += dt
                invalidate()
            }
            start()
        }
    }

    fun stopHaloLoop() {
        haloAnimator?.cancel()
        haloAnimator = null
    }

    private fun currentBreathScaleAndLabel(): Pair<Float, String> {
        return when (pattern) {
            ZenModeDialogFragment.BreathingPattern.OFF -> {
                val subtle = 0.65f + 0.04f * sin(elapsedBreathSec * 1.2f)
                subtle to "Timer active"
            }
            ZenModeDialogFragment.BreathingPattern.BOX_4444 -> {
                val c = elapsedBreathSec % 16f
                when {
                    c < 4f -> (0.52f + 0.34f * (c / 4f)) to "Inhale (${4 - c.toInt()}s)"
                    c < 8f -> 0.86f to "Hold (${4 - (c - 4f).toInt()}s)"
                    c < 12f -> (0.86f - 0.34f * ((c - 8f) / 4f)) to "Exhale (${4 - (c - 8f).toInt()}s)"
                    else -> 0.52f to "Rest (${4 - (c - 12f).toInt()}s)"
                }
            }
            ZenModeDialogFragment.BreathingPattern.CALM_478 -> {
                val c = elapsedBreathSec % 19f
                when {
                    c < 4f -> (0.50f + 0.38f * (c / 4f)) to "Inhale (${4 - c.toInt()}s)"
                    c < 11f -> 0.88f to "Hold (${7 - (c - 4f).toInt()}s)"
                    else -> (0.88f - 0.38f * ((c - 11f) / 8f)) to "Exhale (${8 - (c - 11f).toInt()}s)"
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.42f

        val (haloFrac, label) = currentBreathScaleAndLabel()
        if (label != lastBreathLabel) {
            lastBreathLabel = label
            onBreathPhaseChanged?.invoke(label)
        }

        haloPaint.color = Color.argb(46, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        canvas.drawCircle(cx, cy, r * haloFrac, haloPaint)

        workRect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawOval(workRect, trackPaint)
        canvas.drawArc(workRect, -90f, 360f * progress, false, arcPaint)

        timePaint.textSize = r * 0.46f
        val fm = timePaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(timeText, cx, baseline, timePaint)
    }
}
