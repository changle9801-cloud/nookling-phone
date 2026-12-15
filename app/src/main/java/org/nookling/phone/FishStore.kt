package org.nookling.phone

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Local-first Fishing Catalog, FishDex persistence, smart catch roller & display preferences.
 *
 * Design guarantees:
 *  - Strictly stored locally in MemoryStore meta ("fish_dex_json"), completely separate from shop
 *    themes/decor and VisitManager Visit Cards (换主题不丢鱼，绝不泄漏进串门名片).
 *  - Zero stamina / hunger / bait paywall / miss penalty — fishing is pure cozy companionship!
 *  - Supports both idle auto-reel (she catches small surprises on her own while you're busy)
 *    AND manual bobber tap (100% catch + much higher rare/legendary probability!).
 *  - Supports placing caught fish BOTH orbiting around her in 3D (max 3) AND inside the two-story
 *    room ("tank" 1F glass aquarium / "float" free-floating air fish / "both").
 */
data class FishSpecies(
    val id: String,
    val name: String,
    val emoji: String,
    val rarity: String, // "common" | "uncommon" | "rare" | "legendary"
    val bodyShape: String, // "goldfish" | "tropical" | "koi" | "jellyfish" | "whale_calf" | "puffer" | "eel" | "dragon"
    val colorPrimary: String,
    val colorSecondary: String,
    val glowColor: String, // "" or hex for bioluminescence
    val minCm: Float,
    val maxCm: Float,
    val coinReward: Int,
    val hint: String,
    val herQuote: String,
) {
    fun toCatalogJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("emoji", emoji)
        put("rarity", rarity)
        put("rarityZh", FishStore.rarityLabel(rarity))
        put("bodyShape", bodyShape)
        put("colorPrimary", colorPrimary)
        put("colorSecondary", colorSecondary)
        put("glowColor", glowColor)
        put("minCm", minCm.toDouble())
        put("maxCm", maxCm.toDouble())
        put("coinReward", coinReward)
        put("hint", hint)
        put("herQuote", herQuote)
    }
}

data class CaughtFishRecord(
    val speciesId: String,
    val count: Int,
    val bestCm: Float,
    val firstCaughtAt: Long,
    val lastCaughtAt: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("speciesId", speciesId)
        put("count", count)
        put("bestCm", bestCm.toDouble())
        put("firstCaughtAt", firstCaughtAt)
        put("lastCaughtAt", lastCaughtAt)
    }
}

data class CatchOutcome(
    val caught: Boolean,
    val species: FishSpecies? = null,
    val sizeCm: Float = 0f,
    val isNewSpecies: Boolean = false,
    val isNewRecord: Boolean = false,
    val coinsEarned: Int = 0,
    val missLine: String = "",
)

object FishStore {

    private const val META_FISH_DEX = "fish_dex_json"
    const val MODE_TANK = "tank"
    const val MODE_FLOAT = "float"
    const val MODE_BOTH = "both"

    const val MAX_ORBIT_FISH = 3
    const val MAX_ROOM_FISH = 6

