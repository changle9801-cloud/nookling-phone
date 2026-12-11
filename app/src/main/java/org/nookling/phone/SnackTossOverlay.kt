package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-screen 60fps interactive "抛零食你丢我接" (Toss a Snack & Catch) overlay!
 * Flick anywhere to toss a glowing bouncy snack across the screen (bounces off screen edges
 * and user-drawn invisible ledges/slides!). PetService steers her to sprint and leap to catch it!
 */
class SnackTossOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val herNameProvider: () -> String,
    private val petRectProvider: () -> Rect,
    private val safeAreaProvider: () -> Rect,
    private val ledgesProvider: () -> List<ScreenLedge>,
    private val islandRectProvider: () -> Rect? = { null },
    private val onSnackChasing: (snackX: Float, snackY: Float, snackVx: Float, snackVy: Float) -> Unit,
    private val onSnackCaught: (snackName: String, sessionCaught: Int) -> Unit,
    private val onSnackMissed: () -> Unit,
    private val onClosed: () -> Unit,
) {
    private data class SnackSpec(val emoji: String, val name: String, val glowColor: Int)
    private data class FlyingSnack(
        val spec: SnackSpec,
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var rot: Float,
        var vRot: Float,
        val bornAt: Long,
        var bounces: Int = 0,
    )
    private data class Spark(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float,
        val color: Int,
        val radius: Float,
        val text: String = "",
    )

    companion object {
        private val SNACKS = listOf(
            SnackSpec("🐟", "小鱼干", Color.parseColor("#6688B8FF")),
            SnackSpec("🍬", "星星糖", Color.parseColor("#66FFD26A")),
            SnackSpec("🍓", "小草莓", Color.parseColor("#66FF8CA8")),
            SnackSpec("🍪", "小饼干", Color.parseColor("#66E8A86C")),
            SnackSpec("🍡", "三色团子", Color.parseColor("#66C89BFF")),
        )
    }

    private val choreographer = Choreographer.getInstance()
    private var rootFrame: FrameLayout? = null
    private var canvasView: TossCanvasView? = null
    private var hudText: TextView? = null
    private var activeSnack: FlyingSnack? = null
    private val sparks = ArrayList<Spark>()
    private var sessionCaught = 0
    private var nextSpec = SNACKS.first()

    // Drag / flick gesture tracking
    private var touching = false
    private var downX = 0f
    private var downY = 0f
    private var curX = 0f
    private var curY = 0f
    private var lastMoveX = 0f
    private var lastMoveY = 0f
    private var lastMoveAt = 0L
    private var flickVx = 0f
    private var flickVy = 0f

    private var frameQueued = false
    private var lastFrameNs = 0L
    private var lastChaseReportAt = 0L
    private var islandFlashUntil = 0L
    private var lastIslandRect: Rect? = null

    val isOpen: Boolean get() = rootFrame != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private val frameCb = Choreographer.FrameCallback { nowNs ->
        frameQueued = false
        step(nowNs)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun open() {
        if (rootFrame != null) return
        sessionCaught = 0
        activeSnack = null
        sparks.clear()
        nextSpec = SNACKS.random()

        val safe = safeAreaProvider()
        val frame = FrameLayout(context)
        val cv = TossCanvasView(context)
        frame.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Slim top HUD bar (touchable for close button, rest of screen is the toss arena!)
        val hud = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(8).toFloat()
            setPadding(dp(12), dp(7), dp(10), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#F5FFFBF4"))
                setStroke(dp(1), Color.parseColor("#66C67D4B"))
            }
        }
        val titleTv = TextView(context).apply {
            text = "🐟 划屏抛零食给${herNameProvider()}接 · 已接 0 颗"
            textSize = 12.5f
            setTextColor(Color.parseColor("#352B22"))
            paint.isFakeBoldText = true
        }
        val closeBtn = TextView(context).apply {
            text = "收起"
            textSize = 12f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#C67D4B"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(10) }
            setOnClickListener {
                Haptics.gameTap(context)
                dismiss()
            }
        }
        hud.addView(titleTv)
        hud.addView(closeBtn)
        val hudLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ).apply {
            topMargin = safe.top + dp(10)
        }
        frame.addView(hud, hudLp)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            setTitle("小窝抛零食")
        }

        try {
            wm.addView(frame, lp)
            rootFrame = frame
            canvasView = cv
            hudText = titleTv
            lastFrameNs = 0L
            queueFrame()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "SnackTossOverlay open failed", e)
        }
    }

    fun dismiss(notifyClosed: Boolean = true) {
        choreographer.removeFrameCallback(frameCb)
        frameQueued = false
        activeSnack = null
        sparks.clear()
        touching = false
        val v = rootFrame ?: return
        runCatching { wm.removeView(v) }
        rootFrame = null
        canvasView = null
        hudText = null
        if (notifyClosed) onClosed()
    }

    private fun queueFrame() {
        if (frameQueued || rootFrame == null) return
        frameQueued = true
        choreographer.postFrameCallback(frameCb)
    }

    private fun updateHud() {
        hudText?.text = "${nextSpec.emoji} 划屏抛零食给${herNameProvider()}接 · 已接 $sessionCaught 颗"
    }

    private fun spawnBurst(x: Float, y: Float, count: Int, colors: IntArray, popText: String = "") {
        for (i in 0 until count) {
            val ang = (i.toFloat() / count) * (Math.PI * 2.0) + Random.nextDouble(-0.3, 0.3)
            val spd = dp(Random.nextInt(70, 210)).toFloat()
            sparks.add(
                Spark(
                    x = x,
                    y = y,
                    vx = (cos(ang) * spd).toFloat(),
                    vy = (sin(ang) * spd - dp(60)).toFloat(),
                    life = 0f,
                    maxLife = Random.nextFloat() * 0.35f + 0.45f,
                    color = colors[i % colors.size],
                    radius = dp(Random.nextInt(3, 6)).toFloat(),
                ),
            )
        }
        if (popText.isNotBlank()) {
            sparks.add(
                Spark(
                    x = x,
                    y = y - dp(12),
                    vx = 0f,
                    vy = -dp(75).toFloat(),
                    life = 0f,
                    maxLife = 0.95f,
                    color = Color.parseColor("#D96B38"),
                    radius = dp(15).toFloat(),
                    text = popText,
                ),
            )
        }
    }

    private fun launchSnack(x: Float, y: Float, vx: Float, vy: Float) {
        val safe = safeAreaProvider()
        val pet = petRectProvider()
        val speed = hypot(vx, vy)
        val (finalVx, finalVy) = if (speed < dp(160)) {
            // Simple tap: lob a playful high parabolic arc toward a spot near her!
            val targetX = (pet.centerX() + dp(Random.nextInt(-115, 115))).coerceIn(safe.left + dp(40), safe.right - dp(40)).toFloat()
            val lobVx = ((targetX - x) * 1.15f).coerceIn(-dp(520).toFloat(), dp(520).toFloat())
            val lobVy = -dp(Random.nextInt(480, 680)).toFloat()
            lobVx to lobVy
        } else {
            val cap = dp(1350).toFloat()
            vx.coerceIn(-cap, cap) to vy.coerceIn(-cap, cap * 0.85f)
        }
        val spec = nextSpec
        nextSpec = SNACKS.random()
        activeSnack = FlyingSnack(
            spec = spec,
            x = x,
            y = y,
            vx = finalVx,
            vy = finalVy,
            rot = 0f,
            vRot = (if (finalVx >= 0f) 1f else -1f) * Random.nextFloat() * 340f + 120f,
            bornAt = SystemClock.uptimeMillis(),
        )
        Haptics.gameTap(context)
        updateHud()
        lastChaseReportAt = 0L
        onSnackChasing(x, y, finalVx, finalVy)
    }

    private fun step(nowNs: Long) {
        if (rootFrame == null) return
        val dt = if (lastFrameNs == 0L) 1f / 60f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.045f)
        lastFrameNs = nowNs

        val safe = safeAreaProvider()
        val pet = petRectProvider()
        val snack = activeSnack
        if (snack != null) {
            val prevY = snack.y
            val gravity = safe.height() * 1.35f
            snack.vy += gravity * dt
            snack.vx *= (1f - 0.18f * dt)
            snack.x += snack.vx * dt
            snack.y += snack.vy * dt
            snack.rot += snack.vRot * dt

            // Subtle trailing sparkles while flying fast
            if (hypot(snack.vx, snack.vy) > dp(120) && Random.nextFloat() < 0.45f) {
                sparks.add(
                    Spark(
                        x = snack.x + Random.nextFloat() * dp(12) - dp(6),
                        y = snack.y + Random.nextFloat() * dp(12) - dp(6),
                        vx = -snack.vx * 0.08f,
                        vy = -snack.vy * 0.08f,
                        life = 0f,
                        maxLife = 0.34f,
                        color = Color.parseColor("#FFD26A"),
                        radius = dp(3).toFloat(),
                    ),
                )
            }

            val r = dp(18).toFloat()
            if (snack.x < safe.left + r) {
                snack.x = safe.left + r
                snack.vx = abs(snack.vx) * 0.72f
                snack.bounces++
            } else if (snack.x > safe.right - r) {
                snack.x = safe.right - r
                snack.vx = -abs(snack.vx) * 0.72f
                snack.bounces++
            }
            if (snack.y < safe.top + r) {
                snack.y = safe.top + r
                snack.vy = abs(snack.vy) * 0.65f
                snack.bounces++
            }
            // Real physical ricochet off the phone's Dynamic Island / Magic Capsule pill!
            val island = islandRectProvider()
            lastIslandRect = island
            if (island != null) {
                val cx = snack.x.coerceIn(island.left.toFloat(), island.right.toFloat())
                val cy = snack.y.coerceIn(island.top.toFloat(), island.bottom.toFloat())
                val dx = snack.x - cx
                val dy = snack.y - cy
                val d = hypot(dx, dy)
                if (d < r) {
                    if (d > 0.001f) {
                        val nx = dx / d
                        val ny = dy / d
                        snack.x = cx + nx * (r + 1f)
                        snack.y = cy + ny * (r + 1f)
                        val dot = snack.vx * nx + snack.vy * ny
                        if (dot < 0f) {
                            snack.vx = (snack.vx - 2f * dot * nx) * 0.80f
                            snack.vy = (snack.vy - 2f * dot * ny) * 0.80f
                        }
                    } else {
                        snack.y = island.bottom + r + 1f
                        snack.vy = abs(snack.vy).coerceAtLeast(dp(160).toFloat())
                    }
                    snack.vRot = -snack.vRot * 0.9f
                    snack.bounces++
                    islandFlashUntil = SystemClock.uptimeMillis() + 280L
                    Haptics.gameTap(context)
                    spawnBurst(
                        cx,
                        cy,
                        count = 7,
                        colors = intArrayOf(Color.parseColor("#FFD26A"), Color.parseColor("#9B84FF"), Color.parseColor("#FFFFFF")),
                    )
                }
            }
            // Bounce or settle cleanly on user-drawn invisible ledges & slides!
            var restingOnSurface = false
            if (snack.vy >= 0f) {
                for (ledge in ledgesProvider()) {
                    if (ledge.containsX(snack.x, safe, padPx = r)) {
                        val sy = ledge.surfaceYAt(snack.x, safe)
                        if (prevY <= sy + dp(12) && snack.y + r >= sy) {
                            snack.y = sy - r
                            if (ledge.isSlide) {
                                snack.vy = -abs(snack.vy) * 0.45f
                                snack.vx += ledge.slideDir(safe) * dp(170)
                                snack.bounces++
                            } else if (abs(snack.vy) < dp(68)) {
                                // Settle calmly on the platform so she can vault up and eat it!
                                snack.vy = 0f
                                snack.vx *= (1f - 4.2f * dt).coerceAtLeast(0.5f)
                                if (abs(snack.vx) < dp(12)) snack.vx = 0f
                                snack.vRot *= 0.80f
                                restingOnSurface = true
                            } else {
                                snack.vy = -abs(snack.vy) * 0.58f
                                snack.vx *= 0.78f
                                snack.vRot *= 0.75f
                                snack.bounces++
                            }
                            break
                        }
                    }
                }
            }
            // Floor bounce / settle
            val floorY = safe.bottom - dp(26).toFloat()
            if (snack.y >= floorY) {
                snack.y = floorY
                if (abs(snack.vy) < dp(68)) {
                    snack.vy = 0f
                    snack.vx *= (1f - 4.2f * dt).coerceAtLeast(0.5f)
                    if (abs(snack.vx) < dp(12)) snack.vx = 0f
                    snack.vRot *= 0.80f
                    restingOnSurface = true
                } else {
                    snack.vy = -abs(snack.vy) * 0.54f
                    snack.vx *= 0.82f
                    snack.vRot *= 0.75f
                    snack.bounces++
                }
            }

            // Check catch against her full 3D body rect (head, hands, torso, or feet on a platform)!
            val catchCx = pet.centerX().toFloat()
            val catchCy = (pet.top + pet.height() * 0.46f)
            val catchRadius = maxOf(pet.width() * 0.66f, dp(56).toFloat())
            val dist = hypot(snack.x - catchCx, snack.y - catchCy)
            val pad = dp(20).toFloat()
            val inBodyBox = snack.x >= pet.left - pad && snack.x <= pet.right + pad &&
                snack.y >= pet.top - pad && snack.y <= pet.bottom + pad
            val ageMs = SystemClock.uptimeMillis() - snack.bornAt

            if (ageMs > 120L && (dist <= catchRadius || inBodyBox)) {
                val caughtSpec = snack.spec
                activeSnack = null
                sessionCaught += 1
                updateHud()
                spawnBurst(
                    snack.x,
                    snack.y,
                    count = 14,
                    colors = intArrayOf(Color.parseColor("#FFD25A"), Color.parseColor("#FF7FA4"), Color.parseColor("#9B84FF")),
                    popText = "${caughtSpec.emoji} 接住啦！",
                )
                Haptics.gameBonus(context)
                onSnackCaught(caughtSpec.name, sessionCaught)
            } else if (ageMs > 8200L || (!restingOnSurface && snack.bounces >= 8 && abs(snack.vy) < dp(50) && ageMs > 5200L)) {
                activeSnack = null
                spawnBurst(snack.x, snack.y, count = 6, colors = intArrayOf(Color.parseColor("#B5A596")))
                onSnackMissed()
            } else {
                val nowUp = SystemClock.uptimeMillis()
                if (nowUp - lastChaseReportAt >= 150L) {
                    lastChaseReportAt = nowUp
                    onSnackChasing(snack.x, snack.y, snack.vx, snack.vy)
                }
            }
        }

        // Update particles
        for (i in sparks.size - 1 downTo 0) {
            val sp = sparks[i]
            sp.life += dt
            if (sp.life >= sp.maxLife) {
                sparks.removeAt(i)
                continue
            }
            sp.x += sp.vx * dt
            sp.y += sp.vy * dt
            if (sp.text.isEmpty()) sp.vy += dp(260) * dt
        }

        canvasView?.invalidate()
        queueFrame()
    }

    private inner class TossCanvasView(ctx: Context) : View(ctx) {
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = dp(30).toFloat()
        }
        private val aimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B8C67D4B")
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            pathEffect = DashPathEffect(floatArrayOf(dp(8).toFloat(), dp(6).toFloat()), 0f)
        }
        private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val popTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = dp(15).toFloat()
            isFakeBoldText = true
        }
        private val islandGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
        }
        private val islandRf = RectF()

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touching = true
                    downX = ev.x
                    downY = ev.y
                    curX = ev.x
                    curY = ev.y
                    lastMoveX = ev.x
                    lastMoveY = ev.y
                    lastMoveAt = SystemClock.uptimeMillis()
                    flickVx = 0f
                    flickVy = 0f
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!touching) return false
                    val now = SystemClock.uptimeMillis()
                    val dt = ((now - lastMoveAt).coerceAtLeast(8L)) / 1000f
                    val ivx = (ev.x - lastMoveX) / dt
                    val ivy = (ev.y - lastMoveY) / dt
                    flickVx = flickVx * 0.45f + ivx * 0.55f
                    flickVy = flickVy * 0.45f + ivy * 0.55f
                    curX = ev.x
                    curY = ev.y
                    lastMoveX = ev.x
                    lastMoveY = ev.y
                    lastMoveAt = now
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!touching) return false
                    touching = false
                    val dx = curX - downX
                    val dy = curY - downY
                    val dragDist = hypot(dx, dy)
                    // Support both direct flick (fast swipe) and gentle sling!
                    val vx = if (hypot(flickVx, flickVy) > dp(220)) flickVx * 0.72f else if (dragDist > dp(22)) dx * 4.2f else 0f
                    val vy = if (hypot(flickVx, flickVy) > dp(220)) flickVy * 0.72f else if (dragDist > dp(22)) dy * 4.2f else 0f
                    launchSnack(curX, curY, vx, vy)
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(ev)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // Brief golden rim flash when a tossed snack ricochets off the Dynamic Island!
            val nowUp = SystemClock.uptimeMillis()
            val isl = lastIslandRect
            if (isl != null && nowUp < islandFlashUntil) {
                val frac = ((islandFlashUntil - nowUp) / 280f).coerceIn(0f, 1f)
                val pad = dp(3).toFloat()
                islandRf.set(isl.left - pad, isl.top - pad * 0.4f, isl.right + pad, isl.bottom + pad)
                islandGlowPaint.color = Color.argb((frac * 225).roundToInt(), 255, 206, 108)
                val rad = islandRf.height() * 0.5f
                canvas.drawRoundRect(islandRf, rad, rad, islandGlowPaint)
            }

            // Draw aim trail while holding finger
            if (touching) {
                if (hypot(curX - downX, curY - downY) > dp(12)) {
                    canvas.drawLine(downX, downY, curX, curY, aimPaint)
                }
                glowPaint.color = nextSpec.glowColor
                canvas.drawCircle(curX, curY, dp(24).toFloat(), glowPaint)
                canvas.drawText(nextSpec.emoji, curX, curY + dp(11), emojiPaint)
            }

            // Draw active flying snack
            val s = activeSnack
            if (s != null) {
                canvas.save()
                canvas.translate(s.x, s.y)
                canvas.rotate(s.rot)
                glowPaint.color = s.spec.glowColor
                canvas.drawCircle(0f, 0f, dp(22).toFloat(), glowPaint)
                canvas.drawText(s.spec.emoji, 0f, dp(10).toFloat(), emojiPaint)
                canvas.restore()
            }

            // Draw sparks & catch text
            for (sp in sparks) {
                val alpha = ((1f - sp.life / sp.maxLife).coerceIn(0f, 1f) * 255).toInt()
                if (sp.text.isNotEmpty()) {
                    popTextPaint.color = sp.color
                    popTextPaint.alpha = alpha
                    canvas.drawText(sp.text, sp.x, sp.y, popTextPaint)
                } else {
                    sparkPaint.color = sp.color
                    sparkPaint.alpha = alpha
                    canvas.drawCircle(sp.x, sp.y, sp.radius * (1f - 0.4f * (sp.life / sp.maxLife)), sparkPaint)
                }
            }
        }
    }
}
