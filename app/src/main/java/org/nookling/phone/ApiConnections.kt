package org.nookling.phone

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ApiConnection(
    val id: String,
    val provider: String, // openai | deepseek | claude | gemini | openrouter | siliconflow | ollama | custom
    val protocol: String, // openai | anthropic
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val supportsVision: Boolean,
) {
    fun toJson(maskKey: Boolean = false): JSONObject = JSONObject().apply {
        put("id", id)
        put("provider", provider)
        put("protocol", protocol)
        put("name", name)
        put("baseUrl", baseUrl)
        put("apiKey", if (maskKey) mask(apiKey) else apiKey)
        put("hasKey", apiKey.isNotBlank())
        put("model", model)
        put("supportsVision", supportsVision)
    }

    companion object {
        const val PROTOCOL_OPENAI = "openai"
        const val PROTOCOL_ANTHROPIC = "anthropic"

        fun fromJson(obj: JSONObject): ApiConnection = ApiConnection(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString().take(8) },
            provider = obj.optString("provider", "openai").ifBlank { "openai" },
            protocol = obj.optString("protocol", PROTOCOL_OPENAI).let {
                if (it == PROTOCOL_ANTHROPIC) PROTOCOL_ANTHROPIC else PROTOCOL_OPENAI
            },
            name = obj.optString("name", "未命名连接").ifBlank { "未命名连接" },
            baseUrl = obj.optString("baseUrl", "").trim().trimEnd('/'),
            apiKey = obj.optString("apiKey", "").trim(),
            model = obj.optString("model", "").trim(),
            supportsVision = obj.optBoolean("supportsVision", true),
        )

        fun mask(key: String): String {
            val k = key.trim()
            if (k.isEmpty()) return ""
            if (k.length <= 10) return "••••••"
            return "${k.take(6)}••••${k.takeLast(4)}"
        }
    }
}

/**
 * Helper for serializing, migrating, and selecting multiple user-added API connections
 * (OpenAI, DeepSeek, Claude, Gemini, OpenRouter, SiliconFlow, Ollama, custom).
 */
object ApiConnections {

    fun list(prefs: Prefs): List<ApiConnection> {
        migrateLegacyIfNeeded(prefs)
        val raw = prefs.connectionsJson
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(ApiConnection.fromJson(it)) }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAll(prefs: Prefs, items: List<ApiConnection>) {
        val arr = JSONArray()
        for (item in items) arr.put(item.toJson(maskKey = false))
        prefs.connectionsJson = arr.toString()

        // Ensure active IDs still point to existing connections
        val ids = items.map { it.id }.toSet()
        if (prefs.activeChatConnId !in ids) {
            prefs.activeChatConnId = items.firstOrNull()?.id ?: ""
        }
        if (prefs.activeVisionConnId.isNotBlank() && prefs.activeVisionConnId !in ids) {
            prefs.activeVisionConnId = ""
        }
    }

    fun upsert(prefs: Prefs, incoming: ApiConnection, keepExistingKeyIfBlank: Boolean = false): ApiConnection {
        val items = list(prefs).toMutableList()
        val idx = items.indexOfFirst { it.id == incoming.id }
        val finalConn = if (idx >= 0) {
            val old = items[idx]
            val key = if (keepExistingKeyIfBlank && incoming.apiKey.isBlank()) old.apiKey else incoming.apiKey
            incoming.copy(apiKey = key).also { items[idx] = it }
        } else {
            val created = incoming.copy(id = incoming.id.ifBlank { UUID.randomUUID().toString().take(8) })
            items.add(created)
            created
        }
        saveAll(prefs, items)
        if (prefs.activeChatConnId.isBlank()) {
            prefs.activeChatConnId = finalConn.id
        }
        return finalConn
    }

    fun delete(prefs: Prefs, id: String) {
        val next = list(prefs).filterNot { it.id == id }
        saveAll(prefs, next)
    }

    fun activeChat(prefs: Prefs): ApiConnection? {
        val items = list(prefs)
        if (items.isEmpty()) return null
        return items.firstOrNull { it.id == prefs.activeChatConnId } ?: items.first()
    }

    fun activeVision(prefs: Prefs): ApiConnection? {
        val items = list(prefs)
        if (items.isEmpty()) return null
        val explicit = prefs.activeVisionConnId.takeIf { it.isNotBlank() }?.let { id -> items.firstOrNull { it.id == id } }
        if (explicit != null) return explicit
        val chat = activeChat(prefs)
        if (chat != null && chat.supportsVision) return chat
        return items.firstOrNull { it.supportsVision } ?: chat
    }

    fun hasUsableApi(prefs: Prefs): Boolean {
        val c = activeChat(prefs) ?: return false
        return c.baseUrl.isNotBlank() && c.model.isNotBlank() && (c.apiKey.isNotBlank() || c.provider == "ollama")
    }

    private fun migrateLegacyIfNeeded(prefs: Prefs) {
        if (prefs.connectionsJson.isNotBlank()) return
        val oldKey = prefs.legacyApiKey
        val oldUrl = prefs.legacyApiBaseUrl
        val oldModel = prefs.legacyApiModel
        if (oldKey.isBlank()) return
        val migrated = ApiConnection(
            id = "migrated1",
            provider = guessProvider(oldUrl),
            protocol = if ("anthropic.com" in oldUrl.lowercase()) ApiConnection.PROTOCOL_ANTHROPIC else ApiConnection.PROTOCOL_OPENAI,
            name = "默认连接",
            baseUrl = oldUrl,
            apiKey = oldKey,
            model = oldModel.ifBlank { "gpt-4o-mini" },
            supportsVision = true,
        )
        saveAll(prefs, listOf(migrated))
        prefs.activeChatConnId = migrated.id
    }

    private fun guessProvider(url: String): String {
        val u = url.lowercase()
        return when {
            "deepseek" in u -> "deepseek"
            "anthropic" in u -> "claude"
            "generativelanguage.googleapis" in u -> "gemini"
            "openrouter" in u -> "openrouter"
            "siliconflow" in u -> "siliconflow"
            "127.0.0.1" in u || "localhost" in u || ":11434" in u -> "ollama"
            "openai.com" in u -> "openai"
            else -> "custom"
        }
    }
}
