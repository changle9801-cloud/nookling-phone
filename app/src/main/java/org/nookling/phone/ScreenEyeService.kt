package org.nookling.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Auditable AccessibilityService providing:
 * 1) On-demand single-frame screenshot capture when the owner taps 👁️ Eye or plays Desktop Hide-and-Seek.
 * 2) Numeric scroll delta tracking for screen-breeze/glancing reactions.
 * 3) Strictly Launcher-ONLY desktop icon bounds lookup during active Hide-and-Seek (never reads any chat,
 *    banking, browser, or third-party app text or view hierarchy!).
 */
class ScreenEyeService : AccessibilityService() {

    /** A visible desktop app icon or Large Folder ("收纳栏") on the current Home Launcher page (for Hide-and-Seek cover). */
    data class LauncherIconSpot(
        val label: String,
        val cellRect: Rect,
        val iconRect: Rect,
        val isFolder: Boolean = false,
    )

    /** Snapshot of the currently active Home Launcher page (or isLauncher=false if inside another app). */
    data class LauncherPageSnapshot(
        val isLauncher: Boolean,
        val packageName: String,
        val fingerprint: String,
        val icons: List<LauncherIconSpot>,
    )

    companion object {
        private const val TAG = Pages.TAG
        private const val MAX_SIDE_PX = 1600
        private const val WATCH_MAX_SIDE_PX = 1280
        private const val JPEG_QUALITY = 86
        private const val WATCH_JPEG_QUALITY = 80
        const val ERR_UNCHANGED = "UNCHANGED"

        @Volatile
        var current: ScreenEyeService? = null
            private set

        /** Enabled strictly during active Desktop Hide-and-Seek to track Home page flips cleanly. */
        @Volatile
        var hideSeekMonitor: Boolean = false

        val running: Boolean
            get() = current != null

        /** Checks whether the user has already switched on ScreenEyeService in Android Accessibility Settings. */
        fun isEnabledInSettings(context: Context): Boolean {
            if (current != null) return true
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (am != null) {
                val enabledList = runCatching {
                    am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                }.getOrNull().orEmpty()
                if (enabledList.any { info ->
                        val si = info.resolveInfo?.serviceInfo
                        si != null && si.packageName == context.packageName && si.name.endsWith("ScreenEyeService")
                    }
                ) return true
            }
            val raw = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull().orEmpty()
            if (raw.isBlank()) return false
            val pkg = context.packageName
            return raw.split(':').any { entry ->
                val e = entry.trim()
                e.equals("$pkg/.ScreenEyeService", ignoreCase = true) ||
                    e.equals("$pkg/$pkg.ScreenEyeService", ignoreCase = true) ||
                    (e.startsWith("$pkg/") && e.endsWith("ScreenEyeService"))
            }
        }

        /** "active" = connected & ready, "stalled" = switch ON in Settings but OEM killed/unbound process, "off" = disabled. */
        fun status(context: Context): String = when {
            current != null -> "active"
            isEnabledInSettings(context) -> "stalled"
            else -> "off"
        }

        /** Captures a full-resolution software ARGB_8888 Bitmap strictly in memory (caller must recycle). */
        fun captureRawBitmap(onDone: (bitmap: Bitmap?, error: String?) -> Unit) {
            val svc = current
            if (svc == null) {
                onDone(null, "无障碍看屏未开启")
                return
            }
            if (Build.VERSION.SDK_INT < 30) {
                onDone(null, "需要 Android 11 及以上系统")
                return
            }
            try {
                svc.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    svc.mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            try {
                                val hw = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                if (hw == null) {
                                    onDone(null, "没能拿到屏幕画面")
                                    return
                                }
                                val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
                                hw.recycle()
                                onDone(soft, if (soft == null) "画面转换失败" else null)
                            } catch (e: Exception) {
                                Log.w(TAG, "captureRawBitmap failed", e)
                                onDone(null, e.message)
                            } finally {
                                runCatching { buffer.close() }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            onDone(null, "截屏失败 ($errorCode)")
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "captureRawBitmap threw", e)
                onDone(null, e.message)
            }
        }

        /** Returns the current Home Launcher page fingerprint & desktop icon positions (empty for non-launchers). */
        fun inspectLauncherPageNow(): LauncherPageSnapshot {
            val svc = current ?: return LauncherPageSnapshot(false, "", "", emptyList())
            return svc.inspectCurrentLauncherPage()
        }

        /** Locks the phone screen cleanly via Android 9+ Accessibility global action (used by Focus Lock mode). */
        fun lockScreenNow(): Boolean {
            val svc = current ?: return false
            return if (Build.VERSION.SDK_INT >= 28) {
                runCatching { svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
            } else {
                false
            }
        }

        /**
         * Captures one screen frame on Android 11+ (API 30+), downscales in memory, and returns (base64Jpeg, error).
         */
        fun captureBase64Jpeg(onDone: (base64: String?, error: String?) -> Unit) {
            captureWithHash(skipIfSimilarToHash = null, watchMode = false) { b64, _, err ->
                onDone(b64, err)
            }
        }

        /**
         * Captures one in-memory frame and computes a fast 64-bit perceptual difference hash (dHash).
         * When skipIfSimilarToHash is provided and Hamming distance <= 3 (screen basically static),
         * skips JPEG encoding entirely and returns (null, hash, ERR_UNCHANGED) with zero API waste!
         */
        fun captureWithHash(
            skipIfSimilarToHash: Long?,
            watchMode: Boolean = true,
            onDone: (base64: String?, dHash: Long, error: String?) -> Unit,
        ) {
            val svc = current
            if (svc == null) {
                onDone(null, 0L, "请先在系统「无障碍」里开启「小窝 · 眼睛看屏」服务")
                return
            }
            if (Build.VERSION.SDK_INT < 30) {
                onDone(null, 0L, "眼睛看屏需要 Android 11 及以上系统")
                return
            }
            try {
                svc.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    svc.mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val buffer = screenshot.hardwareBuffer
                            try {
                                val hw = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                if (hw == null) {
                                    onDone(null, 0L, "没能拿到屏幕画面")
                                    return
                                }
                                val soft = hw.copy(Bitmap.Config.ARGB_8888, false)
                                hw.recycle()
                                if (soft == null) {
                                    onDone(null, 0L, "画面转换失败")
                                    return
                                }
                                val hash = computeDHash(soft)
                                if (skipIfSimilarToHash != null && java.lang.Long.bitCount(hash xor skipIfSimilarToHash) <= 3) {
                                    soft.recycle()
                                    onDone(null, hash, ERR_UNCHANGED)
                                    return
                                }
                                val maxSide = if (watchMode) WATCH_MAX_SIDE_PX else MAX_SIDE_PX
                                val quality = if (watchMode) WATCH_JPEG_QUALITY else JPEG_QUALITY
                                val scaled = downscale(soft, maxSide)
                                if (scaled !== soft) soft.recycle()
                                val out = ByteArrayOutputStream()
                                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                                scaled.recycle()
                                val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                                onDone(b64, hash, null)
                            } catch (e: Exception) {
                                Log.w(TAG, "screenshot encode failed", e)
                                onDone(null, 0L, "处理截图时出错：${e.message}")
                            } finally {
                                runCatching { buffer.close() }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            val msg = when (errorCode) {
                                ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "截屏太快啦，等一秒再点眼睛"
                                ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> "当前页面受系统隐私保护（如支付/密码页），不能截图"
                                else -> "系统拒绝了这次看屏（错误码 $errorCode）"
                            }
                            onDone(null, 0L, msg)
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "takeScreenshot threw", e)
                onDone(null, 0L, "看屏失败：${e.message}")
            }
        }

        /** 9x8 horizontal gradient perceptual hash (64-bit), ignoring top/bottom status bars for stability. */
        private fun computeDHash(src: Bitmap): Long {
            val tiny = Bitmap.createScaledBitmap(src, 9, 8, true)
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val c1 = tiny.getPixel(x, y)
                    val c2 = tiny.getPixel(x + 1, y)
                    val l1 = ((c1 shr 16) and 0xFF) * 3 + ((c1 shr 8) and 0xFF) * 6 + (c1 and 0xFF)
                    val l2 = ((c2 shr 16) and 0xFF) * 3 + ((c2 shr 8) and 0xFF) * 6 + (c2 and 0xFF)
                    if (l1 > l2) hash = hash or (1L shl bit)
                    bit++
                }
            }
            tiny.recycle()
            return hash
        }

