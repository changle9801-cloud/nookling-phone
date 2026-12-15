package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.roundToInt

/**
 * Cozy zero-blocking Fishing Line, Bobber, Ripples & Bite-Tap Overlay:
 *  - Window 1 (Full-screen canvas): strictly `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`, so while she
 *    fishes from a high ledge or Dynamic Island, ALL taps & swipes pass 100% through to underlying apps!
 *  - Window 2 (Tiny 96dp bobber touch target): mounted ONLY during the brief ~5.5s "bite" window right
 *    over the bobber so the user can tap once to reel in manually (higher rare fish odds!), and IMMEDIATELY
 *    removed on tap, timeout, app switch, screen off, privacy hide, or fishing end!
 */
class FishingOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private val main = Handler(Looper.getMainLooper())
    private var lineView: LineCanvasView? = null
    private var biteTouchView: View? = null

    private var rodX = 360f
    private var rodY = 260f
    private var bobberX = 420f
    private var bobberY = 980f
    private var phase = "" // "" | "cast" | "wait" | "bite" | "reel" | "catch"
    private var phaseStartMs = 0L
    private var catchColor = Color.parseColor("#FF8C42")
    private var catchEmoji = "🐠"

    val isOpen: Boolean get() = lineView != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private val frameTick = object : Runnable {
        override fun run() {
            val v = lineView ?: return
            v.invalidate()
            main.postDelayed(this, 24L)
        }
    }

    fun open(rodTipX: Float, rodTipY: Float, safeArea: Rect) {
        dismiss()
        rodX = rodTipX
        rodY = rodTipY
        bobberX = (rodTipX + (if (rodTipX > safeArea.centerX()) -dp(48) else dp(48)))
            .coerceIn((safeArea.left + dp(64)).toFloat(), (safeArea.right - dp(64)).toFloat())
        bobberY = (rodTipY + dp(250))
            .coerceIn((safeArea.top + dp(240)).toFloat(), (safeArea.bottom - dp(155)).toFloat())
        phase = "cast"
        phaseStartMs = SystemClock.uptimeMillis()

        val v = LineCanvasView(context)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            setTitle("高台钓鱼鱼线层")
        }

        try {
            wm.addView(v, lp)
            lineView = v
            main.removeCallbacks(frameTick)
            main.post(frameTick)
        } catch (e: Exception) {
            Log.w(Pages.TAG, "FishingOverlay open failed", e)
        }
    }

    fun updateRodTip(x: Float, y: Float) {
        // Gentle low-pass smoothing so the silk line stays buttery smooth on rod swings
        rodX += (x - rodX) * 0.45f
        rodY += (y - rodY) * 0.45f
    }

    fun setPhase(nextPhase: String, fishColorHex: String = "", fishEmoji: String = "🐠") {
        phase = nextPhase
        phaseStartMs = SystemClock.uptimeMillis()
        if (fishColorHex.isNotBlank()) {
            runCatching { catchColor = Color.parseColor(fishColorHex) }
        }
        if (fishEmoji.isNotBlank()) catchEmoji = fishEmoji
        if (nextPhase != "bite") dismissBiteTouch()
    }

    /**
     * Mounts ONLY a tiny 96dp circular touch target directly over the bobber while a fish is biting!
     * Dismissed immediately on tap, timeout, or any phase change.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showBiteTarget(safeArea: Rect, onManualTap: () -> Unit) {
        dismissBiteTouch()
        if (lineView == null) return

        val size = dp(96)
        val bx = (bobberX.roundToInt() - size / 2)
            .coerceIn(safeArea.left + dp(8), (safeArea.right - size - dp(8)).coerceAtLeast(safeArea.left))
        val by = (bobberY.roundToInt() - size / 2)
            .coerceIn(safeArea.top + dp(32), (safeArea.bottom - size - dp(24)).coerceAtLeast(safeArea.top))

        val touchRing = object : View(context) {
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#44FFF6DF")
                style = Paint.Style.FILL
            }
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E6E56B45")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#7C2D12")
                textSize = dp(11).toFloat()
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }

            override fun onDraw(canvas: Canvas) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val r = minOf(width, height) * 0.42f
                canvas.drawCircle(cx, cy, r, fill)
                canvas.drawCircle(cx, cy, r, stroke)
                canvas.drawText("❗点我收杆", cx, cy + dp(26), label)
            }
        }

        touchRing.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                Haptics.highFive(context)
                SoundFx.pop(context)
                dismissBiteTouch()
                onManualTap()
                true
            } else {
                true
            }
        }

        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bx
            y = by
            setTitle("钓鱼咬钩收杆区")
        }

        try {
            wm.addView(touchRing, lp)
            biteTouchView = touchRing
            touchRing.alpha = 0f
            touchRing.scaleX = 0.78f
            touchRing.scaleY = 0.78f
            touchRing.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "FishingOverlay bite target failed", e)
        }
    }

    fun dismissBiteTouch() {
        val v = biteTouchView ?: return
        runCatching { wm.removeView(v) }
        biteTouchView = null
    }

    fun dismiss() {
        main.removeCallbacks(frameTick)
        dismissBiteTouch()
        phase = ""
        val v = lineView ?: return
        runCatching { wm.removeView(v) }
        lineView = null
    }

    private inner class LineCanvasView(ctx: Context) : View(ctx) {
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CCFFF8EB")
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        private val lineShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#553B2818")
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#778BD8F8")
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
        }
        private val bobberRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EA5A47")
            style = Paint.Style.FILL
        }
        private val bobberWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFFDF8")
            style = Paint.Style.FILL
        }
        private val bobberOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#885B3820")
            style = Paint.Style.STROKE
            strokeWidth = dp(1).toFloat()
        }
        private val fishShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#443A78B8")
            style = Paint.Style.FILL
        }
        private val catchGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = dp(22).toFloat()
        }
        private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#669AE0FF")
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            pathEffect = DashPathEffect(floatArrayOf(dp(5).toFloat(), dp(5).toFloat()), 0f)
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            if (phase.isEmpty()) return
            val elapsedSec = ((SystemClock.uptimeMillis() - phaseStartMs).coerceAtLeast(0L)) / 1000f

            // Compute live bobber position based on fishing phase
            var curX = bobberX
            var curY = bobberY
            var sag = dp(24).toFloat()
            var showBobber = true

            when (phase) {
                "cast" -> {
                    val u = (elapsedSec / 1.15f).coerceIn(0f, 1f)
                    val ease = 1f - (1f - u) * (1f - u)
                    curX = rodX + (bobberX - rodX) * ease
                    curY = rodY + (bobberY - rodY) * ease - sin(u * PI).toFloat() * dp(54)
                    sag = dp(10).toFloat() * (1f - u)
                }
                "wait" -> {
                    curX = bobberX + sin(elapsedSec * 1.4f) * dp(4)
                    curY = bobberY + sin(elapsedSec * 2.6f) * dp(4)
                    sag = dp(22).toFloat() + sin(elapsedSec * 1.8f) * dp(4)
                }
                "bite" -> {
                    // Energetic bobber dip + jiggle!
                    val dip = sin(elapsedSec * 18f) * dp(7) + dp(8)
                    curX = bobberX + sin(elapsedSec * 22f) * dp(5)
                    curY = bobberY + dip
                    sag = dp(4).toFloat()
                }
                "reel" -> {
                    val u = (elapsedSec / 1.45f).coerceIn(0f, 1f)
                    val ease = u * u * (3f - 2f * u)
                    curX = bobberX + (rodX - bobberX) * ease * 0.72f + sin(elapsedSec * 24f) * dp(5) * (1f - u)
                    curY = bobberY + (rodY + dp(40) - bobberY) * ease
                    sag = 0f
                }
                "catch" -> {
                    showBobber = false
                }
            }

            if (showBobber) {
                // Soft curved fishing silk line from live 3D rod tip to bobber
                val midX = (rodX + curX) * 0.5f + sag * 0.4f
                val midY = (rodY + curY) * 0.5f + sag
                path.reset()
                path.moveTo(rodX, rodY)
                path.quadTo(midX, midY, curX, curY - dp(6))
                canvas.drawPath(path, lineShadowPaint)
                canvas.drawPath(path, linePaint)

                // Water-ring ripples around bobber once landed
                if (phase == "wait" || phase == "bite") {
                    val speed = if (phase == "bite") 2.2f else 0.75f
                    for (k in 0..1) {
                        val u = ((elapsedSec * speed + k * 0.5f) % 1f)
                        val rx = dp(10) + u * dp(if (phase == "bite") 42 else 28)
                        val ry = rx * 0.42f
                        ripplePaint.alpha = ((1f - u) * (if (phase == "bite") 190 else 115)).toInt().coerceIn(0, 255)
                        canvas.drawOval(curX - rx, curY - ry + dp(4), curX + rx, curY + ry + dp(4), ripplePaint)
                    }
                    // Curious little fish silhouette circling gently beneath the bobber during wait!
                    if (phase == "wait") {
                        val ang = elapsedSec * 1.15f
                        val fx = curX + kotlin.math.cos(ang) * dp(28)
                        val fy = curY + dp(16) + sin(ang) * dp(11)
                        canvas.drawOval(fx - dp(9), fy - dp(4), fx + dp(9), fy + dp(4), fishShadowPaint)
                    }
                }

                // Adorable red-and-cream chibi fishing bobber
                val r = dp(8).toFloat()
                canvas.drawCircle(curX, curY, r, bobberWhite)
                canvas.drawArc(curX - r, curY - r, curX + r, curY + r, 180f, 180f, true, bobberRed)
                canvas.drawCircle(curX, curY, r, bobberOutline)
                // Little antenna peg on top of bobber
                canvas.drawLine(curX, curY - r - dp(5), curX, curY - r + dp(1), bobberRed)
            }

            // Sparkling caught fish leap arc up toward her hands during "reel" (late) & "catch"!
            if (phase == "catch" && elapsedSec < 1.35f) {
                val u = (elapsedSec / 0.85f).coerceIn(0f, 1f)
                val fx = bobberX + (rodX - bobberX) * u
                val fy = (bobberY - dp(40)) + (rodY - (bobberY - dp(40))) * u - sin(u * PI).toFloat() * dp(72)
                catchGlowPaint.color = catchColor
                catchGlowPaint.alpha = ((1f - u * 0.4f) * 95).toInt().coerceIn(0, 255)
                canvas.drawCircle(fx, fy, dp(22).toFloat(), catchGlowPaint)
                canvas.drawCircle(fx, fy, dp(26).toFloat(), dashPaint)
                canvas.drawText(catchEmoji, fx, fy + dp(8), emojiPaint)
            }
        }
    }
}
