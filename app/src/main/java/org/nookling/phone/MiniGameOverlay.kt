package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Compact, warm-paper floating Mini-Game overlay centered on true "Me & Her" interactive games:
 *  1) ⭕ 悬浮井字棋 (Tic-Tac-Toe)
 *  2) 🫣 全屏躲猫猫 (Minimalist countdown pill — zero spoiler hints!)
 *  3) 👉 猜拳 · 看看这边！ (RPS + 3D head-whip direction game)
 *  4) 🐟 抛零食你丢我接 (Launches SnackTossOverlay physics arena)
 *  5) 🤔 你问我猜 (Two-way Gemini AI deduction game: she hides or you hide!)
 *  6) 🎭 默契二选一 (3-question Gemini AI chemistry quiz that remembers your preferences!)
 */
class MiniGameOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val herNameProvider: () -> String,
    private val onStartHideSeek: () -> Unit,
    private val onCancelHideSeek: () -> Unit,
    private val onStartSnackToss: () -> Unit,
    private val onPreviewInvite: () -> Unit,
    private val onPetLookDir: (dir: String) -> Unit,
    private val onPetReaction: (action: String, bubble: String, durationMs: Long) -> Unit,
    private val onClosed: () -> Unit,
) {
    companion object {
        const val GAME_TTT = "ttt"
        const val GAME_HIDE = "hide"
        const val GAME_LOOK = "look"
        const val GAME_TOSS = "toss"
        const val GAME_GUESS = "guess"
        const val GAME_CHOICE = "choice"

        private val COL_BG = Color.parseColor("#FAFFFBF4")
        private val COL_STROKE = Color.parseColor("#55C67D4B")
        private val COL_INK = Color.parseColor("#352B22")
        private val COL_SUB = Color.parseColor("#7A6858")
        private val COL_ACCENT = Color.parseColor("#C67D4B")
        private val COL_ACCENT_SOFT = Color.parseColor("#FFF2E2")
        private val COL_LAVENDER = Color.parseColor("#7D63D9")
        private val COL_LAVENDER_SOFT = Color.parseColor("#F3EEFF")
        private val COL_MINT = Color.parseColor("#2E8B57")
        private val COL_MINT_SOFT = Color.parseColor("#E9F7EE")
        private val COL_ROSE = Color.parseColor("#D45A7B")
        private val COL_ROSE_SOFT = Color.parseColor("#FFF0F4")
        private val COL_CELL = Color.parseColor("#F6EFE5")
        private val COL_WIN = Color.parseColor("#FFE8B6")

        private val WIN_LINES = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6),
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private var rootView: View? = null
    private var rootParams: WindowManager.LayoutParams? = null
    private var lastPetRect = Rect()
    private var lastSafeArea = Rect(0, 0, 1080, 2200)
    private var activeGen = 0

    val isOpen: Boolean get() = rootView != null

    // ---- Tic-Tac-Toe state ----
    private val tttBoard = IntArray(9)
    private var tttOver = false
    private var tttPetThinking = false
    private var tttWinLine: IntArray? = null
    private var tttCells = arrayOfNulls<TextView>(9)
    private var tttStatusTv: TextView? = null
    private var tttScoreTv: TextView? = null
    private var tttAiRunnable: Runnable? = null

    // ---- Hide-and-Seek minimal HUD ref ----
    private var hideTimerTv: TextView? = null
    private var hideGoHomeBtn: TextView? = null

    // ---- Look-That-Way (看看这边) state ----
    private var lookPhase = "rps" // "rps" | "dir_point" | "dir_dodge" | "over"
    private var lookBusy = false
    private var lookSessionWins = 0
    private var lookSessionLosses = 0
    private var lookStatusTv: TextView? = null
    private var lookStageTv: TextView? = null
    private var lookScoreTv: TextView? = null
    private var lookRpsRow: LinearLayout? = null
    private var lookDirBox: LinearLayout? = null
    private var lookFooterRow: LinearLayout? = null

    // ---- Guess-Word (你问我猜) state ----
    private var guessMode = "user_guesses" // "user_guesses" | "pet_guesses"
    private var guessSecretWord = ""
    private var guessCategory = ""
    private var guessTurnsLeft = 8
    private var guessOver = false
    private var guessBusy = false
    private val guessUserHist = mutableListOf<Pair<String, String>>()
    private val guessPetHist = mutableListOf<Pair<String, String>>()
    private var guessPetLastQuestion = ""
    private var guessPetLastGuess = ""
    private var guessLogBox: LinearLayout? = null
    private var guessScroll: ScrollView? = null
    private var guessStatusTv: TextView? = null
    private var guessInputRow: LinearLayout? = null
    private var guessQuickRow: LinearLayout? = null
    private var guessPetAnsBox: LinearLayout? = null
    private var guessFooterRow: LinearLayout? = null

    // ---- Choice Quiz (默契二选一) state ----
    private var choiceQuestions: List<Brain.ChoiceQuestion> = emptyList()
    private var choiceIdx = 0
    private var choiceMatches = 0
    private val choicePickedPrefs = mutableListOf<String>()
    private var choiceAnswered = false

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).roundToInt()

    private fun roundedBg(fill: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(radiusDp).toFloat()
            setColor(fill)
            if (strokeDp > 0 && strokeColor != 0) setStroke(dp(strokeDp), strokeColor)
        }

    private fun clearTimers() {
        activeGen++
        tttAiRunnable?.let { main.removeCallbacks(it) }
        tttAiRunnable = null
        lookBusy = false
        guessBusy = false
    }

    private fun detachOldWindowOnly() {
        val v = rootView ?: return
        runCatching { wm.removeView(v) }
        rootView = null
        rootParams = null
    }

    private fun removeCurrentViewOnly() {
        clearTimers()
        detachOldWindowOnly()
        tttStatusTv = null
        tttScoreTv = null
        hideTimerTv = null
        hideGoHomeBtn = null
        lookStatusTv = null
        lookStageTv = null
        lookScoreTv = null
        lookRpsRow = null
        lookDirBox = null
        lookFooterRow = null
        guessLogBox = null
        guessScroll = null
        guessStatusTv = null
        guessInputRow = null
        guessQuickRow = null
        guessPetAnsBox = null
        guessFooterRow = null
    }

    fun dismiss(notifyClosed: Boolean = true) {
        val hadView = rootView != null
        removeCurrentViewOnly()
        if (hadView && notifyClosed) onClosed()
    }

    private fun attachCard(
        card: View,
        widthPx: Int,
        petRect: Rect,
        safe: Rect,
        topCenterOnly: Boolean = false,
        focusable: Boolean = false,
    ) {
        detachOldWindowOnly()
        lastPetRect = Rect(petRect)
        lastSafeArea = Rect(safe)

        val specW = if (widthPx == WindowManager.LayoutParams.WRAP_CONTENT) {
            View.MeasureSpec.makeMeasureSpec(safe.width() - dp(32), View.MeasureSpec.AT_MOST)
        } else {
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        }
        card.measure(specW, View.MeasureSpec.makeMeasureSpec((safe.height() * 0.78f).roundToInt(), View.MeasureSpec.AT_MOST))
        val measuredW = if (widthPx == WindowManager.LayoutParams.WRAP_CONTENT) card.measuredWidth.coerceAtLeast(dp(112)) else widthPx
        val measuredH = card.measuredHeight.coerceAtLeast(dp(44))
        val pad = dp(12)
        val x = if (topCenterOnly) {
            // Keep top-center clear for the phone's Dynamic Island hiding spot!
            (safe.right - measuredW - pad).coerceAtLeast(safe.left + pad)
        } else {
            ((safe.left + safe.right - measuredW) / 2).coerceIn(safe.left + pad, (safe.right - measuredW - pad).coerceAtLeast(safe.left + pad))
        }
        val y = when {
            topCenterOnly -> safe.top + dp(10)
            focusable -> safe.top + dp(46)
            else -> {
                val above = petRect.top - measuredH - dp(16)
                val below = petRect.bottom + dp(16)
                when {
                    petRect.centerY() > safe.centerY() && above >= safe.top + pad -> above
                    petRect.centerY() <= safe.centerY() && below + measuredH <= safe.bottom - pad -> below
                    above >= safe.top + pad -> above
                    below + measuredH <= safe.bottom - pad -> below
                    else -> (safe.centerY() - measuredH / 2).coerceIn(safe.top + pad, (safe.bottom - measuredH - pad).coerceAtLeast(safe.top + pad))
                }
            }
        }

        val flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }

        val lp = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            if (focusable) {
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
            setTitle("小窝小游戏")
        }

        try {
            wm.addView(card, lp)
            rootView = card
            rootParams = lp
            card.alpha = 0f
            card.scaleX = 0.94f
            card.scaleY = 0.94f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(165).start()
        } catch (e: Exception) {
            Log.w(Pages.TAG, "MiniGameOverlay addView failed", e)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeHeader(title: String, onBackToHub: (() -> Unit)? = null): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        if (onBackToHub != null) {
            val backBtn = TextView(context).apply {
                text = "‹"
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(COL_SUB)
                typeface = Typeface.DEFAULT_BOLD
                background = roundedBg(COL_CELL, 999)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(8) }
                setOnClickListener {
                    Haptics.gameTap(context)
                    onBackToHub()
                }
            }
            row.addView(backBtn)
        }
        val titleTv = TextView(context).apply {
            text = title
            textSize = 14.5f
            setTextColor(COL_INK)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(COL_SUB)
            background = roundedBg(COL_CELL, 999)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            setOnClickListener {
                Haptics.gameTap(context)
                dismiss()
            }
        }
        row.addView(titleTv)
        row.addView(closeBtn)

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        row.setOnTouchListener { _, ev ->
            val lp = rootParams ?: return@setOnTouchListener false
            val rv = rootView ?: return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX; downRawY = ev.rawY; startX = lp.x; startY = lp.y; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val pad = dp(6)
                    val maxX = (lastSafeArea.right - rv.width - pad).coerceAtLeast(lastSafeArea.left + pad)
                    val maxY = (lastSafeArea.bottom - rv.height - pad).coerceAtLeast(lastSafeArea.top + pad)
                    lp.x = (startX + (ev.rawX - downRawX)).roundToInt().coerceIn(lastSafeArea.left + pad, maxX)
                    lp.y = (startY + (ev.rawY - downRawY)).roundToInt().coerceIn(lastSafeArea.top + pad, maxY)
                    runCatching { wm.updateViewLayout(rv, lp) }
                    true
                }
                else -> false
            }
        }
        return row
    }

    private fun makeCardContainer(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        elevation = dp(10).toFloat()
        background = roundedBg(COL_BG, 22, COL_STROKE, 1)
        setPadding(dp(13), dp(11), dp(13), dp(13))
    }

    private fun makePillButton(label: String, primary: Boolean, accentColor: Int = COL_ACCENT, onClick: () -> Unit = {}): TextView =
        TextView(context).apply {
            text = label
            textSize = 12.5f
            gravity = Gravity.CENTER
            paint.isFakeBoldText = true
            setTextColor(if (primary) Color.WHITE else COL_INK)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBg(
                fill = if (primary) accentColor else COL_CELL,
                radiusDp = 12,
                strokeColor = if (primary) 0 else Color.parseColor("#2A60442A"),
                strokeDp = if (primary) 0 else 1,
            )
            setOnClickListener {
                Haptics.gameTap(context)
                onClick()
            }
        }

    // =========================================================================
    // 1. Boutique 2x3 Interactive Mini-Game Hub
    // =========================================================================

    fun openHub(petRect: Rect, safe: Rect) {
        removeCurrentViewOnly()
        val stats = MemoryStore.get(context).gameStats()
        val herName = herNameProvider()
        val card = makeCardContainer()
        card.addView(makeHeader("🎮 和 $herName 玩一会儿"))

        val grid = GridLayout(context).apply {
            columnCount = 2
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
        }

        data class Tile(val icon: String, val title: String, val sub: String, val bg: Int, val stroke: Int, val onTap: () -> Unit)
        val tiles = listOf(
            Tile(
                "👉", "看看这边",
                if (stats.lookPlays > 0) "猜拳甩头 · 赢${stats.lookWins}局" else "猜拳+3D甩头",
                COL_ROSE_SOFT, COL_ROSE,
            ) { openLookWay(lastPetRect, lastSafeArea) },
            Tile(
                "🐟", "抛零食接球",
                if (stats.snacksCaught > 0) "已接住 ${stats.snacksCaught} 颗" else "划屏抛给她追着接",
                Color.parseColor("#EDF6FF"), Color.parseColor("#4D88D6"),
            ) {
                dismiss(notifyClosed = false)
                onStartSnackToss()
            },
            Tile(
                "🤔", "你问我猜",
                if (stats.guessWins > 0) "AI猜词 · 中${stats.guessWins}次" else "她藏词/你藏词",
                COL_LAVENDER_SOFT, COL_LAVENDER,
            ) { openGuessWord(lastPetRect, lastSafeArea) },
            Tile(
                "🎭", "默契二选一",
                if (stats.choiceTotal > 0) "猜中 ${stats.choiceMatches}/${stats.choiceTotal} 题" else "3题测默契记喜好",
                COL_MINT_SOFT, COL_MINT,
            ) { openChoiceQuiz(lastPetRect, lastSafeArea) },
            Tile(
                "⭕", "悬浮井字棋",
                if (stats.tttWins + stats.tttLosses > 0) "${stats.tttWins}胜 ${stats.tttLosses}负" else "3×3 轻松快棋",
                COL_ACCENT_SOFT, COL_ACCENT,
            ) { openTicTacToe(lastPetRect, lastSafeArea) },
            Tile(
                "🫣", "桌面躲猫猫",
                if (stats.hideBestMs > 0L) String.format(Locale.US, "最快 %.1fs 抓到", stats.hideBestMs / 1000.0) else "翻页藏App后面",
                Color.parseColor("#FFF7E4"), Color.parseColor("#C78A28"),
            ) {
                dismiss(notifyClosed = false)
                onStartHideSeek()
            },
        )

        val tileGap = dp(4)
        tiles.forEachIndexed { idx, t ->
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                background = roundedBg(Color.WHITE, 15, Color.parseColor("#2460442A"), 1)
                layoutParams = GridLayout.LayoutParams(
                    GridLayout.spec(idx / 2),
                    GridLayout.spec(idx % 2, 1f),
                ).apply {
                    width = 0
                    setMargins(tileGap, tileGap, tileGap, tileGap)
                }
                val top = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(TextView(context).apply {
                        text = t.icon
                        textSize = 17f
                        gravity = Gravity.CENTER
                        background = roundedBg(t.bg, 10, t.stroke, 1)
                        layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(7) }
                    })
                    addView(TextView(context).apply {
                        text = t.title
                        textSize = 13f
                        setTextColor(COL_INK)
                        paint.isFakeBoldText = true
                    })
                }
                val sub = TextView(context).apply {
                    text = t.sub
                    textSize = 10.5f
                    setTextColor(COL_SUB)
                    setPadding(0, dp(4), 0, 0)
                }
                addView(top)
                addView(sub)
                setOnClickListener {
                    Haptics.gameTap(context)
                    t.onTap()
                }
            }
            grid.addView(box)
        }
        card.addView(grid)

        val invitePreview = TextView(context).apply {
            text = "✨ 体验一次「角落主动邀约」"
            textSize = 11.5f
            setTextColor(COL_ACCENT)
            paint.isFakeBoldText = true
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedBg(COL_ACCENT_SOFT, 12)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
            setOnClickListener {
                Haptics.gameTap(context)
                dismiss(notifyClosed = false)
                onPreviewInvite()
            }
        }
        card.addView(invitePreview)

        val widthPx = (safe.width() - dp(28)).coerceAtMost(dp(294))
        attachCard(card, widthPx, petRect, safe)
    }

    // =========================================================================
    // 2. ⭕ 悬浮井字棋 (Tic-Tac-Toe)
    // =========================================================================

    fun openTicTacToe(petRect: Rect, safe: Rect) {
        removeCurrentViewOnly()
        val herName = herNameProvider()
        val card = makeCardContainer()
        card.addView(makeHeader("⭕ 井字棋 · 对战 $herName") { openHub(lastPetRect, lastSafeArea) })

        val topInfo = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        val status = TextView(context).apply {
            text = "你执 ✕ 先手，落子吧~"
            textSize = 12.5f
            setTextColor(COL_ACCENT)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val score = TextView(context).apply {
            textSize = 11.5f
            setTextColor(COL_SUB)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = roundedBg(COL_CELL, 999)
        }
        topInfo.addView(status)
        topInfo.addView(score)
        card.addView(topInfo)
        tttStatusTv = status
        tttScoreTv = score

        val grid = GridLayout(context).apply {
            columnCount = 3
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(10)
            }
        }
        val cellSize = dp(66)
        val cellGap = dp(4)
        tttCells = arrayOfNulls(9)
        for (i in 0 until 9) {
            val tv = TextView(context).apply {
                text = ""
                textSize = 28f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                background = roundedBg(COL_CELL, 14)
                layoutParams = GridLayout.LayoutParams().apply {
                    width = cellSize
                    height = cellSize
                    setMargins(cellGap, cellGap, cellGap, cellGap)
                }
                setOnClickListener { onUserTicTacToeTap(i) }
            }
            tttCells[i] = tv
            grid.addView(tv)
        }
        card.addView(grid)

        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(makePillButton("再来一局", true) { resetTicTacToe() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        actions.addView(makePillButton("换个游戏", false) { openHub(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(actions)

        val widthPx = (safe.width() - dp(36)).coerceAtMost(dp(258))
        attachCard(card, widthPx, petRect, safe)
        resetTicTacToe()
        onPetReaction("say", listOf("来啦来啦，井字棋我可不让着你~", "你先下！让我看看你套路").random(), 2400L)
    }

    private fun refreshTttScorePill(stats: MemoryStore.GameStats = MemoryStore.get(context).gameStats()) {
        tttScoreTv?.text = "你${stats.tttWins} : ${stats.tttLosses}${herNameProvider()}"
    }

    private fun resetTicTacToe() {
        tttAiRunnable?.let { main.removeCallbacks(it) }
        tttAiRunnable = null
        tttBoard.fill(0)
        tttOver = false
        tttPetThinking = false
        tttWinLine = null
        refreshTttScorePill()
        tttStatusTv?.setTextColor(COL_ACCENT)
        tttStatusTv?.text = "你执 ✕ 先手，落子吧~"
        renderTicTacToeCells()
    }

    private fun renderTicTacToeCells() {
        val winSet = tttWinLine?.toSet() ?: emptySet()
        for (i in 0 until 9) {
            val tv = tttCells[i] ?: continue
            val v = tttBoard[i]
            val isWin = i in winSet
            tv.text = when (v) { 1 -> "✕"; 2 -> "○"; else -> "" }
            tv.setTextColor(when (v) { 1 -> Color.parseColor("#D66A42"); 2 -> COL_LAVENDER; else -> COL_INK })
            tv.background = roundedBg(
                fill = when { isWin -> COL_WIN; v == 1 -> COL_ACCENT_SOFT; v == 2 -> COL_LAVENDER_SOFT; else -> COL_CELL },
                radiusDp = 14,
                strokeColor = if (isWin) COL_ACCENT else 0,
                strokeDp = if (isWin) 2 else 0,
            )
        }
    }

    private fun onUserTicTacToeTap(index: Int) {
        if (tttOver || tttPetThinking || tttBoard[index] != 0) return
        Haptics.gameTap(context)
        tttBoard[index] = 1
        renderTicTacToeCells()
        tttCells[index]?.apply { scaleX = 0.65f; scaleY = 0.65f; animate().scaleX(1f).scaleY(1f).setDuration(135).start() }

        findWinningLine(1)?.let { finishTicTacToe("user_win", it); return }
        if (tttBoard.none { it == 0 }) { finishTicTacToe("draw", null); return }

        tttPetThinking = true
        tttStatusTv?.setTextColor(COL_LAVENDER)
        tttStatusTv?.text = "${herNameProvider()}思考中…"
        if (findImmediateWinSlot(1) != null && Random.nextFloat() < 0.65f) {
            onPetReaction("game_move", listOf("等等这步好险！", "差点没看见！").random(), 1600L)
        }
        val r = Runnable {
            if (rootView == null || tttOver) return@Runnable
            tttPetThinking = false
            val move = pickPlayfulPetMove()
            if (move >= 0) {
                tttBoard[move] = 2
                Haptics.gameTap(context)
                renderTicTacToeCells()
                tttCells[move]?.apply { scaleX = 0.65f; scaleY = 0.65f; animate().scaleX(1f).scaleY(1f).setDuration(135).start() }
            }
            findWinningLine(2)?.let { finishTicTacToe("pet_win", it); return@Runnable }
            if (tttBoard.none { it == 0 }) { finishTicTacToe("draw", null); return@Runnable }
            tttStatusTv?.setTextColor(COL_ACCENT)
            tttStatusTv?.text = "轮到你啦 (✕)"
        }
        tttAiRunnable = r
        main.postDelayed(r, 420L)
    }

    private fun findWinningLine(player: Int): IntArray? =
        WIN_LINES.firstOrNull { tttBoard[it[0]] == player && tttBoard[it[1]] == player && tttBoard[it[2]] == player }

    private fun findImmediateWinSlot(player: Int): Int? {
        for (line in WIN_LINES) {
            var c = 0; var empty = -1
            for (i in line) { if (tttBoard[i] == player) c++ else if (tttBoard[i] == 0) empty = i }
            if (c == 2 && empty >= 0) return empty
        }
        return null
    }

    private fun pickPlayfulPetMove(): Int {
        findImmediateWinSlot(2)?.let { return it }
        findImmediateWinSlot(1)?.let { if (Random.nextFloat() < 0.86f) return it }
        if (tttBoard[4] == 0 && Random.nextFloat() < 0.70f) return 4
        val corners = intArrayOf(0, 2, 6, 8).filter { tttBoard[it] == 0 }
        if (corners.isNotEmpty() && Random.nextFloat() < 0.78f) return corners.random()
        return (0 until 9).filter { tttBoard[it] == 0 }.randomOrNull() ?: -1
    }

    private fun finishTicTacToe(outcome: String, winLine: IntArray?) {
        tttOver = true
        tttPetThinking = false
        tttWinLine = winLine
        renderTicTacToeCells()
        val (stats, coinsEarned) = MemoryStore.get(context).recordTicTacToe(outcome)
        refreshTttScorePill(stats)
        when (outcome) {
            "user_win" -> {
                Haptics.gameWin(context)
                tttStatusTv?.setTextColor(COL_MINT)
                tttStatusTv?.text = "🎉 你赢啦！+$coinsEarned⭐"
                HerMood.set("sulky", 2, "井字棋输给主人了，有点不服气")
                onPetReaction("game_lose", listOf("唔…这局不算！给你 $coinsEarned⭐", "好厉害啊，让让我嘛🥺").random(), 3200L)
            }
            "pet_win" -> {
                Haptics.gameLose(context)
                tttStatusTv?.setTextColor(COL_LAVENDER)
                tttStatusTv?.text = "✨ ${herNameProvider()}赢啦！+$coinsEarned⭐"
                HerMood.set("happy", 4, "井字棋赢了主人，超得意")
                onPetReaction("game_win", listOf("耶！三连成线，我赢啦✨", "不服的话再来一局呀😆").random(), 3200L)
            }
            else -> {
                Haptics.gameTap(context)
                tttStatusTv?.setTextColor(COL_SUB)
                tttStatusTv?.text = "🤝 平局！+$coinsEarned⭐"
                onPetReaction("say", "平局！咱俩棋逢对手嘛~", 2800L)
            }
        }
    }

    // =========================================================================
    // 3. 👉👈 猜拳 · 看看这边！(RPS + Live 3D Head-Whip Direction Game!)
    // =========================================================================

    fun openLookWay(petRect: Rect, safe: Rect) {
        removeCurrentViewOnly()
        val herName = herNameProvider()
        val card = makeCardContainer()
        card.addView(makeHeader("👉 猜拳 · 看看这边！") { openHub(lastPetRect, lastSafeArea) })

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        }
        val status = TextView(context).apply {
            text = "第一步：先和 $herName 出拳！"
            textSize = 12.5f
            setTextColor(COL_ROSE)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val score = TextView(context).apply {
            text = "你 $lookSessionWins : $lookSessionLosses 她"
            textSize = 11.5f
            setTextColor(COL_SUB)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = roundedBg(COL_CELL, 999)
        }
        topRow.addView(status)
        topRow.addView(score)
        card.addView(topRow)

        val stage = TextView(context).apply {
            text = "✊  ✌️  ✋"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(COL_INK)
            paint.isFakeBoldText = true
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = roundedBg(COL_CELL, 16)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        card.addView(stage)

        // RPS Hand Buttons
        val rpsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        listOf("rock" to "✊ 石头", "scissors" to "✌️ 剪刀", "paper" to "✋ 布").forEachIndexed { idx, (code, label) ->
            rpsRow.addView(makePillButton(label, primary = false) { onLookRpsChoice(code) }.apply {
                textSize = 13.5f
                background = roundedBg(Color.WHITE, 14, Color.parseColor("#38D45A7B"), 1)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = dp(6)
                }
            })
        }
        card.addView(rpsRow)

        // 4-Way D-Pad for Direction Phase
        val dirBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        fun dirBtn(code: String, label: String): TextView = TextView(context).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            paint.isFakeBoldText = true
            setTextColor(COL_INK)
            background = roundedBg(COL_ROSE_SOFT, 14, COL_ROSE, 1)
            layoutParams = LinearLayout.LayoutParams(dp(74), dp(42))
            setOnClickListener { onLookDirectionChoice(code) }
        }
        dirBox.addView(dirBtn("up", "⬆️ 上"))
        val midRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6); bottomMargin = dp(6)
            }
            addView(dirBtn("left", "⬅️ 左").apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(38) })
            addView(dirBtn("right", "➡️ 右"))
        }
        dirBox.addView(midRow)
        dirBox.addView(dirBtn("down", "⬇️ 下"))
        card.addView(dirBox)

        // Footer actions (shown when round finishes)
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        footer.addView(makePillButton("再来一局", true, COL_ROSE) { resetLookWayRound() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        footer.addView(makePillButton("换个游戏", false) { openHub(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(footer)

        lookStatusTv = status
        lookStageTv = stage
        lookScoreTv = score
        lookRpsRow = rpsRow
        lookDirBox = dirBox
        lookFooterRow = footer

        val widthPx = (safe.width() - dp(32)).coerceAtMost(dp(274))
        attachCard(card, widthPx, petRect, safe)
        resetLookWayRound()
        onPetReaction("say", "石头剪刀布！看看这边我超擅长的~", 2200L)
    }

    private fun resetLookWayRound() {
        lookPhase = "rps"
        lookBusy = false
        lookStatusTv?.setTextColor(COL_ROSE)
        lookStatusTv?.text = "第一步：先和 ${herNameProvider()} 出拳！"
        lookStageTv?.text = "✊  ✌️  ✋"
        lookScoreTv?.text = "你 $lookSessionWins : $lookSessionLosses 她"
        lookRpsRow?.visibility = View.VISIBLE
        lookDirBox?.visibility = View.GONE
        lookFooterRow?.visibility = View.GONE
    }

    private fun rpsEmoji(c: String) = when (c) { "rock" -> "✊"; "scissors" -> "✌️"; else -> "✋" }
    private fun dirLabel(d: String) = when (d) { "up" -> "⬆️上"; "down" -> "⬇️下"; "left" -> "⬅️左"; else -> "➡️右" }

    private fun clampRootInSafeArea() {
        val rv = rootView ?: return
        val lp = rootParams ?: return
        rv.post {
            if (rootView !== rv || rootParams !== lp) return@post
            val pad = dp(10)
            val maxX = (lastSafeArea.right - rv.width - pad).coerceAtLeast(lastSafeArea.left + pad)
            val maxY = (lastSafeArea.bottom - rv.height - pad).coerceAtLeast(lastSafeArea.top + pad)
            val nx = lp.x.coerceIn(lastSafeArea.left + pad, maxX)
            val ny = lp.y.coerceIn(lastSafeArea.top + pad, maxY)
            if (nx != lp.x || ny != lp.y) {
                lp.x = nx
                lp.y = ny
                runCatching { wm.updateViewLayout(rv, lp) }
            }
        }
    }

    private fun onLookRpsChoice(userHand: String) {
        if (lookBusy || lookPhase != "rps") return
        lookBusy = true
        val petHand = listOf("rock", "scissors", "paper").random()
        val gen = activeGen
        lookStageTv?.text = "你 ${rpsEmoji(userHand)}  vs  ${rpsEmoji(petHand)} 她"
        lookStageTv?.apply { scaleX = 0.8f; scaleY = 0.8f; animate().scaleX(1f).scaleY(1f).setDuration(150).start() }

        val userBeat = (userHand == "rock" && petHand == "scissors") ||
            (userHand == "scissors" && petHand == "paper") ||
            (userHand == "paper" && petHand == "rock")
        val tie = userHand == petHand

        main.postDelayed({
            if (gen != activeGen || rootView == null) return@postDelayed
            lookBusy = false
            when {
                tie -> {
                    lookStatusTv?.setTextColor(COL_SUB)
                    lookStatusTv?.text = "平手！再来出拳！"
                    onPetReaction("game_move", "诶出一样啦！再来！", 1500L)
                }
                userBeat -> {
                    lookPhase = "dir_point"
                    lookStatusTv?.setTextColor(COL_MINT)
                    lookStatusTv?.text = "你出拳赢了！快指一个方向 👉"
                    lookRpsRow?.visibility = View.GONE
                    lookDirBox?.visibility = View.VISIBLE
                    clampRootInSafeArea()
                    onPetReaction("game_move", "唔…快指！我绝对躲得开~", 1800L)
                }
                else -> {
                    lookPhase = "dir_dodge"
                    lookStatusTv?.setTextColor(COL_LAVENDER)
                    lookStatusTv?.text = "她出拳赢了！快转头躲开她 👇"
                    lookRpsRow?.visibility = View.GONE
                    lookDirBox?.visibility = View.VISIBLE
                    clampRootInSafeArea()
                    onPetReaction("game_cheer", "嘿嘿到我指啦，看看这边！", 1800L)
                }
            }
        }, 380L)
    }

    private fun onLookDirectionChoice(userDir: String) {
        if (lookBusy || (lookPhase != "dir_point" && lookPhase != "dir_dodge")) return
        lookBusy = true
        Haptics.gameTap(context)
        val dirs = listOf("up", "down", "left", "right")
        // Give a super lively ~36% match chance so rounds resolve crisply within 1-3 exchanges!
        val petDir = if (Random.nextFloat() < 0.36f) userDir else dirs.filter { it != userDir }.random()
        onPetLookDir(petDir) // Literally whips her 3D head & hair in real time!!

        val isPointing = (lookPhase == "dir_point")
        val matched = (userDir == petDir)
        lookStageTv?.text = if (isPointing) {
            "你指 ${dirLabel(userDir)}  ·  她转头 ${dirLabel(petDir)}"
        } else {
            "你躲 ${dirLabel(userDir)}  ·  她指 ${dirLabel(petDir)}"
        }

        val gen = activeGen
        main.postDelayed({
            if (gen != activeGen || rootView == null) return@postDelayed
            lookBusy = false
            if (!matched) {
                // Dodged cleanly -> back to quick RPS!
                lookPhase = "rps"
                lookDirBox?.visibility = View.GONE
                lookRpsRow?.visibility = View.VISIBLE
                lookStatusTv?.setTextColor(COL_ACCENT)
                lookStatusTv?.text = if (isPointing) "被她躲开啦！再来出拳~" else "好险躲开啦！继续出拳~"
                onPetReaction("say", if (isPointing) "嘿嘿我躲开啦！" else "居然没骗到你！再来~", 1900L)
                return@postDelayed
            }

            // Matched -> Round Over!
            lookPhase = "over"
            lookDirBox?.visibility = View.GONE
            lookFooterRow?.visibility = View.VISIBLE
            val userWon = isPointing
            val (_, coins) = MemoryStore.get(context).recordLookWay(userWon)
            if (userWon) {
                lookSessionWins++
                Haptics.gameWin(context)
                lookStatusTv?.setTextColor(COL_MINT)
                lookStatusTv?.text = "🎉 抓中她的方向！你赢了 +$coins⭐"
                HerMood.set("sulky", 2, "玩看看这边被主人指中方向啦")
                onPetReaction("game_lose", listOf("呜哇怎么刚好转这边去了！", "不公平！重来重来🥺").random(), 3000L)
            } else {
                lookSessionLosses++
                Haptics.gameLose(context)
                lookStatusTv?.setTextColor(COL_LAVENDER)
                lookStatusTv?.text = "✨ 被 ${herNameProvider()} 骗中啦！+$coins⭐"
                HerMood.set("happy", 4, "玩看看这边成功骗到了主人")
                onPetReaction("game_win", listOf("哈哈中计啦！我赢喽✨", "嘿嘿我就猜你会往那边看😆").random(), 3000L)
            }
            lookScoreTv?.text = "你 $lookSessionWins : $lookSessionLosses 她"
        }, 620L)
    }

    // =========================================================================
    // 4. 🤔 你问我猜 (Two-Way Live Gemini AI Word Deduction Game!)
    // =========================================================================

    fun openGuessWord(petRect: Rect, safe: Rect, startMode: String = "user_guesses") {
        removeCurrentViewOnly()
        guessMode = startMode
        val card = makeCardContainer()
        card.addView(makeHeader("🤔 你问我猜") { openHub(lastPetRect, lastSafeArea) })

        // Mode switch pills
        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        val tabUser = makePillButton("她藏词 · 你来猜", primary = guessMode == "user_guesses", COL_LAVENDER) {
            if (guessMode != "user_guesses") openGuessWord(lastPetRect, lastSafeArea, "user_guesses")
        }.apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        }
        val tabPet = makePillButton("你藏词 · 她来猜", primary = guessMode == "pet_guesses", COL_LAVENDER) {
            if (guessMode != "pet_guesses") openGuessWord(lastPetRect, lastSafeArea, "pet_guesses")
        }.apply {
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        tabs.addView(tabUser)
        tabs.addView(tabPet)
        card.addView(tabs)

        val status = TextView(context).apply {
            textSize = 12f
            setTextColor(COL_LAVENDER)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        }
        card.addView(status)

        val logBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val sv = ScrollView(context).apply {
            background = roundedBg(COL_CELL, 14)
            addView(logBox)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(148)).apply { bottomMargin = dp(8) }
        }
        card.addView(sv)

        guessStatusTv = status
        guessLogBox = logBox
        guessScroll = sv

        if (guessMode == "user_guesses") {
            // Quick-question chips for effortless 1-thumb play!
            val quick = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
            }
            listOf("能吃吗？", "比手机大？", "常见物品？", "给个提示").forEachIndexed { idx, q ->
                quick.addView(TextView(context).apply {
                    text = q
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setTextColor(COL_LAVENDER)
                    paint.isFakeBoldText = true
                    setPadding(dp(6), dp(5), dp(6), dp(5))
                    background = roundedBg(COL_LAVENDER_SOFT, 10)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = dp(4)
                    }
                    setOnClickListener {
                        Haptics.gameTap(context)
                        submitUserGuessQuestion(q)
                    }
                })
            }
            card.addView(quick)
            guessQuickRow = quick

            // Type any custom question or direct guess!
            val inputRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
            }
            val edit = EditText(context).apply {
                hint = "提问或直接猜答案…"
                textSize = 13f
                setTextColor(COL_INK)
                setHintTextColor(COL_SUB)
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_SEND
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = roundedBg(Color.WHITE, 12, Color.parseColor("#3560442A"), 1)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            }
            val send = makePillButton("发问", true, COL_LAVENDER) {
                val txt = edit.text.toString().trim()
                if (txt.isNotEmpty()) {
                    edit.setText("")
                    submitUserGuessQuestion(txt)
                }
            }
            edit.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val txt = edit.text.toString().trim()
                    if (txt.isNotEmpty()) {
                        edit.setText("")
                        submitUserGuessQuestion(txt)
                    }
                    true
                } else false
            }
            inputRow.addView(edit)
            inputRow.addView(send)
            card.addView(inputRow)
            guessInputRow = inputRow
        } else {
            // One-thumb answer buttons for "You hide, she guesses!" (ZERO typing!)
            val ansBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
            }
            val row1 = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
            }
            row1.addView(makePillButton("✅ 是的", true, COL_MINT) { answerPetGuess("是的") }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) }
            })
            row1.addView(makePillButton("❌ 不是", true, COL_ROSE) { answerPetGuess("不是") }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) }
            })
            row1.addView(makePillButton("🤏 沾点边", false) { answerPetGuess("有一点沾边") }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val row2 = makePillButton("🎉 她猜中啦！", true, COL_ACCENT) { finishPetGuess(petWon = true) }
            ansBox.addView(row1)
            ansBox.addView(row2)
            card.addView(ansBox)
            guessPetAnsBox = ansBox
        }

        val footer = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        footer.addView(makePillButton("再来一题", true, COL_LAVENDER) {
            openGuessWord(lastPetRect, lastSafeArea, guessMode)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        footer.addView(makePillButton("换个游戏", false) { openHub(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(footer)
        guessFooterRow = footer

        val widthPx = (safe.width() - dp(24)).coerceAtMost(dp(306))
        attachCard(card, widthPx, petRect, safe, focusable = (guessMode == "user_guesses"))

        if (guessMode == "user_guesses") startUserGuessesRound() else startPetGuessesRound()
    }

    private fun appendGuessLine(speaker: String, text: String, isHer: Boolean) {
        val box = guessLogBox ?: return
        val tv = TextView(context).apply {
            this.text = "$speaker：$text"
            textSize = 12.5f
            setTextColor(if (isHer) COL_INK else COL_LAVENDER)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedBg(if (isHer) Color.WHITE else COL_LAVENDER_SOFT, 10)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(5) }
        }
        box.addView(tv)
        guessScroll?.post { guessScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun startUserGuessesRound() {
        val gen = activeGen
        guessOver = false
        guessBusy = true
        guessTurnsLeft = 8
        guessUserHist.clear()
        guessSecretWord = ""
        guessStatusTv?.text = "${herNameProvider()}正在心里偷偷想一个词…"
        guessFooterRow?.visibility = View.GONE

        Brain.startUserGuessWord(context) { start ->
            if (gen != activeGen || rootView == null) return@startUserGuessWord
            guessBusy = false
            guessSecretWord = start.secretWord
            guessCategory = start.category
            guessStatusTv?.text = "类别「${start.category}」· 剩余 $guessTurnsLeft 次机会"
            appendGuessLine(herNameProvider(), start.introLine, isHer = true)
            onPetReaction("say", start.introLine, 2800L)
        }
    }

    private fun submitUserGuessQuestion(q: String) {
        if (guessOver || guessBusy || guessSecretWord.isBlank()) return
        val gen = activeGen
        guessBusy = true
        appendGuessLine("你", q, isHer = false)
        guessTurnsLeft = (guessTurnsLeft - 1).coerceAtLeast(0)
        guessStatusTv?.text = "${herNameProvider()}思考回答中…"

        Brain.answerUserGuessQuestion(context, guessSecretWord, guessUserHist, q, guessTurnsLeft) { ans ->
            if (gen != activeGen || rootView == null) return@answerUserGuessQuestion
            guessBusy = false
            guessUserHist.add(q to ans.reply)
            appendGuessLine(herNameProvider(), ans.reply, isHer = true)

            if (ans.guessedRight) {
                guessOver = true
                val (_, coins) = MemoryStore.get(context).recordGuessWord(true, guessSecretWord, petWasGuesser = false)
                Haptics.gameWin(context)
                guessStatusTv?.setTextColor(COL_MINT)
                guessStatusTv?.text = "🎉 猜中啦「$guessSecretWord」！+$coins⭐"
                guessInputRow?.visibility = View.GONE
                guessQuickRow?.visibility = View.GONE
                guessFooterRow?.visibility = View.VISIBLE
                HerMood.set("happy", 3, "玩你问我猜被主人猜中了答案")
                onPetReaction("game_win", "哇居然猜中「$guessSecretWord」啦！", 3200L)
            } else if (guessTurnsLeft <= 0) {
                guessOver = true
                val (_, coins) = MemoryStore.get(context).recordGuessWord(false, guessSecretWord, petWasGuesser = false)
                Haptics.gameLose(context)
                guessStatusTv?.setTextColor(COL_ACCENT)
                guessStatusTv?.text = "💡 揭晓答案：「$guessSecretWord」 (+$coins⭐)"
                appendGuessLine(herNameProvider(), "哈哈机会用完啦，答案其实是「$guessSecretWord」~", isHer = true)
                guessInputRow?.visibility = View.GONE
                guessQuickRow?.visibility = View.GONE
                guessFooterRow?.visibility = View.VISIBLE
                onPetReaction("game_cheer", "哈哈答案是「$guessSecretWord」哦~", 3200L)
            } else {
                guessStatusTv?.text = "类别「$guessCategory」· 剩余 $guessTurnsLeft 次机会"
                onPetReaction("game_move", ans.reply, 2200L)
            }
        }
    }

    private fun startPetGuessesRound() {
        val gen = activeGen
        guessOver = false
        guessBusy = true
        guessPetHist.clear()
        guessPetLastQuestion = ""
        guessPetLastGuess = ""
        guessFooterRow?.visibility = View.GONE
        guessStatusTv?.text = "心里想好一个词，${herNameProvider()}来问你！"
        appendGuessLine("提示", "心里默默想好一个常见词（不用打字），点下面按钮回答她就行~", isHer = false)

        Brain.petGuessWordTurn(context, guessPetHist) { move ->
            if (gen != activeGen || rootView == null) return@petGuessWordTurn
            guessBusy = false
            guessPetLastQuestion = move.text
            guessPetLastGuess = move.guessedWord
            guessStatusTv?.text = "第 1/8 轮 · 她来推理"
            appendGuessLine(herNameProvider(), move.text, isHer = true)
            onPetReaction("say", move.text, 2400L)
        }
    }

    private fun answerPetGuess(answer: String) {
        if (guessOver || guessBusy) return
        val gen = activeGen
        guessBusy = true
        appendGuessLine("你", answer, isHer = false)
        guessPetHist.add(guessPetLastQuestion to answer)

        if (guessPetHist.size >= 8) {
            finishPetGuess(petWon = false)
            return
        }

        guessStatusTv?.text = "${herNameProvider()}推理中…"
        Brain.petGuessWordTurn(context, guessPetHist) { move ->
            if (gen != activeGen || rootView == null) return@petGuessWordTurn
            guessBusy = false
            guessPetLastQuestion = move.text
            guessPetLastGuess = move.guessedWord
            val step = guessPetHist.size + 1
            guessStatusTv?.text = if (move.isFinalGuess) "第 $step/8 轮 · 她大胆猜答案啦！" else "第 $step/8 轮 · 她来推理"
            appendGuessLine(herNameProvider(), move.text, isHer = true)
            onPetReaction(if (move.isFinalGuess) "game_cheer" else "game_move", move.text, 2400L)
        }
    }

    private fun finishPetGuess(petWon: Boolean) {
        guessOver = true
        guessBusy = false
        guessPetAnsBox?.visibility = View.GONE
        guessFooterRow?.visibility = View.VISIBLE
        val word = guessPetLastGuess.ifBlank { "你心里那个词" }
        val (_, coins) = MemoryStore.get(context).recordGuessWord(petWon, word, petWasGuesser = true)
        if (petWon) {
            Haptics.gameWin(context)
            guessStatusTv?.setTextColor(COL_MINT)
            guessStatusTv?.text = "🎉 ${herNameProvider()}猜中啦！+$coins⭐"
            appendGuessLine(herNameProvider(), "耶！被我推理出来了吧，我超聪明的✨", isHer = true)
            HerMood.set("excited", 4, "玩你藏词我来猜居然推理成功了")
            onPetReaction("game_win", "耶！被我猜中了吧✨", 3200L)
        } else {
            Haptics.gameLose(context)
            guessStatusTv?.setTextColor(COL_ACCENT)
            guessStatusTv?.text = "😅 8轮没猜出来，你赢啦！+$coins⭐"
            appendGuessLine(herNameProvider(), "呜哇投降投降，你想的是啥呀，快在聊天里告诉我！", isHer = true)
            HerMood.set("sulky", 2, "猜了8轮都没猜中主人想的词")
            onPetReaction("game_lose", "唔猜不出来啦，你藏得太难了🥺", 3200L)
        }
    }

    // =========================================================================
    // 5. 🎭 默契二选一 (3-Question Live Gemini Chemistry Quiz!)
    // =========================================================================

    fun openChoiceQuiz(petRect: Rect, safe: Rect) {
        removeCurrentViewOnly()
        val gen = activeGen
        val card = makeCardContainer()
        card.addView(makeHeader("🎭 默契二选一") { openHub(lastPetRect, lastSafeArea) })

        val loading = TextView(context).apply {
            text = "✨ ${herNameProvider()}正在给你出 3 道脑洞题并偷偷写预测…"
            textSize = 13f
            setTextColor(COL_SUB)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(22), dp(8), dp(22))
        }
        card.addView(loading)
        val widthPx = (safe.width() - dp(30)).coerceAtMost(dp(294))
        attachCard(card, widthPx, petRect, safe)

        Brain.generateChoiceQuiz(context) { list ->
            if (gen != activeGen || rootView == null) return@generateChoiceQuiz
            choiceQuestions = list
            choiceIdx = 0
            choiceMatches = 0
            choicePickedPrefs.clear()
            renderChoiceQuestion()
        }
    }

    private fun renderChoiceQuestion() {
        val q = choiceQuestions.getOrNull(choiceIdx) ?: run { renderChoiceFinal(); return }
        removeCurrentViewOnly()
        choiceAnswered = false
        val herName = herNameProvider()
        val card = makeCardContainer()
        card.addView(makeHeader("🎭 默契二选一 · ${choiceIdx + 1}/${choiceQuestions.size}") { openHub(lastPetRect, lastSafeArea) })

        val qTv = TextView(context).apply {
            text = q.question
            textSize = 14f
            setTextColor(COL_INK)
            paint.isFakeBoldText = true
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedBg(COL_CELL, 14)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        val sealedTv = TextView(context).apply {
            text = "💌 $herName 已经偷偷写好押注了，你选哪个？"
            textSize = 11.5f
            setTextColor(COL_LAVENDER)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        val revealTv = TextView(context).apply {
            textSize = 12.5f
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6); bottomMargin = dp(8)
            }
        }
        val nextBtn = makePillButton(if (choiceIdx + 1 < choiceQuestions.size) "下一题 →" else "看默契结果 ✨", true, COL_MINT) {
            choiceIdx++
            renderChoiceQuestion()
        }.apply { visibility = View.GONE }

        lateinit var btnA: TextView
        lateinit var btnB: TextView
        fun pickOpt(letter: String) {
            if (choiceAnswered) return
            choiceAnswered = true
            val matched = (letter == q.prediction)
            if (matched) choiceMatches++
            choicePickedPrefs.add(if (letter == "A") q.prefA else q.prefB)

            btnA.alpha = if (letter == "A") 1f else 0.5f
            btnB.alpha = if (letter == "B") 1f else 0.5f
            sealedTv.text = "💌 $herName 偷偷押的是：选项 ${q.prediction}"
            revealTv.visibility = View.VISIBLE
            nextBtn.visibility = View.VISIBLE
            if (matched) {
                Haptics.gameWin(context)
                revealTv.setTextColor(COL_MINT)
                revealTv.background = roundedBg(COL_MINT_SOFT, 12, COL_MINT, 1)
                revealTv.text = "✨ 默契命中！$herName：「${q.onMatch}」"
                onPetReaction("game_win", q.onMatch, 2600L)
            } else {
                Haptics.gameTap(context)
                revealTv.setTextColor(COL_ACCENT)
                revealTv.background = roundedBg(COL_ACCENT_SOFT, 12, COL_ACCENT, 1)
                revealTv.text = "😆 猜歪啦！$herName：「${q.onMiss}」"
                onPetReaction("game_lose", q.onMiss, 2600L)
            }
        }

        btnA = makePillButton("A. ${q.optionA}", false).apply {
            background = roundedBg(Color.WHITE, 14, Color.parseColor("#387D63D9"), 1)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) }
            setOnClickListener { Haptics.gameTap(context); pickOpt("A") }
        }
        btnB = makePillButton("B. ${q.optionB}", false).apply {
            background = roundedBg(Color.WHITE, 14, Color.parseColor("#38C67D4B"), 1)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setOnClickListener { Haptics.gameTap(context); pickOpt("B") }
        }

        card.addView(qTv)
        card.addView(sealedTv)
        card.addView(btnA)
        card.addView(btnB)
        card.addView(revealTv)
        card.addView(nextBtn)

        val widthPx = (lastSafeArea.width() - dp(30)).coerceAtMost(dp(294))
        attachCard(card, widthPx, lastPetRect, lastSafeArea)
    }

    private fun renderChoiceFinal() {
        removeCurrentViewOnly()
        val total = choiceQuestions.size.coerceAtLeast(3)
        val (_, coins) = MemoryStore.get(context).recordChoiceQuiz(choiceMatches, total, choicePickedPrefs)
        val title = when {
            choiceMatches >= total -> "💖 灵魂搭子！($choiceMatches/$total)"
            choiceMatches == 2 -> "✨ 默契满满！($choiceMatches/$total)"
            else -> "😆 居然猜歪啦 ($choiceMatches/$total)"
        }
        val card = makeCardContainer()
        card.addView(makeHeader("🎭 默契结果 · +$coins⭐") { openHub(lastPetRect, lastSafeArea) })

        val summary = TextView(context).apply {
            text = "$title\n\n获得 +$coins⭐ 星光币，而且你的偏好她已经悄悄记进小本本啦~"
            textSize = 13f
            setTextColor(COL_INK)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = roundedBg(COL_CELL, 14)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        card.addView(summary)

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(makePillButton("再测一组", true, COL_MINT) { openChoiceQuiz(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        row.addView(makePillButton("换个游戏", false) { openHub(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(row)

        val widthPx = (lastSafeArea.width() - dp(32)).coerceAtMost(dp(278))
        attachCard(card, widthPx, lastPetRect, lastSafeArea)
        Haptics.gameWin(context)
        HerMood.set("happy", 4, "和主人玩完默契二选一，记住了新的喜好")
        onPetReaction("game_win", if (choiceMatches >= 2) "嘿嘿我果然很懂你嘛✨" else "这下记牢你的口味啦~", 3400L)
    }

    // =========================================================================
    // 6. 🫣 桌面翻页 / 全屏躲猫猫极简倒计时角标 (Zero Spoiler Hints!)
    // =========================================================================

    fun showHideSeekHud(
        secondsLeft: Int,
        safe: Rect,
        desktopMode: Boolean = false,
        needGoHome: Boolean = false,
        onGoHome: (() -> Unit)? = null,
    ) {
        removeCurrentViewOnly()
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(8).toFloat()
            background = roundedBg(COL_BG, 999, COL_STROKE, 1)
            setPadding(dp(14), dp(7), dp(10), dp(7))
        }
        val timerTv = TextView(context).apply {
            text = if (desktopMode) "🫣 翻页找${herNameProvider()}  ${secondsLeft}s" else "🫣 找找${herNameProvider()}  ${secondsLeft}s"
            textSize = 13f
            setTextColor(COL_INK)
            paint.isFakeBoldText = true
        }
        val homeBtn = TextView(context).apply {
            text = "回桌面"
            textSize = 11.5f
            setTextColor(Color.WHITE)
            paint.isFakeBoldText = true
            background = roundedBg(COL_ACCENT, 999)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
            visibility = if (needGoHome && onGoHome != null) View.VISIBLE else View.GONE
            setOnClickListener {
                Haptics.gameTap(context)
                onGoHome?.invoke()
            }
        }
        val quitBtn = TextView(context).apply {
            text = "✕"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(COL_SUB)
            background = roundedBg(COL_CELL, 999)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) }
            setOnClickListener {
                Haptics.gameTap(context)
                onCancelHideSeek()
            }
        }
        pill.addView(timerTv)
        pill.addView(homeBtn)
        pill.addView(quitBtn)
        hideTimerTv = timerTv
        hideGoHomeBtn = homeBtn

        attachCard(pill, WindowManager.LayoutParams.WRAP_CONTENT, Rect(), safe, topCenterOnly = true)
    }

    fun updateHideSeekHud(secondsLeft: Int, desktopMode: Boolean = false, needGoHome: Boolean = false) {
        hideTimerTv?.text = if (desktopMode) "🫣 翻页找${herNameProvider()}  ${secondsLeft}s" else "🫣 找找${herNameProvider()}  ${secondsLeft}s"
        hideGoHomeBtn?.visibility = if (needGoHome) View.VISIBLE else View.GONE
    }

    fun showHideSeekResult(
        found: Boolean,
        elapsedMs: Long,
        isNewRecord: Boolean,
        coinsEarned: Int,
        stats: MemoryStore.GameStats,
        petRect: Rect,
        safe: Rect,
        durationSec: Int = 15,
        hiddenAppName: String = "",
    ) {
        removeCurrentViewOnly()
        val herName = herNameProvider()
        val card = makeCardContainer()
        val secStr = String.format(Locale.US, "%.1f", elapsedMs / 1000.0)
        val headTitle = if (found) "🎉 抓到 $herName 啦！+$coinsEarned⭐" else "😆 她藏赢啦！+$coinsEarned⭐"
        card.addView(makeHeader(headTitle) { openHub(lastPetRect, lastSafeArea) })

        val spotTag = if (hiddenAppName.isNotBlank()) "（藏在「$hiddenAppName」后面）" else ""
        val msg = TextView(context).apply {
            text = if (found) {
                val rec = if (isNewRecord) " · 破纪录✨" else ""
                "只用了 $secStr 秒就把她揪出来$spotTag$rec！\n获得 $coinsEarned 颗星光币（可回小家买摆件）\n累计抓到 ${stats.hideFound} 次 · 她藏赢 ${stats.hideEscaped} 次"
            } else {
                val where = if (hiddenAppName.isNotBlank()) "她一直躲在「$hiddenAppName」后面呢~" else "她得意地自己跳出来了~"
                "$durationSec 秒没找到她，$where\n安慰奖 +$coinsEarned⭐ · 抓到 ${stats.hideFound} 次 · 藏赢 ${stats.hideEscaped} 次"
            }
            textSize = 12.5f
            setTextColor(COL_SUB)
            setLineSpacing(dp(3).toFloat(), 1f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        card.addView(msg)

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(makePillButton(if (found) "再来一局" else "不服再来", true) {
            dismiss(notifyClosed = false)
            onStartHideSeek()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        row.addView(makePillButton("换个游戏", false) { openHub(lastPetRect, lastSafeArea) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(row)

        val widthPx = (safe.width() - dp(36)).coerceAtMost(dp(266))
        attachCard(card, widthPx, petRect, safe)
    }
}
