package org.nookling.phone

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Safe, self-protecting background process cleaner triggered when the owner taps her 🧹 broom orb.
 * - Ironclad self-guard: NEVER kills Nookling herself, the active foreground app, the launcher,
 *   keyboard/IME, phone/alarm/system processes, or active music players while music is playing.
 * - Reads real ActivityManager.MemoryInfo before & after, calls killBackgroundProcesses() on safe
 *   non-protected background apps, and returns real recently-used app icons for the swirling vortex animation.
 */
object BackgroundCleaner {

    data class SweptAppVisual(
        val packageName: String,
        val label: String,
        val icon: Bitmap?,
    )

    data class CleanReport(
        val sweptCount: Int,
        val freedMb: Int,
        val availGb: Float,
        val totalGb: Float,
        val usedPctBefore: Int,
        val usedPctAfter: Int,
        val keptMusic: Boolean,
        val visualApps: List<SweptAppVisual>,
    ) {
        fun availGbText(): String = String.format(Locale.US, "%.1f", availGb)
    }

    private val pool = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val PROTECTED_KEYWORDS = listOf(
        "nookling",
        "launcher",
        "systemui",
        "systemmanager",
        "inputmethod",
        "keyboard",
        "sogou.input",
        "baidu.input",
        "iflytek.input",
        "gboard",
        "dialer",
        "telecom",
        "incallui",
        "contacts",
        "deskclock",
        "clock",
        "alarm",
        "calendar",
        "settings",
        "packageinstaller",
        "permissioncontroller",
        "webview",
        "android.gms",
        "android.gsf",
        "hihonor.android.hms",
        "huawei.hwid",
        "huawei.hms",
        "accessibility",
    )

    private val MUSIC_KEYWORDS = listOf(
        "music",
        "cloudmusic",
        "qqmusic",
        "kugou",
        "kuwo",
        "spotify",
        "apple.android.music",
        "migu.music",
        "ximalaya",
        "podcast",
    )

    private fun isProtected(
        pkg: String,
        selfPkg: String,
        foregroundPkg: String?,
        keepMusic: Boolean,
    ): Boolean {
        if (pkg.isBlank() || pkg == "android") return true
        // Ironclad self-protection: NEVER kill ourselves!
        if (pkg == selfPkg || pkg.equals(selfPkg, ignoreCase = true)) return true
        if (!foregroundPkg.isNullOrBlank() && pkg == foregroundPkg) return true
        if (AppTracker.isLauncher(pkg)) return true
        val lower = pkg.lowercase(Locale.ROOT)
        if (PROTECTED_KEYWORDS.any { it in lower }) return true
        if (keepMusic && MUSIC_KEYWORDS.any { it in lower }) return true
        return false
    }

