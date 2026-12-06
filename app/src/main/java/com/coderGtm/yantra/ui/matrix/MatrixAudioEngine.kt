package com.coderGtm.yantra.ui.matrix

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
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
 * Dual-mode Matrix soundtrack engine:
 * 1) Plays looping `res/raw/matrix_theme` via MediaPlayer when bundled, OR
 * 2) Synthesizes a live 44.1 kHz 128 BPM D-minor cyberpunk industrial bass/arp synth loop via AudioTrack.
 */
class MatrixAudioEngine(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var synthJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var isMuted: Boolean = false
        private set

    fun start(muted: Boolean) {
        isMuted = muted
        if (muted) {
            stop()
            return
        }
        val rawResId = context.resources.getIdentifier("matrix_theme", "raw", context.packageName)
        if (rawResId != 0) {
            startMediaPlayer(rawResId)
        } else {
            startProceduralSynth()
        }
    }

    fun setMuted(muted: Boolean) {
        if (isMuted == muted) return
        if (muted) {
            stop()
        } else {
            start(false)
        }
    }

    fun stop() {
        isMuted = true
        synthJob?.cancel()
        synthJob = null
        mediaPlayer?.let { mp ->
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
        audioTrack?.let { trk ->
            runCatching { trk.pause() }
            runCatching { trk.flush() }
            runCatching { trk.stop() }
            runCatching { trk.release() }
        }
        audioTrack = null
    }

    private fun startMediaPlayer(resId: Int) {
        stop()
        isMuted = false
        mediaPlayer = runCatching {
            MediaPlayer.create(context.applicationContext, resId)?.apply {
                isLooping = true
                setVolume(0.65f, 0.65f)
                start()
            }
        }.getOrNull()
    }

    private fun startProceduralSynth() {
        stop()
        isMuted = false
        val sampleRate = 44_100
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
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
                        .setSampleRate(sampleRate)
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

        // 128 BPM -> 16th-note step = (60 / 128) / 4 = 0.1171875 sec
        val stepSamples = (sampleRate * 60.0 / 128.0 / 4.0).toInt()
        val dMinorBass = doubleArrayOf(73.42, 73.42, 87.31, 73.42, 110.00, 73.42, 98.00, 65.41)
        val arpNotes = doubleArrayOf(293.66, 349.23, 440.00, 587.33, 523.25, 440.00, 349.23, 329.63)

        synthJob = scope.launch {
            val buf = ShortArray(2048)
            var globalSample = 0L
            var bassPhase = 0.0
            var arpPhase = 0.0
            val rng = Random(42)

            try {
                while (isActive && !isMuted) {
                    for (i in buf.indices) {
                        val stepIndex = ((globalSample / stepSamples) % 16).toInt()
                        val posInStep = (globalSample % stepSamples).toDouble() / stepSamples

                        // Sub + sawtooth pulsing bass
                        val bassHz = dMinorBass[stepIndex % dMinorBass.size]
                        bassPhase += (2.0 * PI * bassHz) / sampleRate
                        val bassSaw = 2.0 * ((bassPhase / (2.0 * PI)) - kotlin.math.floor(bassPhase / (2.0 * PI) + 0.5))
                        val bassSub = sin(bassPhase)
                        val bassEnv = exp(-3.2 * posInStep)
                        val bass = (0.55 * bassSub + 0.45 * bassSaw) * bassEnv * 0.42

                        // Dark cyber arpeggio every 2nd step
                        val arpHz = arpNotes[(stepIndex / 2) % arpNotes.size]
                        arpPhase += (2.0 * PI * arpHz) / sampleRate
                        val arpWave = sin(arpPhase) * exp(-5.0 * posInStep) * (if (stepIndex % 2 == 0) 0.20 else 0.09)

                        // Kick on beats 0, 4, 8, 12; crisp hi-hat noise on off-beats
                        val kick = if (stepIndex % 4 == 0) {
                            val kEnv = exp(-14.0 * posInStep)
                            sin(2.0 * PI * (120.0 * kEnv + 42.0) * (posInStep * 0.11)) * kEnv * 0.45
                        } else 0.0

                        val hat = if (stepIndex % 2 == 1) {
                            (rng.nextDouble() * 2.0 - 1.0) * exp(-28.0 * posInStep) * 0.12
                        } else 0.0

                        val mixed = (bass + arpWave + kick + hat).coerceIn(-0.95, 0.95)
                        buf[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
                        globalSample++
                    }
                    val written = track.write(buf, 0, buf.size)
                    if (written < 0) break
                }
            } catch (_: Throwable) {
                // Clean exit on stop/release
            }
        }
    }
}
