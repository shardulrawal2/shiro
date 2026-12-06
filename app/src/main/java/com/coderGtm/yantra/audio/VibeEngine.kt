package com.coderGtm.yantra.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import java.util.Locale

/**
 * Multi-sensory rhythm + AudioTrack melody + haptic waveform engine for `vibe`.
 */
object VibeEngine {

    enum class VibePreset(
        val key: String,
        val description: String,
        val timingsMs: LongArray,
        val amplitudes: IntArray,
        val melody: List<ShiroSoundEngine.NoteSpec>,
    ) {
        SHIRO(
            key = "shiro",
            description = "Playful puppy chime + cheerful triple-tap bounce",
            timingsMs = longArrayOf(0, 45, 55, 50, 55, 85),
            amplitudes = intArrayOf(0, 140, 0, 180, 0, 230),
            notes(
                ShiroSoundEngine.NoteSpec(523.25, durationMs = 70, volume = 0.50, waveform = ShiroSoundEngine.Waveform.SOFT_BELL, gapAfterMs = 15),
                ShiroSoundEngine.NoteSpec(659.25, durationMs = 70, volume = 0.52, waveform = ShiroSoundEngine.Waveform.SOFT_BELL, gapAfterMs = 15),
                ShiroSoundEngine.NoteSpec(783.99, durationMs = 75, volume = 0.54, waveform = ShiroSoundEngine.Waveform.SOFT_BELL, gapAfterMs = 15),
                ShiroSoundEngine.NoteSpec(1046.50, durationMs = 145, volume = 0.60, waveform = ShiroSoundEngine.Waveform.SOFT_BELL),
            ),
        ),
        CHILL(
            key = "chill",
            description = "Soothing lo-fi harmonic bell triad + gentle swell",
            timingsMs = longArrayOf(0, 80, 100, 140),
            amplitudes = intArrayOf(0, 85, 0, 115),
            notes(
                ShiroSoundEngine.NoteSpec(349.23, durationMs = 135, volume = 0.42, waveform = ShiroSoundEngine.Waveform.SINE, gapAfterMs = 25),
                ShiroSoundEngine.NoteSpec(440.00, durationMs = 135, volume = 0.44, waveform = ShiroSoundEngine.Waveform.SINE, gapAfterMs = 25),
                ShiroSoundEngine.NoteSpec(523.25, durationMs = 240, volume = 0.48, waveform = ShiroSoundEngine.Waveform.SOFT_BELL),
            ),
        ),
        HYPE(
            key = "hype",
            description = "Driving 8-bit turbo ramp + crisp punchy pulses",
            timingsMs = longArrayOf(0, 45, 35, 45, 35, 50, 35, 110),
            amplitudes = intArrayOf(0, 190, 0, 210, 0, 230, 0, 255),
            notes(
                ShiroSoundEngine.NoteSpec(523.25, durationMs = 55, volume = 0.52, waveform = ShiroSoundEngine.Waveform.SQUARE, gapAfterMs = 12),
                ShiroSoundEngine.NoteSpec(659.25, durationMs = 55, volume = 0.54, waveform = ShiroSoundEngine.Waveform.SQUARE, gapAfterMs = 12),
                ShiroSoundEngine.NoteSpec(783.99, durationMs = 55, volume = 0.56, waveform = ShiroSoundEngine.Waveform.SQUARE, gapAfterMs = 12),
                ShiroSoundEngine.NoteSpec(1046.50, durationMs = 130, volume = 0.62, waveform = ShiroSoundEngine.Waveform.TRIANGLE),
            ),
        ),
        RETRO(
            key = "retro",
            description = "Classic arcade coin pickup chime + dual click-thud",
            timingsMs = longArrayOf(0, 35, 35, 75),
            amplitudes = intArrayOf(0, 200, 0, 240),
            notes(
                ShiroSoundEngine.NoteSpec(987.77, durationMs = 65, volume = 0.48, waveform = ShiroSoundEngine.Waveform.SQUARE, gapAfterMs = 8),
                ShiroSoundEngine.NoteSpec(1318.51, durationMs = 210, volume = 0.54, waveform = ShiroSoundEngine.Waveform.SQUARE),
            ),
        ),
        HEARTBEAT(
            key = "heartbeat",
            description = "Deep sub-bass lub-dub pulse rhythm",
            timingsMs = longArrayOf(0, 65, 95, 95),
            amplitudes = intArrayOf(0, 210, 0, 255),
            notes(
                ShiroSoundEngine.NoteSpec(92.0, 62.0, durationMs = 85, volume = 0.65, waveform = ShiroSoundEngine.Waveform.SINE, gapAfterMs = 95),
                ShiroSoundEngine.NoteSpec(84.0, 52.0, durationMs = 110, volume = 0.72, waveform = ShiroSoundEngine.Waveform.SINE),
            ),
        ),
        CYBER(
            key = "cyber",
            description = "Futuristic synth glitch chord + razor-tight haptics",
            timingsMs = longArrayOf(0, 28, 30, 28, 30, 65),
            amplitudes = intArrayOf(0, 240, 0, 240, 0, 255),
            notes(
                ShiroSoundEngine.NoteSpec(587.33, 698.46, durationMs = 60, volume = 0.52, waveform = ShiroSoundEngine.Waveform.TRIANGLE, gapAfterMs = 10),
                ShiroSoundEngine.NoteSpec(880.00, 1174.66, durationMs = 115, volume = 0.58, waveform = ShiroSoundEngine.Waveform.SQUARE),
            ),
        );

        companion object {
            fun resolve(raw: String?): VibePreset? {
                val clean = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (clean.isEmpty()) return SHIRO
                return entries.firstOrNull { it.key == clean }
            }
        }
    }

    data class VibeResult(
        val success: Boolean,
        val outputLine: String,
    )

    @Suppress("DEPRECATION")
    fun playPreset(context: Context, preset: VibePreset): VibeResult {
        ShiroSoundEngine.playSequence(preset.melody)
        val vib = ShiroSoundEngine.resolveVibrator(context)
        if (vib != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val hasAmp = vib.hasAmplitudeControl()
                    if (hasAmp) {
                        vib.vibrate(VibrationEffect.createWaveform(preset.timingsMs, preset.amplitudes, -1))
                    } else {
                        vib.vibrate(VibrationEffect.createWaveform(preset.timingsMs, -1))
                    }
                } else {
                    vib.vibrate(preset.timingsMs, -1)
                }
            }
        }
        return VibeResult(
            success = true,
            outputLine = "\u266A \u2582\u2584\u2586\u2588\u2586\u2584\u2582  Playing vibe: ${preset.key}",
        )
    }

    @Suppress("DEPRECATION")
    fun playCustomDuration(context: Context, durationMs: Long): VibeResult {
        val ms = durationMs.coerceIn(10L, 5000L)
        ShiroSoundEngine.playSoftTap(false)
        val vib = ShiroSoundEngine.resolveVibrator(context) ?: return VibeResult(
            success = true,
            outputLine = "\u266A \u2582\u2584\u2586\u2588\u2586\u2584\u2582  Playing vibe: ${ms}ms (no vibrator hardware)",
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vib.vibrate(ms)
            }
        }
        return VibeResult(
            success = true,
            outputLine = "\u266A \u2582\u2584\u2586\u2588\u2586\u2584\u2582  Playing vibe: ${ms}ms",
        )
    }
}

private fun notes(vararg specs: ShiroSoundEngine.NoteSpec): List<ShiroSoundEngine.NoteSpec> = specs.toList()
