package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Ultra-slim side-edge "knock the door" handle shown ONLY while she is hidden (semi-hidden or permanently hidden).
 * Double-tapping this subtle upper-edge pill knocks her door and summons her right back onto the screen without
 * reopening the Nookling app — and dragging vertically lets the owner slide the handle out of the way of any UI.
 */
class EdgeKnockOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onKnockSummon: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var pill: View? = null
    private var lp: WindowManager.LayoutParams? = null
    private var lastTapAt = 0L
    private var lastSafeArea = Rect(0, 0, 1080, 2400)

    private val resetPillAlpha = Runnable {
        pill?.animate()?.alpha(0.42f)?.scaleY(1f)?.setDuration(240)?.start()
    }

    val isShowing: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun pillDrawable(lit: Boolean): GradientDrawable = GradientDrawable().apply {
        setColor(if (lit) Color.parseColor("#E6C67D4B") else Color.parseColor("#B8C67D4B"))
        cornerRadius = dp(99).toFloat()
        setStroke(dp(1), Color.parseColor(if (lit) "#FFFDF8" else "#66FFFBF4"))
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(safeArea: Rect) {
        lastSafeArea = Rect(safeArea)
        val existing = root
        val existingLp = lp
        if (existing != null && existingLp != null) {
            positionParams(existingLp, safeArea)
            runCatching { wm.updateViewLayout(existing, existingLp) }
            return
        }

        val touchW = dp(16)
        val touchH = dp(76)

        val bar = View(context).apply {
            background = pillDrawable(lit = false)
            alpha = 0.42f
            layoutParams = FrameLayout.LayoutParams(dp(4), dp(46), Gravity.END or Gravity.CENTER_VERTICAL).apply {
                marginEnd = dp(2)
            }
        }

        var downRawY = 0f
        var startY = 0
        var dragged = false

        val container = FrameLayout(context).apply {
            addView(bar)
            setOnTouchListener { _, ev ->
                val p = lp ?: return@setOnTouchListener false
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawY = ev.rawY
                        startY = p.y
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (ev.rawY - downRawY).roundToInt()
                        if (abs(dy) > dp(12)) dragged = true
                        if (dragged) {
                            val minY = lastSafeArea.top + dp(36)
                            val maxY = (lastSafeArea.bottom - p.height - dp(96)).coerceAtLeast(minY)
                            p.y = (startY + dy).coerceIn(minY, maxY)
                            runCatching { wm.updateViewLayout(this, p) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (dragged) {
                            val span = (lastSafeArea.height() - p.height).coerceAtLeast(1)
                            val frac = ((p.y - lastSafeArea.top).toFloat() / span.toFloat()).coerceIn(0.14f, 0.72f)
                            Prefs(context).edgeKnockYFraction = frac
                        } else {
                            handleKnockTap()
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        val params = WindowManager.LayoutParams(
            touchW,
            touchH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            setTitle("小窝侧边敲门条")
        }
        positionParams(params, safeArea)

        try {
            wm.addView(container, params)
            root = container
            pill = bar
            lp = params
        } catch (e: Exception) {
            Log.w(Pages.TAG, "EdgeKnockOverlay show failed", e)
        }
    }

    private fun positionParams(params: WindowManager.LayoutParams, safeArea: Rect) {
        val frac = Prefs(context).edgeKnockYFraction
        val minY = safeArea.top + dp(36)
        val maxY = (safeArea.bottom - params.height - dp(96)).coerceAtLeast(minY)
        params.x = (safeArea.right - params.width).coerceAtLeast(safeArea.left)
        params.y = (safeArea.top + ((safeArea.height() - params.height) * frac).roundToInt()).coerceIn(minY, maxY)
    }

    private fun handleKnockTap() {
        val now = SystemClock.uptimeMillis()
        main.removeCallbacks(resetPillAlpha)
        pill?.background = pillDrawable(lit = true)
        pill?.animate()?.alpha(0.95f)?.scaleY(1.18f)?.setDuration(110)?.start()

        if (now - lastTapAt <= 560L) {
            lastTapAt = 0L
            Haptics.edgeKnockSummon(context)
            SoundFx.whoosh(context, rising = true)
            main.postDelayed({
                pill?.background = pillDrawable(lit = false)
                resetPillAlpha.run()
            }, 220L)
            onKnockSummon()
        } else {
            lastTapAt = now
            Haptics.edgeKnockTap(context)
            SoundFx.knock(context)
            main.postDelayed({
                pill?.background = pillDrawable(lit = false)
                resetPillAlpha.run()
            }, 600L)
        }
    }

    fun hide() {
        main.removeCallbacks(resetPillAlpha)
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        pill = null
        lp = null
    }
}
