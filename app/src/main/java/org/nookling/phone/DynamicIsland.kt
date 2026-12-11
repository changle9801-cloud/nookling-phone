package org.nookling.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dynamic Island / Honor Magic Capsule ("灵动岛 / 灵动胶囊") physical geometry & drag-snap guide.
 *
 * Uses Android's official DisplayCutout boundingRects to lock onto the phone's exact front-camera pill,
 * widens dynamically when music playback expands the capsule, and allows gentle user width/Y fine-tuning.
 */
object DynamicIsland {

    data class Spec(
        val pillRect: Rect,
        val hasCutout: Boolean,
        val isMusicExpanded: Boolean,
    )

    private fun dp(context: Context, v: Int): Int =
        (v * context.resources.displayMetrics.density).roundToInt()

    fun detect(context: Context, wm: WindowManager, prefs: Prefs, musicPlaying: Boolean = false): Spec? {
        if (!prefs.dynamicIslandEnabled) return null

        val full = if (Build.VERSION.SDK_INT >= 30) {
            Rect(wm.currentWindowMetrics.bounds)
        } else {
            val dm = context.resources.displayMetrics
            Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }

        // Only anchor a top Dynamic Island in portrait (or if a top-edge cutout actually exists)
        val isPortrait = full.height() >= full.width()
        var topCutout: Rect? = null
        var statusTop = dp(context, 34)
        if (Build.VERSION.SDK_INT >= 30) {
            val insets = wm.currentWindowMetrics.windowInsets
            statusTop = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top.coerceAtLeast(dp(context, 28))
            val rects = insets.displayCutout?.boundingRects.orEmpty()
            topCutout = rects.firstOrNull { r ->
                r.top <= dp(context, 28) && r.bottom <= dp(context, 96) && r.width() < full.width() * 0.72f
            }
        }
        if (!isPortrait && topCutout == null) return null

        val baseWidthPx = dp(context, prefs.islandWidthDp)
        val musicExtraPx = if (musicPlaying) dp(context, 54) else 0
        val pillWidth = (baseWidthPx + musicExtraPx)
            .coerceIn(dp(context, 84), (full.width() * 0.68f).roundToInt())

        val cx = topCutout?.centerX() ?: full.centerX()
        val top = topCutout?.top?.coerceAtLeast(dp(context, 6)) ?: dp(context, 10)
        val rawBottom = topCutout?.bottom ?: statusTop.coerceIn(dp(context, 30), dp(context, 46))
        val bottom = (rawBottom + dp(context, prefs.islandOffsetYDp))
            .coerceIn(top + dp(context, 18), dp(context, 96))

        val left = (cx - pillWidth / 2).coerceIn(full.left + dp(context, 24), (full.right - pillWidth - dp(context, 24)).coerceAtLeast(full.left))
        val right = (left + pillWidth).coerceAtMost(full.right - dp(context, 24))
        return Spec(
            pillRect = Rect(left, top, right, bottom),
            hasCutout = topCutout != null,
            isMusicExpanded = musicPlaying,
        )
    }

    /**
     * Window (x, y) that pins her raised hands (at [gripYFrac] of window height) directly onto the bottom edge
     * of the Dynamic Island capsule so she hangs cleanly beneath it!
     */
    fun hangWindowPos(
        spec: Spec,
        winW: Int,
        winH: Int,
        fullBounds: Rect,
        gripYFrac: Float = 0.14f,
        xOffsetPx: Int = 0,
    ): Pair<Int, Int> {
        val cx = (spec.pillRect.centerX() + xOffsetPx)
            .coerceIn(spec.pillRect.left + dpSafe(winW, 0.16f), spec.pillRect.right - dpSafe(winW, 0.16f))
        val x = (cx - winW / 2).coerceIn(fullBounds.left, (fullBounds.right - winW).coerceAtLeast(fullBounds.left))
        val y = (spec.pillRect.bottom - (winH * gripYFrac).roundToInt()).coerceAtLeast(fullBounds.top)
        return x to y
    }

    /** Window (x, y) for peeking out directly from behind/beneath the Dynamic Island black capsule. */
    fun peekWindowPos(spec: Spec, winW: Int, winH: Int, fullBounds: Rect): Pair<Int, Int> {
        val x = (spec.pillRect.centerX() - winW / 2)
            .coerceIn(fullBounds.left, (fullBounds.right - winW).coerceAtLeast(fullBounds.left))
        // Place top of window right at the capsule bottom so her upside-down/under-pill head peeks right out of it!
        val y = (spec.pillRect.bottom - (winH * 0.10f).roundToInt()).coerceAtLeast(fullBounds.top)
        return x to y
    }

