package org.nookling.phone

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.Collator
import java.util.Locale

data class InstalledAppItem(
    val packageName: String,
    val appName: String,
    val iconDataUrl: String,
    val isBuiltInProtected: Boolean,
    val isBlocked: Boolean,
    val isNoRead: Boolean = false,
    val isFocusAllowed: Boolean = false,
    val isChat: Boolean = false,
)

data class AppUsageInfo(
    val packageName: String,
    val appName: String,
    val sessionMs: Long,
    val todayMs: Long,
    val isSensitive: Boolean,
) {
    fun summary(): String {
        val dur = AppTracker.formatDuration(sessionMs)
        val today = if (todayMs > sessionMs + 60_000L) "，今天累计 ${AppTracker.formatDuration(todayMs)}" else ""
        return "正在看「$appName」（已连续 $dur$today）"
    }
}

/**
 * Reads the current foreground app and how long the owner has been using it via UsageStatsManager.
 * Strictly respects a built-in privacy blacklist (banking, payment, password managers, lock/settings) so
 * she never peeks or captures during sensitive screens.
 */
object AppTracker {

    private val SENSITIVE_EXACT = setOf(
        "com.eg.android.AlipayGphone",
        "com.unionpay",
        "com.icbc",
        "com.chinamworld.main",
        "com.chinamworld.bocmbci",
        "com.android.bankabc",
        "cmb.pb",
        "com.pingan.paces.ccms",
        "com.onepassword.android",
        "com.x8bit.bitwarden",
        "keepass2android.keepass2android",
        "com.android.settings",
        "com.android.systemui",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "bank", "wallet", "pay", "password", "authenticator", "keychain", "vault", "billing",
    )

    private val LAUNCHER_KEYWORDS = listOf(
        "launcher", "home", "nexuslauncher", "trebuchet", "miui.home", "hihonor.android.launcher", "huawei.android.launcher",
    )