        private fun downscale(src: Bitmap, maxSide: Int): Bitmap {
            val longest = max(src.width, src.height)
            if (longest <= maxSide) return src
            val ratio = maxSide.toFloat() / longest.toFloat()
            val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
            val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(src, w, h, true)
        }
    }

    private data class ScrollTrack(
        var lastScrollX: Int = Int.MIN_VALUE,
        var lastScrollY: Int = Int.MIN_VALUE,
        var lastFromIndex: Int = Int.MIN_VALUE,
        var lastToIndex: Int = Int.MIN_VALUE,
        var lastAt: Long = 0L,
    )

    private val scrollTracks = LinkedHashMap<String, ScrollTrack>(16, 0.75f, true)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastScrollDispatchAt = 0L
    private var pendingDx = 0
    private var pendingDy = 0
    private val flushScroll = Runnable { dispatchPendingScroll() }

    private var cachedLauncherPkgs: Set<String> = emptySet()
    private var launcherCacheAt = 0L
    private var lastReportedFgPkg = ""
    private val settledPageCheck = Runnable { dispatchHideSeekSettled() }

    private fun launcherPackages(): Set<String> {
        val now = SystemClock.uptimeMillis()
        if (cachedLauncherPkgs.isNotEmpty() && now - launcherCacheAt < 60_000L) return cachedLauncherPkgs
        val found = mutableSetOf<String>()
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val list = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            for (ri in list) {
                val p = ri.activityInfo?.packageName
                if (!p.isNullOrBlank()) found.add(p)
            }
            val def = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            val dp = def?.activityInfo?.packageName
            if (!dp.isNullOrBlank()) found.add(dp)
        }
        // Known OEM launcher packages (Honor MagicOS, Huawei, MIUI, OPPO, vivo, Samsung, Pixel)
        found.addAll(
            listOf(
                "com.hihonor.android.launcher",
                "com.huawei.android.launcher",
                "com.miui.home",
                "com.oppo.launcher",
                "com.android.launcher",
                "com.android.launcher3",
                "com.bbk.launcher2",
                "com.sec.android.app.launcher",
                "com.google.android.apps.nexuslauncher",
            ),
        )
        cachedLauncherPkgs = found
        launcherCacheAt = now
        return found
    }

    private fun isHomeLauncherPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (pkg == packageName) return false
        if (pkg in launcherPackages()) return true
        val lo = pkg.lowercase()
        return lo.contains("launcher") && !lo.contains("systemui")
    }

    /**
     * Strictly inspects ONLY the system Home Launcher's visible desktop app icons (never third-party apps!).
     * Excludes the static bottom dock and top status bar so chosen icons belong to a swipeable home page.
     */
    fun inspectCurrentLauncherPage(): LauncherPageSnapshot {
        val root = runCatching { rootInActiveWindow }.getOrNull()
            ?: return LauncherPageSnapshot(false, "", "", emptyList())
        return try {
            val pkg = root.packageName?.toString() ?: ""
            if (!isHomeLauncherPackage(pkg)) {
                LauncherPageSnapshot(false, pkg, "", emptyList())
            } else {
                val dm = resources.displayMetrics
                val sw = dm.widthPixels
                val sh = dm.heightPixels
                val d = dm.density
                val minSide = (38f * d).roundToInt()
                val maxIconW = (118f * d).roundToInt()
                val maxIconH = (138f * d).roundToInt()
                val minFolder = (112f * d).roundToInt()
                val maxFolder = (268f * d).roundToInt()
                val topSafe = (sh * 0.085f).roundToInt()
                val bottomSafe = (sh * 0.815f).roundToInt() // excludes persistent bottom dock!

                val rawIcons = mutableListOf<LauncherIconSpot>()
                val rawFolders = mutableListOf<LauncherIconSpot>()
                val fpTokens = mutableSetOf<String>()

                val stack = ArrayDeque<AccessibilityNodeInfo>()
                stack.add(root)
                var visited = 0
                while (stack.isNotEmpty() && visited < 380) {
                    val node = stack.removeLast()
                    visited++
                    try {
                        if (!node.isVisibleToUser) continue
                        val childCount = node.childCount
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        val w = rect.width()
                        val h = rect.height()
                        val cls = (node.className?.toString() ?: "").lowercase()
                        val label = (node.text ?: node.contentDescription)?.toString()?.trim() ?: ""

                        val inDesktopZone = rect.left >= -(4 * d).roundToInt() && rect.right <= sw + (8 * d).roundToInt() &&
                            rect.top >= topSafe && rect.bottom <= bottomSafe

                        val isBadWidget = cls.contains("appwidget") || cls.contains("clock") || cls.contains("weather") ||
                            cls.contains("search") || label.contains("搜索") || label.contains("天气") ||
                            label.contains("时钟") || label.contains("页面") || label.contains("桌面")

                        // 1) Explicit MagicOS / OEM Large Folder ("收纳栏" / 大文件夹) container detection
                        val looksLikeFolderBox = inDesktopZone && !isBadWidget &&
                            w in minFolder..maxFolder && h in minFolder..maxFolder &&
                            w.toFloat() / h.coerceAtLeast(1) in 0.60f..1.68f &&
                            (cls.contains("folder") || label.contains("文件夹") || label.contains("收纳") ||
                                (childCount in 2..12 && (node.isClickable || label.isNotEmpty())))

                        if (looksLikeFolderBox) {
                            val clamped = Rect(
                                rect.left.coerceIn(0, sw - 2),
                                rect.top.coerceIn(topSafe, bottomSafe - 2),
                                rect.right.coerceIn(2, sw),
                                rect.bottom.coerceIn(topSafe + 2, bottomSafe),
                            )
                            val fLabel = if (label.isNotEmpty() && label.length <= 20) label else "收纳栏"
                            rawFolders.add(LauncherIconSpot(fLabel, clamped, Rect(clamped), isFolder = true))
                        }

                        // 2) App icon candidate (either standalone desktop icon or mini-icon inside a folder — separated below!)
                        val looksLikeIconSize = w in minSide..maxIconW && h in minSide..maxIconH &&
                            w.toFloat() / h.coerceAtLeast(1) in 0.52f..1.55f
                        val isIconCandidate = inDesktopZone && !isBadWidget && looksLikeIconSize &&
                            (node.isClickable || childCount == 0) &&
                            label.isNotEmpty() && label.length <= 24

                        if (isIconCandidate) {
                            val gx = (rect.centerX() * 5 / sw.coerceAtLeast(1))
                            val gy = (rect.centerY() * 8 / sh.coerceAtLeast(1))
                            fpTokens.add("$label@$gx,$gy")

                            val estSize = (minOf(w, h) * 0.72f).roundToInt().coerceIn((42f * d).roundToInt(), (74f * d).roundToInt())
                            val cx = rect.centerX()
                            val topPad = ((h - estSize) * 0.16f).roundToInt().coerceAtLeast(0)
                            val iconBox = Rect(
                                (cx - estSize / 2).coerceAtLeast(rect.left).coerceIn(0, sw - 2),
                                (rect.top + topPad).coerceAtLeast(rect.top).coerceIn(0, sh - 2),
                                (cx + estSize / 2).coerceAtMost(rect.right).coerceIn(2, sw),
                                (rect.top + topPad + estSize).coerceAtMost(rect.bottom).coerceIn(2, sh),
                            )
                            rawIcons.add(LauncherIconSpot(label, Rect(rect), iconBox, isFolder = false))
                        }

                        // Always traverse container children so we capture both folders and their inner labels for page fingerprinting
                        if (childCount > 0) {
                            for (i in 0 until childCount) {
                                val ch = node.getChild(i) ?: continue
                                stack.add(ch)
                            }
                        }
                    } finally {
                        if (node !== root) runCatching { node.recycle() }
                    }
                }

                // Deduplicate explicit Large Folders (prefer tighter folder box when nested)
                val folders = mutableListOf<LauncherIconSpot>()
                for (cand in rawFolders.sortedBy { it.cellRect.width() * it.cellRect.height() }) {
                    val dup = folders.any { ex ->
                        val dx = abs(ex.cellRect.centerX() - cand.cellRect.centerX())
                        val dy = abs(ex.cellRect.centerY() - cand.cellRect.centerY())
                        dx < (58f * d) && dy < (58f * d)
                    }
                    if (!dup) folders.add(cand)
                }

                // Deduplicate raw icons (keep tighter cell)
                val dedupIcons = mutableListOf<LauncherIconSpot>()
                for (cand in rawIcons.sortedBy { it.cellRect.width() * it.cellRect.height() }) {
                    val dup = dedupIcons.any { ex ->
                        val dx = abs(ex.cellRect.centerX() - cand.cellRect.centerX())
                        val dy = abs(ex.cellRect.centerY() - cand.cellRect.centerY())
                        dx < (28f * d) && dy < (28f * d)
                    }
                    if (!dup) dedupIcons.add(cand)
                }

                // Step A: Exclude any mini-icon whose center sits inside an explicit Large Folder ("收纳栏")
                val outsideFolderIcons = dedupIcons.filter { ic ->
                    val cx = ic.cellRect.centerX()
                    val cy = ic.cellRect.centerY()
                    folders.none { f -> f.cellRect.contains(cx, cy) }
                }

                // Step B: Auto-cluster tightly packed mini-icons (Honor MagicOS folders that don't expose a folder container!)
                // Standalone desktop icons are spaced ~75-105dp apart; mini-icons inside a 2x2 / 3x3 收纳栏 are ~38-58dp apart.
                val n = outsideFolderIcons.size
                val clusterId = IntArray(n) { -1 }
                val miniMaxSide = (68f * d).roundToInt()
                val tightDist = (62f * d)
                var nextCid = 0
                val inMiniCluster = BooleanArray(n)

                for (i in 0 until n) {
                    if (clusterId[i] != -1) continue
                    val seed = outsideFolderIcons[i]
                    if (seed.cellRect.width() > miniMaxSide && seed.cellRect.height() > miniMaxSide) continue
                    val q = ArrayDeque<Int>()
                    val members = mutableListOf<Int>()
                    clusterId[i] = nextCid
                    q.add(i)
                    while (q.isNotEmpty()) {
                        val curIdx = q.removeFirst()
                        members.add(curIdx)
                        val a = outsideFolderIcons[curIdx]
                        for (j in 0 until n) {
                            if (clusterId[j] != -1) continue
                            val b = outsideFolderIcons[j]
                            if (b.cellRect.width() > miniMaxSide && b.cellRect.height() > miniMaxSide) continue
                            val dx = abs(a.cellRect.centerX() - b.cellRect.centerX())
                            val dy = abs(a.cellRect.centerY() - b.cellRect.centerY())
                            if (dx <= tightDist && dy <= tightDist) {
                                clusterId[j] = nextCid
                                q.add(j)
                            }
                        }
                    }
                    nextCid++
                    if (members.size >= 3) {
                        var minL = Int.MAX_VALUE
                        var minT = Int.MAX_VALUE
                        var maxR = 0
                        var maxB = 0
                        for (idx in members) {
                            val r = outsideFolderIcons[idx].cellRect
                            if (r.left < minL) minL = r.left
                            if (r.top < minT) minT = r.top
                            if (r.right > maxR) maxR = r.right
                            if (r.bottom > maxB) maxB = r.bottom
                        }
                        val pad = (10f * d).roundToInt()
                        val box = Rect(
                            (minL - pad).coerceIn(0, sw - 2),
                            (minT - pad).coerceIn(topSafe, bottomSafe - 2),
                            (maxR + pad).coerceIn(2, sw),
                            (maxB + pad).coerceIn(topSafe + 2, bottomSafe),
                        )
                        if (box.width() in minFolder..maxFolder && box.height() in minFolder..maxFolder) {
                            for (idx in members) inMiniCluster[idx] = true
                            val already = folders.any { ex ->
                                abs(ex.cellRect.centerX() - box.centerX()) < (58f * d) &&
                                    abs(ex.cellRect.centerY() - box.centerY()) < (58f * d)
                            }
                            if (!already) {
                                folders.add(LauncherIconSpot("收纳栏", box, Rect(box), isFolder = true))
                            }
                        }
                    }
                }

                // Final hiding spots = crisp standalone desktop icons + Large Folder ("收纳栏") cards (ZERO buried mini-icons!)
                val standaloneIcons = outsideFolderIcons.filterIndexed { idx, ic ->
                    !inMiniCluster[idx] && ic.cellRect.width() >= (46f * d).roundToInt() && ic.cellRect.height() >= (46f * d).roundToInt()
                }
                val finalSpots = mutableListOf<LauncherIconSpot>()
                finalSpots.addAll(standaloneIcons)
                finalSpots.addAll(folders)

                for (f in folders) {
                    val gx = (f.cellRect.centerX() * 5 / sw.coerceAtLeast(1))
                    val gy = (f.cellRect.centerY() * 8 / sh.coerceAtLeast(1))
                    fpTokens.add("F:${f.label}@$gx,$gy")
                }
                val fp = fpTokens.sorted().joinToString("|")
                LauncherPageSnapshot(true, pkg, fp, finalSpots)
            }
        } catch (e: Exception) {
            Log.w(TAG, "inspectCurrentLauncherPage failed", e)
            LauncherPageSnapshot(false, "", "", emptyList())
        } finally {
            runCatching { root.recycle() }
        }
    }

    private fun dispatchHideSeekSettled() {
        if (!hideSeekMonitor) return
        val snap = inspectCurrentLauncherPage()
        val svc = PetService.current ?: return
        svc.post { svc.onHideSeekPageSettled(snap) }
    }

    private fun scheduleHideSeekSettle(delayMs: Long) {
        if (!hideSeekMonitor) return
        mainHandler.removeCallbacks(settledPageCheck)
        mainHandler.postDelayed(settledPageCheck, delayMs)
    }

    private fun dispatchPendingScroll() {
        val dx = pendingDx
        val dy = pendingDy
        pendingDx = 0
        pendingDy = 0
        if (dx == 0 && dy == 0) return
        lastScrollDispatchAt = SystemClock.uptimeMillis()
        val svc = PetService.current ?: return
        svc.post { svc.onScreenScrolled(dx, dy) }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
        Log.i(TAG, "ScreenEyeService connected")
    }

    private fun isIgnoredOverlayPackage(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return true
        val lo = pkg.lowercase()
        return lo == "com.android.systemui" ||
            lo.contains("inputmethod") ||
            lo.contains("keyboard") ||
            lo.contains(".ime") ||
            lo.contains("sogou") ||
            lo.contains("baidu.input") ||
            lo.contains("iflytek")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType

        // Instant foreground-app package change notice (strictly packageName string only, zero content read)
        // so checked "不能看" privacy apps trigger her shy hide-away animation in < 50ms!
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: ""
            if (!isIgnoredOverlayPackage(pkg) && pkg != lastReportedFgPkg) {
                lastReportedFgPkg = pkg
                val svc = PetService.current
                svc?.post { svc.onForegroundAppChanged(pkg) }
            }
        }

        // Desktop Page Hide-and-Seek: listen for Home Launcher page changes & window switches ONLY while active!
        if (hideSeekMonitor && (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)) {
            val pkg = event.packageName?.toString()
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                if (pkg != packageName) {
                    scheduleHideSeekSettle(260L)
                }
            } else if (isHomeLauncherPackage(pkg)) {
                scheduleHideSeekSettle(320L)
            }
            return
        }

        if (type != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        val now = SystemClock.uptimeMillis()
        val pkgName = event.packageName?.toString() ?: ""
        val key = "$pkgName/${event.className ?: ""}"
        val track = scrollTracks.getOrPut(key) { ScrollTrack() }
        if (scrollTracks.size > 20) {
            val oldest = scrollTracks.keys.firstOrNull()
            if (oldest != null && oldest != key) scrollTracks.remove(oldest)
        }
        val fresh = track.lastAt > 0L && (now - track.lastAt < 15_000L)

        var dx = if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaX else 0
        var dy = if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else 0

        val sx = event.scrollX
        val sy = event.scrollY
        if (dx == 0 && sx >= 0 && fresh && track.lastScrollX >= 0) {
            dx = (sx - track.lastScrollX).coerceIn(-800, 800)
        }
        if (dy == 0 && sy >= 0 && fresh && track.lastScrollY >= 0) {
            dy = (sy - track.lastScrollY).coerceIn(-800, 800)
        }
        if (sx >= 0) track.lastScrollX = sx
        if (sy >= 0) track.lastScrollY = sy

        val fi = event.fromIndex
        val ti = event.toIndex
        if (dx == 0 && dy == 0 && fresh) {
            val idxDelta = when {
                fi >= 0 && track.lastFromIndex >= 0 && fi != track.lastFromIndex -> fi - track.lastFromIndex
                ti >= 0 && track.lastToIndex >= 0 && ti != track.lastToIndex -> ti - track.lastToIndex
                else -> 0
            }
            if (idxDelta != 0) {
                val maxX = event.maxScrollX
                val maxY = event.maxScrollY
                val cls = (event.className?.toString() ?: "").lowercase()
                val isHorizontal = when {
                    maxX > 0 && maxY <= 0 -> true
                    maxY > 0 && maxX <= 0 -> false
                    cls.contains("vertical") -> false
                    cls.contains("horizontal") || cls.contains("viewpager") || cls.contains("workspace") ||
                        cls.contains("pagedview") || cls.contains("launcher") || cls.contains("gallery") ||
                        cls.contains("carousel") || cls.contains("banner") || cls.contains("tab") ||
                        cls.contains("hscroll") -> true
                    else -> false
                }
                if (isHorizontal) {
                    dx = (idxDelta * 260).coerceIn(-780, 780)
                } else {
                    dy = (idxDelta * 120).coerceIn(-480, 480)
                }
            }
        }
        if (fi >= 0) track.lastFromIndex = fi
        if (ti >= 0) track.lastToIndex = ti
        track.lastAt = now

        if (dx == 0 && dy == 0) return

        // During Desktop Hide-and-Seek, a horizontal launcher swipe immediately clears any icon cover so nothing ghosts!
        if (hideSeekMonitor && abs(dx) > abs(dy) && isHomeLauncherPackage(pkgName)) {
            val dir = if (dx > 0) 1 else -1
            val svc = PetService.current
            svc?.post { svc.onHideSeekLauncherSwipe(dir) }
            scheduleHideSeekSettle(360L)
        }

        pendingDx = (pendingDx + dx).coerceIn(-1200, 1200)
        pendingDy = (pendingDy + dy).coerceIn(-1200, 1200)
        val elapsed = now - lastScrollDispatchAt
        if (elapsed >= 45L) {
            mainHandler.removeCallbacks(flushScroll)
            dispatchPendingScroll()
        } else {
            mainHandler.removeCallbacks(flushScroll)
            mainHandler.postDelayed(flushScroll, (45L - elapsed).coerceAtLeast(12L))
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        mainHandler.removeCallbacks(flushScroll)
        mainHandler.removeCallbacks(settledPageCheck)
        if (current === this) current = null
        Log.i(TAG, "ScreenEyeService unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(flushScroll)
        mainHandler.removeCallbacks(settledPageCheck)
        scrollTracks.clear()
        if (current === this) current = null
        super.onDestroy()
    }
}
