package org.nookling.phone

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Hand-tuned subtle tactile haptic feedback (strictly respects Prefs.hapticsEnabled).
 * Every pulse is short and delicate so knocking on glass, landing on a ledge, popping a soap bubble,
 * or double-tapping the hidden edge knock strip feels alive without ever feeling buzz-heavy.
 */
object Haptics {

    private fun vibrator(context: Context): Vibrator? {
        if (!Prefs(context).hapticsEnabled) return null
        return try {
            val v = if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (v?.hasVibrator() == true) v else null
        } catch (_: Exception) {
            null
        }
    }

    private fun oneShot(context: Context, ms: Long, amplitude: Int) {
        val v = vibrator(context) ?: return
        runCatching {
            val amp = amplitude.coerceIn(1, 255)
            v.vibrate(VibrationEffect.createOneShot(ms, amp))
        }
    }

    private fun waveform(context: Context, timings: LongArray, amplitudes: IntArray) {
        val v = vibrator(context) ?: return
        runCatching {
            v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        }
    }

    /** Single knuckle knock on the phone glass (paired to each ripple in knock_screen!). */
    fun knockTap(context: Context) = oneShot(context, 15L, 95)

    /** Crisp triple knuckle knock on glass when alerting about an incoming WeChat / SMS message! */
    fun notifyKnock(context: Context) =
        waveform(context, longArrayOf(0, 15, 110, 15, 160, 18), intArrayOf(0, 95, 0, 105, 0, 120))

    /** Soft weighted thud when landing on a ledge or screen bottom (impact 0..1). */
    fun land(context: Context, impact: Float) {
        val k = impact.coerceIn(0f, 1f)
        if (k < 0.14f) return
        val ms = (11L + (k * 16f).toLong()).coerceIn(11L, 27L)
        val amp = (55 + (k * 105f).toInt()).coerceIn(55, 160)
        oneShot(context, ms, amp)
    }

    /** Light tap acknowledgement on the side hidden knock strip. */
    fun edgeKnockTap(context: Context) = oneShot(context, 10L, 65)

    /** Double-knock confirmation pulse when summoning her from hidden mode. */
    fun edgeKnockSummon(context: Context) =
        waveform(context, longArrayOf(0, 12, 46, 18), intArrayOf(0, 80, 0, 115))

    /** Ultra-delicate micro-pop when a floating soap bubble bursts. */
    fun bubblePop(context: Context) = oneShot(context, 8L, 42)

    /** Playful zip pulse when she catches an invisible slide! */
    fun slideStart(context: Context) =
        waveform(context, longArrayOf(0, 10, 26, 14), intArrayOf(0, 58, 0, 92))

    /** Cheerful rising double pulse when the phone charger plugs in! */
    fun chargePlug(context: Context) =
        waveform(context, longArrayOf(0, 14, 52, 22), intArrayOf(0, 72, 0, 125))

    /** Feather-light tick on head pat / poke. */
    fun poke(context: Context) = oneShot(context, 9L, 52)

    /** Crisp micro-click when placing a Tic-Tac-Toe piece or tapping a game button. */
    fun gameTap(context: Context) = oneShot(context, 10L, 62)

    /** Snappy hit pop when whacking a normal mole. */
    fun gameHit(context: Context) = oneShot(context, 13L, 96)

    /** Sparkly double pulse when whacking a golden star mole! */
    fun gameBonus(context: Context) =
        waveform(context, longArrayOf(0, 12, 28, 18), intArrayOf(0, 95, 0, 145))

    /** Dull buzz warning when tapping a bomb or missing. */
    fun gameMiss(context: Context) =
        waveform(context, longArrayOf(0, 26, 36, 22), intArrayOf(0, 135, 0, 90))

    /** Joyful rising triad when winning Tic-Tac-Toe or catching her in Hide-and-Seek! */
    fun gameWin(context: Context) =
        waveform(context, longArrayOf(0, 12, 34, 15, 38, 22), intArrayOf(0, 72, 0, 108, 0, 150))

    /** Gentle sighing pulse when losing or time runs out. */
    fun gameLose(context: Context) =
        waveform(context, longArrayOf(0, 18, 48, 14), intArrayOf(0, 88, 0, 52))

    /** Warm gentle double heartbeat pulse when pressing palms across the glass. */
    fun palmPulse(context: Context) =
        waveform(context, longArrayOf(0, 12, 95, 16), intArrayOf(0, 54, 0, 84))

    /** Crisp cheerful slap pulse for high-five or catching her mid-fall. */
    fun highFive(context: Context) =
        waveform(context, longArrayOf(0, 16, 36, 12), intArrayOf(0, 118, 0, 76))
}
