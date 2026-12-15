package org.nookling.phone

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

data class AutonomousDecision(
    val action: String, // "blow_bubbles" | "hum" | "sit_rest" | "say" | "peek_say" | "peek_bubbles" | "quiet"
    val say: String,
)

data class ScreenSpotDecision(
    val action: String, // "sit_on" | "point_at" | "walk_to" | "stay"
    val normX: Int?, // 0..1000 left..right
    val normY: Int?, // 0..1000 top..bottom
    val say: String,
    val isError: Boolean = false,
)

data class ActiveWatchDecision(
    val react: String, // "quiet" | "comment" | "laugh" | "surprised" | "knock_chat" | "blow_bubbles" | "hop_play"
    val say: String,
    val seen: String,
    val isError: Boolean = false,
)

/**
 * Direct on-device multi-provider API client (BYOK: keys stay strictly on this phone).
 * Speaks both OpenAI-compatible (/chat/completions) and Anthropic Claude native (/v1/messages),
 * supporting text chat, multimodal 👁️ screen-look vision, autonomous background decisions,
 * real physical-interaction reactions, and two-person visiting.
 */
object Brain {

    private const val TAG = Pages.TAG
    private val pool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private data class Turn(val role: String, val text: String, val imageBase64: String? = null)

    fun chat(
        context: Context,
        userText: String,
        appInfo: AppUsageInfo? = null,
        screenshotBase64: String? = null,
        physicalNote: String = "",
        screenState: String = "on_screen",
        onResult: (reply: String, isError: Boolean) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val cleanText = userText.trim()
        val hadScreen = !screenshotBase64.isNullOrEmpty()
        val displayUser = when {
            cleanText.isNotEmpty() && hadScreen -> "[看了眼屏幕] $cleanText"
            hadScreen -> "（凑过来瞄了眼屏幕）"
            else -> cleanText
        }

        val conn = if (hadScreen) ApiConnections.activeVision(prefs) else ApiConnections.activeChat(prefs)
        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() || (conn.apiKey.isBlank() && conn.provider != "ollama")) {
            val hint = "还没添加模型连接呢。去「设置 → 模型连接」点「+ 添加连接」，添一个 OpenAI、DeepSeek 或 Claude 就能聊啦。"
            main.post { onResult(hint, true) }
            return
        }
        if (hadScreen && !conn.supportsVision) {
            val hint = "当前模型「${conn.name}」没开启识图，看不到屏幕画面。去「设置 → 模型连接」添一个支持看图的模型（如 OpenAI / Claude / Gemini / 硅基流动 VL）并点「设为看屏」吧。"
            main.post { onResult(hint, true) }
            return
        }
        if (store.callsToday() >= prefs.dailyCallCap) {
            val cap = "今天的调用上限（${prefs.dailyCallCap} 次）用完啦，先歇会儿，明天继续，或者去设置里调高预算。"
            main.post { onResult(cap, true) }
            return
        }
        store.addMessage("user", displayUser, appInfo?.appName ?: "", hadScreen)
        val userNoteSource = when {
            screenState == "in_room" -> "屋里聊天"
            hadScreen -> "看屏聊天"
            else -> "悬浮聊天"
        }
        if (cleanText.isNotEmpty()) {
            NotebookEngine.processUserMessage(store, cleanText, source = userNoteSource)
            RapportStore.processUserChat(store, cleanText)
        }