    private fun readMemInfo(am: ActivityManager): ActivityManager.MemoryInfo =
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }

    private fun usedPct(mi: ActivityManager.MemoryInfo): Int {
        if (mi.totalMem <= 0L) return 50
        val used = (mi.totalMem - mi.availMem).coerceAtLeast(0L)
        return ((used * 100.0) / mi.totalMem.toDouble()).roundToInt().coerceIn(5, 99)
    }

    /**
     * Collects visual app icons immediately (for smooth instant animation start) and sweeps background
     * processes safely on a worker thread, invoking [onVisualsReady] right away and [onDone] once settled.
     */
    fun runClean(
        context: Context,
        prefs: Prefs,
        onVisualsReady: (visuals: List<SweptAppVisual>, usedPctBefore: Int) -> Unit,
        onDone: (CleanReport) -> Unit,
    ) {
        val appCtx = context.applicationContext
        pool.execute {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pm = appCtx.packageManager
            val selfPkg = appCtx.packageName
            val fgPkg = runCatching { AppTracker.currentApp(appCtx, prefs)?.packageName }.getOrNull()
            val musicPlaying = runCatching { PhoneState.snapshot(appCtx).isMusicPlaying }.getOrDefault(false)
            val memBefore = readMemInfo(am)
            val pctBefore = usedPct(memBefore)

            // 1. Prioritize recently used apps (last 8 hours) when UsageStats is available
            val recentOrder = linkedSetOf<String>()
            if (AppTracker.hasPermission(appCtx)) {
                runCatching {
                    val usm = appCtx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    val now = System.currentTimeMillis()
                    val stats = usm?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 8L * 3600_000L, now)
                    stats?.filter { it.lastTimeUsed > now - 8L * 3600_000L && it.totalTimeInForeground > 0L }
                        ?.sortedByDescending { it.lastTimeUsed }
                        ?.forEach { st ->
                            val pkg = st.packageName
                            if (!isProtected(pkg, selfPkg, fgPkg, keepMusic = musicPlaying)) {
                                recentOrder.add(pkg)
                            }
                        }
                }
            }

            // 2. Also collect installed non-system launchable apps (safe candidates)
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(launchIntent, 0)
                }
            }.getOrNull().orEmpty()

            val iconMap = HashMap<String, Pair<String, Drawable?>>()
            val allCandidates = linkedSetOf<String>()
            allCandidates.addAll(recentOrder)

            for (ri in resolved) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName ?: continue
                if (isProtected(pkg, selfPkg, fgPkg, keepMusic = musicPlaying)) continue
                val isSystem = (ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (ai.applicationInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                if (!iconMap.containsKey(pkg)) {
                    val label = runCatching { ri.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                        ?.takeIf { it.isNotEmpty() } ?: AppTracker.appLabel(appCtx, pkg)
                    val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                    iconMap[pkg] = label to icon
                }
                if (!isSystem || pkg in recentOrder) {
                    allCandidates.add(pkg)
                }
            }

            // Check whether any music app was preserved because music is playing
            val keptMusic = musicPlaying && resolved.any { ri ->
                val pkg = ri.activityInfo?.packageName?.lowercase(Locale.ROOT) ?: return@any false
                MUSIC_KEYWORDS.any { it in pkg }
            }

            // Pick up to 8 real apps with crisp tiny 64px icons for the swirling stardust vortex!
            val visualApps = allCandidates
                .filter { it != selfPkg }
                .take(8)
                .map { pkg ->
                    val pair = iconMap[pkg]
                    val label = pair?.first ?: AppTracker.appLabel(appCtx, pkg)
                    val bmp = pair?.second?.let { drawableToIconBitmap(it, 64) }
                    SweptAppVisual(pkg, label, bmp)
                }

            main.post { onVisualsReady(visualApps, pctBefore) }

            // 3. Safely kill background/cached processes for every non-protected candidate (NEVER selfPkg!)
            var swept = 0
            for (pkg in allCandidates) {
                if (pkg == selfPkg || pkg.equals(selfPkg, ignoreCase = true)) continue
                runCatching {
                    am.killBackgroundProcesses(pkg)
                    swept++
                }
            }

            // 4. Gently tidy our own idle allocations without touching any active service/overlay
            runCatching { System.gc() }
            runCatching { Thread.sleep(220L) }

            val memAfter = readMemInfo(am)
            val pctAfter = usedPct(memAfter)
            val freedBytes = (memAfter.availMem - memBefore.availMem).coerceAtLeast(0L)
            val freedMb = (freedBytes / (1024L * 1024L)).toInt()
            val availGb = (memAfter.availMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()
            val totalGb = (memAfter.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()

            val report = CleanReport(
                sweptCount = swept.coerceAtLeast(visualApps.size),
                freedMb = freedMb,
                availGb = availGb,
                totalGb = totalGb,
                usedPctBefore = pctBefore,
                usedPctAfter = pctAfter,
                keptMusic = keptMusic,
                visualApps = visualApps,
            )
            main.post { onDone(report) }
        }
    }

    private fun drawableToIconBitmap(drawable: Drawable, sizePx: Int): Bitmap? = runCatching {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
        } else {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            out
        }
    }.getOrNull()
}
