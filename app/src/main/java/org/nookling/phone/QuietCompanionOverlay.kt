package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Floating warm studio-paper control sheet for Silent Companion Mode ("安静陪伴") and per-app / global
 * Favorite Seats ("专属座位"). Works 100% offline, with ZERO API calls and WITHOUT screen-reading permission!
 */
class QuietCompanionOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onToggleQuiet: (Boolean) -> Unit,
    private val onSelectScene: (String) -> Unit,
    private val onPinAppSeat: () -> Unit,
    private val onPinGlobalSeat: () -> Unit,
    private val onGoToSeat: (FavoriteSeat) -> Unit,
    private val onRemoveSeat: (String) -> Unit,
    private val onOpenLedgeEditor: () -> Unit,
    private val onClosed: () -> Unit,
) {
    data class SheetState(
        val quietActive: Boolean,
        val currentSceneId: String,
        val onFlatLedge: Boolean,
        val currentAppPkg: String,
        val currentAppLabel: String,
        val activeSeatPkg: String,
        val savedSeats: List<FavoriteSeat>,
    )

    private var root: LinearLayout? = null
    private var stateProvider: (() -> SheetState)? = null

    val isOpen: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun roundedBg(fill: Int, stroke: Int = 0, strokeDp: Int = 1, radiusDp: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(strokeDp), stroke)
        }

    fun open(provider: () -> SheetState) {
        stateProvider = provider
        rebuildView(provider())
    }

    fun refresh() {
        val prov = stateProvider ?: return
        if (root != null) {
            rebuildView(prov())
        }
    }

    fun dismiss(notifyClosed: Boolean = true) {
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        if (notifyClosed) onClosed()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildView(state: SheetState) {
        val hadView = root != null
        root?.let { runCatching { wm.removeView(it) } }
        root = null

        val dm = context.resources.displayMetrics
        val cardW = (dm.widthPixels - dp(24)).coerceAtMost(dp(384))
        val maxCardH = (dm.heightPixels * 0.78f).roundToInt()

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                fill = Color.parseColor("#FCFFFBF5"),
                stroke = Color.parseColor("#338C6239"),
                strokeDp = 1,
                radiusDp = 24,
            )
            elevation = dp(12).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
        }

        // ---- Header ----
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "安静陪伴与专属座位"
            textSize = 15.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#352B22"))
        }
        val badge = TextView(context).apply {
            text = if (state.quietActive) "安静陪伴中" else "常规互动"
            textSize = 11f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor(if (state.quietActive) "#2D7A58" else "#7E6C5D"))
            background = roundedBg(
                fill = Color.parseColor(if (state.quietActive) "#E6F6EE" else "#F2E9DC"),
                stroke = Color.parseColor(if (state.quietActive) "#55429E74" else "#2260442A"),
                radiusDp = 99,
            )
            setPadding(dp(8), dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
        }
        titleRow.addView(title)
        titleRow.addView(badge)

        val subtitle = TextView(context).apply {
            text = "留她在屏幕上陪着你，暂停搭话、看屏与邀约，退出后不补发"
            textSize = 11.5f
            setTextColor(Color.parseColor("#7E6C5D"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
        }
        titleCol.addView(titleRow)
        titleCol.addView(subtitle)

        val closeBtn = TextView(context).apply {
            text = "✕"
            textSize = 13f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7E6C5D"))
            background = roundedBg(Color.parseColor("#EFE5D6"), radiusDp = 99)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
            setOnClickListener { dismiss() }
        }
        header.addView(titleCol)
        header.addView(closeBtn)
        outer.addView(header)

        // Scrollable content body so small screens or many seats never clip
        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // ---- Master Quiet Mode Toggle Button ----
        val toggleBtn = TextView(context).apply {
            text = if (state.quietActive) "🔔 退出安静陪伴（直接恢复，不补发旧消息）" else "🤫 开启安静陪伴（免看屏 · 0 API 消耗）"
            textSize = 13.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(if (state.quietActive) Color.parseColor("#6E543E") else Color.WHITE)
            background = roundedBg(
                fill = Color.parseColor(if (state.quietActive) "#F4E9DA" else "#4C9A76"),
                stroke = Color.parseColor(if (state.quietActive) "#55C67D4B" else "#00000000"),
                radiusDp = 14,
            )
            setPadding(dp(12), dp(11), dp(12), dp(11))
            setOnClickListener {
                onToggleQuiet(!state.quietActive)
                refresh()
            }
        }
        body.addView(toggleBtn)

        // ---- 6 Quiet Companion Scenes Grid (2 columns × 3 rows) ----
        val sceneHeader = TextView(context).apply {
            text = "选一个陪伴状态（点一下即刻切换）"
            textSize = 12f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#6B5847"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12); bottomMargin = dp(6) }
        }
        body.addView(sceneHeader)

        val scenes = SeatStore.QUIET_SCENES
        for (rowIdx in 0 until scenes.size step 2) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { if (rowIdx > 0) topMargin = dp(6) }
            }
            for (col in 0..1) {
                val spec = scenes.getOrNull(rowIdx + col) ?: continue
                val selected = state.quietActive && state.currentSceneId == spec.id
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBg(
                        fill = Color.parseColor(if (selected) "#EAF7F0" else "#FFFFFF"),
                        stroke = Color.parseColor(if (selected) "#4C9A76" else "#268C6239"),
                        strokeDp = if (selected) 2 else 1,
                        radiusDp = 13,
                    )
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (col == 1) marginStart = dp(6)
                    }
                    setOnClickListener {
                        onSelectScene(spec.id)
                        refresh()
                    }
                }
                val tTop = TextView(context).apply {
                    text = "${spec.emoji} ${spec.title}"
                    textSize = 13f
                    paint.isFakeBoldText = true
                    setTextColor(Color.parseColor(if (selected) "#236849" else "#352B22"))
                }
                val tSub = TextView(context).apply {
                    text = spec.subtitle
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#8A7665"))
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(2) }
                }
                tile.addView(tTop)
                tile.addView(tSub)
                row.addView(tile)
            }
            body.addView(row)
        }

        // ---- Favorite Seats ("专属座位") Section ----
        val seatSectionTitle = TextView(context).apply {
            text = "🪑 专属座位（下次切回此软件自动坐回原处）"
            textSize = 12f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#6B5847"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14); bottomMargin = dp(6) }
        }
        body.addView(seatSectionTitle)

        // Pin current spot card
        val pinCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                fill = Color.parseColor("#FFF6EA"),
                stroke = Color.parseColor("#44C67D4B"),
                radiusDp = 14,
            )
            setPadding(dp(11), dp(9), dp(11), dp(9))
        }
        val canBindApp = state.currentAppPkg.isNotBlank() && !AppTracker.isLauncher(state.currentAppPkg)
        val spotNote = TextView(context).apply {
            text = when {
                state.onFlatLedge && canBindApp ->
                    "她现在正停在「${state.currentAppLabel}」的一根平坦落脚线上 ✨"
                state.onFlatLedge ->
                    "她现在正停在一根平坦落脚线上，可直接记住这个座位 ✨"
                canBindApp ->
                    "可记住当前「${state.currentAppLabel}」里的位置，或先画一根落脚线再拖她上去"
                else ->
                    "拖她到任意平坦落脚线上即可设为专属座位，也可直接记住当前位置"
            }
            textSize = 11.5f
            setTextColor(Color.parseColor("#6D5642"))
        }
        pinCard.addView(spotNote)

        val pinBtnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        if (canBindApp) {
            val appSeatBtn = TextView(context).apply {
                text = "📍 设为「${state.currentAppLabel.take(8)}」座位"
                textSize = 12f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = roundedBg(Color.parseColor("#C67D4B"), radiusDp = 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
                setOnClickListener {
                    onPinAppSeat()
                    refresh()
                }
            }
            pinBtnRow.addView(appSeatBtn)
        }
        val globalSeatBtn = TextView(context).apply {
            text = "🌍 设为通用座位"
            textSize = 12f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6E543E"))
            background = roundedBg(Color.parseColor("#FFFFFF"), Color.parseColor("#55C67D4B"), radiusDp = 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (canBindApp) marginStart = dp(6)
            }
            setOnClickListener {
                onPinGlobalSeat()
                refresh()
            }
        }
        pinBtnRow.addView(globalSeatBtn)

        if (!state.onFlatLedge) {
            val drawBtn = TextView(context).apply {
                text = "✏️ 画落脚线"
                textSize = 11.5f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#5B4A3C"))
                background = roundedBg(Color.parseColor("#EFE5D6"), radiusDp = 10)
                setPadding(dp(9), dp(8), dp(9), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(6) }
                setOnClickListener {
                    dismiss(notifyClosed = false)
                    onOpenLedgeEditor()
                }
            }
            pinBtnRow.addView(drawBtn)
        }
        pinCard.addView(pinBtnRow)
        body.addView(pinCard)

        // Saved seats list
        if (state.savedSeats.isEmpty()) {
            val emptyHint = TextView(context).apply {
                text = "还没有保存专属座位。把她拖到平坦落脚线上，点「以后坐这里」就会记住~"
                textSize = 11.5f
                setTextColor(Color.parseColor("#9A8879"))
                setPadding(dp(4), dp(8), dp(4), dp(2))
            }
            body.addView(emptyHint)
        } else {
            val listBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
            }
            for (seat in state.savedSeats) {
                val sceneSpec = SeatStore.sceneById(seat.scene.ifBlank { state.currentSceneId })
                val isCurrentSeat = (seat.scopePkg == state.activeSeatPkg && (state.quietActive || seat.scopePkg.isNotBlank()))
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBg(
                        fill = Color.parseColor(if (isCurrentSeat) "#F2FAF5" else "#FFFFFF"),
                        stroke = Color.parseColor(if (isCurrentSeat) "#664C9A76" else "#228C6239"),
                        radiusDp = 12,
                    )
                    setPadding(dp(10), dp(7), dp(8), dp(7))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = dp(5) }
                }
                val infoCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val seatTitle = TextView(context).apply {
                    val icon = if (seat.isGlobal) "🌍" else "📱"
                    text = "$icon ${seat.scopeLabel}"
                    textSize = 12.5f
                    paint.isFakeBoldText = true
                    setTextColor(Color.parseColor("#352B22"))
                }
                val seatSub = TextView(context).apply {
                    val kindTxt = if (seat.ledgeId.isNotBlank()) "落脚线座位" else "底部座位"
                    text = "${sceneSpec.emoji} ${sceneSpec.title} · $kindTxt"
                    textSize = 11f
                    setTextColor(Color.parseColor("#847160"))
                }
                infoCol.addView(seatTitle)
                infoCol.addView(seatSub)

                val goBtn = TextView(context).apply {
                    text = "坐过去"
                    textSize = 11.5f
                    paint.isFakeBoldText = true
                    setTextColor(Color.parseColor("#2D7A58"))
                    background = roundedBg(Color.parseColor("#E6F6EE"), radiusDp = 8)
                    setPadding(dp(9), dp(5), dp(9), dp(5))
                    setOnClickListener {
                        onGoToSeat(seat)
                        dismiss()
                    }
                }
                val delBtn = TextView(context).apply {
                    text = "忘掉"
                    textSize = 11.5f
                    setTextColor(Color.parseColor("#A35B49"))
                    background = roundedBg(Color.parseColor("#FCECE7"), radiusDp = 8)
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { marginStart = dp(5) }
                    setOnClickListener {
                        onRemoveSeat(seat.scopePkg)
                        refresh()
                    }
                }
                row.addView(infoCol)
                row.addView(goBtn)
                row.addView(delBtn)
                listBox.addView(row)
            }
            body.addView(listBox)
        }

        bodyScroll.addView(body)
        outer.addView(bodyScroll)

        // Cap total card height cleanly so it never overflows shorter/folded displays
        outer.measure(
            View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxCardH, View.MeasureSpec.AT_MOST),
        )
        val finalH = outer.measuredHeight.coerceAtMost(maxCardH)

        val lp = WindowManager.LayoutParams(
            cardW,
            finalH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(18)
            setTitle("安静陪伴与专属座位")
        }

        try {
            wm.addView(outer, lp)
            root = outer
            if (!hadView) {
                outer.alpha = 0f
                outer.translationY = dp(18).toFloat()
                outer.animate().alpha(1f).translationY(0f).setDuration(170).start()
            }
        } catch (e: Exception) {
            Log.w(Pages.TAG, "QuietCompanionOverlay failed to open", e)
        }
    }
}