    val CATALOG: List<FishSpecies> = listOf(
        FishSpecies(
            id = "goldfish_orange",
            name = "橘子小金鱼",
            emoji = "🐠",
            rarity = "common",
            bodyShape = "goldfish",
            colorPrimary = "#FF8C42",
            colorSecondary = "#FFE0B2",
            glowColor = "",
            minCm = 7.5f,
            maxCm = 14.2f,
            coinReward = 5,
            hint = "在任意高台甩杆都很容易遇见它",
            herQuote = "圆鼓鼓的像一颗会游泳的小橘子！",
        ),
        FishSpecies(
            id = "clown_bubble",
            name = "泡泡小丑鱼",
            emoji = "🐡",
            rarity = "common",
            bodyShape = "tropical",
            colorPrimary = "#F46B45",
            colorSecondary = "#FFF9F0",
            glowColor = "",
            minCm = 6.8f,
            maxCm = 12.6f,
            coinReward = 5,
            hint = "活泼爱追浮标，全天都会上钩",
            herQuote = "它游起来一扭一扭的，跟我吹的泡泡很配~",
        ),
        FishSpecies(
            id = "mint_tetra",
            name = "薄荷霓虹灯鱼",
            emoji = "🐟",
            rarity = "common",
            bodyShape = "tropical",
            colorPrimary = "#5CE1C6",
            colorSecondary = "#4E9AF1",
            glowColor = "#5CE1C6",
            minCm = 4.2f,
            maxCm = 8.4f,
            coinReward = 5,
            hint = "身侧带一缕薄荷荧光，全天可见",
            herQuote = "小小一条却亮晶晶的，围在身边超好看！",
        ),
        FishSpecies(
            id = "sakura_betta",
            name = "樱花飘纱斗鱼",
            emoji = "🌸",
            rarity = "uncommon",
            bodyShape = "goldfish",
            colorPrimary = "#FF9EB8",
            colorSecondary = "#FFF0F5",
            glowColor = "#FFB7CE",
            minCm = 9.0f,
            maxCm = 16.5f,
            coinReward = 8,
            hint = "白天和傍晚时分常常顺风游过",
            herQuote = "尾巴像樱花花瓣一样飘起来啦~",
        ),
        FishSpecies(
            id = "sunbeam_koi",
            name = "暖阳锦鲤",
            emoji = "🎏",
            rarity = "uncommon",
            bodyShape = "koi",
            colorPrimary = "#FFF8EE",
            colorSecondary = "#F05A3C",
            glowColor = "",
            minCm = 15.0f,
            maxCm = 28.0f,
            coinReward = 9,
            hint = "白天挂机或手钓都有机会带来好运",
            herQuote = "钓到暖阳锦鲤啦！今天一定顺顺利利✨",
        ),
        FishSpecies(
            id = "blue_tang",
            name = "晴空小蓝吊",
            emoji = "🐳",
            rarity = "uncommon",
            bodyShape = "tropical",
            colorPrimary = "#3D8BFF",
            colorSecondary = "#FFD95A",
            glowColor = "",
            minCm = 10.2f,
            maxCm = 18.8f,
            coinReward = 8,
            hint = "喜欢在白天的高台附近晒太阳",
            herQuote = "蓝蓝的身体配鹅黄尾巴，像把晴天装进了鱼缸！",
        ),
        FishSpecies(
            id = "note_angel",
            name = "音符神仙鱼",
            emoji = "🎵",
            rarity = "rare",
            bodyShape = "tropical",
            colorPrimary = "#F9D66B",
            colorSecondary = "#3B3146",
            glowColor = "#FFE082",
            minCm = 11.0f,
            maxCm = 19.5f,
            coinReward = 12,
            hint = "听歌的时候甩杆，它最容易被旋律吸引",
            herQuote = "它游动的时候好像在跟着你的歌单踩节拍♪",
        ),
        FishSpecies(
            id = "spark_eel",
            name = "充电小电鳗",
            emoji = "⚡",
            rarity = "rare",
            bodyShape = "eel",
            colorPrimary = "#FFE14D",
            colorSecondary = "#4AC8FF",
            glowColor = "#FFF176",
            minCm = 16.0f,
            maxCm = 30.5f,
            coinReward = 12,
            hint = "插着充电线钓鱼时出现概率大增",
            herQuote = "滋滋——放心，它只发光不电人！",
        ),
        FishSpecies(
            id = "moon_jelly",
            name = "深夜月光水母",
            emoji = "🪼",
            rarity = "rare",
            bodyShape = "jellyfish",
            colorPrimary = "#B49BFF",
            colorSecondary = "#7AE5FF",
            glowColor = "#C4A8FF",
            minCm = 8.5f,
            maxCm = 17.0f,
            coinReward = 13,
            hint = "夜深后（21:00–05:00）静静浮出屏幕",
            herQuote = "软绵绵透着月光，放进屋里半空飘着超治愈🌙",
        ),
        FishSpecies(
            id = "lantern_puffer",
            name = "星灯小河豚",
            emoji = "🏮",
            rarity = "rare",
            bodyShape = "puffer",
            colorPrimary = "#FFD166",
            colorSecondary = "#FFF6DC",
            glowColor = "#FFE082",
            minCm = 9.5f,
            maxCm = 16.2f,
            coinReward = 12,
            hint = "傍晚和夜里喜欢贴着水面亮灯",
            herQuote = "气鼓鼓圆滚滚的，像一盏会游的小夜灯！",
        ),
        FishSpecies(
            id = "crystal_angelfish",
            name = "琉璃月牙鱼",
            emoji = "💎",
            rarity = "rare",
            bodyShape = "tropical",
            colorPrimary = "#8BE9FD",
            colorSecondary = "#E6FAFF",
            glowColor = "#9EF0FF",
            minCm = 12.0f,
            maxCm = 21.0f,
            coinReward = 14,
            hint = "咬钩时亲自点浮标收杆更容易遇见",
            herQuote = "透亮得像玻璃工艺品，差点以为捞起一块月光！",
        ),
        FishSpecies(
            id = "starlight_koi",
            name = "星河锦鲤",
            emoji = "🌌",
            rarity = "legendary",
            bodyShape = "koi",
            colorPrimary = "#5A4AE3",
            colorSecondary = "#FFD86B",
            glowColor = "#9D8CFF",
            minCm = 22.0f,
            maxCm = 36.5f,
            coinReward = 18,
            hint = "深夜 + 亲自点浮标收杆时最容易钓上",
            herQuote = "哇——是背上落满星星的星河锦鲤！！快摆进小家！",
        ),
        FishSpecies(
            id = "cloud_whale_calf",
            name = "云朵小鲸苗",
            emoji = "🐋",
            rarity = "legendary",
            bodyShape = "whale_calf",
            colorPrimary = "#8EC8F8",
            colorSecondary = "#FFFFFF",
            glowColor = "#B8E1FF",
            minCm = 18.5f,
            maxCm = 31.0f,
            coinReward = 20,
            hint = "坐在灵动岛或高处落脚线垂钓的专属传说彩蛋",
            herQuote = "天哪！从高空云海里钓到一只迷你云朵小鲸鱼🐋✨",
        ),
        FishSpecies(
            id = "aurora_dragonfish",
            name = "极光小龙鱼",
            emoji = "🐉",
            rarity = "legendary",
            bodyShape = "dragon",
            colorPrimary = "#45E3B8",
            colorSecondary = "#B280FF",
            glowColor = "#6BF2CF",
            minCm = 24.0f,
            maxCm = 42.0f,
            coinReward = 20,
            hint = "咬钩时亲手敏捷收杆有机会邂逅的极光传说",
            herQuote = "带着一道极光尾巴跃出屏幕啦，围着我游一定帅呆了！",
        ),
    )

