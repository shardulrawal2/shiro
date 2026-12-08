package com.coderGtm.yantra.ui.zen

import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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
import android.widget.Toast
import androidx.core.graphics.ColorUtils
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
 * Minimalist, serene full-screen Zen Focus Sanctuary with FLAG_KEEP_SCREEN_ON, ultra-thin
 * orbital timer arc, living radial breathing mist, subtle auto-dimming pill dock, soundscape
 * chooser, and real Do Not Disturb filter preservation.
 */
class ZenModeDialogFragment : DialogFragment() {

    enum class BreathingPattern(val label: String) {
        BOX_4444("Box 4-4-4-4"),
        CALM_478("Calm 4-7-8"),
        OFF("Gentle Pulse"),
    }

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
    private var dockDimRunnable: Runnable? = null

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
        val calmAccent = ColorUtils.blendARGB(Color.parseColor("#94A3B8"), resolved.promptAccent, 0.38f)
        binding.zenRingView.setAccentColor(calmAccent)

        ViewCompat.setOnApplyWindowInsetsListener(binding.zenRootContainer) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val hPad = (24f * resources.displayMetrics.density).toInt()
            val vPad = (20f * resources.displayMetrics.density).toInt()
            root.setPadding(hPad + bars.left, vPad + bars.top, hPad + bars.right, vPad + bars.bottom)
            insets
        }

        selectedMinutes = (arguments?.getInt(ARG_MINUTES) ?: 25).coerceIn(1, 180)
        totalMillis = selectedMinutes * 60_000L
        remainingMillis = totalMillis

        val taskLabel = arguments?.getString(ARG_TASK).orEmpty().trim()
        if (taskLabel.isNotEmpty()) {
            binding.zenIntentionBanner.visibility = View.VISIBLE
            binding.zenIntentionBanner.text = taskLabel
        }

        zenAudio = ZenAudioEngine()

        fun refreshHudPills() {
            binding.zenStatsBadge.text =
                "${prefs.zenSessionsCompleted} sessions \u2022 ${prefs.zenTotalMinutes}m"
            binding.zenDurationBtn.text = "${selectedMinutes}m"
            val soundMode = ZenAudioEngine.SoundMode.fromId(prefs.zenSoundMode)
            binding.zenAtmosphereBtn.text = buildString {
                append(
                    when (soundMode) {
                        ZenAudioEngine.SoundMode.OFF -> "Silent"
                        ZenAudioEngine.SoundMode.RAIN -> "Rain"
                        ZenAudioEngine.SoundMode.DRONE -> "Drone"
                        ZenAudioEngine.SoundMode.CHIME -> "Chime"
                    },
                )
                if (dndEnabledByZen) append(" • DND")
            }
        }

        fun wakeDockAndScheduleDim() {
            val dock = _binding?.zenBottomDock ?: return
            dockDimRunnable?.let { dock.removeCallbacks(it) }
            dock.animate().alpha(1f).setDuration(220L).start()
            if (running && !prefs.disableBlinkingCursor) {
                val r = Runnable {
                    _binding?.zenBottomDock?.animate()?.alpha(0.36f)?.setDuration(750L)?.start()
                }
                dockDimRunnable = r
                dock.postDelayed(r, 4_000L)
            }
        }

        binding.zenRootContainer.setOnClickListener { wakeDockAndScheduleDim() }
        binding.zenRingView.setOnClickListener {
            wakeDockAndScheduleDim()
            if (running) pauseTimer() else startTimer()
        }

        binding.zenRingView.onBreathPhaseChanged = { label ->
            _binding?.zenBreathPromptText?.text = label
        }

        binding.zenPlayPauseBtn.setOnClickListener {
            wakeDockAndScheduleDim()
            if (running) pauseTimer() else startTimer()
        }

        binding.zenDurationBtn.setOnClickListener {
            wakeDockAndScheduleDim()
            val presets = listOf(15, 25, 45, 60)
            val rows = presets.map { mins ->
                DialogThemeStyler.ChooserRow(
                    title = "$mins Minutes",
                    badge = if (selectedMinutes == mins) "ACTIVE" else null,
                )
            } + DialogThemeStyler.ChooserRow(
                title = "Reset Timer",
                subtitle = "Restart current ${selectedMinutes}m session",
            )
            DialogThemeStyler.showActionChooserModal(
                context = requireContext(),
                title = "Session Duration",
                rows = rows,
                accentColor = calmAccent,
                onSelected = { idx ->
                    if (idx < presets.size) {
                        selectedMinutes = presets[idx]
                        totalMillis = selectedMinutes * 60_000L
                        remainingMillis = totalMillis
                        startTimer()
                    } else {
                        timer?.cancel()
                        running = false
                        remainingMillis = totalMillis
                        binding.zenPlayPauseBtn.text = "Resume"
                        updateTimerRing()
                    }
                    refreshHudPills()
                    wakeDockAndScheduleDim()
                },
            )
        }

        binding.zenAtmosphereBtn.setOnClickListener {
            wakeDockAndScheduleDim()
            openAtmosphereModal(prefs, calmAccent) { refreshHudPills() }
        }

        binding.zenExitBtn.setOnClickListener { dismiss() }

        refreshHudPills()
        binding.zenRingView.setBreathingPattern(breathingPattern)
        startTimer()
        wakeDockAndScheduleDim()

        if (!prefs.disableBlinkingCursor) {
            binding.zenRingView.startHaloLoop()
        }
        val savedSound = ZenAudioEngine.SoundMode.fromId(prefs.zenSoundMode)
        if (savedSound != ZenAudioEngine.SoundMode.OFF) {
            zenAudio?.start(savedSound, prefs.zenSoundVolume / 100f)
        }
    }

    private fun openAtmosphereModal(
        prefs: com.coderGtm.yantra.prefs.YantraPrefs,
        calmAccent: Int,
        onUpdated: () -> Unit,
    ) {
        val currentSound = ZenAudioEngine.SoundMode.fromId(prefs.zenSoundMode)
        val rows = listOf(
            DialogThemeStyler.ChooserRow("Sound: Silent", badge = if (currentSound == ZenAudioEngine.SoundMode.OFF) "ON" else null),
            DialogThemeStyler.ChooserRow("Sound: Gentle Rain", badge = if (currentSound == ZenAudioEngine.SoundMode.RAIN) "ON" else null),
            DialogThemeStyler.ChooserRow("Sound: Deep Drone", badge = if (currentSound == ZenAudioEngine.SoundMode.DRONE) "ON" else null),
            DialogThemeStyler.ChooserRow("Sound: Soft Chime", badge = if (currentSound == ZenAudioEngine.SoundMode.CHIME) "ON" else null),
            DialogThemeStyler.ChooserRow(
                "Breath Cadence",
                subtitle = "Current: ${breathingPattern.label} (tap to cycle)",
            ),
            DialogThemeStyler.ChooserRow(
                "Volume Level",
                subtitle = "Current: ${prefs.zenSoundVolume}% (cycles 25 / 50 / 75 / 100%)",
            ),
            DialogThemeStyler.ChooserRow(
                "Do Not Disturb",
                subtitle = if (dndEnabledByZen) "Currently silencing notifications" else "Mute distractions during focus",
                badge = if (dndEnabledByZen) "ON" else "OFF",
            ),
        )
        DialogThemeStyler.showActionChooserModal(
            context = requireContext(),
            title = "Atmosphere & Stillness",
            rows = rows,
            accentColor = calmAccent,
            onSelected = { idx ->
                when (idx) {
                    in 0..3 -> {
                        val mode = when (idx) {
                            1 -> ZenAudioEngine.SoundMode.RAIN
                            2 -> ZenAudioEngine.SoundMode.DRONE
                            3 -> ZenAudioEngine.SoundMode.CHIME
                            else -> ZenAudioEngine.SoundMode.OFF
                        }
                        prefs.zenSoundMode = mode.id
                        zenAudio?.start(mode, prefs.zenSoundVolume / 100f)
                    }
                    4 -> {
                        breathingPattern = when (breathingPattern) {
                            BreathingPattern.BOX_4444 -> BreathingPattern.CALM_478
                            BreathingPattern.CALM_478 -> BreathingPattern.OFF
                            BreathingPattern.OFF -> BreathingPattern.BOX_4444
                        }
                        binding.zenRingView.setBreathingPattern(breathingPattern)
                    }
                    5 -> {
                        val nextVol = when {
                            prefs.zenSoundVolume < 35 -> 50
                            prefs.zenSoundVolume < 65 -> 75
                            prefs.zenSoundVolume < 90 -> 100
                            else -> 25
                        }
                        prefs.zenSoundVolume = nextVol
                        zenAudio?.volume = nextVol / 100f
                    }
                    6 -> toggleDnd()
                }
                onUpdated()
            },
        )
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
                binding.zenPlayPauseBtn.text = "Begin Again"
                binding.zenBottomDock.animate().alpha(1f).setDuration(300L).start()
                updateTimerRing()
                val prefs = (requireActivity().application as YantraApplication).prefs
                prefs.recordZenSession(selectedMinutes)
                binding.zenStatsBadge.text =
                    "${prefs.zenSessionsCompleted} sessions \u2022 ${prefs.zenTotalMinutes}m"
                ShiroSoundEngine.playShiroHappyChime(false)
                ShiroSoundEngine.triggerHaptic(requireContext(), 70L, 160)
                binding.zenBreathPromptText.text = "Stillness complete."
            }
        }.start()
    }

    private fun pauseTimer() {
        timer?.cancel()
        running = false
        binding.zenPlayPauseBtn.text = "Resume"
        _binding?.zenBottomDock?.animate()?.alpha(1f)?.setDuration(220L)?.start()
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
            } else {
                val restore = savedInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(restore)
                dndEnabledByZen = false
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

    override fun onResume() {
        super.onResume()
        val app = activity?.application as? YantraApplication ?: return
        if (!app.prefs.disableBlinkingCursor) {
            _binding?.zenRingView?.startHaloLoop()
        }
        val mode = ZenAudioEngine.SoundMode.fromId(app.prefs.zenSoundMode)
        if (mode != ZenAudioEngine.SoundMode.OFF) {
            zenAudio?.start(mode, app.prefs.zenSoundVolume / 100f)
        }
    }

    override fun onDestroyView() {
        dockDimRunnable?.let { _binding?.zenBottomDock?.removeCallbacks(it) }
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

    private var accentColor: Int = Color.parseColor("#94A3B8")
    private var haloAnimator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        color = Color.parseColor("#161D29")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f
        strokeCap = Paint.Cap.ROUND
        color = accentColor
    }
    private val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F1F5F9")
        textAlign = Paint.Align.CENTER
        typeface = DialogThemeStyler.monoFont(context)
        fontFeatureSettings = "tnum"
        letterSpacing = -0.02f
    }
    private val workRect = RectF()
    private var lastShaderRadius: Float = -1f

    fun setAccentColor(color: Int) {
        accentColor = color
        arcPaint.color = color
        lastShaderRadius = -1f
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
            onBreathPhaseChanged?.invoke("Stillness")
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
                val subtle = 0.62f + 0.04f * sin(elapsedBreathSec * 1.1f)
                subtle to "Stillness"
            }
            ZenModeDialogFragment.BreathingPattern.BOX_4444 -> {
                val c = elapsedBreathSec % 16f
                when {
                    c < 4f -> (0.48f + 0.42f * (c / 4f)) to "Inhale · ${4 - c.toInt()}"
                    c < 8f -> 0.90f to "Hold · ${4 - (c - 4f).toInt()}"
                    c < 12f -> (0.90f - 0.42f * ((c - 8f) / 4f)) to "Exhale · ${4 - (c - 8f).toInt()}"
                    else -> 0.48f to "Rest · ${4 - (c - 12f).toInt()}"
                }
            }
            ZenModeDialogFragment.BreathingPattern.CALM_478 -> {
                val c = elapsedBreathSec % 19f
                when {
                    c < 4f -> (0.46f + 0.44f * (c / 4f)) to "Inhale · ${4 - c.toInt()}"
                    c < 11f -> 0.90f to "Hold · ${7 - (c - 4f).toInt()}"
                    else -> (0.90f - 0.44f * ((c - 11f) / 8f)) to "Exhale · ${8 - (c - 11f).toInt()}"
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
        val ringR = minOf(w, h) * 0.43f

        val (haloFrac, label) = currentBreathScaleAndLabel()
        if (label != lastBreathLabel) {
            lastBreathLabel = label
            onBreathPhaseChanged?.invoke(label)
        }

        // Soft diffused breathing aura with zero hard edges
        val mistR = (ringR * haloFrac).coerceAtLeast(12f)
        if (kotlin.math.abs(mistR - lastShaderRadius) > 0.5f) {
            lastShaderRadius = mistR
            val innerCol = Color.argb(48, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            val midCol = Color.argb(18, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            mistPaint.shader = RadialGradient(
                cx,
                cy,
                mistR,
                intArrayOf(innerCol, midCol, Color.TRANSPARENT),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, mistR, mistPaint)

        // Hair-thin geometric track & active arc
        workRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        canvas.drawOval(workRect, trackPaint)
        canvas.drawArc(workRect, -90f, 360f * progress, false, arcPaint)

        // Clean ultra-legible tabular clock centered in calm space
        timePaint.textSize = ringR * 0.44f
        val fm = timePaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(timeText, cx, baseline, timePaint)
    }
}
