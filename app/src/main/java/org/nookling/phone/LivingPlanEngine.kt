package org.nookling.phone

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modules 06 & 07 · Cross-Day Autonomous Plans ("她自己的跨天计划") & Sharing Choices ("她来找你分享，也请你拿主意").
 *
 * Design guarantees:
 *  - Advances strictly via local wall-clock time when the app opens or ticks — zero background LLM, zero daily check-ins,
 *    zero guilt/backlog messages ("你怎么才来"), and flowers/plans NEVER wither or fail if the user is away for weeks.
 *  - Advances ONLY the parts she can do on her own (e.g., whale bookmark progresses 起稿 -> 上色 -> 画完 and pauses peacefully
 *    waiting for the user to name it together; meanwhile she can start another solo plan like 窗台养花!).
 *  - Every color/accessory/decor decision is real, reflected across 3D room/avatar/notebook/keepsake, AND reversible anytime!
 *  - Unanswered room-decor choices NEVER touch the user's room; unanswered personal craft choices let her finish gracefully.
 *  - Stored privately in MemoryStore meta — NEVER exported into VisitManager Visit Cards or Return Notes!
 */
data class PlanStageSpec(
    val title: String,
    val noteSummary: String,
    val deskAction: String, // "desk_draw" | "water_flower" | "read_book" | "dance_practice" | "knit_scarf" | "wrap_gift"
)

data class LivingPlanDef(
    val id: String,
    val emoji: String,
    val title: String,
    val defaultNote: String,
    val stages: List<PlanStageSpec>,
    val waitForUserAtStage: Int? = null, // stage where she pauses for user collaboration (e.g. naming bookmark)
    val supportsColor: Boolean = false,
    val defaultColor: String = "",
    val stageIntervalHours: Int = 14,
)

data class LivingPlanState(
    val planId: String,
    val stage: Int,
    val startedAt: Long,
    val stageUpdatedAt: Long,
    val color: String = "", // "sky_blue" | "star_purple" | "warm_coral" | "cream" | "caramel" | "mist_blue"
    val customName: String = "",
    val noteId: Long? = null,
    val finishedShownOnScreen: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("planId", planId)
        put("stage", stage)
        put("startedAt", startedAt)
        put("stageUpdatedAt", stageUpdatedAt)
        put("color", color)
        put("customName", customName)
        if (noteId != null) put("noteId", noteId)
        put("finishedShownOnScreen", finishedShownOnScreen)
    }
}

data class ShareOption(
    val id: String,
    val label: String,
    val swatch: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("swatch", swatch)
    }
}

data class PendingShare(
    val id: String,
    val kind: String, // "bookmark_color" | "try_hairpiece" | "room_decor_choice" | "bookmark_ready_show"
    val title: String,
    val prompt: String,
    val options: List<ShareOption>,
    val createdAt: Long,
    val shownOnScreenAt: Long = 0L,
    val answeredOption: String = "",
    val answeredAt: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("title", title)
        put("prompt", prompt)
        put("options", JSONArray().apply { options.forEach { put(it.toJson()) } })
        put("createdAt", createdAt)
        put("shownOnScreenAt", shownOnScreenAt)
        put("answeredOption", answeredOption)
        put("answeredAt", answeredAt)
    }
}

object LivingPlanEngine {

    private const val META_PLANS = "living_plans_json"
    private const val META_SHARES = "pending_shares_json"

    const val PLAN_WHALE_BOOKMARK = "whale_bookmark"
    const val PLAN_GROW_FLOWER = "grow_flower"
    const val PLAN_READ_NOVEL = "read_novel"
    const val PLAN_PRACTICE_DANCE = "practice_dance"
    const val PLAN_KNIT_SCARF = "knit_scarf"
    const val PLAN_PREP_GIFT = "prep_gift"

    val COLOR_LABELS = mapOf(
        "sky_blue" to "浅蓝色",
        "star_purple" to "星空紫",
        "warm_coral" to "暖珊瑚",
        "cream" to "奶油白",
        "caramel" to "暖焦糖",
        "mist_blue" to "雾霾蓝",
    )

