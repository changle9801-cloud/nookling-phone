package org.nookling.phone

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Visible Memory book activity (assets/web/memory.html), modeled after desktop Nookling's 记忆 page:
 * browse recent memories by layer/feeling/faded/public scope, edit/pin/delete, manually add one,
 * export backup JSON, or tap "整理" to distill recent chats into new memories.
 */
class MemoryActivity : Activity() {

    private lateinit var prefs: Prefs
    private var web: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        darkBarIcons(this)
        val v = Pages.webView(this, Bridge(), seeThrough = false) { recreate() }
        setContentView(v)
        web = v
        v.loadUrl(Pages.MEMORY)
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
        web?.resumeTimers()
        PetService.inApp(true)
        pushRefresh()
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

    private fun pushRefresh() {
        web?.evaluateJavascript("window.nooklingMemory&&window.nooklingMemory.refresh()", null)
    }

    inner class Bridge {
        @JavascriptInterface
        fun close() = runOnUiThread { finish() }

        @JavascriptInterface
        fun getMemories(): String {
            val store = MemoryStore.get(this@MemoryActivity)
            store.fadeOldExperiences(prefs.ownerName)
            val rows = store.listMemories(status = "", limit = 300)
            val arr = JSONArray()
            for (m in rows) arr.put(m.toJson())
            return JSONObject().apply {
                put("herName", prefs.herName)
                put("memories", arr)
                put("stats", store.memoryStats())
            }.toString()
        }

        @JavascriptInterface
        fun addMemory(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                MemoryStore.get(this@MemoryActivity).addMemory(
                    text = j.optString("text"),
                    layer = j.optString("layer", "knowledge"),
                    scope = j.optString("scope", "private"),
                    felt = j.optString("felt", ""),
                    source = "主人写下",
                    importance = if (j.optBoolean("pinned")) 3 else 2,
                    pinned = j.optBoolean("pinned", false),
                )
                pushRefresh()
            }
        }

        @JavascriptInterface
        fun updateMemory(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                val id = j.getLong("id")
                MemoryStore.get(this@MemoryActivity).updateMemory(
                    id = id,
                    text = if (j.has("text")) j.optString("text") else null,
                    layer = if (j.has("layer")) j.optString("layer") else null,
                    scope = if (j.has("scope")) j.optString("scope") else null,
                    felt = if (j.has("felt")) j.optString("felt") else null,
                    pinned = if (j.has("pinned")) j.optBoolean("pinned") else null,
                    status = if (j.has("status")) j.optString("status") else null,
                    clearFade = j.optBoolean("clearFade", false),
                )
                pushRefresh()
            }
        }

        @JavascriptInterface
        fun deleteMemory(id: Long) = runOnUiThread {
            MemoryStore.get(this@MemoryActivity).deleteMemory(id)
            pushRefresh()
        }

        @JavascriptInterface
        fun tidyNow() = runOnUiThread {
            Brain.tidyRecentChats(this@MemoryActivity) { ok, msg, _ ->
                val q = JSONObject.quote(msg)
                web?.evaluateJavascript("window.nooklingMemory&&window.nooklingMemory.onTidyDone($ok,$q)", null)
            }
        }

        @JavascriptInterface
        fun exportMemories() = runOnUiThread {
            val json = MemoryStore.get(this@MemoryActivity).exportMemoriesJson()
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("小窝记忆备份", json))
            Toast.makeText(this@MemoryActivity, "已把全部记忆 JSON 复制到剪贴板", Toast.LENGTH_LONG).show()
        }
    }
}
