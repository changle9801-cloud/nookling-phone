package org.nookling.phone

import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-only private store & rule engine for:
 *  - 04 两个人的默契 (explicit nicknames, favorite actions, inside jokes, multi-decision game invite weights,
 *    user-correctable/deletable "她学到的习惯" list)
 *  - 05 按你想要的方式陪你 (5 emotional companion modes: 陪陪我 / 听我说说 / 逗我开心 / 安静待着 / 帮我想办法;
 *    one-time by default, only remembered if the user explicitly opts in; NEVER inferred from apps/late-night/silence!).
 *
 * Strictly stored locally in MemoryStore meta — NEVER exported in VisitManager Visit Cards or Return Notes!
 */
data class LearnedHabit(
    val id: String,
    val kind: String, // "nickname" | "action_pref" | "inside_joke" | "game_pref" | "companion_pref"
    val key: String, // e.g. "bubbles" | "head_pat" | "ttt" | "nickname" | "companion_style"
    val label: String, // human-readable Chinese description for "她学到的习惯"
    val value: String, // e.g. "like" | "dislike" | nickname | joke text | style id
    val updatedAt: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("key", key)
        put("label", label)
        put("value", value)
        put("updatedAt", updatedAt)
    }
}

data class GameInviteStat(
    val gameId: String,
    val accepted: Int = 0,
    val declined: Int = 0,
    val ignored: Int = 0,
) {
    /**
     * Multi-decision invite weight:
     *  - A SINGLE unanswered invite NEVER lowers frequency (04 bullet 2)!
     *  - Repeated explicit declines (>=2) or repeated ignores (>=3) gently scale down invite weight.
     */
    fun weight(): Double {
        if (declined >= 3 || ignored >= 5) return 0.08
        if (declined >= 2 || ignored >= 3) return 0.25
        if (accepted >= 2 && declined == 0) return 1.6
        return 1.0
    }
}

data class CompanionStyleSpec(
    val id: String,
    val emoji: String,
    val label: String,
    val shortHint: String,
    val promptRule: String,
)

object RapportStore {

    private const val META_HABITS = "rapport_habits_json"
    private const val META_GAME_STATS = "rapport_game_invite_stats_json"

    const val STYLE_ACCOMPANY = "accompany"
    const val STYLE_LISTEN = "listen"
    const val STYLE_CHEER = "cheer"
    const val STYLE_QUIET = "quiet"
    const val STYLE_ADVISE = "advise"

    val COMPANION_STYLES: List<CompanionStyleSpec> = listOf(
        CompanionStyleSpec(
            id = STYLE_ACCOMPANY,
            emoji = "🤗",
            label = "陪陪我",
            shortHint = "暖暖待在身边",
            promptRule = "对方现在只想让你暖暖地陪在身边：说话温柔简短、表达我在你旁边，不要讲大道理或塞建议。",
        ),
        CompanionStyleSpec(
            id = STYLE_LISTEN,
            emoji = "👂",
            label = "听我说说",
            shortHint = "少打断、不出主意",
            promptRule = "对方明确希望你【专心倾听】：少打断、认真接住对方的感受，【绝对不要抢着出主意、给方案或列清单】！简短回应让对方继续说即可。",
        ),
        CompanionStyleSpec(
            id = STYLE_CHEER,
            emoji = "🎉",
            label = "逗我开心",
            shortHint = "轻松俏皮转移心情",
            promptRule = "对方希望你轻松俏皮地逗对方开心：讲点可爱俏皮话、调侃或提议吹泡泡/玩点轻松的，别说教也别沉重。",
        ),
        CompanionStyleSpec(
            id = STYLE_QUIET,
            emoji = "🤫",
            label = "安静待着",
            shortHint = "直接安静坐陪",
            promptRule = "对方希望你安安静静待在旁边陪着就好：只回极短温柔的一句表示会安静坐着，不要追问。",
        ),
        CompanionStyleSpec(
            id = STYLE_ADVISE,
            emoji = "💡",
            label = "帮我想办法",
            shortHint = "接上前文给思路",
            promptRule = "对方现在主动请你帮忙出主意：结合前面聊过的前文，给出 1~2 个具体、务实、不爹味的小办法或切入点。",
        ),
    )

    // Volatile current-session companion style (applies ONLY to this session unless user opts in to remember!)
    @Volatile
    var sessionStyle: String = ""
        private set
    @Volatile
    var sessionStyleSetAt: Long = 0L
        private set

    fun styleById(id: String?): CompanionStyleSpec? =
        COMPANION_STYLES.firstOrNull { it.id == id }

