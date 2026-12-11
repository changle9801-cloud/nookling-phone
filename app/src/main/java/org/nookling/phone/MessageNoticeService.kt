package org.nookling.phone

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Privacy-first NotificationListenerService for "敲屏幕提醒有人找你":
 * - Detects incoming WeChat, SMS, QQ, Feishu/DingTalk/WeCom, missed calls, and optional other messages.
 * - NEVER saves, logs, or uploads private notification body text; only classifies app category + optional
 *   sanitized sender title (and locally checks whether an SMS is a verification code without reading the digits).
 * - Deduplicates rapid notification updates and applies clean cooldowns so busy group chats never spam knocks.
 */
class MessageNoticeService : NotificationListenerService() {

    data class IncomingNotice(
        val packageName: String,
        val appLabel: String,
        val category: String, // "chat" | "sms" | "work" | "other"
        val sender: String,
        val isOtp: Boolean,
        val isMissedCall: Boolean,
        val contentIntent: PendingIntent?,
    )

    companion object {
        private const val TAG = Pages.TAG

        @Volatile
        var current: MessageNoticeService? = null
            private set

        val running: Boolean
            get() = current != null

        fun isEnabledInSettings(context: Context): Boolean {
            if (current != null) return true
            val flat = runCatching {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            }.getOrNull().orEmpty()
            if (flat.isBlank()) return false
            val pkg = context.packageName
            return flat.split(':').any { entry ->
                val cn = ComponentName.unflattenFromString(entry.trim())
                cn != null && cn.packageName == pkg && cn.className.endsWith("MessageNoticeService")
            }
        }

        /** "active" = bound & listening, "stalled" = granted in Settings but OEM killed process, "off" = not granted. */
        fun status(context: Context): String = when {
            current != null -> "active"
            isEnabledInSettings(context) -> "stalled"
            else -> "off"
        }

        /** Uses MediaSessionManager (when Notification Listener is active) to reliably detect music playback (never reads titles!). */
        fun hasActiveMediaPlayback(context: Context): Boolean {
            if (current == null) return false
            return runCatching {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
                val controllers = msm.getActiveSessions(ComponentName(context, MessageNoticeService::class.java))
                controllers.any { ctrl ->
                    val st = ctrl.playbackState?.state
                    st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
                }
            }.getOrDefault(false)
        }

        private val CHAT_PACKAGES = mapOf(
            "com.tencent.mm" to "微信",
            "com.tencent.mobileqq" to "QQ",
            "com.tencent.tim" to "TIM",
            "org.telegram.messenger" to "Telegram",
            "org.telegram.messenger.web" to "Telegram",
            "com.whatsapp" to "WhatsApp",
            "com.xingin.xhs" to "小红书",
            "com.ss.android.ugc.aweme" to "抖音",
            "com.sina.weibo" to "微博",
            "com.discord" to "Discord",
            "jp.naver.line.android" to "LINE",
            "com.facebook.orca" to "Messenger",
        )

        private val SMS_PACKAGES = setOf(
            "com.android.mms",
            "com.hihonor.mms",
            "com.huawei.mms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.coloros.mms",
            "com.vivo.message",
            "com.miui.mms",
            "com.android.messaging",
        )

        private val CALL_PACKAGES = setOf(
            "com.android.dialer",
            "com.google.android.dialer",
            "com.hihonor.contacts",
            "com.huawei.contacts",
            "com.android.contacts",
            "com.android.server.telecom",
            "com.android.incallui",
        )

        private val WORK_PACKAGES = mapOf(
            "com.tencent.wework" to "企业微信",
            "com.alibaba.android.rimet" to "钉钉",
            "com.ss.android.lark" to "飞书",
            "com.larksuite.suite" to "飞书",
            "com.tencent.androidqqmail" to "QQ邮箱",
            "com.netease.mail" to "网易邮箱",
            "com.google.android.gm" to "Gmail",
            "com.hihonor.email" to "邮件",
            "com.huawei.email" to "邮件",
            "com.microsoft.office.outlook" to "Outlook",
        )

        private val NOISE_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.hihonor.systemmanager",
            "com.huawei.systemmanager",
            "com.android.providers.downloads",
            "com.android.vending",
            "com.hihonor.appmarket",
            "com.huawei.appmarket",
            "com.android.settings",
            "com.android.bluetooth",
            "com.android.deskclock",
            "com.hihonor.deskclock",
            "com.netease.cloudmusic",
            "com.tencent.qqmusic",
            "com.kugou.android",
            "com.spotify.music",
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private val lastKeyAt = LinkedHashMap<String, Long>(32, 0.75f, true)
    private val lastPkgAt = HashMap<String, Long>()
    private var lastGlobalAt = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        current = this
        Log.i(TAG, "MessageNoticeService connected")
    }

    override fun onListenerDisconnected() {
        if (current === this) current = null
        Log.i(TAG, "MessageNoticeService disconnected")
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg in NOISE_PACKAGES) return

