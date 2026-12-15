package org.nookling.phone

import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Quiet Companion Mode scenes (works offline, with 0 API calls and without screen-reading permission)
 * and per-app / global Favorite Seats ("专属座位") pinned onto flat horizontal ledges or safe floor positions.
 */
data class QuietSceneSpec(
    val id: String,
    val emoji: String,
    val title: String,
    val subtitle: String,
    val enterLine: String,
)

data class FavoriteSeat(
    val scopePkg: String, // "" = global default seat; otherwise bound to a specific app package
    val scopeLabel: String, // "通用座位" or readable app name (e.g. "微信读书")
    val ledgeId: String, // flat ScreenLedge.id if pinned on a drawn ledge, or "" for floor seat
    val normX: Float, // 0..1 feet X inside safeArea
    val normY: Float, // 0..1 feet Y inside safeArea (fallback if ledge removed)
    val scene: String, // preferred quiet scene id (e.g. "reading") or ""
) {
    val isGlobal: Boolean get() = scopePkg.isBlank()
}

data class ResolvedSeat(
    val x: Int,
    val y: Int,
    val ledge: ScreenLedge?,
    val fellBack: Boolean,
)

object SeatStore {

    const val SCENE_READING = "reading"
    const val SCENE_DAYDREAM = "daydream"
    const val SCENE_MUSIC_SWING = "music_swing"
    const val SCENE_WATCH_VIDEO = "watch_video"
    const val SCENE_WORK_DESK = "work_desk"
    const val SCENE_NIGHT_NAP = "night_nap"

    val QUIET_SCENES: List<QuietSceneSpec> = listOf(
        QuietSceneSpec(
            id = SCENE_READING,
            emoji = "📖",
            title = "并排看书",
            subtitle = "安安静静翻页陪着你",
            enterLine = "好呀，我捧着书安安静静陪你，想说话随时点我 📖",
        ),
        QuietSceneSpec(
            id = SCENE_DAYDREAM,
            emoji = "☁️",
            title = "一起发呆",
            subtitle = "放空一会儿，什么都不用想",
            enterLine = "嗯，那我们一起安安静静发会儿呆 ☁️",
        ),
        QuietSceneSpec(
            id = SCENE_MUSIC_SWING,
            emoji = "🎵",
            title = "听歌晃腿",
            subtitle = "轻轻晃着腿打节拍",
            enterLine = "好呀，我在这儿轻轻晃着腿陪你听歌 🎵",
        ),
        QuietSceneSpec(
            id = SCENE_WATCH_VIDEO,
            emoji = "📺",
            title = "趴着陪看视频",
            subtitle = "凑在一旁安静追剧刷视频",
            enterLine = "我乖乖趴在旁边陪你看，不打断你 📺",
        ),
        QuietSceneSpec(
            id = SCENE_WORK_DESK,
            emoji = "💻",
            title = "搬小桌子工作",
            subtitle = "支起小书桌和你一起专注",
            enterLine = "小桌子支好啦，我也安安静静干自己的活陪你 💻",
        ),
        QuietSceneSpec(
            id = SCENE_NIGHT_NAP,
            emoji = "🌙",
            title = "深夜抱枕打盹",
            subtitle = "抱着软抱枕轻轻打个盹",
            enterLine = "我抱着小枕头在旁边眯一会儿，不吵你 🌙",
        ),
    )

    private val VALID_SCENE_IDS = QUIET_SCENES.map { it.id }.toSet()

    fun sceneById(id: String?): QuietSceneSpec =
        QUIET_SCENES.firstOrNull { it.id == id } ?: QUIET_SCENES.first()

    fun normalizeScene(id: String?): String =
        if (id != null && id in VALID_SCENE_IDS) id else SCENE_READING

