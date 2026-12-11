package org.nookling.phone

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class VisitCard(
    val kind: String, // "card" | "note"
    val herName: String,
    val ownerName: String,
    val publicPersona: String,
    val publicMemories: List<String>,
    val note: String = "",
    val gift: String = "",
)

/**
 * Privacy-first two-person visiting protocol (server-free MVP via compact shareable codes,
 * ready to plug straight into a future lightweight relay server).
 *
 * Strictly exports ONLY public info (her name, short persona, public-scoped memories, visit note/gift) —
 * NEVER exports API keys or private memories.
 */
object VisitManager {

    private const val PREFIX = "NOOKLING-VISIT:"

    fun exportMyCard(context: Context): String {
        val prefs = Prefs(context)
        val store = MemoryStore.get(context)
        val pubs = store.recentMemories(limit = 5, publicOnly = true).map { it.text }
        val json = JSONObject().apply {
            put("v", 1)
            put("kind", "card")
            put("her", prefs.herName)
            put("owner", prefs.ownerName)
            put("persona", prefs.persona.take(180))
            put("mems", JSONArray(pubs))
        }.toString()
        return PREFIX + Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun exportReturnNote(context: Context, note: String, gift: String): String {
        val prefs = Prefs(context)
        val json = JSONObject().apply {
            put("v", 1)
            put("kind", "note")
            put("her", prefs.herName)
            put("owner", prefs.ownerName)
            put("persona", prefs.persona.take(120))
            put("note", note.take(120))
            put("gift", gift.take(30))
        }.toString()
        return PREFIX + Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun parse(raw: String): VisitCard? {
        val trimmed = raw.trim()
        val payload = if (trimmed.contains(PREFIX)) trimmed.substringAfter(PREFIX).trim().substringBefore(" ") else trimmed
        return try {
            val decoded = String(Base64.decode(payload, Base64.DEFAULT), Charsets.UTF_8)
            val obj = JSONObject(decoded)
            val memsArr = obj.optJSONArray("mems")
            val mems = mutableListOf<String>()
            if (memsArr != null) {
                for (i in 0 until memsArr.length()) {
                    val s = memsArr.optString(i)
                    if (s.isNotBlank()) mems.add(s)
                }
            }
            VisitCard(
                kind = obj.optString("kind", "card"),
                herName = obj.optString("her", "小窝").ifBlank { "小窝" },
                ownerName = obj.optString("owner", "朋友").ifBlank { "朋友" },
                publicPersona = obj.optString("persona", ""),
                publicMemories = mems,
                note = obj.optString("note", ""),
                gift = obj.optString("gift", ""),
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Records an incoming visit note left by a friend's companion. */
    fun receiveIncomingNote(context: Context, card: VisitCard): String {
        val store = MemoryStore.get(context)
        val prefs = Prefs(context)
        val who = "${card.ownerName}家的${card.herName}"
        val summary = buildString {
            append(who).append("来小盒子串门了")
            if (card.gift.isNotBlank()) append("，带了「").append(card.gift).append("」")
            if (card.note.isNotBlank()) append("，留纸条说：「").append(card.note).append("」")
        }
        store.addVisit(who, "in", summary, card.gift)
        store.addMemory(summary, layer = "experience", scope = "public", felt = "挺开心的", source = "朋友来访")
        prefs.lastVisitorBanner = if (card.gift.isNotBlank()) "$who 送来「${card.gift}」" else "$who 来串过门"
        return summary
    }
}
