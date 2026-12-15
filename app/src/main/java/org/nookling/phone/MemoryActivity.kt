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
                put("notebook", NotebookEngine.exportNotebookStateJson(store, prefs.herName))
                put("habits", RapportStore.exportHabitsJson(store))
                put("activeCompanionStyle", RapportStore.activeCompanionStyle(store))
            }.toString()
        }

        @JavascriptInterface
        fun updateHabit(id: String, newLabel: String, newValue: String) = runOnUiThread {
            val store = MemoryStore.get(this@MemoryActivity)
            RapportStore.updateHabitLabel(store, id, newLabel, newValue.ifBlank { null })
            pushRefresh()
        }

        @JavascriptInterface
        fun deleteHabit(id: String) = runOnUiThread {
            RapportStore.removeHabit(MemoryStore.get(this@MemoryActivity), id)
            pushRefresh()
        }

        @JavascriptInterface
        fun setRememberedCompanionStyle(styleId: String) = runOnUiThread {
            val store = MemoryStore.get(this@MemoryActivity)
            if (styleId.isBlank()) {
                RapportStore.removeHabit(store, "companion_pref")
            } else {
                RapportStore.rememberCompanionStyle(store, styleId)
            }
            pushRefresh()
        }

        @JavascriptInterface
        fun getNotebook(): String =
            NotebookEngine.exportNotebookStateJson(MemoryStore.get(this@MemoryActivity), prefs.herName).toString()

        @JavascriptInterface
        fun addNote(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                val store = MemoryStore.get(this@MemoryActivity)
                val whenTxt = j.optString("whenLabel", "").trim()
                val parsed = if (whenTxt.isNotBlank()) NotebookEngine.parseChineseTimeSpec(whenTxt) else null
                store.addNote(
                    page = j.optString("page", "user"),
                    text = j.optString("text", ""),
                    detail = j.optString("detail", ""),
                    source = "小本子手写",
                    whenLabel = whenTxt,
                    happensAt = parsed?.happensAtMs,
                    followUpAfter = parsed?.followUpAfterMs,
                    manualEdit = true,
                    createLinkedThread = parsed != null,
                )
                pushRefresh()
            }
        }

        @JavascriptInterface
        fun updateNote(jsonStr: String) = runOnUiThread {
            runCatching {
                val j = JSONObject(jsonStr)
                val store = MemoryStore.get(this@MemoryActivity)
                val id = j.getLong("id")
                if (j.optBoolean("acceptInvite", false)) {
                    NotebookEngine.acceptPendingInvite(store, id)
                } else {
                    val hasWhen = j.has("whenLabel")
                    val whenTxt = if (hasWhen) j.optString("whenLabel", "").trim() else null
                    val clearSched = j.optBoolean("clearSchedule", false) || (hasWhen && whenTxt.isNullOrBlank())
                    val parsed = if (!clearSched && !whenTxt.isNullOrBlank()) NotebookEngine.parseChineseTimeSpec(whenTxt) else null
                    store.updateNote(
                        id = id,
                        page = if (j.has("page")) j.optString("page") else null,
                        text = if (j.has("text")) j.optString("text") else null,
                        detail = if (j.has("detail")) j.optString("detail") else null,
                        status = if (j.has("status")) j.optString("status") else null,
                        whenLabel = whenTxt,
                        happensAt = parsed?.happensAtMs,
                        followUpAfter = parsed?.followUpAfterMs,
                        clearSchedule = clearSched,
                        resetAskState = j.optBoolean("resetAskState", false) || (parsed != null),
                        outcome = if (j.has("outcome")) j.optString("outcome") else null,
                        feeling = if (j.has("feeling")) j.optString("feeling") else null,
                        historyEntry = j.optString("historyEntry", ""),
                        manualEdit = true,
                    )
                }
                pushRefresh()
            }
        }

        @JavascriptInterface
        fun deleteNote(id: Long) = runOnUiThread {
            MemoryStore.get(this@MemoryActivity).deleteNote(id)
            pushRefresh()
        }

        @JavascriptInterface
        fun startHerPlan(planId: String) = runOnUiThread {
            NotebookEngine.startHerPlan(MemoryStore.get(this@MemoryActivity), planId.ifBlank { NotebookEngine.PLAN_WHALE_BOOKMARK })
            pushRefresh()
        }

        @JavascriptInterface
        fun advanceHerPlan(planId: String) = runOnUiThread {
            LivingPlanEngine.advancePlanOneSoloStep(MemoryStore.get(this@MemoryActivity), planId)
            pushRefresh()
        }

        @JavascriptInterface
        fun setPlanColor(planId: String, colorId: String) = runOnUiThread {
            LivingPlanEngine.setPlanColor(MemoryStore.get(this@MemoryActivity), planId, colorId)
            pushRefresh()
        }

        @JavascriptInterface
        fun nameWhaleBookmark(customName: String) = runOnUiThread {
            val ks = LivingPlanEngine.nameWhaleBookmark(MemoryStore.get(this@MemoryActivity), customName)
            if (ks != null) {
                Toast.makeText(this@MemoryActivity, "书签取名「${ks.customName}」并收进小屋纪念品啦 🔖", Toast.LENGTH_SHORT).show()
            }
            pushRefresh()
        }

        @JavascriptInterface
        fun answerShare(shareId: String, optionId: String) = runOnUiThread {
            val fb = LivingPlanEngine.answerShare(this@MemoryActivity, MemoryStore.get(this@MemoryActivity), shareId, optionId)
            if (fb.isNotBlank()) Toast.makeText(this@MemoryActivity, fb, Toast.LENGTH_SHORT).show()
            pushRefresh()
        }

        @JavascriptInterface
        fun proposePlanInvite(planId: String) = runOnUiThread {
            val store = MemoryStore.get(this@MemoryActivity)
            val spec = NotebookEngine.HER_PLANS.firstOrNull { it.id == planId } ?: NotebookEngine.HER_PLANS.first()
            NotebookEngine.proposeSharedIdea(store, spec.inviteProposal, source = "小屋计划")
            pushRefresh()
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
