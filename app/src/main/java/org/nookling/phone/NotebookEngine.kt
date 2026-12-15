package org.nookling.phone

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Core local-first domain engine for:
 *  - 01 她的小笔记 (3 pages: 你想做的 / 她想做的 / 一起约好的, explicit intent recognition with strict
 *    who/hedge/joke/quote filtering, progress history, manual-edit precedence, offline "画鲸鱼书签" plan)
 *  - 02 记得后续，也知道什么时候放下 (happensAt vs followUpAfter vs lastAskedAt, pre-event cheer vs post-event
 *    ask-once, rescheduling in-place, pausing, dropping, and real user outcome/feeling recall).
 *
 * Strictly NEVER triggered by ScreenEye active screen watching or incoming notifications!
 */
object NotebookEngine {

    const val PLAN_WHALE_BOOKMARK = "whale_bookmark"

    data class HerPlanSpec(
        val id: String,
        val emoji: String,
        val title: String,
        val noteText: String,
        val detail: String,
        val roomDoingText: String,
        val inviteProposal: String,
    )

    val HER_PLANS: List<HerPlanSpec> = listOf(
        HerPlanSpec(
            id = PLAN_WHALE_BOOKMARK,
            emoji = "🐋",
            title = "画鲸鱼书签",
            noteText = "我想画一张鲸鱼书签。尾巴要画得翘一点。",
            detail = "在书桌前准备起稿，画好以后还可以一起给小鲸鱼取名字~",
            roomDoingText = "在书桌前构思鲸鱼书签 🐋",
            inviteProposal = "等鲸鱼书签画好了，我们一起给小鲸鱼取名字吧",
        ),
    )

    data class TimeSpec(
        val whenLabel: String,
        val happensAtMs: Long,
        val followUpAfterMs: Long,
    )

    enum class FollowUpKind { CHEER, OUTCOME }

    data class DueNoteFollowUp(
        val note: NoteItem,
        val kind: FollowUpKind,
    )

    // ---- Offline Startable Plan ("画鲸鱼书签") ----

    fun startHerPlan(store: MemoryStore, planId: String = PLAN_WHALE_BOOKMARK): NoteItem? {
        val state = LivingPlanEngine.startPlan(store, planId.ifBlank { PLAN_WHALE_BOOKMARK })
        val def = LivingPlanEngine.defById(planId.ifBlank { PLAN_WHALE_BOOKMARK })
        if (state != null && def != null) {
            store.logEvent("her_plan", "在书桌小本子里记下了自己的计划：「${def.title}」")
            return state.noteId?.let { store.getNote(it) } ?: store.findNoteByPlanId(state.planId)
        }
        val spec = HER_PLANS.firstOrNull { it.id == planId } ?: HER_PLANS.first()
        val id = store.addNote(
            page = "her",
            text = spec.noteText,
            detail = spec.detail,
            source = "小屋计划",
            planId = spec.id,
            pendingInvite = false,
            manualEdit = false,
            createLinkedThread = false,
        )
        if (id > 0L) {
            store.logEvent("her_plan", "在书桌小本子里记下了自己的计划：「${spec.title}」")
            return store.getNote(id)
        }
        return null
    }

    /** Lets her put a gentle unilateral invitation onto 'her' page (page 3 'together' stays blank until agreed!). */
    fun proposeSharedIdea(store: MemoryStore, text: String, source: String = "小屋计划", whenLabel: String = ""): Long {
        val parsed = if (whenLabel.isNotBlank()) parseChineseTimeSpec(whenLabel) else parseChineseTimeSpec(text)
        return store.addNote(
            page = "her",
            text = text,
            detail = "等主人点头答应后，再翻到「一起约好的」那一页",
            source = source,
            pendingInvite = true,
            whenLabel = parsed?.whenLabel ?: whenLabel,
            happensAt = parsed?.happensAtMs,
            followUpAfter = parsed?.followUpAfterMs,
            createLinkedThread = false,
        )
    }

