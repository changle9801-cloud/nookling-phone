package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Redesigned warm studio-paper floating chat card rendered over the current app:
 * - Warm cream translucent shell, centered drag-handle pill, circular avatar emblem with live mood dot + mood chip
 * - Crisp asymmetric chat bubbles inside a soft warm parchment well
 * - In-memory rounded screenshot thumbnail preview whenever 👁️ Eye look is triggered
 * - One-tap quick action chips (👁️ 瞄眼屏幕 / 🏃 逛屏互动 / 🫧 吹泡泡) & switch to lightweight bubble-chat mode
 */
class ChatOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onEyeRequested: () -> Unit,
    private val onScreenInteractRequested: () -> Unit,
    private val onToggleActiveWatch: () -> Boolean,
    private val onBubbleModeRequested: () -> Unit,
    private val onBlowBubblesRequested: () -> Unit,
    private val onLocalCommand: ((String) -> String?)? = null,
    private val onCompanionStyleChanged: ((String) -> Unit)? = null,
    private val onReplyShown: (String) -> Unit,
    private val onClosed: () -> Unit,
) {
    private var root: LinearLayout? = null
    private var contextBadge: TextView? = null
    private var moodBadge: TextView? = null
    private var moodDot: View? = null
    private var messageBox: LinearLayout? = null
    private var scroll: ScrollView? = null
    private var input: EditText? = null
    private var sendBtn: TextView? = null
    private var eyeBtn: TextView? = null
    private var styleBarWrap: LinearLayout? = null
    private var stylePills: MutableMap<String, TextView> = mutableMapOf()
    private var rememberStyleBtn: TextView? = null
    private var rememberStyleChecked = false
    private var latestApp: AppUsageInfo? = null
    private var pendingPhysicalNote: String = ""
    private var busy = false

    val isOpen: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun roundedBg(fill: Int, stroke: Int = 0, radiusDp: Int = 16, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(strokeDp), stroke)
        }

    private fun bubbleBg(isUser: Boolean): GradientDrawable = GradientDrawable().apply {
        if (isUser) {
            orientation = GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(Color.parseColor("#D48854"), Color.parseColor("#BE713E"))
            cornerRadii = floatArrayOf(
                dp(18).toFloat(), dp(18).toFloat(),
                dp(18).toFloat(), dp(18).toFloat(),
                dp(5).toFloat(), dp(5).toFloat(),
                dp(18).toFloat(), dp(18).toFloat(),
            )
        } else {
            setColor(Color.parseColor("#FFFFFF"))
            setStroke(dp(1), Color.parseColor("#1F8C6239"))
            cornerRadii = floatArrayOf(
                dp(18).toFloat(), dp(18).toFloat(),
                dp(18).toFloat(), dp(18).toFloat(),
                dp(18).toFloat(), dp(18).toFloat(),
                dp(5).toFloat(), dp(5).toFloat(),
            )
        }
    }

    private fun moodColor(): Int = when (HerMood.current()) {
        "happy" -> Color.parseColor("#E7A43E")
        "excited" -> Color.parseColor("#E06E4B")
        "shy" -> Color.parseColor("#E07A93")
        "sleepy" -> Color.parseColor("#8A98B5")
        "sulky" -> Color.parseColor("#D95B43")
        "surprised" -> Color.parseColor("#D98C36")
        "sad" -> Color.parseColor("#6F9BD1")
        "cozy" -> Color.parseColor("#6BB38E")
        else -> Color.parseColor("#58A677")
    }

    fun open(appInfo: AppUsageInfo?, autoScreenshotBase64: String? = null, physicalNote: String = "") {
        latestApp = appInfo
        pendingPhysicalNote = physicalNote
        if (root == null) createView()
        updateHeader(appInfo)
        renderHistory()
        if (!autoScreenshotBase64.isNullOrEmpty()) {
            send("", autoScreenshotBase64)
        }
    }

    fun dismiss() {
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        contextBadge = null
        moodBadge = null
        moodDot = null
        messageBox = null
        scroll = null
        input = null
        sendBtn = null
        eyeBtn = null
        styleBarWrap = null
        stylePills.clear()
        rememberStyleBtn = null
        rememberStyleChecked = false
        busy = false
        onClosed()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createView() {
        val prefs = Prefs(context)
        val dm = context.resources.displayMetrics
        val cardW = (dm.widthPixels - dp(20)).coerceAtMost(dp(430))
        val cardH = (dm.heightPixels * 0.50f).roundToInt().coerceIn(dp(300), dp(470))

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Color.parseColor("#FCFFFBF5"), Color.parseColor("#2E8C6239"), 26)
            elevation = dp(16).toFloat()
            setPadding(dp(14), dp(8), dp(14), dp(12))
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
        }

        // Subtle drag handle at top (tap to collapse)
        val handleWrap = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            setOnClickListener { dismiss() }
        }
        handleWrap.addView(
            View(context).apply {
                background = roundedBg(Color.parseColor("#3360442A"), 0, 99)
                layoutParams = FrameLayout.LayoutParams(dp(38), dp(4), Gravity.CENTER_HORIZONTAL)
            },
        )
        container.addView(handleWrap)

        // Header row: Avatar + Name + Mood Chip + App Context + Pill Actions
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        }

        val avatarWrap = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) }
        }
        val thumbBmp = runCatching {
            context.assets.open("web/thumbs/${prefs.characterModel}.jpg").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        val avatarRing = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                orientation = GradientDrawable.Orientation.TL_BR
                colors = when (prefs.characterModel) {
                    Prefs.MODEL_GEMINI_CAT -> intArrayOf(Color.parseColor("#6E8CFF"), Color.parseColor("#B678F2"))
                    Prefs.MODEL_QWEN_GOTH -> intArrayOf(Color.parseColor("#9B6BF2"), Color.parseColor("#472C66"))
                    Prefs.MODEL_DEEPSEEK_WHALE -> intArrayOf(Color.parseColor("#3B7BF2"), Color.parseColor("#5CC6E8"))
                    Prefs.MODEL_GPT_DRAGON -> intArrayOf(Color.parseColor("#5DA863"), Color.parseColor("#8CD7B1"))
                    Prefs.MODEL_HOME_CODEX -> intArrayOf(Color.parseColor("#2B3A44"), Color.parseColor("#2FB5C8"))
                    Prefs.MODEL_HOME_CODEX_DRAGON -> intArrayOf(Color.parseColor("#B9A8E8"), Color.parseColor("#7A68C2"))
                    Prefs.MODEL_HOME_GROK -> intArrayOf(Color.parseColor("#C9C4C6"), Color.parseColor("#C8323C"))
                    Prefs.MODEL_HOME_GROK_BLONDE -> intArrayOf(Color.parseColor("#EBD3B5"), Color.parseColor("#6B3FA0"))
                    Prefs.MODEL_HOME_DEEPSEEK -> intArrayOf(Color.parseColor("#9CC8F2"), Color.parseColor("#3B6FC8"))
                    else -> intArrayOf(Color.parseColor("#E5A26B"), Color.parseColor("#C27642"))
                }
            }
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER)
        }
        if (thumbBmp != null) {
            val img = ImageView(context).apply {
                setImageBitmap(thumbBmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                clipToOutline = true
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
            }
            avatarRing.addView(img)
        } else {
            val avatarCircle = TextView(context).apply {
                text = prefs.herName.take(1).ifBlank { "窝" }
                textSize = 16f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
            }
            avatarRing.addView(avatarCircle)
        }
        val dot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(moodColor())
                setStroke(dp(2), Color.parseColor("#FFFBF5"))
            }
            layoutParams = FrameLayout.LayoutParams(dp(12), dp(12), Gravity.END or Gravity.BOTTOM)
        }
        avatarWrap.addView(avatarRing)
        avatarWrap.addView(dot)

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = prefs.herName
            textSize = 15.5f
            setTextColor(Color.parseColor("#2F241B"))
            paint.isFakeBoldText = true
        }
        val moodPill = TextView(context).apply {
            text = HerMood.currentLabelZh()
            textSize = 10.5f
            setTextColor(Color.parseColor("#9A5B2C"))
            paint.isFakeBoldText = true
            background = roundedBg(Color.parseColor("#F5E6D3"), 0, 99)
            setPadding(dp(7), dp(2), dp(7), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6) }
        }
        nameRow.addView(title)
        nameRow.addView(moodPill)

        val badge = TextView(context).apply {
            textSize = 11.5f
            setTextColor(Color.parseColor("#8A7664"))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
        }
        titleCol.addView(nameRow)
        titleCol.addView(badge)

        val eye = TextView(context).apply {
            text = "👁️"
            textSize = 15f
            gravity = Gravity.CENTER
            background = roundedBg(Color.parseColor("#FBE8D0"), Color.parseColor("#55C67D4B"), 99)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) }
            visibility = if (prefs.eyeEnabled) View.VISIBLE else View.GONE
            setOnClickListener {
                if (!busy) onEyeRequested()
            }
        }
        val bubbleMode = TextView(context).apply {
            text = "气泡"
            textSize = 11.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6E5845"))
            background = roundedBg(Color.parseColor("#F2E8D9"), 0, 99)
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(34),
            ).apply { marginStart = dp(6) }
            setOnClickListener {
                dismiss()
                onBubbleModeRequested()
            }
        }
        val close = TextView(context).apply {
            text = "✕"
            textSize = 13f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7A6858"))
            background = roundedBg(Color.parseColor("#EFE5D6"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) }
            setOnClickListener { dismiss() }
        }

        header.addView(avatarWrap)
        header.addView(titleCol)
        header.addView(eye)
        header.addView(bubbleMode)
        header.addView(close)
        container.addView(header)

        // Messages inside a soft warm parchment well
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val sv = ScrollView(context).apply {
            background = roundedBg(Color.parseColor("#F6EFE4"), Color.parseColor("#1860442A"), 18)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(box)
        }
        container.addView(sv)

        // Quick action chips row
        val chipRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(6)
            }
        }
        fun addQuickChip(label: String, onClick: () -> Unit) {
            val chip = TextView(context).apply {
                text = label
                textSize = 11.5f
                setTextColor(Color.parseColor("#6E5640"))
                paint.isFakeBoldText = true
                background = roundedBg(Color.parseColor("#F7EFE3"), Color.parseColor("#2A8C6239"), 99)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(6) }
                setOnClickListener { onClick() }
            }
            chipRow.addView(chip)
        }
        if (prefs.eyeEnabled) {
            addQuickChip("👁️ 瞄眼屏幕") { if (!busy) onEyeRequested() }
            val watchChip = TextView(context).apply {
                textSize = 11.5f
                paint.isFakeBoldText = true
                setPadding(dp(10), dp(5), dp(10), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(6) }
            }
            fun styleWatchChip(on: Boolean) {
                watchChip.text = if (on) "👀 陪刷中" else "👀 陪刷关"
                watchChip.setTextColor(Color.parseColor(if (on) "#8F4E1E" else "#7E6D5D"))
                watchChip.background = roundedBg(
                    Color.parseColor(if (on) "#FBE5C8" else "#F2E9DC"),
                    Color.parseColor(if (on) "#77C67D4B" else "#2A8C6239"),
                    99,
                )
            }
            styleWatchChip(prefs.activeWatchEnabled)
            watchChip.setOnClickListener {
                val nowOn = onToggleActiveWatch()
                styleWatchChip(nowOn)
            }
            chipRow.addView(watchChip)
            addQuickChip("🏃 跑屏互动") {
                if (!busy) {
                    dismiss()
                    onScreenInteractRequested()
                }
            }
        }
        addQuickChip("🫧 吹泡泡") {
            dismiss()
            onBlowBubblesRequested()
        }
        addQuickChip("💗 陪伴方式") {
            val wrap = styleBarWrap ?: return@addQuickChip
            wrap.visibility = if (wrap.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            refreshStylePills()
        }
        container.addView(chipRow)

        // Module 05 · Optional skippable 5-mode companion style bar (revealed on explicit emotion or tap)
        val styleWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Color.parseColor("#FDF6EC"), Color.parseColor("#2A8C6239"), 16)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
        }
        val styleTopRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(5) }
        }
        val styleTitle = TextView(context).apply {
            text = "现在想让我怎么陪你？（可跳过）"
            textSize = 11f
            setTextColor(Color.parseColor("#7D644E"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val remBtn = TextView(context).apply {
            text = "○ 记住下次"
            textSize = 10.5f
            setTextColor(Color.parseColor("#8D735C"))
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                rememberStyleChecked = !rememberStyleChecked
                refreshStylePills()
                val cur = RapportStore.sessionStyle
                if (rememberStyleChecked && cur.isNotEmpty()) {
                    RapportStore.rememberCompanionStyle(MemoryStore.get(context), cur)
                    addSysPill("已记住你偏好的陪伴方式（可在记忆本→习惯里随时改掉）")
                    scrollToBottom()
                }
            }
        }
        val skipStyleBtn = TextView(context).apply {
            text = "收起"
            textSize = 10.5f
            setTextColor(Color.parseColor("#9B8572"))
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { styleWrap.visibility = View.GONE }
        }
        styleTopRow.addView(styleTitle)
        styleTopRow.addView(remBtn)
        styleTopRow.addView(skipStyleBtn)
        styleWrap.addView(styleTopRow)

        val styleHScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val styleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        stylePills.clear()
        for (spec in RapportStore.COMPANION_STYLES) {
            val pill = TextView(context).apply {
                text = "${spec.emoji} ${spec.label}"
                textSize = 11.5f
                paint.isFakeBoldText = true
                setPadding(dp(10), dp(5), dp(10), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    selectCompanionStyle(spec.id)
                }
            }
            stylePills[spec.id] = pill
            styleRow.addView(pill)
        }
        styleHScroll.addView(styleRow)
        styleWrap.addView(styleHScroll)
        container.addView(styleWrap)
        styleBarWrap = styleWrap
        rememberStyleBtn = remBtn
        refreshStylePills()

        // Sleek capsule composer
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(Color.WHITE, Color.parseColor("#328C6239"), 24)
            setPadding(dp(12), dp(5), dp(5), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val edit = EditText(context).apply {
            hint = "和${prefs.herName}聊两句…"
            textSize = 14f
            setTextColor(Color.parseColor("#2F241B"))
            setHintTextColor(Color.parseColor("#A08E7D"))
            background = null
            setPadding(dp(2), dp(6), dp(6), dp(6))
            maxLines = 3
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btn = TextView(context).apply {
            text = "↑"
            textSize = 17f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#C67D4B"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginStart = dp(6) }
        }
        btn.setOnClickListener {
            val txt = edit.text.toString().trim()
            if (txt.isNotEmpty() && !busy) {
                edit.setText("")
                send(txt, null)
            }
        }
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                btn.performClick()
                true
            } else {
                false
            }
        }
        bar.addView(edit)
        bar.addView(btn)
        container.addView(bar)

        val lp = WindowManager.LayoutParams(
            cardW,
            cardH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(16)
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            setTitle("小窝聊天")
        }

        try {
            wm.addView(container, lp)
            root = container
            contextBadge = badge
            moodBadge = moodPill
            moodDot = dot
            messageBox = box
            scroll = sv
            input = edit
            sendBtn = btn
            eyeBtn = eye

            container.alpha = 0f
            container.translationY = dp(20).toFloat()
            container.animate().alpha(1f).translationY(0f).setDuration(190).start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "failed to open ChatOverlay", e)
        }
    }

    private fun updateHeader(appInfo: AppUsageInfo?) {
        val badge = contextBadge ?: return
        badge.text = when {
            appInfo == null -> "在屏幕上陪你聊天"
            appInfo.isSensitive -> "当前在隐私应用（不记录内容）"
            AppTracker.isLauncher(appInfo.packageName) -> "当前在手机桌面"
            else -> appInfo.summary()
        }
        moodBadge?.text = HerMood.currentLabelZh()
        moodDot?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(moodColor())
            setStroke(dp(2), Color.parseColor("#FFFBF5"))
        }
        eyeBtn?.visibility = if (Prefs(context).eyeEnabled) View.VISIBLE else View.GONE
    }

    private fun dayLabel(atMs: Long): String {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { timeInMillis = atMs }
        val sameYear = now.get(Calendar.YEAR) == cal.get(Calendar.YEAR)
        val dayDiff = now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR)
        return when {
            sameYear && dayDiff == 0 -> "今天"
            sameYear && dayDiff == 1 -> "昨天"
            sameYear -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(atMs))
            else -> SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(atMs))
        }
    }

    private fun timeLabel(atMs: Long): String =
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(atMs))

    private fun renderHistory() {
        val box = messageBox ?: return
        box.removeAllViews()
        val store = MemoryStore.get(context)
        val recent = store.recentMessages(60)
        val total = store.totalMessageCount()
        if (recent.isEmpty()) {
            addSysPill("点「👁️ 瞄眼屏幕」让她凑过来瞧一眼，或直接打字聊~")
        } else {
            if (total > recent.size) {
                addSysPill("已显示最近 ${recent.size} / $total 条对话（去小家「💬 聊聊」可翻全部）")
            }
            var lastDay = ""
            var lastStamp = 0L
            for (m in recent) {
                val dl = dayLabel(m.at)
                if (dl != lastDay || m.at - lastStamp > 20 * 60_000L) {
                    addSysPill(if (dl != lastDay) "$dl · ${timeLabel(m.at)}" else timeLabel(m.at))
                    lastDay = dl
                }
                lastStamp = m.at
                if (m.role == "user") {
                    if (m.text == "（凑过来瞄了眼屏幕）") addSysPill("👀 凑过来瞄了眼屏幕")
                    else addUserBubble(m.text)
                } else {
                    val lines = m.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    lines.forEachIndexed { i, line -> addHerBubble(line, showAvatar = i == 0) }
                }
            }
        }
        scrollToBottom()
    }

    private fun send(text: String, screenshotBase64: String?) {
        busy = true
        sendBtn?.alpha = 0.45f
        if (!screenshotBase64.isNullOrEmpty()) {
            addScreenshotPreview(screenshotBase64)
        }
        if (text.isNotEmpty()) {
            addUserBubble(text)
            if (screenshotBase64.isNullOrEmpty()) {
                val switchedStyle = RapportStore.detectCompanionStyleSwitch(text)
                if (switchedStyle != null) {
                    RapportStore.setSessionStyle(switchedStyle)
                    if (rememberStyleChecked) {
                        RapportStore.rememberCompanionStyle(MemoryStore.get(context), switchedStyle)
                    }
                    refreshStylePills()
                    onCompanionStyleChanged?.invoke(switchedStyle)
                    if (switchedStyle == RapportStore.STYLE_QUIET) {
                        val store = MemoryStore.get(context)
                        store.addMessage("user", text, latestApp?.appName ?: "", false)
                        val quietReply = "好，我就安静坐在旁边陪着你，有需要再叫我"
                        store.addMessage("assistant", quietReply, latestApp?.appName ?: "", false)
                        busy = false
                        sendBtn?.alpha = 1f
                        updateHeader(latestApp)
                        addHerBubble(quietReply, showAvatar = true)
                        onReplyShown(quietReply)
                        scrollToBottom()
                        return
                    }
                } else if (RapportStore.detectExplicitEmotion(text)) {
                    styleBarWrap?.visibility = View.VISIBLE
                    refreshStylePills()
                }
                val localReply = onLocalCommand?.invoke(text)
                if (!localReply.isNullOrBlank()) {
                    busy = false
                    sendBtn?.alpha = 1f
                    updateHeader(latestApp)
                    addHerBubble(localReply, showAvatar = true)
                    onReplyShown(localReply)
                    scrollToBottom()
                    return
                }
            }
        }
        val thinking = addSysPill(if (!screenshotBase64.isNullOrEmpty()) "正凑过来瞧屏幕…" else "${Prefs(context).herName}正在打字…")
        scrollToBottom()

        val note = pendingPhysicalNote
        pendingPhysicalNote = ""
        Brain.chat(context, text, latestApp, screenshotBase64, physicalNote = note) { reply, isError ->
            busy = false
            sendBtn?.alpha = 1f
            messageBox?.removeView(thinking)
            updateHeader(latestApp)
            if (isError) {
                addSysPill(reply)
            } else {
                val lines = reply.lines().map { it.trim() }.filter { it.isNotEmpty() }
                lines.forEachIndexed { i, line -> addHerBubble(line, showAvatar = i == 0) }
                onReplyShown(lines.firstOrNull() ?: reply)
            }
            scrollToBottom()
        }
    }

    private fun addScreenshotPreview(base64: String) {
        val box = messageBox ?: return
        val bmp = decodeThumbnail(base64)
        if (bmp == null) {
            addSysPill("👀 凑过来瞄了眼屏幕")
            return
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(Color.parseColor("#FFFDF9"), Color.parseColor("#2A8C6239"), 14)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.END
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
        }
        val img = ImageView(context).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = roundedBg(Color.parseColor("#EDE3D4"), 0, 10)
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(148))
        }
        val cap = TextView(context).apply {
            text = "👀 刚瞄了眼屏幕（不落盘）"
            textSize = 10.5f
            setTextColor(Color.parseColor("#8D7865"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        card.addView(img)
        card.addView(cap)
        box.addView(card)
    }

    private fun decodeThumbnail(base64: String): Bitmap? = runCatching {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private fun addUserBubble(text: String) {
        val box = messageBox ?: return
        val tv = TextView(context).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(Color.WHITE)
            setLineSpacing(dp(2).toFloat(), 1f)
            background = bubbleBg(isUser = true)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxWidth = dp(264)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.END
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
        }
        box.addView(tv)
    }

    private fun addHerBubble(text: String, showAvatar: Boolean) {
        val box = messageBox ?: return
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.START
                topMargin = dp(3)
                bottomMargin = dp(4)
            }
        }
        val avatar = TextView(context).apply {
            this.text = Prefs(context).herName.take(1).ifBlank { "窝" }
            textSize = 10f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(Color.parseColor("#E5A26B"), Color.parseColor("#C27642"))
            }
            visibility = if (showAvatar) View.VISIBLE else View.INVISIBLE
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply {
                marginEnd = dp(6)
                bottomMargin = dp(2)
            }
        }
        val tv = TextView(context).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(Color.parseColor("#352B22"))
            setLineSpacing(dp(2).toFloat(), 1f)
            background = bubbleBg(isUser = false)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            maxWidth = dp(254)
        }
        row.addView(avatar)
        row.addView(tv)
        box.addView(row)
    }

    private fun addSysPill(text: String): View {
        val box = messageBox ?: return View(context)
        val tv = TextView(context).apply {
            this.text = text
            textSize = 11.5f
            setTextColor(Color.parseColor("#8A7766"))
            background = roundedBg(Color.parseColor("#EFE5D6"), 0, 99)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(5)
                bottomMargin = dp(5)
            }
        }
        box.addView(tv)
        return tv
    }

    private fun selectCompanionStyle(styleId: String) {
        val spec = RapportStore.styleById(styleId) ?: return
        RapportStore.setSessionStyle(styleId)
        if (rememberStyleChecked) {
            RapportStore.rememberCompanionStyle(MemoryStore.get(context), styleId)
        }
        refreshStylePills()
        onCompanionStyleChanged?.invoke(styleId)
        val line = when (styleId) {
            RapportStore.STYLE_LISTEN -> "好，我专心听你说，不插嘴也不急着出主意"
            RapportStore.STYLE_QUIET -> "嗯，我就在旁边安安静静坐着陪你"
            RapportStore.STYLE_CHEER -> "交给我啦，今天专门负责把你逗笑 ✨"
            RapportStore.STYLE_ADVISE -> "嗯！把卡住的地方告诉我，我们一起想办法"
            else -> "我就暖暖地待在你旁边陪着你呀"
        }
        addSysPill("已切换本次陪伴：${spec.emoji} ${spec.label}（${spec.shortHint}）")
        addHerBubble(line, showAvatar = true)
        onReplyShown(line)
        scrollToBottom()
    }

    private fun refreshStylePills() {
        val active = RapportStore.activeCompanionStyle(MemoryStore.get(context))
        for ((id, tv) in stylePills) {
            val sel = id == active
            tv.setTextColor(Color.parseColor(if (sel) "#FFFFFF" else "#6E5640"))
            tv.background = roundedBg(
                Color.parseColor(if (sel) "#C67D4B" else "#F4EAE0"),
                Color.parseColor(if (sel) "#C67D4B" else "#2A8C6239"),
                99,
            )
        }
        rememberStyleBtn?.apply {
            text = if (rememberStyleChecked) "● 记住下次" else "○ 记住下次"
            setTextColor(Color.parseColor(if (rememberStyleChecked) "#B5622B" else "#8D735C"))
        }
    }

    private fun scrollToBottom() {
        scroll?.post { scroll?.fullScroll(View.FOCUS_DOWN) }
    }
}
