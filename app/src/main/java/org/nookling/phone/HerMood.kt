package org.nookling.phone

import java.util.Calendar

/**
 * How she feels right now, kept on the phone without asking the model:
 * - a mood that something set (a pat, a poke, being dropped, or the tag at the front of her own reply) and that
 *   wears off after a few minutes;
 * - under it, a resting mood from the clock and from quiet solo time: sleepy late at night, cozy solo living
 *   ("自在独处") when nobody has touched or talked to her for a while during the day (NEVER guilt-tripping!),
 *   otherwise calm;
 * - an energy 0..1 from the time of day.
 * The page shows it in how she stands and moves (assets/web/pet.js setMood); the prompts tell the model about it,
 * and the model answers with a [心情:…] tag that sets it again.
 */
object HerMood {

    const val CALM = "calm"
    const val COZY = "cozy"
    private val FROM_ZH = mapOf(
        "开心" to "happy", "高兴" to "happy",
        "兴奋" to "excited", "激动" to "excited",
        "害羞" to "shy",
        "困" to "sleepy", "犯困" to "sleepy",
        "闹别扭" to "sulky", "生气" to "sulky", "不爽" to "sulky",
        "惊讶" to "surprised", "吓到" to "surprised",
        "难过" to "sad", "委屈" to "sad",
        "自在" to COZY, "独处" to COZY, "惬意" to COZY, "自在独处" to COZY,
        "平静" to CALM,
    )
    private val TO_ZH = mapOf(
        "happy" to "开心", "excited" to "兴奋", "shy" to "害羞", "sleepy" to "困", "sulky" to "闹别扭",
        "surprised" to "惊讶", "sad" to "难过", "calm" to "平静", COZY to "自在独处",
    )
    private val TAG = Regex("[\\[【]\\s*心情\\s*[:：]\\s*([^\\]】]{1,6})\\s*[\\]】]")
    private const val SOLO_AFTER_MS = 25 * 60_000L

    /** For prompts that answer in words: put this in the system prompt. */
    const val TAG_RULE = "回复最开头先写一个心情标签 [心情:xx]（xx 从 开心/兴奋/害羞/困/闹别扭/惊讶/难过/平静 里选最贴近你此刻的一个；" +
        "对方看不到它），标签后面再接你要说的话。"

    private var set = CALM
    private var until = 0L
    private var why = ""
    private var lastTouchAt = System.currentTimeMillis()

    /** Called with (mood, energy, express): express means a reply just set it and she may show it at once. */
    var listener: ((String, Float, Boolean) -> Unit)? = null

    /** Someone touched or talked to her. */
    fun touched() {
        lastTouchAt = System.currentTimeMillis()
    }

    /** Set by something that happened, for some minutes. */
    fun set(mood: String, minutes: Int, reason: String, express: Boolean = false) {
        val clean = if (mood == "lonely") COZY else mood
        set = clean
        until = System.currentTimeMillis() + minutes * 60_000L
        why = reason
        listener?.invoke(current(), energy(), express)
    }

    /** The mood a reply's [心情:…] tag named (a word from FROM_ZH or the English name), for four minutes. */
    fun heard(word: String?, express: Boolean = true) {
        val mood = parse(word) ?: return
        set(mood, 4, "刚才自己说话时的心情", express)
    }

    fun parse(word: String?): String? {
        val w = word?.trim().orEmpty()
        if (w.isEmpty()) return null
        if (w == "lonely") return COZY
        FROM_ZH[w]?.let { return it }
        return if (w in TO_ZH.keys) w else FROM_ZH.entries.firstOrNull { w.contains(it.key) }?.value
    }

    /** Splits a reply into its mood tag (if any) and the words; every tag is taken out of the words. */
    fun take(raw: String): Pair<String?, String> {
        val first = TAG.find(raw)?.groupValues?.get(1)
        return first to TAG.replace(raw, "").trim()
    }

    fun current(now: Long = System.currentTimeMillis()): String {
        if (now < until) return set
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return when {
            hour >= 23 || hour < 6 -> "sleepy"
            now - lastTouchAt > SOLO_AFTER_MS -> COZY
            else -> CALM
        }
    }

    /** 0..1 from the time of day: low in the small hours, a dip after lunch, highest late morning. */
    fun energy(): Float {
        val c = Calendar.getInstance()
        val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
        return when {
            h < 6f -> 0.2f
            h < 9f -> 0.55f
            h < 12f -> 0.9f
            h < 14.5f -> 0.6f
            h < 19f -> 0.85f
            h < 23f -> 0.65f
            else -> 0.35f
        }
    }

    /** One line for the system prompt: how she feels and why. */
    fun promptLine(now: Long = System.currentTimeMillis()): String {
        val mood = current(now)
        val reason = when {
            now < until && why.isNotBlank() -> "（$why）"
            mood == "sleepy" -> "（夜深了）"
            mood == COZY -> "（自己正安静待着，翻翻小笔记或发会儿呆，很放松，绝不怪主人忙）"
            else -> ""
        }
        val e = energy()
        val energyWord = when {
            e < 0.4f -> "没什么精神"
            e < 0.7f -> "精神一般"
            else -> "精神不错"
        }
        return "你此刻的心情：${TO_ZH[mood] ?: "平静"}$reason，$energyWord。"
    }

    /** Short Chinese label for UI badges (e.g. ChatOverlay header pill). */
    fun currentLabelZh(): String = TO_ZH[current()] ?: "平静"
}
