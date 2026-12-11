package org.nookling.phone

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

enum class HideDropTarget { NONE, SEMI, PERMANENT }

/**
 * Translucent drag-to-hide zone shown at the BOTTOM while the owner drags her,
 * keeping the entire top area 100% clear for snapping onto the Dynamic Island!
 * - Dragging to the LEFT edge or bottom-left pill highlights「🫣 松手半隐藏（偶尔探头）」
 * - Dragging to the RIGHT edge or bottom-right pill highlights「🏠 松手永久隐藏（回屋）」
 * Non-touchable overlay (FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE) so dragging stays 100% smooth.
 */
class EdgeHideZoneOverlay(
    private val context: Context,
    private val wm: WindowManager,
) {
    private var root: LinearLayout? = null
    private var semiPill: TextView? = null
    private var permPill: TextView? = null
    private var bottomArmed = false
    var activeTarget: HideDropTarget = HideDropTarget.NONE
        private set

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun pillBg(fill: Int, stroke: Int): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(18).toFloat()
        setStroke(dp(1), stroke)
    }

    fun show(bottomInsetPx: Int) {
        if (root != null) return
        activeTarget = HideDropTarget.NONE
        bottomArmed = false
        val dm = context.resources.displayMetrics
        val barW = (dm.widthPixels - dp(24)).coerceAtMost(dp(380))

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        val left = TextView(context).apply {
            text = "🫣 左边 · 半隐藏\n偶尔探头看看你"
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#4B3A2A"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = pillBg(Color.parseColor("#E8FFFBF4"), Color.parseColor("#44C67D4B"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }

        val right = TextView(context).apply {
            text = "🏠 右边 · 永久隐藏\n回屋，进 App 再喊我"
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#5C3530"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = pillBg(Color.parseColor("#E8FFF6F5"), Color.parseColor("#44BF453C"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
        }

        row.addView(left)
        row.addView(right)

        val lp = WindowManager.LayoutParams(
            barW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = bottomInsetPx + dp(14)
            setTitle("小窝隐藏区")
        }

        try {
            wm.addView(row, lp)
            root = row
            semiPill = left
            permPill = right
        } catch (e: Exception) {
            Log.w(Pages.TAG, "EdgeHideZoneOverlay show failed", e)
        }
    }

    /**
     * Evaluates raw finger coordinates against left/right screen edges & bottom pills ONLY
     * (never triggers near the top Dynamic Island!).
     * Returns true if activeTarget changed!
     */
    fun updateFinger(rawX: Float, rawY: Float, safeArea: Rect, suppressForIsland: Boolean = false): Boolean {
        root?.alpha = if (suppressForIsland) 0.25f else 1f
        val edgeMargin = dp(38).toFloat()
        val topClearZone = safeArea.top + dp(130).toFloat()
        val bottomZoneTop = safeArea.bottom - dp(72).toFloat()
        val midX = (safeArea.left + safeArea.right) / 2f

        // Avoid misfiring the bottom hide pills the instant the user picks her up off the bottom floor!
        if (rawY < safeArea.bottom - dp(115)) {
            bottomArmed = true
        }

        val next = if (suppressForIsland) {
            HideDropTarget.NONE
        } else {
            when {
                bottomArmed && rawY >= bottomZoneTop && rawX < midX - dp(12) -> HideDropTarget.SEMI
                bottomArmed && rawY >= bottomZoneTop && rawX >= midX + dp(12) -> HideDropTarget.PERMANENT
                rawY > topClearZone && rawX <= safeArea.left + edgeMargin -> HideDropTarget.SEMI
                rawY > topClearZone && rawX >= safeArea.right - edgeMargin -> HideDropTarget.PERMANENT
                else -> HideDropTarget.NONE
            }
        }
        if (next == activeTarget) return false
        activeTarget = next
        renderHighlight()
        return true
    }

    private fun renderHighlight() {
        val semi = semiPill ?: return
        val perm = permPill ?: return
        if (activeTarget == HideDropTarget.SEMI) {
            semi.text = "🫣 松手「半隐藏」\n躲到边缘偶尔探头"
            semi.setTextColor(Color.WHITE)
            semi.background = pillBg(Color.parseColor("#E6C67D4B"), Color.parseColor("#FFC67D4B"))
        } else {
            semi.text = "🫣 左边 · 半隐藏\n偶尔探头看看你"
            semi.setTextColor(Color.parseColor("#4B3A2A"))
            semi.background = pillBg(Color.parseColor("#E8FFFBF4"), Color.parseColor("#44C67D4B"))
        }

        if (activeTarget == HideDropTarget.PERMANENT) {
            perm.text = "🏠 松手「永久隐藏」\n彻底回屋不打扰"
            perm.setTextColor(Color.WHITE)
            perm.background = pillBg(Color.parseColor("#E6BF453C"), Color.parseColor("#FFBF453C"))
        } else {
            perm.text = "🏠 右边 · 永久隐藏\n回屋，进 App 再喊我"
            perm.setTextColor(Color.parseColor("#5C3530"))
            perm.background = pillBg(Color.parseColor("#E8FFF6F5"), Color.parseColor("#44BF453C"))
        }
    }

    fun hide() {
        activeTarget = HideDropTarget.NONE
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        semiPill = null
        permPill = null
    }
}