    /** Promotes a pending invitation on 'her' page to 'together' once the owner explicitly agrees. */
    fun acceptPendingInvite(store: MemoryStore, noteId: Long): NoteItem? {
        val cur = store.getNote(noteId) ?: return null
        store.updateNote(
            id = noteId,
            page = "together",
            pendingInvite = false,
            detail = "",
            historyEntry = "你们都答应啦，翻到了「一起约好的」那一页",
            historyKind = "agree",
        )
        return store.getNote(noteId)
    }

    // ---- Chinese Time Expression Parser (distinguishes happensAt vs followUpAfter; vague wishes -> null!) ----

    private val WEEKDAY_MAP = mapOf(
        '一' to Calendar.MONDAY, '1' to Calendar.MONDAY,
        '二' to Calendar.TUESDAY, '2' to Calendar.TUESDAY,
        '三' to Calendar.WEDNESDAY, '3' to Calendar.WEDNESDAY,
        '四' to Calendar.THURSDAY, '4' to Calendar.THURSDAY,
        '五' to Calendar.FRIDAY, '5' to Calendar.FRIDAY,
        '六' to Calendar.SATURDAY, '6' to Calendar.SATURDAY,
        '日' to Calendar.SUNDAY, '天' to Calendar.SUNDAY, '7' to Calendar.SUNDAY,
    )

    private val WEEKDAY_REGEX = Regex("(下下?周|下星期|下礼拜|这周|本周|周|星期|礼拜)([一二三四五六日天1-7])")

    fun parseChineseTimeSpec(text: String, nowMs: Long = System.currentTimeMillis()): TimeSpec? {
        val t = text.trim()
        if (t.isEmpty()) return null
        // Vague non-scheduled phrases MUST NOT trigger auto follow-ups!
        if (listOf("最近想", "有空", "改天", "以后", "哪天", "迟早", "抽空").any { it in t } &&
            !Regex("明天|后天|大后天|今晚|今天|周末|下周|周[一二三四五六日天]|星期[一二三四五六日天]").containsMatchIn(t)
        ) {
            return null
        }

        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        var dayLabel = ""
        var matchedDay = false

        when {
            "大后天" in t -> {
                cal.add(Calendar.DAY_OF_YEAR, 3); dayLabel = "大后天"; matchedDay = true
            }
            "后天" in t -> {
                cal.add(Calendar.DAY_OF_YEAR, 2); dayLabel = "后天"; matchedDay = true
            }
            "明天" in t || "明早" in t || "明晚" in t -> {
                cal.add(Calendar.DAY_OF_YEAR, 1); dayLabel = "明天"; matchedDay = true
            }
            "今晚" in t || "今天晚上" in t || "今天下午" in t || "今天上午" in t -> {
                dayLabel = "今天"; matchedDay = true
            }
            else -> {
                val wm = WEEKDAY_REGEX.find(t)
                if (wm != null) {
                    val prefix = wm.groupValues[1]
                    val dayChar = wm.groupValues[2].first()
                    val targetDow = WEEKDAY_MAP[dayChar]
                    if (targetDow != null) {
                        val curDow = cal.get(Calendar.DAY_OF_WEEK)
                        var diff = (targetDow - curDow + 7) % 7
                        if ("下" in prefix) {
                            if (diff <= 0) diff += 7
                            // "下周X" when today is earlier in the week still means next calendar week
                            val daysLeftInThisWeek = ((Calendar.SUNDAY - curDow + 7) % 7)
                            if (diff <= daysLeftInThisWeek) diff += 7
                        } else if (diff == 0) {
                            diff = 7 // e.g., on Friday saying "改到周五" means next Friday
                        }
                        cal.add(Calendar.DAY_OF_YEAR, diff)
                        dayLabel = wm.value
                        matchedDay = true
                    }
                } else if ("下周" in t || "下星期" in t) {
                    cal.add(Calendar.DAY_OF_YEAR, 7)
                    dayLabel = "下周"
                    matchedDay = true
                } else if ("周末" in t) {
                    val curDow = cal.get(Calendar.DAY_OF_WEEK)
                    val diffToSat = (Calendar.SATURDAY - curDow + 7) % 7
                    cal.add(Calendar.DAY_OF_YEAR, if (diffToSat == 0) 0 else diffToSat)
                    dayLabel = "周末"
                    matchedDay = true
                }
            }
        }

        if (!matchedDay) return null

        var partLabel = ""
        val (hour, afterHours) = when {
            "明早" in t || "早上" in t || "上午" in t || "清晨" in t -> {
                partLabel = "上午"; 10 to 3
            }
            "中午" in t -> {
                partLabel = "中午"; 12 to 3
            }
            "下午" in t -> {
                partLabel = "下午"; 15 to 4
            }
            "傍晚" in t -> {
                partLabel = "傍晚"; 18 to 3
            }
            "明晚" in t || "今晚" in t || "晚上" in t || "夜里" in t -> {
                partLabel = "晚上"; 20 to 3
            }
            else -> {
                // Day-only mention (e.g. "周末" / "周五"): treat event day as afternoon, check in gently next morning / evening
                16 to 4
            }
        }

        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val happensAt = cal.timeInMillis
        val followUpAfter = happensAt + afterHours * 3600_000L
        val label = if (partLabel.isNotEmpty() && partLabel !in dayLabel) "$dayLabel$partLabel" else dayLabel
        return TimeSpec(label, happensAt, followUpAfter)
    }

