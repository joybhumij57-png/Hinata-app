package com.hinata.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hooded insaan jaisa particle-se bana avatar — OrbView ka doosra "look", NORA video wale
 * particle-humanoid se inspire. Experimental/halka version — phone par chalne jitna simple
 * rakha gaya hai (web demo wale buildSilhouette()/animate() ka seedha Kotlin roop).
 */
class ParticleHumanoidView(context: Context) : View(context) {
    /** 0 shaant, 1 sun rahi, 2 soch rahi, 3 bol rahi (OrbView jaise hi states) */
    var state: Int = 0

    private data class Particle(
        val x: Float, val y: Float, val phase: Float, val r: Float, val spd: Float, val isHead: Boolean
    )

    private var points: List<Particle> = emptyList()
    private var builtForSize = -1
    private var t = 0f
    private var lastFrameNanos = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 60000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val now = System.nanoTime()
            val dt = if (lastFrameNanos == 0L) 0f else (now - lastFrameNanos) / 1_000_000_000f
            lastFrameNanos = now
            t += dt * 60f
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameNanos = 0L
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun d(v: Float) = v * resources.displayMetrics.density
    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    /** Hood-pehne bust ki silhouette ek offscreen bitmap par banao, fir uske bhare hue
     *  pixels se particle ke dots nikaalo — bilkul web demo wale buildSilhouette() jaisa. */
    private fun build(w: Int, h: Int) {
        builtForSize = w * 31 + h
        if (w <= 0 || h <= 0) { points = emptyList(); return }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val sx = w / 300f
        val sy = h / 400f
        val cx = w * 0.5f
        val cy = h * 0.475f
        val path = Path()
        path.addOval(cx - 44f * sx, cy - 135f * sy, cx + 44f * sx, cy - 35f * sy, Path.Direction.CW)
        path.addOval(cx - 72f * sx, cy - 64f * sy, cx + 72f * sx, cy + 48f * sy, Path.Direction.CW)
        path.moveTo(cx - 72f * sx, cy + 8f * sy)
        path.quadTo(cx - 22f * sx, cy + 95f * sy, cx, cy + 150f * sy)
        path.quadTo(cx + 22f * sx, cy + 95f * sy, cx + 72f * sx, cy + 8f * sy)
        path.close()
        c.drawPath(path, fill)

        val rnd = java.util.Random(11)
        val step = maxOf(3, (6 * minOf(sx, sy)).toInt())
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val headCut = cy - 10f * sy
        val pts = ArrayList<Particle>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val a = (pixels[y * w + x] ushr 24) and 0xFF
                if (a > 128) {
                    pts.add(
                        Particle(
                            x.toFloat(), y.toFloat(),
                            rnd.nextFloat() * (2 * Math.PI).toFloat(),
                            d(1.1f) + rnd.nextFloat() * d(2.0f),
                            0.015f + rnd.nextFloat() * 0.03f,
                            y < headCut
                        )
                    )
                }
                x += step
            }
            y += step
        }
        points = pts
        bmp.recycle()
    }

    override fun onDraw(canvas: Canvas) {
        if (builtForSize != width * 31 + height) build(width, height)
        val pts = points
        if (pts.isEmpty()) return

        val target = when (state) {
            1 -> 0xFFFFC266.toInt()
            2 -> 0xFFFFD98A.toInt()
            3 -> 0xFFFF6A2B.toInt()
            else -> 0xFFFF9B40.toInt()
        }
        val headTint = 0xFFFFF3DD.toInt()
        val speedMul = if (state == 3) 1.6f else if (state == 1) 1.15f else 1f
        val baseAlpha = if (state == 2) 150 else 210

        paint.style = Paint.Style.FILL
        for (p in pts) {
            val ang = t * p.spd * speedMul + p.phase
            val dx = cos(ang) * p.r
            val dy = sin(ang) * p.r
            val tw = 0.35f + 0.65f * abs(sin(t * p.spd * 1.3f * speedMul + p.phase))
            val col = if (p.isHead) headTint else target
            paint.color = alpha(col, (baseAlpha * tw).toInt())
            canvas.drawCircle(p.x + dx, p.y + dy, d(1.4f), paint)
        }
    }
}