        val prefs = Prefs(this)
        if (!prefs.notifyKnockEnabled) return
        if (AppTracker.isSensitive(pkg, prefs.extraBlacklist)) return

        val n = sbn.notification ?: return
        val flags = n.flags
        // Skip ongoing foreground services, music players, progress bars, group summaries & silent updates
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT ||
            n.category == Notification.CATEGORY_PROGRESS ||
            n.category == Notification.CATEGORY_SERVICE ||
            n.category == Notification.CATEGORY_STATUS ||
            n.category == Notification.CATEGORY_ALARM ||
            n.category == Notification.CATEGORY_SYSTEM
        ) return

        val extras = n.extras
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (rawTitle.isEmpty() && rawText.isEmpty()) return

        // Ignore background status banners (e.g. "微信正在后台运行", "正在下载", "已连接")
        val combined = "$rawTitle $rawText"
        if (combined.contains("正在运行") || combined.contains("后台运行") ||
            combined.contains("正在下载") || combined.contains("正在同步") ||
            combined.contains("正在连接") || combined.contains("微信已登录")
        ) return

        val (category, appLabel, isMissedCall) = classify(pkg, n, combined) ?: return
        val allowed = when (category) {
            "chat" -> prefs.notifyKnockChat
            "sms" -> prefs.notifyKnockSms
            "work" -> prefs.notifyKnockWork
            else -> prefs.notifyKnockOther
        }
        if (!allowed) return

        val now = SystemClock.uptimeMillis()
        val key = sbn.key ?: "$pkg:${sbn.id}"
        val prevKeyAt = lastKeyAt[key] ?: 0L
        if (now - prevKeyAt < 7_000L) return
        val prevPkgAt = lastPkgAt[pkg] ?: 0L
        if (now - prevPkgAt < 18_000L) return
        if (now - lastGlobalAt < 11_000L) return

        lastKeyAt[key] = now
        if (lastKeyAt.size > 40) {
            val oldest = lastKeyAt.keys.firstOrNull()
            if (oldest != null) lastKeyAt.remove(oldest)
        }
        lastPkgAt[pkg] = now
        lastGlobalAt = now

        val isOtp = category == "sms" && (
            combined.contains("验证码") || combined.contains("校验码") ||
                combined.contains("动态码") || combined.contains("动态密码") ||
                combined.lowercase().contains("verification code")
            )
        val sender = if (prefs.notifyKnockShowSender && !isOtp) {
            sanitizeSender(rawTitle, appLabel)
        } else {
            ""
        }

        val notice = IncomingNotice(
            packageName = pkg,
            appLabel = appLabel,
            category = category,
            sender = sender,
            isOtp = isOtp,
            isMissedCall = isMissedCall,
            contentIntent = n.contentIntent,
        )
        main.post {
            PetService.current?.onIncomingNotification(notice, isTest = false)
        }
    }

    private fun classify(pkg: String, n: Notification, combined: String): Triple<String, String, Boolean>? {
        CHAT_PACKAGES[pkg]?.let { return Triple("chat", it, false) }
        if (pkg in SMS_PACKAGES || pkg.contains(".mms") || pkg.contains(".messaging") || n.category == Notification.CATEGORY_MESSAGE) {
            return Triple("sms", "短信", false)
        }
        if (pkg in CALL_PACKAGES || n.category == Notification.CATEGORY_CALL) {
            val missed = combined.contains("未接") || combined.lowercase().contains("missed")
            if (!missed) return null
            return Triple("sms", "电话", true)
        }
        WORK_PACKAGES[pkg]?.let { return Triple("work", it, false) }
        if (n.category == Notification.CATEGORY_EMAIL) {
            return Triple("work", AppTracker.appLabel(this, pkg), false)
        }
        // Only treat non-empty social/message-like apps as "other" when opted in
        val label = AppTracker.appLabel(this, pkg)
        return Triple("other", label, false)
    }

    private fun sanitizeSender(rawTitle: String, appLabel: String): String {
        if (rawTitle.isBlank()) return ""
        var s = rawTitle
            .replace(Regex("^\\[\\d+条\\]\\s*"), "")
            .replace(Regex("\\(\\d+条新消息\\)$"), "")
            .replace(Regex("\\s*\\(\\d+\\)$"), "")
            .trim()
        if (s.isEmpty() || s.length > 14) return ""
        if (s.equals(appLabel, ignoreCase = true)) return ""
        val bad = listOf("新消息", "条消息", "微信", "QQ", "短信", "信息", "通知", "提醒", "验证码", "系统", "客服", "未接")
        if (bad.any { s.contains(it) }) return ""
        // Never speak raw phone numbers / numeric shortcodes (e.g. 10690xxx)
        val digits = s.count { it.isDigit() }
        if (digits >= 5) return ""
        return s
    }
}
