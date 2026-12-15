package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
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
 * Decoupled native overlays for her head action orbs (44dp comfortable buttons, NEVER clipped by the tight pet
 * window!) and her comic short speech bubble (supporting both quick micro-reactions and inviting proactive
 * conversation bubbles!). Both auto-clamp within screen bounds and remove themselves completely when closed.
 */
class PetPopupsOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onEye: () -> Unit,
    private val onChat: () -> Unit,
    private val onQuiet: () -> Unit,
    private val onActivityMode: () -> Unit,
    private val onGame: () -> Unit,
    private val onFish: () -> Unit,
    private val onClean: () -> Unit,
    private val onBubble: () -> Unit,
    private val onHome: () -> Unit,
    private val onHide: () -> Unit,
    private val onSpeechTap: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    private var actionsView: LinearLayout? = null
    private var actionsParams: WindowManager.LayoutParams? = null
    private var speechContainer: LinearLayout? = null
    private var speechScrollView: ScrollView? = null
    private var speechTextView: TextView? = null
    private var speechHintView: TextView? = null
    private var speechCtaView: TextView? = null
    private var speechParams: WindowManager.LayoutParams? = null
    private var activeCtaClick: (() -> Unit)? = null
    private var activeTimeoutCb: (() -> Unit)? = null
    private var lastSpeechDurationMs: Long = 5200L
    private val hideSpeechRunnable = Runnable {
        val cb = activeTimeoutCb
        activeTimeoutCb = null
        activeCtaClick = null
        hideSpeech()
        cb?.invoke()
    }

    val actionsOpen: Boolean get() = actionsView != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun circleBg(fill: Int, stroke: Int, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            setStroke(dp(strokeDp), stroke)
        }

    private fun bubbleBg(proactive: Boolean): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(if (proactive) "#FCFFFBF4" else "#FAFFFBF4"))
        cornerRadii = floatArrayOf(
            dp(18).toFloat(), dp(18).toFloat(),
            dp(18).toFloat(), dp(18).toFloat(),
            dp(18).toFloat(), dp(18).toFloat(),
            dp(6).toFloat(), dp(6).toFloat(),
        )
        setStroke(
            dp(if (proactive) 2 else 1),
            Color.parseColor(if (proactive) "#C67D4B" else "#66C67D4B"),
        )
    }

    // ---- Unclipped 44dp Action Orbs Bar ----

    @SuppressLint("ClickableViewAccessibility")
    fun toggleActions(
        petRect: Rect,
        safeArea: Rect,
        eyeEnabled: Boolean,
        quietActive: Boolean = false,
        activityMode: String = Prefs.ACTIVITY_CLASSIC,
    ) {
        if (actionsOpen) {
            hideActions()
        } else {
            showActions(petRect, safeArea, eyeEnabled, quietActive, activityMode)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showActions(
        petRect: Rect,
        safeArea: Rect,
        eyeEnabled: Boolean,
        quietActive: Boolean = false,
        activityMode: String = Prefs.ACTIVITY_CLASSIC,
    ) {
        hideSpeech()
        hideActions()

        data class OrbSpec(val emoji: String, val accent: Int, val onClick: () -> Unit)
        val actEmoji = when (activityMode) {
            Prefs.ACTIVITY_TOP_BAR -> "🦋"
            Prefs.ACTIVITY_FREE_ROAM -> "⬇️"
            else -> "⬆️"
        }
        val actAccent = when (activityMode) {
            Prefs.ACTIVITY_TOP_BAR -> 6
            Prefs.ACTIVITY_FREE_ROAM -> 6
            else -> 0
        }
        val specs = buildList {
            if (eyeEnabled) add(OrbSpec("👁️", 1, onEye))
            add(OrbSpec("💬", 0, onChat))
            add(OrbSpec(if (quietActive) "📖" else "🤫", if (quietActive) 4 else 0, onQuiet))
            add(OrbSpec(actEmoji, actAccent, onActivityMode))
            add(OrbSpec("🎮", 2, onGame))
            add(OrbSpec("🎣", 5, onFish))
            add(OrbSpec("🧹", 3, onClean))
            add(OrbSpec("🫧", 0, onBubble))
            add(OrbSpec("🏠", 0, onHome))
            add(OrbSpec("✕", 0, onHide))
        }

        val twoRows = specs.size >= 7
        val orbSize = if (twoRows) dp(40) else dp(42)
        val gap = dp(6)
        val rowGap = dp(6)
        val pad = dp(6)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad, pad, pad)
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    hideActions()
                    true
                } else {
                    false
                }
            }
        }

        val rowLists = if (twoRows) {
            val firstCount = (specs.size + 1) / 2
            listOf(specs.subList(0, firstCount), specs.subList(firstCount, specs.size))
        } else {
            listOf(specs)
        }

        rowLists.forEachIndexed { rIdx, rowSpecs ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (rIdx > 0) topMargin = rowGap
                }
            }
            rowSpecs.forEachIndexed { idx, spec ->
                val tv = TextView(context).apply {
                    text = spec.emoji
                    textSize = 18f
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#352B22"))
                    elevation = dp(5).toFloat()
                    background = when (spec.accent) {
                        1 -> circleBg(Color.parseColor("#FFF4E4"), Color.parseColor("#C67D4B"), 2)
                        2 -> circleBg(Color.parseColor("#F5F0FF"), Color.parseColor("#8A6CE0"), 2)
                        3 -> circleBg(Color.parseColor("#E9FBF5"), Color.parseColor("#3EB892"), 2)
                        4 -> circleBg(Color.parseColor("#E6F6EE"), Color.parseColor("#4C9A76"), 2)
                        5 -> circleBg(Color.parseColor("#E8F6FF"), Color.parseColor("#3B93C6"), 2)
                        6 -> circleBg(Color.parseColor("#FFF3E6"), Color.parseColor("#D97A36"), 2)
                        else -> circleBg(Color.parseColor("#FCFFFBF4"), Color.parseColor("#3D60442A"), 1)
                    }
                    layoutParams = LinearLayout.LayoutParams(orbSize, orbSize).apply {
                        if (idx > 0) marginStart = gap
                    }
                    setOnClickListener {
                        hideActions()
                        spec.onClick()
                    }
                }
                row.addView(tv)
            }
            container.addView(row)
        }

        val maxCols = rowLists.maxOf { it.size }
        val totalW = maxCols * orbSize + (maxCols - 1) * gap + pad * 2
        val totalH = rowLists.size * orbSize + (rowLists.size - 1) * rowGap + pad * 2
        val (x, y) = placeAboveOrBelow(petRect, safeArea, totalW, totalH, dp(6))

        val lp = WindowManager.LayoutParams(
            totalW,
            totalH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            setTitle("小窝快捷按钮")
        }

        try {
            wm.addView(container, lp)
            actionsView = container
            actionsParams = lp
        } catch (e: Exception) {
            Log.w(Pages.TAG, "showActions failed", e)
        }
    }

    fun hideActions() {
        val v = actionsView ?: return
        runCatching { wm.removeView(v) }
        actionsView = null
        actionsParams = null
    }

    // ---- Unclipped Comic Speech Micro-Bubble (with optional proactive reply invite!) ----

    fun showSpeech(
        text: String,
        durationMs: Long,
        petRect: Rect,
        safeArea: Rect,
        proactive: Boolean = false,
        ctaLabel: String = "",
        onCtaClick: (() -> Unit)? = null,
        onTimeout: (() -> Unit)? = null,
    ) {
        main.removeCallbacks(hideSpeechRunnable)
        activeCtaClick = null
        activeTimeoutCb = null
        val clean = text.trim()
        if (clean.isEmpty()) {
            hideSpeech()
            return
        }
        hideActions()

        activeCtaClick = onCtaClick
        activeTimeoutCb = onTimeout
        val hasCta = ctaLabel.isNotBlank() && onCtaClick != null

        val maxW = (safeArea.width() - dp(24)).coerceAtMost(dp(304))
        val textMaxW = (maxW - dp(26)).coerceAtLeast(dp(120))
        val maxTextScrollH = (safeArea.height() * 0.40f).roundToInt().coerceIn(dp(190), dp(340))

        val box = speechContainer ?: LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            elevation = dp(7).toFloat()
            setPadding(dp(13), dp(9), dp(13), dp(9))
            setOnClickListener {
                val cta = activeCtaClick
                activeCtaClick = null
                activeTimeoutCb = null
                hideSpeech()
                if (cta != null) cta() else onSpeechTap()
            }
            val mainTv = TextView(context).apply {
                textSize = 13.5f
                setTextColor(Color.parseColor("#352B22"))
                paint.isFakeBoldText = true
                maxWidth = textMaxW
                setLineSpacing(dp(2).toFloat(), 1.06f)
            }
            val sv = ScrollView(context).apply {
                isVerticalScrollBarEnabled = true
                isScrollbarFadingEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(
                    mainTv,
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                setOnTouchListener { _, ev ->
                    // Pause auto-hide while the user is reading/scrolling a long message!
                    if (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE) {
                        main.removeCallbacks(hideSpeechRunnable)
                    } else if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
                        if (lastSpeechDurationMs > 0L) {
                            main.removeCallbacks(hideSpeechRunnable)
                            main.postDelayed(hideSpeechRunnable, lastSpeechDurationMs.coerceAtLeast(4500L))
                        }
                    }
                    false
                }
            }
            mainTv.setOnClickListener {
                val cta = activeCtaClick
                activeCtaClick = null
                activeTimeoutCb = null
                hideSpeech()
                if (cta != null) cta() else onSpeechTap()
            }
            val hintTv = TextView(context).apply {
                this.text = "💬 点气泡直接聊"
                textSize = 10.5f
                setTextColor(Color.parseColor("#B56D3B"))
                paint.isFakeBoldText = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(4) }
            }
            val ctaTv = TextView(context).apply {
                textSize = 12f
                setTextColor(Color.WHITE)
                paint.isFakeBoldText = true
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    cornerRadius = dp(999).toFloat()
                    setColor(Color.parseColor("#C67D4B"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(6) }
                setOnClickListener {
                    val cta = activeCtaClick
                    activeCtaClick = null
                    activeTimeoutCb = null
                    hideSpeech()
                    cta?.invoke()
                }
            }
            addView(
                sv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            addView(hintTv)
            addView(ctaTv)
            speechScrollView = sv
            speechTextView = mainTv
            speechHintView = hintTv
            speechCtaView = ctaTv
        }

        box.background = bubbleBg(proactive || hasCta)
        val tv = speechTextView
        val sv = speechScrollView
        tv?.maxWidth = textMaxW
        tv?.text = clean
        // Measure unconstrained text height first so long replies NEVER get clipped or truncated!
        tv?.measure(
            View.MeasureSpec.makeMeasureSpec(textMaxW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val fullTextH = tv?.measuredHeight ?: dp(24)
        val isScrollable = fullTextH > maxTextScrollH
        val targetScrollH = if (isScrollable) maxTextScrollH else LinearLayout.LayoutParams.WRAP_CONTENT
        sv?.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, targetScrollH)
        sv?.scrollTo(0, 0)

        speechHintView?.apply {
            this.text = if (isScrollable) "↕ 滑动看全文 · 点文字直接聊" else "💬 点气泡直接聊"
            visibility = if ((proactive && !hasCta) || isScrollable) View.VISIBLE else View.GONE
        }
        speechCtaView?.apply {
            visibility = if (hasCta) View.VISIBLE else View.GONE
            this.text = ctaLabel
        }

        val maxBubbleH = (safeArea.height() - dp(32)).coerceAtLeast(dp(220))
        box.measure(
            View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(maxBubbleH, View.MeasureSpec.AT_MOST),
        )
        val w = box.measuredWidth.coerceAtLeast(dp(56))
        val h = box.measuredHeight.coerceAtLeast(dp(36))
        val (x, y) = placeAboveOrBelow(petRect, safeArea, w, h, dp(8))

        val effectiveDurationMs = if (durationMs > 0L) {
            val readMs = 3800L + clean.length * 105L
            maxOf(durationMs, readMs).coerceAtMost(22_000L)
        } else {
            0L
        }
        lastSpeechDurationMs = effectiveDurationMs

        val existing = speechParams
        if (speechContainer != null && existing != null) {
            existing.width = w
            existing.height = h
            existing.x = x
            existing.y = y
            runCatching { wm.updateViewLayout(box, existing) }
        } else {
            val lp = WindowManager.LayoutParams(
                w,
                h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                this.x = x
                this.y = y
                setTitle("小窝气泡")
            }
            try {
                wm.addView(box, lp)
                speechContainer = box
                speechParams = lp
                box.alpha = 0f
                box.scaleX = 0.92f
                box.scaleY = 0.92f
                box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start()
            } catch (e: Exception) {
                Log.w(Pages.TAG, "showSpeech failed", e)
            }
        }

        if (effectiveDurationMs > 0L) {
            main.postDelayed(hideSpeechRunnable, effectiveDurationMs)
        }
    }

    fun hideSpeech() {
        main.removeCallbacks(hideSpeechRunnable)
        activeCtaClick = null
        activeTimeoutCb = null
        val v = speechContainer ?: return
        runCatching { wm.removeView(v) }
        speechContainer = null
        speechScrollView = null
        speechTextView = null
        speechHintView = null
        speechCtaView = null
        speechParams = null
    }

    fun reposition(petRect: Rect, safeArea: Rect) {
        val sv = speechContainer
        val sp = speechParams
        if (sv != null && sp != null) {
            val (x, y) = placeAboveOrBelow(petRect, safeArea, sp.width, sp.height, dp(8))
            sp.x = x
            sp.y = y
            runCatching { wm.updateViewLayout(sv, sp) }
        }
        val av = actionsView
        val ap = actionsParams
        if (av != null && ap != null) {
            val (x, y) = placeAboveOrBelow(petRect, safeArea, ap.width, ap.height, dp(6))
            ap.x = x
            ap.y = y
            runCatching { wm.updateViewLayout(av, ap) }
        }
    }

    fun hideAll() {
        hideActions()
        hideSpeech()
    }

    /** Centers popup over her head, flipping cleanly below her feet if near top, always clamped inside safe screen! */
    private fun placeAboveOrBelow(petRect: Rect, safe: Rect, w: Int, h: Int, gap: Int): Pair<Int, Int> {
        val pad = dp(8)
        val minX = safe.left + pad
        val maxX = (safe.right - w - pad).coerceAtLeast(minX)
        val x = (petRect.centerX() - w / 2).coerceIn(minX, maxX)

        val headTopY = petRect.top + (petRect.height() * 0.13f).roundToInt()
        val footBotY = petRect.bottom - (petRect.height() * 0.10f).roundToInt()
        val aboveY = headTopY - h - gap
        val belowY = footBotY + gap
        val y = when {
            aboveY >= safe.top + pad -> aboveY
            belowY + h <= safe.bottom - pad -> belowY
            else -> aboveY.coerceIn(safe.top + pad, (safe.bottom - h - pad).coerceAtLeast(safe.top + pad))
        }
        return x to y
    }
}
