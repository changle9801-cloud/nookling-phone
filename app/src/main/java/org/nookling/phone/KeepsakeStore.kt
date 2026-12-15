package org.nookling.phone

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Module 08 · Room Keepsakes ("小屋里的纪念品").
 *
 * Design guarantees:
 *  - Stored in its own dedicated private meta key ("keepsakes_json"), strictly separate from shop themes & roomDecor
 *    so switching themes or restarting NEVER loses keepsakes!
 *  - Strict `sourceKey` deduplication: the same real-life experience NEVER creates duplicate keepsakes across restarts or reopens.
 *  - Only minted from REAL experiences (named whale bookmark, first meet, first Tic-Tac-Toe win, first focus session,
 *    or a completed note with a real user-provided outcome).
 *  - Supports stowing & bringing back ("desk" / "in_book" / "stowed") without losing memory text.
 *  - Privacy Scrub: deleting a linked note permanently scrubs private memoryText & customName from the keepsake while
 *    optionally leaving a clean blank physical object in the room — clicking it NEVER brings back the deleted note text!
 *  - Strictly local on device — NEVER included in VisitManager Visit Cards or Return Notes!
 */
data class KeepsakeItem(
    val id: String,
    val sourceKey: String,
    val kind: String, // "bookmark" | "first_meet" | "chess_board" | "focus_lamp" | "project_frame"
    val title: String,
    val customName: String,
    val memoryText: String,
    val color: String,
    val placement: String, // "desk" | "in_book" | "stowed"
    val linkedNoteId: Long?,
    val textCleared: Boolean,
    val createdAt: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("sourceKey", sourceKey)
        put("kind", kind)
        put("title", title)
        put("customName", customName)
        put("memoryText", memoryText)
        put("color", color)
        put("colorHex", LivingPlanEngine.colorHex(color.ifBlank { "sky_blue" }))
        put("placement", placement)
        if (linkedNoteId != null) put("linkedNoteId", linkedNoteId)
        put("textCleared", textCleared)
        put("createdAt", createdAt)
    }
}

object KeepsakeStore {

    private const val META_KEEPSAKES = "keepsakes_json"

    const val KIND_BOOKMARK = "bookmark"
    const val KIND_FIRST_MEET = "first_meet"
    const val KIND_CHESS = "chess_board"
    const val KIND_FOCUS_LAMP = "focus_lamp"
    const val KIND_PROJECT_FRAME = "project_frame"

    const val PLACE_DESK = "desk"
    const val PLACE_IN_BOOK = "in_book"
    const val PLACE_STOWED = "stowed"

