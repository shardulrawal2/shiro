package com.coderGtm.yantra.ui.zen

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.coderGtm.yantra.audio.ShiroSoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Continuous procedural 44.1 kHz ambient soundscape synthesizer for Zen Focus Studio
 * (Rain brown-noise + water droplets, 432 Hz Deep Drone, and Tibetan Singing Bowl Chime).
 */
class ZenAudioEngine {

    enum class SoundMode(val id: Int, val label: String) {
        OFF(0, "Off"),
        RAIN(1, "Rain"),
        DRONE(2, "Deep Drone"),
        CHIME(3, "Tibetan Chime");

        companion object {
            fun fromId(id: Int): SoundMode = entries.firstOrNull { it.id == id } ?: OFF
        }
    }

    private var track: AudioTrack? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var mode: SoundMode = SoundMode.OFF
        private set

    @Volatile
    var volume: Float = 0.45f

    fun start(soundMode: SoundMode, initialVolume: Float) {
        volume = initialVolume.coerceIn(0f, 1f)
        if (soundMode == SoundMode.OFF) {
            stop()
            return
        }
        if (mode == soundMode && job?.isActive == true) {
            return
        }
        stop()
        mode = soundMode

        val sr = ShiroSoundEngine.SAMPLE_RATE
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        }.getOrDefault(0)
        if (minBuf <= 0) return

        val at = runCatching {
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

        track = at
        runCatching { at.play() }.onFailure {
            runCatching { at.release() }
            track = null
            return
        }

        job = scope.launch {
            val buf = ShortArray(2048)
            val rng = Random(108)
            var brownState = 0.0
            var phase1 = 0.0
            var phase2 = 0.0
            var phase3 = 0.0
            var dropSampleCounter = 0L
            var chimeStrikeSample = 0L

            try {
                while (isActive && mode != SoundMode.OFF) {
                    val vol = volume.toDouble()
                    for (i in buf.indices) {
                        val rawSample = when (mode) {
                            SoundMode.OFF -> 0.0
                            SoundMode.RAIN -> {
                                // Smooth low-passed pink/brown rain bed + gentle droplet ping
                                val white = rng.nextDouble() * 2.0 - 1.0
                                brownState = (brownState * 0.96 + white * 0.04).coerceIn(-1.0, 1.0)
                                dropSampleCounter++
                                val period = sr * 3
                                val dropPos = (dropSampleCounter % period).toDouble() / sr
                                val dropPing = if (dropPos < 0.08) {
                                    sin(2.0 * PI * 1480.0 * dropPos) * exp(-35.0 * dropPos) * 0.12
                                } else 0.0
                                brownState * 1.45 + white * 0.08 + dropPing
                            }
                            SoundMode.DRONE -> {
                                phase1 += (2.0 * PI * 108.0) / sr
                                phase2 += (2.0 * PI * 216.0) / sr
                                phase3 += (2.0 * PI * 324.0) / sr
                                val breathMod = 0.72 + 0.28 * sin(2.0 * PI * (dropSampleCounter.toDouble() / sr) * 0.12)
                                dropSampleCounter++
                                (0.55 * sin(phase1) + 0.30 * sin(phase2) + 0.15 * sin(phase3)) * breathMod * 0.45
                            }
                            SoundMode.CHIME -> {
                                val bowlCycle = (chimeStrikeSample % (sr * 6)).toDouble() / sr
                                chimeStrikeSample++
                                val bowlEnv = exp(-0.62 * bowlCycle)
                                phase1 += (2.0 * PI * 432.0) / sr
                                phase2 += (2.0 * PI * 648.0) / sr
                                phase3 += (2.0 * PI * 866.0) / sr
                                (0.65 * sin(phase1) + 0.25 * sin(phase2) + 0.10 * sin(phase3)) * bowlEnv * 0.55
                            }
                        }
                        val clamped = (rawSample * vol).coerceIn(-0.95, 0.95)
                        buf[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
                    }
                    val written = at.write(buf, 0, buf.size)
                    if (written < 0) break
                }
            } catch (_: Throwable) {
                // Clean exit on stop/release
            }
        }
    }

    fun stop() {
        mode = SoundMode.OFF
        job?.cancel()
        job = null
        track?.let { at ->
            runCatching { at.pause() }
            runCatching { at.flush() }
            runCatching { at.stop() }
            runCatching { at.release() }
        }
        track = null
    }
}