    // ---- Natural-Language Chat Analyzer (User & Assistant Turns) ----

    private val QUOTE_OR_JOKE_HINTS = listOf(
        "开玩笑", "逗你玩", "骗你的", "才怪", "说笑", "哈哈哈哈",
        "他说", "她说", "朋友说", "同事说", "网上说", "听别人说", "别人说", "刷到有人说",
    )
    private val HEDGE_HINTS = listOf(
        "也许吧", "可能吧", "说不定", "看情况", "到时候再说", "改天再说", "随便吧", "不一定", "随口一说", "算了",
    )
    private val AGREE_WORDS = listOf(
        "好呀", "好啊", "好的", "可以呀", "可以啊", "行呀", "行啊", "答应", "一言为定", "说定了", "没问题", "赞同", "好主意", "就这么定了", "一起取", "一起吧",
    )
    private val PAUSE_WORDS = listOf(
        "先不聊这个", "先别提这个", "暂放", "先放一放", "先不谈这个", "以后再聊这个", "先搁着",
    )
    private val DROP_WORDS = listOf(
        "后来没去", "没去了", "不去了", "取消了", "算了不做", "黄了", "放弃了", "鸽了", "不打算去了",
    )
    private val DONE_WORDS = listOf(
        "已经做完", "做完了", "搞定了", "完成了", "演示过了", "演完了", "讲完了", "考完了", "面完了",
        "读完了", "看完了", "写完了", "去过了", "画好了", "交完了", "通过了", "结束了", "办完了", "成功了",
    )
    private val RESCHEDULE_WORDS = listOf(
        "改到", "推迟到", "推到", "延到", "挪到", "换到", "延后到", "改成",
    )
    private val FEELING_HINTS = listOf(
        "很开心", "超开心", "开心", "顺利", "挺顺利", "轻松", "松了口气", "舒坦", "满意", "骄傲", "有成就感",
        "紧张", "有点累", "累坏了", "一般般", "有点遗憾", "难过", "委屈", "好激动", "激动", "释然",
    )

    private fun isQuotedOrJoke(text: String): Boolean =
        QUOTE_OR_JOKE_HINTS.any { it in text } || (text.startsWith("「") && text.endsWith("」")) || (text.startsWith("“") && text.endsWith("”"))

    private fun isHedged(text: String): Boolean =
        HEDGE_HINTS.any { it in text }