    fun setSessionStyle(styleId: String) {
        sessionStyle = if (styleById(styleId) != null) styleId else ""
        sessionStyleSetAt = if (sessionStyle.isNotEmpty()) System.currentTimeMillis() else 0L
    }

    fun clearSessionStyle() {
        sessionStyle = ""
        sessionStyleSetAt = 0L
    }

    /** Returns the active style for this conversation (session override first, else remembered opt-in habit if any). */
    fun activeCompanionStyle(store: MemoryStore): String {
        // Expire one-time session style gently after 45 minutes of inactivity
        if (sessionStyle.isNotEmpty() && System.currentTimeMillis() - sessionStyleSetAt < 45 * 60_000L) {
            return sessionStyle
        }
        return loadHabits(store).firstOrNull { it.kind == "companion_pref" }?.value ?: ""
    }

    /** Opt-in: remembers preferred companion style ONLY when user explicitly asks to remember it! */
    fun rememberCompanionStyle(store: MemoryStore, styleId: String) {
        val spec = styleById(styleId) ?: return
        upsertHabit(
            store,
            LearnedHabit(
                id = "companion_pref",
                kind = "companion_pref",
                key = "companion_style",
                label = "情绪低落时偏好：${spec.emoji} ${spec.label}",
                value = spec.id,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    // ---- Learned Habits CRUD ----

    fun loadHabits(store: MemoryStore): List<LearnedHabit> {
        val raw = store.getMeta(META_HABITS, "")
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<LearnedHabit>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    LearnedHabit(
                        id = o.optString("id"),
                        kind = o.optString("kind", "action_pref"),
                        key = o.optString("key", ""),
                        label = o.optString("label", ""),
                        value = o.optString("value", ""),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    ),
                )
            }
            out
        }.getOrElse { emptyList() }
    }

    fun saveHabits(store: MemoryStore, list: List<LearnedHabit>) {
        val arr = JSONArray()
        for (h in list.take(40)) arr.put(h.toJson())
        store.setMeta(META_HABITS, arr.toString())
    }

    fun upsertHabit(store: MemoryStore, habit: LearnedHabit): List<LearnedHabit> {
        val rest = loadHabits(store).filterNot { it.id == habit.id || (it.kind == habit.kind && it.key == habit.key && habit.key.isNotBlank()) }
        val next = listOf(habit) + rest
        saveHabits(store, next)
        return next
    }

    fun updateHabitLabel(store: MemoryStore, id: String, newLabel: String, newValue: String? = null) {
        val clean = newLabel.trim().take(100)
        if (clean.isEmpty()) return
        val next = loadHabits(store).map { h ->
            if (h.id == id) h.copy(label = clean, value = newValue ?: h.value, updatedAt = System.currentTimeMillis()) else h
        }
        saveHabits(store, next)
    }

    fun removeHabit(store: MemoryStore, id: String) {
        val target = loadHabits(store).firstOrNull { it.id == id }
        val next = loadHabits(store).filterNot { it.id == id }
        saveHabits(store, next)
        if (target?.kind == "game_pref" && target.key.isNotBlank()) {
            resetGameStat(store, target.key)
        }
    }

    fun preferredNickname(store: MemoryStore): String =
        loadHabits(store).firstOrNull { it.kind == "nickname" }?.value?.trim().orEmpty()

    fun actionPreference(store: MemoryStore, actionKey: String): String =
        loadHabits(store).firstOrNull { it.kind == "action_pref" && it.key == actionKey }?.value ?: ""

    // ---- Multi-Decision Game Invite Frequency ----

    private val GAME_NAMES = mapOf(
        MiniGameOverlay.GAME_TTT to "井字棋",
        MiniGameOverlay.GAME_HIDE to "躲猫猫",
        MiniGameOverlay.GAME_LOOK to "看看这边",
        MiniGameOverlay.GAME_TOSS to "抛零食",
        MiniGameOverlay.GAME_GUESS to "你问我猜",
        MiniGameOverlay.GAME_CHOICE to "默契二选一",
    )