    fun load(prefs: Prefs): List<FavoriteSeat> {
        val raw = prefs.favoriteSeatsJson.trim()
        if (raw.isEmpty() || raw == "[]") return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<FavoriteSeat>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pkg = o.optString("scopePkg", "").trim()
                val label = o.optString("scopeLabel", if (pkg.isBlank()) "通用座位" else pkg).trim()
                val ledgeId = o.optString("ledgeId", "").trim()
                val nx = o.optDouble("normX", 0.5).toFloat().coerceIn(0.04f, 0.96f)
                val ny = o.optDouble("normY", 0.92).toFloat().coerceIn(0.08f, 0.98f)
                val scene = o.optString("scene", "").trim().let {
                    if (it.isEmpty() || it in VALID_SCENE_IDS) it else SCENE_READING
                }
                out.add(FavoriteSeat(pkg, label.ifBlank { "通用座位" }, ledgeId, nx, ny, scene))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(prefs: Prefs, seats: List<FavoriteSeat>) {
        val arr = JSONArray()
        for (s in seats.take(24)) {
            arr.put(
                JSONObject().apply {
                    put("scopePkg", s.scopePkg)
                    put("scopeLabel", s.scopeLabel)
                    put("ledgeId", s.ledgeId)
                    put("normX", s.normX.toDouble())
                    put("normY", s.normY.toDouble())
                    put("scene", s.scene)
                },
            )
        }
        prefs.favoriteSeatsJson = arr.toString()
    }

    fun hasAny(prefs: Prefs): Boolean = load(prefs).isNotEmpty()

    fun upsert(prefs: Prefs, seat: FavoriteSeat): List<FavoriteSeat> {
        val rest = load(prefs).filterNot { it.scopePkg == seat.scopePkg }
        val next = listOf(seat) + rest
        save(prefs, next)
        return next
    }

    fun remove(prefs: Prefs, scopePkg: String): List<FavoriteSeat> {
        val next = load(prefs).filterNot { it.scopePkg == scopePkg }
        save(prefs, next)
        return next
    }

    fun findForApp(prefs: Prefs, pkg: String, includeGlobal: Boolean = false): FavoriteSeat? {
        val all = load(prefs)
        if (pkg.isNotBlank()) {
            all.firstOrNull { it.scopePkg == pkg }?.let { return it }
        }
        return if (includeGlobal) all.firstOrNull { it.isGlobal } else null
    }

    fun findGlobal(prefs: Prefs): FavoriteSeat? =
        load(prefs).firstOrNull { it.isGlobal }

    /**
     * Resolves a saved seat against the live screen geometry and active flat ledges.
     * - If the referenced flat ledge exists and still sits safely inside [safeArea], snaps her cleanly onto it.
     * - If the ledge was deleted, or screen folded/unfolded/rotated so it no longer fits safely, gracefully falls
     *   back to a safe clamped on-screen position (a nearby flat ledge if one sits right there, else the floor)
     *   so she NEVER disappears, clips off-screen, or floats in thin air!
     */
    fun resolve(
        seat: FavoriteSeat,
        activeLedges: List<ScreenLedge>,
        safeArea: Rect,
        petW: Int,
        petH: Int,
        footYFrac: Float,
        floorY: Int,
    ): ResolvedSeat {
        val minWinX = safeArea.left
        val maxWinX = (safeArea.right - petW).coerceAtLeast(minWinX)
        val rawFeetX = safeArea.left + seat.normX * safeArea.width()
        val rawFeetY = safeArea.top + seat.normY * safeArea.height()

        fun snapOnFlat(ledge: ScreenLedge): ResolvedSeat? {
            if (ledge.isSlide) return null
            val lx1 = ledge.px1(safeArea)
            val lx2 = ledge.px2(safeArea)
            if (lx2 - lx1 < 16f) return null
            val pad = minOf(petW * 0.22f, (lx2 - lx1) * 0.22f)
            val clampedFeetX = rawFeetX.coerceIn(lx1 + pad, (lx2 - pad).coerceAtLeast(lx1 + pad))
            val surfY = ledge.surfaceYAt(clampedFeetX, safeArea)
            // Guard against folded/rotated layouts pushing the ledge above the status bar or below the floor
            val minSurfY = safeArea.top + petH * 0.30f
            val maxSurfY = floorY + petH * footYFrac + 18f
            if (surfY < minSurfY || surfY > maxSurfY) return null
            val winX = (clampedFeetX - petW * 0.5f).roundToInt().coerceIn(minWinX, maxWinX)
            val winY = (surfY - petH * footYFrac).roundToInt().coerceIn(safeArea.top, floorY)
            return ResolvedSeat(x = winX, y = winY, ledge = ledge, fellBack = false)
        }

        // 1. Exact ledge ID match (pinned flat ledge still alive & valid)
        if (seat.ledgeId.isNotBlank()) {
            val exact = activeLedges.firstOrNull { !it.isSlide && it.id == seat.ledgeId }
            if (exact != null) {
                snapOnFlat(exact)?.let { return it }
            }
            // Referenced ledge was deleted or shifted off-screen -> check if another flat ledge is right nearby, else floor!
            val nearby = activeLedges
                .filter { !it.isSlide && it.containsX(rawFeetX, safeArea, padPx = 12f) }
                .minByOrNull { abs(it.surfaceYAt(rawFeetX, safeArea) - rawFeetY) }
                ?.takeIf { abs(it.surfaceYAt(rawFeetX, safeArea) - rawFeetY) <= petH * 0.28f }
            if (nearby != null) {
                snapOnFlat(nearby)?.let { return it.copy(fellBack = true) }
            }
        }

        // 2. Floor seat or graceful fallback on deleted ledge / fold / rotation: always clamped inside safeArea!
        val safeX = (rawFeetX - petW * 0.5f).roundToInt().coerceIn(minWinX, maxWinX)
        return ResolvedSeat(
            x = safeX,
            y = floorY.coerceIn(safeArea.top, floorY),
            ledge = null,
            fellBack = seat.ledgeId.isNotBlank(),
        )
    }

    /**
     * Natural-language intent detector for chat & quick-reply bubbles so saying "陪我一会儿" / "安静陪我" /
     * "并排看书" enters Silent Companion Mode locally with ZERO API calls, and saying "不用安静了" exits cleanly.
     * Returns Pair(enterQuiet: Boolean, sceneId: String?) or null if regular conversation.
     */
    fun detectQuietIntent(text: String, currentlyQuiet: Boolean): Pair<Boolean, String?>? {
        val t = text.trim()
        if (t.isEmpty() || t.length > 26) return null

        if (currentlyQuiet) {
            val exitWords = listOf(
                "退出安静", "结束安静", "不用安静", "可以说话", "聊会儿", "陪我聊", "恢复互动", "别安静了",
            )
            if (exitWords.any { it in t }) {
                return false to null
            }
        }

        val sceneMatchers: List<Pair<String, List<String>>> = listOf(
            SCENE_READING to listOf("并排看书", "陪我看书", "一起看书", "安静看书"),
            SCENE_DAYDREAM to listOf("一起发呆", "陪我发呆", "发会儿呆"),
            SCENE_MUSIC_SWING to listOf("听歌晃腿", "陪我听歌", "安静听歌"),
            SCENE_WATCH_VIDEO to listOf("陪我看视频", "陪我追剧", "趴着陪看", "安静看视频"),
            SCENE_WORK_DESK to listOf("搬小桌子", "一起工作", "陪我工作", "陪我学习", "一起学习"),
            SCENE_NIGHT_NAP to listOf("抱枕打盹", "陪我打盹", "安静打盹", "一起打盹"),
        )
        for ((sceneId, keys) in sceneMatchers) {
            if (keys.any { it in t }) {
                return true to sceneId
            }
        }

        val genericEnter = listOf(
            "陪我一会儿", "陪我一下", "安静陪我", "安静待着", "安静陪伴",
            "静静陪我", "别说话陪我", "安静点陪我", "无声陪伴",
        )
        if (genericEnter.any { it in t }) {
            return true to null
        }
        return null
    }
}
