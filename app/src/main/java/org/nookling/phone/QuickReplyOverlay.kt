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
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Airy multi-turn floating bubble chat overlay:
 * Opened when tapping her head bubble (including her proactive knock-and-chat bubble!).
 * Floats the latest 2–4 short back-and-forth bubbles right over your current app above a warm capsule composer,
 * keeping your phone screen visible behind it, with one-tap expand into the full ChatOverlay card!
 */
class QuickReplyOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onSend: (text: String, onReply: (String) -> Unit) -> Unit,
    private val onEyeRequested: () -> Unit,
    private val onExpandFullChat: () -> Unit,
) {
    private var root: LinearLayout? = null
    private var bubbleList: LinearLayout? = null
    private var scrollView: ScrollView? = null
    private var inputField: EditText? = null
    private var sendBtn: TextView? = null
    private var busy = false

    val isOpen: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun pillBg(fill: Int, stroke: Int = 0, radiusDp: Int = 99): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    private fun bubbleBg(isUser: Boolean): GradientDrawable = GradientDrawable().apply {
        if (isUser) {
            orientation = GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(Color.parseColor("#D48854"), Color.parseColor("#BE713E"))
            cornerRadii = floatArrayOf(
                dp(16).toFloat(), dp(16).toFloat(),
                dp(16).toFloat(), dp(16).toFloat(),
                dp(5).toFloat(), dp(5).toFloat(),
                dp(16).toFloat(), dp(16).toFloat(),
            )
        } else {
            setColor(Color.parseColor("#F5FFFBF5"))
            setStroke(dp(1), Color.parseColor("#42C67D4B"))
            cornerRadii = floatArrayOf(
                dp(16).toFloat(), dp(16).toFloat(),
                dp(16).toFloat(), dp(16).toFloat(),
                dp(16).toFloat(), dp(16).toFloat(),
                dp(5).toFloat(), dp(5).toFloat(),
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun open(seedHerLine: String = "") {
        if (root != null) {
            if (seedHerLine.isNotBlank()) appendHerBubble(seedHerLine)
            return
        }
        val prefs = Prefs(context)
        val dm = context.resources.displayMetrics
        val panelW = (dm.widthPixels - dp(24)).coerceAtMost(dp(420))

        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(2))
            setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    dismiss()
                    true
                } else {
                    false
                }
            }
        }

        // Floating bubble stream (transparent background so the user's app peeks cleanly behind!)
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        val sv = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            addView(list)
        }
        outer.addView(sv)

        // Sleek capsule composer bar
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(Color.parseColor("#FCFFFBF5"), Color.parseColor("#4AC67D4B"), 26)
            elevation = dp(10).toFloat()
            setPadding(dp(10), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }

        val edit = EditText(context).apply {
            hint = "气泡快聊 · 回${prefs.herName}一句…"
            textSize = 14f
            setTextColor(Color.parseColor("#352B22"))
            setHintTextColor(Color.parseColor("#9C8B7B"))
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val send = TextView(context).apply {
            text = "↑"
            textSize = 16f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = pillBg(Color.parseColor("#C67D4B"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(4) }
        }

        val eyePill = TextView(context).apply {
            text = "👁️"
            textSize = 14f
            gravity = Gravity.CENTER
            background = pillBg(Color.parseColor("#FBE8D0"), Color.parseColor("#44C67D4B"), 99)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(5) }
            visibility = if (prefs.eyeEnabled) View.VISIBLE else View.GONE
            setOnClickListener {
                dismiss()
                onEyeRequested()
            }
        }

        val expandPill = TextView(context).apply {
            text = "⤢"
            textSize = 14.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#6E5947"))
            background = pillBg(Color.parseColor("#F2E8D9"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(5) }
            setOnClickListener {
                dismiss()
                onExpandFullChat()
            }
        }

        val closePill = TextView(context).apply {
            text = "✕"
            textSize = 12.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#7E6C5D"))
            background = pillBg(Color.parseColor("#EFE5D6"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(4) }
            setOnClickListener { dismiss() }
        }

        fun submit() {
            if (busy) return
            val txt = edit.text.toString().trim()
            if (txt.isEmpty()) return
            edit.setText("")
            sendBubble(txt)
        }

        send.setOnClickListener { submit() }
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submit()
                true
            } else {
                false
            }
        }

        bar.addView(edit)
        bar.addView(send)
        bar.addView(eyePill)
        bar.addView(expandPill)
        bar.addView(closePill)
        outer.addView(bar)

        val lp = WindowManager.LayoutParams(
            panelW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(18)
            @Suppress("DEPRECATION")
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            setTitle("小窝气泡快聊")
        }

        try {
            wm.addView(outer, lp)
            root = outer
            bubbleList = list
            scrollView = sv
            inputField = edit
            sendBtn = send

            // Seed with the latest persisted messages so previous chats remain right there to scroll & inspect!
            val recent = MemoryStore.get(context).recentMessages(14)
            val alreadyHasSeed = seedHerLine.isNotBlank() && recent.lastOrNull()?.let { it.role == "assistant" && it.text.trim() == seedHerLine.trim() } == true
            for (m in recent) {
                if (m.role == "user") {
                    if (m.text != "（凑过来瞄了眼屏幕）") appendUserBubble(m.text)
                } else {
                    appendHerBubble(m.text.trim())
                }
            }
            if (seedHerLine.isNotBlank() && !alreadyHasSeed) {
                appendHerBubble(seedHerLine)
            }
            trimBubbleOverflow()

            outer.alpha = 0f
            outer.translationY = dp(14).toFloat()
            outer.animate().alpha(1f).translationY(0f).setDuration(170).start()
            edit.requestFocus()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "failed to open QuickReplyOverlay", e)
        }
    }

    private fun sendBubble(text: String) {
        busy = true
        sendBtn?.alpha = 0.45f
        appendUserBubble(text)
        val thinkingRow = appendHerBubble("…", isPlaceholder = true)
        trimBubbleOverflow()

        onSend(text) { reply ->
            busy = false
            sendBtn?.alpha = 1f
            if (root == null) return@onSend
            thinkingRow?.let { bubbleList?.removeView(it) }
            appendHerBubble(reply)
            trimBubbleOverflow()
        }
    }

    private fun appendUserBubble(text: String) {
        val list = bubbleList ?: return
        val tv = TextView(context).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(Color.WHITE)
            background = bubbleBg(isUser = true)
            elevation = dp(4).toFloat()
            setPadding(dp(12), dp(7), dp(12), dp(7))
            maxWidth = dp(260)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.END
                topMargin = dp(4)
                bottomMargin = dp(2)
            }
        }
        list.addView(tv)
        animateBubbleIn(tv)
        scrollToBottom()
    }

    private fun appendHerBubble(text: String, isPlaceholder: Boolean = false): View? {
        val list = bubbleList ?: return null
        val herInitial = Prefs(context).herName.take(1).ifBlank { "窝" }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.START
                topMargin = dp(4)
                bottomMargin = dp(2)
            }
        }
        val avatar = TextView(context).apply {
            this.text = herInitial
            textSize = 11f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#E09B64"), Color.parseColor("#C67D4B"))
                orientation = GradientDrawable.Orientation.TL_BR
            }
            elevation = dp(3).toFloat()
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                marginEnd = dp(6)
                bottomMargin = dp(2)
            }
        }
        val bubble = TextView(context).apply {
            this.text = text
            textSize = 13.5f
            setTextColor(if (isPlaceholder) Color.parseColor("#9A8878") else Color.parseColor("#352B22"))
            paint.isFakeBoldText = !isPlaceholder
            background = bubbleBg(isUser = false)
            elevation = dp(5).toFloat()
            setPadding(dp(12), dp(7), dp(12), dp(7))
            maxWidth = dp(252)
        }
        row.addView(avatar)
        row.addView(bubble)
        list.addView(row)
        animateBubbleIn(row)
        scrollToBottom()
        return row
    }

    private fun animateBubbleIn(v: View) {
        v.alpha = 0f
        v.translationY = dp(8).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(150).start()
    }

    private fun trimBubbleOverflow() {
        val list = bubbleList ?: return
        while (list.childCount > 20) {
            list.removeViewAt(0)
        }
        val sv = scrollView ?: return
        sv.post {
            val maxH = dp(285)
            val lp = sv.layoutParams
            val desired = list.measuredHeight.coerceAtMost(maxH)
            if (desired >= maxH && lp.height != maxH) {
                lp.height = maxH
                sv.layoutParams = lp
            }
            sv.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun scrollToBottom() {
        scrollView?.post { scrollView?.fullScroll(View.FOCUS_DOWN) }
    }

    fun dismiss() {
        busy = false
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        bubbleList = null
        scrollView = null
        inputField = null
        sendBtn = null
    }
}
