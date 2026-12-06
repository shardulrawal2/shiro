package com.coderGtm.yantra.secret

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import com.coderGtm.yantra.R
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.audio.ShiroSoundEngine
import com.coderGtm.yantra.ui.DialogThemeStyler
import com.coderGtm.yantra.ui.effects.ShiroKonfetti
import com.google.android.material.button.MaterialButton
import nl.dionsegijn.konfetti.xml.KonfettiView
import java.util.Locale

/**
 * Secret Command 3 (`overclock`): Neon hardware telemetry diagnostic deck reading live CPU cores,
 * ActivityManager RAM, and BatteryManager temperature/voltage with animated arc gauges & Konfetti.
 */
class OverclockDeckDialogFragment : DialogFragment() {

    private var boostAnimator: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.Theme_Yantra_Dialog)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val app = requireActivity().application as YantraApplication

        val outer = FrameLayout(ctx).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        val shell = FrameLayout(ctx).apply {
            setBackgroundResource(R.drawable.bg_shiro_modal_shell)
        }
        val scroll = ScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }

        val handle = View(ctx).apply {
            setBackgroundResource(R.drawable.bg_shiro_handle)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        }
        val title = TextView(ctx).apply {
            text = "Shiro Overclock Deck"
            setTextColor(Color.parseColor("#00F5D4"))
            textSize = 20f
            letterSpacing = -0.02f
            typeface = DialogThemeStyler.interSemiBold(ctx)
        }
        val gaugeView = OverclockGaugeView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(165)).apply {
                topMargin = dp(10)
            }
        }
        val metrics = readDeviceTelemetry(ctx)
        val telemetryTv = TextView(ctx).apply {
            setTextColor(DialogThemeStyler.ROW_TITLE_COLOR)
            textSize = 12f
            typeface = DialogThemeStyler.monoFont(ctx)
            setBackgroundResource(R.drawable.bg_shiro_card)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
            text = buildString {
                appendLine("[VIRTUAL TURBO PROFILE — DIAGNOSTIC TELEMETRY]")
                appendLine("• CPU Cores Active : ${metrics.cores} logical cores")
                appendLine("• Live Memory      : ${metrics.availRamMb} MB free / ${metrics.totalRamMb} MB")
                appendLine("• Battery Sensor   : ${metrics.tempCelsius}°C  |  ${metrics.voltageMv} mV")
                append("• Cache Flush      : Indexing memory ready")
            }
        }
        val statusBanner = TextView(ctx).apply {
            text = "Calibrating boost rails... 0%"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 13f
            typeface = DialogThemeStyler.interSemiBold(ctx)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        }
        val closeBtn = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Close Deck"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
            }
            DialogThemeStyler.styleSecondaryPill(this)
            setOnClickListener { dismiss() }
        }

        col.addView(handle)
        col.addView(title)
        col.addView(gaugeView)
        col.addView(telemetryTv)
        col.addView(statusBanner)
        col.addView(closeBtn)
        scroll.addView(col)
        shell.addView(scroll)
        outer.addView(shell)

        val konfetti = KonfettiView(ctx).apply {
            isClickable = false
            isFocusable = false
        }
        outer.addView(konfetti, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        if (app.prefs.disableBlinkingCursor) {
            gaugeView.setBoostProgress(1f)
            statusBanner.text = "OVERCLOCK ACTIVE — SHIRO BOOST ENGAGED"
        } else {
            boostAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2600L
                addUpdateListener { anim ->
                    val frac = anim.animatedValue as Float
                    gaugeView.setBoostProgress(frac)
                    val pct = (frac * 100).toInt()
                    if (pct < 100) {
                        statusBanner.text = "Engaging boost profile... $pct%"
                    } else {
                        statusBanner.text = "OVERCLOCK ACTIVE — SHIRO BOOST ENGAGED"
                        ShiroKonfetti.burstCelebration(konfetti)
                        ShiroSoundEngine.playArcadeWin(false)
                        ShiroSoundEngine.triggerHaptic(ctx, 40L, 170)
                    }
                }
                start()
            }
        }
        return outer
    }

    private data class TelemetrySnapshot(
        val cores: Int,
        val availRamMb: Long,
        val totalRamMb: Long,
        val tempCelsius: String,
        val voltageMv: Int,
    )

    private fun readDeviceTelemetry(ctx: Context): TelemetrySnapshot {
        val cores = Runtime.getRuntime().availableProcessors()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val availMb = mi.availMem / (1024L * 1024L)
        val totalMb = mi.totalMem / (1024L * 1024L)
        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val voltage = bat?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3850) ?: 3850
        return TelemetrySnapshot(
            cores = cores,
            availRamMb = availMb,
            totalRamMb = totalMb,
            tempCelsius = String.format(Locale.US, "%.1f", tenths / 10.0),
            voltageMv = voltage,
        )
    }

    override fun onPause() {
        boostAnimator?.cancel()
        ShiroSoundEngine.releaseAll()
        super.onPause()
    }

    override fun onDestroyView() {
        boostAnimator?.cancel()
        boostAnimator = null
        ShiroSoundEngine.releaseAll()
        super.onDestroyView()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val TAG = "OverclockDeckDialog"
    }
}

class OverclockGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var boost: Float = 0f
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 18f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1D2A36")
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 18f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#00F5D4")
    }
    private val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1A232C") }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFD700") }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 44f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val workRect = RectF()

    fun setBoostProgress(frac: Float) {
        boost = frac.coerceIn(0f, 1f)
        arcPaint.color = if (boost > 0.85f) Color.parseColor("#FFD700") else Color.parseColor("#00F5D4")
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Semi-circular turbo speedometer
        val r = minOf(w * 0.34f, h * 0.72f)
        val cx = w * 0.32f
        val cy = h * 0.78f
        workRect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(workRect, 180f, 180f, false, trackPaint)
        canvas.drawArc(workRect, 180f, 180f * boost, false, arcPaint)
        canvas.drawText("${(boost * 100).toInt()}%", cx, cy - r * 0.18f, textPaint)

        // Core frequency bars on right
        val barStartX = w * 0.62f
        val barMaxW = w * 0.34f
        val cores = 4
        for (i in 0 until cores) {
            val top = h * (0.16f + i * 0.19f)
            val barH = h * 0.11f
            canvas.drawRoundRect(barStartX, top, barStartX + barMaxW, top + barH, 8f, 8f, barBgPaint)
            val fillFrac = (boost * (0.72f + (i % 3) * 0.12f)).coerceIn(0.08f, 1f)
            canvas.drawRoundRect(barStartX, top, barStartX + barMaxW * fillFrac, top + barH, 8f, 8f, barPaint)
        }
    }
}
