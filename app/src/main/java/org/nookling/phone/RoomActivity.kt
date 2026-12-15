package org.nookling.phone

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.EditText
import android.widget.Toast
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Her rotatable two-story cube home (assets/web/room.html), full screen.
 * Supports in-house chat, two-person friend visiting (via privacy-safe Visit Cards), and sending her out
 * to peek from screen edges.
 */
class RoomActivity : Activity() {

    private var web: WebView? = null
    private lateinit var prefs: Prefs
    private var loadedModel: String = ""
    private var loadedStyle: String = ""
    private val main = Handler(Looper.getMainLooper())
    private var lastRoomMusic = false
    private val roomMusicPoll = object : Runnable {
        override fun run() {
            val on = prefs.phoneStateAwareEnabled && prefs.musicGrooveEnabled && PhoneState.snapshot(this@RoomActivity).isMusicPlaying
            if (on != lastRoomMusic) {
                lastRoomMusic = on
                web?.evaluateJavascript("window.nookling&&window.nookling.setMusic&&window.nookling.setMusic($on)", null)
            }
            main.postDelayed(this, 3000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        PermissionRestore.run(this)
        SoundFx.warmUp(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        darkBarIcons(this)
        val v = Pages.webView(this, Bridge(), seeThrough = false) { recreate() }
        setContentView(v)
        web = v
        loadedModel = prefs.characterModel
        loadedStyle = prefs.renderStyle
        val accCsv = MemoryStore.get(this).activeAccessoriesCsv()
        v.loadUrl(Pages.roomUrl(loadedModel, loadedStyle, accCsv))
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
        web?.resumeTimers()
        Pages.setAwake(web, true)
        PetService.inApp(true)
        if (prefs.characterModel != loadedModel || prefs.renderStyle != loadedStyle) {
            loadedModel = prefs.characterModel
            loadedStyle = prefs.renderStyle
            val accCsv = MemoryStore.get(this).activeAccessoriesCsv()
            web?.loadUrl(Pages.roomUrl(loadedModel, loadedStyle, accCsv))
        } else {
            val accQ = JSONObject.quote(MemoryStore.get(this).activeAccessoriesCsv())
            web?.evaluateJavascript("window.nookling&&window.nookling.setAccessories&&window.nookling.setAccessories($accQ)", null)
        }
        syncProfile()
        main.removeCallbacks(roomMusicPoll)
        main.postDelayed(roomMusicPoll, 1500L)
    }

    override fun onPause() {
        main.removeCallbacks(roomMusicPoll)
        Pages.setAwake(web, false)
        web?.onPause()
        PetService.inApp(false)
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        web?.destroy()
        web = null
        super.onDestroy()
    }

    private fun syncProfile() {
        val store = MemoryStore.get(this)
        val name = JSONObject.quote(prefs.herName)
        val banner = JSONObject.quote(prefs.lastVisitorBanner)
        val latestMem = store.recentMemories(1).firstOrNull()?.text ?: ""
        val memQuote = JSONObject.quote(latestMem)
        web?.evaluateJavascript("window.nookling&&window.nookling.setProfile($name,$banner,$memQuote)", null)

        val snap = PhoneState.snapshot(this)
        val recentEv = store.recentEvents(1, withinMs = 40 * 60_000L).lastOrNull()
        val giftsArr = JSONArray()
        for (v in store.recentVisits(6)) {
            if (v.gift.isNotBlank() || v.summary.isNotBlank()) {
                giftsArr.put(
                    JSONObject()
                        .put("friendName", v.friendName)
                        .put("direction", v.direction)
                        .put("gift", v.gift.ifBlank { "一张小纸条" })
                        .put("summary", v.summary),
                )
            }
        }
        val checkinBonus = store.claimDailyRoomCheckin()
        if (checkinBonus > 0) {
            Toast.makeText(this, "每日回家签到 +$checkinBonus⭐ 星光币！", Toast.LENGTH_SHORT).show()
        }
        val shopJson = store.roomShopStateJson()
        val highlightsArr = JSONArray()
        for (h in store.todayHighlightsList()) highlightsArr.put(h)

        val activeLiving = LivingPlanEngine.activeRoomTask(store)
        val activePlan = store.activeHerPlanNote()
        val activePlanSpec = activePlan?.let { n -> NotebookEngine.HER_PLANS.firstOrNull { it.id == n.planId } }
        val keepsakesArr = KeepsakeStore.exportJson(store, prefs.herName)
        val livingJson = LivingPlanEngine.exportStateJson(store)

        val ctxJson = JSONObject().apply {
            put("mood", HerMood.current())
            put("moodZh", HerMood.currentLabelZh())
            put("recentEventKind", recentEv?.kind ?: "")
            put("recentEventDetail", recentEv?.detail ?: "")
            put("batteryPct", snap.batteryPct)
            put("isCharging", snap.isCharging)
            val musicNow = prefs.phoneStateAwareEnabled && prefs.musicGrooveEnabled && snap.isMusicPlaying
            lastRoomMusic = musicNow
            put("isMusicPlaying", musicNow)
            put("isLateNight", snap.isLateNight)
            put("hour", snap.hour)
            put("characterModel", prefs.characterModel)
            put("petRunning", PetService.running)
            put("focusLockModeEnabled", prefs.focusLockModeEnabled)
            put("focusLockEndAt", prefs.focusLockEndAtMs)
            put("focusLockDurationMin", prefs.focusLockDurationMin)
            put("gifts", giftsArr)
            put("shop", shopJson)
            put("diaries", store.diaryEntriesJson())
            put("todayHighlights", highlightsArr)
            put("checkinBonus", checkinBonus)
            put("notebook", NotebookEngine.exportNotebookStateJson(store, prefs.herName))
            put("living", livingJson)
            put("keepsakes", keepsakesArr)
            put("fishDex", FishStore.exportDexJson(store))
            put("activeCompanionStyle", RapportStore.activeCompanionStyle(store))
            put(
                "activePlan",
                when {
                    activeLiving != null -> JSONObject()
                        .put("id", activeLiving.optString("planId"))
                        .put("title", activeLiving.optString("title"))
                        .put("doingText", "在屋里忙着「${activeLiving.optString("title")}」· ${activeLiving.optString("stageTitle")}")
                        .put("stage", activeLiving.optInt("stage", 0))
                    activePlan != null && activePlanSpec != null -> JSONObject()
                        .put("id", activePlanSpec.id)
                        .put("title", activePlanSpec.title)
                        .put("doingText", activePlanSpec.roomDoingText)
                        .put("noteId", activePlan.id)
                    else -> JSONObject.NULL
                },
            )
        }.toString()
        val ctxQuote = JSONObject.quote(ctxJson)
        web?.evaluateJavascript("window.nookling&&window.nookling.setRoomContext&&window.nookling.setRoomContext($ctxQuote)", null)
    }

    /** window.nooklingAndroid in assets/web/room.js */
    inner class Bridge {
        @JavascriptInterface
        fun ready() = runOnUiThread { syncProfile() }

        @JavascriptInterface
        fun letOut() = runOnUiThread { letHerOut() }

        @JavascriptInterface
        fun memory() = runOnUiThread { startActivity(Intent(this@RoomActivity, MemoryActivity::class.java)) }

        @JavascriptInterface
        fun getNotebook(): String =
            NotebookEngine.exportNotebookStateJson(MemoryStore.get(this@RoomActivity), prefs.herName).toString()

        @JavascriptInterface
        fun addNote(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                val store = MemoryStore.get(this@RoomActivity)
                val whenTxt = j.optString("whenLabel", "").trim()
                val parsed = if (whenTxt.isNotBlank()) NotebookEngine.parseChineseTimeSpec(whenTxt) else null
                store.addNote(
                    page = j.optString("page", "user"),
                    text = j.optString("text", ""),
                    detail = j.optString("detail", ""),
                    source = "书桌小本子",
                    whenLabel = whenTxt,
                    happensAt = parsed?.happensAtMs,
                    followUpAfter = parsed?.followUpAfterMs,
                    manualEdit = true,
                    createLinkedThread = parsed != null,
                )
                Haptics.gameTap(this@RoomActivity)
                pushNotebookToRoom()
            }
        }

        @JavascriptInterface
        fun updateNote(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                val store = MemoryStore.get(this@RoomActivity)
                val id = j.getLong("id")
                if (j.optBoolean("acceptInvite", false)) {
                    NotebookEngine.acceptPendingInvite(store, id)
                } else {
                    val hasWhen = j.has("whenLabel")
                    val whenTxt = if (hasWhen) j.optString("whenLabel", "").trim() else null
                    val clearSched = j.optBoolean("clearSchedule", false) || (hasWhen && whenTxt.isNullOrBlank())
                    val parsed = if (!clearSched && !whenTxt.isNullOrBlank()) NotebookEngine.parseChineseTimeSpec(whenTxt) else null
                    store.updateNote(
                        id = id,
                        page = if (j.has("page")) j.optString("page") else null,
                        text = if (j.has("text")) j.optString("text") else null,
                        detail = if (j.has("detail")) j.optString("detail") else null,
                        status = if (j.has("status")) j.optString("status") else null,
                        whenLabel = whenTxt,
                        happensAt = parsed?.happensAtMs,
                        followUpAfter = parsed?.followUpAfterMs,
                        clearSchedule = clearSched,
                        resetAskState = j.optBoolean("resetAskState", false) || (parsed != null),
                        outcome = if (j.has("outcome")) j.optString("outcome") else null,
                        feeling = if (j.has("feeling")) j.optString("feeling") else null,
                        historyEntry = j.optString("historyEntry", ""),
                        manualEdit = true,
                    )
                }
                Haptics.gameTap(this@RoomActivity)
                pushNotebookToRoom()
            }
        }

        @JavascriptInterface
        fun deleteNote(id: Long) = runOnUiThread {
            MemoryStore.get(this@RoomActivity).deleteNote(id)
            Haptics.gameTap(this@RoomActivity)
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun startHerPlan(planId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            NotebookEngine.startHerPlan(store, planId.ifBlank { NotebookEngine.PLAN_WHALE_BOOKMARK })
            Haptics.gameWin(this@RoomActivity)
            SoundFx.equip(this@RoomActivity)
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun advanceHerPlan(planId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            LivingPlanEngine.advancePlanOneSoloStep(store, planId)
            Haptics.gameTap(this@RoomActivity)
            SoundFx.equip(this@RoomActivity)
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun setPlanColor(planId: String, colorId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            LivingPlanEngine.setPlanColor(store, planId, colorId)
            Haptics.gameTap(this@RoomActivity)
            SoundFx.equip(this@RoomActivity)
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun nameWhaleBookmark(customName: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val ks = LivingPlanEngine.nameWhaleBookmark(store, customName)
            if (ks != null) {
                Haptics.gameWin(this@RoomActivity)
                SoundFx.win(this@RoomActivity)
                Toast.makeText(this@RoomActivity, "书签取名「${ks.customName}」并收进纪念品啦 🔖", Toast.LENGTH_SHORT).show()
            }
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun answerShare(shareId: String, optionId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val feedback = LivingPlanEngine.answerShare(this@RoomActivity, store, shareId, optionId)
            Haptics.gameTap(this@RoomActivity)
            SoundFx.equip(this@RoomActivity)
            if (feedback.isNotBlank()) {
                Toast.makeText(this@RoomActivity, feedback, Toast.LENGTH_SHORT).show()
            }
            pushNotebookToRoom()
            syncProfile()
        }

        @JavascriptInterface
        fun setKeepsakePlacement(id: String, placement: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            KeepsakeStore.setPlacement(store, id, placement)
            Haptics.gameTap(this@RoomActivity)
            syncProfile()
        }

        @JavascriptInterface
        fun setCompanionStyle(styleId: String, remember: Boolean) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            RapportStore.setSessionStyle(styleId)
            if (remember && styleId.isNotBlank()) {
                RapportStore.rememberCompanionStyle(store, styleId)
            }
            Haptics.gameTap(this@RoomActivity)
        }

        @JavascriptInterface
        fun toggleOrbitFish(speciesId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val (ok, msg) = FishStore.toggleOrbitFish(store, speciesId)
            if (ok) {
                Haptics.gameTap(this@RoomActivity)
                SoundFx.equip(this@RoomActivity)
                PetService.syncOrbitFish()
            }
            if (msg.isNotBlank()) Toast.makeText(this@RoomActivity, msg, Toast.LENGTH_SHORT).show()
            syncProfile()
        }

        @JavascriptInterface
        fun toggleRoomFish(speciesId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val (ok, msg) = FishStore.toggleRoomFish(store, speciesId)
            if (ok) {
                Haptics.gameTap(this@RoomActivity)
                SoundFx.pop(this@RoomActivity)
            }
            if (msg.isNotBlank()) Toast.makeText(this@RoomActivity, msg, Toast.LENGTH_SHORT).show()
            syncProfile()
        }

        @JavascriptInterface
        fun setFishRoomMode(mode: String) = runOnUiThread {
            val msg = FishStore.setRoomDisplayMode(MemoryStore.get(this@RoomActivity), mode)
            Haptics.gameTap(this@RoomActivity)
            Toast.makeText(this@RoomActivity, msg, Toast.LENGTH_SHORT).show()
            syncProfile()
        }

        @JavascriptInterface
        fun startDesktopFishing() = runOnUiThread {
            if (!android.provider.Settings.canDrawOverlays(this@RoomActivity)) {
                Toast.makeText(this@RoomActivity, "先允许小窝「显示在其他应用上层」才能去桌面钓鱼哦", Toast.LENGTH_LONG).show()
                return@runOnUiThread
            }
            prefs.shown = true
            PetService.send(this@RoomActivity, PetService.ACTION_START_FISHING)
            moveTaskToBack(true)
        }

        @JavascriptInterface
        fun proposePlanInvite(planId: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val spec = NotebookEngine.HER_PLANS.firstOrNull { it.id == planId } ?: NotebookEngine.HER_PLANS.first()
            NotebookEngine.proposeSharedIdea(store, spec.inviteProposal, source = "小屋计划")
            Haptics.gameTap(this@RoomActivity)
            pushNotebookToRoom()
        }

        @JavascriptInterface
        fun settings() = runOnUiThread { startActivity(Intent(this@RoomActivity, SettingsActivity::class.java)) }

        @JavascriptInterface
        fun wardrobe() = runOnUiThread {
            startActivity(Intent(this@RoomActivity, SettingsActivity::class.java).putExtra("open", "wardrobe"))
        }

        @JavascriptInterface
        fun visit() = runOnUiThread { showVisitDialog() }

        @JavascriptInterface
        fun openFocusWhitelist() = runOnUiThread {
            startActivity(Intent(this@RoomActivity, SettingsActivity::class.java).putExtra("open", "focus_whitelist"))
        }

        @JavascriptInterface
        fun getHistory(): String {
            val arr = JSONArray()
            for (m in MemoryStore.get(this@RoomActivity).recentMessages(60)) {
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("role", m.role)
                        .put("text", m.text)
                        .put("appName", m.appName)
                        .put("hadScreen", m.hadScreen)
                        .put("at", m.at),
                )
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun getHistoryPaged(limit: Int, beforeId: Long, keyword: String): String {
            val store = MemoryStore.get(this@RoomActivity)
            val lim = limit.coerceIn(10, 120)
            val list = store.pagedMessages(lim + 1, beforeId, keyword)
            val hasMore = list.size > lim
            val slice = if (hasMore) list.drop(1) else list
            val arr = JSONArray()
            for (m in slice) {
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("role", m.role)
                        .put("text", m.text)
                        .put("appName", m.appName)
                        .put("hadScreen", m.hadScreen)
                        .put("at", m.at),
                )
            }
            return JSONObject()
                .put("total", store.totalMessageCount())
                .put("hasMore", hasMore)
                .put("items", arr)
                .toString()
        }

        @JavascriptInterface
        fun clearChatHistory() = runOnUiThread {
            MemoryStore.get(this@RoomActivity).clearMessages()
            Toast.makeText(this@RoomActivity, "已清空历史对话记录", Toast.LENGTH_SHORT).show()
        }

        @JavascriptInterface
        fun startFocusLock(minutes: Int, enableLock: Boolean): Boolean {
            val m = minutes.coerceIn(1, 180)
            prefs.focusLockModeEnabled = enableLock
            if (!enableLock) {
                PetService.stopFocusLock(this@RoomActivity)
                return true
            }
            if (!Settings.canDrawOverlays(this@RoomActivity)) {
                runOnUiThread {
                    Toast.makeText(this@RoomActivity, "开启锁屏防刷需先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                return false
            }
            runOnUiThread {
                PetService.startFocusLock(this@RoomActivity, m)
                Toast.makeText(this@RoomActivity, "🔒 已开启 ${m} 分钟专注锁屏，刷其他软件她会立刻拦住你！", Toast.LENGTH_LONG).show()
            }
            return true
        }

        @JavascriptInterface
        fun stopFocusLock() = runOnUiThread {
            PetService.stopFocusLock(this@RoomActivity)
        }

        @JavascriptInterface
        fun setLightBars(darkIcons: Boolean) = runOnUiThread {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = darkIcons
                isAppearanceLightNavigationBars = darkIcons
            }
        }

        @JavascriptInterface
        fun buyOrToggleDecor(id: String) = runOnUiThread {
            val store = MemoryStore.get(this@RoomActivity)
            val (ok, msg) = store.buyOrToggleRoomItem(id)
            if (ok) {
                Haptics.gameWin(this@RoomActivity)
                SoundFx.win(this@RoomActivity)
            } else {
                Haptics.gameMiss(this@RoomActivity)
            }
            val qMsg = JSONObject.quote(msg)
            val qShop = JSONObject.quote(store.roomShopStateJson().toString())
            web?.evaluateJavascript("window.nookling&&window.nookling.onShopUpdated&&window.nookling.onShopUpdated($ok,$qMsg,$qShop)", null)
        }

        @JavascriptInterface
        fun writeTodayDiary() = runOnUiThread {
            Brain.generateDailyDiary(this@RoomActivity) { ok, msg, entriesJson ->
                if (ok) Haptics.gameWin(this@RoomActivity)
                val qMsg = JSONObject.quote(msg)
                val qEntries = JSONObject.quote(entriesJson)
                web?.evaluateJavascript("window.nookling&&window.nookling.onDiaryUpdated&&window.nookling.onDiaryUpdated($ok,$qMsg,$qEntries)", null)
            }
        }

        @JavascriptInterface
        fun completeFocus(minutes: Int) = runOnUiThread {
            // Avoid double-awarding if PetService already finished the persisted Focus Lock session
            val wasLockActive = prefs.focusLockEndAtMs > 0L
            if (wasLockActive) {
                prefs.focusLockEndAtMs = 0L
                PetService.stopFocusLock(this@RoomActivity)
            }
            val store = MemoryStore.get(this@RoomActivity)
            val reward = store.recordFocusCompleted(minutes)
            Haptics.gameWin(this@RoomActivity)
            SoundFx.win(this@RoomActivity)
            val qShop = JSONObject.quote(store.roomShopStateJson().toString())
            web?.evaluateJavascript("window.nookling&&window.nookling.onFocusReward&&window.nookling.onFocusReward($minutes,$reward,$qShop)", null)
        }

        @JavascriptInterface
        fun haptic(kind: String) {
            when (kind) {
                "win" -> Haptics.gameWin(this@RoomActivity)
                "bonus" -> Haptics.gameBonus(this@RoomActivity)
                else -> Haptics.gameTap(this@RoomActivity)
            }
        }

        @JavascriptInterface
        fun sendRoomChat(text: String) = runOnUiThread {
            Brain.chat(
                this@RoomActivity,
                text,
                appInfo = null,
                screenshotBase64 = null,
                screenState = "in_room",
            ) { reply, isError ->
                val q = JSONObject.quote(reply)
                web?.evaluateJavascript("window.nookling&&window.nookling.onChatReply($q,$isError)", null)
                if (!isError) syncProfile()
            }
        }
    }

    private fun letHerOut() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许小窝「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val wasPermHidden = prefs.appearanceMode == Prefs.MODE_HIDDEN || prefs.lastPermanentHideAt > 0L
        val action = when {
            wasPermHidden -> PetService.ACTION_SUMMON_BACK
            prefs.appearanceMode == Prefs.MODE_ALWAYS -> PetService.ACTION_SHOW
            else -> PetService.ACTION_PEEK_NOW
        }
        PetService.send(this, action)
        val tip = when {
            wasPermHidden -> "去把她重新喊回屏幕上了，看她会不会闹小脾气~"
            prefs.appearanceMode == Prefs.MODE_ALWAYS -> "她到屏幕上了，回到桌面就能看到"
            else -> "回到桌面，她马上从边缘探出脑袋~"
        }
        Toast.makeText(this, tip, Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    // ---- Two-person visiting dialog (privacy-safe Visit Cards & Return Notes) ----

    private fun showVisitDialog() {
        val visits = MemoryStore.get(this).recentVisits(5)
        val recentText = if (visits.isEmpty()) {
            "还没有串门记录。\n\n把你的「串门名片」发给朋友，或粘贴朋友的名片即可互相串门（只含公开性格和公开近况，绝不含 API Key 与私密记忆）。"
        } else {
            visits.joinToString("\n\n") { v ->
                val tag = if (v.direction == "out") "我去串门" else "朋友来访"
                "[$tag] ${v.friendName}\n${v.summary}" + if (v.gift.isNotBlank()) "\n伴手礼：${v.gift}" else ""
            }
        }

        AlertDialog.Builder(this)
            .setTitle("互相串门")
            .setMessage(recentText)
            .setPositiveButton("去朋友家 / 收纸条") { _, _ -> promptPasteVisitCode() }
            .setNeutralButton("复制我的串门名片") { _, _ ->
                val code = VisitManager.exportMyCard(this)
                copyToClipboard("小窝串门名片", code)
                Toast.makeText(this, "已复制我的串门名片，发给朋友粘贴即可！", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun promptPasteVisitCode() {
        val edit = EditText(this).apply {
            hint = "粘贴朋友发来的 NOOKLING-VISIT:... 名片或回访纸条"
            minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle("粘贴串门码")
            .setView(edit)
            .setPositiveButton("确定") { _, _ ->
                val raw = edit.text.toString().trim()
                val card = VisitManager.parse(raw)
                if (card == null) {
                    Toast.makeText(this, "看不懂这串串门码，确认有没有复制完整", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                if (card.kind == "note") {
                    val summary = VisitManager.receiveIncomingNote(this, card)
                    syncProfile()
                    AlertDialog.Builder(this)
                        .setTitle("收到朋友的串门纸条！")
                        .setMessage("$summary\n\n伴手礼已经放到一楼茶几上了~")
                        .setPositiveButton("开心收下", null)
                        .show()
                } else {
                    Toast.makeText(this, "带 ${prefs.herName} 去 ${card.ownerName}家串门中…", Toast.LENGTH_SHORT).show()
                    Brain.generateVisit(this, card) { ok, diary, gift, returnNote ->
                        if (!ok) {
                            Toast.makeText(this, diary, Toast.LENGTH_LONG).show()
                            return@generateVisit
                        }
                        val noteCode = VisitManager.exportReturnNote(this, returnNote, gift)
                        AlertDialog.Builder(this)
                            .setTitle("${prefs.herName}串门回来了！")
                            .setMessage("$diary\n\n带回的伴手礼：$gift\n\n给对方留的纸条：\n「$returnNote」")
                            .setPositiveButton("复制回访纸条发给朋友") { _, _ ->
                                copyToClipboard("小窝回访纸条", noteCode)
                                Toast.makeText(this, "已复制回访纸条，发给朋友粘贴到「串门」里就能收到！", Toast.LENGTH_LONG).show()
                            }
                            .setNegativeButton("好的", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun pushNotebookToRoom() {
        val q = JSONObject.quote(NotebookEngine.exportNotebookStateJson(MemoryStore.get(this), prefs.herName).toString())
        web?.evaluateJavascript("window.nookling&&window.nookling.onNotebookUpdated&&window.nookling.onNotebookUpdated($q)", null)
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