    fun speciesById(id: String): FishSpecies? = CATALOG.firstOrNull { it.id == id }

    fun rarityLabel(rarity: String): String = when (rarity) {
        "legendary" -> "传说"
        "rare" -> "珍稀"
        "uncommon" -> "稀罕"
        else -> "常见"
    }

    private data class DexState(
        val records: MutableMap<String, CaughtFishRecord> = linkedMapOf(),
        val orbitIds: MutableList<String> = mutableListOf(),
        val roomIds: MutableList<String> = mutableListOf(),
        var roomMode: String = MODE_TANK,
        var totalCatches: Int = 0,
    )

    private fun loadState(store: MemoryStore): DexState {
        val raw = store.getMeta(META_FISH_DEX, "")
        val st = DexState()
        if (raw.isBlank()) return st
        runCatching {
            val obj = JSONObject(raw)
            val recArr = obj.optJSONArray("records") ?: JSONArray()
            for (i in 0 until recArr.length()) {
                val r = recArr.optJSONObject(i) ?: continue
                val sid = r.optString("speciesId")
                if (speciesById(sid) == null) continue
                st.records[sid] = CaughtFishRecord(
                    speciesId = sid,
                    count = r.optInt("count", 1).coerceAtLeast(1),
                    bestCm = r.optDouble("bestCm", 10.0).toFloat(),
                    firstCaughtAt = r.optLong("firstCaughtAt", System.currentTimeMillis()),
                    lastCaughtAt = r.optLong("lastCaughtAt", System.currentTimeMillis()),
                )
            }
            val orb = obj.optJSONArray("orbitIds") ?: JSONArray()
            for (i in 0 until orb.length()) {
                val id = orb.optString(i)
                if (id in st.records && id !in st.orbitIds && st.orbitIds.size < MAX_ORBIT_FISH) st.orbitIds.add(id)
            }
            val rm = obj.optJSONArray("roomIds") ?: JSONArray()
            for (i in 0 until rm.length()) {
                val id = rm.optString(i)
                if (id in st.records && id !in st.roomIds && st.roomIds.size < MAX_ROOM_FISH) st.roomIds.add(id)
            }
            val mode = obj.optString("roomMode", MODE_TANK)
            st.roomMode = if (mode in setOf(MODE_TANK, MODE_FLOAT, MODE_BOTH)) mode else MODE_TANK
            st.totalCatches = obj.optInt("totalCatches", st.records.values.sumOf { it.count })
        }
        return st
    }

