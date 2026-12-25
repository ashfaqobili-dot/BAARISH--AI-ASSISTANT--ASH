package com.baarish.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.View
import kotlin.math.sin

class EdgeGlowView(ctx: Context) : View(ctx) {
    var state = "LISTENING"
    var emotion = "CALM"
    private var phase = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val mat = Matrix()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        phase = (phase + if (state == "THINKING") 4.5f else 2.4f) % 360f
        val cols = when (emotion) {
            "ANGRY" -> intArrayOf(Color.parseColor("#EF4444"), Color.parseColor("#F97316"), Color.parseColor("#EC4899"), Color.parseColor("#EF4444"))
            "SAD" -> intArrayOf(Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8"), Color.parseColor("#22D3EE"), Color.parseColor("#3B82F6"))
            "HAPPY" -> intArrayOf(Color.parseColor("#22D3EE"), Color.parseColor("#FACC15"), Color.parseColor("#EC4899"), Color.parseColor("#22D3EE"))
            "CARING" -> intArrayOf(Color.parseColor("#EC4899"), Color.parseColor("#F43F5E"), Color.parseColor("#A855F7"), Color.parseColor("#EC4899"))
            else -> intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#3B82F6"), Color.parseColor("#EC4899"), Color.parseColor("#A855F7"), Color.parseColor("#00E5FF"))
        }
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
    var emotion = "CALM"
    private var t = 0f
    private var mouthPulse = 0f
    private var cachedGender = ""
    private var avatarBmp: Bitmap? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val ringP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val clip = Path()
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val prefs by lazy { context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE) }

    fun pulseMouth() { mouthPulse = 1f }

    private fun ensureBitmap() {
        val g = prefs.getString("voice_gender", "female") ?: "female"
        if (g == cachedGender && avatarBmp != null) return
        cachedGender = g; avatarBmp?.recycle(); avatarBmp = null
        val base = if (g == "male") "ash_circle.png" else "baarish_circle.png"
        for (name in listOf(base, base.replace(".png", ".jpg"), base.replace(".png", ".jpeg"))) {
            try {
                context.assets.open(name).use { s ->
                    avatarBmp = BitmapFactory.decodeStream(s, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                    if (avatarBmp != null) return
                }
            } catch (_: Exception) {}
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        ensureBitmap()

        t += 0.055f; mouthPulse *= 0.84f
        val pulse = 1f + sin(t * 2.2f) * 0.025f + (if (state == "SPEAKING") mouthPulse * 0.09f else 0f)
        val cx = w / 2f; val cy = h / 2f
        val r = (minOf(w, h) * 0.40f) * pulse

        val auraCol = when (emotion) {
            "ANGRY" -> "#BBEF4444"
            "SAD" -> "#BB3B82F6"
            "HAPPY" -> "#BBFACC15"
            "CARING" -> "#BBEC4899"
            else -> when (state) { "THINKING" -> "#99A855F7"; "SPEAKING" -> "#9910B981"; else -> "#9900E5FF" }
        }
        p.shader = RadialGradient(cx, cy, r * 1.22f, Color.parseColor(auraCol), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 1.22f, p); p.shader = null

        val bmp = avatarBmp
        if (bmp != null) {
            val bw = bmp.width; val bh = bmp.height
            srcRect.set((bw * 0.14f).toInt(), (bh * 0.14f).toInt(), (bw * 0.86f).toInt(), (bh * 0.86f).toInt())
            dstRect.set(cx - r, cy - r, cx + r, cy + r)
            clip.reset(); clip.addCircle(cx, cy, r, Path.Direction.CW)
            canvas.save(); canvas.clipPath(clip)
            canvas.drawBitmap(bmp, srcRect, dstRect, p)
            canvas.restore()
        } else {
            p.color = Color.parseColor("#0F172A"); canvas.drawCircle(cx, cy, r, p)
        }

        // Voice-synced ring
        ringP.strokeWidth = w * (0.026f + if (state == "SPEAKING") mouthPulse * 0.02f else 0f)
        ringP.shader = SweepGradient(cx, cy, intArrayOf(Color.parseColor("#22D3EE"), Color.parseColor("#EC4899"), Color.parseColor("#A855F7"), Color.parseColor("#22D3EE")), null)
        canvas.drawCircle(cx, cy, r, ringP); ringP.shader = null

        // Emotion & Hand Gesture Badge at top-right rim
        val badge = when (emotion) {
            "ANGRY" -> "💢"; "SAD" -> "🫂"; "HAPPY" -> "🙌"; "CARING" -> "💗"
            else -> when (state) { "THINKING" -> "🤔"; "SPEAKING" -> "👋"; else -> "🎙️" }
        }
        val bx = cx + r * 0.72f; val by = cy - r * 0.72f; val br = w * 0.12f
        p.color = Color.parseColor("#E60B1020"); canvas.drawCircle(bx, by, br, p)
        txtP.textSize = br * 1.15f
        canvas.drawText(badge, bx, by + br * 0.4f, txtP)

        postInvalidateOnAnimation()
    }
}
