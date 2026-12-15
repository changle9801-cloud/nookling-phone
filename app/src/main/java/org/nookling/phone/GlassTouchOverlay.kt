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
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Module 09 · Across-the-Glass Tactile Interaction Overlay ("隔着玻璃的互动"):
 *  - Covers ONLY the exact live palm target (`palm_press`, `high_five`) or fall-catch ring (`catch_fall`),
 *    computed dynamically from live 3D hand bone projection (`her.bones.rightHand` / `leftHand`) so it stays
 *    accurate across ALL characters, sizes, portrait/landscape, and folded screens!
 *  - Strictly releases touch area IMMEDIATELY on finger lift (`ACTION_UP`), `ACTION_CANCEL`, outside touch,
 *    completion, timeout, app switch, screen lock, or config change — NEVER blocks underlying apps!
 */
class GlassTouchOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var activeKind: String = ""
    private var expireRunnable: Runnable? = null

    val isOpen: Boolean get() = view != null
    val currentKind: String get() = activeKind

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    /**
     * Palm Press ("贴手"):
     * User places finger right onto her pressed palm circle -> warm glow + subtle heartbeat haptic + chime.
     * Lifting finger or missing outside IMMEDIATELY ends and releases the touch window!
     */
    @SuppressLint("ClickableViewAccessibility")
    fun openPalmPress(
        petRect: Rect,
        handNormX: Float,
        handNormY: Float,
        safeArea: Rect,
        onAligned: () -> Unit,
        onEnded: (completed: Boolean) -> Unit,
    ) {
        dismiss()
        activeKind = "palm_press"

        val size = dp(94)
        val cxScreen = petRect.left + (petRect.width() * handNormX.coerceIn(0.16f, 0.84f)).roundToInt()
        val cyScreen = petRect.top + (petRect.height() * handNormY.coerceIn(0.18f, 0.82f)).roundToInt()
        val x = (cxScreen - size / 2).coerceIn(safeArea.left + dp(4), (safeArea.right - size - dp(4)).coerceAtLeast(safeArea.left))
        val y = (cyScreen - size / 2).coerceIn(safeArea.top + dp(6), (safeArea.bottom - size - dp(6)).coerceAtLeast(safeArea.top))

        var aligned = false
        var completed = false
        val pulseRunnable = object : Runnable {
            override fun run() {
                if (aligned && isOpen) {
                    Haptics.palmPulse(context)
                    main.postDelayed(this, 850L)
                }
            }
        }

        val ring = object : View(context) {
            var glowing = false
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = dp(11).toFloat()
                isFakeBoldText = true
            }

            override fun onDraw(canvas: Canvas) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val r = minOf(width, height) * 0.43f
                fill.color = if (glowing) Color.parseColor("#66FFCA7A") else Color.parseColor("#38FFF3DF")
                stroke.color = if (glowing) Color.parseColor("#FFE48F3F") else Color.parseColor("#D8C97E48")
                canvas.drawCircle(cx, cy, r, fill)
                canvas.drawCircle(cx, cy, r, stroke)
                if (glowing) {
                    stroke.color = Color.parseColor("#AAFFE8B8")
                    canvas.drawCircle(cx, cy, r * 0.72f, stroke)
                }
                txt.color = if (glowing) Color.parseColor("#6A3810") else Color.parseColor("#5C3D24")
                canvas.drawText(if (glowing) "暖暖的 ♥" else "✋ 贴住掌心", cx, cy + dp(4), txt)
            }
        }

        ring.setOnTouchListener { v, ev ->
            val dx = ev.x - v.width * 0.5f
            val dy = ev.y - v.height * 0.5f
            val inPalm = hypot(dx.toDouble(), dy.toDouble()) <= v.width * 0.46
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (inPalm) {
                        aligned = true
                        completed = true
                        ring.glowing = true
                        ring.invalidate()
                        Haptics.palmPulse(context)
                        SoundFx.poke(context)
                        main.removeCallbacks(pulseRunnable)
                        main.postDelayed(pulseRunnable, 850L)
                        onAligned()
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (aligned && !inPalm) {
                        aligned = false
                        main.removeCallbacks(pulseRunnable)
                        dismiss()
                        onEnded(completed)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    aligned = false
                    main.removeCallbacks(pulseRunnable)
                    dismiss()
                    onEnded(completed)
                    true
                }
                MotionEvent.ACTION_OUTSIDE -> {
                    aligned = false
                    main.removeCallbacks(pulseRunnable)
                    dismiss()
                    onEnded(completed)
                    true
                }
                else -> true
            }
        }

        mountWindow(ring, size, size, x, y, "玻璃贴手互动区", timeoutMs = 8500L) {
            main.removeCallbacks(pulseRunnable)
            onEnded(completed)
        }
    }

    /**
     * High-Five ("击掌"):
     * User taps squarely on her raised palm circle -> crisp ripple + haptic + cheer, then IMMEDIATELY releases touch!
     */
    @SuppressLint("ClickableViewAccessibility")
    fun openHighFive(
        petRect: Rect,
        handNormX: Float,
        handNormY: Float,
        safeArea: Rect,
        onHit: () -> Unit,
        onExpired: () -> Unit,
    ) {
        dismiss()
        activeKind = "high_five"

        val size = dp(88)
        val cxScreen = petRect.left + (petRect.width() * handNormX.coerceIn(0.16f, 0.84f)).roundToInt()
        val cyScreen = petRect.top + (petRect.height() * handNormY.coerceIn(0.14f, 0.78f)).roundToInt()
        val x = (cxScreen - size / 2).coerceIn(safeArea.left + dp(4), (safeArea.right - size - dp(4)).coerceAtLeast(safeArea.left))
        val y = (cyScreen - size / 2).coerceIn(safeArea.top + dp(6), (safeArea.bottom - size - dp(6)).coerceAtLeast(safeArea.top))

        val ring = object : View(context) {
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#44FFE9B8")
                style = Paint.Style.FILL
            }
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E6DF7C38")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6E3A12")
                textAlign = Paint.Align.CENTER
                textSize = dp(11).toFloat()
                isFakeBoldText = true
            }

            override fun onDraw(canvas: Canvas) {
                val cx = width * 0.5f
                val cy = height * 0.5f
                val r = minOf(width, height) * 0.43f
                canvas.drawCircle(cx, cy, r, fill)
                canvas.drawCircle(cx, cy, r, stroke)
                canvas.drawText("🙌 击掌!", cx, cy + dp(4), txt)
            }
        }

        ring.setOnTouchListener { v, ev ->
            val dx = ev.x - v.width * 0.5f
            val dy = ev.y - v.height * 0.5f
            val inPalm = hypot(dx.toDouble(), dy.toDouble()) <= v.width * 0.48
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (inPalm) {
                        Haptics.highFive(context)
                        SoundFx.pop(context)
                        dismiss()
                        onHit()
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

        mountWindow(ring, size, size, x, y, "玻璃击掌互动区", timeoutMs = 6800L, onTimeout = onExpired)
    }

    /**
     * Catch Falling From Dynamic Island ("接住她"):
     * Appears briefly along her fall path; touching inside catches her gently mid-air and IMMEDIATELY dismisses!
     */
    @SuppressLint("ClickableViewAccessibility")
    fun openCatchZone(
        centerX: Int,
        catchY: Int,
        safeArea: Rect,
        onCaught: () -> Unit,
        onMissed: () -> Unit,
    ) {
        dismiss()
        activeKind = "catch_fall"

        val w = dp(116)
        val h = dp(86)
        val x = (centerX - w / 2).coerceIn(safeArea.left + dp(8), (safeArea.right - w - dp(8)).coerceAtLeast(safeArea.left))
        val y = (catchY - h / 2).coerceIn(safeArea.top + dp(48), (safeArea.bottom - h - dp(24)).coerceAtLeast(safeArea.top))

        val catchView = object : View(context) {
            private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#42FFF3DF")
                style = Paint.Style.FILL
            }
            private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DDE08546")
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
            }
            private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6B3B16")
                textAlign = Paint.Align.CENTER
                textSize = dp(12).toFloat()
                isFakeBoldText = true
            }

            override fun onDraw(canvas: Canvas) {
                val r = dp(24).toFloat()
                canvas.drawRoundRect(dp(4).toFloat(), dp(4).toFloat(), (width - dp(4)).toFloat(), (height - dp(4)).toFloat(), r, r, fill)
                canvas.drawRoundRect(dp(4).toFloat(), dp(4).toFloat(), (width - dp(4)).toFloat(), (height - dp(4)).toFloat(), r, r, stroke)
                canvas.drawText("🤲 伸手接住她", width * 0.5f, height * 0.54f, txt)
            }
        }

        catchView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    Haptics.highFive(context)
                    SoundFx.win(context)
                    dismiss()
                    onCaught()
                    true
                }
                else -> true
            }
        }

        mountWindow(catchView, w, h, x, y, "灵动岛接住互动区", timeoutMs = 1750L, onTimeout = onMissed)
    }

    private fun mountWindow(
        v: View,
        w: Int,
        h: Int,
        x: Int,
        y: Int,
        title: String,
        timeoutMs: Long,
        onTimeout: () -> Unit,
    ) {
        val lp = WindowManager.LayoutParams(
            w,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            setTitle(title)
        }

        try {
            wm.addView(v, lp)
            view = v
            v.alpha = 0f
            v.scaleX = 0.82f
            v.scaleY = 0.82f
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
            val r = Runnable {
                dismiss()
                onTimeout()
            }
            expireRunnable = r
            main.postDelayed(r, timeoutMs)
        } catch (e: Exception) {
            Log.w(Pages.TAG, "GlassTouchOverlay mount failed", e)
            activeKind = ""
        }
    }

    fun dismiss() {
        expireRunnable?.let { main.removeCallbacks(it) }
        expireRunnable = null
        activeKind = ""
        val v = view ?: return
        runCatching { wm.removeView(v) }
        view = null
    }
}