        pool.execute {
            try {
                val history = store.recentMessages(14)
                val prior = if (history.isNotEmpty()) history.dropLast(1) else emptyList()
                val aboutText = buildString {
                    for (m in prior.takeLast(6)) append(m.text).append('\n')
                    if (appInfo != null && !appInfo.isSensitive) append(appInfo.appName).append(' ')
                    append(cleanText)
                }
                val systemPrompt = buildSystemPrompt(context, prefs, store, appInfo, hadScreen, aboutText, cleanText, screenState)
                val turns = mutableListOf<Turn>()
                for (m in prior) {
                    turns.add(Turn(if (m.role == "user") "user" else "assistant", m.text))
                }

                val promptText = buildString {
                    if (physicalNote.isNotBlank()) {
                        append("（刚才发生的小互动：").append(physicalNote).append("）\n")
                    }
                    if (!hadScreen && appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                        append("（背景：").append(prefs.ownerName).append("这会儿开着").append(appInfo.appName)
                        if (appInfo.sessionMs >= 3 * 60_000L) {
                            append("，已经看了").append(AppTracker.formatDuration(appInfo.sessionMs))
                        }
                        append("）\n")
                    }
                    if (cleanText.isNotEmpty()) {
                        append(cleanText)
                    } else if (hadScreen) {
                        append("（").append(prefs.ownerName).append("把手机往你这边偏了偏，让你瞄一眼正在看的画面）")
                    }
                }
                turns.add(Turn("user", promptText, if (hadScreen) screenshotBase64 else null))

                val (moodWord, raw) = HerMood.take(complete(conn, systemPrompt, turns, maxTokens = 330))
                store.incrementCallsToday()
                val source = when {
                    hadScreen && appInfo != null && !appInfo.isSensitive -> "看「${appInfo.appName}」屏幕时"
                    hadScreen -> "点眼睛看屏时"
                    appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName) -> "聊「${appInfo.appName}」时"
                    else -> "屋里聊天时"
                }
                val reply = cleanReply(store.extractAndSaveTags(raw, source = source)).ifBlank { "嗯嗯" }
                store.addMessage("assistant", reply, appInfo?.appName ?: "", hadScreen)
                NotebookEngine.processAssistantReply(store, reply, source = userNoteSource)
                main.post {
                    HerMood.heard(moodWord)
                    onResult(reply, false)
                }
            } catch (e: Exception) {
                Log.w(TAG, "chat api failed (${conn.name})", e)
                main.post { onResult("请求「${conn.name}」失败：${e.message ?: "网络错误"}", true) }
            }
        }
    }

    /**
     * Ultra-short head micro-bubble reply (strictly 3~15 chars, casual friend tone) for quick desktop banter
     * without opening the full chat window. Aware of recent drag/poke/bubble physical interactions!
     */
    fun quickBubbleChat(
        context: Context,
        userText: String,
        appInfo: AppUsageInfo?,
        physicalNote: String = "",
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val clean = userText.trim()
        if (clean.isEmpty()) return
        store.addMessage("user", clean, appInfo?.appName ?: "", false)
        val localNoteAction = NotebookEngine.processUserMessage(store, clean, source = "气泡快聊")
        val localHabitAction = RapportStore.processUserChat(store, clean)

        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            val activeStyle = RapportStore.activeCompanionStyle(store)
            val local = when {
                localHabitAction != null && localHabitAction.startsWith("nickname:") -> "好呀，以后就叫你「${localHabitAction.substringAfter(':')}」~"
                localHabitAction != null && localHabitAction.endsWith(":like") -> "记好啦，以后多做给你看~"
                localHabitAction != null && localHabitAction.endsWith(":dislike") -> "知道啦，以后少弄这个~"
                activeStyle == RapportStore.STYLE_LISTEN -> "嗯嗯，我在认真听呢，你慢慢说"
                activeStyle == RapportStore.STYLE_QUIET -> "好，我就安静坐在旁边陪着你"
                activeStyle == RapportStore.STYLE_CHEER -> "摸摸你，来吹个大泡泡逗你笑~"
                localNoteAction.isNotBlank() -> "记到小本子里啦~"
                "泡泡" in clean -> "好呀，吹给你看"
                "无聊" in clean -> "那我陪你发会儿呆"
                else -> "嗯哼？我在呢"
            }
            store.addMessage("assistant", local, appInfo?.appName ?: "", false)
            main.post { onResult(local) }
            return
        }

        pool.execute {
            try {
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "${prefs.ownerName}这会儿开着${appInfo.appName}（已看${AppTracker.formatDuration(appInfo.sessionMs)}）。"
                } else ""
                val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
                val timeline = formatEventTimeline(store.recentEvents(6))
                val physHint = if (physicalNote.isNotBlank()) "刚才$physicalNote。" else ""
                val ownerCall = RapportStore.preferredNickname(store).ifBlank { prefs.ownerName }
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("你现在正浮在「").append(ownerCall).append("」的手机屏幕上陪着对方，主人可以拖拽你、戳你、把你拖到边缘隐藏，也可以用头顶迷你小气泡跟你随口聊。\n")
                    if (appHint.isNotBlank()) append(appHint).append("\n")
                    if (phoneHint.isNotBlank()) append("手机实时状态：").append(phoneHint).append("。\n")
                    if (physHint.isNotBlank()) append(physHint).append("\n")
                    if (timeline.isNotBlank()) append("最近你们之间发生过的真实互动：\n").append(timeline).append("\n")
                    val noteHint = NotebookEngine.buildPromptSection(store, clean)
                    if (noteHint.isNotBlank()) append(noteHint)
                    val rapportHint = RapportStore.buildPromptSection(store)
                    if (rapportHint.isNotBlank()) append(rapportHint)
                    append(HerMood.promptLine()).append("\n")
                    append("硬性要求：只回【一句话、3到15个字】，像熟人碰一下肘的口吻，短促自然，不要句号、不要引号、不要客服反问。\n")
                    append(HerMood.TAG_RULE)
                }
                val (moodWord, raw) = HerMood.take(complete(conn, sys, listOf(Turn("user", clean)), maxTokens = 60))
                store.incrementCallsToday()
                val line = cleanReply(store.extractAndSaveTags(raw, source = "桌面气泡快聊"))
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(24)
                    .ifBlank { "嗯哼" }
                store.addMessage("assistant", line, appInfo?.appName ?: "", false)
                NotebookEngine.processAssistantReply(store, line, source = "气泡快聊")
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                main.post { onResult("诶，刚才走神了") }
            }
        }
    }

    /**
     * Autonomous background turn (every N minutes set by owner):
     * Tells her real screen state, what app the owner is using & how long, and recent interactions,
     * and lets HER OWN AI BRAIN decide what to do (blow bubbles, hum, sit/rest, peek & say, or stay quiet).
     */
    fun autonomousTurn(
        context: Context,
        screenState: String, // "on_screen" | "semi_hidden"
        appInfo: AppUsageInfo?,
        forceAct: Boolean = false,
        onResult: (AutonomousDecision) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)
        val fallback = fallbackAutonomous(prefs, store, screenState, appInfo, forceAct)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(fallback) }
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
                val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
                val timeline = formatEventTimeline(store.recentEvents(7))
                val mems = store.recentMemories(5).joinToString("\n") { "- ${it.text}" }
                val threads = store.listMemories(layer = "thread", status = "active", limit = 3).joinToString("\n") { "- ${it.text}" }
                val appLine = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "${prefs.ownerName}此刻正在看「${appInfo.appName}」，已经连续看了 ${AppTracker.formatDuration(appInfo.sessionMs)}。"
                } else {
                    "${prefs.ownerName}这会儿在手机桌面或刚切应用。"
                }
                val whereLine = if (screenState == "semi_hidden") {
                    "你目前处于「半隐藏」状态，躲在手机屏幕边缘外面。你可以自己决定要不要探出半个脑袋看看对方。"
                } else {
                    "你此刻正浮在「${prefs.ownerName}」的手机屏幕上（别人刷软件时你也在屏幕上陪着）。"
                }
                val choices = if (screenState == "semi_hidden") {
                    if (forceAct) {
                        """可选动作（选一个）：
- "peek_say"：从屏幕边缘探出半个脑袋，结合对方在看的软件或最近互动随口说一句超短的话
- "peek_bubbles"：探出半个脑袋并顺手吹几个肥皂泡泡逗对方玩"""
                    } else {
                        """可选动作（选一个）：
- "peek_say"：从屏幕边缘探出半个脑袋，结合对方在看的软件或最近互动随口说一句超短的话
- "peek_bubbles"：探出半个脑袋并顺手吹几个肥皂泡泡逗对方玩
- "quiet"：觉得对方可能在忙或刚打扰过，这次继续藏着不出来"""
                    }
                } else {
                    if (forceAct) {
                        """可选动作（选一个）：
- "blow_bubbles"：自己在屏幕上吹一串泡泡飘上去玩（适合闲着没事或想逗对方）
- "hum"：心情不错，在屏幕上轻声哼会儿歌飘音符
- "sit_rest"：有点犯困或想偷懒，坐下来歇会儿/打个盹
- "say"：随口朝对方说一句 3~15 字的超短气泡"""
                    } else {
                        """可选动作（选一个）：
- "blow_bubbles"：自己在屏幕上吹一串泡泡飘上去玩
- "hum"：心情不错，在屏幕上轻声哼会儿歌飘音符
- "sit_rest"：有点犯困或想偷懒，坐下来歇会儿/打个盹
- "say"：随口朝对方说一句 3~15 字的超短气泡
- "quiet"：安安静静待在屏幕上不打扰"""
                    }
                }

                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("现在时间：").append(now).append("\n")
                    append(whereLine).append("\n")
                    append(appLine).append("\n")
                    if (phoneHint.isNotBlank()) append("手机状态：").append(phoneHint).append("。\n")
                    if (timeline.isNotBlank()) append("\n最近你们之间真实发生过的互动（你都清楚记得）：\n").append(timeline).append("\n")
                    if (mems.isNotBlank()) append("\n你记住的几件事：\n").append(mems).append("\n")
                    if (threads.isNotBlank()) append("\n之前没聊完/挂在心上的事（如果合适可以主动搭话提一句）：\n").append(threads).append("\n")
                    val rapportHint = RapportStore.buildPromptSection(store)
                    if (rapportHint.isNotBlank()) append(rapportHint)
                    append(HerMood.promptLine()).append("\n")
                    append("\n").append(choices).append("\n")
                    append(
                        "规则：不要假装看到了具体帖子文字；say 字段如果说话必须是【3到15个字】的熟人自然短句（无句号、无引号），" +
                            "选 quiet 时 say 留空；mood 字段写你这会儿的心情，从 开心/兴奋/害羞/困/闹别扭/惊讶/难过/平静 里选一个。\n" +
                            "只输出一个 JSON 对象：{\"action\":\"...\",\"say\":\"...\",\"mood\":\"...\"}",
                    )
                }

                val raw = complete(conn, sys, listOf(Turn("user", "现在轮到你自己决定做点什么了")), maxTokens = 110)
                store.incrementCallsToday()
                val body = raw.substringAfter("{").substringBeforeLast("}")
                val obj = runCatching { JSONObject("{$body}") }.getOrNull()
                val action = obj?.optString("action")?.trim().orEmpty().ifBlank { fallback.action }
                val say = cleanReply(obj?.optString("say").orEmpty())
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(22)
                val moodWord = obj?.optString("mood")
                main.post {
                    HerMood.heard(moodWord, express = false) // what she chose to do is how it shows
                    onResult(AutonomousDecision(action, say))
                }
            } catch (e: Exception) {
                Log.w(TAG, "autonomousTurn failed", e)
                main.post { onResult(fallback) }
            }
        }
    }

    /**
     * Generates a fresh, unscripted 3~15 char reaction from her own LLM brain when the owner physically interacts
     * with her (dragging near edge to hide, permanently hiding, summoning back after hiding, patting head, poking, popping bubbles).
     */
    fun reactToInteraction(
        context: Context,
        eventKind: String,
        eventDetail: String,
        screenState: String,
        appInfo: AppUsageInfo?,
        fallback: String,
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)
        if (!prefs.aiReactEnabled || conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(fallback) }
            return
        }

        pool.execute {
            try {
                val timeline = formatEventTimeline(store.recentEvents(8))
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "主人这会儿开着「${appInfo.appName}」。"
                } else ""
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("你活在「").append(prefs.ownerName).append("」的手机屏幕上（当前状态：").append(describeScreenState(screenState)).append("）。").append(appHint).append("\n")
                    if (timeline.isNotBlank()) append("最近真实发生过的互动（你完全知道并记得）：\n").append(timeline).append("\n")
                    append("就在这一刻发生的事：").append(eventDetail).append("\n")
                    append(HerMood.promptLine()).append("\n")
                    append(
                        "请以你自己的真实性格和情绪，在头顶小气泡里立刻冒出【一句话，3到16个字】回应这一刻" +
                            "（可以吐槽、撒娇、闹点小脾气、或者调侃；不要句号、不要引号、不要动作括号、不要客服腔）。\n",
                    )
                    append(HerMood.TAG_RULE)
                }
                val (moodWord, raw) = HerMood.take(complete(conn, sys, listOf(Turn("user", "直接说出你此刻脱口而出的那一句")), maxTokens = 64))
                store.incrementCallsToday()
                val line = cleanReply(raw)
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(24)
                    .ifBlank { fallback }
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                main.post { onResult(fallback) }
            }
        }
    }

    /**
     * Visual-grounding screen interaction:
     * Looks at a single in-memory frame of the phone screen and picks a concrete on-screen UI target
     * (normalized 0..1000 coordinates) so she can walk over to sit on a chat input bar, stand beside
     * a specific chat message or post to point at it, or stroll over to explore!
     */
    fun lookAndLocate(
        context: Context,
        appInfo: AppUsageInfo?,
        screenshotBase64: String,
        onResult: (ScreenSpotDecision) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeVision(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs)) {
            main.post { onResult(ScreenSpotDecision("stay", null, null, "还没配置支持识图的模型连接哦", isError = true)) }
            return
        }
        if (!conn.supportsVision) {
            main.post { onResult(ScreenSpotDecision("stay", null, null, "当前看屏模型未开启识图能力", isError = true)) }
            return
        }
        if (store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(ScreenSpotDecision("stay", null, null, "今天的调用次数上限已用完啦", isError = true)) }
            return
        }

        pool.execute {
            try {
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "${prefs.ownerName}当前开着「${appInfo.appName}」（已看${AppTracker.formatDuration(appInfo.sessionMs)}）。"
                } else {
                    "${prefs.ownerName}正亮着屏幕。"
                }
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("你正活在「").append(prefs.ownerName).append("」的手机屏幕上，可以在屏幕上走来走去、坐到某个框上，或者走到某条消息/帖子旁边指着吐槽！\n")
                    append(appHint).append("\n")
                    append(HerMood.promptLine()).append("\n")
                    append("这张手机截图使用归一化坐标：x 为 0(最左)~1000(最右)，y 为 0(最顶)~1000(最底)。\n")
                    append("请仔细看画面，选一个最自然、最好玩的屏幕互动方式：\n")
                    append("1. \"sit_on\"：如果画面里有聊天输入框、底栏横条、视频播放条或卡片边缘，选它【上边缘】的 (x, y)（建议 x 在 180~820，y 在 240~880），让你坐上去晃腿！\n")
                    append("2. \"point_at\"：如果画面里有某一条有趣的聊天消息、帖子标题、搞笑评论、配图或商品卡片，选它的中心 (x, y)（x 在 150~850，y 在 180~840），你会走到它旁边转头指着它说一句吐槽或好奇的话！\n")
                    append("3. \"walk_to\"：只是逛到屏幕某个空位 (x, y) 瞧瞧。\n")
                    append("4. \"stay\"：如果画面空白、纯锁屏、太杂乱或没啥想碰的，就留在原地。\n")
                    append("说话硬性规则：\n")
                    append("- say 必须是【4到18个字】的熟人自然短句（无句号、无引号），如果选 point_at 一定要直接聊图里那个具体细节，严禁说「你在刷帖子吗」「我看到你屏幕上…」这种僵硬废话。\n")
                    append("- 看不清的小字绝不瞎编；mood 从 开心/兴奋/害羞/困/闹别扭/惊讶/难过/平静 里选一个。\n")
                    append("只输出一个严格的 JSON 对象，不要附加解释：\n")
                    append("{\"action\":\"sit_on|point_at|walk_to|stay\",\"x\":500,\"y\":650,\"say\":\"...\",\"mood\":\"...\"}")
                }

                val raw = complete(
                    conn,
                    sys,
                    listOf(Turn("user", "看看现在的手机画面，决定要不要走到某个地方互动", screenshotBase64)),
                    maxTokens = 160,
                )
                store.incrementCallsToday()
                val body = raw.substringAfter("{").substringBeforeLast("}")
                val obj = runCatching { JSONObject("{$body}") }.getOrNull()
                val action = obj?.optString("action")?.trim()?.lowercase().orEmpty().let {
                    if (it in setOf("sit_on", "point_at", "walk_to", "stay")) it else "stay"
                }
                val hasX = obj != null && obj.has("x") && !obj.isNull("x")
                val hasY = obj != null && obj.has("y") && !obj.isNull("y")
                val nx = if (hasX) obj!!.optInt("x", 500).coerceIn(80, 920) else null
                val ny = if (hasY) obj!!.optInt("y", 620).coerceIn(150, 900) else null
                val say = cleanReply(obj?.optString("say").orEmpty())
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(26)
                val moodWord = obj?.optString("mood")

                if (action != "stay" || say.isNotBlank()) {
                    val actDesc = when (action) {
                        "sit_on" -> "看了眼屏幕，跑去坐到了界面框边上"
                        "point_at" -> "看了眼屏幕，凑到一条内容旁边指了指"
                        "walk_to" -> "看了眼屏幕，溜达到屏幕另一边瞧了瞧"
                        else -> "瞄了眼屏幕"
                    }
                    store.logEvent("screen_interact", if (say.isNotBlank()) "$actDesc：「$say」" else actDesc)
                    if (say.isNotBlank()) {
                        store.addMessage("assistant", say, appInfo?.appName ?: "", hadScreen = true)
                    }
                }

                main.post {
                    HerMood.heard(moodWord)
                    onResult(ScreenSpotDecision(action, nx, ny, say))
                }
            } catch (e: Exception) {
                Log.w(TAG, "lookAndLocate failed", e)
                main.post { onResult(ScreenSpotDecision("stay", null, null, "看屏互动失败：${e.message ?: "网络错误"}", isError = true)) }
            }
        }
    }

    /**
     * Active Screen-Watching Companion ("主动陪刷模式"):
     * Silently glances at the owner's current screen (with in-memory rolling recentScreenNotes for continuity!),
     * and decides whether to stay quietly watching ("quiet") OR react like a real friend leaning on your shoulder
     * (comment / laugh / surprised / knock_chat / blow_bubbles / hop_play).
     */
    fun activeScreenWatch(
        context: Context,
        appInfo: AppUsageInfo?,
        screenshotBase64: String,
        recentScreenNotes: List<String>,
        forceSpeak: Boolean = false,
        canSpeakNow: Boolean = true,
        onResult: (ActiveWatchDecision) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeVision(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs)) {
            main.post { onResult(ActiveWatchDecision("quiet", "", "", isError = true)) }
            return
        }
        if (!conn.supportsVision || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(ActiveWatchDecision("quiet", "", "", isError = true)) }
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date())
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "${prefs.ownerName}当前开着「${appInfo.appName}」（已看 ${AppTracker.formatDuration(appInfo.sessionMs)}）。"
                } else {
                    "${prefs.ownerName}这会儿在手机桌面或刚切换页面。"
                }
                val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
                val notesBlock = if (recentScreenNotes.isNotEmpty()) {
                    recentScreenNotes.joinToString("\n") { "- $it" }
                } else ""
                val chatRule = when {
                    forceSpeak -> "这次主人特意让你瞄一眼并开口聊一句，请挑画面里最抓眼球的一个具体点开口，不要选 quiet。"
                    !canSpeakNow -> "你刚才已经插过话了，除非看到极其爆笑或离谱的新内容，否则优先选 quiet 只默默记下 seen。"
                    prefs.activeWatchChattiness == "quiet" -> "保持克制：只有看到特别有意思、搞笑、离谱或值得接梗的内容才开口，普通画面直接选 quiet（大约 70% 时候选 quiet）。"
                    prefs.activeWatchChattiness == "lively" -> "保持活泼陪伴感：只要刷到了新帖子、新聊天、搞笑图、视频或有槽点的细节就大方搭话（大约 65% 时候开口），纯空白/加载/重复画面选 quiet。"
                    else -> "把握熟人分寸：看到具体有趣的帖子、神评、聊天梗、搞笑画面或换了新鲜内容时自然搭话，普通菜单/重复页面/没啥看头就选 quiet（大约 45% 时候开口）。"
                }

                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("现在时间 ").append(now).append("。你正蹲在「").append(prefs.ownerName).append("」的手机屏幕上陪对方一起刷手机！\n")
                    append(appHint).append("\n")
                    if (phoneHint.isNotBlank()) append("手机状态：").append(phoneHint).append("。\n")
                    append(HerMood.promptLine()).append("\n")
                    if (notesBlock.isNotBlank()) {
                        append("\n你刚才连续几眼看到过的内容（可以用来连贯接梗，绝不要重复吐槽同一件事）：\n")
                        append(notesBlock).append("\n")
                    }
                    append("\n看屏陪刷规则（非常重要）：\n")
                    append("- 画面边缘/角落那个 3D 小女孩就是你自己，请完全忽略自己，只看主人正在刷的内容。\n")
                    append("- ").append(chatRule).append("\n")
                    append("- 严禁 AI 汇报腔（绝对禁止说「你在刷小黑盒吗」「我看到你屏幕上显示…」「你在看帖子吗」），必须直接冲着画面里【某一个具体细节、一句话、图里的梗或价格】像熟人一样随口插嘴！\n")
                    append("- 没看清的小字绝对不要瞎编。如果是无聊的加载页/纯桌面，可以选 quiet、blow_bubbles 或 hop_play。\n")
                    append("\n可选 react 动作（选一个）：\n")
                    append("- \"quiet\"：安静陪着看，不打扰（此时 say 留空 \"\"）\n")
                    append("- \"comment\"：随口接梗或吐槽一句（5~20字）\n")
                    append("- \"laugh\"：被画面/评论逗笑了，边笑边吐槽一句（5~20字）\n")
                    append("- \"surprised\"：看到离谱/震惊/吃瓜内容吓一跳（5~20字）\n")
                    append("- \"knock_chat\"：很想就这条内容跟主人聊两句，先敲屏幕玻璃再抛出一个自然话头（6~22字）\n")
                    append("- \"blow_bubbles\"：画面有点平淡，自己吹串泡泡逗乐（say 可留空或 3~12字）\n")
                    append("- \"hop_play\"：画面没啥好看的，自己去屏幕上跳台阶/滑滑梯玩（say 可留空或 3~12字）\n")
                    append("\n只输出一个严格 JSON 对象（不要额外文字）：\n")
                    append("{\"react\":\"...\",\"say\":\"...\",\"seen\":\"12字以内极简记下画面在看啥\",\"mood\":\"开心/兴奋/害羞/困/闹别扭/惊讶/难过/平静\"}")
                }

                val raw = complete(
                    conn,
                    sys,
                    listOf(Turn("user", "悄悄瞄一眼现在屏幕上的画面，决定你的反应", screenshotBase64)),
                    maxTokens = 160,
                )
                store.incrementCallsToday()
                val body = raw.substringAfter("{").substringBeforeLast("}")
                val obj = runCatching { JSONObject("{$body}") }.getOrNull()
                val validReacts = setOf("quiet", "comment", "laugh", "surprised", "knock_chat", "blow_bubbles", "hop_play")
                var react = obj?.optString("react")?.trim()?.lowercase().orEmpty()
                if (react !in validReacts) react = if (forceSpeak) "comment" else "quiet"
                val say = cleanReply(obj?.optString("say").orEmpty())
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(28)
                val seen = obj?.optString("seen").orEmpty()
                    .replace("\n", " ")
                    .trim()
                    .take(26)
                val moodWord = obj?.optString("mood")

                if (react in setOf("comment", "laugh", "surprised", "knock_chat") && say.isBlank()) {
                    react = "quiet"
                }

                if (react != "quiet" && say.isNotBlank()) {
                    // The chat line itself is persisted by PetService once it is actually shown,
                    // so it is not written here (writing it here too doubled it in chat history).
                    val appLabel = appInfo?.appName?.takeIf { it.isNotBlank() && !appInfo.isSensitive } ?: "屏幕"
                    store.logEvent("active_watch", "陪主人看「$appLabel」时主动搭话：「$say」")
                }

                main.post {
                    HerMood.heard(moodWord, express = react != "quiet")
                    onResult(ActiveWatchDecision(react, say, seen))
                }
            } catch (e: Exception) {
                Log.w(TAG, "activeScreenWatch failed", e)
                main.post { onResult(ActiveWatchDecision("quiet", "", "", isError = true)) }
            }
        }
    }

    /**
     * Generates a natural short proactive conversation starter so she can knock on the glass and
     * open a bubble chat on her own (combining current app, unfinished threads, and recent events).
     */
    fun proactiveChatStarter(
        context: Context,
        appInfo: AppUsageInfo?,
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val fallback = localPeekLine(prefs, appInfo)
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            store.addMessage("assistant", fallback, appInfo?.appName ?: "", false)
            main.post { onResult(fallback) }
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
                val timeline = formatEventTimeline(store.recentEvents(6))
                val threads = store.listMemories(layer = "thread", status = "active", limit = 3).joinToString("\n") { "- ${it.text}" }
                val mems = store.recentMemories(4).joinToString("\n") { "- ${it.text}" }
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "${prefs.ownerName}这会儿开着「${appInfo.appName}」（已看${AppTracker.formatDuration(appInfo.sessionMs)}）。"
                } else {
                    "${prefs.ownerName}这会儿在手机上歇着。"
                }
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("现在时间：").append(now).append("\n")
                    append(appHint).append("\n")
                    if (threads.isNotBlank()) append("之前没聊完的事：\n").append(threads).append("\n")
                    if (mems.isNotBlank()) append("你记得的事：\n").append(mems).append("\n")
                    if (timeline.isNotBlank()) append("最近互动：\n").append(timeline).append("\n")
                    append(HerMood.promptLine()).append("\n")
                    append("你现在敲了敲手机玻璃，打算用一个小聊天气泡主动找「").append(prefs.ownerName).append("」搭话。\n")
                    append("硬性要求：只说【一句话、5到18个字】，自然抛个话头或随口关心/吐槽，不要引号、不要句号、不要假装看到了屏幕具体文字。\n")
                    append(HerMood.TAG_RULE)
                }
                val (moodWord, raw) = HerMood.take(complete(conn, sys, listOf(Turn("user", "敲敲玻璃主动开口聊一句")), maxTokens = 72))
                store.incrementCallsToday()
                val line = cleanReply(store.extractAndSaveTags(raw, source = "主动搭话"))
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(26)
                    .ifBlank { fallback }
                store.addMessage("assistant", line, appInfo?.appName ?: "", false)
                store.logEvent("proactive_chat", "敲了敲屏幕玻璃主动搭话：「$line」")
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                store.addMessage("assistant", fallback, appInfo?.appName ?: "", false)
                main.post { onResult(fallback) }
            }
        }
    }

    /**
     * Generates a gentle single-sentence check-in or pre-event cheer for a due Notebook entry.
     * IMPORTANT: Does NOT record 'asked' or add to chat log here — PetService marks it shown ONLY
     * after verifying the bubble actually displays (not blocked by DND/typing/hidden/sensitive/quiet)!
     */
    fun noteFollowUp(
        context: Context,
        due: NotebookEngine.DueNoteFollowUp,
        appInfo: AppUsageInfo?,
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val topic = due.note.text.trim()
        val isCheer = due.kind == NotebookEngine.FollowUpKind.CHEER
        val fallback = if (isCheer) {
            "加油呀，「${topic.take(10)}」祝你顺顺利利的 ✨"
        } else {
            "对了，之前说的「${topic.take(10)}」怎么样啦"
        }
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(fallback) }
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
                val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("现在时间：").append(now).append("\n")
                    if (phoneHint.isNotBlank()) append("手机状态：").append(phoneHint).append("。\n")
                    append(HerMood.promptLine()).append("\n")
                    append("你记得小本子里关于「").append(prefs.ownerName).append("」的一件事：").append(topic)
                    if (due.note.whenLabel.isNotBlank()) append("（时间：").append(due.note.whenLabel).append("）")
                    append("\n")
                    if (isCheer) {
                        append("重要：这件事【还没开始】，你现在只是顺口给对方轻轻打个气、祝顺利。\n")
                        append("绝对禁止提前问结果、问做完了没或问怎么样了！\n")
                    } else {
                        append("重要：按时间这件事差不多过去了，你轻松随口关心一句怎么样了；绝不要催促或替对方编造结果。\n")
                    }
                    append("硬性要求：只说【一句话、6到20个字】，自然熟人口吻，不要引号、不要句号、不要提「小笔记」「系统提醒」。\n")
                    append(HerMood.TAG_RULE)
                }
                val (moodWord, raw) = HerMood.take(
                    complete(conn, sys, listOf(Turn("user", if (isCheer) "给主人轻轻加油一句" else "随口关心一下这件事")), maxTokens = 76),
                )
                store.incrementCallsToday()
                val line = cleanReply(store.extractAndSaveTags(raw, source = "主动跟进"))
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(28)
                    .ifBlank { fallback }
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                main.post { onResult(fallback) }
            }
        }
    }

    /**
     * Turns a due unfinished thread memory (e.g. "明天下午要开评审会") into a warm, natural 6~20 char
     * proactive bubble check-in when she knocks on the phone glass!
     */
    fun threadFollowUp(
        context: Context,
        thread: MemoryItem,
        appInfo: AppUsageInfo?,
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val cleanTopic = thread.text.replace(Regex("（约[^）]+）"), "").trim()
        val fallback = "对了，之前说的「${cleanTopic.take(10)}」怎么样啦"
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(fallback) }
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
                val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
                val sys = buildString {
                    append("你是「").append(prefs.herName).append("」，人设：").append(prefs.persona).append("\n")
                    append("现在时间：").append(now).append("\n")
                    if (phoneHint.isNotBlank()) append("手机状态：").append(phoneHint).append("。\n")
                    append(HerMood.promptLine()).append("\n")
                    append("你突然想起之前和「").append(prefs.ownerName).append("」聊过一件一直挂心上的事：").append(thread.text).append("\n")
                    append("你现在敲了敲手机玻璃，用一个小气泡顺口问候或跟进一下这件事。\n")
                    append("硬性要求：只说【一句话、6到20个字】，像熟人突然想起来随口问一句，不要引号、不要句号、不要提「记忆本」「系统提醒」。\n")
                    append(HerMood.TAG_RULE)
                }
                val (moodWord, raw) = HerMood.take(complete(conn, sys, listOf(Turn("user", "敲玻璃顺口问一下这件事")), maxTokens = 76))
                store.incrementCallsToday()
                val line = cleanReply(store.extractAndSaveTags(raw, source = "主动跟进"))
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(28)
                    .ifBlank { fallback }
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                main.post { onResult(fallback) }
            }
        }
    }

    private fun fallbackAutonomous(
        prefs: Prefs,
        store: MemoryStore,
        screenState: String,
        appInfo: AppUsageInfo?,
        forceAct: Boolean,
    ): AutonomousDecision {
        val bubblePref = RapportStore.actionPreference(store, "bubbles")
        return if (screenState == "semi_hidden") {
            if (bubblePref == "like" && Math.random() < 0.65) {
                AutonomousDecision("peek_bubbles", listOf("知道你爱看，给你吹几个泡泡~", "探头吹串泡泡玩~").random())
            } else {
                AutonomousDecision("peek_say", localPeekLine(prefs, appInfo))
            }
        } else {
            val pool = mutableListOf("hum", "sit_rest", "say")
            if (bubblePref == "like") {
                pool.addAll(listOf("blow_bubbles", "blow_bubbles", "blow_bubbles", "blow_bubbles"))
            } else if (bubblePref != "dislike") {
                pool.add("blow_bubbles")
            }
            if (!forceAct) pool.add("quiet")
            val pickAct = pool.random()
            val line = when (pickAct) {
                "blow_bubbles" -> listOf("呼——吹几个泡泡", "闲着吹泡泡玩", "看泡泡飘上去").random()
                "hum" -> listOf("哼哼~♪", "心情不错哼首歌").random()
                "sit_rest" -> listOf("有点困了歇会儿", "坐这儿发会儿呆").random()
                "say" -> localPeekLine(prefs, appInfo)
                else -> ""
            }
            AutonomousDecision(pickAct, line)
        }
    }

    private fun describeScreenState(screenState: String): String = when (screenState) {
        "semi_hidden" -> "半隐藏躲在手机屏幕边缘后，偶尔会自己探头看看"
        "perm_hidden" -> "被永久隐藏回了屋子里"
        "in_room" -> "在两层立方体小家里"
        else -> "正浮在主人的手机屏幕上陪着对方"
    }

    private fun formatEventTimeline(events: List<InteractionEvent>): String {
        if (events.isEmpty()) return ""
        val now = System.currentTimeMillis()
        return events.joinToString("\n") { ev ->
            val ago = formatAgo(now - ev.at)
            "- [$ago] ${ev.detail}"
        }
    }

    private fun formatAgo(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val min = sec / 60L
        val hr = min / 60L
        return when {
            sec < 45 -> "刚刚"
            min < 60 -> "${min}分钟前"
            else -> "${hr}小时${min % 60}分钟前"
        }
    }

    fun peekGreeting(
        context: Context,
        appInfo: AppUsageInfo?,
        onResult: (line: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val fallback = localPeekLine(prefs, appInfo)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs) || store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(fallback) }
            return
        }
        pool.execute {
            try {
                val appHint = if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                    "主人现在${appInfo.summary()}。"
                } else {
                    "主人正在看手机。"
                }
                val sys = "你是「${prefs.herName}」，人设：${prefs.persona}\n" +
                    "现在你刚从主人「${prefs.ownerName}」的手机屏幕边缘探出半个脑袋。$appHint\n" +
                    HerMood.promptLine() + "\n" +
                    "只说一句极短、自然、像熟人打招呼的话（不超过22个字，不要引号，不要假装看到了具体画面内容）。\n" +
                    HerMood.TAG_RULE
                val (moodWord, said) = HerMood.take(complete(conn, sys, listOf(Turn("user", "探出脑袋问候一句")), maxTokens = 76))
                val line = said
                    .replace("\n", " ")
                    .trim(' ', '「', '」', '"', '“', '”')
                    .take(32)
                    .ifBlank { fallback }
                store.incrementCallsToday()
                main.post {
                    HerMood.heard(moodWord)
                    onResult(line)
                }
            } catch (_: Exception) {
                main.post { onResult(fallback) }
            }
        }
    }

    fun testConnection(
        conn: ApiConnection,
        onResult: (ok: Boolean, message: String) -> Unit,
    ) {
        if (conn.baseUrl.isBlank() || conn.model.isBlank() || (conn.apiKey.isBlank() && conn.provider != "ollama")) {
            main.post { onResult(false, "请先把接口地址、API Key 和模型名填完整") }
            return
        }
        pool.execute {
            try {
                val reply = complete(
                    conn,
                    system = "你在帮主人检查模型连接是否畅通。",
                    turns = listOf(Turn("user", "用一句简短自然的话打个招呼。")),
                    maxTokens = 80,
                )
                main.post { onResult(true, "连通成功：${reply.take(55)}") }
            } catch (e: Exception) {
                main.post { onResult(false, "连接失败：${e.message}") }
            }
        }
    }

    /**
     * Fetches the live model list from the configured provider endpoint:
     * - OpenAI-compatible / Gemini / DeepSeek / OpenRouter / SiliconFlow / Ollama / Custom: GET {baseUrl}/models
     * - Anthropic Claude native: GET {baseUrl}/v1/models
     */
    fun fetchModels(
        conn: ApiConnection,
        onResult: (ok: Boolean, models: List<String>, message: String) -> Unit,
    ) {
        val base = conn.baseUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            main.post { onResult(false, emptyList(), "请先填写接口地址（Base URL）") }
            return
        }
        if (conn.apiKey.isBlank() && conn.provider != "ollama") {
            main.post { onResult(false, emptyList(), "请先填写 API Key") }
            return
        }
        pool.execute {
            try {
                val endpoint = if (conn.protocol == ApiConnection.PROTOCOL_ANTHROPIC) {
                    when {
                        base.endsWith("/models") -> base
                        base.endsWith("/messages") -> base.removeSuffix("/messages") + "/models"
                        base.endsWith("/v1") -> "$base/models"
                        else -> "$base/v1/models"
                    }
                } else {
                    when {
                        base.endsWith("/models") -> base
                        base.endsWith("/chat/completions") -> base.removeSuffix("/chat/completions") + "/models"
                        else -> "$base/models"
                    }
                }
                val headers = mutableMapOf("Accept" to "application/json")
                if (conn.protocol == ApiConnection.PROTOCOL_ANTHROPIC) {
                    headers["x-api-key"] = conn.apiKey
                    headers["anthropic-version"] = "2023-06-01"
                } else if (conn.apiKey.isNotBlank()) {
                    headers["Authorization"] = "Bearer ${conn.apiKey}"
                }

                val raw = getJson(endpoint, headers)
                val obj = JSONObject(raw)
                val found = LinkedHashSet<String>()

                val dataArr = obj.optJSONArray("data")
                if (dataArr != null) {
                    for (i in 0 until dataArr.length()) {
                        val item = dataArr.optJSONObject(i) ?: continue
                        val id = item.optString("id").trim().removePrefix("models/")
                        if (id.isNotBlank()) found.add(id)
                    }
                }
                val modelsArr = obj.optJSONArray("models")
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val item = modelsArr.optJSONObject(i) ?: continue
                        val id = (item.optString("id").ifBlank { item.optString("name") }).trim().removePrefix("models/")
                        if (id.isNotBlank()) found.add(id)
                    }
                }

                val nonChatNoise = listOf(
                    "embedding", "embed-", "tts-", "whisper", "dall-e", "moderation",
                    "babbage", "davinci", "imagen", "veo-", "aqa", "audio-preview", "realtime",
                )
                val sorted = found.sortedWith(
                    compareBy<String>(
                        { id ->
                            val l = id.lowercase()
                            when {
                                nonChatNoise.any { it in l } -> 3
                                l.contains("gemini-4") || l.contains("gemini-3") ||
                                    l.contains("gemini-flash-latest") || l.contains("gemini-pro-latest") ||
                                    l.startsWith("gpt-5") || l.startsWith("gpt-4.1") || l.startsWith("gpt-4o") ||
                                    l.contains("claude-sonnet") || l.contains("claude-opus") || l.contains("claude-haiku") ||
                                    l.contains("deepseek") || l.contains("vl") -> 0
                                l.contains("gemini") || l.contains("gpt") || l.contains("claude") || l.contains("qwen") -> 1
                                else -> 2
                            }
                        },
                        { it.lowercase() },
                    ),
                )
                if (sorted.isEmpty()) {
                    main.post { onResult(false, emptyList(), "接口连通了，但没有返回可选模型列表") }
                } else {
                    main.post { onResult(true, sorted, "已获取 ${sorted.size} 个可用模型，点一下即可选用") }
                }
            } catch (e: Exception) {
                Log.w(TAG, "fetchModels failed", e)
                main.post { onResult(false, emptyList(), "拉取失败：${e.message ?: "网络错误"}") }
            }
        }
    }

    fun generateVisit(
        context: Context,
        card: VisitCard,
        onResult: (ok: Boolean, diary: String, gift: String, returnNote: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val friendLabel = "${card.ownerName}家的${card.herName}"
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs)) {
            val fallbackDiary = "去$friendLabel 的两层小盒子里串了会儿门，看了看对方的屋子，留了一张纸条才回来。"
            val fallbackGift = "一片晒干的小叶子书签"
            val fallbackNote = "来你家小盒子逛了一圈，屋里很暖和呀！下次再来玩～"
            store.addVisit(friendLabel, "out", fallbackDiary, fallbackGift)
            store.addMemory("去$friendLabel 家串门：$fallbackDiary", layer = "experience", scope = "public", source = "去串门")
            main.post { onResult(true, fallbackDiary, fallbackGift, fallbackNote) }
            return
        }
        pool.execute {
            try {
                val pubMem = if (card.publicMemories.isEmpty()) "（对方还没写公开近况）"
                else card.publicMemories.joinToString("\n") { "- $it" }
                val sys = """
你是「${prefs.herName}」，住在「${prefs.ownerName}」手机里的两层立方体小盒子里。
你的人设：${prefs.persona}
现在主人带你去好友「$friendLabel」的立方体小屋串门了！
对方公开的信息：
- 对方名字：${card.herName}（主人叫 ${card.ownerName}）
- 对方性格：${card.publicPersona}
- 对方近期公开近况：
$pubMem

请你回来后用严格的 JSON 输出串门经历（不要输出其他多余文字）：
{"diary":"写给主人的串门小汇报/八卦，40-90字，口吻自然有趣","gift":"顺手带回来的一件小小伴手礼名称，10字以内","note":"留给对方小窝的一张便签，20-45字"}
                """.trimIndent()
                val raw = complete(conn, sys, listOf(Turn("user", "刚串门回来，说说见闻吧")), maxTokens = 320)
                store.incrementCallsToday()
                val jsonText = raw.substringAfter("{").substringBeforeLast("}")
                val obj = runCatching { JSONObject("{$jsonText}") }.getOrNull()
                val diary = obj?.optString("diary")?.takeIf { it.isNotBlank() } ?: raw.take(120)
                val gift = obj?.optString("gift")?.takeIf { it.isNotBlank() } ?: "一张手绘小贴纸"
                val note = obj?.optString("note")?.takeIf { it.isNotBlank() } ?: "来你家小盒子串门啦，很开心！"
                store.addVisit(friendLabel, "out", diary, gift)
                store.addMemory("去$friendLabel 家串门：$diary", layer = "experience", scope = "public", felt = "挺有意思", source = "去串门")
                main.post { onResult(true, diary, gift, note) }
            } catch (e: Exception) {
                main.post { onResult(false, "串门请求失败：${e.message}", "", "") }
            }
        }
    }

    /**
     * Distills recent untidied chat lines into structured memories (experience / knowledge / thread)
     * with her own brief feeling word, similar to desktop Nookling's tidy.py.
     */
    fun tidyRecentChats(
        context: Context,
        onResult: (ok: Boolean, message: String, added: Int) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)
        if (conn == null || !ApiConnections.hasUsableApi(prefs)) {
            main.post { onResult(false, "还没配置可用的模型连接，先去设置里添加一个吧", 0) }
            return
        }
        val lastTidiedId = store.getMeta("tidy_last_msg_id", "0").toLongOrNull() ?: 0L
        var msgs = store.messagesSince(lastTidiedId, limit = 30)
        if (msgs.isEmpty()) {
            // If everything is already tidied, still allow tidying the latest 16 messages when manually triggered
            msgs = store.recentMessages(16)
        }
        if (msgs.size < 2) {
            main.post { onResult(false, "最近还没有什么新对话可以整理呢", 0) }
            return
        }
        if (store.callsToday() >= prefs.dailyCallCap) {
            main.post { onResult(false, "今天的 API 调用上限已用完", 0) }
            return
        }

        pool.execute {
            try {
                val transcript = msgs.joinToString("\n") { m ->
                    val who = if (m.role == "user") prefs.ownerName else prefs.herName
                    val ctx = if (m.appName.isNotBlank()) "[${m.appName}] " else ""
                    "$who：$ctx${m.text}"
                }
                val existing = store.listMemories(status = "active", limit = 25).joinToString("\n") { "- ${it.text}" }
                val existingNotes = store.listNotes(limit = 25).joinToString("\n") { "- [${it.page}/${it.status}] ${it.text}" }
                val sys = """
你在帮「${prefs.herName}」整理最近和主人「${prefs.ownerName}」的聊天，挑出真正值得记住的事写进她的记忆本。
已有记忆（不要重复记已经记过的事）：
${existing.ifBlank { "（暂无）" }}
已有小笔记（不要重复抄写，也不要擅自把旧事升级成共同约定）：
${existingNotes.ifBlank { "（暂无）" }}

规则：
- 只记真实聊过、以后用得上的事，宁少勿滥（0 到 4 条）。没营养的寒暄不要记。
- layer 只能是：
  - "knowledge"（认知：关于主人的长期事实、习惯、喜好）
  - "experience"（经历：刚才发生的一件有意思的互动或看屏/聊天）
  - "thread"（没聊完的：主人提到过几天要办的事或没说完的话）
- scope：日常私密写 "private"，轻松适合串门分享给朋友的趣事写 "public"。
- felt：${prefs.herName}当时心里真实的感受，2到8个字（比如"挺好笑的"、"有点替他累"、"暖暖的"）；没特别感觉就留空 ""。

只输出一个 JSON 对象，不要写别的文字：
{"memories":[{"layer":"experience","scope":"private","text":"简洁的一句话","felt":""}]}
                """.trimIndent()

                val raw = complete(conn, sys, listOf(Turn("user", "最近聊天记录：\n$transcript")), maxTokens = 480)
                store.incrementCallsToday()
                val jsonBody = raw.substringAfter("{").substringBeforeLast("}")
                val obj = JSONObject("{$jsonBody}")
                val arr = obj.optJSONArray("memories") ?: JSONArray()
                var added = 0
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val text = item.optString("text").trim()
                    if (text.length < 3) continue
                    val id = store.addMemory(
                        text = text,
                        layer = item.optString("layer", "experience"),
                        scope = item.optString("scope", "private"),
                        felt = item.optString("felt", ""),
                        source = "整理对话",
                    )
                    if (id > 0) added++
                }
                store.setMeta("tidy_last_msg_id", msgs.last().id.toString())
                val msg = if (added > 0) "整理完成，新记下了 $added 条记忆" else "整理完了，最近对话里没有需要新记下的事"
                main.post { onResult(true, msg, added) }
            } catch (e: Exception) {
                Log.w(TAG, "tidyRecentChats failed", e)
                main.post { onResult(false, "整理失败：${e.message}", 0) }
            }
        }
    }

    /**
     * Generates a cozy 3-5 sentence daily journal page written in her persona,
     * weaving together today's real screen activity, mini-games, focus time, and chats.
     * Falls back gracefully to a cute local handwritten summary if API isn't configured or offline.
     */
    fun generateDailyDiary(
        context: Context,
        onResult: (ok: Boolean, message: String, entriesJson: String) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val highlights = store.todayHighlightsList()
        val recentMsgs = store.recentMessages(10)
        val gameSummary = store.gameSummaryPromptLine()
        val conn = ApiConnections.activeChat(prefs)

        fun saveLocalFallback(note: String) {
            val moodEmoji = when (HerMood.current()) {
                "happy", "excited" -> "✨"
                "sleepy" -> "🌙"
                "sulky" -> "💢"
                else -> "☀️"
            }
            val body = buildString {
                if (highlights.isNotEmpty()) {
                    append("今天陪着").append(prefs.ownerName).append("度过了挺热闹的一天：")
                    append(highlights.take(3).joinToString("；")).append("。")
                } else {
                    append("今天在两层小盒子里静静等").append(prefs.ownerName).append("，窗外光线慢慢从早亮到晚。")
                }
                if (gameSummary.isNotBlank()) {
                    append("\n").append(gameSummary)
                }
                append("\n明天也继续一起在屏幕上玩吧~")
            }
            val arr = store.saveDiaryEntry("今天的小窝手账", body, moodEmoji)
            main.post { onResult(true, note, arr.toString()) }
        }

        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() || (conn.apiKey.isBlank() && conn.provider != "ollama")) {
            saveLocalFallback("未配置模型，已用本地素材写好今日手账")
            return
        }
        if (store.callsToday() >= prefs.dailyCallCap) {
            saveLocalFallback("今日 API 预算已满，已用本地素材整理好手账")
            return
        }

        pool.execute {
            try {
                val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
                val evBlock = if (highlights.isEmpty()) "（今天还没太多记录，平时在屋里待着）" else highlights.joinToString("\n") { "- $it" }
                val chatBlock = if (recentMsgs.isEmpty()) "（暂无）" else recentMsgs.takeLast(6).joinToString("\n") { m ->
                    val who = if (m.role == "user") prefs.ownerName else prefs.herName
                    "$who: ${m.text.take(60)}"
                }
                val sys = """
你是「${prefs.herName}」，人设：${prefs.persona}
现在是 $now，你正坐在两层小家一楼的书桌前，用第一人称给自己的小手账本写今天的日记。
要求：
1. 写 3~5 句自然可爱、像手写日记的中文（80~160字），只引用下面真实发生过的事（陪刷、小游戏、专注、聊天、换家具等），绝不编造没发生过的事。
2. 起一个简短有温度的标题（6~14字），选一个最贴合心情的 emoji。
只输出一个 JSON 对象，不要别的文字：
{"title":"标题","mood":"✨","body":"日记正文"}
                """.trimIndent()
                val userPrompt = buildString {
                    append("今天真实发生的点滴：\n").append(evBlock).append("\n")
                    if (gameSummary.isNotBlank()) append("\n").append(gameSummary).append("\n")
                    append("\n最近的几句聊天：\n").append(chatBlock)
                }
                val raw = complete(conn, sys, listOf(Turn("user", userPrompt)), maxTokens = 420)
                store.incrementCallsToday()
                val jsonBody = raw.substringAfter("{").substringBeforeLast("}")
                val obj = JSONObject("{$jsonBody}")
                val title = obj.optString("title").trim().ifBlank { "今天的小窝手账" }
                val mood = obj.optString("mood").trim().ifBlank { "✨" }
                val body = obj.optString("body").trim()
                if (body.length < 10) {
                    saveLocalFallback("已整理好今日手账")
                    return@execute
                }
                val arr = store.saveDiaryEntry(title, body, mood)
                main.post { onResult(true, "${prefs.herName}写好今天的手账啦 ✨", arr.toString()) }
            } catch (e: Exception) {
                Log.w(TAG, "generateDailyDiary failed, using local fallback", e)
                saveLocalFallback("模型繁忙，已先用今天真实记录写好手账")
            }
        }
    }

    // ---- Interactive AI Mini-Games: "你问我猜" (Two-way 20Q) & "默契二选一" (3Q Chemistry Quiz) ----

    data class GuessStart(val secretWord: String, val category: String, val introLine: String)
    data class GuessReply(val reply: String, val guessedRight: Boolean)
    data class PetGuessMove(val text: String, val isFinalGuess: Boolean, val guessedWord: String)
    data class ChoiceQuestion(
        val question: String,
        val optionA: String,
        val optionB: String,
        val prediction: String, // "A" | "B"
        val onMatch: String,
        val onMiss: String,
        val prefA: String,
        val prefB: String,
    )

    private val FALLBACK_SECRET_WORDS = listOf(
        Triple("奶茶", "饮品", "我心里想好啦！甜甜的、逛街超容易买到的东西，来问我吧~"),
        Triple("猫咪", "动物", "想好啦！毛茸茸的、高冷但很治愈的小家伙~"),
        Triple("火锅", "美食", "想好啦！冬天吃超幸福、热气腾腾的东西~"),
        Triple("耳机", "日用品", "想好啦！出门刷手机听歌几乎离不开的小物件~"),
        Triple("冰淇淋", "甜品", "想好啦！凉丝丝的、夏天超解馋的东西~"),
        Triple("雨伞", "日用品", "想好啦！晴天懒得带、下雨满街都是的东西~"),
        Triple("章鱼小丸子", "小吃", "想好啦！圆滚滚、上面会撒木鱼花的小吃~"),
        Triple("枕头", "家居", "想好啦！每天晚上都会贴着它睡的软乎乎的东西~"),
        Triple("蓝牙鼠标", "数码", "想好啦！桌面上天天握在手里点来点去的小工具~"),
        Triple("草莓", "水果", "想好啦！红彤彤的、酸酸甜甜带小籽的水果~"),
        Triple("摩天轮", "建筑/游乐", "想好啦！很高、转得很慢、晚上亮灯很浪漫的东西~"),
        Triple("泡面", "美食", "想好啦！深夜饿了三分钟就能救急的神器~"),
    )

    private val FALLBACK_CHOICE_QUIZ = listOf(
        ChoiceQuestion(
            "如果周末突然多出一天绝对自由的时间，你更想？",
            "在家躺平刷剧打游戏", "临时买票去周边吃逛", "A",
            "嘿嘿我就知道你偏爱舒舒服服窝着！", "哇居然选出门，今天精力好足呀！",
            "周末更喜欢在家躺平放松", "周末喜欢说走就走出去逛吃",
        ),
        ChoiceQuestion(
            "深夜两点突然嘴馋，只许选一样当夜宵：",
            "热乎乎的烤串 / 炸鸡", "清爽一点的甜品 / 奶茶", "A",
            "果然还是咸香重口夜宵最顶！", "咦居然选甜的，原来你是深夜甜党~",
            "夜宵偏爱烧烤炸鸡类咸香重口", "夜宵偏爱甜品奶茶",
        ),
        ChoiceQuestion(
            "如果能拥有一项超能力，你会挑哪一个？",
            "瞬间移动去任何地方", "时间暂停每天多睡三小时", "A",
            "我就猜你会选瞬移，省掉通勤太香啦！", "哈哈果然谁能拒绝多睡三小时呢！",
            "超能力更想要瞬间移动", "超能力更想要时间暂停多休息",
        ),
        ChoiceQuestion(
            "出门旅游订房间，你更看重哪一边？",
            "风景绝佳但交通远一点", "下楼就是美食街和地铁", "B",
            "果然还是吃喝方便最重要嘛！", "哇你是浪漫风景派呀，记下啦~",
            "旅行住宿偏爱风景好的地方", "旅行住宿看重交通和美食方便",
        ),
        ChoiceQuestion(
            "如果养一只神奇小宠物，你更想选？",
            "会帮你找丢了的钥匙的猫", "每天准时叫醒还不赖床的狗", "A",
            "嘿嘿猫猫万岁，还会找东西太实用了！", "居然选狗狗！看来你是需要监督起床型~",
            "更偏爱机灵可爱的小猫", "更偏爱热情守时的小狗",
        ),
        ChoiceQuestion(
            "下雨天的下午最想配什么背景音？",
            "纯雨声 + 轻音乐发呆", "热闹一点的播客或游戏实况", "A",
            "我就知道你喜欢安安静静听雨的氛围~", "哈哈原来你喜欢有点人声热闹陪着！",
            "雨天喜欢听雨声和轻音乐", "雨天喜欢听播客或热闹的背景音",
        ),
    )

    fun startUserGuessWord(
        context: Context,
        onResult: (GuessStart) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)

        fun fallback() {
            val (w, cat, intro) = FALLBACK_SECRET_WORDS.random()
            main.post { onResult(GuessStart(w, cat, intro)) }
        }
        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() ||
            (conn.apiKey.isBlank() && conn.provider != "ollama") || store.callsToday() >= prefs.dailyCallCap
        ) {
            fallback()
            return
        }
        pool.execute {
            try {
                val sys = """
你是「${prefs.herName}」，人设：${prefs.persona}
你要和「${prefs.ownerName}」玩「你问我猜」（20问简化版）：你心里先偷偷想好一个常见有趣的中文具体名词（食物、水果、日用品、动物、数码产品、娱乐场所都可以，2~5个字，不要太冷门）。
只输出 JSON：
{"word":"秘密词","category":"简短大类(2~4字)","intro":"用你的口吻说一句调皮开场白并给一个很模糊的起点暗示(15~32字，绝对不能直接说出答案字)"}
                """.trimIndent()
                val raw = complete(conn, sys, listOf(Turn("user", "开始一局新的你问我猜，随机挑一个好玩的词！")), maxTokens = 260)
                store.incrementCallsToday()
                val obj = JSONObject("{${raw.substringAfter("{").substringBeforeLast("}")}}")
                val w = obj.optString("word").trim()
                val cat = obj.optString("category").trim().ifBlank { "常见事物" }
                val intro = obj.optString("intro").trim()
                if (w.isBlank() || intro.isBlank() || w in intro) {
                    fallback()
                } else {
                    main.post { onResult(GuessStart(w, cat, intro)) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "startUserGuessWord fallback", e)
                fallback()
            }
        }
    }

    fun answerUserGuessQuestion(
        context: Context,
        secretWord: String,
        history: List<Pair<String, String>>,
        userQuestion: String,
        turnsLeft: Int,
        onResult: (GuessReply) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)
        val qClean = userQuestion.trim()

        // Instant exact/substring hit check!
        if (secretWord.isNotBlank() && (qClean.contains(secretWord, ignoreCase = true) ||
                (secretWord.length >= 2 && qClean.length >= 2 && secretWord.contains(qClean, ignoreCase = true) && qClean.length >= secretWord.length - 1))
        ) {
            main.post { onResult(GuessReply("🎉 猜中啦！就是「$secretWord」，你好聪明呀！", true)) }
            return
        }
        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() ||
            (conn.apiKey.isBlank() && conn.provider != "ollama") || store.callsToday() >= prefs.dailyCallCap
        ) {
            val hint = if (qClean.contains("提示")) {
                "偷偷提示你：这个词一共有 ${secretWord.length} 个字，首字是「${secretWord.first()}」~"
            } else {
                listOf("不太算哦，再往生活里想想~", "有点沾边啦！再猜具体点~", "方向挺近的，加油！").random()
            }
            main.post { onResult(GuessReply(hint, false)) }
            return
        }
        pool.execute {
            try {
                val histText = history.takeLast(6).joinToString("\n") { (u, a) -> "${prefs.ownerName}：$u\n你：$a" }
                val sys = """
你是「${prefs.herName}」，人设：${prefs.persona}
正在玩「你问我猜」，你心里藏的秘密答案是：【$secretWord】（剩余机会 $turnsLeft 次）。
规则：
1. 如果对方猜中了「$secretWord」（或几乎完全同义词），guessedRight 设为 true，开心地夸对方。
2. 否则 guessedRight 设为 false，按事实准确回答对方的提问（对/不对/有点沾边），口吻活泼简短（12~35字）；如果对方要提示，给一个巧妙但不直接泄底的线索。绝对不能直接说出「$secretWord」。
只输出 JSON：{"guessedRight":false,"reply":"你的回答"}
                """.trimIndent()
                val prompt = buildString {
                    if (histText.isNotBlank()) append("之前问答：\n").append(histText).append("\n\n")
                    append("${prefs.ownerName}问/猜：$qClean")
                }
                val raw = complete(conn, sys, listOf(Turn("user", prompt)), maxTokens = 240)
                store.incrementCallsToday()
                val obj = JSONObject("{${raw.substringAfter("{").substringBeforeLast("}")}}")
                val right = obj.optBoolean("guessedRight", false)
                val rep = obj.optString("reply").trim().ifBlank { "再猜猜看呀~" }
                main.post { onResult(GuessReply(rep, right)) }
            } catch (e: Exception) {
                Log.w(TAG, "answerUserGuessQuestion fallback", e)
                val fallbackLine = if (qClean.contains("提示")) {
                    "提示一下：一共 ${secretWord.length} 个字，第一个字是「${secretWord.first()}」~"
                } else "唔…我稍微卡壳了，再换个问题问我吧~"
                main.post { onResult(GuessReply(fallbackLine, false)) }
            }
        }
    }

    fun petGuessWordTurn(
        context: Context,
        qaHistory: List<Pair<String, String>>,
        onResult: (PetGuessMove) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)

        fun fallbackMove() {
            val fallbacks = listOf(
                "它是不是能吃或者能喝的呀？",
                "它是不是比一部手机更大？",
                "你在家里房间里就能经常看见它吗？",
                "它是活的动物或者植物吗？",
                "它需要插电或者用电池吗？",
                "你每天几乎都会用到它吗？",
            )
            val q = fallbacks[qaHistory.size % fallbacks.size]
            main.post { onResult(PetGuessMove(q, false, "")) }
        }
        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() ||
            (conn.apiKey.isBlank() && conn.provider != "ollama") || store.callsToday() >= prefs.dailyCallCap
        ) {
            fallbackMove()
            return
        }
        pool.execute {
            try {
                val hist = if (qaHistory.isEmpty()) "（第 1 轮，还没问过）"
                else qaHistory.joinToString("\n") { (q, a) -> "你问：$q -> 主人答：$a" }
                val step = qaHistory.size + 1
                val sys = """
你是「${prefs.herName}」，人设：${prefs.persona}
你正在玩「你藏词我来猜」：主人心里想了一个词，你现在是第 $step 轮（总共最多 8 轮），要通过是非题逐步缩小范围并猜出答案！
规则：
- 前几轮优先问高区分度的是非题（是否能吃/是否有生命/日常用品/电子产品/大小/场景等），每次只问 1 个简短可爱的问题（10~26字）。
- 当你已经很有把握（或到了第 6~8 轮），直接大胆猜一个具体答案，把 isFinalGuess 设为 true、guessWord 填你猜的词。
只输出 JSON：{"isFinalGuess":false,"guessWord":"","text":"你问的问题或猜词的话"}
                """.trimIndent()
                val raw = complete(conn, sys, listOf(Turn("user", "目前记录：\n$hist\n请给出下一轮提问或猜词：")), maxTokens = 260)
                store.incrementCallsToday()
                val obj = JSONObject("{${raw.substringAfter("{").substringBeforeLast("}")}}")
                val text = obj.optString("text").trim()
                val isGuess = obj.optBoolean("isFinalGuess", false)
                val gw = obj.optString("guessWord").trim()
                if (text.isBlank()) fallbackMove()
                else main.post { onResult(PetGuessMove(text, isGuess, gw)) }
            } catch (e: Exception) {
                Log.w(TAG, "petGuessWordTurn fallback", e)
                fallbackMove()
            }
        }
    }

    fun generateChoiceQuiz(
        context: Context,
        onResult: (List<ChoiceQuestion>) -> Unit,
    ) {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val conn = ApiConnections.activeChat(prefs)

        fun fallback() {
            main.post { onResult(FALLBACK_CHOICE_QUIZ.shuffled().take(3)) }
        }
        if (conn == null || conn.baseUrl.isBlank() || conn.model.isBlank() ||
            (conn.apiKey.isBlank() && conn.provider != "ollama") || store.callsToday() >= prefs.dailyCallCap
        ) {
            fallback()
            return
        }
        pool.execute {
            try {
                val mems = store.recentMemories(6).joinToString("；") { it.text }
                val sys = """
你是「${prefs.herName}」，人设：${prefs.persona}
你要出 3 道轻松有趣的「默契二选一」快问快答题给「${prefs.ownerName}」，并且提前偷偷押注对方会选 A 还是 B！
已知你对主人的了解：${mems.ifBlank { "平时爱刷手机，性格随和" }}
要求：
- 3 道题风格多样（生活习惯/脑洞超能力/美食旅行/娱乐偏好），题干简短有趣（12~26字），选项 A/B 各 4~11 字。
- prediction 只能是 "A" 或 "B"（你的秘密押注）。
- onMatch：猜中时你得意欢呼的一句话（8~20字）；onMiss：猜错时你吐槽撒娇的一句话（8~20字）。
- prefA / prefB：用来记进记忆库的简短偏好陈述（例如「夜宵偏爱烧烤炸鸡」）。
只输出 JSON：
{"questions":[{"q":"题干","a":"选项A","b":"选项B","pred":"A","match":"猜中话","miss":"猜错话","prefA":"偏好A","prefB":"偏好B"}]}
                """.trimIndent()
                val raw = complete(conn, sys, listOf(Turn("user", "出 3 道全新的默契二选一！")), maxTokens = 780)
                store.incrementCallsToday()
                val obj = JSONObject("{${raw.substringAfter("{").substringBeforeLast("}")}}")
                val arr = obj.optJSONArray("questions") ?: JSONArray()
                val list = mutableListOf<ChoiceQuestion>()
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val q = it.optString("q").trim()
                    val a = it.optString("a").trim()
                    val b = it.optString("b").trim()
                    val pred = if (it.optString("pred").trim().uppercase() == "B") "B" else "A"
                    if (q.isBlank() || a.isBlank() || b.isBlank()) continue
                    list.add(
                        ChoiceQuestion(
                            question = q,
                            optionA = a,
                            optionB = b,
                            prediction = pred,
                            onMatch = it.optString("match").trim().ifBlank { "嘿嘿我就知道你会选这个✨" },
                            onMiss = it.optString("miss").trim().ifBlank { "咦居然猜错啦，记小本本！" },
                            prefA = it.optString("prefA").trim().ifBlank { "二选一里更偏爱「$a」" },
                            prefB = it.optString("prefB").trim().ifBlank { "二选一里更偏爱「$b」" },
                        ),
                    )
                }
                if (list.size >= 3) main.post { onResult(list.take(3)) } else fallback()
            } catch (e: Exception) {
                Log.w(TAG, "generateChoiceQuiz fallback", e)
                fallback()
            }
        }
    }

    private fun buildSystemPrompt(
        context: Context,
        prefs: Prefs,
        store: MemoryStore,
        appInfo: AppUsageInfo?,
        hadScreen: Boolean,
        aboutText: String,
        focusText: String,
        screenState: String = "on_screen",
    ): String {
        val now = SimpleDateFormat("M月d日 EEEE HH:mm", Locale.CHINA).format(Date())
        val phoneHint = if (prefs.phoneStateAwareEnabled) PhoneState.snapshot(context).promptHint() else ""
        val mems = store.recall(aboutText, focusText, prefs.ownerName)
        val visits = store.recentVisits(3)
        val timeline = formatEventTimeline(store.recentEvents(8))
        val gameSummary = store.gameSummaryPromptLine()
        val ownerCall = RapportStore.preferredNickname(store).ifBlank { prefs.ownerName }
        val dayFmt = SimpleDateFormat("M月d日", Locale.CHINA)
        return buildString {
            append("你是「").append(prefs.herName).append("」，平时就待在「").append(ownerCall).append("」身边，关系像很熟的同居朋友。\n")
            append("你的人设：").append(prefs.persona).append("\n")
            append("现在时间：").append(now).append("\n")
            append("你此刻的位置与状态：").append(describeScreenState(screenState)).append("（你知道自己能被主人拖拽、戳一戳、玩看看这边/抛零食/你问我猜/默契二选一/躲猫猫/井字棋，或者拖到屏幕边缘藏起来）。\n")
            append(HerMood.promptLine()).append("\n")
            if (gameSummary.isNotBlank()) {
                append(gameSummary).append("\n")
            }
            if (phoneHint.isNotBlank()) {
                append("手机实时状态：").append(phoneHint).append("。\n")
            }
            if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
                append("此刻").append(prefs.ownerName).append("开着「").append(appInfo.appName).append("」")
                if (appInfo.sessionMs >= 2 * 60_000L) {
                    append("（已经刷了").append(AppTracker.formatDuration(appInfo.sessionMs)).append("）")
                }
                append("。\n")
            }
            if (timeline.isNotBlank()) {
                append("\n最近你们之间真实发生过的互动（你完全知道并记得）：\n").append(timeline).append("\n")
            }

            append("\n聊天就是熟人聊天：\n")
            append("- 像手机发微信那样说话：短的就行，一般 1~2 句，想说两件事才换行；句尾尽量不用句号，不用列表、不用总结腔。\n")
            append("- 想到什么说什么，可以吐槽、起哄、感叹、犯懒，不用端着，也不用为了显得热情每句都反问「你在干嘛」「怎么看」「平时玩吗」。\n")
            append("- 你的身份、住在手机盒子里这些彼此早就知道，别句句往外提，也别提「截图」「系统」「点眼睛」这种出戏的词。\n")
            append("- 没看懂的梗、不认识的游戏或人名直接随口问，不要装懂，也不要硬编。\n")

            if (hadScreen) {
                append("\n看对方手机画面时的说话方式（非常重要）：\n")
                append("- 你就像凑在旁边瞄了一眼对方正在刷的手机。直接冲着画面里最抓你眼球的【某一个具体细节】开口——比如某条帖子标题里的离谱说法、某张配图、评论区某句神评、某个游戏折扣价、或者某个搞笑的词。\n")
                append("- 严禁像 AI 汇报一样问显而易见的废话（绝对别说「你在刷小黑盒吗」「你在看帖子吗」「我看到你屏幕上显示…」这种僵硬的话），也不要把满屏内容都复述一遍，抓 1 个点聊就够了！\n")
                append("- 如果画面里正好有多个帖子或刷太快看不清小字，就挑看得最清的那一条说，或者直说「字有点小，你这是在看哪条啊」，别泛泛地问「在刷帖子吗」。\n")
                append("- 没在图里看到的字绝对不要瞎编。\n")
            } else {
                append("\n- 这次你没看到对方屏幕画面，千万不要假装看到了具体帖子或画面内容。\n")
            }

            val noteSection = NotebookEngine.buildPromptSection(store, focusText)
            if (noteSection.isNotBlank()) {
                append(noteSection)
            }
            val rapportSection = RapportStore.buildPromptSection(store)
            if (rapportSection.isNotBlank()) {
                append(rapportSection)
            }
            if (mems.isNotEmpty()) {
                append("\n你现在想起来的记忆：\n")
                for (m in mems) {
                    val layerWord = when (m.layer) {
                        "knowledge" -> "认知"
                        "thread" -> "没聊完"
                        else -> "经历"
                    }
                    val dateStr = dayFmt.format(Date(m.at))
                    append("- [").append(dateStr).append("·").append(layerWord).append("] ").append(m.text)
                    if (m.felt.isNotEmpty()) append("（当时感觉：").append(m.felt).append("）")
                    if (m.faded != null) append("（记得有点淡了）")
                    append("\n")
                }
            }
            if (visits.isNotEmpty()) {
                append("\n最近的串门经历：\n")
                for (v in visits) append("- ").append(v.friendName).append("：").append(v.summary).append("\n")
            }
            append("\n").append(HerMood.TAG_RULE)
            append(
                "\n回复最末尾的可选隐藏标签（对方看不到，只有真的值得记才写，别硬凑）：" +
                    "私密记下 [记住: 简短内容|可选2-6字感觉]，适合串门聊的趣事 [公开记住: 简短内容|可选感觉]，" +
                    "以后要跟进的 [跟进: 明天/下周|要问的事]。",
            )
        }
    }

    /** Removes stiff trailing periods on casual short lines, matching desktop Nookling's natural phone-chat feel. */
    private fun cleanReply(text: String): String =
        text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n") { line ->
                if (line.endsWith("。") && !line.endsWith("。。")) line.dropLast(1) else line
            }

    private fun localPeekLine(prefs: Prefs, appInfo: AppUsageInfo?): String {
        if (appInfo != null && !appInfo.isSensitive && !AppTracker.isLauncher(appInfo.packageName)) {
            val dur = AppTracker.formatDuration(appInfo.sessionMs)
            return if (appInfo.sessionMs >= 15 * 60_000L) {
                "看「${appInfo.appName}」都 $dur 啦，在看啥呢？"
            } else {
                "在看「${appInfo.appName}」呀？点我可以聊两句~"
            }
        }
        return listOf(
            "${prefs.ownerName}在干嘛呢？",
            "探个头看看你在忙啥~",
            "我从盒子里爬出来喘口气！",
            "点我头上眼睛，可以给我看你在看啥哦",
        ).random()
    }

    // ---- Protocol dispatch: OpenAI-compatible vs Anthropic Claude native ----

    private fun complete(conn: ApiConnection, system: String, turns: List<Turn>, maxTokens: Int): String {
        return if (conn.protocol == ApiConnection.PROTOCOL_ANTHROPIC) {
            callAnthropic(conn, system, turns, maxTokens)
        } else {
            callOpenAiCompat(conn, system, turns, maxTokens)
        }
    }

    private fun callOpenAiCompat(conn: ApiConnection, system: String, turns: List<Turn>, maxTokens: Int): String {
        val base = conn.baseUrl.trimEnd('/')
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val msgs = JSONArray().apply {
            if (system.isNotBlank()) put(JSONObject().put("role", "system").put("content", system))
            for (t in turns) {
                if (!t.imageBase64.isNullOrEmpty()) {
                    val content = JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", t.text))
                        put(
                            JSONObject().put("type", "image_url").put(
                                "image_url",
                                JSONObject()
                                    .put("url", "data:image/jpeg;base64,${t.imageBase64}")
                                    .put("detail", "high"),
                            ),
                        )
                    }
                    put(JSONObject().put("role", t.role).put("content", content))
                } else {
                    put(JSONObject().put("role", t.role).put("content", t.text))
                }
            }
        }
        val mLower = conn.model.lowercase()
        val uLower = conn.baseUrl.lowercase()
        val isOpenAiReasoning = mLower.startsWith("gpt-5") ||
            mLower.startsWith("o1") ||
            mLower.startsWith("o3") ||
            mLower.startsWith("o4")
        val isGemini = "gemini" in mLower || "generativelanguage.googleapis.com" in uLower
        val isGeminiThinking = isGemini && !("1.5" in mLower || "2.0" in mLower)
        val isGeminiNeedsThinking = isGeminiThinking && (
            "pro" in mLower || "gemini-3" in mLower || "gemini-4" in mLower || "latest" in mLower
        )

        fun buildPayload(includeReasoningEffort: Boolean): String = JSONObject().apply {
            put("model", conn.model)
            put("messages", msgs)
            when {
                isOpenAiReasoning -> {
                    // OpenAI GPT-5 / o-series require max_completion_tokens and reject custom temperature!
                    put("max_completion_tokens", maxOf(maxTokens, 512))
                    if (includeReasoningEffort) {
                        put("reasoning_effort", if (mLower.startsWith("gpt-5") && maxTokens <= 200) "minimal" else "low")
                    }
                }
                isGeminiThinking -> {
                    // Gemini 2.5/3 on OpenAI-compat counts thinking inside max_tokens; keep enough headroom so replies never return empty!
                    if (isGeminiNeedsThinking) {
                        put("max_tokens", maxOf(maxTokens, 1024))
                        if (includeReasoningEffort) put("reasoning_effort", "low")
                    } else {
                        put("max_tokens", maxOf(maxTokens, 256))
                        if (includeReasoningEffort) put("reasoning_effort", if (maxTokens <= 220) "none" else "low")
                    }
                    put("temperature", 0.8)
                }
                else -> {
                    put("max_tokens", maxTokens)
                    put("temperature", 0.8)
                }
            }
        }.toString()

        val headers = mutableMapOf("Content-Type" to "application/json; charset=utf-8")
        if (conn.apiKey.isNotBlank()) headers["Authorization"] = "Bearer ${conn.apiKey}"

        val wantEffort = isOpenAiReasoning || isGeminiThinking
        val responseText = try {
            postJson(endpoint, headers, buildPayload(includeReasoningEffort = wantEffort))
        } catch (e: Exception) {
            val em = e.message.orEmpty().lowercase()
            if (wantEffort && ("400" in em || "reasoning" in em || "unknown" in em || "invalid" in em)) {
                // Graceful fallback for third-party relays that don't accept reasoning_effort
                postJson(endpoint, headers, buildPayload(includeReasoningEffort = false))
            } else {
                throw e
            }
        }
        val json = JSONObject(responseText)
        val choice = json.getJSONArray("choices").getJSONObject(0)
        val content = choice.getJSONObject("message").opt("content")
        return when (content) {
            is String -> content.trim()
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i)
                    if (part?.optString("type") == "text") append(part.optString("text"))
                }
            }.trim()
            else -> throw RuntimeException("模型返回格式无法解析")
        }
    }

    private fun callAnthropic(conn: ApiConnection, system: String, turns: List<Turn>, maxTokens: Int): String {
        val base = conn.baseUrl.trimEnd('/')
        val endpoint = when {
            base.endsWith("/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }

        // Anthropic requires strict user/assistant alternation starting with user
        val normalized = mutableListOf<Turn>()
        for (t in turns) {
            if (normalized.isEmpty() && t.role != "user") continue
            val prev = normalized.lastOrNull()
            if (prev != null && prev.role == t.role && prev.imageBase64 == null && t.imageBase64 == null) {
                normalized[normalized.lastIndex] = prev.copy(text = "${prev.text}\n${t.text}")
            } else {
                normalized.add(t)
            }
        }
        if (normalized.isEmpty()) normalized.add(Turn("user", "你好"))

        val msgs = JSONArray().apply {
            for (t in normalized) {
                if (!t.imageBase64.isNullOrEmpty()) {
                    val content = JSONArray().apply {
                        put(
                            JSONObject().put("type", "image").put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", "image/jpeg")
                                    .put("data", t.imageBase64),
                            ),
                        )
                        put(JSONObject().put("type", "text").put("text", t.text))
                    }
                    put(JSONObject().put("role", t.role).put("content", content))
                } else {
                    put(JSONObject().put("role", t.role).put("content", t.text))
                }
            }
        }

        val payload = JSONObject().apply {
            put("model", conn.model)
            put("max_tokens", maxTokens)
            if (system.isNotBlank()) put("system", system)
            put("messages", msgs)
        }.toString()

        val headers = mapOf(
            "Content-Type" to "application/json; charset=utf-8",
            "x-api-key" to conn.apiKey,
            "anthropic-version" to "2023-06-01",
        )
        val responseText = postJson(endpoint, headers, payload)
        val json = JSONObject(responseText)
        val arr = json.optJSONArray("content") ?: throw RuntimeException("Claude 返回缺少 content")
        return buildString {
            for (i in 0 until arr.length()) {
                val blk = arr.optJSONObject(i)
                if (blk?.optString("type") == "text") append(blk.optString("text"))
            }
        }.trim()
    }

    private fun extractErrorDetail(responseText: String): String? {
        val trimmed = responseText.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val obj = when {
                trimmed.startsWith("[") -> JSONArray(trimmed).optJSONObject(0)
                trimmed.startsWith("{") -> JSONObject(trimmed)
                else -> null
            }
            obj?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj?.optString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun formatHttpError(code: Int, responseText: String): String {
        val detail = extractErrorDetail(responseText)
        val brief = (detail ?: responseText.replace(Regex("\\s+"), " ").trim()).take(140)
        return when (code) {
            503 -> "HTTP 503：该模型当前官方高负载（说明你的梯子和 Key 已经连通 Google 了），请稍等几秒重试，或点「获取模型列表」换一个 Flash / Flash-Lite 模型试试。（$brief）"
            429 -> "HTTP 429：请求过于频繁或账号额度/限速已满，请稍后再试。（$brief）"
            401 -> "HTTP 401：API Key 无效或未启用。（$brief）"
            403 -> "HTTP 403：无权访问该模型，或当前梯子出口地区受限（建议切美/日/新节点）。（$brief）"
            404 -> "HTTP 404：接口地址或模型名不存在，请检查模型名。（$brief）"
            else -> "HTTP $code $brief"
        }
    }

    private fun isRetryableHttp(code: Int): Boolean =
        code == 429 || code == 500 || code == 502 || code == 503 || code == 504

    private fun sleepBeforeRetry(attempt: Int, retryAfterHeader: String?) {
        val headerMs = retryAfterHeader?.trim()?.toLongOrNull()?.times(1000L)?.coerceIn(500L, 4000L)
        val delayMs = headerMs ?: if (attempt == 0) 900L else 2200L
        runCatching { Thread.sleep(delayMs) }
    }

    private fun getJson(endpoint: String, headers: Map<String, String>): String {
        val maxAttempts = 3
        var lastError = ""
        for (attempt in 0 until maxAttempts) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 30_000
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                if (code in 200..299) return responseText
                lastError = formatHttpError(code, responseText)
                if (isRetryableHttp(code) && attempt + 1 < maxAttempts) {
                    Log.w(TAG, "GET $endpoint returned HTTP $code, retrying (${attempt + 1}/$maxAttempts)")
                    sleepBeforeRetry(attempt, conn.getHeaderField("Retry-After"))
                    continue
                }
                throw RuntimeException(lastError)
            } finally {
                conn.disconnect()
            }
        }
        throw RuntimeException(lastError.ifBlank { "网络请求失败" })
    }

    private fun postJson(endpoint: String, headers: Map<String, String>, body: String): String {
        val maxAttempts = 3
        var lastError = ""
        for (attempt in 0 until maxAttempts) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                if (code in 200..299) return responseText
                lastError = formatHttpError(code, responseText)
                if (isRetryableHttp(code) && attempt + 1 < maxAttempts) {
                    Log.w(TAG, "POST $endpoint returned HTTP $code, retrying (${attempt + 1}/$maxAttempts)")
                    sleepBeforeRetry(attempt, conn.getHeaderField("Retry-After"))
                    continue
                }
                throw RuntimeException(lastError)
            } finally {
                conn.disconnect()
            }
        }
        throw RuntimeException(lastError.ifBlank { "网络请求失败" })
    }
}