    /**
     * Analyzes a user chat message across ALL 3 chat surfaces (room / floating chat / quick reply)
     * to capture explicit wishes, accept pending invitations, or handle rescheduling / pausing / completion / outcomes.
     * Returns a short local status note (for logging/UI refresh) or "" if no notebook change occurred.
     */
    fun processUserMessage(
        store: MemoryStore,
        rawText: String,
        source: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val t = rawText.trim()
        if (t.length < 2 || t.length > 260) return ""
        if (isQuotedOrJoke(t)) return ""

        // 1. Check if user is accepting a pending invitation she proposed on 'her' page!
        val pendingInvite = store.findPendingInviteNote()
        if (pendingInvite != null && !isHedged(t) &&
            (AGREE_WORDS.any { it in t } || (t.length <= 8 && t in setOf("好", "嗯", "行", "可以", "同意")))
        ) {
            acceptPendingInvite(store, pendingInvite.id)
            return "已将约定翻入「一起约好的」"
        }

        // 2. Pause ("先不聊这个" / "先放一放")
        if (PAUSE_WORDS.any { it in t }) {
            val target = findTargetNoteForUpdate(store, t)
            if (target != null) {
                store.updateNote(
                    id = target.id,
                    status = "paused",
                    historyEntry = "主人说「${t.take(24)}」，先暂放等你再提",
                    historyKind = "pause",
                    nowMs = nowMs,
                )
                return "已暂放「${target.text.take(12)}」"
            }
            return ""
        }

        // 3. Dropped / Cancelled ("后来没去了" / "取消了")
        if (DROP_WORDS.any { it in t }) {
            val target = findTargetNoteForUpdate(store, t)
            if (target != null) {
                store.updateNote(
                    id = target.id,
                    status = "dropped",
                    outcome = t.take(120),
                    historyEntry = "主人说「${t.take(30)}」，不再追问啦",
                    historyKind = "drop",
                    nowMs = nowMs,
                )
                return "已放下「${target.text.take(12)}」"
            }
            return ""
        }

        // 4. Reschedule ("改到周五" / "改到下周" / "推迟到后天") -> reuse SAME note in place!
        if (RESCHEDULE_WORDS.any { it in t }) {
            val newTime = parseChineseTimeSpec(t, nowMs)
            val target = findTargetNoteForUpdate(store, t, preferScheduled = true)
            if (target != null) {
                if (newTime != null) {
                    val oldWhen = target.whenLabel.ifBlank { "原定时间" }
                    store.updateNote(
                        id = target.id,
                        status = "active",
                        whenLabel = newTime.whenLabel,
                        happensAt = newTime.happensAtMs,
                        followUpAfter = newTime.followUpAfterMs,
                        resetAskState = true,
                        historyEntry = "改期：从「$oldWhen」改到「${newTime.whenLabel}」",
                        historyKind = "reschedule",
                        nowMs = nowMs,
                    )
                    return "已改期到${newTime.whenLabel}"
                } else {
                    store.updateNote(
                        id = target.id,
                        clearSchedule = true,
                        resetAskState = true,
                        historyEntry = "时间先待定（${t.take(24)}）",
                        historyKind = "reschedule",
                        nowMs = nowMs,
                    )
                    return "已清空原时间"
                }
            }
        }

        // 5. Completed with real user-stated outcome & feeling ("已经做完了" / "演示过了，挺顺利")
        if (DONE_WORDS.any { it in t }) {
            val target = findTargetNoteForUpdate(store, t)
            if (target != null) {
                val felt = FEELING_HINTS.firstOrNull { it in t } ?: ""
                store.updateNote(
                    id = target.id,
                    status = "done",
                    outcome = t.take(160),
                    feeling = felt,
                    historyEntry = "完成啦：${t.take(40)}",
                    historyKind = "done",
                    nowMs = nowMs,
                )
                KeepsakeStore.syncRealMilestones(store, "她")
                return "已记下完成结果"
            }
            return ""
        }

        // 6. Explicit new wish / upcoming plan — reject tentative hedges ("也许吧" / "可能吧")
        if (isHedged(t)) return ""

        // 6a. Mutual "一起" commitment explicitly stated by owner (not tentative, not a question to someone else)
        val explicitTogether = Regex("(我们|咱俩|咱们|跟我|陪我).{0,8}一起.{2,40}|约好了.{2,40}").containsMatchIn(t) &&
            !t.endsWith("吗") && !t.endsWith("吗？") && !t.endsWith("?") && !t.endsWith("？")
        if (explicitTogether) {
            val timeSpec = parseChineseTimeSpec(t, nowMs)
            val clean = rewriteForNotebook(t, isUser = true)
            store.addNote(
                page = "together",
                text = clean,
                source = source,
                whenLabel = timeSpec?.whenLabel ?: "",
                happensAt = timeSpec?.happensAtMs,
                followUpAfter = timeSpec?.followUpAfterMs,
                createLinkedThread = timeSpec != null,
                nowMs = nowMs,
            )
            return "记到「一起约好的」啦"
        }

        // 6b. Explicit user wish or dated personal event ("我想周末读完这本书" / "明天下午演示" / "打算下周去...")
        val timeSpec = parseChineseTimeSpec(t, nowMs)
        val hasExplicitWishVerb = Regex("(我想|我打算|我准备|我计划|我要去|我要把|我要|周末想|明天要|明天下午|明天上午|明天晚上|后天要|周五要|下周要)").containsMatchIn(t)
        val isQuestion = t.endsWith("吗") || t.endsWith("吗？") || t.endsWith("?") || t.endsWith("？") || t.startsWith("你")
        if (!isQuestion && (hasExplicitWishVerb || (timeSpec != null && t.length in 5..60 && Regex("演示|汇报|考试|面试|开会|答辩|看病|体检|出差|交稿|读书|看书|跑步|健身|画|买|做|去|约|写").containsMatchIn(t)))) {
            val clean = rewriteForNotebook(t, isUser = true)
            store.addNote(
                page = "user",
                text = clean,
                source = source,
                whenLabel = timeSpec?.whenLabel ?: "",
                happensAt = timeSpec?.happensAtMs,
                followUpAfter = timeSpec?.followUpAfterMs,
                createLinkedThread = timeSpec != null,
                nowMs = nowMs,
            )
            return "记到「你想做的」啦"
        }
        return ""
    }

