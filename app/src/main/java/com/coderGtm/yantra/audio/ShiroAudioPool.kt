package com.coderGtm.yantra.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.coderGtm.yantra.R

/**
 * Zero-latency SoundPool manager preloading real CC0 puppy vocalizations from `res/raw/`:
 * - `shiro_bark.ogg`: crisp real dog bark for `shiro`, `woof`, and `walk` mid-trot pause.
 * - `shiro_happy.ogg`: playful puppy vocalization for `pet` and `cottonball`.
 * Respects device media volume and releases cleanly on Activity destruction.
 */
class ShiroAudioPool(context: Context) {

    private val appContext = context.applicationContext
    private var soundPool: SoundPool? = null
    private var barkSoundId: Int = 0
    private var happySoundId: Int = 0
    private var barkLoaded: Boolean = false
    private var happyLoaded: Boolean = false
    private var pendingBark: Boolean = false
    private var pendingHappy: Boolean = false

    fun preload() {
        if (soundPool != null) return
        val pool = runCatching {
            SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
        }.getOrNull() ?: return

        soundPool = pool
        pool.setOnLoadCompleteListener { sp, sampleId, status ->
            if (status != 0) return@setOnLoadCompleteListener
            when (sampleId) {
                barkSoundId -> {
                    barkLoaded = true
                    if (pendingBark) {
                        pendingBark = false
                        sp.play(barkSoundId, 0.92f, 0.92f, 1, 0, 1.08f)
                    }
                }
                happySoundId -> {
                    happyLoaded = true
                    if (pendingHappy) {
                        pendingHappy = false
                        sp.play(happySoundId, 0.90f, 0.90f, 1, 0, 1.12f)
                    }
                }
            }
        }
        barkSoundId = runCatching { pool.load(appContext, R.raw.shiro_bark, 1) }.getOrDefault(0)
        happySoundId = runCatching { pool.load(appContext, R.raw.shiro_happy, 1) }.getOrDefault(0)
    }

    fun playBark(pitchRate: Float = 1.08f) {
        val pool = soundPool ?: run {
            preload()
            soundPool
        } ?: return
        if (barkSoundId == 0) return
        if (barkLoaded) {
            runCatching { pool.play(barkSoundId, 0.92f, 0.92f, 1, 0, pitchRate.coerceIn(0.75f, 1.5f)) }
        } else {
            pendingBark = true
        }
    }

    fun playHappy(pitchRate: Float = 1.12f) {
        val pool = soundPool ?: run {
            preload()
            soundPool
        } ?: return
        if (happySoundId == 0) return
        if (happyLoaded) {
            runCatching { pool.play(happySoundId, 0.90f, 0.90f, 1, 0, pitchRate.coerceIn(0.75f, 1.5f)) }
        } else {
            pendingHappy = true
        }
    }

    fun stopAllStreams() {
        soundPool?.let { sp ->
            runCatching { sp.autoPause() }
        }
        pendingBark = false
        pendingHappy = false
    }

    fun release() {
        pendingBark = false
        pendingHappy = false
        barkLoaded = false
        happyLoaded = false
        soundPool?.let { sp ->
            runCatching { sp.release() }
        }
        soundPool = null
        barkSoundId = 0
        happySoundId = 0
    }
}