    private fun dpSafe(winW: Int, frac: Float): Int = (winW * frac).roundToInt().coerceAtLeast(8)

    /** True when the dragged pet's head/hands are close enough to snap-grab onto the Dynamic Island. */
    fun isNearGrabZone(context: Context, petRect: Rect, spec: Spec): Boolean {
        val padX = dp(context, 48)
        val gripY = petRect.top + (petRect.height() * 0.22f).roundToInt()
        val inX = petRect.centerX() in (spec.pillRect.left - padX)..(spec.pillRect.right + padX)
        val inY = gripY in (spec.pillRect.top - dp(context, 36))..(spec.pillRect.bottom + dp(context, 64))
        return inX && inY
    }

    /** True if a dragged point or pet center is directly below the island horizontal span. */
    fun horizontalOffsetOnPill(petCx: Int, spec: Spec): Int {
        val maxOff = (spec.pillRect.width() * 0.28f).roundToInt().coerceAtLeast(0)
        return (petCx - spec.pillRect.centerX()).coerceIn(-maxOff, maxOff)
    }

    fun formatSummary(spec: Spec?, context: Context): String {
        if (spec == null) return "未开启"
        val d = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val wDp = (spec.pillRect.width() / d).roundToInt()
        val bDp = (spec.pillRect.bottom / d).roundToInt()
        val tag = if (spec.hasCutout) "已识别挖孔" else "顶部居中模拟"
        return "$tag · 宽 ${wDp}dp · 底沿 ${bDp}dp"
    }
}

/**
 * Subtle click-through visual halo shown ONLY while the owner drags her near the Dynamic Island,
 * giving an instant tactile cue that releasing will let her grab and hang from the capsule!
 */
class IslandSnapOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private var view: SnapGlowView? = null
    private var activeSpec: DynamicIsland.Spec? = null
    private var hot = false

    val isHot: Boolean get() = hot && view != null

    fun show(spec: DynamicIsland.Spec) {
        activeSpec = spec
        hot = false
        if (view != null) {
            view?.invalidate()
            return
        }
        val v = SnapGlowView(context)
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
            setTitle("小窝灵动岛提示")
        }
        try {
            wm.addView(v, lp)
            view = v
        } catch (e: Exception) {
            Log.w(Pages.TAG, "IslandSnapOverlay show failed", e)
        }
    }

    fun setHot(isNear: Boolean): Boolean {
        val changed = (hot != isNear)
        hot = isNear
        if (changed) view?.invalidate()
        return changed
    }

    fun hide() {
        hot = false
        activeSpec = null
        val v = view ?: return
        runCatching { wm.removeView(v) }
        view = null
    }

    private inner class SnapGlowView(ctx: Context) : View(ctx) {
        private val d = ctx.resources.displayMetrics.density
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f * d
            pathEffect = DashPathEffect(floatArrayOf(7f * d, 5f * d), 0f)
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#EEFFF8EE")
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * d
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            color = Color.parseColor("#C67D4B")
        }
        private val rf = RectF()
        private val badgeRf = RectF()

        override fun onDraw(canvas: Canvas) {
            val spec = activeSpec ?: return
            val pad = if (hot) 5f * d else 3f * d
            rf.set(
                spec.pillRect.left - pad,
                spec.pillRect.top - pad * 0.5f,
                spec.pillRect.right + pad,
                spec.pillRect.bottom + pad,
            )
            val radius = rf.height() * 0.5f
            fillPaint.color = if (hot) Color.parseColor("#38FFD27A") else Color.parseColor("#18C67D4B")
            strokePaint.color = if (hot) Color.parseColor("#E6E68A3E") else Color.parseColor("#66C67D4B")
            canvas.drawRoundRect(rf, radius, radius, fillPaint)
            canvas.drawRoundRect(rf, radius, radius, strokePaint)

            if (hot) {
                val label = "🐒 松手抓住灵动岛！"
                val tw = textPaint.measureText(label)
                val cx = rf.centerX()
                val top = rf.bottom + 8f * d
                val h = 24f * d
                badgeRf.set(cx - tw * 0.5f - 10f * d, top, cx + tw * 0.5f + 10f * d, top + h)
                canvas.drawRoundRect(badgeRf, h * 0.5f, h * 0.5f, badgeBgPaint)
                canvas.drawText(label, cx, top + h * 0.68f, textPaint)
            }
        }
    }
}