    private fun saveState(store: MemoryStore, st: DexState) {
        val obj = JSONObject().apply {
            put("records", JSONArray().apply { st.records.values.forEach { put(it.toJson()) } })
            put("orbitIds", JSONArray(st.orbitIds))
            put("roomIds", JSONArray(st.roomIds))
            put("roomMode", st.roomMode)
            put("totalCatches", st.totalCatches)
        }
        store.setMeta(META_FISH_DEX, obj.toString())
    }

    /**
     * Resolves a bite into either a real catch or a gentle miss (when idle auto-reeling).
     * - Manual tap: 100% catch + strong boost to Rare & Legendary species!
     * - Idle auto-reel: ~68% catch (cozy surprise!) / ~32% peaceful miss so manual play still feels rewarding!
     */
    fun rollAndRecordCatch(
        store: MemoryStore,
        isManual: Boolean,
        onIsland: Boolean,
        isNight: Boolean,
        isMusic: Boolean,
        isCharging: Boolean,
    ): CatchOutcome {
        if (!isManual && Random.nextFloat() < 0.32f) {
            val miss = listOf(
                "呀，这条好滑溜，轻轻游走啦~ 换个角度继续等",
                "唔差一点点！没关系，甩杆再钓一会儿~",
                "浮标晃了晃又平静了，看来它在跟我捉迷藏呢",
            ).random()
            return CatchOutcome(caught = false, missLine = miss)
        }

        // Compute contextual weights for all 14 species
        val weights = CATALOG.map { sp ->
            var w = when (sp.rarity) {
                "common" -> if (isManual) 18.0 else 44.0
                "uncommon" -> if (isManual) 26.0 else 32.0
                "rare" -> if (isManual) 30.0 else 14.0
                else -> if (isManual) 13.0 else 3.2 // legendary
            }
            if (sp.id == "note_angel" && isMusic) w *= 3.4
            if (sp.id == "spark_eel" && isCharging) w *= 3.4
            if ((sp.id == "moon_jelly" || sp.id == "starlight_koi" || sp.id == "lantern_puffer") && isNight) w *= 2.8
            if (sp.id == "cloud_whale_calf" && onIsland) w *= 4.2
            if ((sp.id == "crystal_angelfish" || sp.id == "aurora_dragonfish") && isManual) w *= 1.8
            w
        }
        val totalW = weights.sum().coerceAtLeast(1.0)
        var pick = Random.nextDouble() * totalW
        var chosen = CATALOG.first()
        for (i in CATALOG.indices) {
            pick -= weights[i]
            if (pick <= 0.0) {
                chosen = CATALOG[i]
                break
            }
        }

        // Size roll with cute slight bias toward bigger specimens on manual catches
        val t = (Random.nextFloat() * 0.65f + Random.nextFloat() * 0.35f + if (isManual) 0.12f else 0f).coerceIn(0f, 1f)
        val rawCm = chosen.minCm + (chosen.maxCm - chosen.minCm) * t
        val sizeCm = (rawCm * 10f).roundToInt() / 10f

        val now = System.currentTimeMillis()
        val st = loadState(store)
        val prev = st.records[chosen.id]
        val isNewSpecies = prev == null
        val isNewRecord = prev != null && sizeCm > prev.bestCm

        st.records[chosen.id] = if (prev == null) {
            CaughtFishRecord(chosen.id, 1, sizeCm, now, now)
        } else {
            prev.copy(
                count = prev.count + 1,
                bestCm = maxOf(prev.bestCm, sizeCm),
                lastCaughtAt = now,
            )
        }
        st.totalCatches += 1

        // Auto-place first few newly discovered fish into the room (and very first fish orbiting her!)
        // so the user immediately sees their catch come alive without extra setup!
        if (isNewSpecies && st.roomIds.size < 3 && chosen.id !in st.roomIds) {
            st.roomIds.add(chosen.id)
        }
        if (isNewSpecies && st.orbitIds.isEmpty()) {
            st.orbitIds.add(chosen.id)
        }
        saveState(store, st)

        val bonus = if (isNewSpecies) chosen.coinReward + 4 else chosen.coinReward
        store.addStarCoins(bonus)
        val kindTag = if (isManual) "亲手收杆" else "在高台挂机垂钓"
        store.logEvent("fishing", "${kindTag}钓到了一条${rarityLabel(chosen.rarity)}「${chosen.name}」（${sizeCm}cm）")

        return CatchOutcome(
            caught = true,
            species = chosen,
            sizeCm = sizeCm,
            isNewSpecies = isNewSpecies,
            isNewRecord = isNewRecord,
            coinsEarned = bonus,
        )
    }

