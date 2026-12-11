package org.nookling.phone

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln

data class ChatMessage(
    val id: Long,
    val role: String, // "user" | "assistant"
    val text: String,
    val appName: String,
    val hadScreen: Boolean,
    val at: Long,
)

data class MemoryItem(
    val id: Long,
    val layer: String, // "experience" | "knowledge" | "thread"
    val scope: String, // "private" | "public"
    val text: String,
    val felt: String, // her own brief feeling word, e.g. "有点暖" / "挺好笑的"
    val source: String, // e.g. "聊天时" / "看屏幕时" / "整理对话" / "串门" / "主人写下"
    val importance: Int, // 1..3
    val pinned: Boolean, // always recalled
    val status: String, // "active" | "stale" | "closed"
    val faded: Long?, // non-null epoch ms when faded (still kept, needs stronger cue)
    val uses: Int,
    val used: Long?,
    val due: Long?, // optional due time for "thread"
    val at: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("layer", layer)
        put("scope", scope)
        put("text", text)
        put("felt", felt)
        put("source", source)
        put("importance", importance)
        put("pinned", pinned)
        put("status", status)
        put("faded", faded ?: JSONObject.NULL)
        put("uses", uses)
        put("used", used ?: JSONObject.NULL)
        put("due", due ?: JSONObject.NULL)
        put("at", at)
    }
}

data class VisitRecord(
    val id: Long,
    val friendName: String,
    val direction: String, // "out" | "in"
    val summary: String,
    val gift: String,
    val at: Long,
)

data class InteractionEvent(
    val id: Long,
    val kind: String,
    val detail: String,
    val at: Long,
)

/**
 * Local-first SQLite memory store faithful to desktop Nookling's memory.py:
 * - 3 layers: experience (经历), knowledge (认知), thread (没聊完的)
 * - Scopes: private (仅本机) / public (串门时可聊)
 * - Feelings (felt), pinned (常驻), natural fading (久未想起的普通经历变淡而非删除), usage counts
 * - Real physical & lifecycle interaction timeline (events) so her AI brain always knows what happened!
 * - Chinese bigram relevance recall with stop-word stripping & near-duplicate limiting
 */
class MemoryStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "nookling_phone.db", null, 3) {

    companion object {
        private val TAG_PRIVATE = Regex("[\\[【]\\s*记住\\s*[:：]\\s*([^\\]】\\n]{1,240})[\\]】]")
        private val TAG_PUBLIC = Regex("[\\[【]\\s*公开记住\\s*[:：]\\s*([^\\]】\\n]{1,240})[\\]】]")
        private val TAG_FOLLOW = Regex("[\\[【]\\s*跟进\\s*[:：]\\s*([^\\]】\\n|｜]{1,40})[|｜]\\s*([^\\]】\\n]{1,220})[\\]】]")
        private val NO_FEELING = setOf("无", "没", "没有", "没什么", "没感觉", "没啥", "一般", "还行", "还好", "正常", "说不上", "不知道", "普通")
        private val FELT_END = Regex("[，。；！？!?,.;、\\n]")

        private val STOP_WORDS = setOf(
            "主人", "我们", "你们", "他们", "她们", "什么", "怎么", "一个", "这个", "那个", "今天", "现在", "还是", "就是",
            "没有", "可以", "知道", "觉得", "因为", "所以", "然后", "不是", "一下", "自己", "时候", "这样", "那样", "已经",
            "还有", "应该", "真的", "有点", "一点", "东西", "事情", "感觉", "好像", "可能", "一起", "大家", "而且", "但是",
            "不过", "如果", "或者", "虽然", "这么", "那么", "怎样", "哪里", "为什么", "的话", "一直", "记得", "想想", "一些",
            "来着", "是的", "好的", "有没有", "是不是", "会不会", "能不能", "要不要",
        )
        private val CJK_RUN = Regex("[\\u4E00-\\u9FFF]{2,}")
        private val LATIN_WORD = Regex("[a-z0-9_]{3,}")

        private const val KEEP_MS = 7L * 86400_000L
        private const val KEEP_LONG_MS = 30L * 86400_000L
        private const val IDLE_MS = 3L * 86400_000L
        private const val RECALL_CHARS = 950
        private const val ALIKE_RATIO = 0.28
        private const val ALIKE_MOST = 2

        @Volatile
        private var instance: MemoryStore? = null

        fun get(context: Context): MemoryStore =
            instance ?: synchronized(this) { instance ?: MemoryStore(context).also { instance = it } }

        fun cleanFeeling(raw: String?): String {
            val s = (raw ?: "").trim().trim('「', '」', '“', '”', '"', '\'', '（', '）', '(', ')', ' ')
            val first = FELT_END.split(s, 2).firstOrNull()?.trim()?.take(12) ?: ""
            return if (first in NO_FEELING || first.startsWith("没什么") || first.startsWith("没感觉")) "" else first
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                app_name TEXT NOT NULL DEFAULT '',
                had_screen INTEGER NOT NULL DEFAULT 0,
                at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                layer TEXT NOT NULL DEFAULT 'experience',
                scope TEXT NOT NULL DEFAULT 'private',
                text TEXT NOT NULL,
                felt TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT '聊天时',
                importance INTEGER NOT NULL DEFAULT 2,
                pinned INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'active',
                faded INTEGER,
                uses INTEGER NOT NULL DEFAULT 0,
                used INTEGER,
                due INTEGER,
                at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE daily_calls (
                day_key TEXT PRIMARY KEY,
                count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE visits (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                friend_name TEXT NOT NULL,
                direction TEXT NOT NULL,
                summary TEXT NOT NULL,
                gift TEXT NOT NULL DEFAULT '',
                at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE meta (
                k TEXT PRIMARY KEY,
                v TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                detail TEXT NOT NULL,
                at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val alters = listOf(
                "ALTER TABLE memories ADD COLUMN felt TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE memories ADD COLUMN source TEXT NOT NULL DEFAULT '聊天时'",
                "ALTER TABLE memories ADD COLUMN importance INTEGER NOT NULL DEFAULT 2",
                "ALTER TABLE memories ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE memories ADD COLUMN status TEXT NOT NULL DEFAULT 'active'",
                "ALTER TABLE memories ADD COLUMN faded INTEGER",
                "ALTER TABLE memories ADD COLUMN uses INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE memories ADD COLUMN used INTEGER",
                "ALTER TABLE memories ADD COLUMN due INTEGER",
                "CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)",
            )
            for (sql in alters) runCatching { db.execSQL(sql) }
        }
        if (oldVersion < 3) {
            runCatching {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        kind TEXT NOT NULL,
                        detail TEXT NOT NULL,
                        at INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
    }

    // ---- Messages ----

    fun addMessage(role: String, text: String, appName: String = "", hadScreen: Boolean = false): Long {
        // Safety net: never store the same assistant line twice in a row within a short window.
        if (role == "assistant") {
            readableDatabase.rawQuery(
                "SELECT id, role, text, at FROM messages ORDER BY id DESC LIMIT 1",
                null,
            ).use { c ->
                if (c.moveToFirst() &&
                    c.getString(1) == role &&
                    c.getString(2).trim() == text.trim() &&
                    System.currentTimeMillis() - c.getLong(3) < 2 * 60_000L
                ) {
                    return c.getLong(0)
                }
            }
        }
        val cv = ContentValues().apply {
            put("role", role)
            put("text", text)
            put("app_name", appName)
            put("had_screen", if (hadScreen) 1 else 0)
            put("at", System.currentTimeMillis())
        }
        return writableDatabase.insert("messages", null, cv)
    }

    fun recentMessages(limit: Int = 20): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, text, app_name, had_screen, at FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0, c.getLong(5)))
            }
        }
        return out.reversed()
    }

