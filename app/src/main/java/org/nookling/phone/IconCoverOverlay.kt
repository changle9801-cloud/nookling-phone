package org.nookling.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pixel-exact squircle App Icon cover overlay placed directly ABOVE the 3D pet window during
 * Desktop Page Hide-and-Seek, creating a seamless physical illusion that she is hiding BEHIND
 * an actual app icon on the owner's Home Screen!
 *
 * - Crops the exact rounded-square icon graphic from a single in-memory screenshot frame with
 *   transparent corners (zero opaque wallpaper box clipping her ears or hair!).
 * - Captures short taps on that ONE hiding icon as "caught her!" so tapping the icon she hides
 *   behind pops her out instead of accidentally launching the underlying app.
 * - Immediately removed on page swipe or game end with full Bitmap recycling.
 */
class IconCoverOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    enum class CornerStyle {
        ALL_ICON,
        FOLDER_TOP_CAP,
        FOLDER_LEFT_CAP,
        FOLDER_RIGHT_CAP,
    }

    private var view: ImageView? = null
    private var coverBitmap: Bitmap? = null
    var activeRect: Rect? = null
        private set

    val isShowing: Boolean
        get() = view != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    /**
     * Computes the exact cover crop rect & corner mask style for either a standalone app icon OR a
     * MagicOS Large Folder ("收纳栏") so she peeks cleanly from behind the TOP/LEFT/RIGHT edge without
     * ever getting swallowed inside a tall 160dp folder!
     */
    fun coverPlanFor(
        targetRect: Rect,
        isFolder: Boolean,
        peekMode: String,
    ): Pair<Rect, CornerStyle> {
        if (!isFolder) return Rect(targetRect) to CornerStyle.ALL_ICON
        val strip = dp(76)
        return when (peekMode) {
            "icon_left" -> {
                val w = min(targetRect.width(), strip)
                val h = min(targetRect.height(), dp(122))
                Rect(targetRect.left, targetRect.top, targetRect.left + w, targetRect.top + h) to CornerStyle.FOLDER_LEFT_CAP
            }
            "icon_right" -> {
                val w = min(targetRect.width(), strip)
                val h = min(targetRect.height(), dp(122))
                Rect(targetRect.right - w, targetRect.top, targetRect.right, targetRect.top + h) to CornerStyle.FOLDER_RIGHT_CAP
            }
            else -> {
                val h = min(targetRect.height(), strip)
                Rect(targetRect.left, targetRect.top, targetRect.right, targetRect.top + h) to CornerStyle.FOLDER_TOP_CAP
            }
        }
    }

    /** Safely clamps a Large Folder ("收纳栏") card rect to screen bounds (keeps its true card edge). */
    fun refineFolderRectFromBitmap(
        screen: Bitmap,
        spot: ScreenEyeService.LauncherIconSpot,
    ): Rect {
        val sw = screen.width
        val sh = screen.height
        val r = Rect(
            spot.cellRect.left.coerceIn(0, sw - 2),
            spot.cellRect.top.coerceIn(0, sh - 2),
            spot.cellRect.right.coerceIn(2, sw),
            spot.cellRect.bottom.coerceIn(2, sh),
        )
        // Exclude optional folder title text below the frosted card (if cell is much taller than wide)
        val w = r.width()
        val h = r.height()
        if (h > (w * 1.12f).roundToInt()) {
            r.bottom = (r.top + w).coerceAtMost(r.bottom)
        }
        return r
    }

    /**
     * Refines a launcher accessibility cell rect against the actual screenshot bitmap to snap tightly
     * onto the opaque rounded-square icon graphic (excluding the text label below and wallpaper margins).
     */
    fun refineIconRectFromBitmap(
        screen: Bitmap,
        spot: ScreenEyeService.LauncherIconSpot,
    ): Rect {
        val d = context.resources.displayMetrics.density
        val sw = screen.width
        val sh = screen.height
        val cell = Rect(
            spot.cellRect.left.coerceIn(0, sw - 2),
            spot.cellRect.top.coerceIn(0, sh - 2),
            spot.cellRect.right.coerceIn(1, sw),
            spot.cellRect.bottom.coerceIn(1, sh),
        )
        val cw = cell.width()
        val ch = cell.height()
        if (cw < dp(40) || ch < dp(40)) return Rect(spot.iconRect)

        // Focus strictly on the upper icon square region (exclude text label in bottom ~24% of tall cells)
        val scanBottom = if (ch > (cw * 1.06f).roundToInt()) {
            (cell.top + min(ch, (cw * 1.02f).roundToInt())).coerceAtMost(cell.bottom)
        } else {
            cell.bottom
        }
        val scanH = (scanBottom - cell.top).coerceAtLeast(1)

        // Estimate local wallpaper RGB from the 4 outermost corners of the cell (outside the rounded icon)
        val cornerSamples = listOf(
            screen.getPixel(cell.left.coerceIn(0, sw - 1), cell.top.coerceIn(0, sh - 1)),
            screen.getPixel((cell.right - 1).coerceIn(0, sw - 1), cell.top.coerceIn(0, sh - 1)),
            screen.getPixel(cell.left.coerceIn(0, sw - 1), (scanBottom - 1).coerceIn(0, sh - 1)),
            screen.getPixel((cell.right - 1).coerceIn(0, sw - 1), (scanBottom - 1).coerceIn(0, sh - 1)),
        )
        val bgR = cornerSamples.map { (it shr 16) and 0xFF }.average()
        val bgG = cornerSamples.map { (it shr 8) and 0xFF }.average()
        val bgB = cornerSamples.map { it and 0xFF }.average()

        fun isFg(px: Int, py: Int): Boolean {
            val c = screen.getPixel(px.coerceIn(0, sw - 1), py.coerceIn(0, sh - 1))
            val dr = abs(((c shr 16) and 0xFF) - bgR)
            val dg = abs(((c shr 8) and 0xFF) - bgG)
            val db = abs((c and 0xFF) - bgB)
            return (dr + dg + db) > 68.0
        }

        // Scan horizontal & vertical projection profiles (every 2px for speed)
        val step = max(1, (d * 0.8f).roundToInt())
        val midY1 = cell.top + (scanH * 0.25f).roundToInt()
        val midY2 = cell.top + (scanH * 0.75f).roundToInt()
        val midX1 = cell.left + (cw * 0.25f).roundToInt()
        val midX2 = cell.left + (cw * 0.75f).roundToInt()

        var leftEdge = -1
        var x = cell.left
        while (x < cell.right) {
            var hits = 0
            var total = 0
            var y = midY1
            while (y <= midY2) {
                total++
                if (isFg(x, y)) hits++
                y += step
            }
            if (total > 0 && hits * 100 / total >= 45) {
                leftEdge = x
                break
            }
            x += step
        }

        var rightEdge = -1
        x = cell.right - 1
        while (x >= cell.left) {
            var hits = 0
            var total = 0
            var y = midY1
            while (y <= midY2) {
                total++
                if (isFg(x, y)) hits++
                y += step
            }
            if (total > 0 && hits * 100 / total >= 45) {
                rightEdge = x + 1
                break
            }
            x -= step
        }

        var topEdge = -1
        var y = cell.top
        while (y < scanBottom) {
            var hits = 0
            var total = 0
            var xx = midX1
            while (xx <= midX2) {
                total++
                if (isFg(xx, y)) hits++
                xx += step
            }
            if (total > 0 && hits * 100 / total >= 45) {
                topEdge = y
                break
            }
            y += step
        }

        var bottomEdge = -1
        y = scanBottom - 1
        while (y >= cell.top) {
            var hits = 0
            var total = 0
            var xx = midX1
            while (xx <= midX2) {
                total++
                if (isFg(xx, y)) hits++
                xx += step
            }
            if (total > 0 && hits * 100 / total >= 45) {
                bottomEdge = y + 1
                break
            }
            y -= step
        }

        val minIcon = dp(46)
        val maxIcon = dp(82)
        if (leftEdge >= 0 && rightEdge > leftEdge && topEdge >= 0 && bottomEdge > topEdge) {
            val iw = rightEdge - leftEdge
            val ih = bottomEdge - topEdge
            val aspect = iw.toFloat() / ih.coerceAtLeast(1)
            if (iw in minIcon..maxIcon && ih in minIcon..maxIcon && aspect in 0.78f..1.28f) {
                // Force clean symmetric square centered on the detected icon center!
                val side = ((iw + ih) / 2f).roundToInt()
                val cx = (leftEdge + rightEdge) / 2
                val cy = (topEdge + bottomEdge) / 2
                return Rect(
                    (cx - side / 2).coerceIn(0, sw - side),
                    (cy - side / 2).coerceIn(0, sh - side),
                    (cx + side / 2).coerceIn(side, sw),
                    (cy + side / 2).coerceIn(side, sh),
                )
            }
        }
        return Rect(spot.iconRect)
    }

    /**
     * Zero-hierarchy visual fallback: when a custom launcher hides accessibility icon bounds,
     * scans standard 4-column desktop icon slots in the middle band for a crisp high-contrast icon square!
     */
    fun detectIconSpotFromScreenshot(screen: Bitmap): ScreenEyeService.LauncherIconSpot? {
        val sw = screen.width
        val sh = screen.height
        val d = context.resources.displayMetrics.density
        val iconSide = dp(60).coerceIn(dp(50), dp(70))
        val cols = 4
        val padX = dp(20)
        val colW = (sw - padX * 2) / cols
        val rowStartY = (sh * 0.20f).roundToInt()
        val rowEndY = (sh * 0.74f).roundToInt()
        val rowStep = dp(98)

        data class Scored(val rect: Rect, val score: Double)
        val candidates = mutableListOf<Scored>()

        var ry = rowStartY
        while (ry + iconSide <= rowEndY) {
            for (c in 0 until cols) {
                val cx = padX + c * colW + colW / 2
                val r = Rect(cx - iconSide / 2, ry, cx + iconSide / 2, ry + iconSide)
                // Compare center variance vs 4 outer corners: real icons stand out cleanly from wallpaper
                val corners = listOf(
                    screen.getPixel((r.left - dp(4)).coerceAtLeast(0), (r.top - dp(4)).coerceAtLeast(0)),
                    screen.getPixel((r.right + dp(4)).coerceAtMost(sw - 1), (r.top - dp(4)).coerceAtLeast(0)),
                    screen.getPixel((r.left - dp(4)).coerceAtLeast(0), (r.bottom + dp(4)).coerceAtMost(sh - 1)),
                    screen.getPixel((r.right + dp(4)).coerceAtMost(sw - 1), (r.bottom + dp(4)).coerceAtMost(sh - 1)),
                )
                val bgR = corners.map { (it shr 16) and 0xFF }.average()
                val bgG = corners.map { (it shr 8) and 0xFF }.average()
                val bgB = corners.map { it and 0xFF }.average()
                // Corner uniformity: wallpaper corners shouldn't wildly disagree
                val cornerSpread = corners.sumOf {
                    abs(((it shr 16) and 0xFF) - bgR) + abs(((it shr 8) and 0xFF) - bgG) + abs((it and 0xFF) - bgB)
                } / 4.0

                // Sample 5x5 inner points
                var fgDiff = 0.0
                var samples = 0
                for (sy in 1..5) {
                    val py = r.top + (iconSide * sy) / 6
                    for (sx in 1..5) {
                        val px = r.left + (iconSide * sx) / 6
                        val pxCol = screen.getPixel(px.coerceIn(0, sw - 1), py.coerceIn(0, sh - 1))
                        fgDiff += abs(((pxCol shr 16) and 0xFF) - bgR) +
                            abs(((pxCol shr 8) and 0xFF) - bgG) +
                            abs((pxCol and 0xFF) - bgB)
                        samples++
                    }
                }
                val avgDiff = fgDiff / samples.coerceAtLeast(1)
                val score = avgDiff - cornerSpread * 0.75
                if (avgDiff > 85.0 && score > 45.0) {
                    candidates.add(Scored(r, score))
                }
            }
            ry += rowStep
        }
        if (candidates.isEmpty()) return null
        val top = candidates.sortedByDescending { it.score }.take(6)
        val pick = top[Random.nextInt(top.size)].rect
        val cell = Rect(pick.left - dp(8), pick.top - dp(6), pick.right + dp(8), pick.bottom + dp(20))
        return ScreenEyeService.LauncherIconSpot("", cell, pick)
    }

    /**
     * Crops the rounded-square App Icon or Large Folder cap from [screen] and attaches it ABOVE the 3D pet window at [iconRect].
     */
    fun show(
        screen: Bitmap,
        iconRect: Rect,
        cornerStyle: CornerStyle = CornerStyle.ALL_ICON,
        onCaughtTap: () -> Unit,
    ): Boolean {
        hide()
        val sw = screen.width
        val sh = screen.height
        val r = Rect(
            iconRect.left.coerceIn(0, sw - 2),
            iconRect.top.coerceIn(0, sh - 2),
            iconRect.right.coerceIn(1, sw),
            iconRect.bottom.coerceIn(1, sh),
        )
        val w = r.width()
        val h = r.height()
        if (w < dp(36) || h < dp(36)) return false

        val cropped = runCatching { createCutout(screen, r, cornerStyle) }.getOrNull() ?: return false
        coverBitmap = cropped
        activeRect = Rect(r)

        val iv = ImageView(context).apply {
            setImageBitmap(cropped)
            scaleType = ImageView.ScaleType.FIT_XY
            var downX = 0f
            var downY = 0f
            var moved = false
            val slop = dp(24).toFloat()
            setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX
                        downY = ev.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (hypot((ev.rawX - downX).toDouble(), (ev.rawY - downY).toDouble()) > slop) {
                            moved = true
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) onCaughtTap()
                        true
                    }
                    else -> false
                }
            }
        }

        val lp = WindowManager.LayoutParams(
            w,
            h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = r.left
            y = r.top
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return try {
            wm.addView(iv, lp)
            view = iv
            true
        } catch (_: Exception) {
            cropped.recycle()
            coverBitmap = null
            activeRect = null
            false
        }
    }

    /** Clips the cropped icon or Large Folder ("收纳栏") cap with seamless anti-aliased corner radii. */
    private fun createCutout(src: Bitmap, r: Rect, style: CornerStyle): Bitmap {
        val w = r.width()
        val h = r.height()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = Path().apply {
            when (style) {
                CornerStyle.ALL_ICON -> {
                    val rad = min(w, h) * 0.23f
                    addRoundRect(RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), rad, rad, Path.Direction.CW)
                }
                CornerStyle.FOLDER_TOP_CAP -> {
                    val rad = dp(22).toFloat().coerceAtMost(min(w, h) * 0.42f)
                    val radii = floatArrayOf(rad, rad, rad, rad, 0f, 0f, 0f, 0f)
                    addRoundRect(RectF(0.5f, 0.5f, w - 0.5f, h.toFloat()), radii, Path.Direction.CW)
                }
                CornerStyle.FOLDER_LEFT_CAP -> {
                    val rad = dp(22).toFloat().coerceAtMost(min(w, h) * 0.42f)
                    val radii = floatArrayOf(rad, rad, 0f, 0f, 0f, 0f, rad, rad)
                    addRoundRect(RectF(0.5f, 0.5f, w.toFloat(), h - 0.5f), radii, Path.Direction.CW)
                }
                CornerStyle.FOLDER_RIGHT_CAP -> {
                    val rad = dp(22).toFloat().coerceAtMost(min(w, h) * 0.42f)
                    val radii = floatArrayOf(0f, 0f, rad, rad, rad, rad, 0f, 0f)
                    addRoundRect(RectF(0f, 0.5f, w - 0.5f, h - 0.5f), radii, Path.Direction.CW)
                }
            }
        }
        canvas.save()
        canvas.clipPath(path)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, r, Rect(0, 0, w, h), paint)
        canvas.restore()
        return out
    }

    fun hide() {
        view?.let { v ->
            v.setImageBitmap(null)
            runCatching { wm.removeView(v) }
        }
        view = null
        coverBitmap?.let { if (!it.isRecycled) it.recycle() }
        coverBitmap = null
        activeRect = null
    }
}