    /**
     * Analyzes her own reply across chat surfaces:
     * - "我想画张书签" / "我打算…" -> saved onto 'her' page (她想做的)
     * - Unilateral invitation ("要不要一起给小鲸鱼取名字" / "周六一起…好不好") -> saved onto 'her' page with
     *   pendingInvite=true so 'together' stays BLANK until the owner explicitly agrees!
     */
    fun processAssistantReply(
        store: MemoryStore,
        rawReply: String,
        source: String,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val t = rawReply.trim()
        if (t.length < 4 || t.length > 280) return ""
        if (isQuotedOrJoke(t) || isHedged(t)) return ""

        val sentences = t.split(Regex("[\\n。！？!?]+")).map { it.trim() }.filter { it.length >= 4 }
        for (s in sentences) {
            if (isQuotedOrJoke(s) || isHedged(s)) continue
            // Unilateral proposal to do something together -> stays on 'her' page with pendingInvite = true!
            val isProposal = Regex("(要不要|我们|咱俩|咱们|等.+之后)?.{0,6}一起.{2,30}").containsMatchIn(s) &&
                Regex("要不要|好不好|怎么样|行不行|吧$|吗$|取名|起名|一起画|一起看|一起玩|一起写").containsMatchIn(s)
            if (isProposal) {
                val timeSpec = parseChineseTimeSpec(s, nowMs)
                val clean = s.trim('，', ',', '、', ' ').take(90)
                store.addNote(
                    page = "her",
                    text = clean,
                    detail = "她先记在了自己这页，等你答应后再翻到「一起约好的」",
                    source = source,
                    pendingInvite = true,
                    whenLabel = timeSpec?.whenLabel ?: "",
                    happensAt = timeSpec?.happensAtMs,
                    followUpAfter = timeSpec?.followUpAfterMs,
                    createLinkedThread = false,
                    nowMs = nowMs,
                )
                return "她把提议先记在了自己那页"
            }

            // Her own personal wish / plan ("我想画张书签" / "我打算整理书架")
            val isHerWish = Regex("^(我想|我打算|我准备|我要自己|我决定|我想试着).{2,42}").containsMatchIn(s)
            if (isHerWish) {
                val planId = if ("鲸鱼" in s && "书签" in s) PLAN_WHALE_BOOKMARK else ""
                val clean = s.trim('，', ',', '、', ' ').take(90)
                store.addNote(
                    page = "her",
                    text = clean,
                    source = source,
                    planId = planId,
                    pendingInvite = false,
                    createLinkedThread = false,
                    nowMs = nowMs,
                )
                return "记到「她想做的」啦"
            }
        }
        return ""
    }