    fun loadGameStats(store: MemoryStore): MutableMap<String, GameInviteStat> {
        val raw = store.getMeta(META_GAME_STATS, "")
        val out = mutableMapOf<String, GameInviteStat>()
        if (raw.isBlank()) return out
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = obj.optJSONObject(k) ?: continue
                out[k] = GameInviteStat(k, o.optInt("a", 0), o.optInt("d", 0), o.optInt("i", 0))
            }
        }
        return out
    }

    private fun saveGameStats(store: MemoryStore, map: Map<String, GameInviteStat>) {
        val obj = JSONObject()
        for ((k, s) in map) {
            obj.put(k, JSONObject().put("a", s.accepted).put("d", s.declined).put("i", s.ignored))
        }
        store.setMeta(META_GAME_STATS, obj.toString())
    }

    fun recordGameInviteOutcome(store: MemoryStore, gameId: String, outcome: String) {
        val map = loadGameStats(store)
        val cur = map[gameId] ?: GameInviteStat(gameId)
        val next = when (outcome) {
            "accepted" -> cur.copy(accepted = cur.accepted + 1, declined = (cur.declined - 1).coerceAtLeast(0), ignored = 0)
            "declined" -> cur.copy(declined = cur.declined + 1)
            else -> cur.copy(ignored = cur.ignored + 1)
        }
        map[gameId] = next
        saveGameStats(store, map)

        val gName = GAME_NAMES[gameId] ?: gameId
        // Only surface a learned habit after MULTIPLE decisions (never from a single ignored invite!)
        if (next.declined >= 2 || next.ignored >= 3) {
            upsertHabit(
                store,
                LearnedHabit(
                    id = "game_$gameId",
                    kind = "game_pref",
                    key = gameId,
                    label = "少邀你玩「$gName」（多次跳过/婉拒）",
                    value = "less",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        } else if (next.accepted >= 2 && next.declined == 0) {
            upsertHabit(
                store,
                LearnedHabit(
                    id = "game_$gameId",
                    kind = "game_pref",
                    key = gameId,
                    label = "很喜欢一起玩「$gName」",
                    value = "more",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun resetGameStat(store: MemoryStore, gameId: String) {
        val map = loadGameStats(store)
        map.remove(gameId)
        saveGameStats(store, map)
    }

    fun pickWeightedGame(store: MemoryStore, candidates: List<String>): String {
        val stats = loadGameStats(store)
        val weights = candidates.map { id ->
            val explicit = loadHabits(store).firstOrNull { it.kind == "game_pref" && it.key == id }?.value
            when (explicit) {
                "less" -> 0.12
                "more" -> 1.8
                else -> stats[id]?.weight() ?: 1.0
            }
        }
        val total = weights.sum().coerceAtLeast(0.01)
        var r = Math.random() * total
        for (i in candidates.indices) {
            r -= weights[i]
            if (r <= 0.0) return candidates[i]
        }
        return candidates.last()
    }

    // ---- Chat Detection for 04 (Habits) & 05 (Emotion + Style Switch) ----

    private val NICKNAME_REGEX = Regex("(?:以后|平时|你可以)?(?:叫我|喊我|称呼我)([\\u4E00-\\u9FFFA-Za-z0-9]{1,8})")
    private val EMOTION_HINTS = listOf(
        "今天很累", "好累", "累坏了", "太累了", "心累", "好烦", "烦死了", "好难过", "有点难过",
        "委屈", "好委屈", "压力好大", "好焦虑", "有点焦虑", "心情不好", "好崩溃", "不开心", "丧", "想哭", "好郁闷",
    )

    /** True ONLY when the user explicitly expresses an emotion in their own words (NEVER inferred from app/late-night/silence). */
    fun detectExplicitEmotion(text: String): Boolean {
        val t = text.trim()
        if (t.length < 2 || t.length > 200) return false
        return EMOTION_HINTS.any { it in t }
    }

    /** Detects natural-language switching between the 5 emotional companion styles. */
    fun detectCompanionStyleSwitch(text: String): String? {
        val t = text.trim()
        if (t.isEmpty() || t.length > 80) return null
        return when {
            listOf("听我说说", "先听我说", "听我说会儿", "听我吐槽", "别出主意", "别给建议", "只想说说").any { it in t } -> STYLE_LISTEN
            listOf("安静待着", "安静坐会儿", "安静坐着", "安静陪我", "别说话陪我", "静静待着").any { it in t } -> STYLE_QUIET
            listOf("帮我想办法", "帮我想想办法", "怎么解决", "出出主意", "给点建议", "你说怎么办", "帮我分析").any { it in t } -> STYLE_ADVISE
            listOf("逗我开心", "哄哄我", "讲个笑话", "逗我笑", "让我开心").any { it in t } -> STYLE_CHEER
            listOf("陪陪我", "抱抱我", "待在我身边").any { it in t } -> STYLE_ACCOMPANY
            else -> null
        }
    }

    /**
     * Parses explicit preference / nickname / joke / style updates from user chat.
     * Changing a preference immediately overrides & invalidates the previous habit!
     */
    fun processUserChat(store: MemoryStore, rawText: String): String? {
        val t = rawText.trim()
        if (t.length < 2 || t.length > 240) return null
        val now = System.currentTimeMillis()

        // 1. Companion style switch (05)
        detectCompanionStyleSwitch(t)?.let { st ->
            setSessionStyle(st)
            if (listOf("以后都", "下次也", "记住这样陪").any { it in t }) {
                rememberCompanionStyle(store, st)
            }
        }

        // 2. Explicit nickname ("以后叫我阿明")
        NICKNAME_REGEX.find(t)?.let { m ->
            val nick = m.groupValues[1].trim()
            if (nick.isNotEmpty() && nick !in setOf("什么", "怎么", "一下", "一声", "名字")) {
                upsertHabit(
                    store,
                    LearnedHabit("nickname", "nickname", "nickname", "叫你「$nick」", nick, now),
                )
                return "nickname:$nick"
            }
        }

        // 3. Explicit favorite / disliked actions (overwrites previous preference immediately!)
        val actionRules = listOf(
            Triple("bubbles", "吹泡泡", listOf("泡泡", "吹泡泡")),
            Triple("head_pat", "摸头", listOf("摸头", "摸你头", "揉脑袋")),
            Triple("music_groove", "听歌打拍子", listOf("听歌跳舞", "打节拍", "摇摆")),
            Triple("slide", "滑滑梯", listOf("滑滑梯")),
        )
        for ((key, zh, kws) in actionRules) {
            if (kws.any { it in t }) {
                val dislike = listOf("不喜欢", "别老", "别再", "不要再", "少吹", "烦", "别吹", "别滑").any { it in t }
                val like = !dislike && listOf("喜欢", "爱看", "最爱", "多吹", "可爱", "想看你").any { it in t }
                if (dislike) {
                    upsertHabit(store, LearnedHabit("act_$key", "action_pref", key, "不太喜欢「$zh」（已改口减少）", "dislike", now))
                    return "action:$key:dislike"
                } else if (like) {
                    upsertHabit(store, LearnedHabit("act_$key", "action_pref", key, "喜欢看你「$zh」（会更常做）", "like", now))
                    return "action:$key:like"
                }
            }
        }

        // 4. Explicit game dislike/like ("别邀井字棋了" / "不喜欢玩井字棋")
        for ((gid, gname) in GAME_NAMES) {
            if (gname in t) {
                val dislike = listOf("不喜欢", "别邀", "不想玩", "少邀", "别玩").any { it in t }
                val like = !dislike && listOf("喜欢玩", "爱玩", "最爱玩").any { it in t }
                if (dislike) {
                    upsertHabit(store, LearnedHabit("game_$gid", "game_pref", gid, "不太想玩「$gname」（少邀）", "less", now))
                    return "game:$gid:less"
                } else if (like) {
                    upsertHabit(store, LearnedHabit("game_$gid", "game_pref", gid, "喜欢一起玩「$gname」", "more", now))
                    return "game:$gid:more"
                }
            }
        }

        // 5. Explicit shared joke / secret code ("咱俩的暗号是..." / "这是咱俩的梗")
        if (listOf("咱俩的梗", "我们的梗", "共同的笑话", "专属暗号", "以后这就是咱俩的梗").any { it in t }) {
            upsertHabit(
                store,
                LearnedHabit("joke_${now % 100000}", "inside_joke", "joke_${now % 100000}", "共同的梗：${t.take(44)}", t.take(80), now),
            )
            return "joke"
        }

        return null
    }

    /** Prompt injection for Brain.kt (04 habits + 05 active companion style). */
    fun buildPromptSection(store: MemoryStore): String {
        val habits = loadHabits(store)
        val activeStyleId = activeCompanionStyle(store)
        val styleSpec = styleById(activeStyleId)
        if (habits.isEmpty() && styleSpec == null) return ""

        return buildString {
            if (habits.isNotEmpty()) {
                append("\n你们之间的默契与你学到的习惯（仅本机私密）：\n")
                for (h in habits.take(8)) {
                    append("- ").append(h.label).append("\n")
                }
            }
            if (styleSpec != null) {
                append("\n【此刻对方选择的陪伴方式：").append(styleSpec.label).append("】\n")
                append(styleSpec.promptRule).append("\n")
            }
        }
    }

    fun exportHabitsJson(store: MemoryStore): JSONArray {
        val arr = JSONArray()
        for (h in loadHabits(store)) arr.put(h.toJson())
        return arr
    }
}