    /** Paginated & searchable persisted chat history (oldest->newest within the returned slice). */
    fun pagedMessages(limit: Int = 60, beforeId: Long = 0L, keyword: String = ""): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        val cleanKey = keyword.trim()
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (beforeId > 0L) {
            where.add("id < ?")
            args.add(beforeId.toString())
        }
        if (cleanKey.isNotEmpty()) {
            where.add("(text LIKE ? OR app_name LIKE ?)")
            args.add("%$cleanKey%")
            args.add("%$cleanKey%")
        }
        val whereSql = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        args.add(limit.coerceIn(1, 200).toString())
        readableDatabase.rawQuery(
            "SELECT id, role, text, app_name, had_screen, at FROM messages $whereSql ORDER BY id DESC LIMIT ?",
            args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0, c.getLong(5)))
            }
        }
        return out.reversed()
    }

    fun totalMessageCount(): Int {
        readableDatabase.rawQuery("SELECT count(*) FROM messages", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
    }

    fun messagesSince(afterId: Long, limit: Int = 30): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, text, app_name, had_screen, at FROM messages WHERE id > ? ORDER BY id ASC LIMIT ?",
            arrayOf(afterId.toString(), limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0, c.getLong(5)))
            }
        }
        return out
    }

    /** Number of chat messages not yet distilled into long-term memories by Brain.tidyRecentChats(). */
    fun untidiedMessageCount(): Int {
        val lastId = getMeta("tidy_last_msg_id", "0").toLongOrNull() ?: 0L
        readableDatabase.rawQuery(
            "SELECT count(*) FROM messages WHERE id > ?",
            arrayOf(lastId.toString()),
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    /** Active unfinished thread memories that are due (or >18h old without due date) and not nudged in the last 12h. */
    fun dueThreads(nowMs: Long = System.currentTimeMillis()): List<MemoryItem> {
        val nudgeCooldown = nowMs - 12L * 3600_000L
        val oldNoDue = nowMs - 18L * 3600_000L
        val out = mutableListOf<MemoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, layer, scope, text, felt, source, importance, pinned, status, faded, uses, used, due, at " +
                "FROM memories WHERE layer = 'thread' AND status = 'active' " +
                "AND ((due IS NOT NULL AND due <= ?) OR (due IS NULL AND at <= ?)) " +
                "AND (used IS NULL OR used <= ?) " +
                "ORDER BY coalesce(due, at) ASC LIMIT 3",
            arrayOf(nowMs.toString(), oldNoDue.toString(), nudgeCooldown.toString()),
        ).use { c ->
            while (c.moveToNext()) out.add(rowToMemory(c))
        }
        return out
    }

    fun markThreadNudged(id: Long) {
        writableDatabase.execSQL(
            "UPDATE memories SET uses = uses + 1, used = ? WHERE id = ?",
            arrayOf<Any>(System.currentTimeMillis(), id),
        )
    }

    fun getMeta(key: String, default: String = ""): String {
        readableDatabase.rawQuery("SELECT v FROM meta WHERE k = ?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else default
        }
    }

    fun setMeta(key: String, value: String) {
        val cv = ContentValues().apply {
            put("k", key)
            put("v", value)
        }
        writableDatabase.insertWithOnConflict("meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- Memories CRUD ----

    fun addMemory(
        text: String,
        layer: String = "experience",
        scope: String = "private",
        felt: String = "",
        source: String = "聊天时",
        importance: Int = 2,
        pinned: Boolean = false,
        due: Long? = null,
    ): Long {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(260)
        if (clean.isEmpty()) return -1L
        val safeLayer = if (layer in setOf("experience", "knowledge", "thread")) layer else "experience"
        val safeScope = if (scope == "public") "public" else "private"
        val cleanFelt = cleanFeeling(felt)

        // Exact-text dedup (if same active memory exists, fill in missing felt)
        readableDatabase.rawQuery(
            "SELECT id, felt FROM memories WHERE text = ? AND layer = ? AND status = 'active' LIMIT 1",
            arrayOf(clean, safeLayer),
        ).use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                if (cleanFelt.isNotEmpty() && c.getString(1).isEmpty()) {
                    writableDatabase.execSQL("UPDATE memories SET felt = ? WHERE id = ?", arrayOf<Any>(cleanFelt, id))
                }
                return id
            }
        }

        val cv = ContentValues().apply {
            put("layer", safeLayer)
            put("scope", safeScope)
            put("text", clean)
            put("felt", cleanFelt)
            put("source", source.take(40))
            put("importance", importance.coerceIn(1, 3))
            put("pinned", if (pinned) 1 else 0)
            put("status", "active")
            if (due != null) put("due", due)
            put("at", System.currentTimeMillis())
        }
        return writableDatabase.insert("memories", null, cv)
    }

    fun updateMemory(
        id: Long,
        text: String? = null,
        layer: String? = null,
        scope: String? = null,
        felt: String? = null,
        pinned: Boolean? = null,
        status: String? = null,
        clearFade: Boolean = false,
    ) {
        val cv = ContentValues()
        if (text != null) {
            val clean = text.trim().replace(Regex("\\s+"), " ").take(260)
            if (clean.isNotEmpty()) cv.put("text", clean)
        }
        if (layer != null && layer in setOf("experience", "knowledge", "thread")) cv.put("layer", layer)
        if (scope != null && scope in setOf("private", "public")) cv.put("scope", scope)
        if (felt != null) cv.put("felt", cleanFeeling(felt))
        if (pinned != null) cv.put("pinned", if (pinned) 1 else 0)
        if (status != null && status in setOf("active", "stale", "closed")) cv.put("status", status)
        if (clearFade) {
            cv.putNull("faded")
            cv.put("used", System.currentTimeMillis())
        }
        if (cv.size() > 0) {
            writableDatabase.update("memories", cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteMemory(id: Long) {
        writableDatabase.delete("memories", "id = ?", arrayOf(id.toString()))
    }

    fun listMemories(
        layer: String = "",
        status: String = "active",
        scope: String = "",
        feltOnly: Boolean = false,
        fadedOnly: Boolean = false,
        limit: Int = 200,
    ): List<MemoryItem> {
        val where = mutableListOf("1=1")
        val args = mutableListOf<String>()
        if (layer.isNotBlank()) {
            where.add("layer = ?")
            args.add(layer)
        }
        if (status.isNotBlank()) {
            where.add("status = ?")
            args.add(status)
        }
        if (scope.isNotBlank()) {
            where.add("scope = ?")
            args.add(scope)
        }
        if (feltOnly) where.add("felt != ''")
        if (fadedOnly) where.add("faded IS NOT NULL")
        args.add(limit.toString())

        val out = mutableListOf<MemoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, layer, scope, text, felt, source, importance, pinned, status, faded, uses, used, due, at " +
                "FROM memories WHERE ${where.joinToString(" AND ")} ORDER BY pinned DESC, id DESC LIMIT ?",
            args.toTypedArray(),
        ).use { c ->
            while (c.moveToNext()) out.add(rowToMemory(c))
        }
        return out
    }

    fun recentMemories(limit: Int = 14, publicOnly: Boolean = false): List<MemoryItem> =
        listMemories(
            status = "active",
            scope = if (publicOnly) "public" else "",
            limit = limit,
        )

    fun memoryStats(): JSONObject {
        var total = 0
        var feltCount = 0
        var fadedCount = 0
        var publicCount = 0
        var pinnedCount = 0
        readableDatabase.rawQuery(
            "SELECT count(*), coalesce(sum(felt != ''),0), coalesce(sum(faded IS NOT NULL),0), " +
                "coalesce(sum(scope = 'public'),0), coalesce(sum(pinned = 1),0) FROM memories WHERE status = 'active'",
            null,
        ).use { c ->
            if (c.moveToFirst()) {
                total = c.getInt(0)
                feltCount = c.getInt(1)
                fadedCount = c.getInt(2)
                publicCount = c.getInt(3)
                pinnedCount = c.getInt(4)
            }
        }
        return JSONObject().apply {
            put("active", total)
            put("felt", feltCount)
            put("faded", fadedCount)
            put("publicCount", publicCount)
            put("pinned", pinnedCount)
        }
    }

    /**
     * Strips [记住: 内容|可选感觉], [公开记住: 内容|可选感觉], and [跟进: 时间|内容] from her reply,
     * saves them with provenance, and returns clean display text.
     */
    fun extractAndSaveTags(rawReply: String, source: String = "聊天时"): String {
        var text = rawReply
        for (m in TAG_PUBLIC.findAll(text)) {
            val (body, felt) = splitWithFelt(m.groupValues[1])
            addMemory(body, layer = "experience", scope = "public", felt = felt, source = source)
        }
        text = TAG_PUBLIC.replace(text, "")
        for (m in TAG_PRIVATE.findAll(text)) {
            val (body, felt) = splitWithFelt(m.groupValues[1])
            addMemory(body, layer = "knowledge", scope = "private", felt = felt, source = source)
        }
        text = TAG_PRIVATE.replace(text, "")
        for (m in TAG_FOLLOW.findAll(text)) {
            val whenText = m.groupValues[1].trim()
            val what = m.groupValues[2].trim()
            val due = estimateDueMs(whenText)
            addMemory("$what（约 $whenText）", layer = "thread", scope = "private", source = source, due = due)
        }
        text = TAG_FOLLOW.replace(text, "")
        return text.trim()
    }

    private fun splitWithFelt(raw: String): Pair<String, String> {
        val parts = raw.split('|', '｜', limit = 2)
        return if (parts.size == 2) parts[0].trim() to parts[1].trim() else raw.trim() to ""
    }

    private fun estimateDueMs(whenText: String): Long {
        val now = System.currentTimeMillis()
        val days = when {
            "大后天" in whenText -> 3L
            "后天" in whenText -> 2L
            "今" in whenText -> 0L
            "下周" in whenText || "下星期" in whenText -> 7L
            else -> 1L
        }
        return now + days * 86400_000L
    }

    // ---- Natural fading & Chinese bigram recall (ported from desktop Nookling memory.py) ----

    /** Marks old unmentioned low-importance experiences as faded (never deleted, never knowledge/threads/pinned). */
    fun fadeOldExperiences(ownerName: String) {
        val now = System.currentTimeMillis()
        val shortCut = now - KEEP_MS
        val longCut = now - KEEP_LONG_MS
        val idleCut = now - IDLE_MS
        writableDatabase.execSQL(
            """
            UPDATE memories SET faded = ?
            WHERE status = 'active' AND layer = 'experience' AND faded IS NULL
              AND pinned = 0 AND importance < 3 AND source != '主人写下'
              AND coalesce(used, 0) < ?
              AND at < CASE WHEN felt != '' OR scope = 'public' OR instr(text, '主人') > 0 OR instr(text, ?) > 0
                            THEN ? ELSE ? END
            """.trimIndent(),
            arrayOf<Any>(now, idleCut, ownerName.ifBlank { "主人" }, longCut, shortCut),
        )
    }

    /** Recalls pinned + relevant memories using Chinese bigram overlap, recency, importance & near-duplicate cap. */
    fun recall(about: String, focus: String, ownerName: String, limitChars: Int = RECALL_CHARS): List<MemoryItem> {
        fadeOldExperiences(ownerName)
        val all = listMemories(status = "active", limit = 250)
        if (all.isEmpty()) return emptyList()

        val now = System.currentTimeMillis()
        val sharp = terms(focus, ownerName)
        val want = terms(about, ownerName) + sharp

        val pinned = all.filter { it.pinned }
        val pinnedIds = pinned.map { it.id }.toSet()

        fun score(m: MemoryItem): Double {
            val mt = terms(m.text, ownerName)
            val hits = (want intersect mt).size + (sharp intersect mt).size
            val days = ((now - m.at).coerceAtLeast(0L)) / 86400_000.0
            val recency = if (days < 3.0) 1.0 else if (days < 14.0) 0.5 else 0.0
            return hits * 2.0 + m.importance + recency - ln(1.0 + days) * 0.1
        }

        val matched = all.filter { m ->
            if (m.id in pinnedIds) return@filter false
            val hits = (want intersect terms(m.text, ownerName)).size
            hits >= if (m.faded != null) 3 else 1
        }.sortedByDescending { score(it) }

        val picked = mutableListOf<MemoryItem>()
        val pickedTerms = mutableListOf<Set<String>>()
        var usedChars = 0

        for (m in pinned + matched) {
            val cost = m.text.length + 22
            if (usedChars + cost > limitChars) continue
            if (m.id !in pinnedIds) {
                val own = terms(m.text, ownerName)
                val alikeCount = pickedTerms.count { prev -> isAlike(own, prev) }
                if (alikeCount >= ALIKE_MOST) continue
                pickedTerms.add(own)
            }
            picked.add(m)
            usedChars += cost
        }

        // Fill with up to 4 newest clear memories if little matched (so she always feels grounded)
        if (picked.size < 4) {
            val pickedIds = picked.map { it.id }.toMutableSet()
            for (m in all) {
                if (m.id in pickedIds || m.faded != null) continue
                val cost = m.text.length + 22
                if (usedChars + cost > limitChars) break
                picked.add(m)
                pickedIds.add(m.id)
                usedChars += cost
                if (picked.size >= 5) break
            }
        }

        // Mark recalled memories as used (and revive faded ones that came back to mind!)
        for (m in picked) {
            writableDatabase.execSQL(
                "UPDATE memories SET uses = uses + 1, used = ?, faded = NULL WHERE id = ?",
                arrayOf(now, m.id),
            )
        }
        return picked
    }

    private fun terms(raw: String, ownerName: String): Set<String> {
        var s = raw.lowercase()
        if (ownerName.isNotBlank()) s = s.replace(ownerName.lowercase(), " ")
        for (w in STOP_WORDS) s = s.replace(w, " ")
        val out = mutableSetOf<String>()
        for (m in LATIN_WORD.findAll(s)) out.add(m.value)
        for (m in CJK_RUN.findAll(s)) {
            val run = m.value
            for (i in 0 until run.length - 1) {
                val bg = run.substring(i, i + 2)
                if ('的' !in bg && '了' !in bg && bg !in STOP_WORDS) out.add(bg)
            }
        }
        return out
    }

    private fun isAlike(a: Set<String>, b: Set<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        val inter = (a intersect b).size
        val union = (a union b).size
        return union > 0 && inter.toDouble() / union.toDouble() >= ALIKE_RATIO
    }

    private fun rowToMemory(c: android.database.Cursor): MemoryItem = MemoryItem(
        id = c.getLong(0),
        layer = c.getString(1),
        scope = c.getString(2),
        text = c.getString(3),
        felt = c.getString(4) ?: "",
        source = c.getString(5) ?: "聊天时",
        importance = c.getInt(6),
        pinned = c.getInt(7) != 0,
        status = c.getString(8) ?: "active",
        faded = if (c.isNull(9)) null else c.getLong(9),
        uses = c.getInt(10),
        used = if (c.isNull(11)) null else c.getLong(11),
        due = if (c.isNull(12)) null else c.getLong(12),
        at = c.getLong(13),
    )

    // ---- Real Interaction & Lifecycle Event Timeline ----

    fun logEvent(kind: String, detail: String) {
        val clean = detail.trim().take(200)
        if (clean.isEmpty()) return
        val cv = ContentValues().apply {
            put("kind", kind)
            put("detail", clean)
            put("at", System.currentTimeMillis())
        }
        writableDatabase.insert("events", null, cv)
        // Keep the latest 120 interaction events so the DB stays tiny
        runCatching {
            writableDatabase.execSQL(
                "DELETE FROM events WHERE id NOT IN (SELECT id FROM events ORDER BY id DESC LIMIT 120)",
            )
        }
    }

    fun recentEvents(limit: Int = 8, withinMs: Long = 12L * 3600_000L): List<InteractionEvent> {
        val cutoff = System.currentTimeMillis() - withinMs
        val out = mutableListOf<InteractionEvent>()
        readableDatabase.rawQuery(
            "SELECT id, kind, detail, at FROM events WHERE at >= ? ORDER BY id DESC LIMIT ?",
            arrayOf(cutoff.toString(), limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(InteractionEvent(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return out.reversed()
    }

    // ---- Visits & daily budget ----

    fun addVisit(friendName: String, direction: String, summary: String, gift: String = "") {
        val cv = ContentValues().apply {
            put("friend_name", friendName)
            put("direction", direction)
            put("summary", summary)
            put("gift", gift)
            put("at", System.currentTimeMillis())
        }
        writableDatabase.insert("visits", null, cv)
    }

    fun recentVisits(limit: Int = 10): List<VisitRecord> {
        val out = mutableListOf<VisitRecord>()
        readableDatabase.rawQuery(
            "SELECT id, friend_name, direction, summary, gift, at FROM visits ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(VisitRecord(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
            }
        }
        return out
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun callsToday(): Int {
        readableDatabase.rawQuery("SELECT count FROM daily_calls WHERE day_key = ?", arrayOf(todayKey())).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun incrementCallsToday(): Int {
        val key = todayKey()
        val next = callsToday() + 1
        val cv = ContentValues().apply {
            put("day_key", key)
            put("count", next)
        }
        writableDatabase.insertWithOnConflict("daily_calls", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        return next
    }

    /** Exports all memories as formatted JSON for local backup / user ownership. */
    fun exportMemoriesJson(): String {
        val arr = JSONArray()
        for (m in listMemories(status = "", limit = 1000)) arr.put(m.toJson())
        return JSONObject().put("exportedAt", System.currentTimeMillis()).put("memories", arr).toString(2)
    }

    // ---- Mini-Game Stats (persisted in existing meta KV table, zero schema migration needed!) ----

    data class GameStats(
        val tttWins: Int,
        val tttLosses: Int,
        val tttDraws: Int,
        val hideFound: Int,
        val hideEscaped: Int,
        val hideBestMs: Long,
        val lookWins: Int,
        val lookPlays: Int,
        val snacksCaught: Int,
        val guessWins: Int,
        val choiceMatches: Int,
        val choiceTotal: Int,
    ) {
        val totalGames: Int get() = tttWins + tttLosses + tttDraws + hideFound + hideEscaped + lookPlays + guessWins + (choiceTotal / 3)
    }

    private fun getMetaInt(key: String): Int = getMeta(key, "0").toIntOrNull() ?: 0
    private fun getMetaLong(key: String): Long = getMeta(key, "0").toLongOrNull() ?: 0L

    fun gameStats(): GameStats = GameStats(
        tttWins = getMetaInt("game_ttt_wins"),
        tttLosses = getMetaInt("game_ttt_losses"),
        tttDraws = getMetaInt("game_ttt_draws"),
        hideFound = getMetaInt("game_hide_found"),
        hideEscaped = getMetaInt("game_hide_escaped"),
        hideBestMs = getMetaLong("game_hide_best_ms"),
        lookWins = getMetaInt("game_look_wins"),
        lookPlays = getMetaInt("game_look_plays"),
        snacksCaught = getMetaInt("game_snacks_caught"),
        guessWins = getMetaInt("game_guess_wins"),
        choiceMatches = getMetaInt("game_choice_matches"),
        choiceTotal = getMetaInt("game_choice_total"),
    )

    /** outcome: "user_win" | "pet_win" | "draw". Returns Pair(updatedStats, coinsEarned). */
    fun recordTicTacToe(outcome: String): Pair<GameStats, Int> {
        val coins = when (outcome) {
            "user_win" -> {
                setMeta("game_ttt_wins", (getMetaInt("game_ttt_wins") + 1).toString())
                12
            }
            "pet_win" -> {
                setMeta("game_ttt_losses", (getMetaInt("game_ttt_losses") + 1).toString())
                4
            }
            else -> {
                setMeta("game_ttt_draws", (getMetaInt("game_ttt_draws") + 1).toString())
                6
            }
        }
        addStarCoins(coins)
        val s = gameStats()
        val msg = when (outcome) {
            "user_win" -> "和主人下了一局井字棋，主人赢了（总战绩 主人${s.tttWins}胜 ${s.tttLosses}负 ${s.tttDraws}平）"
            "pet_win" -> "和主人下了一局井字棋，你赢了（总战绩 主人${s.tttWins}胜 ${s.tttLosses}负 ${s.tttDraws}平）"
            else -> "和主人下了一局井字棋打成平手（总战绩 主人${s.tttWins}胜 ${s.tttLosses}负 ${s.tttDraws}平）"
        }
        logEvent("game", msg)
        return s to coins
    }

    /** Returns Triple(updatedStats, isNewRecord, coinsEarned). */
    fun recordHideSeek(found: Boolean, elapsedMs: Long): Triple<GameStats, Boolean, Int> {
        var isNewRecord = false
        val coins: Int
        if (found) {
            setMeta("game_hide_found", (getMetaInt("game_hide_found") + 1).toString())
            val prevBest = getMetaLong("game_hide_best_ms")
            if (elapsedMs > 0L && (prevBest <= 0L || elapsedMs < prevBest)) {
                setMeta("game_hide_best_ms", elapsedMs.toString())
                isNewRecord = true
            }
            coins = if (isNewRecord) 23 else 15
            val secStr = String.format(Locale.US, "%.1f", elapsedMs / 1000.0)
            logEvent("game", "和主人玩全屏躲猫猫，${secStr}秒就被主人揪出来了${if (isNewRecord) "（破纪录）" else ""}")
        } else {
            setMeta("game_hide_escaped", (getMetaInt("game_hide_escaped") + 1).toString())
            coins = 5
            logEvent("game", "和主人玩全屏躲猫猫，你藏得太好啦，倒计时结束主人都没找到")
        }
        addStarCoins(coins)
        return Triple(gameStats(), isNewRecord, coins)
    }

    /** Returns Pair(updatedStats, coinsEarned). */
    fun recordLookWay(userWon: Boolean): Pair<GameStats, Int> {
        setMeta("game_look_plays", (getMetaInt("game_look_plays") + 1).toString())
        val coins = if (userWon) {
            setMeta("game_look_wins", (getMetaInt("game_look_wins") + 1).toString())
            12
        } else 4
        addStarCoins(coins)
        logEvent("game", if (userWon) "和主人玩「看看这边」，被主人指中方向输掉啦" else "和主人玩「看看这边」，成功骗到主人赢了一局")
        return gameStats() to coins
    }

    /** Records a caught tossed snack; awards +4⭐ every 3 snacks caught. Returns coinsAwarded (0 or 4). */
    fun recordSnackCaught(snackName: String): Int {
        val next = getMetaInt("game_snacks_caught") + 1
        setMeta("game_snacks_caught", next.toString())
        val coins = if (next % 3 == 0) 5 else 0
        if (coins > 0) addStarCoins(coins)
        if (next == 1 || next % 3 == 0) {
            logEvent("game", "在屏幕上跑跳着接住了主人抛来的$snackName（累计接住 $next 颗）")
        }
        return coins
    }

    /** Returns Pair(updatedStats, coinsEarned). */
    fun recordGuessWord(won: Boolean, word: String, petWasGuesser: Boolean): Pair<GameStats, Int> {
        val coins = if (won) {
            setMeta("game_guess_wins", (getMetaInt("game_guess_wins") + 1).toString())
            16
        } else 6
        addStarCoins(coins)
        val cleanW = word.trim().ifBlank { "神秘词" }
        val detail = when {
            petWasGuesser && won -> "和主人玩你问我猜，成功猜中了主人心里想的「$cleanW」"
            petWasGuesser -> "和主人玩你问我猜，没猜出主人想的「$cleanW」"
            won -> "和主人玩你问我猜，主人猜出了我藏的「$cleanW」"
            else -> "和主人玩你问我猜，主人没猜出我藏的「$cleanW」"
        }
        logEvent("game", detail)
        return gameStats() to coins
    }

    /** Records a 3-question chemistry quiz and saves real owner preferences into long-term memory! */
    fun recordChoiceQuiz(matches: Int, total: Int, pickedPreferences: List<String>): Pair<GameStats, Int> {
        setMeta("game_choice_matches", (getMetaInt("game_choice_matches") + matches).toString())
        setMeta("game_choice_total", (getMetaInt("game_choice_total") + total).toString())
        val coins = when {
            matches >= 3 -> 18
            matches == 2 -> 12
            else -> 7
        }
        addStarCoins(coins)
        for (pref in pickedPreferences.take(2)) {
            val clean = pref.trim()
            if (clean.length >= 4) {
                addMemory(text = clean, layer = "preference", scope = "private", felt = "默契二选一记住的", source = "默契二选一")
            }
        }
        logEvent("game", "和主人玩了一轮默契二选一，猜中了 $matches/$total 题")
        return gameStats() to coins
    }

    // ---- Starlight Coins, Two-Story Home Customization, Focus Timer & Daily Diary Journal ----

    private fun ensureInitialCoins() {
        if (getMeta("coins_initialized", "") != "1") {
            setMeta("coins_initialized", "1")
            // Welcome gift (45⭐) + retroactive bonus for any mini-games already played
            val existing = gameStats().totalGames * 8
            val start = (45 + existing).coerceAtMost(180)
            setMeta("star_coins", start.toString())
        }
    }

    fun starCoins(): Int {
        ensureInitialCoins()
        return getMetaInt("star_coins").coerceAtLeast(0)
    }

    fun addStarCoins(delta: Int): Int {
        ensureInitialCoins()
        val next = (getMetaInt("star_coins") + delta).coerceAtLeast(0)
        setMeta("star_coins", next.toString())
        return next
    }

    /** Grants +15⭐ on the first visit to the room each day; returns 0 if already claimed today. */
    fun claimDailyRoomCheckin(): Int {
        ensureInitialCoins()
        val today = todayKey()
        if (getMeta("daily_room_checkin", "") == today) return 0
        setMeta("daily_room_checkin", today)
        addStarCoins(15)
        return 15
    }

    fun focusSessionsCount(): Int = getMetaInt("focus_sessions_count")
    fun focusTotalMinutes(): Int = getMetaInt("focus_total_minutes")

    fun recordFocusCompleted(minutes: Int): Int {
        val m = minutes.coerceIn(1, 120)
        setMeta("focus_sessions_count", (focusSessionsCount() + 1).toString())
        setMeta("focus_total_minutes", (focusTotalMinutes() + m).toString())
        val reward = when {
            m >= 40 -> 40
            m >= 20 -> 25
            m >= 10 -> 16
            else -> 6
        }
        addStarCoins(reward)
        logEvent("focus", "在小家书桌前陪主人完成了 $m 分钟专注番茄钟")
        return reward
    }

    data class DecorCatalogItem(
        val id: String,
        val kind: String, // "theme" | "decor"
        val name: String,
        val icon: String,
        val price: Int,
        val floor: Int, // 0=all, 1=1F, 2=2F
        val desc: String,
    )

    fun decorCatalog(): List<DecorCatalogItem> = listOf(
        // Wall & Wood Themes
        DecorCatalogItem("warm_cream", "theme", "奶油暖木", "🪵", 0, 0, "经典温暖奶油墙与蜂蜜橡木"),
        DecorCatalogItem("starry_lavender", "theme", "星耀梦紫", "🌌", 30, 0, "温柔淡紫星空墙，绝配星耀猫娘"),
        DecorCatalogItem("matcha_forest", "theme", "抹茶森系", "🍵", 30, 0, "治愈浅抹茶墙面与浅胡桃木"),
        DecorCatalogItem("sakura_milk", "theme", "樱花奶昔", "🌸", 35, 0, "柔粉奶霜墙面与温暖樱花木"),
        // 3D Interactive Room Decor
        DecorCatalogItem("fairy_lights", "decor", "暖黄串灯", "✨", 25, 0, "垂挂在两层内墙的柔和呼吸小灯串"),
        DecorCatalogItem("window_plant", "decor", "彩虹多肉盆栽", "🪴", 20, 2, "摆在二楼窗边的三盆圆滚滚小绿植"),
        DecorCatalogItem("star_projector", "decor", "星空投影灯", "🌠", 35, 2, "二楼缓缓旋转的星光灯，点击可换色"),
        DecorCatalogItem("record_player", "decor", "复古黑胶唱机", "💿", 35, 2, "会旋转的黑胶唱机，点了她会跟着哼歌"),
        DecorCatalogItem("arcade_mini", "decor", "迷你街机奖杯角", "🕹️", 40, 1, "发光复古小街机+奖杯，点击看游戏战绩"),
        DecorCatalogItem("cat_tower", "decor", "迷你猫爬架", "🐱", 45, 1, "一楼双层毛绒猫爬架，带摇晃逗猫球"),
    )

    private fun readIdSet(key: String, defaults: Set<String>): MutableSet<String> {
        val raw = getMeta(key, "")
        if (raw.isBlank()) return defaults.toMutableSet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
    }

    private fun writeIdSet(key: String, set: Set<String>) {
        setMeta(key, set.joinToString(","))
    }

    fun ownedThemes(): Set<String> = readIdSet("room_owned_themes", setOf("warm_cream")).apply { add("warm_cream") }
    fun activeTheme(): String = getMeta("room_active_theme", "warm_cream").ifBlank { "warm_cream" }
    fun ownedDecor(): Set<String> = readIdSet("room_owned_decor", emptySet())
    fun activeDecor(): Set<String> = readIdSet("room_active_decor", emptySet())

    // ---- Wearable 3D Character Accessories (mix-and-match across head / face / hand slots!) ----

    data class AccessoryItem(
        val id: String,
        val slot: String, // "head" | "face" | "hand"
        val name: String,
        val icon: String,
        val price: Int,
        val desc: String,
    )

    fun accessoryCatalog(): List<AccessoryItem> = listOf(
        // Headgear
        AccessoryItem("headphones_cat", "head", "星光猫耳耳机", "🎧", 0, "发光猫耳无线耳机，免费新手礼"),
        AccessoryItem("beret_warm", "head", "焦糖贝雷帽", "🥐", 25, "俏皮微斜的法式羊毛贝雷帽+星星胸针"),
        AccessoryItem("crown_star", "head", "星芒小皇冠", "👑", 40, "闪亮宝石迷你小皇冠"),
        AccessoryItem("halo_angel", "head", "星光天使环", "😇", 45, "漂浮在头顶并带环绕小星光的暖金光环"),
        // Eyewear
        AccessoryItem("glasses_round", "face", "复古圆框眼镜", "👓", 0, "精致金丝圆框眼镜，免费新手礼"),
        AccessoryItem("sunglasses_cool", "face", "酷酷渐变墨镜", "🕶️", 25, "高光渐变黑棕墨镜，出门气场拉满"),
        // Handheld props (held in left hand so right hand stays free to knock & wave!)
        AccessoryItem("boba_tea", "hand", "黑糖珍珠奶茶", "🧋", 20, "带黑糖挂壁和珍珠粒的冰奶茶"),
        AccessoryItem("wand_star", "hand", "星耀魔法棒", "🪄", 35, "带丝带与环绕星芒的金色星星魔杖"),
        AccessoryItem("umbrella_pastel", "hand", "晴雨透明小伞", "☂️", 40, "始终稳稳举在头顶的暖杏色透明小伞"),
    )

    fun ownedAccessories(): Set<String> =
        readIdSet("acc_owned", setOf("headphones_cat", "glasses_round")).apply {
            add("headphones_cat")
            add("glasses_round")
        }

    fun activeAccessories(): List<String> {
        val h = getMeta("acc_slot_head", "").trim()
        val f = getMeta("acc_slot_face", "").trim()
        val p = getMeta("acc_slot_hand", "").trim()
        val owned = ownedAccessories()
        return listOf(h, f, p).filter { it.isNotEmpty() && it in owned }
    }

    fun activeAccessoriesCsv(): String = activeAccessories().joinToString(",")

    /** Buys if unowned (using ⭐ Star Coins), otherwise toggles equip/unequip in its slot. */
    fun buyOrToggleAccessory(id: String): Pair<Boolean, String> {
        val item = accessoryCatalog().firstOrNull { it.id == id } ?: return false to "找不到这个配饰"
        val slotKey = "acc_slot_${item.slot}"
        val owned = ownedAccessories().toMutableSet()
        if (id !in owned) {
            val cur = starCoins()
            if (cur < item.price) return false to "星光币不够哦（还差 ${item.price - cur}⭐，去玩几局躲猫猫或签到吧~）"
            addStarCoins(-item.price)
            owned.add(id)
            writeIdSet("acc_owned", owned)
            setMeta(slotKey, id)
            logEvent("accessory", "用星光币解锁并戴上了随身配饰「${item.name}」")
            return true to "已解锁并戴上「${item.name}」✨"
        }
        val currentInSlot = getMeta(slotKey, "").trim()
        return if (currentInSlot == id) {
            setMeta(slotKey, "")
            true to "已摘下「${item.name}」"
        } else {
            setMeta(slotKey, id)
            true to "已戴上「${item.name}」✨"
        }
    }

    fun clearAccessorySlot(slot: String): Pair<Boolean, String> {
        val clean = when (slot) {
            "head", "face", "hand" -> slot
            else -> return false to "无效的配饰槽位"
        }
        val key = "acc_slot_$clean"
        if (getMeta(key, "").isBlank()) return true to ""
        setMeta(key, "")
        val label = when (clean) {
            "head" -> "头饰"
            "face" -> "眼镜"
            else -> "手持配饰"
        }
        return true to "已摘下$label"
    }

    fun clearAccessories(): Pair<Boolean, String> {
        val hadAny = activeAccessories().isNotEmpty()
        setMeta("acc_slot_head", "")
        setMeta("acc_slot_face", "")
        setMeta("acc_slot_hand", "")
        return true to if (hadAny) "已摘下全部随身配饰" else "当前未佩戴任何配饰"
    }

    fun accessoriesStateJson(): JSONObject {
        val owned = ownedAccessories()
        val active = activeAccessories().toSet()
        val arr = JSONArray()
        for (it in accessoryCatalog()) {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("slot", it.slot)
                    .put("name", it.name)
                    .put("icon", it.icon)
                    .put("price", it.price)
                    .put("desc", it.desc)
                    .put("owned", it.id in owned)
                    .put("active", it.id in active),
            )
        }
        return JSONObject()
            .put("coins", starCoins())
            .put("active", JSONArray(active.toList()))
            .put("items", arr)
    }

    /** Returns Pair(ok, message). Buys if unowned, otherwise equips/toggles. */
    fun buyOrToggleRoomItem(id: String): Pair<Boolean, String> {
        val item = decorCatalog().firstOrNull { it.id == id } ?: return false to "找不到这个装饰"
        if (item.kind == "theme") {
            val owned = ownedThemes().toMutableSet()
            if (id !in owned) {
                val cur = starCoins()
                if (cur < item.price) return false to "星光币不够哦（还差 ${item.price - cur}⭐，去玩几局小游戏吧~）"
                addStarCoins(-item.price)
                owned.add(id)
                writeIdSet("room_owned_themes", owned)
                setMeta("room_active_theme", id)
                logEvent("room", "用星光币给小家换上了「${item.name}」主题壁纸")
                return true to "已解锁并换上「${item.name}」✨"
            }
            setMeta("room_active_theme", id)
            return true to "已切换到「${item.name}」主题"
        } else {
            val owned = ownedDecor().toMutableSet()
            val active = activeDecor().toMutableSet()
            if (id !in owned) {
                val cur = starCoins()
                if (cur < item.price) return false to "星光币不够哦（还差 ${item.price - cur}⭐，去玩几局小游戏吧~）"
                addStarCoins(-item.price)
                owned.add(id)
                active.add(id)
                writeIdSet("room_owned_decor", owned)
                writeIdSet("room_active_decor", active)
                logEvent("room", "用星光币买下了「${item.name}」摆进小家")
                return true to "买下并摆好了「${item.name}」✨"
            }
            return if (id in active) {
                active.remove(id)
                writeIdSet("room_active_decor", active)
                true to "已暂时收起「${item.name}」"
            } else {
                active.add(id)
                writeIdSet("room_active_decor", active)
                true to "已把「${item.name}」摆回屋里"
            }
        }
    }

    fun roomShopStateJson(): JSONObject {
        val ownedT = ownedThemes()
        val actT = activeTheme()
        val ownedD = ownedDecor()
        val actD = activeDecor()
        val itemsArr = JSONArray()
        for (it in decorCatalog()) {
            val isOwned = if (it.kind == "theme") it.id in ownedT else it.id in ownedD
            val isActive = if (it.kind == "theme") it.id == actT else it.id in actD
            itemsArr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("kind", it.kind)
                    .put("name", it.name)
                    .put("icon", it.icon)
                    .put("price", it.price)
                    .put("floor", it.floor)
                    .put("desc", it.desc)
                    .put("owned", isOwned)
                    .put("active", isActive),
            )
        }
        val gs = gameStats()
        return JSONObject().apply {
            put("coins", starCoins())
            put("activeTheme", actT)
            put("activeDecor", JSONArray(actD.toList()))
            put("items", itemsArr)
            put("focusCount", focusSessionsCount())
            put("focusMinutes", focusTotalMinutes())
            put(
                "games",
                JSONObject()
                    .put("tttWins", gs.tttWins)
                    .put("tttLosses", gs.tttLosses)
                    .put("tttDraws", gs.tttDraws)
                    .put("hideFound", gs.hideFound)
                    .put("hideEscaped", gs.hideEscaped)
                    .put("hideBestMs", gs.hideBestMs)
                    .put("lookWins", gs.lookWins)
                    .put("lookPlays", gs.lookPlays)
                    .put("snacksCaught", gs.snacksCaught)
                    .put("guessWins", gs.guessWins)
                    .put("choiceMatches", gs.choiceMatches)
                    .put("choiceTotal", gs.choiceTotal),
            )
        }
    }

    // ---- Daily Companion Diary (stored as JSON array in meta["room_diaries_json"], newest first, max 21 days) ----

    fun diaryEntriesJson(): JSONArray {
        val raw = getMeta("room_diaries_json", "")
        if (raw.isBlank()) return JSONArray()
        return runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
    }

    fun saveDiaryEntry(title: String, body: String, moodTag: String): JSONArray {
        val dayKey = todayKey()
        val dayLabel = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date())
        val cur = diaryEntriesJson()
        val next = JSONArray()
        next.put(
            JSONObject()
                .put("dayKey", dayKey)
                .put("dateLabel", dayLabel)
                .put("title", title.trim().ifBlank { "今天的小窝手账" })
                .put("body", body.trim())
                .put("mood", moodTag.trim().ifBlank { "☀️" })
                .put("updatedAt", System.currentTimeMillis()),
        )
        for (i in 0 until cur.length()) {
            val obj = cur.optJSONObject(i) ?: continue
            if (obj.optString("dayKey") == dayKey) continue
            if (next.length() < 21) next.put(obj)
        }
        setMeta("room_diaries_json", next.toString())
        return next
    }

    fun todayHighlightsList(): List<String> {
        val events = recentEvents(limit = 16, withinMs = 20L * 3600_000L)
        val out = mutableListOf<String>()
        val seen = HashSet<String>()
        for (ev in events.reversed()) {
            val line = ev.detail.trim()
            if (line.isNotEmpty() && seen.add(line) && out.size < 8) {
                out.add(line)
            }
        }
        return out
    }

    /** One-line summary injected into Brain system prompt when games have been played. */
    fun gameSummaryPromptLine(): String {
        val s = gameStats()
        if (s.totalGames == 0) return ""
        val parts = mutableListOf<String>()
        if (s.tttWins + s.tttLosses + s.tttDraws > 0) {
            parts.add("井字棋（主人${s.tttWins}胜/你${s.tttLosses}胜/${s.tttDraws}平）")
        }
        if (s.hideFound + s.hideEscaped > 0) {
            val best = if (s.hideBestMs > 0L) String.format(Locale.US, "，最快%.1f秒被抓", s.hideBestMs / 1000.0) else ""
            parts.add("躲猫猫（被找到${s.hideFound}次/藏赢${s.hideEscaped}次$best）")
        }
        if (s.lookPlays > 0) {
            parts.add("看看这边（主人赢${s.lookWins}/${s.lookPlays}局）")
        }
        if (s.snacksCaught > 0) {
            parts.add("抛零食（接住${s.snacksCaught}颗）")
        }
        if (s.guessWins > 0) {
            parts.add("你问我猜（猜中${s.guessWins}次）")
        }
        if (s.choiceTotal > 0) {
            parts.add("默契二选一（累计猜中${s.choiceMatches}/${s.choiceTotal}题）")
        }
        return "你们一起玩过的小游戏战绩：${parts.joinToString("；")}。"
    }
}
