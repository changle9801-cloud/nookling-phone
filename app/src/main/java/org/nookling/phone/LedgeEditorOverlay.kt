package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Full-screen translucent live drawing overlay rendered directly over the user's real desktop / WeChat / Bilibili /
 * etc., so the owner can draw invisible horizontal ledges right along real widgets or chat input boxes, or tilted
 * diagonal slides anywhere on screen!
 *
 * - Swipe to draw a new horizontal ledge or angled slide.
 * - Tap any drawn line to delete it.
 * - Choose Global ("所有界面") or App-Specific ("仅当前软件").
 * - Tap "完成 ✓" and every line vanishes completely — leaving only invisible physics colliders!
 */
class LedgeEditorOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onDone: () -> Unit,
) {
    private var root: FrameLayout? = null
    private var canvasView: EditorCanvasView? = null
    private var flatBtn: TextView? = null
    private var slideBtn: TextView? = null
    private var scopeBtn: TextView? = null
    private var statusHint: TextView? = null

    private var drawKind = ScreenLedge.KIND_FLAT
    private var scopeAppPkg = ""
    private var scopeAppLabel = "所有界面"
    private var detectedAppPkg = ""
    private var detectedAppLabel = ""
    private var safeArea = Rect(0, 0, 1080, 2400)

    val isOpen: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()
    private fun dpf(v: Float): Float = v * context.resources.displayMetrics.density

    private fun pillBg(fill: Int, stroke: Int = 0, radiusDp: Int = 99): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    fun open(safe: Rect, currentApp: AppUsageInfo?) {
        if (root != null) return
        safeArea = Rect(safe)
        detectedAppPkg = if (currentApp != null && !currentApp.isSensitive) currentApp.packageName else ""
        detectedAppLabel = when {
            detectedAppPkg.isEmpty() -> ""
            AppTracker.isLauncher(detectedAppPkg) -> "手机桌面"
            else -> currentApp?.appName ?: ""
        }
        scopeAppPkg = ""
        scopeAppLabel = "所有界面"
        drawKind = ScreenLedge.KIND_FLAT

        val container = FrameLayout(context)

        val cv = EditorCanvasView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        container.addView(cv)
        canvasView = cv

        // Floating top studio-paper toolbar
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = pillBg(Color.parseColor("#F8FFFBF5"), Color.parseColor("#3B8C6239"), 20)
            elevation = dp(12).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ).apply {
                topMargin = safe.top + dp(10)
                leftMargin = dp(14)
                rightMargin = dp(14)
            }
        }

        // Row 1: Mode switcher (Flat Ledge vs Sloped Slide) + Done button
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnFlat = TextView(context).apply {
            text = "━ 水平落脚线"
            textSize = 12.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setOnClickListener {
                drawKind = ScreenLedge.KIND_FLAT
                syncToolbar()
            }
        }
        val btnSlide = TextView(context).apply {
            text = "╲ 斜线滑梯"
            textSize = 12.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(dp(11), dp(7), dp(11), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6) }
            setOnClickListener {
                drawKind = ScreenLedge.KIND_SLIDE
                syncToolbar()
            }
        }
        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val btnDone = TextView(context).apply {
            text = "完成 ✓"
            textSize = 13f
            paint.isFakeBoldText = true
            setTextColor(Color.WHITE)
            background = pillBg(Color.parseColor("#C67D4B"), 0, 99)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            setOnClickListener { close() }
        }
        row1.addView(btnFlat)
        row1.addView(btnSlide)
        row1.addView(spacer)
        row1.addView(btnDone)
        toolbar.addView(row1)

        // Row 2: Scope switcher + Sample + Undo + Clear
        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }

        val btnScope = TextView(context).apply {
            textSize = 11.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#6E5640"))
            background = pillBg(Color.parseColor("#F3E8D8"), Color.parseColor("#338C6239"), 99)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener {
                if (detectedAppPkg.isEmpty()) {
                    Toast.makeText(context, "未检测到前台软件，当前默认为所有界面通用", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (scopeAppPkg.isEmpty()) {
                    scopeAppPkg = detectedAppPkg
                    scopeAppLabel = "仅「$detectedAppLabel」"
                } else {
                    scopeAppPkg = ""
                    scopeAppLabel = "所有界面"
                }
                syncToolbar()
                canvasView?.reload()
            }
        }

        val spacer2 = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        fun smallTool(label: String, danger: Boolean = false, onClick: () -> Unit): TextView =
            TextView(context).apply {
                text = label
                textSize = 11.5f
                paint.isFakeBoldText = true
                setTextColor(Color.parseColor(if (danger) "#B8473D" else "#6A5848"))
                background = pillBg(Color.parseColor(if (danger) "#FCECE9" else "#EFE6D8"), 0, 99)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(5) }
                setOnClickListener { onClick() }
            }

        val btnSample = smallTool("✨ 示例") {
            val prefs = Prefs(context)
            LedgeStore.addSamplePlayground(prefs, scopeAppPkg, if (scopeAppPkg.isEmpty()) "" else detectedAppLabel)
            canvasView?.reload()
            syncToolbar()
            Toast.makeText(context, "已放好 2 层落脚线 + 1 条滑梯，点线段可删", Toast.LENGTH_SHORT).show()
        }
        val btnUndo = smallTool("↩ 撤销") {
            val prefs = Prefs(context)
            val all = LedgeStore.all(prefs)
            val target = all.lastOrNull { it.appPkg == scopeAppPkg } ?: all.lastOrNull()
            if (target != null) {
                LedgeStore.remove(prefs, target.id)
                canvasView?.reload()
                syncToolbar()
            }
        }
        val btnClear = smallTool("清空", danger = true) {
            val prefs = Prefs(context)
            LedgeStore.clearScope(prefs, scopeAppPkg)
            canvasView?.reload()
            syncToolbar()
        }

        row2.addView(btnScope)
        row2.addView(spacer2)
        row2.addView(btnSample)
        row2.addView(btnUndo)
        row2.addView(btnClear)
        toolbar.addView(row2)
        container.addView(toolbar)

        // Bottom gentle instruction pill
        val hint = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#FFFDF8"))
            background = pillBg(Color.parseColor("#C8352B22"), 0, 99)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply {
                bottomMargin = dp(26)
            }
        }
        container.addView(hint)

        flatBtn = btnFlat
        slideBtn = btnSlide
        scopeBtn = btnScope
        statusHint = hint
        syncToolbar()
        cv.reload()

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
            setTitle("小窝隐形落脚线画板")
        }

        try {
            wm.addView(container, lp)
            root = container
        } catch (e: Exception) {
            Log.w(Pages.TAG, "LedgeEditorOverlay open failed", e)
        }
    }

    private fun syncToolbar() {
        val isFlat = (drawKind == ScreenLedge.KIND_FLAT)
        flatBtn?.apply {
            setTextColor(if (isFlat) Color.WHITE else Color.parseColor("#6E5845"))
            background = pillBg(if (isFlat) Color.parseColor("#C67D4B") else Color.parseColor("#EFE5D6"), 0, 99)
        }
        slideBtn?.apply {
            setTextColor(if (!isFlat) Color.WHITE else Color.parseColor("#6E5845"))
            background = pillBg(if (!isFlat) Color.parseColor("#D98236") else Color.parseColor("#EFE5D6"), 0, 99)
        }
        scopeBtn?.text = if (scopeAppPkg.isEmpty()) "🌐 生效：所有界面" else "📱 生效：$scopeAppLabel"

        val visible = LedgeStore.activeForApp(Prefs(context), detectedAppPkg)
        val countStr = "当前 ${visible.size} 条"
        statusHint?.text = if (isFlat) {
            "$countStr · 横划画隐形落脚线 · 轻点线段可删 · 完成后隐身"
        } else {
            "$countStr · 斜划画隐形滑梯（高→低滑动）· 轻点线段可删"
        }
    }

    fun close() {
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        canvasView = null
        flatBtn = null
        slideBtn = null
        scopeBtn = null
        statusHint = null
        onDone()
    }

    @SuppressLint("ClickableViewAccessibility")
    private inner class EditorCanvasView(ctx: Context) : View(ctx) {
        private var ledges: List<ScreenLedge> = emptyList()
        private var drawing = false
        private var startX = 0f
        private var startY = 0f
        private var endX = 0f
        private var endY = 0f
        private val winLoc = IntArray(2)

        private val scrimPaint = Paint().apply {
            color = Color.parseColor("#2A22180E")
        }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1AFFFBF4")
            strokeWidth = dpf(1f)
        }
        private val lineGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dpf(8f)
            color = Color.parseColor("#77FFFBF4")
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dpf(3.8f)
        }
        private val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dpf(4.2f)
            pathEffect = DashPathEffect(floatArrayOf(dpf(12f), dpf(8f)), 0f)
        }
        private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val tagBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#D9352B22")
        }
        private val tagTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dpf(11f)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = dpf(2.2f)
        }

        fun reload() {
            ledges = LedgeStore.activeForApp(Prefs(context), detectedAppPkg)
            invalidate()
        }

        private fun computePreviewEndpoints(ax: Float, ay: Float, bx: Float, by: Float): Pair<Pair<Float, Float>, Pair<Float, Float>> {
            val clampedAx = ax.coerceIn(safeArea.left + dpf(8f), safeArea.right - dpf(8f))
            val clampedBx = bx.coerceIn(safeArea.left + dpf(8f), safeArea.right - dpf(8f))
            val clampedAy = ay.coerceIn(safeArea.top + dpf(92f), safeArea.bottom - dpf(32f))
            val clampedBy = by.coerceIn(safeArea.top + dpf(92f), safeArea.bottom - dpf(32f))
            if (drawKind == ScreenLedge.KIND_FLAT) {
                val midY = (clampedAy + clampedBy) * 0.5f
                return (clampedAx to midY) to (clampedBx to midY)
            }
            // Slide: keep slope comfortable (14°..52°) so she slides smoothly!
            val dx = clampedBx - clampedAx
            val absDx = abs(dx).coerceAtLeast(dpf(24f))
            val minDy = absDx * tan(Math.toRadians(14.0)).toFloat()
            val maxDy = absDx * tan(Math.toRadians(52.0)).toFloat()
            val rawDy = clampedBy - clampedAy
            val signY = if (rawDy >= 0f) 1f else -1f
            val clampedDy = abs(rawDy).coerceIn(minDy, maxDy) * signY
            val finalBy = (clampedAy + clampedDy).coerceIn(safeArea.top + dpf(92f), safeArea.bottom - dpf(32f))
            return (clampedAx to clampedAy) to (clampedBx to finalBy)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            getLocationOnScreen(winLoc)
            val sx = event.x + winLoc[0]
            val sy = event.y + winLoc[1]
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = sx
                    startY = sy
                    endX = sx
                    endY = sy
                    drawing = true
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    endX = sx
                    endY = sy
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    drawing = false
                    val dist = hypot(endX - startX, endY - startY)
                    if (dist < dpf(38f)) {
                        // Tap: delete nearest ledge within 26dp!
                        val hit = ledges.minByOrNull { it.distanceToPointPx(sx, sy, safeArea) }
                        if (hit != null && hit.distanceToPointPx(sx, sy, safeArea) <= dpf(28f)) {
                            LedgeStore.remove(Prefs(context), hit.id)
                            reload()
                            syncToolbar()
                            Toast.makeText(context, "已删掉这条隐形线", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val (p1, p2) = computePreviewEndpoints(startX, startY, endX, endY)
                        val w = safeArea.width().coerceAtLeast(1).toFloat()
                        val h = safeArea.height().coerceAtLeast(1).toFloat()
                        val nx1 = (p1.first - safeArea.left) / w
                        val ny1 = (p1.second - safeArea.top) / h
                        val nx2 = (p2.first - safeArea.left) / w
                        val ny2 = (p2.second - safeArea.top) / h
                        if (abs(nx2 - nx1) >= 0.08f) {
                            val actualKind = if (drawKind == ScreenLedge.KIND_SLIDE && abs(ny2 - ny1) >= 0.025f) {
                                ScreenLedge.KIND_SLIDE
                            } else {
                                ScreenLedge.KIND_FLAT
                            }
                            val ledge = ScreenLedge.normalized(
                                ax = nx1,
                                ay = ny1,
                                bx = nx2,
                                by = ny2,
                                kind = actualKind,
                                appPkg = scopeAppPkg,
                                appLabel = if (scopeAppPkg.isEmpty()) "" else detectedAppLabel,
                            )
                            LedgeStore.add(Prefs(context), ledge)
                            reload()
                            syncToolbar()
                        }
                    }
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    drawing = false
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

            getLocationOnScreen(winLoc)
            canvas.save()
            canvas.translate(-winLoc[0].toFloat(), -winLoc[1].toFloat())

            // Faint subtle horizontal guide lines so aligning shelves is effortless
            val stepY = safeArea.height() / 8f
            for (i in 1..7) {
                val y = safeArea.top + i * stepY
                canvas.drawLine(safeArea.left.toFloat(), y, safeArea.right.toFloat(), y, gridPaint)
            }

            for (l in ledges) {
                drawSegment(
                    canvas,
                    l.px1(safeArea),
                    l.py1(safeArea),
                    l.px2(safeArea),
                    l.py2(safeArea),
                    isSlide = l.isSlide,
                    label = buildString {
                        append(if (l.isSlide) "滑梯" else "落脚线")
                        if (l.appPkg.isNotEmpty()) append(" · ${l.appLabel.ifBlank { "本应用" }}")
                    },
                    isPreview = false,
                )
            }

            if (drawing && hypot(endX - startX, endY - startY) >= dpf(24f)) {
                val (p1, p2) = computePreviewEndpoints(startX, startY, endX, endY)
                val deg = abs(Math.toDegrees(atan2((p2.second - p1.second).toDouble(), abs(p2.first - p1.first).coerceAtLeast(1f).toDouble()))).roundToInt()
                val label = if (drawKind == ScreenLedge.KIND_SLIDE) "松手放置滑梯 ($deg°)" else "松手放置水平落脚线"
                drawSegment(canvas, p1.first, p1.second, p2.first, p2.second, drawKind == ScreenLedge.KIND_SLIDE, label, isPreview = true)
            }
            canvas.restore()
        }

        private fun drawSegment(
            canvas: Canvas,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            isSlide: Boolean,
            label: String,
            isPreview: Boolean,
        ) {
            val col = Color.parseColor(if (isSlide) "#E68A39" else "#C67D4B")
            canvas.drawLine(x1, y1, x2, y2, lineGlow)
            if (isPreview) {
                previewPaint.color = col
                canvas.drawLine(x1, y1, x2, y2, previewPaint)
            } else {
                linePaint.color = col
                canvas.drawLine(x1, y1, x2, y2, linePaint)
            }
            capPaint.color = col
            canvas.drawCircle(x1, y1, dpf(5f), capPaint)
            canvas.drawCircle(x2, y2, dpf(5f), capPaint)

            if (isSlide) {
                val leftX = if (x1 <= x2) x1 else x2
                val leftY = if (x1 <= x2) y1 else y2
                val rightX = if (x1 <= x2) x2 else x1
                val rightY = if (x1 <= x2) y2 else y1
                val dir = if (rightY >= leftY) 1 else -1
                val ang = atan2(rightY - leftY, (rightX - leftX).coerceAtLeast(1f))
                val vx = cos(ang) * dir
                val vy = sin(ang) * dir
                val nx = -vy
                val ny = vx
                arrowPaint.color = Color.WHITE
                val sz = dpf(6f)
                for (t in floatArrayOf(0.28f, 0.50f, 0.72f)) {
                    val cx = leftX + (rightX - leftX) * t
                    val cy = leftY + (rightY - leftY) * t - dpf(9f)
                    val tipX = cx + vx * sz
                    val tipY = cy + vy * sz
                    canvas.drawLine(tipX - vx * sz + nx * sz * 0.65f, tipY - vy * sz + ny * sz * 0.65f, tipX, tipY, arrowPaint)
                    canvas.drawLine(tipX - vx * sz - nx * sz * 0.65f, tipY - vy * sz - ny * sz * 0.65f, tipX, tipY, arrowPaint)
                }
            }

            // Crisp pill label right above segment midpoint
            val mx = (x1 + x2) * 0.5f
            val my = (y1 + y2) * 0.5f - dpf(16f)
            val tw = tagTextPaint.measureText(label) + dpf(16f)
            val th = dpf(20f)
            canvas.drawRoundRect(mx - tw / 2f, my - th / 2f, mx + tw / 2f, my + th / 2f, dpf(10f), dpf(10f), tagBgPaint)
            canvas.drawText(label, mx, my + dpf(4f), tagTextPaint)
        }
    }
}
