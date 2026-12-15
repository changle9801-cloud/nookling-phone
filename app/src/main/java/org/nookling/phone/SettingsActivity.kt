package org.nookling.phone

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

/** The page is light: the status bar's clock and icons dark on it, not white and lost. */
fun darkBarIcons(activity: Activity) {
    WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
        isAppearanceLightStatusBars = true
        isAppearanceLightNavigationBars = true
    }
}

/**
 * Boutique Settings page rendered locally from assets/web/settings.html:
 * - Multi-provider API connection manager (OpenAI, DeepSeek, Claude native, Gemini, OpenRouter, SiliconFlow, Ollama, Custom)
 * - Separate chat & 👁️ screen-look vision model routing
 * - Appearance mode, interval, visual 4-edge picker, eye/app-awareness switches, size
 * - Character card & live Android permission checklist
 */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private var web: WebView? = null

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
        val openTarget = intent?.getStringExtra("open")?.trim().orEmpty()
        val url = if (openTarget.isNotEmpty()) "${Pages.SETTINGS}?open=${Uri.encode(openTarget)}" else Pages.SETTINGS
        v.loadUrl(url)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val w = web
        if (w != null) {
            w.evaluateJavascript(
                "(function(){return window.nooklingSettings&&window.nooklingSettings.handleBack?window.nooklingSettings.handleBack():false;})()",
            ) { res ->
                if (res != "true") {
                    super.onBackPressed()
                }
            }
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
        web?.resumeTimers()
        PetService.inApp(true)
        pushState()
    }

    override fun onPause() {
        web?.onPause()
        PetService.inApp(false)
        super.onPause()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        pushState()
    }

    private fun buildStateJson(): String {
        val conns = ApiConnections.list(prefs)
        val connArr = JSONArray()
        for (c in conns) connArr.put(c.toJson(maskKey = true))

        val notesOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val batOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

        return JSONObject().apply {
            put("connections", connArr)
            put("activeChatConnId", prefs.activeChatConnId)
            put("activeVisionConnId", prefs.activeVisionConnId)
            put("callsToday", MemoryStore.get(this@SettingsActivity).callsToday())
            put("dailyCallCap", prefs.dailyCallCap)

            put("serviceRunning", PetService.running)
            put("appearanceMode", prefs.appearanceMode)
            put("entryStyle", prefs.entryStyle)
            put("peekMinutes", prefs.peekMinutes)
            put("edgeTop", prefs.edgeTop)
            put("edgeBottom", prefs.edgeBottom)
            put("edgeLeft", prefs.edgeLeft)
            put("edgeRight", prefs.edgeRight)
            put("eyeEnabled", prefs.eyeEnabled)
            put("appAwareEnabled", prefs.appAwareEnabled)
            put("aiReactEnabled", prefs.aiReactEnabled)
            put("pokeAiMode", prefs.pokeAiMode)
            put("pokeAiThreshold", prefs.pokeAiThreshold)
            put("edgeKnockEnabled", prefs.edgeKnockEnabled)
            put("shakeSummonEnabled", prefs.shakeSummonEnabled)
            put("idleWanderEnabled", prefs.idleWanderEnabled)
            put("activityMode", prefs.activityMode)
            put("typingDodgeEnabled", prefs.typingDodgeEnabled)
            put("typingDodgeMode", prefs.typingDodgeMode)
            put("gameInviteEnabled", prefs.gameInviteEnabled)
            put("screenMotionReactEnabled", prefs.screenMotionReactEnabled)
            put("dynamicIslandEnabled", prefs.dynamicIslandEnabled)
            put("islandMusicHangEnabled", prefs.islandMusicHangEnabled)
            put("islandPeekEnabled", prefs.islandPeekEnabled)
            put("islandStayHangEnabled", prefs.islandStayHangEnabled)
            put("islandWidthDp", prefs.islandWidthDp)
            put("islandOffsetYDp", prefs.islandOffsetYDp)
            put(
                "islandSummary",
                DynamicIsland.formatSummary(
                    DynamicIsland.detect(this@SettingsActivity, windowManager, prefs),
                    this@SettingsActivity,
                ),
            )
            put("autoScreenInteractEnabled", prefs.autoScreenInteractEnabled)
            put("dragLedgeGuidesEnabled", prefs.dragLedgeGuidesEnabled)
            put("hapticsEnabled", prefs.hapticsEnabled)
            put("sfxEnabled", prefs.sfxEnabled)
            put("sfxVolume", prefs.sfxVolume.toDouble())
            put("sfxRespectSilent", prefs.sfxRespectSilent)
            put("phoneStateAwareEnabled", prefs.phoneStateAwareEnabled)
            put("musicGrooveEnabled", prefs.musicGrooveEnabled)
            put("notifyKnockEnabled", prefs.notifyKnockEnabled)
            put("notifyKnockChat", prefs.notifyKnockChat)
            put("notifyKnockSms", prefs.notifyKnockSms)
            put("notifyKnockWork", prefs.notifyKnockWork)
            put("notifyKnockOther", prefs.notifyKnockOther)
            put("notifyKnockShowSender", prefs.notifyKnockShowSender)
            put("autoTidyEnabled", prefs.autoTidyEnabled)
            put("activeWatchEnabled", prefs.activeWatchEnabled)
            put("activeWatchSeconds", prefs.activeWatchSeconds)
            put("activeWatchSkipChatApps", prefs.activeWatchSkipChatApps)
            put("activeWatchChattiness", prefs.activeWatchChattiness)
            put("ledges", LedgeStore.summaryJson(prefs))
            put("size", prefs.size)

            put("characterModel", prefs.characterModel)
            put("renderStyle", prefs.renderStyle)
            put("accessories", MemoryStore.get(this@SettingsActivity).accessoriesStateJson())
            put("herName", prefs.herName)
            put("ownerName", prefs.ownerName)
            put("persona", prefs.persona)
            put("extraBlacklist", prefs.extraBlacklist)
            put("blockedAppsCount", prefs.blockedApps.size)
            put("noReadAppsCount", prefs.noReadApps.size)
            put("focusWhitelistCount", prefs.focusWhitelistApps.size)
            put("focusLockEndAt", prefs.focusLockEndAtMs)

            put("permOverlay", Settings.canDrawOverlays(this@SettingsActivity))
            put("permUsage", AppTracker.hasPermission(this@SettingsActivity))
            put("permEye", ScreenEyeService.running)
            put("permEyeState", ScreenEyeService.status(this@SettingsActivity))
            put("permNotify", MessageNoticeService.running)
            put("permNotifyState", MessageNoticeService.status(this@SettingsActivity))
            put("permNotes", notesOk)
            put("permBattery", batOk)
        }.toString()
    }

    private fun pushState() {
        val q = JSONObject.quote(buildStateJson())
        web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.render($q)", null)
    }

    private fun pushTestResult(targetId: String, ok: Boolean, msg: String) {
        val t = JSONObject.quote(targetId)
        val m = JSONObject.quote(msg)
        web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.onTestResult($t,$ok,$m)", null)
    }

    private fun pushModelsResult(ok: Boolean, models: List<String>, msg: String) {
        val arr = JSONArray()
        for (m in models) arr.put(m)
        val arrQuote = JSONObject.quote(arr.toString())
        val msgQuote = JSONObject.quote(msg)
        web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.onModelsFetched($ok,$arrQuote,$msgQuote)", null)
    }

    private fun notifyService() {
        if (PetService.running) PetService.send(this, PetService.ACTION_REFRESH_SETTINGS)
    }

    private fun notifyLedgesChanged() {
        if (PetService.running) PetService.send(this, PetService.ACTION_REFRESH_LEDGES)
    }

    inner class Bridge {
        @JavascriptInterface
        fun getState(): String = buildStateJson()

        @JavascriptInterface
        fun close() = runOnUiThread { finish() }

        @JavascriptInterface
        fun saveConnection(jsonStr: String) = runOnUiThread {
            runCatching {
                val obj = JSONObject(jsonStr)
                val incoming = ApiConnection.fromJson(obj)
                val isEdit = obj.optString("id").isNotBlank()
                ApiConnections.upsert(prefs, incoming, keepExistingKeyIfBlank = isEdit)
                pushState()
            }.onFailure {
                Toast.makeText(this@SettingsActivity, "保存连接失败：${it.message}", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun deleteConnection(id: String) = runOnUiThread {
            ApiConnections.delete(prefs, id)
            pushState()
        }

        @JavascriptInterface
        fun setActiveChat(id: String) = runOnUiThread {
            prefs.activeChatConnId = id
            pushState()
        }

        @JavascriptInterface
        fun setActiveVision(id: String) = runOnUiThread {
            prefs.activeVisionConnId = id
            pushState()
        }

        @JavascriptInterface
        fun setDailyCap(cap: Int) = runOnUiThread {
            prefs.dailyCallCap = cap
            pushState()
        }

        @JavascriptInterface
        fun testSavedConnection(id: String) = runOnUiThread {
            val conn = ApiConnections.list(prefs).firstOrNull { it.id == id }
            if (conn == null) {
                pushTestResult(id, false, "找不到这条连接")
                return@runOnUiThread
            }
            Brain.testConnection(conn) { ok, msg -> pushTestResult(id, ok, msg) }
        }

        @JavascriptInterface
        fun testDraftConnection(jsonStr: String) = runOnUiThread {
            val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return@runOnUiThread
            var draft = ApiConnection.fromJson(obj)
            val editId = obj.optString("id")
            if (editId.isNotBlank() && draft.apiKey.isBlank()) {
                val old = ApiConnections.list(prefs).firstOrNull { it.id == editId }
                if (old != null) draft = draft.copy(apiKey = old.apiKey)
            }
            Brain.testConnection(draft) { ok, msg -> pushTestResult("", ok, msg) }
        }

        @JavascriptInterface
        fun fetchDraftModels(jsonStr: String) = runOnUiThread {
            val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return@runOnUiThread
            var draft = ApiConnection.fromJson(obj)
            val editId = obj.optString("id")
            if (editId.isNotBlank() && draft.apiKey.isBlank()) {
                val old = ApiConnections.list(prefs).firstOrNull { it.id == editId }
                if (old != null) draft = draft.copy(apiKey = old.apiKey)
            }
            Brain.fetchModels(draft) { ok, models, msg -> pushModelsResult(ok, models, msg) }
        }

        @JavascriptInterface
        fun setAppearanceMode(mode: String) = runOnUiThread {
            prefs.appearanceMode = mode
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setEntryStyle(style: String) = runOnUiThread {
            prefs.entryStyle = when (style) {
                Prefs.ENTRY_MIX, Prefs.ENTRY_EDGE -> style
                else -> Prefs.ENTRY_DEPTH_RUN
            }
            pushState()
        }

        @JavascriptInterface
        fun previewDepthRunNow() = runOnUiThread { triggerPreviewDepthRunNow() }

        @JavascriptInterface
        fun setPeekMinutes(minutes: Int) = runOnUiThread {
            prefs.peekMinutes = minutes
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setEdge(edge: String, enabled: Boolean) = runOnUiThread {
            if (!enabled) {
                val count = listOf(prefs.edgeBottom, prefs.edgeLeft, prefs.edgeRight, prefs.edgeTop).count { it }
                if (count <= 1) {
                    Toast.makeText(this@SettingsActivity, "至少保留一条探头边哦", Toast.LENGTH_SHORT).show()
                    pushState()
                    return@runOnUiThread
                }
            }
            when (edge) {
                Prefs.EDGE_TOP -> prefs.edgeTop = enabled
                Prefs.EDGE_BOTTOM -> prefs.edgeBottom = enabled
                Prefs.EDGE_LEFT -> prefs.edgeLeft = enabled
                Prefs.EDGE_RIGHT -> prefs.edgeRight = enabled
            }
            pushState()
        }

        @JavascriptInterface
        fun setEyeEnabled(enabled: Boolean) = runOnUiThread {
            prefs.eyeEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setAppAware(enabled: Boolean) = runOnUiThread {
            prefs.appAwareEnabled = enabled
            pushState()
        }

        @JavascriptInterface
        fun setAiReact(enabled: Boolean) = runOnUiThread {
            prefs.aiReactEnabled = enabled
            pushState()
        }

        @JavascriptInterface
        fun setPokeAiMode(mode: String) = runOnUiThread {
            prefs.pokeAiMode = mode
            pushState()
        }

        @JavascriptInterface
        fun setPokeAiThreshold(n: Int) = runOnUiThread {
            prefs.pokeAiThreshold = n
            pushState()
        }

        @JavascriptInterface
        fun setEdgeKnock(enabled: Boolean) = runOnUiThread {
            prefs.edgeKnockEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setShakeSummon(enabled: Boolean) = runOnUiThread {
            prefs.shakeSummonEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIdleWander(enabled: Boolean) = runOnUiThread {
            prefs.idleWanderEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setActivityMode(mode: String) = runOnUiThread {
            prefs.activityMode = Prefs.normalizeActivityMode(mode)
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setTypingDodge(enabled: Boolean) = runOnUiThread {
            prefs.typingDodgeEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setTypingDodgeMode(mode: String) = runOnUiThread {
            prefs.typingDodgeMode = Prefs.normalizeTypingDodgeMode(mode)
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setGameInvite(enabled: Boolean) = runOnUiThread {
            prefs.gameInviteEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setScreenMotionReact(enabled: Boolean) = runOnUiThread {
            prefs.screenMotionReactEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setDynamicIsland(enabled: Boolean) = runOnUiThread {
            prefs.dynamicIslandEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIslandMusicHang(enabled: Boolean) = runOnUiThread {
            prefs.islandMusicHangEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIslandPeek(enabled: Boolean) = runOnUiThread {
            prefs.islandPeekEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIslandStayHang(enabled: Boolean) = runOnUiThread {
            prefs.islandStayHangEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIslandWidthDp(w: Int) = runOnUiThread {
            prefs.islandWidthDp = w
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setIslandOffsetYDp(off: Int) = runOnUiThread {
            prefs.islandOffsetYDp = off
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun islandHangNow() = runOnUiThread { triggerIslandHangNow() }

        @JavascriptInterface
        fun islandPeekNow() = runOnUiThread { triggerIslandPeekNow() }

        @JavascriptInterface
        fun setAutoScreenInteract(enabled: Boolean) = runOnUiThread {
            prefs.autoScreenInteractEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setDragLedgeGuides(enabled: Boolean) = runOnUiThread {
            prefs.dragLedgeGuidesEnabled = enabled
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun setHaptics(enabled: Boolean) = runOnUiThread {
            prefs.hapticsEnabled = enabled
            if (enabled) Haptics.poke(this@SettingsActivity)
            pushState()
        }

        @JavascriptInterface
        fun setSfxEnabled(enabled: Boolean) = runOnUiThread {
            prefs.sfxEnabled = enabled
            if (enabled) SoundFx.equip(this@SettingsActivity)
            pushState()
        }

        @JavascriptInterface
        fun setSfxVolume(vol: Double) = runOnUiThread {
            prefs.sfxVolume = vol.toFloat().coerceIn(0.20f, 1.0f)
            SoundFx.poke(this@SettingsActivity)
            pushState()
        }

        @JavascriptInterface
        fun setSfxRespectSilent(respect: Boolean) = runOnUiThread {
            prefs.sfxRespectSilent = respect
            pushState()
        }

        @JavascriptInterface
        fun previewSfx() = runOnUiThread {
            SoundFx.preview(this@SettingsActivity)
        }

        @JavascriptInterface
        fun buyOrToggleAccessory(id: String) = runOnUiThread {
            val (ok, msg) = MemoryStore.get(this@SettingsActivity).buyOrToggleAccessory(id)
            if (ok) {
                Haptics.gameBonus(this@SettingsActivity)
                SoundFx.equip(this@SettingsActivity)
                if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_REFRESH_ACCESSORIES)
            } else {
                Haptics.gameMiss(this@SettingsActivity)
            }
            pushState()
            val qMsg = JSONObject.quote(msg)
            web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.toast&&window.nooklingSettings.toast($qMsg)", null)
        }

        @JavascriptInterface
        fun clearAccessorySlot(slot: String) = runOnUiThread {
            val (ok, msg) = MemoryStore.get(this@SettingsActivity).clearAccessorySlot(slot)
            if (ok) {
                Haptics.gameTap(this@SettingsActivity)
                SoundFx.pop(this@SettingsActivity)
                if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_REFRESH_ACCESSORIES)
            }
            pushState()
            if (msg.isNotBlank()) {
                val qMsg = JSONObject.quote(msg)
                web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.toast&&window.nooklingSettings.toast($qMsg)", null)
            }
        }

        @JavascriptInterface
        fun clearAccessories() = runOnUiThread {
            val (ok, msg) = MemoryStore.get(this@SettingsActivity).clearAccessories()
            if (ok) {
                Haptics.gameTap(this@SettingsActivity)
                SoundFx.pop(this@SettingsActivity)
                if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_REFRESH_ACCESSORIES)
            }
            pushState()
            if (msg.isNotBlank()) {
                val qMsg = JSONObject.quote(msg)
                web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.toast&&window.nooklingSettings.toast($qMsg)", null)
            }
        }

        @JavascriptInterface
        fun playTryOnChime() = runOnUiThread {
            Haptics.gameTap(this@SettingsActivity)
            SoundFx.poke(this@SettingsActivity)
        }

        @JavascriptInterface
        fun setPhoneStateAware(enabled: Boolean) = runOnUiThread {
            prefs.phoneStateAwareEnabled = enabled
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun setMusicGroove(enabled: Boolean) = runOnUiThread {
            prefs.musicGrooveEnabled = enabled
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun testMusicGrooveNow() = runOnUiThread { triggerTestMusicGrooveNow() }

        @JavascriptInterface
        fun setAppNoRead(pkg: String, noRead: Boolean) = runOnUiThread {
            prefs.setAppNoRead(pkg, noRead)
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setAppFocusAllowed(pkg: String, allowed: Boolean) = runOnUiThread {
            prefs.setAppFocusAllowed(pkg, allowed)
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun setAutoTidy(enabled: Boolean) = runOnUiThread {
            prefs.autoTidyEnabled = enabled
            pushState()
        }

        @JavascriptInterface
        fun setActiveWatch(enabled: Boolean) = runOnUiThread {
            prefs.activeWatchEnabled = enabled
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun setActiveWatchSeconds(seconds: Int) = runOnUiThread {
            prefs.activeWatchSeconds = seconds
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun setActiveWatchSkipChat(skip: Boolean) = runOnUiThread {
            prefs.activeWatchSkipChatApps = skip
            pushState()
        }

        @JavascriptInterface
        fun setActiveWatchChattiness(level: String) = runOnUiThread {
            prefs.activeWatchChattiness = level
            pushState()
        }

        @JavascriptInterface
        fun watchNow() = runOnUiThread { triggerWatchNow() }

        @JavascriptInterface
        fun addLedgeFromUi(x1: Double, y1: Double, x2: Double, y2: Double, kind: String) = runOnUiThread {
            val l = ScreenLedge.normalized(
                ax = x1.toFloat(),
                ay = y1.toFloat(),
                bx = x2.toFloat(),
                by = y2.toFloat(),
                kind = if (kind == ScreenLedge.KIND_SLIDE) ScreenLedge.KIND_SLIDE else ScreenLedge.KIND_FLAT,
            )
            LedgeStore.add(prefs, l)
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun removeLedge(id: String) = runOnUiThread {
            LedgeStore.remove(prefs, id)
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun addSampleLedges() = runOnUiThread {
            LedgeStore.addSamplePlayground(prefs)
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun clearAllLedges() = runOnUiThread {
            LedgeStore.clearAll(prefs)
            notifyLedgesChanged()
            pushState()
        }

        @JavascriptInterface
        fun editLedgesOnScreen() = runOnUiThread { triggerEditLedgesOnScreen() }

        @JavascriptInterface
        fun hopLedgeNow() = runOnUiThread { triggerHopLedgeNow() }

        @JavascriptInterface
        fun autonomousNow() = runOnUiThread { triggerAutonomousNow() }

        @JavascriptInterface
        fun screenInteractNow() = runOnUiThread { triggerScreenInteractNow() }

        @JavascriptInterface
        fun proactiveChatNow() = runOnUiThread { triggerProactiveChatNow() }

        @JavascriptInterface
        fun setNotifyKnock(enabled: Boolean) = runOnUiThread {
            prefs.notifyKnockEnabled = enabled
            pushState()
        }

        @JavascriptInterface
        fun setNotifyKnockCat(cat: String, enabled: Boolean) = runOnUiThread {
            when (cat) {
                "chat" -> prefs.notifyKnockChat = enabled
                "sms" -> prefs.notifyKnockSms = enabled
                "work" -> prefs.notifyKnockWork = enabled
                "other" -> prefs.notifyKnockOther = enabled
                "sender" -> prefs.notifyKnockShowSender = enabled
            }
            pushState()
        }

        @JavascriptInterface
        fun testNotifyKnockNow() = runOnUiThread { triggerTestNotifyKnockNow() }

        @JavascriptInterface
        fun setSize(size: String) = runOnUiThread {
            prefs.size = size
            if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_RELOAD)
            pushState()
        }

        @JavascriptInterface
        fun setCharacterModel(model: String) = runOnUiThread {
            prefs.characterModel = model
            if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_RELOAD)
            pushState()
        }

        @JavascriptInterface
        fun setRenderStyle(style: String) = runOnUiThread {
            prefs.renderStyle = style
            if (PetService.running) PetService.send(this@SettingsActivity, PetService.ACTION_RELOAD)
            pushState()
        }

        @JavascriptInterface
        fun saveCard(herName: String, ownerName: String, persona: String) = runOnUiThread {
            prefs.herName = herName
            prefs.ownerName = ownerName
            prefs.persona = persona
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun saveBlacklist(extra: String) = runOnUiThread {
            prefs.extraBlacklist = extra
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun requestInstalledApps() = runOnUiThread {
            Thread {
                val json = runCatching { AppTracker.listLaunchableAppsJson(this@SettingsActivity, prefs) }
                    .getOrDefault("[]")
                runOnUiThread {
                    val q = JSONObject.quote(json)
                    web?.evaluateJavascript("window.nooklingSettings&&window.nooklingSettings.onAppsLoaded&&window.nooklingSettings.onAppsLoaded($q)", null)
                }
            }.start()
        }

        @JavascriptInterface
        fun setAppBlocked(pkg: String, blocked: Boolean) = runOnUiThread {
            prefs.setAppBlocked(pkg, blocked)
            notifyService()
            pushState()
        }

        @JavascriptInterface
        fun testShyHideNow() = runOnUiThread { triggerTestShyHideNow() }

        @JavascriptInterface
        fun peekNow() = runOnUiThread { testPeekNow() }

        @JavascriptInterface
        fun startService() = runOnUiThread { startCompanion() }

        @JavascriptInterface
        fun stopService() = runOnUiThread {
            PetService.stop(this@SettingsActivity)
            web?.postDelayed({ pushState() }, 350)
        }

        @JavascriptInterface
        fun openPermission(kind: String) = runOnUiThread {
            when (kind) {
                "overlay" -> go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                "usage" -> go(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                "eye" -> go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                "notify" -> go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                "notes" -> if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
                }
                "battery" -> askBattery()
                "startup" -> openOemStartupManager()
                "details" -> go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun startCompanion() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_SHOW)
        Toast.makeText(this, "已开启屏幕陪伴", Toast.LENGTH_SHORT).show()
        web?.postDelayed({ pushState() }, 450)
    }

    private fun testPeekNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_PEEK_NOW)
        Toast.makeText(this, "退回桌面，她马上从边缘探出脑袋~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerAutonomousNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_AUTONOMOUS_NOW)
        Toast.makeText(this, "退回桌面，等两秒看她自己决定做什么~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerScreenInteractNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (!ScreenEyeService.running) {
            Toast.makeText(this, "先在无障碍里开启「小窝 · 眼睛看屏」才能看屏互动哦", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        PetService.send(this, PetService.ACTION_SCREEN_INTERACT)
        Toast.makeText(this, "退回聊天或帖子页，她马上看一眼并走过去互动~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerProactiveChatNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_PROACTIVE_CHAT)
        Toast.makeText(this, "退回桌面，她马上敲玻璃发气泡找你聊~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerTestNotifyKnockNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_TEST_NOTIFY_KNOCK)
        Toast.makeText(this, "退回桌面，看她敲屏幕喊你回消息~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerTestShyHideNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_TEST_SHY_HIDE)
        Toast.makeText(this, "退回桌面，看她害羞说不能看并赶紧藏起来🙈", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerPreviewDepthRunNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_PREVIEW_DEPTH_RUN)
        Toast.makeText(this, "退回桌面，看她由小变大从屏幕里面跑过来再跑回去🏃", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerTestMusicGrooveNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_TEST_MUSIC_GROOVE)
        Toast.makeText(this, "退回桌面，看她跟着节拍摇晃、头顶飘满音符 ♪ ♫", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerEditLedgesOnScreen() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_EDIT_LEDGES)
        Toast.makeText(this, "退回桌面或聊天软件，直接在真实屏幕上划线~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerHopLedgeNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_HOP_LEDGE)
        Toast.makeText(this, "退回桌面，看她跳到落脚线或滑滑梯玩~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerIslandHangNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_ISLAND_HANG)
        Toast.makeText(this, "退回桌面，看她一跃而起抓住灵动岛荡秋千 🐒", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerIslandPeekNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        PetService.send(this, PetService.ACTION_ISLAND_PEEK)
        Toast.makeText(this, "退回桌面，看她从灵动岛里悄悄探出小脑袋 🕳️", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun triggerWatchNow() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (!ScreenEyeService.running) {
            Toast.makeText(this, "请先在系统「无障碍」里开启「小窝 · 眼睛看屏」", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        PetService.send(this, PetService.ACTION_WATCH_NOW)
        Toast.makeText(this, "切到你要刷的软件，她马上悄悄瞄一眼开口搭话~", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    @Suppress("BatteryLife")
    private fun askBattery() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            go(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    /** Direct jump to Honor MagicOS / Huawei / MIUI / OPPO startup manager so Accessibility never gets killed! */
    private fun openOemStartupManager() {
        val candidates = listOf(
            Intent().setClassName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            Intent().setClassName("com.hihonor.systemmanager", "com.hihonor.systemmanager.optimize.bootstart.BootStartActivity"),
            Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            Intent().setClassName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        )
        for (intent in candidates) {
            try {
                startActivity(intent)
                return
            } catch (_: Exception) {
                // try next OEM component
            }
        }
        Toast.makeText(this, "请在应用详情里进入「耗电详情 / 应用启动管理」关闭自动管理", Toast.LENGTH_LONG).show()
        go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun go(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            if (intent.action == details.action) Toast.makeText(this, "这台手机打不开这一页", Toast.LENGTH_LONG).show()
            else go(details)
        }
    }
}
