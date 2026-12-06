package com.coderGtm.yantra.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Shared procedural 44.1 kHz AudioTrack PCM synthesizer + API 24-compatible haptics engine.
 * Used across Shiro Companion, Arcade games, Zen Mode, Vibe presets, and Secret Modes.
 */
object ShiroSoundEngine {
    const val SAMPLE_RATE = 44_100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val activeTracks = ConcurrentHashMap.newKeySet<AudioTrack>()
    private val cleanupJobs = ConcurrentHashMap.newKeySet<Job>()

    data class NoteSpec(
        val freqStartHz: Double,
        val freqEndHz: Double = freqStartHz,
        val durationMs: Int,
        val volume: Double = 0.55,
        val waveform: Waveform = Waveform.SINE,
        val gapAfterMs: Int = 0,
    )

    enum class Waveform { SINE, SQUARE, TRIANGLE, SOFT_BELL }

    fun releaseAll() {
        cleanupJobs.forEach { it.cancel() }
        cleanupJobs.clear()
        val snapshot = activeTracks.toList()
        activeTracks.clear()
        snapshot.forEach { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
            }
            runCatching { track.release() }
        }
    }

    fun playShiroBark(muted: Boolean = false) {
        if (muted) return
        playSequence(
            listOf(
                NoteSpec(340.0, 620.0, durationMs = 75, volume = 0.60, waveform = Waveform.TRIANGLE, gapAfterMs = 45),
                NoteSpec(460.0, 290.0, durationMs = 95, volume = 0.65, waveform = Waveform.TRIANGLE, gapAfterMs = 0),
            ),
        )
    }

    fun playShiroHappyChime(muted: Boolean = false) {
        if (muted) return
        playSequence(
            listOf(
                NoteSpec(523.25, durationMs = 65, volume = 0.48, waveform = Waveform.SOFT_BELL, gapAfterMs = 10),
                NoteSpec(659.25, durationMs = 65, volume = 0.50, waveform = Waveform.SOFT_BELL, gapAfterMs = 10),
                NoteSpec(783.99, durationMs = 75, volume = 0.52, waveform = Waveform.SOFT_BELL, gapAfterMs = 10),
                NoteSpec(1046.50, durationMs = 150, volume = 0.55, waveform = Waveform.SOFT_BELL),
            ),
        )
    }

    fun playSoftTap(muted: Boolean = false) {
        if (muted) return
        playSequence(listOf(NoteSpec(880.0, 520.0, durationMs = 24, volume = 0.32, waveform = Waveform.SINE)))
    }

    fun playArcadeEat(muted: Boolean = false) {
        if (muted) return
        playSequence(listOf(NoteSpec(520.0, 920.0, durationMs = 65, volume = 0.45, waveform = Waveform.SQUARE)))
    }

    fun playTileMerge(tileValue: Int, muted: Boolean = false) {
        if (muted) return
        val semitones = Integer.numberOfTrailingZeros(tileValue.coerceAtLeast(2)).coerceIn(1, 11)
        val pitch = 293.66 * Math.pow(2.0, semitones / 12.0)
        playSequence(listOf(NoteSpec(pitch, pitch * 1.15, durationMs = 55, volume = 0.40, waveform = Waveform.SOFT_BELL)))
    }

    fun playWordleFlip(stepIndex: Int, muted: Boolean = false) {
        if (muted) return
        val base = 420.0 + (stepIndex.coerceIn(0, 5) * 65.0)
        playSequence(listOf(NoteSpec(base, base * 1.08, durationMs = 42, volume = 0.35, waveform = Waveform.TRIANGLE)))
    }

    fun playArcadeWin(muted: Boolean = false) {
        if (muted) return
        playSequence(
            listOf(
                NoteSpec(523.25, durationMs = 85, volume = 0.50, waveform = Waveform.TRIANGLE, gapAfterMs = 15),
                NoteSpec(659.25, durationMs = 85, volume = 0.50, waveform = Waveform.TRIANGLE, gapAfterMs = 15),
                NoteSpec(783.99, durationMs = 95, volume = 0.52, waveform = Waveform.TRIANGLE, gapAfterMs = 15),
                NoteSpec(1046.50, durationMs = 240, volume = 0.58, waveform = Waveform.SOFT_BELL),
            ),
        )
    }

    fun playArcadeLose(muted: Boolean = false) {
        if (muted) return
        playSequence(
            listOf(
                NoteSpec(349.23, 293.66, durationMs = 140, volume = 0.48, waveform = Waveform.TRIANGLE, gapAfterMs = 25),
                NoteSpec(246.94, 174.61, durationMs = 240, volume = 0.50, waveform = Waveform.SINE),
            ),
        )
    }

    fun playKonamiFanfare(muted: Boolean = false) {
        if (muted) return
        playSequence(
            listOf(
                NoteSpec(523.25, durationMs = 80, volume = 0.52, waveform = Waveform.SQUARE, gapAfterMs = 18),
                NoteSpec(659.25, durationMs = 80, volume = 0.52, waveform = Waveform.SQUARE, gapAfterMs = 18),
                NoteSpec(783.99, durationMs = 80, volume = 0.54, waveform = Waveform.SQUARE, gapAfterMs = 18),
                NoteSpec(1046.50, durationMs = 110, volume = 0.58, waveform = Waveform.SQUARE, gapAfterMs = 28),
                NoteSpec(783.99, durationMs = 85, volume = 0.52, waveform = Waveform.SQUARE, gapAfterMs = 18),
                NoteSpec(1046.50, durationMs = 310, volume = 0.62, waveform = Waveform.SOFT_BELL),
            ),
        )
    }

    fun playSubBassBoom(muted: Boolean = false) {
        if (muted) return
        playSequence(listOf(NoteSpec(95.0, 34.0, durationMs = 850, volume = 0.72, waveform = Waveform.SINE)))
    }

    fun playAlarmBeep(muted: Boolean = false) {
        if (muted) return
        playSequence(listOf(NoteSpec(880.0, 880.0, durationMs = 70, volume = 0.45, waveform = Waveform.SQUARE)))
    }

    fun playSequence(notes: List<NoteSpec>): Job {
        val job = scope.launch {
            val samples = synthesizeNotes(notes)
            if (samples.isEmpty()) return@launch
            playStaticSamples(samples)
        }
        cleanupJobs.add(job)
        job.invokeOnCompletion { cleanupJobs.remove(job) }
        return job
    }

    fun synthesizeNotes(notes: List<NoteSpec>): ShortArray {
        if (notes.isEmpty()) return ShortArray(0)
        val totalSamples = notes.sumOf {
            ((it.durationMs + it.gapAfterMs) * SAMPLE_RATE) / 1000
        }.coerceAtLeast(1)
        val pcm = ShortArray(totalSamples)
        var cursor = 0
        for (note in notes) {
            val noteSamples = (note.durationMs * SAMPLE_RATE) / 1000
            val gapSamples = (note.gapAfterMs * SAMPLE_RATE) / 1000
            var phase = 0.0
            val attack = (noteSamples * 0.10).toInt().coerceAtLeast(1)
            val release = (noteSamples * 0.25).toInt().coerceAtLeast(1)
            for (i in 0 until noteSamples) {
                if (cursor >= pcm.size) break
                val tNorm = i.toDouble() / noteSamples.coerceAtLeast(1)
                val freq = note.freqStartHz + (note.freqEndHz - note.freqStartHz) * tNorm
                phase += (2.0 * PI * freq) / SAMPLE_RATE
                val raw = when (note.waveform) {
                    Waveform.SINE -> sin(phase)
                    Waveform.SQUARE -> if (sin(phase) >= 0.0) 0.55 else -0.55
                    Waveform.TRIANGLE -> (2.0 / PI) * kotlin.math.asin(sin(phase))
                    Waveform.SOFT_BELL -> {
                        val decay = exp(-3.5 * tNorm)
                        (0.75 * sin(phase) + 0.25 * sin(phase * 2.0)) * decay
                    }
                }
                val env = when {
                    i < attack -> i.toDouble() / attack
                    i > noteSamples - release -> ((noteSamples - i).toDouble() / release).coerceAtLeast(0.0)
                    else -> 1.0
                }
                val value = (raw * env * note.volume * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[cursor++] = value.toShort()
            }
            cursor = (cursor + gapSamples).coerceAtMost(pcm.size)
        }
        return pcm
    }

    private suspend fun playStaticSamples(pcm: ShortArray) {
        val byteLen = pcm.size * 2
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        }.getOrDefault(0)
        if (minBuf <= 0) return

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(byteLen, minBuf))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return

        try {
            activeTracks.add(track)
            val written = track.write(pcm, 0, pcm.size)
            if (written <= 0) return
            track.play()
            val durationMs = ((pcm.size.toLong() * 1000L) / SAMPLE_RATE) + 80L
            delay(durationMs)
        } catch (_: Throwable) {
            // Gracefully ignore audio errors on headless/Robolectric runners.
        } finally {
            activeTracks.remove(track)
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
            }
            runCatching { track.release() }
        }
    }

    @Suppress("DEPRECATION")
    fun resolveVibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }?.takeIf { it.hasVibrator() }
        } catch (_: Throwable) {
            null
        }
    }

    @Suppress("DEPRECATION")
    fun triggerHaptic(context: Context, durationMs: Long = 22L, amplitude: Int = 110) {
        val vib = resolveVibrator(context) ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs.coerceIn(8L, 2000L), amplitude.coerceIn(1, 255)))
            } else {
                vib.vibrate(durationMs.coerceIn(8L, 2000L))
            }
        } catch (_: Throwable) {
            // Ignore in test environments.
        }
    }
}
