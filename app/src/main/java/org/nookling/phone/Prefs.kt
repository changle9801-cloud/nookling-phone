package org.nookling.phone

import android.content.Context

/**
 * Local device settings: appearance mode (occasional edge peek / hidden / always), allowed screen edges,
 * eye-screenshot switch, app-awareness switch, character card, and direct BYOK OpenAI-compatible API config.
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("pet", Context.MODE_PRIVATE)

    var size: String
        get() = sp.getString("size", SIZE_MEDIUM) ?: SIZE_MEDIUM
        set(v) = sp.edit().putString("size", v).apply()

    /** Manual visibility state for always-on mode, or whether overlay companion service is active. */
    var shown: Boolean
        get() = sp.getBoolean("shown", true)
        set(v) = sp.edit().putBoolean("shown", v).apply()

    /** occasional: hidden normally, peeks from edges now and then; hidden: manual only; always: stays on screen. */
    var appearanceMode: String
        get() = sp.getString("appearance_mode", MODE_OCCASIONAL) ?: MODE_OCCASIONAL
        set(v) = sp.edit().putString("appearance_mode", v).apply()

    /** Entrance & exit animation style: "depth_run" (run from inside screen), "mix" (both), or "edge" (classic edge peek). */
    var entryStyle: String
        get() = sp.getString("entry_style", ENTRY_DEPTH_RUN) ?: ENTRY_DEPTH_RUN
        set(v) = sp.edit().putString("entry_style", v).apply()

    /** Interval (minutes) between autonomous background awareness ticks (tell her what app you're on & let her decide). */
    var peekMinutes: Int
        get() = sp.getInt("peek_minutes", 10).coerceIn(1, 180)
        set(v) = sp.edit().putInt("peek_minutes", v.coerceIn(1, 180)).apply()

    /** Let her LLM brain react dynamically to physical interactions (drag, edge-hide, poke, bubble pop, summon back). */
    var aiReactEnabled: Boolean
        get() = sp.getBoolean("ai_react_enabled", true)
        set(v) = sp.edit().putBoolean("ai_react_enabled", v).apply()

    /** Poke/pat reply policy: "after_n" (local first, AI on Nth poke), "local_only", or "always_ai". */
    var pokeAiMode: String
        get() = sp.getString("poke_ai_mode", POKE_MODE_AFTER_N) ?: POKE_MODE_AFTER_N
        set(v) = sp.edit().putString("poke_ai_mode", v).apply()

    /** Number of consecutive pokes in a short window before AI replies in "after_n" mode (2..5, default 3). */
    var pokeAiThreshold: Int
        get() = sp.getInt("poke_ai_threshold", 3).coerceIn(2, 5)
        set(v) = sp.edit().putInt("poke_ai_threshold", v.coerceIn(2, 5)).apply()

    /** Subtle side-edge double-tap knock strip to summon her back anytime when hidden (even after permanent hide). */
    var edgeKnockEnabled: Boolean
        get() = sp.getBoolean("edge_knock_enabled", true)
        set(v) = sp.edit().putBoolean("edge_knock_enabled", v).apply()

    /** Vertical position fraction (0.14..0.72) of the side knock strip. */
    var edgeKnockYFraction: Float
        get() = sp.getFloat("edge_knock_y", 0.24f).coerceIn(0.14f, 0.72f)
        set(v) = sp.edit().putFloat("edge_knock_y", v.coerceIn(0.14f, 0.72f)).apply()

    /** Optional gentle phone shake (screen-on + hidden only) to summon her back without opening the app. */
    var shakeSummonEnabled: Boolean
        get() = sp.getBoolean("shake_summon_enabled", false)
        set(v) = sp.edit().putBoolean("shake_summon_enabled", v).apply()

    /** Let her stroll and wander naturally when the screen stays on and idle. */
    var idleWanderEnabled: Boolean
        get() = sp.getBoolean("idle_wander_enabled", true)
        set(v) = sp.edit().putBoolean("idle_wander_enabled", v).apply()

    /**
     * Screen activity mode:
     * - "classic": bottom floor + user-drawn ledges/slides (original behavior)
     * - "top_bar": lives along an invisible top rail under the status bar / Dynamic Island (walk, jog, sit, or hang)
     * - "free_roam": wanders and hops freely across all four screen edges & corners without needing drawn ledges
     */
    var activityMode: String
        get() = normalizeActivityMode(sp.getString("activity_mode", ACTIVITY_CLASSIC))
        set(v) = sp.edit().putString("activity_mode", normalizeActivityMode(v)).apply()

    /** She makes way when the soft keyboard opens, and comes back when it closes. */
    var typingDodgeEnabled: Boolean
        get() = sp.getBoolean("typing_dodge", true)
        set(v) = sp.edit().putBoolean("typing_dodge", v).apply()

    /** Where she rests while the soft keyboard is up: "top_corner" | "keyboard_desk" | "side_lean". */
    var typingDodgeMode: String
        get() = normalizeTypingDodgeMode(sp.getString("typing_dodge_mode", TYPING_TOP_CORNER))
        set(v) = sp.edit().putString("typing_dodge_mode", normalizeTypingDodgeMode(v)).apply()

    /** Opt-in: allow occasional visual-grounding look when screen stays idle so she can sit on chat boxes / point at posts. */
    var autoScreenInteractEnabled: Boolean
        get() = sp.getBoolean("auto_screen_interact", false)
        set(v) = sp.edit().putBoolean("auto_screen_interact", v).apply()

    /** JSON array of user-drawn invisible horizontal ledges & sloped slides (normalized 0..1 screen coords). */
    var ledgesJson: String
        get() = sp.getString("screen_ledges_json", "[]") ?: "[]"
        set(v) = sp.edit().putString("screen_ledges_json", v).apply()

    /** JSON array of pinned Favorite Seats (per-app & global) linked to flat ledges or safe screen coords. */
    var favoriteSeatsJson: String
        get() = sp.getString("favorite_seats_json", "[]") ?: "[]"
        set(v) = sp.edit().putString("favorite_seats_json", v).apply()

    /** Silent Companion Mode ("安静陪伴"): visible on screen, pausing proactive chatter, active watch & game invites. */
    var quietCompanionActive: Boolean
        get() = sp.getBoolean("quiet_companion_active", false)
        set(v) = sp.edit().putBoolean("quiet_companion_active", v).apply()

    /** Selected quiet companion scene id: reading | daydream | music_swing | watch_video | work_desk | night_nap. */
    var quietCompanionScene: String
        get() = sp.getString("quiet_companion_scene", "reading") ?: "reading"
        set(v) = sp.edit().putString("quiet_companion_scene", v).apply()

    /** Show faint dashed outline of invisible ledges/slides ONLY while the user is dragging her. */
    var dragLedgeGuidesEnabled: Boolean
        get() = sp.getBoolean("drag_ledge_guides", true)
        set(v) = sp.edit().putBoolean("drag_ledge_guides", v).apply()

    /** Subtle tactile haptic feedback for glass knocks, landing thuds, edge knock & bubble pops. */
    var hapticsEnabled: Boolean
        get() = sp.getBoolean("haptics_enabled", true)
        set(v) = sp.edit().putBoolean("haptics_enabled", v).apply()

    /** Cozy procedural micro sound effects (glass knock, footsteps, bubble pop, win chime, accessory equip). */
    var sfxEnabled: Boolean
        get() = sp.getBoolean("sfx_enabled", true)
        set(v) = sp.edit().putBoolean("sfx_enabled", v).apply()

    /** Relative sound-effect volume (0.20..1.00, default gentle 0.60). */
    var sfxVolume: Float
        get() = sp.getFloat("sfx_volume", 0.60f).coerceIn(0.20f, 1.0f)
        set(v) = sp.edit().putFloat("sfx_volume", v.coerceIn(0.20f, 1.0f)).apply()

    /** Automatically mute micro SFX when the phone ringer is in Silent or Vibrate mode. */
    var sfxRespectSilent: Boolean
        get() = sp.getBoolean("sfx_respect_silent", true)
        set(v) = sp.edit().putBoolean("sfx_respect_silent", v).apply()

    /** Let her react to real phone state (low battery, charger plug-in, music playing, late night). */
    var phoneStateAwareEnabled: Boolean
        get() = sp.getBoolean("phone_state_aware", true)
        set(v) = sp.edit().putBoolean("phone_state_aware", v).apply()

    /** Knock on the screen glass & alert the owner when WeChat / SMS / QQ / work messages arrive! */
    var notifyKnockEnabled: Boolean
        get() = sp.getBoolean("notify_knock_enabled", true)
        set(v) = sp.edit().putBoolean("notify_knock_enabled", v).apply()

    var notifyKnockChat: Boolean
        get() = sp.getBoolean("notify_knock_chat", true)
        set(v) = sp.edit().putBoolean("notify_knock_chat", v).apply()

    var notifyKnockSms: Boolean
        get() = sp.getBoolean("notify_knock_sms", true)
        set(v) = sp.edit().putBoolean("notify_knock_sms", v).apply()

    var notifyKnockWork: Boolean
        get() = sp.getBoolean("notify_knock_work", true)
        set(v) = sp.edit().putBoolean("notify_knock_work", v).apply()

    var notifyKnockOther: Boolean
        get() = sp.getBoolean("notify_knock_other", false)
        set(v) = sp.edit().putBoolean("notify_knock_other", v).apply()

    /** Mention the sender title (e.g. WeChat contact name) without ever reading or uploading private message bodies. */
    var notifyKnockShowSender: Boolean
        get() = sp.getBoolean("notify_knock_show_sender", true)
        set(v) = sp.edit().putBoolean("notify_knock_show_sender", v).apply()

    /** Silently distill recent chats into structured memories & nudge due unfinished threads automatically. */
    var autoTidyEnabled: Boolean
        get() = sp.getBoolean("auto_tidy_enabled", true)
        set(v) = sp.edit().putBoolean("auto_tidy_enabled", v).apply()

    /** Active Screen-Watching Companion ("主动陪刷模式"): glances at changed screens on a timer and reacts naturally. */
    var activeWatchEnabled: Boolean
        get() = sp.getBoolean("active_watch_enabled", true)
        set(v) = sp.edit().putBoolean("active_watch_enabled", v).apply()

    /** Seconds between active screen-watching glances (20..600s, default 45s). */
    var activeWatchSeconds: Int
        get() = sp.getInt("active_watch_seconds", 45).coerceIn(20, 600)
        set(v) = sp.edit().putInt("active_watch_seconds", v.coerceIn(20, 600)).apply()

    /** Optional: skip private chat apps (WeChat/QQ/Telegram) during active watch (legacy boolean; migrated into noReadApps). */
    var activeWatchSkipChatApps: Boolean
        get() = sp.getBoolean("active_watch_skip_chat", false)
        set(v) = sp.edit().putBoolean("active_watch_skip_chat", v).apply()

    /** Visually checked "陪刷不读屏" apps: she STAYS visible on screen, but NEVER captures/reads screen content inside them. */
    var noReadApps: Set<String>
        get() {
            if (!sp.getBoolean("no_read_apps_migrated", false)) {
                val init = if (activeWatchSkipChatApps) {
                    setOf("com.tencent.mm", "com.tencent.mobileqq", "com.tencent.tim", "com.tencent.wework")
                } else {
                    emptySet()
                }
                sp.edit()
                    .putStringSet("no_read_apps", init)
                    .putBoolean("no_read_apps_migrated", true)
                    .apply()
                return init
            }
            return sp.getStringSet("no_read_apps", emptySet())?.toSet() ?: emptySet()
        }
        set(v) = sp.edit()
            .putStringSet("no_read_apps", v.toSet())
            .putBoolean("no_read_apps_migrated", true)
            .apply()

    fun setAppNoRead(packageName: String, noRead: Boolean): Set<String> {
        val next = noReadApps.toMutableSet()
        if (noRead) next.add(packageName) else next.remove(packageName)
        noReadApps = next
        return next
    }

    /** Expressive music groove dance + floating 3D musical notes when playing music. */
    var musicGrooveEnabled: Boolean
        get() = sp.getBoolean("music_groove_enabled", true)
        set(v) = sp.edit().putBoolean("music_groove_enabled", v).apply()

    /** Focus Screen-Lock supervisor ("管手机专注锁屏"): intercepts distracting apps during countdown. */
    var focusLockModeEnabled: Boolean
        get() = sp.getBoolean("focus_lock_mode", true)
        set(v) = sp.edit().putBoolean("focus_lock_mode", v).apply()

    /** Active focus screen-lock expiration epoch ms (0 = not currently locked). Persisted across restarts. */
    var focusLockEndAtMs: Long
        get() = sp.getLong("focus_lock_end_at", 0L)
        set(v) = sp.edit().putLong("focus_lock_end_at", v).apply()

    /** Original planned focus lock duration in minutes (for accurate coin reward when completed). */
    var focusLockDurationMin: Int
        get() = sp.getInt("focus_lock_duration_min", 25).coerceIn(1, 180)
        set(v) = sp.edit().putInt("focus_lock_duration_min", v.coerceIn(1, 180)).apply()

    /** User-whitelisted apps allowed even while Focus Screen-Lock is active (e.g., phone, dictionary, calculator). */
    var focusWhitelistApps: Set<String>
        get() = sp.getStringSet("focus_whitelist_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("focus_whitelist_apps", v.toSet()).apply()

    fun setAppFocusAllowed(packageName: String, allowed: Boolean): Set<String> {
        val next = focusWhitelistApps.toMutableSet()
        if (allowed) next.add(packageName) else next.remove(packageName)
        focusWhitelistApps = next
        return next
    }

    /** How talkative she is while watching the screen: "quiet" | "normal" | "lively". */
    var activeWatchChattiness: String
        get() = sp.getString("active_watch_chattiness", "normal") ?: "normal"
        set(v) = sp.edit().putString("active_watch_chattiness", v).apply()

    /** Allow her to occasionally invite you to a quick desktop mini-game from a screen corner (ignore to auto-dismiss). */
    var gameInviteEnabled: Boolean
        get() = sp.getBoolean("game_invite_enabled", true)
        set(v) = sp.edit().putBoolean("game_invite_enabled", v).apply()

    /** Let her physically react to screen scrolling (breeze/glances) and phone tilting, upside-down flip & rotation! */
    var screenMotionReactEnabled: Boolean
        get() = sp.getBoolean("screen_motion_react", true)
        set(v) = sp.edit().putBoolean("screen_motion_react", v).apply()

    /** Dynamic Island / Honor Magic Capsule playground: hang & swing, drag-snap, snack bounce, skydiving onto slides! */
    var dynamicIslandEnabled: Boolean
        get() = sp.getBoolean("dynamic_island_enabled", true)
        set(v) = sp.edit().putBoolean("dynamic_island_enabled", v).apply()

    /** Automatically jump up to hang & groove under the Dynamic Island when music playback starts. */
    var islandMusicHangEnabled: Boolean
        get() = sp.getBoolean("island_music_hang", true)
        set(v) = sp.edit().putBoolean("island_music_hang", v).apply()

    /** Allow her to peek out from behind the Dynamic Island and hide inside it during Hide-and-Seek! */
    var islandPeekEnabled: Boolean
        get() = sp.getBoolean("island_peek_enabled", true)
        set(v) = sp.edit().putBoolean("island_peek_enabled", v).apply()

    /** Stay hanging indefinitely on the Dynamic Island without getting tired and auto-dropping to the bottom. */
    var islandStayHangEnabled: Boolean
        get() = sp.getBoolean("island_stay_hang", false)
        set(v) = sp.edit().putBoolean("island_stay_hang", v).apply()

    /** Fine-tunable Dynamic Island capsule width (dp) when not expanded by music (default 126dp). */
    var islandWidthDp: Int
        get() = sp.getInt("island_width_dp", 126).coerceIn(84, 210)
        set(v) = sp.edit().putInt("island_width_dp", v.coerceIn(84, 210)).apply()

    /** Fine-tunable Dynamic Island bottom offset (dp) below raw camera cutout (default +4dp for MagicOS pill). */
    var islandOffsetYDp: Int
        get() = sp.getInt("island_offset_y_dp", 4).coerceIn(-10, 28)
        set(v) = sp.edit().putInt("island_offset_y_dp", v.coerceIn(-10, 28)).apply()

    /** Epoch ms when the owner last permanently hid her (so she remembers & can tease/pout when summoned back!). */
    var lastPermanentHideAt: Long
        get() = sp.getLong("last_perm_hide_at", 0L)
        set(v) = sp.edit().putLong("last_perm_hide_at", v).apply()

    var edgeBottom: Boolean
        get() = sp.getBoolean("edge_bottom", true)
        set(v) = sp.edit().putBoolean("edge_bottom", v).apply()

    var edgeLeft: Boolean
        get() = sp.getBoolean("edge_left", true)
        set(v) = sp.edit().putBoolean("edge_left", v).apply()

    var edgeRight: Boolean
        get() = sp.getBoolean("edge_right", true)
        set(v) = sp.edit().putBoolean("edge_right", v).apply()

    var edgeTop: Boolean
        get() = sp.getBoolean("edge_top", false)
        set(v) = sp.edit().putBoolean("edge_top", v).apply()

    fun enabledEdges(): List<String> {
        val list = mutableListOf<String>()
        if (edgeBottom) list.add(EDGE_BOTTOM)
        if (edgeLeft) list.add(EDGE_LEFT)
        if (edgeRight) list.add(EDGE_RIGHT)
        if (edgeTop) list.add(EDGE_TOP)
        return list.ifEmpty { listOf(EDGE_BOTTOM) }
    }

    /** Show the 👁️ Eye orb over her head on tap so the user can share a single screenshot on demand. */
    var eyeEnabled: Boolean
        get() = sp.getBoolean("eye_enabled", true)
        set(v) = sp.edit().putBoolean("eye_enabled", v).apply()

    /** Allow her to know which foreground app is open and for how long (via UsageStatsManager). */
    var appAwareEnabled: Boolean
        get() = sp.getBoolean("app_aware", true)
        set(v) = sp.edit().putBoolean("app_aware", v).apply()

    /** Optional user-added sensitive package names (comma/newline separated) where she stays hidden. */
    var extraBlacklist: String
        get() = sp.getString("extra_blacklist", "") ?: ""
        set(v) = sp.edit().putString("extra_blacklist", v).apply()

    /** Visually checked "不能看" app package names selected from the in-app checklist. */
    var blockedApps: Set<String>
        get() = sp.getStringSet("blocked_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("blocked_apps", v.toSet()).apply()

    fun setAppBlocked(packageName: String, blocked: Boolean): Set<String> {
        val next = blockedApps.toMutableSet()
        if (blocked) next.add(packageName) else next.remove(packageName)
        blockedApps = next
        return next
    }

    /** Combined user-blocked packages (visual app checklist + optional manual extraBlacklist). */
    fun allUserBlockedPackages(): Set<String> {
        val out = blockedApps.toMutableSet()
        val raw = extraBlacklist
        if (raw.isNotBlank()) {
            raw.split(',', '\n', ';', ' ')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { out.add(it) }
        }
        return out
    }

    /** Do Not Disturb until epoch millis (0 = off). */
    var dndUntilMs: Long
        get() = sp.getLong("dnd_until_ms", 0L)
        set(v) = sp.edit().putLong("dnd_until_ms", v).apply()

    /** Where the floating window's top left was in always-on mode, in screen px. */
    var spot: Pair<Int, Int>?
        get() = if (sp.contains("x") && sp.contains("y")) sp.getInt("x", 0) to sp.getInt("y", 0) else null
        set(v) {
            val e = sp.edit()
            if (v == null) e.remove("x").remove("y") else e.putInt("x", v.first).putInt("y", v.second)
            e.apply()
        }

    // ---- Character Card ----

    /** Selected 3D character model id: one of ALL_MODELS ("her_v2", the new Claude, by default). */
    var characterModel: String
        get() = normalizeModelId(sp.getString("character_model", MODEL_HER_V2))
        set(v) = sp.edit().putString("character_model", normalizeModelId(v)).apply()

    /** 3D shader render style: figurine, crayon, cel, watercolor, pixel, pearl, halftone, felt, or hologram. */
    var renderStyle: String
        get() = normalizeRenderStyle(sp.getString("render_style", STYLE_FIGURINE))
        set(v) = sp.edit().putString("render_style", normalizeRenderStyle(v)).apply()

    var herName: String
        get() = sp.getString("her_name", "小窝") ?: "小窝"
        set(v) = sp.edit().putString("her_name", v.trim().ifEmpty { "小窝" }).apply()

    var ownerName: String
        get() = sp.getString("owner_name", "你") ?: "你"
        set(v) = sp.edit().putString("owner_name", v.trim().ifEmpty { "你" }).apply()

    var persona: String
        get() = sp.getString("persona", DEFAULT_PERSONA) ?: DEFAULT_PERSONA
        set(v) = sp.edit().putString("persona", v.trim().ifEmpty { DEFAULT_PERSONA }).apply()

    // ---- Direct BYOK API Connections (Multi-Provider) ----

    var connectionsJson: String
        get() = sp.getString("api_connections_json", "") ?: ""
        set(v) = sp.edit().putString("api_connections_json", v).apply()

    var activeChatConnId: String
        get() = sp.getString("active_chat_conn_id", "") ?: ""
        set(v) = sp.edit().putString("active_chat_conn_id", v).apply()

    /** Optional separate connection for 👁️ screen-look calls; blank = reuse chat connection / auto vision fallback. */
    var activeVisionConnId: String
        get() = sp.getString("active_vision_conn_id", "") ?: ""
        set(v) = sp.edit().putString("active_vision_conn_id", v).apply()

    /** Legacy single-API fields kept read-only for seamless migration into ApiConnections. */
    val legacyApiBaseUrl: String
        get() = sp.getString("api_base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
    val legacyApiKey: String
        get() = sp.getString("api_key", "") ?: ""
    val legacyApiModel: String
        get() = sp.getString("api_model", "gpt-4o-mini") ?: "gpt-4o-mini"

    var dailyCallCap: Int
        get() = sp.getInt("daily_call_cap", 300).coerceIn(5, 9999)
        set(v) = sp.edit().putInt("daily_call_cap", v.coerceIn(5, 9999)).apply()

    fun hasApi(): Boolean = ApiConnections.hasUsableApi(this)

    // ---- Visiting ----

    var lastVisitorBanner: String
        get() = sp.getString("last_visitor_banner", "") ?: ""
        set(v) = sp.edit().putString("last_visitor_banner", v).apply()

    companion object {
        const val SIZE_SMALL = "s"
        const val SIZE_MEDIUM = "m"
        const val SIZE_LARGE = "l"

        const val MODE_OCCASIONAL = "occasional"
        const val MODE_HIDDEN = "hidden"
        const val MODE_ALWAYS = "always"

        const val ACTIVITY_CLASSIC = "classic"
        const val ACTIVITY_TOP_BAR = "top_bar"
        const val ACTIVITY_FREE_ROAM = "free_roam"

        fun normalizeActivityMode(raw: String?): String = when (raw) {
            ACTIVITY_TOP_BAR, ACTIVITY_FREE_ROAM -> raw
            else -> ACTIVITY_CLASSIC
        }

        const val TYPING_TOP_CORNER = "top_corner"
        const val TYPING_KEYBOARD_DESK = "keyboard_desk"
        const val TYPING_SIDE_LEAN = "side_lean"

        fun normalizeTypingDodgeMode(raw: String?): String = when (raw) {
            TYPING_KEYBOARD_DESK, TYPING_SIDE_LEAN -> raw
            else -> TYPING_TOP_CORNER
        }

        const val ENTRY_DEPTH_RUN = "depth_run"
        const val ENTRY_MIX = "mix"
        const val ENTRY_EDGE = "edge"

        const val POKE_MODE_AFTER_N = "after_n"
        const val POKE_MODE_LOCAL = "local_only"
        const val POKE_MODE_ALWAYS = "always_ai"

        const val EDGE_BOTTOM = "bottom"
        const val EDGE_LEFT = "left"
        const val EDGE_RIGHT = "right"
        const val EDGE_TOP = "top"
        const val EDGE_ISLAND = "island"

        const val MODEL_HER_V2 = "her_v2"
        const val MODEL_GEMINI_CAT = "gemini_cat"
        const val MODEL_QWEN_GOTH = "qwen_goth"
        const val MODEL_DEEPSEEK_WHALE = "deepseek_whale"
        const val MODEL_GPT_DRAGON = "gpt_dragon"
        // The computer home's six figures, brought over as they are (Tripo, scaled to 1.45 m)
        const val MODEL_HOME_CLAUDE = "home_claude"
        const val MODEL_HOME_CODEX = "home_codex"
        const val MODEL_HOME_CODEX_DRAGON = "home_codex_dragon"
        const val MODEL_HOME_GROK = "home_grok"
        const val MODEL_HOME_GROK_BLONDE = "home_grok_blonde"
        const val MODEL_HOME_DEEPSEEK = "home_deepseek"
        val ALL_MODELS = listOf(
            MODEL_HER_V2, MODEL_GEMINI_CAT, MODEL_QWEN_GOTH, MODEL_DEEPSEEK_WHALE, MODEL_GPT_DRAGON,
            MODEL_HOME_CLAUDE, MODEL_HOME_CODEX, MODEL_HOME_CODEX_DRAGON, MODEL_HOME_GROK, MODEL_HOME_GROK_BLONDE,
            MODEL_HOME_DEEPSEEK,
        )

        fun normalizeModelId(raw: String?): String = if (raw != null && raw in ALL_MODELS) raw else MODEL_HER_V2

        fun modelDisplayName(id: String): String = when (normalizeModelId(id)) {
            MODEL_GEMINI_CAT -> "Gemini 星耀猫娘"
            MODEL_QWEN_GOTH -> "Qwen 哥特双马尾"
            MODEL_DEEPSEEK_WHALE -> "DeepSeek 深海鲸尾"
            MODEL_GPT_DRAGON -> "GPT 薄荷小龙娘"
            MODEL_HOME_CLAUDE -> "Claude 向日葵"
            MODEL_HOME_CODEX -> "Codex 小熊帽"
            MODEL_HOME_CODEX_DRAGON -> "Codex 白龙"
            MODEL_HOME_GROK -> "Grok 银发猫帽"
            MODEL_HOME_GROK_BLONDE -> "Grok 金发"
            MODEL_HOME_DEEPSEEK -> "DeepSeek 鲸鱼帽"
            else -> "Claude 暖橘书卷"
        }

        fun nextModelId(cur: String): String {
            val idx = ALL_MODELS.indexOf(normalizeModelId(cur))
            return ALL_MODELS[(idx + 1) % ALL_MODELS.size]
        }

        const val STYLE_FIGURINE = "figurine"
        const val STYLE_CRAYON = "crayon"
        const val STYLE_CEL = "cel"
        const val STYLE_WATERCOLOR = "watercolor"
        const val STYLE_PIXEL = "pixel"
        const val STYLE_PEARL = "pearl"
        const val STYLE_HALFTONE = "halftone"
        const val STYLE_FELT = "felt"
        const val STYLE_HOLOGRAM = "hologram"

        val ALL_STYLES = listOf(
            STYLE_FIGURINE,
            STYLE_CRAYON,
            STYLE_CEL,
            STYLE_WATERCOLOR,
            STYLE_PIXEL,
            STYLE_PEARL,
            STYLE_HALFTONE,
            STYLE_FELT,
            STYLE_HOLOGRAM,
        )

        fun normalizeRenderStyle(raw: String?): String =
            if (raw != null && raw in ALL_STYLES) raw else STYLE_FIGURINE

        fun renderStyleDisplayName(style: String): String = when (normalizeRenderStyle(style)) {
            STYLE_CRAYON -> "🖍️ 手绘蜡笔"
            STYLE_CEL -> "🎨 日系番剧"
            STYLE_WATERCOLOR -> "💧 水彩绘本"
            STYLE_PIXEL -> "👾 复古像素"
            STYLE_PEARL -> "🫧 珠光果冻"
            STYLE_HALFTONE -> "📰 漫画网点"
            STYLE_FELT -> "🧶 羊毛毡"
            STYLE_HOLOGRAM -> "🌌 赛博全息"
            else -> "🧸 立体手办"
        }

        fun nextRenderStyle(cur: String): String {
            val idx = ALL_STYLES.indexOf(normalizeRenderStyle(cur))
            return ALL_STYLES[(idx + 1) % ALL_STYLES.size]
        }

        const val DEFAULT_PERSONA =
            "住在手机两层立方体小盒子里的一位安静又有点好奇的伙伴。平时自己看书、发呆、在两层小屋里溜达；偶尔会从屏幕边探出脑袋看看主人在干嘛。说话自然简短、像熟人日常聊天，不讨好、不端着、不编造没亲眼看到的事。"

        /** Generous zero-clip floating window dimensions (dp) keeping identical on-screen character height (~118dp medium)
         *  while leaving full transparent room for twin-tails, tails, jumping, stretching, and glass knocking! */
        fun windowDp(size: String): Pair<Int, Int> = when (size) {
            SIZE_SMALL -> 116 to 140
            SIZE_LARGE -> 172 to 206
            else -> 142 to 170
        }
    }
}