    /** Toggles whether a caught species orbits around her in 3D on the desktop & in the room (max 3). */
    fun toggleOrbitFish(store: MemoryStore, speciesId: String): Pair<Boolean, String> {
        val sp = speciesById(speciesId) ?: return false to "找不到这条鱼"
        val st = loadState(store)
        if (speciesId !in st.records) return false to "还没钓到过「${sp.name}」哦"
        return if (speciesId in st.orbitIds) {
            st.orbitIds.remove(speciesId)
            saveState(store, st)
            true to "已让「${sp.name}」先去休息啦"
        } else {
            if (st.orbitIds.size >= MAX_ORBIT_FISH) {
                st.orbitIds.removeAt(0)
            }
            st.orbitIds.add(speciesId)
            saveState(store, st)
            true to "「${sp.name}」现在会围着她游圈圈啦 ✨"
        }
    }

    /** Toggles whether a caught species swims in the two-story room (max 6). */
    fun toggleRoomFish(store: MemoryStore, speciesId: String): Pair<Boolean, String> {
        val sp = speciesById(speciesId) ?: return false to "找不到这条鱼"
        val st = loadState(store)
        if (speciesId !in st.records) return false to "还没钓到过「${sp.name}」哦"
        return if (speciesId in st.roomIds) {
            st.roomIds.remove(speciesId)
            saveState(store, st)
            true to "已把「${sp.name}」从小屋收进图鉴啦"
        } else {
            if (st.roomIds.size >= MAX_ROOM_FISH) {
                st.roomIds.removeAt(0)
            }
            st.roomIds.add(speciesId)
            saveState(store, st)
            true to "「${sp.name}」放进两层小家游起来啦 🐠"
        }
    }

    fun setRoomDisplayMode(store: MemoryStore, mode: String): String {
        val clean = if (mode in setOf(MODE_TANK, MODE_FLOAT, MODE_BOTH)) mode else MODE_TANK
        val st = loadState(store)
        st.roomMode = clean
        saveState(store, st)
        return when (clean) {
            MODE_FLOAT -> "已切换为「屋里半空自由游」✨"
            MODE_BOTH -> "已切换为「玻璃鱼缸 + 屋里半空一起游」🌊"
            else -> "已切换为「1楼透明玻璃鱼缸」🐠"
        }
    }

    /** Compact JSON array of active orbiting fish species specs for pet.js & room.js 3D orbiters. */
    fun orbitFishJson(store: MemoryStore): JSONArray {
        val st = loadState(store)
        val arr = JSONArray()
        for (id in st.orbitIds) {
            val sp = speciesById(id) ?: continue
            arr.put(sp.toCatalogJson())
        }
        return arr
    }

    /** Full FishDex snapshot for Room UI, Aquarium 3D meshes & Orbiting 3D meshes. */
    fun exportDexJson(store: MemoryStore): JSONObject {
        val st = loadState(store)
        val items = JSONArray()
        for (sp in CATALOG) {
            val rec = st.records[sp.id]
            val j = sp.toCatalogJson().apply {
                put("caught", rec != null)
                put("count", rec?.count ?: 0)
                put("bestCm", rec?.bestCm?.toDouble() ?: 0.0)
                put("firstCaughtAt", rec?.firstCaughtAt ?: 0L)
                put("lastCaughtAt", rec?.lastCaughtAt ?: 0L)
                put("inOrbit", sp.id in st.orbitIds)
                put("inRoom", sp.id in st.roomIds)
            }
            items.put(j)
        }
        val roomFish = JSONArray()
        for (id in st.roomIds) {
            speciesById(id)?.let { roomFish.put(it.toCatalogJson()) }
        }
        val orbitFish = JSONArray()
        for (id in st.orbitIds) {
            speciesById(id)?.let { orbitFish.put(it.toCatalogJson()) }
        }
        return JSONObject().apply {
            put("discovered", st.records.size)
            put("totalSpecies", CATALOG.size)
            put("totalCatches", st.totalCatches)
            put("roomMode", st.roomMode)
            put("orbitIds", JSONArray(st.orbitIds))
            put("roomIds", JSONArray(st.roomIds))
            put("orbitFish", orbitFish)
            put("roomFish", roomFish)
            put("items", items)
        }
    }
}
