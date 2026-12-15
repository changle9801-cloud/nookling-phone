package org.nookling.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 100% click-through (FLAG_NOT_TOUCHABLE) 60fps native stardust-vortex overlay for the 🧹 Background Clean spectacle:
 * - Swirling mint & warm-gold breeze ribbons spiral around her magic broom
 * - Real icons of swept background apps float in translucent bubbles, spiral cleanly into her broom, and pop into stars
 * - Ends with a luminous expanding clean-wave ring & floating result pill, then removes itself with zero residual footprint
 */
class BoostCleanOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private val main = Handler(Looper.getMainLooper())
    private var view: VortexCanvasView? = null
    private var visualsToRecycle: List<Bitmap> = emptyList()

    fun launch(
        petRect: Rect,
        safeArea: Rect,
        visuals: List<BackgroundCleaner.SweptAppVisual>,
        usedPctBefore: Int,
        onSweepDone: () -> Unit,
    ) {
        dismiss()
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(safeArea.width())
        val h = dm.heightPixels.coerceAtLeast(safeArea.height())
        val cx = petRect.centerX().toFloat().coerceIn(w * 0.12f, w * 0.88f)
        val cy = (petRect.top + petRect.height() * 0.62f).coerceIn(h * 0.16f, h * 0.88f)

        visualsToRecycle = visuals.mapNotNull { it.icon }
        val v = VortexCanvasView(
            context = context,
            centerX = cx,
            centerY = cy,
            safeArea = Rect(safeArea),
            visuals = visuals,
            usedPctBefore = usedPctBefore,
            onSweepPeak = { onSweepDone() },
            onFinished = { dismiss() },
        )

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            setTitle("小窝魔法清扫")
        }

        try {
            wm.addView(v, lp)
            view = v
            v.start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "BoostCleanOverlay launch failed", e)
            recycleIcons()
        }
    }

    fun updateResultBadge(text: String) {
        view?.setResultText(text)
    }

    fun dismiss() {
        main.removeCallbacksAndMessages(null)
        val v = view
        if (v != null) {
            v.stop()
            runCatching { wm.removeView(v) }
            view = null
        }
        recycleIcons()
    }

    private fun recycleIcons() {
        for (bmp in visualsToRecycle) {
            runCatching { if (!bmp.isRecycled) bmp.recycle() }
        }
        visualsToRecycle = emptyList()
    }

    private class VortexCanvasView(
        context: Context,
        private val centerX: Float,
        private val centerY: Float,
        private val safeArea: Rect,
        visuals: List<BackgroundCleaner.SweptAppVisual>,
        private val usedPctBefore: Int,
        private val onSweepPeak: () -> Unit,
        private val onFinished: () -> Unit,
    ) : View(context) {

        private data class OrbitOrb(
            val icon: Bitmap?,
            val label: String,
            val startAngle: Float,
            val startRadius: Float,
            val spinTurns: Float,
            val delay: Float,
            val duration: Float,
            val color: Int,
            var popped: Boolean = false,
        )

        private data class DustMote(
            val startAngle: Float,
            val startRadius: Float,
            val delay: Float,
            val duration: Float,
            val size: Float,
            val color: Int,
        )

        private data class StarBurst(
            var x: Float,
            var y: Float,
            var vx: Float,
            var vy: Float,
            val size: Float,
            val color: Int,
            var life: Float = 0f,
            val maxLife: Float,
            var rot: Float,
            val vRot: Float,
        )

        private val d = context.resources.displayMetrics.density
        private val orbs = mutableListOf<OrbitOrb>()
        private val motes = mutableListOf<DustMote>()
        private val stars = mutableListOf<StarBurst>()

        private val sweepDuration = 2.25f
        private val totalDuration = 3.55f

        private var running = false
        private var elapsed = 0f
        private var lastFrameNs = 0L
        private var peakFired = false
        private var popSoundCount = 0
        @Volatile
        private var resultBadgeText = "🧹 正在扫除后台 · 内存 ${usedPctBefore}%"

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val orbBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val orbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * d
        }
        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * d
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        private val tmpRect = RectF()
        private val clipPath = Path()

        init {
            val palette = intArrayOf(
                Color.parseColor("#6EE7C8"),
                Color.parseColor("#FFD166"),
                Color.parseColor("#88D4FF"),
                Color.parseColor("#FFA3C2"),
                Color.parseColor("#C7A6FF"),
            )
            val maxR = min(safeArea.width(), safeArea.height()) * 0.44f
            val count = visuals.size.coerceAtLeast(5)
            for (i in 0 until count) {
                val vis = visuals.getOrNull(i)
                val baseAng = (i.toFloat() / count.toFloat()) * (2f * PI.toFloat()) + Random.nextFloat() * 0.45f
                orbs.add(
                    OrbitOrb(
                        icon = vis?.icon,
                        label = vis?.label?.take(4) ?: "缓存",
                        startAngle = baseAng,
                        startRadius = (maxR * (0.68f + Random.nextFloat() * 0.38f)).coerceAtLeast(108f * d),
                        spinTurns = (1.15f + Random.nextFloat() * 0.65f) * (2f * PI.toFloat()),
                        delay = i * 0.14f,
                        duration = 1.10f + Random.nextFloat() * 0.25f,
                        color = palette[i % palette.size],
                    ),
                )
            }
            for (i in 0 until 26) {
                motes.add(
                    DustMote(
                        startAngle = Random.nextFloat() * 2f * PI.toFloat(),
                        startRadius = (85f + Random.nextFloat() * 140f) * d,
                        delay = Random.nextFloat() * 1.45f,
                        duration = 0.72f + Random.nextFloat() * 0.45f,
                        size = (2.8f + Random.nextFloat() * 3.6f) * d,
                        color = palette[i % palette.size],
                    ),
                )
            }
        }

        fun setResultText(text: String) {
            resultBadgeText = text
        }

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

        private fun spawnPopStars(x: Float, y: Float, count: Int, speedScale: Float, baseColor: Int) {
            val colors = intArrayOf(baseColor, Color.parseColor("#FFE27A"), Color.parseColor("#7CF0D0"), Color.WHITE)
            for (i in 0 until count) {
                val ang = (2.0 * PI * i / count + (Random.nextDouble() - 0.5) * 0.4).toFloat()
                val spd = (55f + Random.nextFloat() * 125f) * d * speedScale
                stars.add(
                    StarBurst(
                        x = x,
                        y = y,
                        vx = cos(ang) * spd,
                        vy = sin(ang) * spd - 20f * d,
                        size = (4.5f + Random.nextFloat() * 5.0f) * d,
                        color = colors[i % colors.size],
                        maxLife = 0.45f + Random.nextFloat() * 0.42f,
                        rot = Random.nextFloat() * 360f,
                        vRot = (Random.nextFloat() - 0.5f) * 320f,
                    ),
                )
            }
        }

        private fun tick(dt: Float) {
            elapsed += dt

            // Pop each swept app orb into stardust right as it reaches her broom!
            for (o in orbs) {
                val u = (elapsed - o.delay) / o.duration
                if (!o.popped && u >= 1f) {
                    o.popped = true
                    spawnPopStars(centerX, centerY, 7, 0.72f, o.color)
                    if (popSoundCount < 5) {
                        popSoundCount++
                        Haptics.bubblePop(context)
                        SoundFx.pop(context)
                    }
                }
            }

            // Celebratory shockwave & star fountain once sweeping finishes!
            if (!peakFired && elapsed >= sweepDuration) {
                peakFired = true
                spawnPopStars(centerX, centerY - 12f * d, 26, 1.35f, Color.parseColor("#6EE7C8"))
                post { onSweepPeak() }
            }

            val it = stars.iterator()
            while (it.hasNext()) {
                val s = it.next()
                s.life += dt
                if (s.life >= s.maxLife) {
                    it.remove()
                } else {
                    s.x += s.vx * dt
                    s.y += s.vy * dt
                    s.vx *= (1f - dt * 2.4f).coerceAtLeast(0.5f)
                    s.vy *= (1f - dt * 2.4f).coerceAtLeast(0.5f)
                    s.rot += s.vRot * dt
                }
            }

            if (elapsed >= totalDuration) {
                running = false
                post { onFinished() }
            }
        }

        private fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float, rotDeg: Float, color: Int, alpha: Int) {
            if (alpha <= 2 || r <= 0.5f) return
            starPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(rotDeg)
            val path = Path()
            val inner = r * 0.34f
            for (i in 0 until 8) {
                val rad = if (i % 2 == 0) r else inner
                val ang = i * (PI / 4.0)
                val px = (cos(ang) * rad).toFloat()
                val py = (sin(ang) * rad).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            canvas.drawPath(path, starPaint)
            canvas.restore()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // 1. Luminous swirling breeze vortex around her magic broom during sweep phase
            if (elapsed < sweepDuration + 0.35f) {
                val env = (min(1f, elapsed / 0.25f) * min(1f, (sweepDuration + 0.35f - elapsed) / 0.35f)).coerceIn(0f, 1f)
                val haloR = (84f + sin(elapsed * 8f) * 8f) * d
                glowPaint.shader = RadialGradient(
                    centerX,
                    centerY,
                    haloR.coerceAtLeast(1f),
                    intArrayOf(
                        Color.argb((78 * env).roundToInt(), 110, 231, 200),
                        Color.argb((42 * env).roundToInt(), 255, 214, 112),
                        Color.argb(0, 255, 255, 255),
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(centerX, centerY, haloR, glowPaint)

                // 3 crisp rotating mint-gold swirl arcs
                val arcColors = intArrayOf(
                    Color.parseColor("#6EE7C8"),
                    Color.parseColor("#FFD166"),
                    Color.parseColor("#8CD4FF"),
                )
                for (i in 0 until 3) {
                    val r = (52f + i * 24f) * d
                    val startDeg = (elapsed * (240f + i * 65f) + i * 120f) % 360f
                    arcPaint.strokeWidth = (3.4f - i * 0.6f) * d
                    arcPaint.color = Color.argb(((165 - i * 26) * env).roundToInt(), Color.red(arcColors[i]), Color.green(arcColors[i]), Color.blue(arcColors[i]))
                    tmpRect.set(centerX - r, centerY - r * 0.72f, centerX + r, centerY + r * 0.72f)
                    canvas.drawArc(tmpRect, startDeg, 96f, false, arcPaint)
                }
            }

            // 2. Swirling stardust motes being pulled inward
            for (m in motes) {
                val u = (elapsed - m.delay) / m.duration
                if (u <= 0f || u >= 1f) continue
                val ease = u * u
                val r = m.startRadius * (1f - ease)
                val ang = m.startAngle + u * 5.2f
                val x = centerX + cos(ang) * r
                val y = centerY + sin(ang) * r * 0.85f
                val a = (sin(u * PI).toFloat() * 215f).roundToInt().coerceIn(0, 255)
                drawFourPointStar(canvas, x, y, m.size * (1f - u * 0.45f), u * 220f, m.color, a)
            }

            // 3. Real background app icon bubbles spiraling into her broom!
            for (o in orbs) {
                val u = (elapsed - o.delay) / o.duration
                if (u <= 0f || u >= 1f) continue
                val pull = u.pow(1.65f)
                val r = o.startRadius * (1f - pull)
                val ang = o.startAngle + o.spinTurns * (0.25f * u + 0.75f * pull)
                val x = centerX + cos(ang) * r
                val y = centerY + sin(ang) * r * 0.90f
                val fadeIn = min(1f, u * 5f)
                val shrink = (1f - pull * 0.72f).coerceAtLeast(0.24f)
                val alpha = (fadeIn * (1f - pull * 0.35f)).coerceIn(0f, 1f)
                val rad = 22f * d * shrink

                orbBgPaint.color = Color.argb((232 * alpha).roundToInt(), 255, 252, 246)
                canvas.drawCircle(x, y, rad, orbBgPaint)
                orbStrokePaint.color = Color.argb((220 * alpha).roundToInt(), Color.red(o.color), Color.green(o.color), Color.blue(o.color))
                canvas.drawCircle(x, y, rad, orbStrokePaint)

                val bmp = o.icon
                if (bmp != null && !bmp.isRecycled) {
                    val ir = rad * 0.76f
                    canvas.save()
                    clipPath.reset()
                    clipPath.addCircle(x, y, ir, Path.Direction.CW)
                    canvas.clipPath(clipPath)
                    bmpPaint.alpha = (255 * alpha).roundToInt()
                    tmpRect.set(x - ir, y - ir, x + ir, y + ir)
                    canvas.drawBitmap(bmp, null, tmpRect, bmpPaint)
                    canvas.restore()
                } else {
                    labelPaint.color = Color.argb((230 * alpha).roundToInt(), 75, 58, 42)
                    canvas.drawText(o.label.take(2), x, y + 3.5f * d, labelPaint)
                }
            }

            // 4. Expanding celebratory clean-wave shockwave ring once sweeping finishes!
            if (elapsed >= sweepDuration) {
                val ru = ((elapsed - sweepDuration) / 0.72f).coerceIn(0f, 1f)
                if (ru < 1f) {
                    val easeOut = 1f - (1f - ru).pow(2.2f)
                    val ringR = (28f + easeOut * 165f) * d
                    val ringA = ((1f - ru) * 210f).roundToInt().coerceIn(0, 255)
                    arcPaint.strokeWidth = (4.5f * (1f - ru * 0.7f)) * d
                    arcPaint.color = Color.argb(ringA, 110, 231, 200)
                    canvas.drawCircle(centerX, centerY - 10f * d, ringR, arcPaint)
                }
            }

            // 5. Sparkling 4-point star bursts
            for (s in stars) {
                val u = (s.life / s.maxLife).coerceIn(0f, 1f)
                val a = ((1f - u) * 255f).roundToInt().coerceIn(0, 255)
                drawFourPointStar(canvas, s.x, s.y, s.size * (1f - u * 0.35f), s.rot, s.color, a)
            }

            // 6. Crisp frosted floating status / completion badge near her!
            val badgeAlpha = (min(1f, elapsed / 0.22f) * min(1f, (totalDuration - elapsed) / 0.35f)).coerceIn(0f, 1f)
            if (badgeAlpha > 0.02f && resultBadgeText.isNotBlank()) {
                val txtW = textPaint.measureText(resultBadgeText)
                val pw = txtW + 26f * d
                val ph = 30f * d
                val bx = centerX.coerceIn(safeArea.left + pw / 2f + 10f * d, safeArea.right - pw / 2f - 10f * d)
                val desiredY = centerY + 74f * d
                val by = if (desiredY + ph / 2f < safeArea.bottom - 16f * d) {
                    desiredY
                } else {
                    (centerY - 104f * d).coerceAtLeast(safeArea.top + ph / 2f + 14f * d)
                }
                tmpRect.set(bx - pw / 2f, by - ph / 2f, bx + pw / 2f, by + ph / 2f)
                val done = elapsed >= sweepDuration
                pillBgPaint.color = if (done) {
                    Color.argb((244 * badgeAlpha).roundToInt(), 240, 255, 249)
                } else {
                    Color.argb((240 * badgeAlpha).roundToInt(), 255, 251, 244)
                }
                pillStrokePaint.color = if (done) {
                    Color.argb((220 * badgeAlpha).roundToInt(), 62, 184, 146)
                } else {
                    Color.argb((180 * badgeAlpha).roundToInt(), 198, 125, 75)
                }
                canvas.drawRoundRect(tmpRect, ph / 2f, ph / 2f, pillBgPaint)
                canvas.drawRoundRect(tmpRect, ph / 2f, ph / 2f, pillStrokePaint)
                textPaint.color = if (done) {
                    Color.argb((255 * badgeAlpha).roundToInt(), 30, 118, 92)
                } else {
                    Color.argb((255 * badgeAlpha).roundToInt(), 68, 49, 34)
                }
                canvas.drawText(resultBadgeText, bx, by + 4.5f * d, textPaint)
            }
        }
    }
}