    fun loadAll(store: MemoryStore): MutableList<KeepsakeItem> {
        val raw = store.getMeta(META_KEEPSAKES, "")
        val out = mutableListOf<KeepsakeItem>()
        if (raw.isBlank()) return out
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val sk = o.optString("sourceKey")
                if (id.isBlank() || sk.isBlank()) continue
                out.add(
                    KeepsakeItem(
                        id = id,
                        sourceKey = sk,
                        kind = o.optString("kind", KIND_BOOKMARK),
                        title = o.optString("title", "纪念品"),
                        customName = o.optString("customName", ""),
                        memoryText = o.optString("memoryText", ""),
                        color = o.optString("color", "sky_blue"),
                        placement = o.optString("placement", PLACE_DESK),
                        linkedNoteId = if (o.has("linkedNoteId") && !o.isNull("linkedNoteId")) o.optLong("linkedNoteId") else null,
                        textCleared = o.optBoolean("textCleared", false),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    ),
                )
            }
        }
        return out
    }

    private fun saveAll(store: MemoryStore, list: List<KeepsakeItem>) {
        // Deduplicate by sourceKey defensively on every save
        val seen = HashSet<String>()
        val arr = JSONArray()
        for (item in list) {
            if (!seen.add(item.sourceKey)) continue
            arr.put(item.toJson())
        }
        store.setMeta(META_KEEPSAKES, arr.toString())
    }

    /** Idempotent mint: same [sourceKey] ALWAYS produces at most ONE keepsake across themes, restarts, and reopens! */
    fun mintOnce(
        store: MemoryStore,
        sourceKey: String,
        kind: String,
        title: String,
        customName: String = "",
        memoryText: String = "",
        color: String = "sky_blue",
        linkedNoteId: Long? = null,
        placement: String = PLACE_DESK,
    ): KeepsakeItem {
        val list = loadAll(store)
        val existingIdx = list.indexOfFirst { it.sourceKey == sourceKey }
        if (existingIdx >= 0) {
            val cur = list[existingIdx]
            // Allow updating name/color on the existing bookmark if not scrubbed
            if (kind == KIND_BOOKMARK && customName.isNotBlank() && !cur.textCleared) {
                val updated = cur.copy(
                    title = title,
                    customName = customName,
                    memoryText = memoryText,
                    color = color,
                    linkedNoteId = linkedNoteId ?: cur.linkedNoteId,
                )
                list[existingIdx] = updated
                saveAll(store, list)
                return updated
            }
            return cur
        }
        val item = KeepsakeItem(
            id = "ks_${kind}_${System.currentTimeMillis() % 1000000}",
            sourceKey = sourceKey,
            kind = kind,
            title = title,
            customName = customName,
            memoryText = memoryText,
            color = color,
            placement = placement,
            linkedNoteId = linkedNoteId,
            textCleared = false,
            createdAt = System.currentTimeMillis(),
        )
        list.add(0, item)
        saveAll(store, list)
        return item
    }

    /** Automatically checks real milestones and mints eligible keepsakes (strictly real events only, idempotent!). */
    fun syncRealMilestones(store: MemoryStore, herName: String) {
        val fmt = SimpleDateFormat("M月d日", Locale.CHINA)

        // 1. First Meet Card (once user has opened the app or chatted at least once)
        val firstMsgAt = store.recentMessages(1).firstOrNull()?.at ?: System.currentTimeMillis()
        mintOnce(
            store = store,
            sourceKey = "milestone:first_meet",
            kind = KIND_FIRST_MEET,
            title = "💌 初遇卡片",
            memoryText = "${fmt.format(Date(firstMsgAt))}，和「$herName」在两层小窝里第一次见面的纪念卡。",
            placement = PLACE_DESK,
        )

        // 2. First Tic-Tac-Toe Win Chess Record (ONLY if tttWins > 0!)
        val gs = store.gameStats()
        if (gs.tttWins > 0) {
            mintOnce(
                store = store,
                sourceKey = "milestone:first_ttt_win",
                kind = KIND_CHESS,
                title = "⭕ 第一盘获胜的棋谱",
                memoryText = "一起在手机屏幕上下的井字棋，珍藏下赢得第一盘的那张手绘棋谱（累计胜 ${gs.tttWins} 局）。",
                placement = PLACE_DESK,
            )
        }

        // 3. Shared Focus Desk Lamp (ONLY if focusSessions > 0!)
        val focusCnt = store.focusSessionsCount()
        val focusMins = store.focusTotalMinutes()
        if (focusCnt > 0) {
            mintOnce(
                store = store,
                sourceKey = "milestone:first_focus",
                kind = KIND_FOCUS_LAMP,
                title = "🏮 一起专注过的台灯",
                memoryText = "一起安静专注过的暖光小台灯（已陪你专注 $focusCnt 次，共 $focusMins 分钟）。",
                placement = PLACE_DESK,
            )
        }

        // 4. Completed Important Note / Project Photo Frame (ONLY for notes completed with a real outcome!)
        val doneNotes = store.listNotes(status = "done", limit = 30)
            .filter { it.outcome.isNotBlank() && it.planId.isBlank() }
        for (n in doneNotes.take(3)) {
            mintOnce(
                store = store,
                sourceKey = "note_done:${n.id}",
                kind = KIND_PROJECT_FRAME,
                title = "🖼️ 完成心愿的小相框",
                customName = n.text.take(16),
                memoryText = "「${n.text}」完成啦——你亲口说：${n.outcome}",
                linkedNoteId = n.id,
                placement = PLACE_DESK,
            )
        }
    }

    /** Moves keepsake between "desk", "in_book" (bookmark), and "stowed" — stowing NEVER loses its memory! */
    fun setPlacement(store: MemoryStore, id: String, placement: String): Boolean {
        val valid = when (placement) {
            PLACE_DESK, PLACE_IN_BOOK, PLACE_STOWED -> placement
            else -> return false
        }
        val list = loadAll(store)
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return false
        list[idx] = list[idx].copy(placement = valid)
        saveAll(store, list)
        return true
    }

    fun updateBookmarkColor(store: MemoryStore, colorId: String) {
        val list = loadAll(store)
        var changed = false
        for (i in list.indices) {
            val k = list[i]
            if (k.kind == KIND_BOOKMARK) {
                val colZh = LivingPlanEngine.colorName(colorId)
                val nextMem = if (k.textCleared) "" else "画好的${colZh}鲸鱼书签，我们一起给它取名叫「${k.customName}」。"
                list[i] = k.copy(color = colorId, memoryText = nextMem)
                changed = true
            }
        }
        if (changed) saveAll(store, list)
    }

    /**
     * Privacy Scrub (08 bullet 3):
     * When a linked note is deleted, permanently clear private text & name on the keepsake
     * while preserving the clean blank physical object in the room!
     */
    fun scrubForDeletedNote(store: MemoryStore, deletedNoteId: Long) {
        val list = loadAll(store)
        var changed = false
        for (i in list.indices) {
            val k = list[i]
            if (k.linkedNoteId == deletedNoteId) {
                val blankTitle = when (k.kind) {
                    KIND_BOOKMARK -> "🔖 空白鲸鱼书签"
                    KIND_PROJECT_FRAME -> "🖼️ 空白纪念相框"
                    else -> "📦 空白纪念物件"
                }
                list[i] = k.copy(
                    title = blankTitle,
                    customName = "",
                    memoryText = "",
                    linkedNoteId = null,
                    textCleared = true,
                )
                changed = true
            }
        }
        if (changed) saveAll(store, list)
    }

    fun exportJson(store: MemoryStore, herName: String): JSONArray {
        syncRealMilestones(store, herName)
        val arr = JSONArray()
        for (k in loadAll(store)) arr.put(k.toJson())
        return arr
    }
}