    val COLOR_HEX = mapOf(
        "sky_blue" to "#76B8EC",
        "star_purple" to "#9B7FE8",
        "warm_coral" to "#EB8C72",
        "cream" to "#F4E7D2",
        "caramel" to "#C97E48",
        "mist_blue" to "#7EA6C9",
    )

    val PLAN_DEFS: List<LivingPlanDef> = listOf(
        LivingPlanDef(
            id = PLAN_WHALE_BOOKMARK,
            emoji = "🐋",
            title = "画鲸鱼书签",
            defaultNote = "我想画一张鲸鱼书签。尾巴要画得翘一点。",
            stages = listOf(
                PlanStageSpec("起稿", "在书桌前用铅笔轻轻勾出小鲸鱼翘起来的尾巴轮廓", "desk_draw"),
                PlanStageSpec("上色", "正仔细给小鲸鱼书签铺水彩颜色，边缘留了一圈白边", "desk_draw"),
                PlanStageSpec("画完啦", "小鲸鱼书签画完晾干啦！还留着空白等你一起取名字", "desk_draw"),
                PlanStageSpec("已取名收进纪念品", "我们一起给小鲸鱼取了名字，好好珍藏在小屋里啦", "desk_draw"),
            ),
            waitForUserAtStage = 2,
            supportsColor = true,
            defaultColor = "sky_blue",
            stageIntervalHours = 12,
        ),
        LivingPlanDef(
            id = PLAN_GROW_FLOWER,
            emoji = "🌷",
            title = "窗台养花",
            defaultNote = "我想在窗台小花盆里养一株小花，每天晒晒太阳。",
            stages = listOf(
                PlanStageSpec("播下花种", "在窗台小陶盆里埋下了花种，浇了一点清水", "water_flower"),
                PlanStageSpec("冒出嫩芽", "土里钻出两片嫩绿的小芽啦，晒着太阳摇摇晃晃", "water_flower"),
                PlanStageSpec("含苞待放", "长出圆滚滚的小花苞了，颜色透着暖暖的粉橘", "water_flower"),
                PlanStageSpec("开出小花啦", "窗台的小花盛开啦！不管多久回来它都会一直好好开着", "water_flower"),
            ),
            stageIntervalHours = 16,
        ),
        LivingPlanDef(
            id = PLAN_READ_NOVEL,
            emoji = "📚",
            title = "读完枕边书",
            defaultNote = "我想慢慢读完书架上那本暖洋洋的枕边小说。",
            stages = listOf(
                PlanStageSpec("翻开序章", "泡了杯热茶翻开前几章，开篇氛围挺舒服的", "read_book"),
                PlanStageSpec("读到中段", "读到精彩处折了个书角，还偷偷写了两句眉批", "read_book"),
                PlanStageSpec("读完写感言", "把整本书读完啦，合上书心里暖烘烘的", "read_book"),
            ),
            stageIntervalHours = 15,
        ),
        LivingPlanDef(
            id = PLAN_PRACTICE_DANCE,
            emoji = "💃",
            title = "练一支小舞",
            defaultNote = "我想偷偷练熟一支轻快的小舞，练好了跳给你看。",
            stages = listOf(
                PlanStageSpec("记舞步", "正跟着节奏比划前几个转圈动作，有点小同手同脚", "dance_practice"),
                PlanStageSpec("踩节拍练习", "已经能连贯转完半支舞啦，裙摆飞起来很好看", "dance_practice"),
                PlanStageSpec("练熟啦", "整支小舞练熟啦！随时点我都可以跳给你看✨", "dance_practice"),
            ),
            stageIntervalHours = 15,
        ),
        LivingPlanDef(
            id = PLAN_KNIT_SCARF,
            emoji = "🧣",
            title = "织一条暖围巾",
            defaultNote = "我想织一条软乎乎的小围巾，织好就戴在脖子上。",
            stages = listOf(
                PlanStageSpec("挑毛线起针", "选了软软的毛线团，刚起好第一排针脚", "knit_scarf"),
                PlanStageSpec("织到一半", "已经织出半条暖呼呼的条纹围巾啦", "knit_scarf"),
                PlanStageSpec("织好戴上啦", "围巾织好啦！软软的围在脖子上特别暖和", "knit_scarf"),
            ),
            supportsColor = true,
            defaultColor = "cream",
            stageIntervalHours = 16,
        ),
        LivingPlanDef(
            id = PLAN_PREP_GIFT,
            emoji = "🎁",
            title = "准备小礼物",
            defaultNote = "我想悄悄折一个小礼盒，放点小心意摆在书桌上。",
            stages = listOf(
                PlanStageSpec("挑包装纸", "正认真挑米白色的包装纸和小丝带", "wrap_gift"),
                PlanStageSpec("系蝴蝶结", "礼盒折好啦，正在认真把丝带系成对称蝴蝶结", "wrap_gift"),
                PlanStageSpec("摆在书桌上啦", "小礼物准备妥当摆在书桌边啦，随时可以拆开看看", "wrap_gift"),
            ),
            stageIntervalHours = 14,
        ),
    )