    private fun rewriteForNotebook(raw: String, isUser: Boolean): String {
        val s = raw.trim().trimEnd('。', '！', '!', '～', '~')
        if (!isUser) return s.take(120)
        // Gently shift first-person "我" -> "你" so the notebook reads warmly in her voice!
        val shifted = when {
            s.startsWith("我想") -> "你想" + s.removePrefix("我想")
            s.startsWith("我打算") -> "你打算" + s.removePrefix("我打算")
            s.startsWith("我准备") -> "你准备" + s.removePrefix("我准备")
            s.startsWith("我计划") -> "你计划" + s.removePrefix("我计划")
            s.startsWith("我要") -> "你要" + s.removePrefix("我要")
            s.startsWith("我明天") -> "你明天" + s.removePrefix("我明天")
            s.startsWith("我后天") -> "你后天" + s.removePrefix("我后天")
            s.startsWith("我下周") -> "你下周" + s.removePrefix("我下周")
            s.startsWith("我周") -> "你周" + s.removePrefix("我周")
            s.startsWith("明天") || s.startsWith("后天") || s.startsWith("周") || s.startsWith("下周") -> "你$s"
            else -> s
        }
        return shifted.take(120)
    }

    private fun findTargetNoteForUpdate(
        store: MemoryStore,
        text: String,
        preferScheduled: Boolean = false,
    ): NoteItem? {
        // 1. Try semantic overlap with any active/paused note
        store.findSimilarActiveNote(text)?.let { return it }
        // 2. Fallback: most recent active scheduled note (for brief replies like "改到周五" / "先不聊这个" / "演示过了")
        val actives = store.listNotes(status = "active", limit = 20)
        if (preferScheduled) {
            actives.firstOrNull { it.happensAt != null || it.followUpAfter != null }?.let { return it }
        }
        // Prefer a recently asked note or the newest user/together active note
        return actives.firstOrNull { it.lastAskedAt != null || it.cheerAskedAt != null }
            ?: actives.firstOrNull { it.page == "user" || it.page == "together" }
            ?: actives.firstOrNull()
    }

    // ---- Two-Phase Smart Follow-Up Scheduler (02: Cheer before event, Ask ONCE after event!) ----

    /**
     * Selects at most ONE due note follow-up:
     *  - Phase 1 (CHEER): same day BEFORE happensAt (within 8h..30m prior), never asks outcome early!
     *  - Phase 2 (OUTCOME): AFTER followUpAfter, ONLY when askCount == 0 (never repeats if unanswered!).
     *  - Undated notes (happensAt == null && followUpAfter == null) NEVER trigger auto follow-up!
     *  - Paused / done / dropped notes NEVER trigger auto follow-up!
     */
    fun nextDueFollowUp(store: MemoryStore, nowMs: Long = System.currentTimeMillis()): DueNoteFollowUp? {
        val actives = store.listNotes(status = "active", limit = 40)
        // Prefer post-event gentle outcome check-ins that have never been asked
        for (n in actives) {
            if (n.pendingInvite) continue
            val after = n.followUpAfter ?: continue
            if (nowMs >= after && n.askCount == 0 && n.lastAskedAt == null) {
                return DueNoteFollowUp(n, FollowUpKind.OUTCOME)
            }
        }
        // Otherwise check pre-event same-day cheer window (e.g. Tuesday morning for Tuesday afternoon demo!)
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
        for (n in actives) {
            if (n.pendingInvite) continue
            val hap = n.happensAt ?: continue
            if (n.cheerAskedAt != null || n.askCount > 0) continue
            val diff = hap - nowMs
            if (diff in (30 * 60_000L)..(9 * 3600_000L)) {
                val hapCal = Calendar.getInstance().apply { timeInMillis = hap }
                val sameDay = nowCal.get(Calendar.YEAR) == hapCal.get(Calendar.YEAR) &&
                    nowCal.get(Calendar.DAY_OF_YEAR) == hapCal.get(Calendar.DAY_OF_YEAR)
                if (sameDay) {
                    return DueNoteFollowUp(n, FollowUpKind.CHEER)
                }
            }
        }
        return null
    }

