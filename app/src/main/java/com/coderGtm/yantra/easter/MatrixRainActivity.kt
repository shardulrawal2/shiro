package com.coderGtm.yantra.easter

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.Choreographer
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.coderGtm.yantra.YantraApplication
import com.coderGtm.yantra.theme.ThemeRegistry
import kotlin.random.Random

/**
 * Secret Mode: 60 FPS Katakana + Hex Matrix Digital Rain screensaver.
 * Tap anywhere or press Back to exit back to the Shiro terminal.
 */
class MatrixRainActivity : AppCompatActivity() {

    private lateinit var rainView: MatrixRainView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = (application as YantraApplication).prefs
        val resolved = ThemeRegistry.resolveActivePalette(prefs)
        val primaryGlow = if (resolved.palette.id == 0) 0xFF00FF41.toInt() else resolved.promptAccent
        rainView = MatrixRainView(
            context = this,
            glowColor = primaryGlow,
            staticEink = prefs.disableBlinkingCursor,
        )
        rainView.setOnClickListener { finish() }
        setContentView(rainView)
    }

    override fun onResume() {
        super.onResume()
        rainView.startRain()
    }

    override fun onPause() {
        rainView.stopRain()
        super.onPause()
    }

    companion object {
        fun createIntent(context: Context): Intent =
            Intent(context, MatrixRainActivity::class.java)
    }
}

private class MatrixRainView(
    context: Context,
    glowColor: Int,
    private val staticEink: Boolean,
) : View(context) {

    private val glyphs = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789ABCDEF"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = glowColor
        textSize = 36f
        isFakeBoldText = true
    }
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 36f
        isFakeBoldText = true
    }

    private var drops = IntArray(0)
    private var running = false
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            invalidate()
            if (!staticEink) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val columns = (w / 32).coerceAtLeast(1)
        val maxRows = (h / 38).coerceAtLeast(1)
        drops = IntArray(columns) { Random.nextInt(maxRows) }
    }

    fun startRain() {
        if (running) return
        running = true
        if (!staticEink) {
            Choreographer.getInstance().postFrameCallback(frameCallback)
        } else {
            invalidate()
        }
    }

    fun stopRain() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF000000.toInt())
        val stepPx = 36f
        val maxRows = (height / stepPx).toInt().coerceAtLeast(1)
        for (col in drops.indices) {
            val headRow = drops[col]
            val x = col * 32f
            for (trail in 0..7) {
                val r = headRow - trail
                if (r in 0..maxRows) {
                    val ch = glyphs[Random.nextInt(glyphs.length)].toString()
                    val p = if (trail == 0) {
                        headPaint
                    } else {
                        paint.alpha = (255 - trail * 30).coerceIn(40, 255)
                        paint
                    }
                    canvas.drawText(ch, x, r * stepPx, p)
                }
            }
            if (!staticEink) {
                drops[col] = if (headRow > maxRows + Random.nextInt(14)) 0 else headRow + 1
            }
        }
    }
}
