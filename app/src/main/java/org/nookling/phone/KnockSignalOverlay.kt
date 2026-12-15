package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import kotlin.math.roundToInt

/**
 * Module 04 · Two-Tap Secret Knock Signal Overlay ("两下敲屏暗号"):
 *  - Appears ONLY right beside her for ~6.8 seconds right after she knocks twice on the screen glass.
 *  - Recognizes two quick taps right beside her -> immediately dismisses, releases touch area, and fires
 *    [onMatched] (she nods & smiles happily — works 100% OFFLINE and NEVER opens the chat box!).
 *  - Strictly scoped to this single interaction, completely preserving EdgeKnockOverlay side double-tap summon.
 */
class KnockSignalOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onMatched: () -> Unit,
    private val onExpired: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var firstTapAt = 0L
    private val expireRunnable = Runnable {
        dismiss()
        onExpired()
    }

    val isOpen: Boolean get() = view != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    fun openBeside(petRect: Rect, safeArea: Rect, timeoutMs: Long = 6800L) {
        dismiss()
        firstTapAt = 0L

        val size = dp(92)
        val preferLeft = petRect.centerX() > safeArea.centerX()
        val rawX = if (preferLeft) petRect.left - size - dp(4) else petRect.right + dp(4)
        val x = rawX.coerceIn(safeArea.left + dp(6), (safeArea.right - size - dp(6)).coerceAtLeast(safeArea.left))
        val y = (petRect.centerY() - size / 2).coerceIn(safeArea.top + dp(12), (safeArea.bottom - size - dp(12)).coerceAtLeast(safeArea.top))

        val ringView = object : View(context) {
            var tapCount = 0
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#33FFF5E4")
                style = Paint.Style.FILL
            }
            private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CCDF8B57")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5B3C22")
                textSize = dp(11).toFloat()
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#8A6748")
                textSize = dp(10).toFloat()
                textAlign = Paint.Align.CENTER
            }

            override fun onDraw(canvas: Canvas) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val r = (minOf(width, height) * 0.44f)
                canvas.drawCircle(cx, cy, r, fillPaint)
                canvas.drawCircle(cx, cy, r, ringPaint)
                if (tapCount == 1) {
                    ringPaint.color = Color.parseColor("#FF4C9A76")
                    canvas.drawCircle(cx, cy, r * 0.78f, ringPaint)
                    ringPaint.color = Color.parseColor("#CCDF8B57")
                }
                canvas.drawText(if (tapCount == 0) "叩叩~" else "再来一下", cx, cy - dp(2), txtPaint)
                canvas.drawText(if (tapCount == 0) "点两下回暗号" else "✨ 1/2", cx, cy + dp(13), subPaint)
            }
        }

        ringView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val now = SystemClock.uptimeMillis()
                    Haptics.gameTap(context)
                    SoundFx.knock(context)
                    if (firstTapAt > 0L && now - firstTapAt <= 950L) {
                        dismiss()
                        onMatched()
                    } else {
                        firstTapAt = now
                        ringView.tapCount = 1
                        ringView.invalidate()
                    }
                    true
                }
                MotionEvent.ACTION_OUTSIDE -> {
                    dismiss()
                    onExpired()
                    true
                }
                else -> true
            }
        }

        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            setTitle("敲屏暗号互动区")
        }

        try {
            wm.addView(ringView, lp)
            view = ringView
            ringView.alpha = 0f
            ringView.scaleX = 0.85f
            ringView.scaleY = 0.85f
            ringView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
            main.removeCallbacks(expireRunnable)
            main.postDelayed(expireRunnable, timeoutMs)
        } catch (e: Exception) {
            Log.w(Pages.TAG, "KnockSignalOverlay open failed", e)
        }
    }

    fun dismiss() {
        main.removeCallbacks(expireRunnable)
        firstTapAt = 0L
        val v = view ?: return
        runCatching { wm.removeView(v) }
        view = null
    }
}