    fun defById(planId: String): LivingPlanDef? = PLAN_DEFS.firstOrNull { it.id == planId }

    fun colorName(colorId: String): String = COLOR_LABELS[colorId] ?: "浅蓝色"

    fun colorHex(colorId: String): String = COLOR_HEX[colorId] ?: "#76B8EC"

    // ---- Load & Save ----

    fun loadPlans(store: MemoryStore): MutableList<LivingPlanState> {
        val raw = store.getMeta(META_PLANS, "")
        val out = mutableListOf<LivingPlanState>()
        if (raw.isBlank()) return out
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pid = o.optString("planId")
                if (pid.isBlank()) continue
                out.add(
                    LivingPlanState(
                        planId = pid,
                        stage = o.optInt("stage", 0),
                        startedAt = o.optLong("startedAt", System.currentTimeMillis()),
                        stageUpdatedAt = o.optLong("stageUpdatedAt", System.currentTimeMillis()),
                        color = o.optString("color", ""),
                        customName = o.optString("customName", ""),
                        noteId = if (o.has("noteId") && !o.isNull("noteId")) o.optLong("noteId") else null,
                        finishedShownOnScreen = o.optBoolean("finishedShownOnScreen", false),
                    ),
                )
            }
        }
        return out
    }

    private fun savePlans(store: MemoryStore, list: List<LivingPlanState>) {
        val arr = JSONArray()
        for (p in list) arr.put(p.toJson())
        store.setMeta(META_PLANS, arr.toString())
    }

    fun loadShares(store: MemoryStore): MutableList<PendingShare> {
        val raw = store.getMeta(META_SHARES, "")
        val out = mutableListOf<PendingShare>()
        if (raw.isBlank()) return out
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val optsArr = o.optJSONArray("options") ?: JSONArray()
                val opts = mutableListOf<ShareOption>()
                for (j in 0 until optsArr.length()) {
                    val oo = optsArr.optJSONObject(j) ?: continue
                    opts.add(ShareOption(oo.optString("id"), oo.optString("label"), oo.optString("swatch")))
                }
                out.add(
                    PendingShare(
                        id = o.optString("id"),
                        kind = o.optString("kind"),
                        title = o.optString("title"),
                        prompt = o.optString("prompt"),
                        options = opts,
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        shownOnScreenAt = o.optLong("shownOnScreenAt", 0L),
                        answeredOption = o.optString("answeredOption", ""),
                        answeredAt = o.optLong("answeredAt", 0L),
                    ),
                )
            }
        }
        return out
    }

    private fun saveShares(store: MemoryStore, list: List<PendingShare>) {
        val arr = JSONArray()
        for (s in list.take(12)) arr.put(s.toJson())
        store.setMeta(META_SHARES, arr.toString())
    }

    // ---- Plan Lifecycle & Wall-Clock Auto Progression (06) ----

    /** Ensures at least her signature whale bookmark plan exists if user already started it in notebook, and advances by local clock. */
    fun syncAndAdvanceByClock(store: MemoryStore, nowMs: Long = System.currentTimeMillis()): List<LivingPlanState> {
        val plans = loadPlans(store)

        // Bridge any whale_bookmark note created earlier via NotebookEngine into LivingPlanEngine!
        val existingBmNote = store.findNoteByPlanId(PLAN_WHALE_BOOKMARK)
        if (existingBmNote != null && plans.none { it.planId == PLAN_WHALE_BOOKMARK }) {
            plans.add(
                LivingPlanState(
                    planId = PLAN_WHALE_BOOKMARK,
                    stage = 0,
                    startedAt = existingBmNote.createdAt,
                    stageUpdatedAt = existingBmNote.createdAt,
                    color = "sky_blue",
                    noteId = existingBmNote.id,
                ),
            )
        }

        var changed = false
        for (i in plans.indices) {
            val st = plans[i]
            val def = defById(st.planId) ?: continue
            val maxAutoStage = def.waitForUserAtStage ?: (def.stages.size - 1)
            if (st.stage < maxAutoStage) {
                val intervalMs = def.stageIntervalHours * 3600_000L
                val elapsed = (nowMs - st.stageUpdatedAt).coerceAtLeast(0L)
                val steps = (elapsed / intervalMs).toInt()
                if (steps > 0) {
                    val nextStage = (st.stage + steps).coerceAtMost(maxAutoStage)
                    val updated = st.copy(stage = nextStage, stageUpdatedAt = nowMs)
                    plans[i] = updated
                    syncPlanToNote(store, updated, def)
                    changed = true
                }
            }
        }

        // If whale bookmark is finished and waiting peacefully for user naming, she can start a second solo hobby (e.g. grow_flower) in parallel!
        val bm = plans.firstOrNull { it.planId == PLAN_WHALE_BOOKMARK }
        if (bm != null && bm.stage >= 2 && plans.none { it.planId == PLAN_GROW_FLOWER }) {
            if (nowMs - bm.stageUpdatedAt >= 6 * 3600_000L) {
                val flDef = defById(PLAN_GROW_FLOWER)!!
                val fl = LivingPlanState(
                    planId = PLAN_GROW_FLOWER,
                    stage = 0,
                    startedAt = nowMs,
                    stageUpdatedAt = nowMs,
                )
                val nid = syncPlanToNote(store, fl, flDef)
                plans.add(fl.copy(noteId = nid))
                changed = true
            }
        }

        if (changed) savePlans(store, plans)
        ensureContextualShares(store, plans, nowMs)
        return plans
    }

    /** Manually starts (or nudges into next solo stage for demo/preview if already started) one of the 6 plans. */
    fun startPlan(store: MemoryStore, planId: String, nowMs: Long = System.currentTimeMillis()): LivingPlanState? {
        val def = defById(planId) ?: return null
        val plans = loadPlans(store)
        val existingIdx = plans.indexOfFirst { it.planId == planId }
        if (existingIdx >= 0) {
            syncPlanToNote(store, plans[existingIdx], def)
            return plans[existingIdx]
        }
        val state = LivingPlanState(
            planId = planId,
            stage = 0,
            startedAt = nowMs,
            stageUpdatedAt = nowMs,
            color = def.defaultColor,
        )
        val noteId = syncPlanToNote(store, state, def)
        val saved = state.copy(noteId = noteId)
        plans.add(0, saved)
        savePlans(store, plans)
        ensureContextualShares(store, plans, nowMs)
        return saved
    }

    /** Advances a single plan by 1 solo stage (never crosses waitForUserAtStage — respects user choice!). */
    fun advancePlanOneSoloStep(store: MemoryStore, planId: String, nowMs: Long = System.currentTimeMillis()): LivingPlanState? {
        val def = defById(planId) ?: return null
        val plans = loadPlans(store)
        val idx = plans.indexOfFirst { it.planId == planId }
        if (idx < 0) return startPlan(store, planId, nowMs)
        val cur = plans[idx]
        val maxAuto = def.waitForUserAtStage ?: (def.stages.size - 1)
        if (cur.stage >= maxAuto) return cur
        val next = cur.copy(stage = cur.stage + 1, stageUpdatedAt = nowMs)
        val nid = syncPlanToNote(store, next, def)
        val finalState = next.copy(noteId = nid)
        plans[idx] = finalState
        savePlans(store, plans)
        ensureContextualShares(store, plans, nowMs)
        return finalState
    }

    /** Changes color for whale_bookmark or knit_scarf — updates 3D prop, notebook text, and keepsake consistently! */
    fun setPlanColor(store: MemoryStore, planId: String, colorId: String): Boolean {
        if (colorId !in COLOR_LABELS) return false
        val def = defById(planId) ?: return false
        val plans = loadPlans(store)
        var idx = plans.indexOfFirst { it.planId == planId }
        if (idx < 0) {
            startPlan(store, planId)
            plans.clear()
            plans.addAll(loadPlans(store))
            idx = plans.indexOfFirst { it.planId == planId }
            if (idx < 0) return false
        }
        val cur = plans[idx]
        val next = cur.copy(color = colorId, stageUpdatedAt = System.currentTimeMillis())
        val nid = syncPlanToNote(store, next, def)
        plans[idx] = next.copy(noteId = nid)
        savePlans(store, plans)

        // Also update the named_bookmark keepsake color if it has already been minted!
        if (planId == PLAN_WHALE_BOOKMARK) {
            KeepsakeStore.updateBookmarkColor(store, colorId)
        }
        return true
    }

    /** User names the finished whale bookmark together -> completes stage 3 & mints keepsake #1! */
    fun nameWhaleBookmark(store: MemoryStore, rawName: String): KeepsakeItem? {
        val clean = rawName.trim().take(18)
        if (clean.isEmpty()) return null
        val def = defById(PLAN_WHALE_BOOKMARK)!!
        val plans = loadPlans(store)
        var idx = plans.indexOfFirst { it.planId == PLAN_WHALE_BOOKMARK }
        if (idx < 0) {
            startPlan(store, PLAN_WHALE_BOOKMARK)
            plans.clear()
            plans.addAll(loadPlans(store))
            idx = plans.indexOfFirst { it.planId == PLAN_WHALE_BOOKMARK }
        }
        val cur = plans[idx]
        val col = cur.color.ifBlank { "sky_blue" }
        val next = cur.copy(
            stage = 3,
            customName = clean,
            color = col,
            stageUpdatedAt = System.currentTimeMillis(),
            finishedShownOnScreen = true,
        )
        val nid = syncPlanToNote(store, next, def)
        plans[idx] = next.copy(noteId = nid)
        savePlans(store, plans)

        // Close any pending bookmark_ready_show share
        val shares = loadShares(store).map { s ->
            if (s.kind == "bookmark_ready_show" && s.answeredOption.isEmpty()) {
                s.copy(answeredOption = "named", answeredAt = System.currentTimeMillis())
            } else s
        }
        saveShares(store, shares)

        val colorZh = colorName(col)
        return KeepsakeStore.mintOnce(
            store = store,
            sourceKey = "plan:whale_bookmark",
            kind = KeepsakeStore.KIND_BOOKMARK,
            title = "鲸鱼书签「$clean」",
            customName = clean,
            memoryText = "画好的${colorZh}鲸鱼书签，我们一起给它取名叫「$clean」。",
            color = col,
            linkedNoteId = nid,
            placement = KeepsakeStore.PLACE_DESK,
        )
    }

    /** Keeps the corresponding "她想做的" notebook note 100% synchronized with plan stage & color! */
    private fun syncPlanToNote(store: MemoryStore, state: LivingPlanState, def: LivingPlanDef): Long {
        val stSpec = def.stages.getOrElse(state.stage) { def.stages.last() }
        val colorTag = if (def.supportsColor && state.color.isNotBlank()) "（${colorName(state.color)}）" else ""
        val nameTag = if (state.customName.isNotBlank()) " · 名字叫「${state.customName}」" else ""
        val noteText = when (state.planId) {
            PLAN_WHALE_BOOKMARK -> when (state.stage) {
                0 -> "我想画一张${colorName(state.color.ifBlank { "sky_blue" })}鲸鱼书签，尾巴要画得翘一点。"
                1 -> "正在给${colorName(state.color.ifBlank { "sky_blue" })}鲸鱼书签上色，快画好啦。"
                2 -> "${colorName(state.color.ifBlank { "sky_blue" })}鲸鱼书签画完啦！还留着名字等你一起取。"
                else -> "${colorName(state.color.ifBlank { "sky_blue" })}鲸鱼书签画完并取名叫「${state.customName}」啦！"
            }
            else -> "${def.title}$colorTag：${stSpec.title}$nameTag"
        }
        val detail = "${stSpec.noteSummary}（进度 ${state.stage + 1}/${def.stages.size}）"
        val isDone = state.stage >= def.stages.size - 1
        val existing = state.noteId?.let { store.getNote(it) } ?: store.findNoteByPlanId(state.planId)
        return if (existing != null) {
            store.updateNote(
                id = existing.id,
                text = noteText,
                detail = detail,
                status = if (isDone) "done" else "active",
                historyEntry = "进展：${stSpec.title}$colorTag",
                manualEdit = false,
            )
            existing.id
        } else {
            store.addNote(
                page = "her",
                text = noteText,
                detail = detail,
                source = "小屋计划",
                planId = state.planId,
                manualEdit = false,
            )
        }
    }

    // ---- Module 07 · Sharing Choices ("她来找你分享，也请你拿主意") ----

    private fun ensureContextualShares(store: MemoryStore, plans: List<LivingPlanState>, nowMs: Long) {
        val shares = loadShares(store)
        var changed = false

        val bm = plans.firstOrNull { it.planId == PLAN_WHALE_BOOKMARK }
        // 1. Bookmark color choice (offered once whale bookmark starts, reversible anytime)
        if (bm != null && bm.stage <= 2 && shares.none { it.kind == "bookmark_color" }) {
            shares.add(
                0,
                PendingShare(
                    id = "share_bm_color",
                    kind = "bookmark_color",
                    title = "🐋 鲸鱼书签挑个颜色",
                    prompt = "我正在画鲸鱼书签呢，你觉得涂什么颜色更好看呀？",
                    options = listOf(
                        ShareOption("sky_blue", "浅蓝色", "#76B8EC"),
                        ShareOption("star_purple", "星空紫", "#9B7FE8"),
                        ShareOption("warm_coral", "暖珊瑚", "#EB8C72"),
                    ),
                    createdAt = nowMs,
                ),
            )
            changed = true
        }

        // 2. Bookmark finished -> offer to show & name together
        if (bm != null && bm.stage == 2 && bm.customName.isBlank() && shares.none { it.kind == "bookmark_ready_show" }) {
            val colZh = colorName(bm.color.ifBlank { "sky_blue" })
            shares.add(
                0,
                PendingShare(
                    id = "share_bm_ready",
                    kind = "bookmark_ready_show",
                    title = "🐋 书签画好啦，来取名吧",
                    prompt = "${colZh}的小鲸鱼书签画完晾干啦！要不要一起给它取个名字？",
                    options = listOf(
                        ShareOption("open_name", "✨ 一起取名字"),
                        ShareOption("later", "稍后再取"),
                    ),
                    createdAt = nowMs,
                ),
            )
            changed = true
        }

        // 3. Try on two hairpieces (reversible anytime; ignoring has zero impact on chat/games!)
        if (shares.none { it.kind == "try_hairpiece" }) {
            shares.add(
                PendingShare(
                    id = "share_hairpiece",
                    kind = "try_hairpiece",
                    title = "🎀 帮我挑一款发饰试戴",
                    prompt = "我翻出两款头饰想试试看，你觉得戴哪一个更配呀？",
                    options = listOf(
                        ShareOption("beret_warm", "🥐 暖焦糖贝雷帽"),
                        ShareOption("crown_star", "👑 星星小王冠"),
                        ShareOption("none", "先保持现在这样"),
                    ),
                    createdAt = nowMs - 1000L,
                ),
            )
            changed = true
        }

        // 4. Room decor suggestion (ONLY changes room decor if user picks yes — NEVER touches user's room if unanswered!)
        if (shares.none { it.kind == "room_decor_choice" }) {
            shares.add(
                PendingShare(
                    id = "share_room_decor",
                    kind = "room_decor_choice",
                    title = "✨ 小屋布置拿个主意",
                    prompt = "我想在小屋里挂一串暖光星星灯串，要不要一起挂上呀？",
                    options = listOf(
                        ShareOption("add_fairy_lights", "✨ 挂上暖光星星灯串"),
                        ShareOption("keep_as_is", "保持现在的布置"),
                    ),
                    createdAt = nowMs - 2000L,
                ),
            )
            changed = true
        }

        if (changed) saveShares(store, shares)
    }

    /** Picks at most ONE unshown & unanswered share to bring up on screen (shares autonomous outing slot!). */
    fun nextPendingShareForScreen(store: MemoryStore, nowMs: Long = System.currentTimeMillis()): PendingShare? {
        syncAndAdvanceByClock(store, nowMs)
        val shares = loadShares(store)
        // Prioritize finished bookmark showcase, then bookmark color, then hairpiece/decor
        return shares
            .filter { it.answeredOption.isEmpty() && it.shownOnScreenAt == 0L }
            .sortedBy {
                when (it.kind) {
                    "bookmark_ready_show" -> 0
                    "bookmark_color" -> 1
                    "try_hairpiece" -> 2
                    else -> 3
                }
            }
            .firstOrNull()
    }

    fun markShareShownOnScreen(store: MemoryStore, shareId: String, nowMs: Long = System.currentTimeMillis()) {
        val shares = loadShares(store).map { s ->
            if (s.id == shareId) s.copy(shownOnScreenAt = nowMs) else s
        }
        saveShares(store, shares)
        if (shareId == "share_bm_ready") {
            val plans = loadPlans(store).map { p ->
                if (p.planId == PLAN_WHALE_BOOKMARK) p.copy(finishedShownOnScreen = true) else p
            }
            savePlans(store, plans)
        }
    }

    /** Applies the user's real choice (and allows changing it back anytime!). Returns a warm feedback string. */
    fun answerShare(context: Context, store: MemoryStore, shareId: String, optionId: String): String {
        val shares = loadShares(store)
        val idx = shares.indexOfFirst { it.id == shareId }
        if (idx < 0) return ""
        val share = shares[idx]
        val now = System.currentTimeMillis()
        var feedback = "好呀，就按你选的来~"

        when (share.kind) {
            "bookmark_color" -> {
                setPlanColor(store, PLAN_WHALE_BOOKMARK, optionId)
                feedback = "涂成${colorName(optionId)}啦！桌上的书签和小笔记都同步换好色咯✨"
            }
            "try_hairpiece" -> {
                val nextHead = when (optionId) {
                    "beret_warm" -> "beret_warm"
                    "crown_star" -> "crown_star"
                    else -> ""
                }
                store.setAccessorySlot("head", nextHead, grantOwned = true)
                feedback = when (nextHead) {
                    "beret_warm" -> "戴上暖焦糖贝雷帽啦！随时可以换回原来的样子~"
                    "crown_star" -> "戴上星星小王冠啦！随时可以摘下或换掉~"
                    else -> "好哒，先保持现在的样子，什么时候想试都可以~"
                }
                store.logEvent("share_choice", "听你的建议试戴了头饰：${if (nextHead.isEmpty()) "保持原样" else nextHead}")
            }
            "room_decor_choice" -> {
                if (optionId == "add_fairy_lights") {
                    store.setDecorActive("fairy_lights", enabled = true, grantOwned = true)
                    feedback = "暖光星星灯串挂上啦！以后不想挂随时可以点回去~"
                } else {
                    store.setDecorActive("fairy_lights", enabled = false, grantOwned = false)
                    feedback = "好哒，小屋布置保持原样不动~"
                }
            }
            "bookmark_ready_show" -> {
                feedback = if (optionId == "open_name") "回小屋书桌或小笔记就能给小鲸鱼取名字啦~" else "没关系，先摆在书桌上等你慢慢想名字~"
            }
        }

        shares[idx] = share.copy(answeredOption = optionId, answeredAt = now)
        saveShares(store, shares)
        return feedback
    }

    /** Picks the active living scene for RoomActivity to resume BEFORE wandering! */
    fun activeRoomTask(store: MemoryStore): JSONObject? {
        val plans = syncAndAdvanceByClock(store)
        val active = plans.firstOrNull { st ->
            val def = defById(st.planId) ?: return@firstOrNull false
            st.stage < def.stages.size - 1
        } ?: plans.firstOrNull() ?: return null
        val def = defById(active.planId) ?: return null
        val stSpec = def.stages.getOrElse(active.stage) { def.stages.last() }
        return JSONObject().apply {
            put("planId", active.planId)
            put("title", def.title)
            put("stage", active.stage)
            put("stageTitle", stSpec.title)
            put("deskAction", stSpec.deskAction)
            put("color", active.color.ifBlank { def.defaultColor })
            put("colorHex", colorHex(active.color.ifBlank { def.defaultColor }))
            put("customName", active.customName)
        }
    }

    /** Returns scarf color hex if her knitted scarf is finished (stage >= 2) so her 3D model actually wears it! */
    fun completedScarfColorHex(store: MemoryStore): String {
        val scarf = loadPlans(store).firstOrNull { it.planId == PLAN_KNIT_SCARF && it.stage >= 2 } ?: return ""
        return colorHex(scarf.color.ifBlank { "cream" })
    }

    /** Full JSON snapshot for Room 3D props, Notebook UI, and Sharing Cards. */
    fun exportStateJson(store: MemoryStore): JSONObject {
        val plans = syncAndAdvanceByClock(store)
        val shares = loadShares(store)

        val planArr = JSONArray()
        for (def in PLAN_DEFS) {
            val st = plans.firstOrNull { it.planId == def.id }
            val stageIdx = st?.stage ?: -1
            val stSpec = if (stageIdx >= 0) def.stages.getOrElse(stageIdx) { def.stages.last() } else null
            val col = (st?.color ?: def.defaultColor).ifBlank { def.defaultColor }
            planArr.put(
                JSONObject().apply {
                    put("id", def.id)
                    put("emoji", def.emoji)
                    put("title", def.title)
                    put("started", st != null)
                    put("stage", stageIdx)
                    put("totalStages", def.stages.size)
                    put("stageTitle", stSpec?.title ?: "未开始")
                    put("stageSummary", stSpec?.noteSummary ?: def.defaultNote)
                    put("waitingForUser", def.waitForUserAtStage != null && stageIdx == def.waitForUserAtStage)
                    put("done", stageIdx >= def.stages.size - 1)
                    put("supportsColor", def.supportsColor)
                    put("color", col)
                    put("colorName", if (col.isNotBlank()) colorName(col) else "")
                    put("colorHex", if (col.isNotBlank()) colorHex(col) else "")
                    put("customName", st?.customName ?: "")
                    if (st?.noteId != null) put("noteId", st.noteId)
                },
            )
        }

        val shareArr = JSONArray()
        for (s in shares) shareArr.put(s.toJson())

        return JSONObject().apply {
            put("plans", planArr)
            put("shares", shareArr)
            put("activeTask", activeRoomTask(store) ?: JSONObject.NULL)
            put("scarfColorHex", completedScarfColorHex(store))
        }
    }
}
