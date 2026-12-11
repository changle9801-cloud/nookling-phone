package org.nookling.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 100% click-through faint dashed guide overlay shown ONLY while the owner is dragging her!
 * Lets the owner see exactly where their invisible horizontal ledges and sloped slides sit so they can drop her
 * accurately onto a shelf or slide — then fades out cleanly on release and removes itself from WindowManager.
 */
class LedgeGuideOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private var view: GuideView? = null
    private var hiding = false

    private fun dp(v: Float): Float = v * context.resources.displayMetrics.density

    fun show(ledges: List<ScreenLedge>, safeArea: Rect) {
        if (ledges.isEmpty()) {
            dismissNow()
            return
        }
        hiding = false
        val existing = view
        if (existing != null) {
            existing.animate().cancel()
            existing.alpha = 1f
            existing.updateData(ledges, safeArea, null)
            return
        }

        val gv = GuideView(context).apply {
            alpha = 0f
            updateData(ledges, safeArea, null)
        }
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
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            setTitle("小窝隐形落脚线参考")
        }

        try {
            wm.addView(gv, lp)
            view = gv
            gv.animate().alpha(1f).setDuration(140L).start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "LedgeGuideOverlay show failed", e)
        }
    }

    fun setHighlighted(ledgeId: String?) {
        view?.setHighlight(ledgeId)
    }

    fun fadeOut() {
        val v = view ?: return
        if (hiding) return
        hiding = true
        v.animate()
            .alpha(0f)
            .setDuration(260L)
            .withEndAction {
                if (hiding) dismissNow()
            }
            .start()
    }

    fun dismissNow() {
        hiding = false
        val v = view ?: return
        v.animate().cancel()
        runCatching { wm.removeView(v) }
        view = null
    }

    private inner class GuideView(ctx: Context) : View(ctx) {
        private var items: List<ScreenLedge> = emptyList()
        private var safe = Rect(0, 0, 1080, 2400)
        private var highlightId: String? = null

        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dp(5f)
            pathEffect = DashPathEffect(floatArrayOf(dp(11f), dp(8f)), 0f)
        }

        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dp(2.4f)
            pathEffect = DashPathEffect(floatArrayOf(dp(11f), dp(8f)), 0f)
        }

        private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = dp(1.8f)
        }

        fun updateData(ledges: List<ScreenLedge>, safeArea: Rect, hl: String?) {
            items = ledges
            safe = Rect(safeArea)
            highlightId = hl
            invalidate()
        }

        fun setHighlight(hl: String?) {
            if (highlightId == hl) return
            highlightId = hl
            invalidate()
        }

        private val winLoc = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (items.isEmpty()) return
            getLocationOnScreen(winLoc)
            canvas.save()
            canvas.translate(-winLoc[0].toFloat(), -winLoc[1].toFloat())

            for (l in items) {
                val x1 = l.px1(safe)
                val y1 = l.py1(safe)
                val x2 = l.px2(safe)
                val y2 = l.py2(safe)
                val hl = (l.id == highlightId)
                val baseColor = if (l.isSlide) Color.parseColor("#E08A3E") else Color.parseColor("#C67D4B")
                val lineAlpha = if (hl) 195 else 108
                val glowAlpha = if (hl) 95 else 48

                glowPaint.color = Color.argb(glowAlpha, 255, 250, 242)
                glowPaint.strokeWidth = dp(if (hl) 6.5f else 5f)
                canvas.drawLine(x1, y1, x2, y2, glowPaint)

                linePaint.color = Color.argb(lineAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                linePaint.strokeWidth = dp(if (hl) 3.0f else 2.2f)
                canvas.drawLine(x1, y1, x2, y2, linePaint)

                capPaint.color = linePaint.color
                val r = dp(if (hl) 3.6f else 2.8f)
                canvas.drawCircle(x1, y1, r, capPaint)
                canvas.drawCircle(x2, y2, r, capPaint)

                // Little downhill chevrons along slides so slope direction is instantly readable!
                if (l.isSlide) {
                    val dir = l.slideDir(safe)
                    val ang = l.slopeAngleRad(safe)
                    val vx = cos(ang) * dir
                    val vy = sin(ang) * dir
                    val nx = -vy
                    val ny = vx
                    arrowPaint.color = linePaint.color
                    val sz = dp(5.5f)
                    for (t in floatArrayOf(0.32f, 0.56f, 0.78f)) {
                        val cx = x1 + (x2 - x1) * t
                        val cy = y1 + (y2 - y1) * t - dp(7f)
                        val tipX = cx + vx * sz
                        val tipY = cy + vy * sz
                        canvas.drawLine(tipX - vx * sz + nx * sz * 0.65f, tipY - vy * sz + ny * sz * 0.65f, tipX, tipY, arrowPaint)
                        canvas.drawLine(tipX - vx * sz - nx * sz * 0.65f, tipY - vy * sz - ny * sz * 0.65f, tipX, tipY, arrowPaint)
                    }
                }
            }
            canvas.restore()
        }
    }
}
