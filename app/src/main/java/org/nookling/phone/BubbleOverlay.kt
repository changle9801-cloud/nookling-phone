package org.nookling.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 100% click-through (FLAG_NOT_TOUCHABLE) native 60fps soap bubble overlay:
 * Bubbles emerge right near her mouth and float generously upward (~260dp across the screen!), shimmering with
 * iridescent soap-film highlights before popping into sparkling micro droplets — and automatically removing the
 * overlay from WindowManager when done (zero residual battery or touch footprint!).
 */
class BubbleOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private val main = Handler(Looper.getMainLooper())
    private var view: BubbleCanvasView? = null

    private fun dp(v: Float): Float = v * context.resources.displayMetrics.density

    fun launch(petRect: Rect, safeArea: Rect, count: Int = 6) {
        dismiss()
        val w = dp(200f).roundToInt().coerceAtMost(safeArea.width())
        val h = dp(270f).roundToInt().coerceAtMost(safeArea.height())
        val mouthX = petRect.centerX()
        val mouthY = petRect.top + (petRect.height() * 0.34f).roundToInt()

        val winX = (mouthX - w / 2).coerceIn(safeArea.left, (safeArea.right - w).coerceAtLeast(safeArea.left))
        val winY = (mouthY - h + dp(34f).roundToInt()).coerceIn(safeArea.top, (safeArea.bottom - h).coerceAtLeast(safeArea.top))
        val originLocalX = (mouthX - winX).toFloat().coerceIn(dp(24f), w - dp(24f))
        val originLocalY = (mouthY - winY).toFloat().coerceIn(dp(60f), h - dp(16f))

        val v = BubbleCanvasView(context, originLocalX, originLocalY, count) {
            dismiss()
        }
        val lp = WindowManager.LayoutParams(
            w,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = winX
            y = winY
            setTitle("小窝泡泡")
        }

        try {
            wm.addView(v, lp)
            view = v
            v.start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "BubbleOverlay launch failed", e)
        }
    }

    fun dismiss() {
        main.removeCallbacksAndMessages(null)
        val v = view ?: return
        v.stop()
        runCatching { wm.removeView(v) }
        view = null
    }

    private class BubbleCanvasView(
        context: Context,
        private val originX: Float,
        private val originY: Float,
        private val totalCount: Int,
        private val onFinished: () -> Unit,
    ) : View(context) {

        private data class Bubble(
            var x: Float,
            var y: Float,
            var r: Float,
            val maxR: Float,
            val vy: Float,
            val phase: Float,
            val wobble: Float,
            val hue: Float,
            var life: Float = 0f,
            val maxLife: Float,
        )

        private data class Spark(
            var x: Float,
            var y: Float,
            var vx: Float,
            var vy: Float,
            val r: Float,
            val color: Int,
            var life: Float = 0f,
            val maxLife: Float,
        )

        private val d = context.resources.displayMetrics.density
        private val bubbles = mutableListOf<Bubble>()
        private val sparks = mutableListOf<Spark>()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * d
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private var running = false
        private var spawned = 0
        private var elapsed = 0f
        private var nextSpawnAt = 0.08f
        private var lastFrameNs = 0L

        private val frameStep = object : Runnable {
            override fun run() {
                if (!running) return
                val now = System.nanoTime()
                val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1e9f).coerceIn(0.004f, 0.05f)
                lastFrameNs = now
                tick(dt)
                invalidate()
                if (running) postOnAnimation(this)
            }
        }

        fun start() {
            running = true
            lastFrameNs = 0L
            postOnAnimation(frameStep)
        }

        fun stop() {
            running = false
            removeCallbacks(frameStep)
        }

        private fun spawnOne() {
            val r0 = (6f + Random.nextFloat() * 4f) * d
            val maxR = (13f + Random.nextFloat() * 11f) * d
            bubbles.add(
                Bubble(
                    x = originX + (Random.nextFloat() - 0.5f) * 16f * d,
                    y = originY + (Random.nextFloat() - 0.5f) * 8f * d,
                    r = r0,
                    maxR = maxR,
                    vy = (44f + Random.nextFloat() * 32f) * d,
                    phase = Random.nextFloat() * 6.28f,
                    wobble = (14f + Random.nextFloat() * 14f) * d,
                    hue = 175f + Random.nextFloat() * 155f,
                    maxLife = 2.8f + Random.nextFloat() * 1.9f,
                ),
            )
            spawned++
        }

        private var popHapticCount = 0

        private fun pop(b: Bubble) {
            if (popHapticCount < 3) {
                popHapticCount++
                Haptics.bubblePop(context)
                SoundFx.pop(context)
            }
            for (i in 0 until 8) {
                val angle = (Math.PI * 2.0 * i / 8.0 + (Random.nextDouble() - 0.5) * 0.35).toFloat()
                val spd = (36f + Random.nextFloat() * 48f) * d
                val c = Color.HSVToColor(floatArrayOf((b.hue + i * 26f) % 360f, 0.55f, 1f))
                sparks.add(
                    Spark(
                        x = b.x,
                        y = b.y,
                        vx = cos(angle) * spd,
                        vy = sin(angle) * spd,
                        r = (1.6f + Random.nextFloat() * 1.6f) * d,
                        color = c,
                        maxLife = 0.28f + Random.nextFloat() * 0.22f,
                    ),
                )
            }
        }

        private fun tick(dt: Float) {
            elapsed += dt
            if (spawned < totalCount && elapsed >= nextSpawnAt) {
                spawnOne()
                nextSpawnAt = elapsed + 0.24f + Random.nextFloat() * 0.16f
            }

            val bIt = bubbles.iterator()
            while (bIt.hasNext()) {
                val b = bIt.next()
                b.life += dt
                b.y -= b.vy * dt
                b.x += sin(b.life * 2.5f + b.phase) * b.wobble * dt
                b.r += (b.maxR - b.r) * min(1f, dt * 1.5f)
                if (b.life >= b.maxLife || b.y < b.r + 8f * d) {
                    pop(b)
                    bIt.remove()
                }
            }

            val sIt = sparks.iterator()
            while (sIt.hasNext()) {
                val s = sIt.next()
                s.life += dt
                if (s.life >= s.maxLife) {
                    sIt.remove()
                } else {
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                    s.vy += 85f * d * dt
                }
            }

            if (spawned >= totalCount && bubbles.isEmpty() && sparks.isEmpty()) {
                running = false
                post { onFinished() }
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            for (b in bubbles) {
                val a = (min(1f, b.life * 3.5f) * min(1f, (b.maxLife - b.life) * 2.2f)).coerceIn(0f, 1f)
                val cMid = Color.HSVToColor((55 * a).roundToInt(), floatArrayOf((b.hue + b.life * 40f) % 360f, 0.55f, 1f))
                val cEdge = Color.HSVToColor((145 * a).roundToInt(), floatArrayOf((b.hue + 95f + b.life * 40f) % 360f, 0.65f, 1f))
                fillPaint.shader = RadialGradient(
                    b.x - b.r * 0.30f,
                    b.y - b.r * 0.30f,
                    b.r.coerceAtLeast(1f),
                    intArrayOf(Color.argb((120 * a).roundToInt(), 255, 255, 255), cMid, cEdge),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(b.x, b.y, b.r, fillPaint)

                rimPaint.color = Color.argb((190 * a).roundToInt(), 255, 255, 255)
                canvas.drawCircle(b.x, b.y, b.r, rimPaint)

                dotPaint.color = Color.argb((225 * a).roundToInt(), 255, 255, 255)
                canvas.drawCircle(b.x - b.r * 0.33f, b.y - b.r * 0.33f, (b.r * 0.20f).coerceAtLeast(1.8f * d), dotPaint)
            }

            for (s in sparks) {
                val a = (1f - s.life / s.maxLife).coerceIn(0f, 1f)
                dotPaint.color = Color.argb((255 * a).roundToInt(), Color.red(s.color), Color.green(s.color), Color.blue(s.color))
                canvas.drawCircle(s.x, s.y, s.r * a, dotPaint)
            }
        }
    }
}