    private val CHAT_PACKAGES = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.wework",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "com.whatsapp",
        "com.discord",
        "com.ss.android.lark",
        "com.alibaba.android.rimet",
    )

    private val FOCUS_SYSTEM_ALLOWED_KEYWORDS = listOf(
        "dialer", "incallui", "telecom", "phone", "emergency", "contacts", "deskclock", "alarm", "clock",
        "systemui", "inputmethod", "keyboard", "permissioncontroller",
    )

    fun isChatApp(packageName: String): Boolean = packageName in CHAT_PACKAGES

    /** True when Active Watch should stay visible on screen but NEVER capture/read this app's screen content. */
    fun isNoReadApp(packageName: String, prefs: Prefs): Boolean {
        if (packageName.isBlank()) return false
        return packageName in prefs.noReadApps
    }

    /** Always allow phone calls, emergency dialer, alarms, and system UI during Focus Screen-Lock. */
    fun isFocusSystemAllowed(packageName: String): Boolean {
        if (packageName.isBlank() || packageName == "android") return true
        val lower = packageName.lowercase()
        return FOCUS_SYSTEM_ALLOWED_KEYWORDS.any { it in lower }
    }

    fun isFocusAllowed(packageName: String, context: Context, prefs: Prefs): Boolean {
        if (packageName == context.packageName) return true
        if (isFocusSystemAllowed(packageName)) return true
        return packageName in prefs.focusWhitelistApps
    }

    fun hasPermission(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isBuiltInSensitive(packageName: String): Boolean {
        if (packageName in SENSITIVE_EXACT) return true
        val lower = packageName.lowercase()
        return SENSITIVE_KEYWORDS.any { it in lower }
    }

    fun isUserBlocked(packageName: String, prefs: Prefs): Boolean {
        if (packageName.isBlank()) return false
        if (packageName in prefs.blockedApps) return true
        val lower = packageName.lowercase()
        val extra = prefs.extraBlacklist
        if (extra.isNotBlank()) {
            val extras = extra.split(',', '\n', ';', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (extras.any { it == lower || it in lower }) return true
        }
        return false
    }

    fun isSensitive(packageName: String, prefs: Prefs): Boolean =
        isBuiltInSensitive(packageName) || isUserBlocked(packageName, prefs)

    fun isSensitive(packageName: String, extraBlacklist: String = ""): Boolean {
        if (isBuiltInSensitive(packageName)) return true
        val lower = packageName.lowercase()
        if (extraBlacklist.isNotBlank()) {
            val extras = extraBlacklist.split(',', '\n', ';', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (extras.any { it == lower || it in lower }) return true
        }
        return false
    }

    /**
     * Lists all launchable apps on the device (with tiny 40x40 WebP icon thumbnails) for the visual
     * "不能看的软件列表" checklist in Settings. Runs cleanly without QUERY_ALL_PACKAGES via <queries>.
     */
    fun listLaunchableAppsJson(context: Context, prefs: Prefs): String {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrNull().orEmpty()

        val blocked = prefs.allUserBlockedPackages()
        val noReadSet = prefs.noReadApps
        val focusSet = prefs.focusWhitelistApps
        val seen = HashSet<String>()
        val items = mutableListOf<InstalledAppItem>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = runCatching { ri.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: appLabel(context, pkg)
            val iconUrl = runCatching { drawableToThumbDataUrl(ri.loadIcon(pm)) }.getOrNull().orEmpty()
            val builtIn = isBuiltInSensitive(pkg)
            val isBlk = pkg in blocked || isUserBlocked(pkg, prefs)
            val isNoRd = pkg in noReadSet
            val isFoc = pkg in focusSet
            items.add(
                InstalledAppItem(
                    packageName = pkg,
                    appName = label,
                    iconDataUrl = iconUrl,
                    isBuiltInProtected = builtIn,
                    isBlocked = isBlk,
                    isNoRead = isNoRd,
                    isFocusAllowed = isFoc,
                    isChat = isChatApp(pkg),
                ),
            )
        }

        // Sort: locale-aware name order (JS sorts per-list so checked items float to top cleanly in each checklist!)
        val collator = Collator.getInstance(Locale.CHINA)
        items.sortWith { a, b -> collator.compare(a.appName, b.appName) }

        val arr = JSONArray()
        for (it in items) {
            arr.put(
                JSONObject()
                    .put("pkg", it.packageName)
                    .put("name", it.appName)
                    .put("icon", it.iconDataUrl)
                    .put("builtIn", it.isBuiltInProtected)
                    .put("blocked", it.isBlocked)
                    .put("noRead", it.isNoRead)
                    .put("focusAllowed", it.isFocusAllowed)
                    .put("isChat", it.isChat),
            )
        }
        return arr.toString()
    }

    private fun drawableToThumbDataUrl(drawable: Drawable?): String {
        if (drawable == null) return ""
        val size = 44
        val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            Bitmap.createScaledBitmap(drawable.bitmap, size, size, true)
        } else {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            out
        }
        val baos = ByteArrayOutputStream()
        val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        bmp.compress(fmt, 78, baos)
        if (drawable !is BitmapDrawable || bmp !== drawable.bitmap) {
            bmp.recycle()
        }
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return "data:image/webp;base64,$b64"
    }

    fun isLauncher(packageName: String): Boolean {
        val lower = packageName.lowercase()
        return LAUNCHER_KEYWORDS.any { it in lower }
    }

    /** Returns the foreground app info, or null if permission is missing / unavailable. */
    fun currentApp(context: Context, prefs: Prefs): AppUsageInfo? {
        if (!prefs.appAwareEnabled || !hasPermission(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = System.currentTimeMillis()
        val lookback = 4L * 3600L * 1000L
        val events = usm.queryEvents(now - lookback, now) ?: return null
        val ev = UsageEvents.Event()

        var activePkg: String? = null
        var activeSince = now
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            val isResumed = ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                (Build.VERSION.SDK_INT < 29 && @Suppress("DEPRECATION") (ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND))
            if (isResumed && ev.packageName != null) {
                if (ev.packageName != activePkg) {
                    activePkg = ev.packageName
                    activeSince = ev.timeStamp
                }
            }
        }

        // Fallback to most recently used app if no event in lookback window
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600L * 1000L, now)
        if (activePkg == null && !stats.isNullOrEmpty()) {
            val latest = stats.maxByOrNull { it.lastTimeUsed }
            if (latest != null) {
                activePkg = latest.packageName
                activeSince = latest.lastTimeUsed
            }
        }
        val pkg = activePkg ?: return null
        val todayMs = stats?.filter { it.packageName == pkg }?.sumOf { it.totalTimeInForeground } ?: 0L
        val sessionMs = (now - activeSince).coerceAtLeast(0L)
        val label = appLabel(context, pkg)
        return AppUsageInfo(
            packageName = pkg,
            appName = label,
            sessionMs = sessionMs,
            todayMs = maxOf(todayMs, sessionMs),
            isSensitive = isSensitive(pkg, prefs),
        )
    }

    fun appLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= 33) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info)?.toString()?.takeIf { it.isNotBlank() } ?: packageName
        } catch (_: Exception) {
            packageName.substringAfterLast('.')
        }
    }

    fun formatDuration(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val min = sec / 60L
        val hr = min / 60L
        return when {
            min < 1 -> "刚打开"
            hr < 1 -> "$min 分钟"
            else -> "${hr} 小时 ${min % 60} 分钟"
        }
    }
}
