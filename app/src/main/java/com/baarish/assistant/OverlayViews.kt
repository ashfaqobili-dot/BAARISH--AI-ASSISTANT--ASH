package com.baarish.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

class EdgeGlowView(ctx: Context) : View(ctx) {
    var state = "LISTENING"
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val cols = intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3B82F6"), Color.parseColor("#EC4899"), Color.parseColor("#A855F7"), Color.parseColor("#00E5FF"))
    private val mat = Matrix()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        phase = (phase + if (state == "THINKING") 4.5f else 2.4f) % 360f
        val shader = SweepGradient(w / 2f, h / 2f, cols, null)
        mat.setRotate(phase, w / 2f, h / 2f); shader.setLocalMatrix(mat)
        paint.shader = shader
        val d = resources.displayMetrics.density
        for (i in 0..2) {
            paint.strokeWidth = (18f - i * 5f) * d; paint.alpha = 45 + i * 55
            canvas.drawRoundRect(RectF(0f, 0f, w, h), 24f * d, 24f * d, paint)
        }
        postInvalidateOnAnimation()
    }
}

class AnimePopupView(ctx: Context) : View(ctx) {
    var state = "LISTENING"
    private var t = 0f
    private var mouthPulse = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun pulseMouth() { mouthPulse = 1f }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f) return
        t += 0.045f; mouthPulse *= 0.84f
        val u = w / 200f; val bob = sin(t * 2f) * 3.5f * u; val blink = (t % 3.8f) > 3.62f

        val auraCol = when (state) { "THINKING" -> "#AAA855F7"; "SPEAKING" -> "#AA10B981"; else -> "#AA00E5FF" }
        p.shader = RadialGradient(100f * u, 115f * u + bob, 92f * u, Color.parseColor(auraCol), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(100f * u, 115f * u + bob, 92f * u, p); p.shader = null

        canvas.save(); canvas.translate(0f, bob)
        p.shader = LinearGradient(60f * u, 30f * u, 140f * u, 165f * u, Color.parseColor("#38BDF8"), Color.parseColor("#7C3AED"), Shader.TileMode.CLAMP)
        path.reset(); path.moveTo(58f * u, 60f * u); path.quadTo(44f * u, 118f * u, 54f * u, 158f * u)
        path.lineTo(146f * u, 158f * u); path.quadTo(156f * u, 118f * u, 142f * u, 60f * u)
        path.quadTo(100f * u, 20f * u, 58f * u, 60f * u); path.close(); canvas.drawPath(path, p); p.shader = null

        p.shader = LinearGradient(70f * u, 114f * u, 130f * u, 185f * u, Color.parseColor("#1E1B4B"), Color.parseColor("#EC4899"), Shader.TileMode.CLAMP)
        path.reset(); path.moveTo(64f * u, 126f * u); path.quadTo(100f * u, 110f * u, 136f * u, 126f * u)
        path.lineTo(144f * u, 186f * u); path.lineTo(56f * u, 186f * u); path.close(); canvas.drawPath(path, p); p.shader = null

        p.color = Color.parseColor("#FDE2E4"); canvas.drawRoundRect(RectF(91f * u, 98f * u, 109f * u, 120f * u), 6f * u, 6f * u, p)
        p.shader = LinearGradient(100f * u, 34f * u, 100f * u, 106f * u, Color.parseColor("#FFF5F6"), Color.parseColor("#FCE7F3"), Shader.TileMode.CLAMP)
        path.reset(); path.moveTo(68f * u, 62f * u); path.quadTo(68f * u, 92f * u, 100f * u, 106f * u)
        path.quadTo(132f * u, 92f * u, 132f * u, 62f * u); path.quadTo(132f * u, 34f * u, 100f * u, 34f * u)
        path.quadTo(68f * u, 34f * u, 68f * u, 62f * u); path.close(); canvas.drawPath(path, p); p.shader = null

        for (ex in listOf(82f * u, 118f * u)) {
            if (blink) {
                p.color = Color.parseColor("#1E1B4B"); p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f * u
                canvas.drawLine(ex - 8f * u, 70f * u, ex + 8f * u, 70f * u, p); p.style = Paint.Style.FILL
            } else {
                p.color = Color.WHITE; canvas.drawOval(RectF(ex - 8.5f * u, 61f * u, ex + 8.5f * u, 78f * u), p)
                p.shader = LinearGradient(ex, 61f * u, ex, 78f * u, Color.parseColor("#1D4ED8"), Color.parseColor("#EC4899"), Shader.TileMode.CLAMP)
                canvas.drawCircle(ex, 70f * u, 6.2f * u, p); p.shader = null
                p.color = Color.parseColor("#0F172A"); canvas.drawCircle(ex, 70f * u, 2.8f * u, p)
                p.color = Color.WHITE; canvas.drawCircle(ex - 2.2f * u, 67f * u, 2f * u, p); canvas.drawCircle(ex + 2f * u, 72.5f * u, 1.1f * u, p)
                p.color = Color.parseColor("#1E1B4B"); p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * u
                canvas.drawArc(RectF(ex - 9f * u, 60f * u, ex + 9f * u, 74f * u), 195f, 150f, false, p); p.style = Paint.Style.FILL
            }
        }
        p.color = Color.parseColor("#44FB7185")
        canvas.drawOval(RectF(70f * u, 79f * u, 82f * u, 85f * u), p); canvas.drawOval(RectF(118f * u, 79f * u, 130f * u, 85f * u), p)

        val openAmt = if (state == "SPEAKING") (mouthPulse * 0.75f + abs(sin(t * 7.5f)) * 0.3f).coerceIn(0f, 1f) else 0f
        if (openAmt < 0.1f) {
            p.color = Color.parseColor("#E11D48"); p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * u
            canvas.drawArc(RectF(93f * u, 85f * u, 107f * u, 94f * u), 15f, 150f, false, p); p.style = Paint.Style.FILL
        } else {
            val mh = (2.5f + openAmt * 7.5f) * u
            p.color = Color.parseColor("#881337"); canvas.drawOval(RectF(92f * u, 88f * u, 108f * u, 88f * u + mh), p)
            p.color = Color.parseColor("#FB7185"); canvas.drawArc(RectF(94f * u, 88f * u + mh * 0.4f, 106f * u, 88f * u + mh), 0f, 180f, true, p)
            p.color = Color.WHITE; canvas.drawRect(95f * u, 88f * u, 105f * u, 88f * u + 1.8f * u, p)
        }

        p.shader = LinearGradient(68f * u, 28f * u, 132f * u, 68f * u, Color.parseColor("#BAE6FD"), Color.parseColor("#38BDF8"), Shader.TileMode.CLAMP)
        path.reset(); path.moveTo(64f * u, 62f * u); path.quadTo(66f * u, 26f * u, 100f * u, 26f * u); path.quadTo(134f * u, 26f * u, 136f * u, 62f * u)
        path.lineTo(122f * u, 48f * u); path.lineTo(110f * u, 62f * u); path.lineTo(100f * u, 46f * u); path.lineTo(90f * u, 62f * u); path.lineTo(78f * u, 48f * u)
        path.close(); canvas.drawPath(path, p); p.shader = null
        canvas.restore()
        postInvalidateOnAnimation()
    }
}
