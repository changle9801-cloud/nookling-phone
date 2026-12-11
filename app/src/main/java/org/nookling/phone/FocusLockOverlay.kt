package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen Focus Screen-Lock supervisor overlay ("专注锁屏 · 她替你管着手机"):
 * Pops immediately when the user tries to open a distracting app during an active focus countdown.
 * - Shows her real character portrait, playful stern admonishment, live giant countdown & progress bar
 * - One-tap "一键息屏" (via Accessibility GLOBAL_ACTION_LOCK_SCREEN) or "回小家陪她专注"
 * - Safe 3-second long-press emergency unlock valve so the user can never get locked out in an emergency
 */
class FocusLockOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onLockScreenRequested: () -> Unit,
    private val onReturnToRoom: () -> Unit,
    private val onEmergencyUnlock: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var speechTv: TextView? = null
    private var timerTv: TextView? = null
    private var etaTv: TextView? = null
    private var progressFill: View? = null
    private var progressTrackW = 0
    private var holdLabelTv: TextView? = null
    private var holdBarFill: View? = null
    private var holdTrackW = 0

    private var endAtMs = 0L
    private var totalMs = 25L * 60_000L
    private var holding = false
    private var holdStartUp = 0L

    val isOpen: Boolean get() = root != null

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun roundedBg(fill: Int, stroke: Int = 0, radiusDp: Int = 16, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(strokeDp), stroke)
        }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (root == null) return
            updateTimerUi()
            main.postDelayed(this, 500L)
        }
    }

    private val holdRunnable = object : Runnable {
        override fun run() {
            if (!holding || root == null) return
            val elapsed = SystemClock.uptimeMillis() - holdStartUp
            val frac = (elapsed / 3000f).coerceIn(0f, 1f)
            val leftSec = (((3000L - elapsed) + 999L) / 1000L).coerceAtLeast(1L)
            holdLabelTv?.text = if (frac >= 1f) "已紧急解锁…" else "继续按住 ${leftSec} 秒以提前解锁…"
            val bar = holdBarFill
            if (bar != null && holdTrackW > 0) {
                val lp = bar.layoutParams
                lp.width = (holdTrackW * frac).roundToInt().coerceAtLeast(1)
                bar.layoutParams = lp
            }
            if (frac >= 1f) {
                holding = false
                Haptics.gameTap(context)
                dismiss()
                onEmergencyUnlock()
                return
            }
            main.postDelayed(this, 32L)
        }
    }

    fun show(caughtAppLabel: String, endAtMs: Long, totalDurationMin: Int) {
        this.endAtMs = endAtMs
        this.totalMs = (totalDurationMin.coerceAtLeast(1) * 60_000L)
        val line = pickScoldLine(caughtAppLabel, endAtMs)
        if (root != null) {
            speechTv?.text = line
            updateTimerUi()
            return
        }
        buildAndAttach(line)
        updateTimerUi()
        main.removeCallbacks(tickRunnable)
        main.postDelayed(tickRunnable, 500L)
    }

    fun dismiss() {
        holding = false
        main.removeCallbacks(tickRunnable)
        main.removeCallbacks(holdRunnable)
        val v = root ?: return
        runCatching { wm.removeView(v) }
        root = null
        speechTv = null
        timerTv = null
        etaTv = null
        progressFill = null
        holdLabelTv = null
        holdBarFill = null
    }

    private fun pickScoldLine(appName: String, endMs: Long): String {
        val leftMin = (((endMs - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L).coerceAtLeast(1L)
        val clean = appName.trim()
        return if (clean.isNotEmpty() && clean != "桌面") {
            listOf(
                "抓到啦！还没到时间，不能偷偷刷「$clean」哦 🙅‍♀️",
                "哼！刚点开「$clean」就被我逮住了吧~ 再忍 $leftMin 分钟！",
                "不许摸鱼！我先替你把「$clean」锁起来，倒计时结束就还你 😤",
                "说好专注的呢~ 离结束还有 $leftMin 分钟，先把「$clean」关掉吧 ✨",
            ).random()
        } else {
            listOf(
                "还没到时间，不能刷手机哦！乖乖回去专注吧 🙅‍♀️",
                "说好手机归我管的~ 还有 $leftMin 分钟就能领星光币奖励啦 ✨",
                "先放下手机休息一下眼睛，等倒计时归零我叫你 😤",
            ).random()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildAndAttach(initialLine: String) {
        val prefs = Prefs(context)
        val dm = context.resources.displayMetrics
        val cardW = (dm.widthPixels - dp(36)).coerceAtMost(dp(360))

        val backdrop = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#E61C1613"))
            isFocusableInTouchMode = true
            setOnKeyListener { _, keyCode, ev ->
                if (keyCode == KeyEvent.KEYCODE_BACK && ev.action == KeyEvent.ACTION_UP) {
                    // Gently refuse Back dismissal so user can't bypass Focus Lock with Back swipe!
                    Haptics.gameMiss(context)
                    speechTv?.text = "按返回也没用哦~ 还没到时间，乖乖放下手机吧 😤"
                    true
                } else {
                    false
                }
            }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(Color.parseColor("#FFFBF5"), Color.parseColor("#44C67D4B"), 28, 2)
            elevation = dp(18).toFloat()
            setPadding(dp(22), dp(24), dp(22), dp(18))
            layoutParams = FrameLayout.LayoutParams(cardW, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }

        // Top lock badge
        val topBadge = TextView(context).apply {
            text = "🔒 专注锁屏监督中"
            textSize = 11.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#9A5624"))
            background = roundedBg(Color.parseColor("#FBE8D0"), 0, 99)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        card.addView(topBadge)

        // Character portrait inside warm glowing ring
        val ring = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(Color.parseColor("#E5A26B"), Color.parseColor("#C27642"))
            }
            setPadding(dp(3), dp(3), dp(3), dp(3))
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(92)).apply { topMargin = dp(14) }
        }
        val thumbBmp = runCatching {
            context.assets.open("web/thumbs/${prefs.characterModel}.jpg").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
        if (thumbBmp != null) {
            ring.addView(
                ImageView(context).apply {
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
                },
            )
        } else {
            ring.addView(
                TextView(context).apply {
                    text = prefs.herName.take(1).ifBlank { "窝" }
                    textSize = 28f
                    paint.isFakeBoldText = true
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                },
            )
        }
        card.addView(ring)

        // Speech bubble from her
        val speech = TextView(context).apply {
            text = initialLine
            textSize = 14.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#352B22"))
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1.05f)
            background = roundedBg(Color.parseColor("#F6EDE0"), Color.parseColor("#38C67D4B"), 16, 1)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14) }
        }
        card.addView(speech)
        speechTv = speech

        // Giant countdown clock
        val timer = TextView(context).apply {
            text = "25:00"
            textSize = 40f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#C67D4B"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14) }
        }
        card.addView(timer)
        timerTv = timer

        val eta = TextView(context).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#8A7765"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
        }
        card.addView(eta)
        etaTv = eta

        // Sleek progress bar
        progressTrackW = cardW - dp(44)
        val progTrack = FrameLayout(context).apply {
            background = roundedBg(Color.parseColor("#EDE2D3"), 0, 99)
            layoutParams = LinearLayout.LayoutParams(progressTrackW, dp(7)).apply { topMargin = dp(10) }
        }
        val progFill = View(context).apply {
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.LEFT_RIGHT
                colors = intArrayOf(Color.parseColor("#E5A26B"), Color.parseColor("#C67D4B"))
                cornerRadius = dp(99).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(dp(12), FrameLayout.LayoutParams.MATCH_PARENT)
        }
        progTrack.addView(progFill)
        card.addView(progTrack)
        progressFill = progFill

        // Primary CTA: put phone down / lock screen
        val canLock = ScreenEyeService.running
        val lockBtn = TextView(context).apply {
            text = if (canLock) "🌙 好的我乖乖放下（一键息屏）" else "🏠 好的我回去专注（回小家）"
            textSize = 14.5f
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.LEFT_RIGHT
                colors = intArrayOf(Color.parseColor("#D48854"), Color.parseColor("#BE713E"))
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(14), dp(13), dp(14), dp(13))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(18) }
            setOnClickListener {
                Haptics.gameTap(context)
                dismiss()
                if (canLock) onLockScreenRequested() else onReturnToRoom()
            }
        }
        card.addView(lockBtn)

        if (canLock) {
            val roomBtn = TextView(context).apply {
                text = "🏠 回小家看她陪我专注"
                textSize = 13.5f
                paint.isFakeBoldText = true
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#6E5640"))
                background = roundedBg(Color.parseColor("#F4EAE0"), Color.parseColor("#2A8C6239"), 14, 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(8) }
                setOnClickListener {
                    Haptics.gameTap(context)
                    dismiss()
                    onReturnToRoom()
                }
            }
            card.addView(roomBtn)
        }

        // Safe 3-second long-press emergency unlock valve
        holdTrackW = cardW - dp(44)
        val holdBox = FrameLayout(context).apply {
            background = roundedBg(Color.parseColor("#F8F2EA"), Color.parseColor("#2260442A"), 12, 1)
            layoutParams = LinearLayout.LayoutParams(holdTrackW, dp(36)).apply { topMargin = dp(14) }
        }
        val hFill = View(context).apply {
            background = roundedBg(Color.parseColor("#33C67D4B"), 0, 12)
            layoutParams = FrameLayout.LayoutParams(1, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        val hLabel = TextView(context).apply {
            text = "真的有急事？长按 3 秒紧急解锁"
            textSize = 11.5f
            setTextColor(Color.parseColor("#8D7A69"))
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        holdBox.addView(hFill)
        holdBox.addView(hLabel)
        holdLabelTv = hLabel
        holdBarFill = hFill

        holdBox.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holding = true
                    holdStartUp = SystemClock.uptimeMillis()
                    main.removeCallbacks(holdRunnable)
                    main.post(holdRunnable)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (holding) {
                        holding = false
                        main.removeCallbacks(holdRunnable)
                        hLabel.text = "真的有急事？长按 3 秒紧急解锁"
                        val lp = hFill.layoutParams
                        lp.width = 1
                        hFill.layoutParams = lp
                    }
                    true
                }
                else -> false
            }
        }
        card.addView(holdBox)

        backdrop.addView(card)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            setTitle("小窝专注锁屏")
        }

        try {
            wm.addView(backdrop, lp)
            root = backdrop
            backdrop.alpha = 0f
            card.scaleX = 0.92f
            card.scaleY = 0.92f
            backdrop.animate().alpha(1f).setDuration(180).start()
            card.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
            // Playful gentle double-bounce on portrait
            ring.animate().scaleX(1.06f).scaleY(1.06f).setDuration(180).withEndAction {
                ring.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }.start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "FocusLockOverlay show failed", e)
        }
    }

    private fun updateTimerUi() {
        val leftMs = (endAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val totalSec = (leftMs + 999L) / 1000L
        val m = totalSec / 60L
        val s = totalSec % 60L
        timerTv?.text = String.format(Locale.US, "%02d:%02d", m, s)
        val etaStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(endAtMs))
        etaTv?.text = "预计 $etaStr 自动解除专注锁屏"
        val elapsedFrac = (1f - leftMs.toFloat() / totalMs.coerceAtLeast(1L).toFloat()).coerceIn(0.03f, 1f)
        val pf = progressFill
        if (pf != null && progressTrackW > 0) {
            val lp = pf.layoutParams
            lp.width = (progressTrackW * elapsedFrac).roundToInt().coerceAtLeast(dp(8))
            pf.layoutParams = lp
        }
    }
}
