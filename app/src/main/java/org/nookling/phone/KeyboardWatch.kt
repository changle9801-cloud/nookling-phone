package org.nookling.phone

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

/**
 * Knows when the soft keyboard is up and how tall it is, and nothing else: no accessibility, no idea which app or
 * field is being typed into, let alone what is typed.
 *
 * It is a 1 px wide, fully transparent, untouchable window as tall as the screen. FLAG_NOT_FOCUSABLE together with
 * FLAG_ALT_FOCUSABLE_IM asks the system to lay it out like a window that uses the keyboard, so it is told the
 * keyboard's insets (Android 11+), or is made shorter by it (before that).
 */
class KeyboardWatch(
    private val context: Context,
    private val wm: WindowManager,
    private val onChange: (heightPx: Int) -> Unit,
) {
    private var probe: View? = null
    private var tallest = 0
    private var last = 0

    @Suppress("DEPRECATION")
    fun start() {
        if (probe != null) return
        val p = WindowManager.LayoutParams(
            1,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.title = "小窝·键盘"
        p.alpha = 0f // also keeps it out of Android 12's untrusted-touch rule
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        val v = View(context)
        if (Build.VERSION.SDK_INT >= 30) {
            p.fitInsetsTypes = 0
            v.setOnApplyWindowInsetsListener { _, insets ->
                val ime = WindowInsets.Type.ime()
                report(if (insets.isVisible(ime)) insets.getInsets(ime).bottom else 0)
                insets
            }
        } else {
            v.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                val h = bottom - top
                if (h > tallest) tallest = h
                report(tallest - h)
            }
        }
        runCatching { wm.addView(v, p) }
            .onSuccess { probe = v }
            .onFailure { Log.w(Pages.TAG, "keyboard watch unavailable", it) }
    }

    fun stop() {
        probe?.let { v -> runCatching { wm.removeView(v) } }
        probe = null
        tallest = 0
        report(0)
    }

    /** The screen turned or was unfolded: "as tall as the screen" means something else now. */
    fun onScreenChanged() {
        tallest = 0
    }

    private fun report(heightPx: Int) {
        if (heightPx == last) return
        last = heightPx
        Log.i(Pages.TAG, "keyboard height $heightPx")
        onChange(heightPx)
    }
}
