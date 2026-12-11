package org.nookling.phone

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import java.util.Calendar

data class PhoneSnapshot(
    val batteryPct: Int,
    val isCharging: Boolean,
    val isLowBattery: Boolean,
    val isMusicPlaying: Boolean,
    val isLateNight: Boolean,
    val hour: Int,
) {
    /** Concise, natural Chinese hint injected into her prompts (empty when nothing notable). */
    fun promptHint(): String {
        val parts = mutableListOf<String>()
        if (isLowBattery && !isCharging && batteryPct in 1..15) {
            parts.add("手机电量只剩 ${batteryPct}% 了（还没插充电线）")
        } else if (isCharging && batteryPct in 1..99) {
            parts.add("手机正在充电（电量 ${batteryPct}%）")
        }
        if (isMusicPlaying) {
            parts.add("手机这会儿正在放音乐")
        }
        if (isLateNight) {
            parts.add("现在已经很晚了（${hour}点多）")
        }
        return parts.joinToString("；")
    }
}

/**
 * Zero-permission, privacy-clean real device state reader:
 * - Battery percentage & charging status (sticky ACTION_BATTERY_CHANGED)
 * - Whether music/media audio is currently playing (AudioManager.isMusicActive — never reads song titles!)
 * - Late-night local clock awareness
 */
object PhoneState {

    fun snapshot(context: Context): PhoneSnapshot {
        val bat = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 80
        val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val musicPlaying = runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val basic = am?.isMusicActive == true
            val activeCfg = if (!basic && Build.VERSION.SDK_INT >= 26 && am != null) {
                am.activePlaybackConfigurations.any { cfg ->
                    val usage = cfg.audioAttributes.usage
                    usage == AudioAttributes.USAGE_MEDIA || usage == AudioAttributes.USAGE_UNKNOWN
                }
            } else {
                false
            }
            basic || activeCfg || MessageNoticeService.hasActiveMediaPlayback(context)
        }.getOrDefault(false)

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val lateNight = hour >= 23 || hour < 5

        return PhoneSnapshot(
            batteryPct = pct,
            isCharging = charging,
            isLowBattery = pct in 1..15 && !charging,
            isMusicPlaying = musicPlaying,
            isLateNight = lateNight,
            hour = hour,
        )
    }
}