    // ---- Prompt Context Injection (01 + 02 bullet 4: real outcomes, NEVER fabricate!) ----

    fun buildPromptSection(store: MemoryStore, focusText: String): String {
        val activeNotes = store.listNotes(status = "active", limit = 10)
        val pausedNotes = store.listNotes(status = "paused", limit = 4)
        val completedOutcomes = store.recentCompletedNoteOutcomes(limit = 6)
        if (activeNotes.isEmpty() && pausedNotes.isEmpty() && completedOutcomes.isEmpty()) return ""

        val dayFmt = SimpleDateFormat("M月d日", Locale.CHINA)
        return buildString {
            append("\n你小本子里最近惦记的事（仅你和主人知道的私密笔记）：\n")
            for (n in activeNotes.take(7)) {
                val pageZh = when (n.page) {
                    "her" -> if (n.pendingInvite) "你提议、等主人点头" else "你想做的"
                    "together" -> "一起约好的"
                    else -> "主人想做的"
                }
                append("- [$pageZh] ").append(n.text)
                if (n.whenLabel.isNotBlank()) append("（时间：").append(n.whenLabel).append("）")
                if (n.askCount > 0) append("（已问过一次未回复，绝不再主动追问）")
                append("\n")
            }
            if (pausedNotes.isNotEmpty()) {
                append("暂放的话题（等主人自己再提，不要主动翻出来问）：")
                append(pausedNotes.joinToString("；") { it.text.take(24) }).append("\n")
            }
            if (completedOutcomes.isNotEmpty()) {
                append("之前亲口告诉过你的真实结果与感受（聊到类似事情或紧张时可自然提起鼓励，绝不能编造没说过的结果，也别把旧问题再问一遍）：\n")
                for (c in completedOutcomes) {
                    append("- [").append(dayFmt.format(Date(c.updatedAt))).append("] ")
                    append(c.text).append(" → 真实结果：").append(c.outcome.ifBlank { "已完成" })
                    if (c.feeling.isNotBlank()) append("（当时感受：").append(c.feeling).append("）")
                    append("\n")
                }
            }
        }
    }

    /** Packs full notebook state as JSON for shared Room desk & Memory book web UIs. */
    fun exportNotebookStateJson(store: MemoryStore, herName: String): JSONObject {
        val living = LivingPlanEngine.exportStateJson(store)
        val all = store.listNotes(limit = 160)
        val notesArr = JSONArray()
        for (n in all) notesArr.put(n.toJson())

        val plansArr = JSONArray()
        for (p in HER_PLANS) {
            val existing = store.findNoteByPlanId(p.id)
            plansArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("emoji", p.emoji)
                    put("title", p.title)
                    put("noteText", p.noteText)
                    put("detail", p.detail)
                    put("inviteProposal", p.inviteProposal)
                    put("started", existing != null && existing.status == "active")
                    put("done", existing != null && existing.status == "done")
                    put("noteId", existing?.id ?: -1L)
                },
            )
        }
        return JSONObject().apply {
            put("herName", herName)
            put("notes", notesArr)
            put("plans", plansArr)
            put("livingPlans", living.optJSONArray("plans") ?: JSONArray())
            put("shares", living.optJSONArray("shares") ?: JSONArray())
            put("counts", JSONObject().apply {
                put("user", all.count { it.page == "user" && it.status == "active" })
                put("her", all.count { it.page == "her" && it.status == "active" })
                put("together", all.count { it.page == "together" && it.status == "active" })
            })
        }
    }
}
