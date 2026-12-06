package com.coderGtm.yantra.secret

import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import nl.dionsegijn.konfetti.xml.KonfettiView
import kotlin.math.PI
import kotlin.math.sin

/**
 * Secret Command 4 (`party`): Full-screen beat-reactive disco wave visualizer, continuous Konfetti,
 * dancing ShiroPuppyView, upbeat 126 BPM chiptune AudioTrack, and optional camera torch pulse strobe
 * that strictly guarantees torch OFF in onPause() and onDestroyView().
 */
class PartyModeDialogFragment : DialogFragment() {

    private var partyWaveView: PartyWaveCanvasView? = null
    private var konfettiView: KonfettiView? = null
    private var shiroPuppy: ShiroPuppyView? = null

    private var audioTrack: AudioTrack? = null
    private var audioJob: Job? = null
    private var torchJob: Job? = null
    private var konfettiJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var cameraManager: CameraManager? = null
    private var rearFlashId: String? = null
    private var strobeEnabled: Boolean = false
    private var muted: Boolean = false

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
            setBackgroundColor(Color.BLACK)
        }

        val wave = PartyWaveCanvasView(ctx).apply {
            staticMode = app.prefs.disableBlinkingCursor
        }
        partyWaveView = wave
        root.addView(wave, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val konfetti = KonfettiView(ctx).apply {
            isClickable = false
            isFocusable = false
        }
        konfettiView = konfetti
        root.addView(konfetti, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val centerCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val title = TextView(ctx).apply {
            text = "SHIRO PARTY MODE"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val puppy = ShiroPuppyView(ctx).apply {
            staticMode = app.prefs.disableBlinkingCursor
            setState(ShiroPuppyView.ShiroState.COTTONBALL)
            onPuppyTapped = {
                triggerPetBounce(1.22f, 0.80f)
                konfettiView?.let { ShiroKonfetti.burstCelebration(it) }
                ShiroSoundEngine.playShiroBark(muted)
            }
        }
        shiroPuppy = puppy

        val controlsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val strobeBtn = MaterialButton(ctx).apply {
            text = "Strobe: OFF"
            setOnClickListener {
                strobeEnabled = !strobeEnabled
                text = if (strobeEnabled) "Strobe: ON" else "Strobe: OFF"
                if (strobeEnabled) startTorchStrobe() else stopTorchStrobe()
            }
        }
        val muteBtn = MaterialButton(ctx).apply {
            text = "Sound: ON"
            setOnClickListener {
                muted = !muted
                text = if (muted) "Sound: OFF" else "Sound: ON"
                if (muted) stopPartySynth() else startPartySynth()
            }
        }
        val stopBtn = MaterialButton(ctx).apply {
            text = "Stop Party"
            setOnClickListener { dismiss() }
        }
        controlsRow.addView(strobeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        controlsRow.addView(muteBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        controlsRow.addView(stopBtn)

        centerCol.addView(title)
        centerCol.addView(puppy, LinearLayout.LayoutParams(dp(190), dp(190)).apply { topMargin = dp(12); bottomMargin = dp(12) })
        centerCol.addView(controlsRow)
        root.addView(
            centerCol,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        initRearFlashCamera(ctx)
        return root
    }

    override fun onResume() {
        super.onResume()
        partyWaveView?.startLoop()
        startKonfettiLoop()
        if (!muted) startPartySynth()
        if (strobeEnabled) startTorchStrobe()
    }

    override fun onPause() {
        partyWaveView?.stopLoop()
        konfettiJob?.cancel()
        stopPartySynth()
        stopTorchStrobe()
        super.onPause()
    }

    override fun onDestroyView() {
        partyWaveView?.stopLoop()
        konfettiJob?.cancel()
        stopPartySynth()
        stopTorchStrobe()
        partyWaveView = null
        konfettiView = null
        shiroPuppy = null
        super.onDestroyView()
    }

    private fun startKonfettiLoop() {
        konfettiJob?.cancel()
        konfettiJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                konfettiView?.let { ShiroKonfetti.rainParty(it) }
                shiroPuppy?.triggerPetBounce(1.12f, 0.90f)
                delay(2600L)
            }
        }
    }

    private fun startPartySynth() {
        stopPartySynth()
        val sr = ShiroSoundEngine.SAMPLE_RATE
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        }.getOrDefault(0)
        if (minBuf <= 0) return

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuf * 2, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        audioTrack = track
        runCatching { track.play() }.onFailure {
            runCatching { track.release() }
            audioTrack = null
            return
        }

        // 126 BPM joyful C-major pentatonic arcade beat
        val stepSamples = (sr * 60.0 / 126.0 / 4.0).toInt()
        val melody = doubleArrayOf(523.25, 659.25, 783.99, 1046.50, 880.00, 783.99, 659.25, 587.33)
        audioJob = scope.launch {
            val buf = ShortArray(2048)
            var sampleIdx = 0L
            var phase = 0.0
            var bassPhase = 0.0
            try {
                while (isActive && !muted) {
                    for (i in buf.indices) {
                        val step = ((sampleIdx / stepSamples) % 16).toInt()
                        val pos = (sampleIdx % stepSamples).toDouble() / stepSamples
                        val hz = melody[step % melody.size]
                        phase += (2.0 * PI * hz) / sr
                        val lead = (if (sin(phase) >= 0.0) 0.25 else -0.25) * kotlin.math.exp(-4.5 * pos)

                        val bassHz = if (step % 4 < 2) 130.81 else 196.00
                        bassPhase += (2.0 * PI * bassHz) / sr
                        val bass = sin(bassPhase) * 0.28 * kotlin.math.exp(-2.8 * pos)

                        buf[i] = ((lead + bass).coerceIn(-0.9, 0.9) * Short.MAX_VALUE).toInt().toShort()
                        sampleIdx++
                    }
                    if (track.write(buf, 0, buf.size) < 0) break
                }
            } catch (_: Throwable) {
                // Clean exit
            }
        }
    }

    private fun stopPartySynth() {
        audioJob?.cancel()
        audioJob = null
        audioTrack?.let { trk ->
            runCatching { trk.pause() }
            runCatching { trk.flush() }
            runCatching { trk.stop() }
            runCatching { trk.release() }
        }
        audioTrack = null
    }

    private fun initRearFlashCamera(ctx: Context) {
        if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) return
        cameraManager = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        rearFlashId = runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager?.getCameraCharacteristics(id)
                val hasFlash = chars?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars?.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            }
        }.getOrNull()
    }

    private fun startTorchStrobe() {
        val cm = cameraManager ?: return
        val id = rearFlashId ?: return
        torchJob?.cancel()
        torchJob = scope.launch {
            var on = false
            try {
                while (isActive && strobeEnabled) {
                    on = !on
                    runCatching { cm.setTorchMode(id, on) }
                    delay(238L) // ~126 BPM half-beat pulse
                }
            } finally {
                runCatching { cm.setTorchMode(id, false) }
            }
        }
    }

    private fun stopTorchStrobe() {
        torchJob?.cancel()
        torchJob = null
        val cm = cameraManager
        val id = rearFlashId
        if (cm != null && id != null) {
            runCatching { cm.setTorchMode(id, false) }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val TAG = "PartyModeDialog"
    }
}

class PartyWaveCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var staticMode: Boolean = false
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xFF1A0033.toInt(), 0xFF002B36.toInt(), 0xFF2E003E.toInt(), 0xFF003322.toInt())

    fun startLoop() {
        if (staticMode || animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 100f).apply {
            duration = 25_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopLoop() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val idx = ((phase * 2.2f).toInt()) % colors.size
        canvas.drawColor(colors[idx])

        val accentColors = intArrayOf(0x66FF0080, 0x6600F5D4, 0x66FFD700, 0x667C4DFF)
        for (i in 0..3) {
            paint.color = accentColors[i]
            val cx = w * (0.5f + 0.35f * sin(phase * 1.4f + i * 1.6f))
            val cy = h * (0.5f + 0.35f * kotlin.math.cos(phase * 1.1f + i * 1.3f))
            canvas.drawCircle(cx, cy, minOf(w, h) * 0.38f, paint)
        }
    }
}
