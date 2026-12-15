package org.nookling.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.PopupMenu
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Living floating companion service with cleanly decoupled overlays:
 * - Tight body-only 3D WebView window (~100x136dp) -> minimal touch footprint, no accidental blocking of icons!
 * - PetPopupsOverlay -> unclipped 44dp action orbs (👁️/💬/🫧/🏠/✕) & comic speech micro-bubble clamped to screen.
 * - BubbleOverlay -> 100% click-through 60fps soap bubbles floating 260dp across the screen.
 * - EdgeHideZoneOverlay -> left-edge Semi-Hide / right-edge Permanent-Hide drop zones with real AI emotional reactions.
 * - Autonomous background brain loop every N minutes (configurable) so SHE decides what to do.
 */
class PetService : Service(), DragFrame.Listener {

    companion object {
        const val ACTION_SHOW = "org.nookling.phone.SHOW"
        const val ACTION_HIDE = "org.nookling.phone.HIDE"
        const val ACTION_TOGGLE = "org.nookling.phone.TOGGLE"
        const val ACTION_TILE_TOGGLE = "org.nookling.phone.TILE_TOGGLE"
        const val ACTION_PEEK_NOW = "org.nookling.phone.PEEK_NOW"
        const val ACTION_SUMMON_BACK = "org.nookling.phone.SUMMON_BACK"
        const val ACTION_AUTONOMOUS_NOW = "org.nookling.phone.AUTONOMOUS_NOW"
        const val ACTION_SCREEN_INTERACT = "org.nookling.phone.SCREEN_INTERACT"
        const val ACTION_PROACTIVE_CHAT = "org.nookling.phone.PROACTIVE_CHAT"
        const val ACTION_EDIT_LEDGES = "org.nookling.phone.EDIT_LEDGES"
        const val ACTION_HOP_LEDGE = "org.nookling.phone.HOP_LEDGE"
        const val ACTION_REFRESH_LEDGES = "org.nookling.phone.REFRESH_LEDGES"
        const val ACTION_WATCH_NOW = "org.nookling.phone.WATCH_NOW"
        const val ACTION_TOGGLE_WATCH = "org.nookling.phone.TOGGLE_WATCH"
        const val ACTION_ISLAND_HANG = "org.nookling.phone.ISLAND_HANG"
        const val ACTION_ISLAND_PEEK = "org.nookling.phone.ISLAND_PEEK"
        const val ACTION_TEST_NOTIFY_KNOCK = "org.nookling.phone.TEST_NOTIFY_KNOCK"
        const val ACTION_TEST_SHY_HIDE = "org.nookling.phone.TEST_SHY_HIDE"
        const val ACTION_PREVIEW_DEPTH_RUN = "org.nookling.phone.PREVIEW_DEPTH_RUN"
        const val ACTION_TEST_MUSIC_GROOVE = "org.nookling.phone.TEST_MUSIC_GROOVE"
        const val ACTION_START_FOCUS_LOCK = "org.nookling.phone.START_FOCUS_LOCK"
        const val ACTION_STOP_FOCUS_LOCK = "org.nookling.phone.STOP_FOCUS_LOCK"
        const val ACTION_CLEAN_BG = "org.nookling.phone.CLEAN_BG"
        const val ACTION_QUIET_SHEET = "org.nookling.phone.QUIET_SHEET"
        const val ACTION_START_FISHING = "org.nookling.phone.START_FISHING"
        const val ACTION_STOP_FISHING = "org.nookling.phone.STOP_FISHING"
        const val ACTION_REFRESH_ACCESSORIES = "org.nookling.phone.REFRESH_ACCESSORIES"
        const val ACTION_RELOAD = "org.nookling.phone.RELOAD"
        const val ACTION_REFRESH_SETTINGS = "org.nookling.phone.REFRESH_SETTINGS"
        const val EXTRA_FOCUS_MINUTES = "focus_minutes"

        private const val TYPING_LEDGE_ID = "typing"
        private const val TOP_RAIL_LEDGE_ID = "__top_rail__"
        private const val ROAM_PERCH_LEDGE_ID = "__roam_perch__"
        private const val TYPING_GUARD_MS = 700L
        private const val FOOT_Y_FRAC = 0.875f
        private const val SLIDE_Y_FRAC = 0.68f
        private const val ISLAND_GRIP_Y_FRAC = 0.13f

        private const val TAG = Pages.TAG
        private const val CHANNEL = "pet"
        private const val NOTE = 1
        private const val GAP_DP = 10
        private const val LIFT_DP = 24
        private const val MENU_AGAIN = 600L
        private const val TICK_MS = 20_000L
        private const val PEEK_IGNORE_MS = 16_000L
        private const val REACT_COOLDOWN_MS = 7_500L

        private const val MENU_PEEK = 1
        private const val MENU_EYE = 2
        private const val MENU_CHAT = 3
        private const val MENU_BUBBLE = 10
        private const val MENU_DECIDE = 11
        private const val MENU_SCREEN_INTERACT = 13
        private const val MENU_PROACTIVE_CHAT = 14
        private const val MENU_EDIT_LEDGES = 15
        private const val MENU_HOP_LEDGE = 16
        private const val MENU_TOGGLE_WATCH = 17
        private const val MENU_WATCH_NOW = 18
        private const val MENU_SWITCH_MODEL = 19
        private const val MENU_SWITCH_STYLE = 20
        private const val MENU_STRETCH = 21
        private const val MENU_GAMES = 22
        private const val MENU_ISLAND_HANG = 23
        private const val MENU_ISLAND_PEEK = 24
        private const val MENU_CLEAN_BG = 25
        private const val MENU_QUIET_COMPANION = 26
        private const val MENU_PIN_SEAT = 27
        private const val MENU_GLASS_INTERACT = 28
        private const val MENU_FISHING = 29
        private const val MENU_ROOM = 4
        private const val MENU_MEMORY = 9
        private const val MENU_DND = 5
        private const val MENU_HIDE_SEMI = 6
        private const val MENU_HIDE_PERM = 12
        private const val MENU_SETTINGS = 7
        private const val MENU_QUIT = 8

        var current: PetService? = null
            private set

        private var appInFront = false

        val isVisibleOnScreen: Boolean
            get() = current?.let { it.petStage != "hidden" && !appInFront && !it.sensitiveHidden } == true

        fun inApp(open: Boolean) {
            appInFront = open
            val s = current ?: return
            s.main.removeCallbacks(s.reshow)
            if (open) {
                s.popups?.hideAll()
                s.bubbles?.dismiss()
                s.quickReply?.dismiss()
                s.chatOverlay?.dismiss()
                s.edgeHideZone?.hide()
                s.islandSnap?.hide()
                s.edgeKnock?.hide()
                s.ledgeGuide?.dismissNow()
                s.ledgeEditor?.close()
                s.cancelHideAndSeek(restoreFloat = false)
                s.miniGames?.dismiss(notifyClosed = false)
                s.snackToss?.dismiss(notifyClosed = false)
                s.boostClean?.dismiss()
                s.cleaningBusy = false
                s.knockSignal?.dismiss()
                s.glassTouch?.dismiss()
                s.stopFishing(notifyJs = false)
                s.focusLock?.dismiss()
                s.pendingGameInvite = null
                s.applyWindowVisibility()
            } else {
                s.main.postDelayed(s.reshow, 400)
                s.syncMusicPoll()
                s.syncFocusLockWatch()
            }
        }

        val running get() = current != null

        fun syncOrbitFish() {
            current?.let { s -> s.post { s.pushOrbitFishToJs() } }
        }

        fun send(context: Context, action: String) {
            val intent = Intent(context, PetService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun startFocusLock(context: Context, minutes: Int) {
            val intent = Intent(context, PetService::class.java)
                .setAction(ACTION_START_FOCUS_LOCK)
                .putExtra(EXTRA_FOCUS_MINUTES, minutes.coerceIn(1, 180))
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }

        fun stopFocusLock(context: Context) {
            if (running) send(context, ACTION_STOP_FOCUS_LOCK)
            else Prefs(context).focusLockEndAtMs = 0L
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PetService::class.java))
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager

    private var root: DragFrame? = null
    private var web: WebView? = null
    private var params: WindowManager.LayoutParams? = null
    private var popups: PetPopupsOverlay? = null
    private var bubbles: BubbleOverlay? = null
    private var chatOverlay: ChatOverlay? = null
    private var quickReply: QuickReplyOverlay? = null
    private var edgeHideZone: EdgeHideZoneOverlay? = null
    private var islandSnap: IslandSnapOverlay? = null
    private var iconCover: IconCoverOverlay? = null
    private var edgeKnock: EdgeKnockOverlay? = null
    private var ledgeGuide: LedgeGuideOverlay? = null
    private var ledgeEditor: LedgeEditorOverlay? = null
    private var miniGames: MiniGameOverlay? = null
    private var snackToss: SnackTossOverlay? = null
    private var boostClean: BoostCleanOverlay? = null
    private var cleaningBusy = false
    private var quietOverlay: QuietCompanionOverlay? = null
    private var knockSignal: KnockSignalOverlay? = null
    private var glassTouch: GlassTouchOverlay? = null
    private var fishingOverlay: FishingOverlay? = null
    private var fishingActive = false
    private var fishingOnIsland = false
    private var fishingGen = 0
    private var fishingPhase = ""
    private var fishingStartedAt = 0L
    private var lastAutoFishingAt = 0L
    private var lastHandNormX = 0.56f
    private var lastHandNormY = 0.44f
    private var pendingGlassPalmKind = ""
    private var activeSeatPkg: String = ""
    private var typingHomeSeatPkg: String? = null
    private var focusLock: FocusLockOverlay? = null
    private var launcherLingerSince = 0L
    private var lastFocusScoldAt = 0L
    private var musicPreviewUntilUp = 0L
    private var sensorManager: SensorManager? = null
    private var accelSensor: Sensor? = null
    private var motionRegistered = false
    private var shakePeakAt = 0L
    private var lastShakeSummonAt = 0L

    // Screen-scroll & phone-flip / gravity-tilt / rotation coordinated reactions
    private var lastOrientation = Configuration.ORIENTATION_PORTRAIT
    private var lastRotateReactAt = 0L
    private var lastScrollJsAt = 0L
    private var scrollBurstSum = 0
    private var scrollBurstStartAt = 0L
    private var lastScrollBubbleAt = 0L
    private var filtInit = false
    private var filtGx = 0f
    private var filtGy = 9.81f
    private var filtGz = 0f
    private var lastTiltJsAt = 0L
    private var lastSentTiltX = 0f
    private var liveTiltX = 0f
    private var steepTiltSince = 0L
    private var lastTiltSlideAt = 0L
    private var lastTiltBubbleAt = 0L
    private var tiltSlideDir = 0 // -1 gravity-sliding left, +1 sliding right, 0 not tilt-sliding
    private var tiltAtWall = false
    private var lastTiltSlideJsAt = 0L
    private var lastTiltWallBubbleAt = 0L
    private var upsideDownSince = 0L
    private var upsideDownActive = false
    private var lastFlipBubbleAt = 0L
    private var faceDownSince = 0L
    private var wasFaceDownLong = false
    private var lastFaceUpBubbleAt = 0L

    // Dynamic Island / Honor Magic Capsule ("灵动岛") playground state
    private var hangingOnIsland = false
    private var islandMusicMode = false
    private var islandGrabTarget: DynamicIsland.Spec? = null
    private var islandGrabWindowY = 0f
    private var islandHangStartAt = 0L
    private var islandPokeCount = 0
    private var lastIslandPokeAt = 0L
    private var lastMusicAutoIslandAt = 0L
    private var islandShakePeakAt = 0L
    private var lastIslandSwingJsAt = 0L
    private var lastIslandSentTilt = 0f
    private val autoDropFromIsland = Runnable { onIslandTiredDrop() }

    private var screenOn = true
    private var pageReady = false
    private var pendingModeCall: (() -> Unit)? = null
    private var petStage = "hidden" // "hidden" | "peek" | "climbed" | "float" | "retreat"
    private var currentEdge = Prefs.EDGE_BOTTOM
    private var sensitiveHidden = false
    private var sensitiveHidingInProgress = false
    private var sensitiveHideGen = 0
    private var restoreAfterSensitive = false
    private var sensitiveLockedPkg = ""
    private var pendingRunInDone: (() -> Unit)? = null
    private var previewDepthRunActive = false
    private val privacyWatchTick = Runnable { stepPrivacyWatch() }
    private var nextAutonomousAt = 0L
    private var lastMenu = 0L
    private var lastDragJsAt = 0L
    private var lastReactApiAt = 0L
    private var edgeWarnedThisDrag = false
    private var lastPhysicalNote = ""
    private var lastPhysicalAt = 0L
    private var lastSpeechText = ""

    // Configurable poke threshold tracking (rolling 14s window)
    private var pokeWindowCount = 0
    private var lastPokeWindowAt = 0L
    private var lastBodyTapAt = 0L

    // Mini-games: Desktop Multi-Page Behind-App-Icon Hide-and-Seek & Proactive Corner Invitations
    private var hideSeekActive = false
    private var hideSeekHiding = false
    private var hideSeekGen = 0
    private var hideSeekEdge = Prefs.EDGE_BOTTOM
    private var hideSeekStartAt = 0L
    private var hideSeekDurationMs = 15_000L
    private var hideSeekDesktopMode = false
    private var hideSeekWaitingHome = false
    private var hideSeekStartFp = ""
    private val hideSeekVisitedFps = mutableSetOf<String>()
    private var hideSeekTargetNewPages = 1
    private var hideSeekTargetFp: String? = null
    private var hideSeekTargetSpot: ScreenEyeService.LauncherIconSpot? = null
    private var hideSeekTargetIconRect: Rect? = null
    private var hideSeekTargetIconMode = "icon_top"
    private var hideSeekFolderAnchorFrac = 0.5f
    private var hideSeekIconLabel = ""
    private var hideSeekPageOffset = 0
    private var hideSeekTargetPageOffset: Int? = null
    private var hideSeekVisibleOnPage = false
    private var hideSeekCapturing = false
    private var hideSeekSamePageFallbackAt = 0L
    private val hideSeekTicker = Runnable { stepHideSeekTick() }
    private var pendingGameInvite: String? = null
    private var gameInvitePeeking = false
    private var lastGameInviteAt = SystemClock.uptimeMillis() - 4 * 60_000L
    private var lastSnackLeapAt = 0L

    // Screen-on idle tracking & visual-grounding roaming
    private var lastActivityAt = SystemClock.uptimeMillis()
    private var lastSeenAppPkg = ""
    private var lastAutoScreenInteractAt = 0L
    private var roaming = false
    private var roamTargetX = 0f
    private var roamTargetY = 0f
    private var roamSpeed = 0f
    private var roamAction = "" // "sit_on" | "point_at" | "walk_to" | "free_roam"
    private var roamPointSide = 1
    private var roamSay = ""
    private var roamStartAppPkg = ""
    private var roamPerchLedge: ScreenLedge? = null
    private var roamLeanSide = 0 // -1 left wall, +1 right wall, 0 none
    private var lastAppliedActivityMode = ""
    private var pendingActivityModeReact = false
    private var lastManualDownDragAt = 0L
    private var islandHungManually = false
    private var perchedOnLedge = false

    // Her body on the screen: let go of in mid-air she falls to the bottom, lands, may slide a little; now and then
    // she strolls along the bottom. One frame callback moves the window for all of it.
    private val choreographer: Choreographer = Choreographer.getInstance()

    // Out of the way while the owner types: she leaps onto a ledge of her own near the top, keyboard corner, or side edge, and back afterwards.
    private var keyboard: KeyboardWatch? = null
    private var keyboardPx = 0
    private var typingLedge: ScreenLedge? = null
    private var typingHome: Pair<Int, Int>? = null // where she was before she made way
    private var typingRoamPerchBackup: ScreenLedge? = null
    private var typingLeanSide = 0 // -1 left edge, +1 right edge, 0 sit
    private var typingSat = false
    private var typingTucked = false // no room above the keyboard: she left the screen instead
    private var lastTypingSayAt = 0L
    private val typing: Boolean get() = keyboardPx > 0 && prefs.typingDodgeEnabled
    private val typingGuard = Runnable { keepClearOfTyping() }
    private val typingOver = Runnable {
        keyboardPx = 0
        onTypingOver()
    }

    private var dragging = false
    private var dragShakeReported = false
    private val dragTrail = ArrayDeque<Triple<Long, Int, Int>>() // recent (time, x, y) of the window while dragged
    private var falling = false
    private var sliding = false
    private var skating = false
    private var skateDir = 0
    private var lastSkateJsAt = 0L
    private var walking = false
    private var bodyX = 0f
    private var bodyY = 0f
    private var bodyVx = 0f
    private var bodyVy = 0f
    private var bounces = 0
    private var walkDir = 0
    private var walkTargetX = 0f
    private var walkSpeed = 0f
    private var walkDelay = 0f
    private var walkMinX = 0f
    private var walkMaxX = 0f
    private var activeLedges: List<ScreenLedge> = emptyList()
    private var standingLedge: ScreenLedge? = null
    private var slidingRamp: ScreenLedge? = null
    private var rampSpeed = 0f
    private var rampIgnoreLedgeId = ""
    private var passThroughUntilY = -1f
    private var lastSlideSayAt = 0L
    private var lastLeapAt = 0L
    private var lastFrameNs = 0L
    private var lastAirJsAt = 0L
    private var frameQueued = false
    private val frameCb = Choreographer.FrameCallback { now -> stepBody(now) }

    // Phone real-state awareness & automatic background memory tidying
    private var lastLowBatWarnAt = 0L
    private var lastLateNightWarnDay = -1
    private var screenSessionStartAt = SystemClock.uptimeMillis()
    private var sentMusicPlaying = false
    private var autoTidyBusy = false

    // Active Screen-Watching Companion ("主动陪刷模式"): in-memory rolling visual context (NEVER persisted to disk!)
    private val recentWatchNotes = ArrayDeque<Pair<Long, String>>()
    private var lastWatchFrameHash: Long? = null
    private var lastWatchSpokeAt = 0L
    private var watchBusy = false
    private val watchTicker = Runnable {
        onActiveWatchTick()
        scheduleNextWatch()
    }

    // Her mood (HerMood): what the page was last told, and when a reply last set one she may show with the bubble.
    private var sentMood = ""
    private var sentEnergy = -1f
    private var moodToShowAt = 0L

    private val reshow = Runnable {
        applyWindowVisibility()
        if (pendingActivityModeReact && !appInFront && screenOn && !sensitiveHidden) {
            pendingActivityModeReact = false
            main.postDelayed({ reactToActivityModeChange(say = true) }, 220L)
        }
    }
    private val autoRetreat = Runnable {
        if (petStage == "peek" && chatOverlay?.isOpen != true && quickReply?.isOpen != true) {
            startRetreat()
        }
    }
    private val autoLeavePerch = Runnable {
        if (perchedOnLedge && chatOverlay?.isOpen != true && quickReply?.isOpen != true) {
            leavePerchToFloor()
        }
    }
    private val ticker = object : Runnable {
        override fun run() {
            onTick()
            main.postDelayed(this, TICK_MS)
        }
    }
    private val musicPollTick = object : Runnable {
        override fun run() {
            pollMusicStateFast()
            syncMusicPoll()
        }
    }
    private val focusLockTick = object : Runnable {
        override fun run() {
            stepFocusLockWatch()
            syncFocusLockWatch()
        }
    }

    fun post(r: () -> Unit) {
        main.post(r)
    }

    // ---- lifecycle ----

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        current = this
        prefs = Prefs(this)
        lastAppliedActivityMode = prefs.activityMode
        PermissionRestore.run(this)
        SoundFx.warmUp(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        screenOn = getSystemService(PowerManager::class.java).isInteractive
        lastOrientation = resources.configuration.orientation
        keyboard = KeyboardWatch(this, wm) { onKeyboardHeight(it) }
        edgeHideZone = EdgeHideZoneOverlay(this, wm)
        islandSnap = IslandSnapOverlay(this, wm)
        iconCover = IconCoverOverlay(this, wm)
        ledgeGuide = LedgeGuideOverlay(this, wm)
        ledgeEditor = LedgeEditorOverlay(this, wm) {
            onLedgesEdited()
        }
        edgeKnock = EdgeKnockOverlay(this, wm) {
            summonFromShortcut("轻轻双击屏幕侧边敲门把你喊出来了")
        }
        sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager
        accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        bubbles = BubbleOverlay(this, wm)
        boostClean = BoostCleanOverlay(this, wm)
        popups = PetPopupsOverlay(
            context = this,
            wm = wm,
            onEye = { triggerEyeLook() },
            onChat = { openChatOverlay() },
            onQuiet = { openQuietCompanionSheet() },
            onActivityMode = { cycleActivityModeQuickly() },
            onGame = { openMiniGameHub() },
            onFish = {
                if (fishingActive) stopFishing(notifyJs = true, sayBye = true)
                else startHighLedgeFishing(autoIdle = false)
            },
            onClean = { triggerBackgroundClean() },
            onBubble = {
                launchBubbles("")
                onPhysicalEvent("blow_bubbles")
            },
            onHome = { openHome() },
            onHide = {
                jsPerform("wave_bye")
                main.postDelayed({ startRetreat() }, 360L)
            },
            onSpeechTap = {
                if (petStage == "peek") {
                    dispatchMode("climbed", currentEdge)
                    onPeekTapped()
                } else {
                    openQuickReply()
                }
            },
        )
        miniGames = MiniGameOverlay(
            context = this,
            wm = wm,
            herNameProvider = { prefs.herName },
            onStartHideSeek = { startHideAndSeek() },
            onCancelHideSeek = { cancelHideAndSeek(restoreFloat = true) },
            onStartSnackToss = { openSnackToss() },
            onPreviewInvite = { main.postDelayed({ triggerProactiveGameInvite() }, 220L) },
            onPetLookDir = { dir ->
                if (!appInFront && screenOn && !sensitiveHidden) {
                    if (petStage == "hidden") enterFloatMode()
                    val q = JSONObject.quote(dir)
                    web?.evaluateJavascript("window.nookling&&window.nookling.lookDir&&window.nookling.lookDir($q)", null)
                }
            },
            onPetReaction = { action, line, ms ->
                if (!appInFront && screenOn && !sensitiveHidden) {
                    if (petStage == "hidden") enterFloatMode()
                    jsPerform(action)
                    if (line.isNotBlank()) showBubbleText(line, ms, proactive = false)
                }
            },
            onClosed = {
                lastActivityAt = SystemClock.uptimeMillis()
                if (prefs.appearanceMode == Prefs.MODE_OCCASIONAL && petStage == "climbed") {
                    main.removeCallbacks(autoRetreat)
                    main.postDelayed(autoRetreat, 22_000L)
                }
            },
        )
        snackToss = SnackTossOverlay(
            context = this,
            wm = wm,
            herNameProvider = { prefs.herName },
            petRectProvider = { petRect() },
            safeAreaProvider = { area() },
            ledgesProvider = { activeLedges },
            islandRectProvider = { currentIslandSpec()?.pillRect },
            onSnackChasing = { sx, sy, svx, svy -> chaseFlyingSnack(sx, sy, svx, svy) },
            onSnackCaught = { snackName, total -> onSnackCaughtByPet(snackName, total) },
            onSnackMissed = { onSnackMissedByPet() },
            onClosed = {
                lastActivityAt = SystemClock.uptimeMillis()
                stopWalk(tellPage = true)
            },
        )
        chatOverlay = ChatOverlay(
            context = this,
            wm = wm,
            onEyeRequested = { triggerEyeLook() },
            onScreenInteractRequested = { triggerVisualGroundingInteract(manual = true) },
            onToggleActiveWatch = { toggleActiveWatchFromUi() },
            onBubbleModeRequested = { openQuickReply() },
            onBlowBubblesRequested = {
                launchBubbles("")
                onPhysicalEvent("blow_bubbles")
            },
            onLocalCommand = { text -> handleQuietChatIntent(text) },
            onCompanionStyleChanged = { styleId ->
                if (styleId == RapportStore.STYLE_QUIET) {
                    enterQuietCompanion("daydream", speakFeedback = false)
                } else if (prefs.quietCompanionActive) {
                    exitQuietCompanion(speakFeedback = false)
                }
            },
            onReplyShown = { reply ->
                if (petStage == "climbed" || petStage == "float") {
                    if (chatOverlay?.isOpen == true) {
                        // Chat card is open right over/beside her: keep her 3D talking animation alive,
                        // but NEVER pop a floating speech bubble on top of the chat messages!
                        lastSpeechText = reply.trim()
                        val express = SystemClock.uptimeMillis() - moodToShowAt < 5000L
                        moodToShowAt = 0L
                        val talkMs = (reply.length * 160L + 500L).coerceIn(900L, 3200L)
                        web?.evaluateJavascript("window.nookling&&window.nookling.talk&&window.nookling.talk($talkMs,$express)", null)
                    } else {
                        showBubbleText(reply.take(40), 4600L)
                    }
                }
            },
            onClosed = {
                if (prefs.appearanceMode == Prefs.MODE_OCCASIONAL && petStage == "climbed") {
                    main.removeCallbacks(autoRetreat)
                    main.postDelayed(autoRetreat, 22_000L)
                }
            },
        )
        quickReply = QuickReplyOverlay(
            context = this,
            wm = wm,
            onSend = { text, onReply -> handleQuickBubbleSend(text, onReply) },
            onEyeRequested = { triggerEyeLook() },
            onExpandFullChat = { openChatOverlay() },
        )
        focusLock = FocusLockOverlay(
            context = this,
            wm = wm,
            onLockScreenRequested = {
                if (!ScreenEyeService.lockScreenNow()) {
                    openHome()
                }
            },
            onReturnToRoom = { openHome() },
            onEmergencyUnlock = { cancelFocusLock(manual = true) },
        )
        quietOverlay = QuietCompanionOverlay(
            context = this,
            wm = wm,
            onToggleQuiet = { enable ->
                if (enable) enterQuietCompanion(prefs.quietCompanionScene, speakFeedback = true)
                else exitQuietCompanion(speakFeedback = true)
            },
            onSelectScene = { sceneId ->
                enterQuietCompanion(sceneId, speakFeedback = false)
                Haptics.gameTap(this)
                SoundFx.equip(this)
            },
            onPinAppSeat = { pinCurrentSeat(forCurrentApp = true) },
            onPinGlobalSeat = { pinCurrentSeat(forCurrentApp = false) },
            onGoToSeat = { seat -> goToFavoriteSeat(seat, speakFeedback = true) },
            onRemoveSeat = { scopePkg ->
                SeatStore.remove(prefs, scopePkg)
                if (activeSeatPkg == scopePkg) activeSeatPkg = ""
                Haptics.gameTap(this)
                SoundFx.pop(this)
                syncPrivacyWatch()
            },
            onOpenLedgeEditor = { openLedgeEditor() },
            onClosed = { lastActivityAt = SystemClock.uptimeMillis() },
        )
        knockSignal = KnockSignalOverlay(
            context = this,
            wm = wm,
            onMatched = {
                lastActivityAt = SystemClock.uptimeMillis()
                HerMood.set("happy", 3, "对上了两下敲屏暗号")
                Haptics.edgeKnockSummon(this)
                SoundFx.win(this)
                jsPerform("agree")
                showBubbleText(listOf("嘿嘿，暗号对上啦 ♥", "收到你的两下敲屏啦 ✨", "嗯哼，只有咱俩懂的暗号~").random(), 3200L)
                MemoryStore.get(this).logEvent("knock_signal", "完成了两下敲屏暗号互动（离线可用）")
            },
            onExpired = {
                lastActivityAt = SystemClock.uptimeMillis()
            },
        )
        glassTouch = GlassTouchOverlay(this, wm)
        fishingOverlay = FishingOverlay(this, wm)
        HerMood.listener = { mood, energy, express -> onMood(mood, energy, express) }
        makeChannel()
        val heard = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, heard, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screen, heard)
        scheduleNextAutonomous()
        scheduleNextWatch()
        main.postDelayed(ticker, TICK_MS)
        syncMusicPoll()
        syncFocusLockWatch()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stayInFront()
            Toast.makeText(this, "先允许小窝「显示在其他应用上层」", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (root == null) openWindow()
        if (!stayInFront()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_SHOW -> {
                prefs.shown = true
                if (prefs.appearanceMode == Prefs.MODE_ALWAYS) {
                    if (petStage == "hidden" && shouldUseDepthRunIn()) {
                        enterWithDepthRun(
                            greeting = listOf("跑过来啦~", "我从屏幕里面跑出来找你咯✨", "呼呼，到位啦！").random(),
                            proactive = false,
                        )
                    } else {
                        enterFloatMode()
                    }
                } else {
                    triggerPeekNow()
                }
            }
            ACTION_SUMMON_BACK -> {
                main.postDelayed({ summonBackFromPermanentHide() }, if (appInFront) 650L else 100L)
            }
            ACTION_HIDE -> {
                prefs.shown = false
                petStage = "hidden"
                popups?.hideAll()
                bubbles?.dismiss()
                quickReply?.dismiss()
                chatOverlay?.dismiss()
                knockSignal?.dismiss()
                glassTouch?.dismiss()
                stopFishing(notifyJs = true)
                applyWindowVisibility()
                updateNote()
            }
            ACTION_TOGGLE -> {
                if (petStage == "hidden") {
                    if (prefs.appearanceMode == Prefs.MODE_HIDDEN) {
                        summonBackFromPermanentHide(viaDetail = "从通知栏把你重新喊回屏幕上了")
                    } else {
                        prefs.shown = true
                        if (prefs.appearanceMode == Prefs.MODE_ALWAYS) enterFloatMode() else triggerPeekNow()
                    }
                } else {
                    prefs.shown = false
                    startRetreat()
                }
            }
            ACTION_TILE_TOGGLE -> {
                if (petStage == "hidden") {
                    summonFromShortcut("从下拉控制中心点快捷磁贴把你喊出来了")
                } else {
                    if (prefs.appearanceMode == Prefs.MODE_ALWAYS) {
                        prefs.appearanceMode = Prefs.MODE_OCCASIONAL
                    }
                    prefs.shown = true
                    jsPerform("wave_bye")
                    main.postDelayed({ startRetreat() }, 320L)
                }
            }
            ACTION_PEEK_NOW -> {
                prefs.shown = true
                if (prefs.appearanceMode == Prefs.MODE_HIDDEN) prefs.appearanceMode = Prefs.MODE_OCCASIONAL
                main.postDelayed({ triggerPeekNow() }, if (appInFront) 650L else 80L)
            }
            ACTION_AUTONOMOUS_NOW -> {
                prefs.shown = true
                main.postDelayed({ runAutonomousTurn(forceAct = true) }, if (appInFront) 650L else 80L)
            }
            ACTION_SCREEN_INTERACT -> {
                prefs.shown = true
                main.postDelayed({ triggerVisualGroundingInteract(manual = true) }, if (appInFront) 750L else 120L)
            }
            ACTION_PROACTIVE_CHAT -> {
                prefs.shown = true
                main.postDelayed({ triggerProactiveBubbleChat() }, if (appInFront) 680L else 120L)
            }
            ACTION_EDIT_LEDGES -> {
                prefs.shown = true
                main.postDelayed({ openLedgeEditor() }, if (appInFront) 650L else 80L)
            }
            ACTION_HOP_LEDGE -> {
                prefs.shown = true
                main.postDelayed({
                    if (petStage == "hidden") enterFloatMode()
                    if (!tryHopToAnotherLedge(force = true)) {
                        showBubbleText("还没画隐形落脚线呢，先画几条吧~", 3800L)
                    }
                }, if (appInFront) 680L else 100L)
            }
            ACTION_REFRESH_LEDGES -> {
                refreshActiveLedges()
                ensureGrounded()
                scheduleNextWatch()
            }
            ACTION_WATCH_NOW -> {
                prefs.shown = true
                main.postDelayed({ runActiveScreenWatch(forceSpeak = true) }, if (appInFront) 750L else 120L)
            }
            ACTION_TOGGLE_WATCH -> {
                toggleActiveWatchFromUi()
            }
            ACTION_ISLAND_HANG -> {
                prefs.shown = true
                main.postDelayed({
                    if (!jumpToDynamicIsland(forMusic = sentMusicPlaying)) {
                        showBubbleText("先在设置里开启「灵动岛游乐场」试试吧~", 3400L)
                    }
                }, if (appInFront) 680L else 100L)
            }
            ACTION_ISLAND_PEEK -> {
                prefs.shown = true
                main.postDelayed({
                    triggerIslandPeekNow()
                }, if (appInFront) 680L else 100L)
            }
            ACTION_TEST_NOTIFY_KNOCK -> {
                prefs.shown = true
                main.postDelayed({
                    onIncomingNotification(
                        MessageNoticeService.IncomingNotice(
                            packageName = "com.tencent.mm",
                            appLabel = "微信",
                            category = "chat",
                            sender = "好友",
                            isOtp = false,
                            isMissedCall = false,
                            contentIntent = null,
                        ),
                        isTest = true,
                    )
                }, if (appInFront) 720L else 120L)
            }
            ACTION_TEST_SHY_HIDE -> {
                prefs.shown = true
                main.postDelayed({
                    triggerShyPrivacyHide(
                        pkg = "com.example.preview",
                        appName = "私密软件",
                        isUserBlocked = true,
                        isTest = true,
                    )
                }, if (appInFront) 720L else 120L)
            }
            ACTION_PREVIEW_DEPTH_RUN -> {
                prefs.shown = true
                main.postDelayed({ previewDepthRunRoundTrip() }, if (appInFront) 720L else 120L)
            }
            ACTION_TEST_MUSIC_GROOVE -> {
                prefs.shown = true
                main.postDelayed({ triggerMusicGroovePreview() }, if (appInFront) 700L else 120L)
            }
            ACTION_START_FOCUS_LOCK -> {
                val mins = intent.getIntExtra(EXTRA_FOCUS_MINUTES, 25).coerceIn(1, 180)
                startFocusLockSession(mins)
            }
            ACTION_STOP_FOCUS_LOCK -> {
                cancelFocusLock(manual = true)
            }
            ACTION_CLEAN_BG -> {
                prefs.shown = true
                main.postDelayed({ triggerBackgroundClean() }, if (appInFront) 680L else 120L)
            }
            ACTION_START_FISHING -> {
                prefs.shown = true
                main.postDelayed({ startHighLedgeFishing(autoIdle = false) }, if (appInFront) 680L else 120L)
            }
            ACTION_STOP_FISHING -> {
                stopFishing(notifyJs = true)
            }
            ACTION_QUIET_SHEET -> {
                prefs.shown = true
                main.postDelayed({ openQuietCompanionSheet() }, if (appInFront) 550L else 120L)
            }
            ACTION_REFRESH_ACCESSORIES -> {
                val accQ = JSONObject.quote(MemoryStore.get(this).activeAccessoriesCsv())
                web?.evaluateJavascript("window.nookling&&window.nookling.setAccessories&&window.nookling.setAccessories($accQ)", null)
            }
            ACTION_RELOAD -> reopen()
            ACTION_REFRESH_SETTINGS -> applySettingsChange()
            else -> applySettingsChange()
        }
        updateNote()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val orientationChanged = newConfig.orientation != lastOrientation
        lastOrientation = newConfig.orientation
        if (upsideDownActive) {
            upsideDownActive = false
            upsideDownSince = 0L
            web?.evaluateJavascript("window.nookling&&window.nookling.setFlip&&window.nookling.setFlip(false)", null)
        }
        if (lastSentTiltX != 0f) {
            lastSentTiltX = 0f
            web?.evaluateJavascript("window.nookling&&window.nookling.setTilt&&window.nookling.setTilt(0)", null)
        }
        if (hangingOnIsland) {
            clearIslandHangState(notifyJs = true)
        }
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        stopFishing(notifyJs = true)
        pendingGlassPalmKind = ""
        web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract('',0)", null)
        keyboard?.onScreenChanged()
        typingLedge = null // a different screen: the old heights mean nothing now
        typingHome = null
        val p = params ?: return
        stopBody()
        refreshActiveLedges()
        if (petStage == "peek" || petStage == "climbed") positionForEdge(p, currentEdge) else {
            clamp(p)
            if (petStage == "float") {
                if (!reapplySeatAfterLayoutChange()) {
                    standingLedge = null
                    p.y = floorY(p)
                }
            }
        }
        updateLayout()
        popups?.reposition(petRect(), area())
        if (edgeKnock?.isShowing == true) edgeKnock?.show(area())

        if (orientationChanged && prefs.screenMotionReactEnabled && petStage == "float" &&
            screenOn && !appInFront && !sensitiveHidden && !prefs.quietCompanionActive &&
            !hideSeekActive && miniGames?.isOpen != true && snackToss?.isOpen != true
        ) {
            val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
            jsPerform(if (isLandscape) "game_cheer" else "watch_surprised")
            Haptics.gameTap(this)
            val now = SystemClock.uptimeMillis()
            if (now - lastRotateReactAt > 18_000L) {
                lastRotateReactAt = now
                val line = if (isLandscape) {
                    listOf("哇屏幕横过来啦，地方变好宽敞~", "横屏咯！要看大片还是打游戏呀✨").random()
                } else {
                    listOf("转回竖屏啦，站稳站稳~", "呼，竖回来啦！").random()
                }
                showBubbleText(line, 3000L)
            }
        }
    }

    override fun onDestroy() {
        stopBody()
        unregisterMotionSensor()
        HerMood.listener = null
        if (current === this) current = null
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screen) }
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        stopFishing(notifyJs = false)
        focusLock?.dismiss()
        edgeHideZone?.hide()
        islandSnap?.hide()
        iconCover?.hide()
        ScreenEyeService.hideSeekMonitor = false
        edgeKnock?.hide()
        ledgeGuide?.dismissNow()
        ledgeEditor?.close()
        cancelHideAndSeek(restoreFloat = false)
        miniGames?.dismiss(notifyClosed = false)
        snackToss?.dismiss(notifyClosed = false)
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        keyboard?.stop()
        closeWindow()
        SummonTileService.requestRefresh(this)
        super.onDestroy()
    }

    private fun stayInFront(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTE, note(), type)
        true
    } catch (e: Exception) {
        Log.w(TAG, "could not stay in foreground", e)
        false
    }

    // ---- Autonomous background scheduler ----

    private fun scheduleNextAutonomous() {
        val baseMs = prefs.peekMinutes * 60_000L
        val jitter = Random.nextDouble(0.85, 1.18)
        nextAutonomousAt = System.currentTimeMillis() + (baseMs * jitter).toLong()
    }

    private fun currentScreenState(): String = when {
        prefs.appearanceMode == Prefs.MODE_HIDDEN && petStage == "hidden" -> "perm_hidden"
        prefs.appearanceMode == Prefs.MODE_OCCASIONAL && petStage == "hidden" -> "semi_hidden"
        else -> "on_screen"
    }

    private fun onTick() {
        if (!screenOn || appInFront) return
        val appInfo = AppTracker.currentApp(this, prefs)

        if (appInfo != null) {
            if (evaluateForegroundPackage(appInfo.packageName, appInfo.appName)) {
                return
            }
        } else if (sensitiveHidden && !ScreenEyeService.running) {
            clearSensitivePrivacyShield()
        }

        sendMood(force = false) // the resting mood moves with the clock and with how long she has been left alone

        val nowUptime = SystemClock.uptimeMillis()
        val pkg = appInfo?.packageName ?: ""
        if (pkg != lastSeenAppPkg) {
            lastSeenAppPkg = pkg
            lastActivityAt = nowUptime
            refreshActiveLedges(pkg)
            // Stale-target guard: if she was roaming toward or perched on an element in the previous app, hop back down!
            if ((roaming || perchedOnLedge) && roamStartAppPkg.isNotEmpty() && pkg != roamStartAppPkg) {
                leavePerchToFloor()
            }
            if (!handleAppSwitchedForSeat(pkg)) {
                // If standing on an app-specific ledge that doesn't exist in the new app, drop gently!
                if (standingLedge != null && activeLedges.none { it.id == standingLedge?.id } &&
                    petStage == "float" && !dragging && !falling && slidingRamp == null
                ) {
                    standingLedge = null
                    web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                    startFall(0f, 0f)
                }
            }
        }
        ensureGrounded()

        if (typing) return // nothing of her own accord while the owner types
        if (prefs.quietCompanionActive) return // Silent Companion Mode: stay visibly beside owner with ZERO unsolicited chatter/games/threads
        if (prefs.appearanceMode == Prefs.MODE_HIDDEN) return
        if (hideSeekActive || fishingActive || miniGames?.isOpen == true || snackToss?.isOpen == true || chatOverlay?.isOpen == true || quickReply?.isOpen == true || ledgeEditor?.isOpen == true || quietOverlay?.isOpen == true) return
        if (System.currentTimeMillis() < prefs.dndUntilMs) return

        checkPhoneState()
        maybeAutoTidyAndFade()

        // Spontaneous corner mini-game invitation while browsing (user can accept or ignore with zero annoyance!)
        if (prefs.gameInviteEnabled &&
            pendingGameInvite == null &&
            !dragging && !falling && !sliding && !skating && tiltSlideDir == 0 && !walking && !roaming &&
            !perchedOnLedge && slidingRamp == null && !hangingOnIsland
        ) {
            val idleMs = nowUptime - lastActivityAt
            if (idleMs >= 48_000L && nowUptime - lastGameInviteAt >= 9 * 60_000L && Random.nextFloat() < 0.28f) {
                triggerProactiveGameInvite()
                return
            }
        }

        // Screen-on idle wandering & platform-hopping (or opt-in visual grounding)
        if (petStage == "float" && !dragging && !falling && !sliding && !skating && tiltSlideDir == 0 &&
            !walking && !roaming && !perchedOnLedge && slidingRamp == null && !hangingOnIsland
        ) {
            val idleMs = nowUptime - lastActivityAt
            if (prefs.autoScreenInteractEnabled &&
                ScreenEyeService.running &&
                idleMs >= 110_000L &&
                nowUptime - lastAutoScreenInteractAt >= 240_000L
            ) {
                lastAutoScreenInteractAt = nowUptime
                triggerVisualGroundingInteract(manual = false, knownApp = appInfo)
                return
            } else if (idleMs >= 165_000L && nowUptime - lastAutoFishingAt >= 18 * 60_000L && Random.nextFloat() < 0.22f) {
                // Long idle autonomous high-ledge fishing (cozy, zero-pressure, pass-through touch!)
                lastAutoFishingAt = nowUptime
                startHighLedgeFishing(autoIdle = true)
                return
            } else if (prefs.idleWanderEnabled) {
                val actMode = prefs.activityMode
                val wanderDelay = when (actMode) {
                    Prefs.ACTIVITY_TOP_BAR, Prefs.ACTIVITY_FREE_ROAM -> 18_000L
                    else -> 55_000L
                }
                val wanderProb = when (actMode) {
                    Prefs.ACTIVITY_TOP_BAR, Prefs.ACTIVITY_FREE_ROAM -> 0.58f
                    else -> 0.42f
                }
                if (idleMs >= wanderDelay && Random.nextFloat() < wanderProb) {
                    onStrollWish()
                }
            }
        }

        if (prefs.shown && System.currentTimeMillis() >= nextAutonomousAt) {
            runAutonomousTurn(forceAct = false, knownApp = appInfo)
        }
    }

    private fun runAutonomousTurn(forceAct: Boolean, knownApp: AppUsageInfo? = null) {
        if (appInFront || !screenOn) return
        if (!forceAct && prefs.quietCompanionActive) {
            scheduleNextAutonomous()
            return
        }
        val appInfo = knownApp ?: AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) return
        scheduleNextAutonomous()

        val state = if (petStage == "hidden") "semi_hidden" else "on_screen"
        val store = MemoryStore.get(this)
        if (appInfo != null && !AppTracker.isLauncher(appInfo.packageName)) {
            store.logEvent("app_seen", "注意到主人正在看「${appInfo.appName}」（已看 ${AppTracker.formatDuration(appInfo.sessionMs)}）")
        }

        // Priority 1: Due Little Notebook entry (pre-event cheer OR ask-once post-event check-in)
        val dueNote = if (!forceAct && prefs.autoTidyEnabled) NotebookEngine.nextDueFollowUp(store) else null
        if (dueNote != null) {
            val isCheer = dueNote.kind == NotebookEngine.FollowUpKind.CHEER
            Brain.noteFollowUp(this, dueNote, appInfo) { line ->
                if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return@noteFollowUp
                if (typing || prefs.quietCompanionActive) return@noteFollowUp
                if (System.currentTimeMillis() < prefs.dndUntilMs || prefs.appearanceMode == Prefs.MODE_HIDDEN) return@noteFollowUp
                if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true ||
                    chatOverlay?.isOpen == true || quickReply?.isOpen == true || quietOverlay?.isOpen == true
                ) return@noteFollowUp
                // Only mark asked/cheered right as it is ACTUALLY displayed to the owner!
                store.markNoteFollowUpShown(dueNote.note.id, isCheer = isCheer)
                store.addMessage("assistant", line, appInfo?.appName ?: "", false)
                store.logEvent(
                    if (isCheer) "note_cheer" else "note_followup",
                    if (isCheer) "给「${dueNote.note.text.take(14)}」轻轻加油：「$line」"
                    else "惦记「${dueNote.note.text.take(14)}」，敲屏轻问了一句：「$line」",
                )
                if (petStage == "hidden") {
                    showPeekWithLine(line, alsoBubbles = false, proactive = true)
                } else {
                    jsPerform(if (isCheer) "game_cheer" else "call")
                    showBubbleText(line, 15_000L, proactive = true)
                }
            }
            return
        }

        // Priority 2: Legacy unlinked unfinished 'thread' memory with explicit due date (never re-asked if unanswered)
        val dueThread = if (!forceAct && prefs.autoTidyEnabled) store.dueThreads().firstOrNull() else null
        if (dueThread != null) {
            Brain.threadFollowUp(this, dueThread, appInfo) { line ->
                if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return@threadFollowUp
                if (typing || prefs.quietCompanionActive) return@threadFollowUp
                if (System.currentTimeMillis() < prefs.dndUntilMs || prefs.appearanceMode == Prefs.MODE_HIDDEN) return@threadFollowUp
                if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true ||
                    chatOverlay?.isOpen == true || quickReply?.isOpen == true || quietOverlay?.isOpen == true
                ) return@threadFollowUp
                // Only mark nudged right as it is actually displayed!
                store.markThreadNudged(dueThread.id)
                store.addMessage("assistant", line, appInfo?.appName ?: "", false)
                store.logEvent("thread_followup", "想起「${dueThread.text.take(14)}」，敲屏轻问了一句：「$line」")
                if (petStage == "hidden") {
                    showPeekWithLine(line, alsoBubbles = false, proactive = true)
                } else {
                    jsPerform("call")
                    showBubbleText(line, 15_000L, proactive = true)
                }
            }
            return
        }

        // Priority 3 (Module 07): One concrete sharing choice (bookmark finished/color/hairpiece/room decor),
        // sharing the autonomous outing slot! If busy/DND/quiet, it waits quietly in her Little Notebook.
        val pendingShare = if (!forceAct) LivingPlanEngine.nextPendingShareForScreen(store) else null
        if (pendingShare != null) {
            if (!typing && !prefs.quietCompanionActive && System.currentTimeMillis() >= prefs.dndUntilMs &&
                prefs.appearanceMode != Prefs.MODE_HIDDEN && !sensitiveHidden && !sensitiveHidingInProgress
            ) {
                LivingPlanEngine.markShareShownOnScreen(store, pendingShare.id)
                presentShareChoiceOnScreen(pendingShare)
                return
            }
        }

        // Priority 4 (Module 04): Occasional two-tap secret knock signal when floating quietly (100% offline!)
        if (!forceAct && petStage == "float" && !typing && !prefs.quietCompanionActive &&
            System.currentTimeMillis() >= prefs.dndUntilMs && Random.nextFloat() < 0.14f
        ) {
            triggerKnockSignal(proactive = true)
            return
        }

        Brain.autonomousTurn(this, state, appInfo, forceAct = forceAct) { decision ->
            if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return@autonomousTurn
            if (!forceAct && (typing || prefs.quietCompanionActive || System.currentTimeMillis() < prefs.dndUntilMs || prefs.appearanceMode == Prefs.MODE_HIDDEN)) {
                return@autonomousTurn
            }
            val act = decision.action
            val say = decision.say
            when {
                act == "quiet" -> Unit
                state == "semi_hidden" && (act == "peek_say" || act == "peek_bubbles") -> {
                    store.logEvent(
                        "self_action",
                        if (act == "peek_bubbles") "从屏幕边缘探头出来吹了几个泡泡，说了「$say」"
                        else "从屏幕边缘探出半个脑袋跟主人打招呼：「$say」",
                    )
                    if (say.isNotBlank()) store.addMessage("assistant", say, appInfo?.appName ?: "", false)
                    showPeekWithLine(say, alsoBubbles = (act == "peek_bubbles"), proactive = true)
                }
                act == "blow_bubbles" -> {
                    if (petStage == "hidden") enterFloatMode()
                    store.logEvent("self_action", if (say.isNotBlank()) "自己在屏幕上吹了一串泡泡：「$say」" else "自己在屏幕上吹了一串泡泡")
                    launchBubbles(say)
                }
                act == "hum" || act == "sit_rest" || act == "say" -> {
                    if (petStage == "hidden") enterFloatMode()
                    val desc = when (act) {
                        "hum" -> "自己在屏幕上哼了会儿歌"
                        "sit_rest" -> "自己在屏幕上坐下来打了个盹"
                        else -> "敲了敲玻璃主动跟主人发起了气泡聊天"
                    }
                    store.logEvent("self_action", if (say.isNotBlank()) "$desc：「$say」" else desc)
                    val isProactiveTalk = (act == "say")
                    if (isProactiveTalk && say.isNotBlank()) {
                        store.addMessage("assistant", say, appInfo?.appName ?: "", false)
                    }
                    jsPerform(if (isProactiveTalk) "call" else act) // talking first: she knocks on the glass
                    if (say.isNotBlank()) {
                        showBubbleText(say, if (isProactiveTalk) 14_000L else 5200L, proactive = isProactiveTalk)
                    }
                }
                else -> {
                    if (state == "semi_hidden" && forceAct) showPeekWithLine(say.ifBlank { "探个头看看你在干嘛" }, false, proactive = true)
                }
            }
        }
    }

    private fun applySettingsChange() {
        scheduleNextAutonomous()
        scheduleNextWatch()
        val curActivity = prefs.activityMode
        val activityChanged = lastAppliedActivityMode.isNotBlank() && lastAppliedActivityMode != curActivity
        lastAppliedActivityMode = curActivity
        if (curActivity != Prefs.ACTIVITY_FREE_ROAM) {
            roamPerchLedge = null
        }
        refreshActiveLedges()
        when (prefs.appearanceMode) {
            Prefs.MODE_ALWAYS -> if (prefs.shown) enterFloatMode()
            Prefs.MODE_HIDDEN -> {
                petStage = "hidden"
                popups?.hideAll()
                applyWindowVisibility()
            }
            Prefs.MODE_OCCASIONAL -> {
                if (petStage == "float") {
                    petStage = "hidden"
                    popups?.hideAll()
                    applyWindowVisibility()
                } else {
                    applyWindowVisibility()
                }
            }
        }
        if (!prefs.screenMotionReactEnabled) {
            resetMotionPose()
        }
        if (!prefs.dynamicIslandEnabled && hangingOnIsland) {
            dropFromDynamicIsland("settings")
        } else if (hangingOnIsland) {
            main.removeCallbacks(autoDropFromIsland)
            if (!shouldNeverAutoDropIsland()) {
                val hangMs = if (islandMusicMode) 58_000L else Random.nextLong(26_000L, 42_000L)
                main.postDelayed(autoDropFromIsland, hangMs)
            }
        }
        if (activityChanged) {
            if (appInFront || !screenOn || sensitiveHidden) {
                pendingActivityModeReact = true
            } else {
                reactToActivityModeChange(say = true)
            }
        }
        syncMotionSensor()
        updateNote()
        if (prefs.typingDodgeEnabled) keepClearOfTyping() else onTypingOver()
    }

    private fun cycleActivityModeQuickly() {
        val next = when (prefs.activityMode) {
            Prefs.ACTIVITY_CLASSIC -> Prefs.ACTIVITY_TOP_BAR
            Prefs.ACTIVITY_TOP_BAR -> Prefs.ACTIVITY_FREE_ROAM
            else -> Prefs.ACTIVITY_CLASSIC
        }
        prefs.activityMode = next
        lastAppliedActivityMode = next
        lastActivityAt = SystemClock.uptimeMillis()
        if (next != Prefs.ACTIVITY_FREE_ROAM) roamPerchLedge = null
        refreshActiveLedges()
        Haptics.gameTap(this)
        SoundFx.pop(this)
        reactToActivityModeChange(say = true)
    }

    private fun reactToActivityModeChange(say: Boolean) {
        if (appInFront || !screenOn || sensitiveHidden || dragging || fishingActive || prefs.quietCompanionActive) return
        if (petStage == "hidden") {
            if (prefs.appearanceMode == Prefs.MODE_HIDDEN) return
            enterFloatMode()
        }
        if (petStage != "float") return
        refreshActiveLedges()
        when (prefs.activityMode) {
            Prefs.ACTIVITY_TOP_BAR -> {
                lastManualDownDragAt = 0L
                if (hangingOnIsland) {
                    main.removeCallbacks(autoDropFromIsland)
                    if (say) showBubbleText("我就继续挂在上面陪你啦，不会自己掉下去的✨", 2800L)
                } else {
                    hopOntoTopRail(say = say)
                }
            }
            Prefs.ACTIVITY_FREE_ROAM -> {
                if (hangingOnIsland) {
                    dropFromDynamicIsland("settings")
                }
                if (say) showBubbleText("整屏自由漫游开启！我到处逛逛去~", 2800L)
                main.postDelayed({
                    if (petStage == "float" && !dragging && !falling && !walking && !roaming && !hangingOnIsland && prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM) {
                        onStrollWish()
                    }
                }, 480L)
            }
            else -> {
                roamPerchLedge = null
                refreshActiveLedges()
                if (hangingOnIsland && !prefs.islandStayHangEnabled) {
                    dropFromDynamicIsland("manual")
                } else if (isVirtualLedge(standingLedge?.id)) {
                    standingLedge = null
                    web?.evaluateJavascript("window.nookling&&window.nookling.clearSideLean&&window.nookling.clearSideLean()", null)
                    ensureGrounded()
                }
                if (say) showBubbleText("好嘞，切回经典贴底模式啦~", 2400L)
            }
        }
    }

    private fun isVirtualLedge(id: String?): Boolean =
        id == TYPING_LEDGE_ID || id == TOP_RAIL_LEDGE_ID || id == ROAM_PERCH_LEDGE_ID

    private fun shouldNeverAutoDropIsland(): Boolean =
        prefs.islandStayHangEnabled || (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR && islandHungManually)

    private fun buildTopRailLedge(a: Rect, p: WindowManager.LayoutParams): ScreenLedge {
        val spec = currentIslandSpec()
        val islandClearTop = if (spec != null && spec.pillRect.bottom > a.top) {
            (spec.pillRect.bottom - dp(4)).coerceAtMost(a.top + dp(34))
        } else {
            a.top + dp(4)
        }
        val winY = islandClearTop.coerceAtLeast(a.top + dp(4)).coerceIn(a.top, floorY(p))
        val feetY = winY + p.height * FOOT_Y_FRAC
        val ny = ((feetY - a.top) / a.height().coerceAtLeast(1).toFloat()).coerceIn(0.06f, 0.36f)
        return ScreenLedge(TOP_RAIL_LEDGE_ID, 0.03f, ny, 0.97f, ny)
    }

    private fun buildLocalRoamPerch(a: Rect, feetX: Float, feetY: Float, wideTop: Boolean = false): ScreenLedge {
        val ny = ((feetY - a.top) / a.height().coerceAtLeast(1).toFloat()).coerceIn(0.06f, 0.92f)
        if (wideTop) {
            return ScreenLedge(ROAM_PERCH_LEDGE_ID, 0.03f, ny, 0.97f, ny)
        }
        val cx = ((feetX - a.left) / a.width().coerceAtLeast(1).toFloat()).coerceIn(0.08f, 0.92f)
        val halfSpan = 0.14f
        val x1 = (cx - halfSpan).coerceIn(0.02f, 0.78f)
        val x2 = (cx + halfSpan).coerceIn(x1 + 0.16f, 0.98f)
        return ScreenLedge(ROAM_PERCH_LEDGE_ID, x1, ny, x2, ny)
    }

    fun hopOntoTopRail(say: Boolean = false): Boolean {
        if (petStage != "float" || dragging || falling || slidingRamp != null || hangingOnIsland || tiltSlideDir != 0) return false
        if (!screenOn || appInFront || sensitiveHidden) return false
        val p = params ?: return false
        val a = area()
        refreshActiveLedges()
        val rail = activeLedges.firstOrNull { it.id == TOP_RAIL_LEDGE_ID } ?: buildTopRailLedge(a, p)
        val pad = maxOf(dp(24).toFloat(), p.width * 0.55f)
        val minTx = (rail.px1(a) + pad).coerceAtLeast(a.left + p.width * 0.5f)
        val maxTx = (rail.px2(a) - pad).coerceAtMost(a.right - p.width * 0.5f).coerceAtLeast(minTx)
        val curCx = p.x + p.width * 0.5f
        val tx = if (abs(curCx - a.centerX()) < a.width() * 0.2f) {
            if (Random.nextBoolean()) minTx + (maxTx - minTx) * 0.12f else maxTx - (maxTx - minTx) * 0.12f
        } else {
            curCx.coerceIn(minTx, maxTx)
        }
        val ty = rail.surfaceYAt(tx, a)
        leapTo(tx, ty)
        if (say) {
            showBubbleText(listOf("嗖——我去屏幕上面待着跑两步，不挡你看屏✨", "跳到顶部跑道啦！我在上面陪你~").random(), 2800L)
        }
        return true
    }

    // ---- Peek / Climb / Float / Depth-Run / Hide / Summon transitions ----

    private fun shouldUseDepthRunIn(): Boolean = when (prefs.entryStyle) {
        Prefs.ENTRY_DEPTH_RUN -> true
        Prefs.ENTRY_MIX -> Random.nextFloat() < 0.58f
        else -> false
    }

    private fun shouldUseDepthRunOut(): Boolean = when (prefs.entryStyle) {
        Prefs.ENTRY_DEPTH_RUN -> petStage != "peek"
        Prefs.ENTRY_MIX -> petStage != "peek" && Random.nextFloat() < 0.65f
        else -> false
    }

    /**
     * Cinematic 3D depth entrance: she starts tiny on the distant horizon inside the screen and runs
     * closer and closer until braking right in front of the glass!
     */
    private fun enterWithDepthRun(
        greeting: String = "",
        proactive: Boolean = false,
        alsoBubbles: Boolean = false,
        autoRetreatAfter: Boolean = false,
        onArrived: (() -> Unit)? = null,
    ) {
        stopBody()
        main.removeCallbacks(autoRetreat)
        petStage = "float"
        popups?.hideAll()
        refreshActiveLedges()
        params?.let {
            val a = area()
            val saved = prefs.spot
            if (saved != null) {
                it.x = saved.first
                it.y = saved.second
            } else {
                corner(it)
            }
            clamp(it)
            val feetX = it.x + it.width * 0.5f
            val feetY = it.y + it.height * FOOT_Y_FRAC
            val topRail = if (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR) {
                activeLedges.firstOrNull { l -> l.id == TOP_RAIL_LEDGE_ID }
            } else null
            val savedLedge = findFlatLedgeNearFeet(feetX, feetY, a, dp(18).toFloat())
            when {
                topRail != null && (savedLedge == null || savedLedge.id == TOP_RAIL_LEDGE_ID) -> {
                    standingLedge = topRail
                    it.y = (topRail.surfaceYAt(feetX, a) - it.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floorY(it))
                }
                savedLedge != null -> {
                    standingLedge = savedLedge
                    it.y = (savedLedge.surfaceYAt(feetX, a) - it.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floorY(it))
                }
                prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM && it.y < floorY(it) - dp(20) -> {
                    roamPerchLedge = buildLocalRoamPerch(a, feetX, feetY, wideTop = it.y <= a.top + dp(38))
                    refreshActiveLedges()
                    standingLedge = roamPerchLedge
                }
                else -> {
                    standingLedge = null
                    it.y = floorY(it)
                }
            }
            updateLayout()
        }
        applyWindowVisibility()
        pendingRunInDone = {
            if (!appInFront && screenOn && !sensitiveHidden && petStage == "float") {
                if (greeting.isNotBlank()) {
                    showBubbleText(greeting, if (proactive) 12_500L else 4_200L, proactive = proactive)
                }
                if (alsoBubbles) {
                    main.postDelayed({ if (petStage == "float" && !sensitiveHidden) launchBubbles("") }, 450L)
                }
                if (autoRetreatAfter) {
                    main.removeCallbacks(autoRetreat)
                    main.postDelayed(autoRetreat, PEEK_IGNORE_MS)
                }
                onArrived?.invoke()
            }
        }
        dispatchMode("run_in", Prefs.EDGE_BOTTOM)
        if (!prefs.screenMotionReactEnabled) {
            resetMotionPose()
        }
        syncMotionSensor()
        updateNote()
    }

    fun onRunInFinished() {
        val cb = pendingRunInDone
        pendingRunInDone = null
        cb?.invoke()
    }

    /** 1-tap full demo: runs in from deep inside screen -> waves -> spins around and runs back tiny -> returns! */
    private fun previewDepthRunRoundTrip() {
        if (appInFront || !screenOn || sensitiveHidden) return
        previewDepthRunActive = true
        enterWithDepthRun(
            greeting = "呼呼——我从屏幕里面跑过来啦✨",
            proactive = false,
        ) {
            main.postDelayed({
                if (!previewDepthRunActive || appInFront || !screenOn || sensitiveHidden || dragging) {
                    previewDepthRunActive = false
                    return@postDelayed
                }
                showBubbleText("现在再跑回屏幕里面给你看哦~", 1300L)
                main.postDelayed({
                    if (!previewDepthRunActive || appInFront || !screenOn || sensitiveHidden || dragging) {
                        previewDepthRunActive = false
                        return@postDelayed
                    }
                    startRetreat(forceDepthRunOut = true)
                }, 850L)
            }, 1900L)
        }
    }

    private fun showPeekWithLine(greeting: String, alsoBubbles: Boolean, proactive: Boolean = true, forceEdge: String? = null) {
        if (forceEdge == null && shouldUseDepthRunIn()) {
            enterWithDepthRun(
                greeting = greeting.ifBlank { "跑过来看看你在干嘛~" },
                proactive = proactive,
                alsoBubbles = alsoBubbles,
                autoRetreatAfter = (prefs.appearanceMode == Prefs.MODE_OCCASIONAL),
            )
            return
        }
        stopBody()
        val edges = prefs.enabledEdges().toMutableList()
        val canIslandPeek = prefs.dynamicIslandEnabled && prefs.islandPeekEnabled && currentIslandSpec() != null
        currentEdge = when {
            forceEdge != null -> forceEdge
            canIslandPeek && Random.nextFloat() < 0.28f -> Prefs.EDGE_ISLAND
            else -> edges.random()
        }
        petStage = "peek"
        popups?.hideAll()
        params?.let {
            positionForEdge(it, currentEdge)
            updateLayout()
        }
        applyWindowVisibility()
        updateNote()
        dispatchMode("peek", currentEdge)
        showBubbleText(greeting.ifBlank { "在干嘛呢" }, 13_000L, proactive = proactive)
        if (alsoBubbles) {
            main.postDelayed({ if (petStage == "peek" || petStage == "climbed") launchBubbles("") }, 750L)
        }
        main.removeCallbacks(autoRetreat)
        main.postDelayed(autoRetreat, PEEK_IGNORE_MS)
    }

    fun triggerIslandPeekNow() {
        if (appInFront || !screenOn) return
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) return
        if (!prefs.dynamicIslandEnabled || currentIslandSpec() == null) {
            showBubbleText("先开启灵动岛互动，我才能钻进去探头哦~", 3400L)
            return
        }
        val line = listOf(
            "嘿嘿！灵动岛里面暖乎乎的，偷偷看你在刷啥~",
            "嘘——我钻进灵动岛啦，点我我就跳下来！",
            "从灵动岛探个头！上面视野超级好✨",
        ).random()
        showPeekWithLine(line, alsoBubbles = false, proactive = true, forceEdge = Prefs.EDGE_ISLAND)
    }

    fun triggerPeekNow(knownApp: AppUsageInfo? = null) {
        if (appInFront || !screenOn) return
        val appInfo = knownApp ?: AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) {
            Toast.makeText(this, "当前是隐私应用，她先躲起来不打扰哦", Toast.LENGTH_SHORT).show()
            return
        }
        scheduleNextAutonomous()
        Brain.peekGreeting(this, appInfo) { greeting ->
            if (appInFront || !screenOn) return@peekGreeting
            showPeekWithLine(greeting, alsoBubbles = false, proactive = true)
        }
    }

    /** Called by side-edge double-tap knock, Quick Settings tile, or gentle shake while hidden! */
    private fun summonFromShortcut(viaDetail: String) {
        if (appInFront || !screenOn) return
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) {
            Toast.makeText(this, "当前是隐私应用，先不打扰哦", Toast.LENGTH_SHORT).show()
            return
        }
        lastActivityAt = SystemClock.uptimeMillis()
        if (prefs.appearanceMode == Prefs.MODE_HIDDEN) {
            summonBackFromPermanentHide(viaDetail = viaDetail)
            return
        }
        prefs.shown = true
        if (prefs.appearanceMode == Prefs.MODE_ALWAYS) {
            val line = listOf("来啦来啦！", "叫我干嘛~", "我跑出来找你啦✨").random()
            if (shouldUseDepthRunIn()) {
                enterWithDepthRun(greeting = line, proactive = true)
            } else {
                enterFloatMode()
                jsPerform("say")
                showBubbleText(line, 4200L, proactive = true)
            }
        } else {
            triggerPeekNow(appInfo)
        }
    }

    private fun summonBackFromPermanentHide(viaDetail: String = "回小窝把你重新喊回屏幕上了") {
        if (appInFront || !screenOn) return
        val hiddenAt = prefs.lastPermanentHideAt
        val elapsedStr = if (hiddenAt > 0L) {
            val mins = ((System.currentTimeMillis() - hiddenAt) / 60_000L).coerceAtLeast(0L)
            when {
                mins < 1L -> "刚过几十秒"
                mins < 60L -> "${mins}分钟前"
                else -> "${mins / 60}小时${mins % 60}分钟前"
            }
        } else "刚才"

        prefs.appearanceMode = Prefs.MODE_ALWAYS
        prefs.shown = true
        prefs.lastPermanentHideAt = 0L
        enterFloatMode()
        HerMood.touched()
        HerMood.set("sulky", 5, "刚被永久藏起来，又被喊了出来")

        val store = MemoryStore.get(this)
        val detail = "主人${elapsedStr}才把你永久隐藏回屋里，现在又$viaDetail"
        store.logEvent("summon_back", detail)
        recordPhysical(detail)

        val appInfo = AppTracker.currentApp(this, prefs)
        Brain.reactToInteraction(
            context = this,
            eventKind = "summon_back",
            eventDetail = detail,
            screenState = "on_screen",
            appInfo = appInfo,
            fallback = "刚才还把我藏起来呢，现在咋又喊我出来了",
        ) { line ->
            jsPerform("sulking")
            showBubbleText(line, 6800L, proactive = true)
        }
    }

    /** Manually or autonomously knock on the screen glass and start a proactive bubble conversation! */
    fun triggerProactiveBubbleChat() {
        if (appInFront || !screenOn) return
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) return
        if (petStage == "hidden") enterFloatMode()
        jsPerform("call") // Claude's knock_screen glass-ripple animation!
        Brain.proactiveChatStarter(this, appInfo) { line ->
            if (appInFront || !screenOn || petStage == "hidden") return@proactiveChatStarter
            showBubbleText(line, 14_500L, proactive = true)
        }
    }

    /**
     * Triggered by MessageNoticeService when WeChat / SMS / QQ / work messages arrive:
     * she knocks right on the screen glass (with glass ripples & triple haptics) and tells you someone's looking for you!
     */
    fun onIncomingNotification(notice: MessageNoticeService.IncomingNotice, isTest: Boolean = false) {
        if (!screenOn || sensitiveHidden) return
        if (!isTest && appInFront) return
        if (!isTest && !prefs.notifyKnockEnabled) return
        if (!isTest && prefs.quietCompanionActive) return // Silent Companion Mode: suppress knocks & NEVER replay after exit
        if (!isTest && prefs.appearanceMode == Prefs.MODE_HIDDEN) return
        if (!isTest && System.currentTimeMillis() < prefs.dndUntilMs) return
        if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true ||
            chatOverlay?.isOpen == true || quickReply?.isOpen == true || ledgeEditor?.isOpen == true
        ) return

        val fgApp = AppTracker.currentApp(this, prefs)
        if (!isTest && fgApp != null) {
            if (fgApp.isSensitive) return
            // Don't knock to say "微信有消息" when the owner is already looking at WeChat!
            if (fgApp.packageName == notice.packageName) return
        }

        val wokeFromHidden = (petStage == "hidden")
        main.removeCallbacks(autoRetreat)
        if (petStage == "hidden" || petStage == "peek") {
            enterFloatMode()
        } else if (!hangingOnIsland) {
            stopWalk(tellPage = false)
            stopRoam(clearVisual = true)
        }

        lastActivityAt = SystemClock.uptimeMillis()
        val action = if (notice.category == "sms") "notify_sms" else "notify_knock"
        val line = buildNotificationKnockLine(notice)
        val onOpenTarget: (() -> Unit)? = if (!isTest) {
            { openNotificationTarget(notice) }
        } else {
            null
        }

        val showDelay = if (wokeFromHidden) 260L else 60L
        main.postDelayed({
            if (!screenOn || sensitiveHidden || petStage == "hidden" || hideSeekActive) return@postDelayed
            jsPerform(action)
            SoundFx.notifyChime(this)
            if (hangingOnIsland) {
                Haptics.notifyKnock(this)
            }
            val duration = 8_500L
            popups?.showSpeech(
                text = line,
                durationMs = duration,
                petRect = petRect(),
                safeArea = area(),
                proactive = true,
                ctaLabel = if (onOpenTarget != null) "去看看 ${notice.appLabel} ↗" else "",
                onCtaClick = onOpenTarget,
                onTimeout = if (wokeFromHidden && prefs.appearanceMode == Prefs.MODE_OCCASIONAL) {
                    {
                        if (!dragging && !hideSeekActive && petStage == "float" && prefs.appearanceMode == Prefs.MODE_OCCASIONAL) {
                            startRetreat()
                        }
                    }
                } else {
                    null
                },
            )
            val talkMs = (line.length * 140L + 600L).coerceIn(1000L, 3200L)
            web?.evaluateJavascript("window.nookling&&window.nookling.talk&&window.nookling.talk($talkMs,false)", null)
        }, showDelay)
    }

    private fun buildNotificationKnockLine(n: MessageNoticeService.IncomingNotice): String {
        val who = n.sender
        return when {
            n.isMissedCall && who.isNotBlank() ->
                listOf(
                    "咚咚！刚才「$who」给你打电话没接到哦，快回看看~",
                    "（敲屏幕）喂——「$who」的未接来电！",
                ).random()
            n.isMissedCall ->
                listOf(
                    "咚咚！刚有未接来电，快看看是谁打来的~",
                    "（敲玻璃）有人给你打电话啦，别漏接咯！",
                ).random()
            n.isOtp ->
                listOf(
                    "咚咚！来了一条验证码短信，快去填吧~",
                    "（敲屏幕）收到验证码短信咯！",
                ).random()
            n.category == "sms" && who.isNotBlank() ->
                listOf(
                    "咚咚！「$who」给你发短信啦，去看看吧~",
                    "（敲玻璃）来新短信咯，是「$who」发来的！",
                ).random()
            n.category == "sms" ->
                listOf(
                    "咚咚！来新短信啦，看看是不是重要的事~",
                    "（敲屏幕）叮咚，有新短信进来咯！",
                    "喂喂——手机来短信啦，快去瞧一眼~",
                ).random()
            who.isNotBlank() ->
                listOf(
                    "咚咚！${n.appLabel}上「$who」找你啦，快去回一下~",
                    "（敲屏幕）喂——「$who」在${n.appLabel}发消息找你咯！",
                    "咚咚咚！${n.appLabel}有「$who」的新消息，别忘看哦~",
                ).random()
            else ->
                listOf(
                    "咚咚！${n.appLabel}来新消息啦，有人找你哦~",
                    "（敲玻璃）快看快看，${n.appLabel}有人发消息找你了！",
                    "咚咚咚——${n.appLabel}有新消息进来啦，别漏掉咯~",
                ).random()
        }
    }

    private fun openNotificationTarget(notice: MessageNoticeService.IncomingNotice) {
        val sent = runCatching {
            val pi = notice.contentIntent
            if (pi != null) {
                pi.send()
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!sent) {
            runCatching {
                val launch = packageManager.getLaunchIntentForPackage(notice.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                }
            }
        }
    }

    private fun performSemiHideFromDrag() {
        prefs.appearanceMode = Prefs.MODE_OCCASIONAL
        prefs.shown = true
        val store = MemoryStore.get(this)
        val detail = "主人把你拖到屏幕左边缘设成了「半隐藏」（平时躲边上，偶尔可以探头看看）"
        store.logEvent("hide_semi", detail)
        recordPhysical(detail)
        scheduleNextAutonomous()
        updateNote()

        Brain.reactToInteraction(
            context = this,
            eventKind = "hide_semi",
            eventDetail = detail,
            screenState = "semi_hidden",
            appInfo = AppTracker.currentApp(this, prefs),
            fallback = "行吧我先躲边上，偶尔偷看你一眼",
        ) { line ->
            showBubbleText(line, 2200L)
            currentEdge = Prefs.EDGE_LEFT
            main.postDelayed({ startRetreat() }, 1650L)
        }
    }

    private fun performPermanentHideFromDrag() {
        prefs.appearanceMode = Prefs.MODE_HIDDEN
        prefs.shown = false
        prefs.lastPermanentHideAt = System.currentTimeMillis()
        val store = MemoryStore.get(this)
        val detail = "主人把你拖到屏幕右边缘「永久隐藏」了，只能等主人回小窝App里再喊你出来"
        store.logEvent("hide_permanent", detail)
        store.addMemory("被主人拖到屏幕边缘永久隐藏回屋了", layer = "experience", scope = "private", felt = "有点委屈", source = "在屏幕上时")
        recordPhysical(detail)
        updateNote()

        Brain.reactToInteraction(
            context = this,
            eventKind = "hide_permanent",
            eventDetail = detail,
            screenState = "perm_hidden",
            appInfo = AppTracker.currentApp(this, prefs),
            fallback = "嫌我烦啦？那我回盒子待着去了",
        ) { line ->
            jsPerform("sulking")
            showBubbleText(line, 2200L)
            currentEdge = Prefs.EDGE_RIGHT
            main.postDelayed({ startRetreat() }, 1850L)
        }
    }

    private fun enterFloatMode() {
        stopBody()
        petStage = "float"
        popups?.hideAll()
        refreshActiveLedges()
        params?.let {
            val a = area()
            val saved = prefs.spot
            if (saved != null) {
                it.x = saved.first
                it.y = saved.second
            } else {
                corner(it)
            }
            clamp(it)
            val feetX = it.x + it.width * 0.5f
            val feetY = it.y + it.height * FOOT_Y_FRAC
            val topRail = if (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR) {
                activeLedges.firstOrNull { l -> l.id == TOP_RAIL_LEDGE_ID }
            } else null
            val savedLedge = findFlatLedgeNearFeet(feetX, feetY, a, dp(18).toFloat())
            when {
                topRail != null && (savedLedge == null || savedLedge.id == TOP_RAIL_LEDGE_ID) -> {
                    standingLedge = topRail
                    it.y = (topRail.surfaceYAt(feetX, a) - it.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floorY(it))
                }
                savedLedge != null -> {
                    standingLedge = savedLedge
                    it.y = (savedLedge.surfaceYAt(feetX, a) - it.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floorY(it))
                }
                prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM && it.y < floorY(it) - dp(20) -> {
                    roamPerchLedge = buildLocalRoamPerch(a, feetX, feetY, wideTop = it.y <= a.top + dp(38))
                    refreshActiveLedges()
                    standingLedge = roamPerchLedge
                }
                else -> {
                    standingLedge = null
                    it.y = floorY(it) // she stands on the bottom of the screen when not on a ledge
                }
            }
            updateLayout()
        }
        applyWindowVisibility()
        dispatchMode("float", Prefs.EDGE_BOTTOM)
        if (!prefs.screenMotionReactEnabled) {
            resetMotionPose()
        }
        syncMotionSensor()
        updateNote()
    }

    fun openLedgeEditor() {
        if (appInFront || !screenOn) return
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        focusLock?.dismiss()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        ledgeGuide?.dismissNow()
        val appInfo = AppTracker.currentApp(this, prefs)
        ledgeEditor?.open(area(), appInfo)
    }

    private fun onLedgesEdited() {
        refreshActiveLedges()
        val p = params
        if ((petStage == "float" || petStage == "climbed") && p != null) {
            petStage = "float"
            if (reapplySeatAfterLayoutChange()) {
                updateLayout()
                popups?.reposition(petRect(), area())
            }
            ensureGrounded()
            if (activeLedges.isNotEmpty() && !prefs.quietCompanionActive) {
                val slides = activeLedges.count { it.isSlide }
                val line = if (slides > 0) "记住啦！有滑梯可以玩诶~" else "记住这些隐形落脚线啦~"
                showBubbleText(line, 3600L)
                // Give a playful immediate hop onto one of the new ledges/slides after 900ms!
                main.postDelayed({
                    if (petStage == "float" && !dragging && !falling && slidingRamp == null && !prefs.quietCompanionActive) {
                        tryHopToAnotherLedge(force = true)
                    }
                }, 900L)
            }
        }
    }

    /** Gravity invariant: she must ALWAYS stand on an active drawn ledge or the screen floor — NEVER float in thin air! */
    private fun ensureGrounded() {
        if (petStage != "float" || appInFront || !screenOn || sensitiveHidden || fishingActive) return
        if (dragging || falling || sliding || skating || tiltSlideDir != 0 || walking || roaming || perchedOnLedge || slidingRamp != null || hangingOnIsland) return
        val p = params ?: return
        val a = area()
        val floor = floorY(p)
        if (p.y >= floor - dp(6)) {
            standingLedge = null
            if (p.y != floor) {
                p.y = floor
                updateLayout()
            }
            return
        }
        val fx = p.x + p.width * 0.5f
        val fy = p.y + p.height * FOOT_Y_FRAC
        val cur = findFlatLedgeNearFeet(fx, fy, a, dp(16).toFloat())
        if (cur != null) {
            standingLedge = cur
            val snapY = (cur.surfaceYAt(fx, a) - p.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floor)
            if (abs(p.y - snapY) > dp(2)) {
                p.y = snapY
                updateLayout()
            }
            return
        }
        // Not on floor and not on any active flat ledge -> drop cleanly with gravity!
        standingLedge = null
        passThroughUntilY = -1f
        web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
        startFall(0f, 0f)
    }

    private fun refreshActiveLedges(knownPkg: String? = null) {
        val pkg = knownPkg ?: AppTracker.currentApp(this, prefs)?.packageName ?: lastSeenAppPkg
        val p = params
        val a = area()
        val topRail = if (p != null && prefs.activityMode == Prefs.ACTIVITY_TOP_BAR) {
            buildTopRailLedge(a, p)
        } else null
        val roamPerch = if (prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM) roamPerchLedge else null
        activeLedges = LedgeStore.activeForApp(prefs, pkg) + listOfNotNull(topRail, roamPerch, typingLedge)
    }

    private fun findFlatLedgeNearFeet(feetX: Float, feetY: Float, a: Rect, tolPx: Float): ScreenLedge? =
        activeLedges
            .filter { !it.isSlide && it.containsX(feetX, a, padPx = dp(12).toFloat()) }
            .minByOrNull { abs(it.surfaceYAt(feetX, a) - feetY) }
            ?.takeIf { abs(it.surfaceYAt(feetX, a) - feetY) <= tolPx }

    private fun findSlideNearFeet(feetX: Float, feetY: Float, a: Rect, tolPx: Float): ScreenLedge? =
        activeLedges
            .filter { it.isSlide && it.containsX(feetX, a, padPx = dp(12).toFloat()) }
            .minByOrNull { abs(it.surfaceYAt(feetX, a) - feetY) }
            ?.takeIf { abs(it.surfaceYAt(feetX, a) - feetY) <= tolPx }

    /** Highest ledge directly below her feet while dragging (for subtle highlight cue). */
    private fun findPredictedLandingLedge(feetX: Float, feetY: Float, a: Rect): ScreenLedge? =
        activeLedges
            .filter { it.containsX(feetX, a, padPx = dp(14).toFloat()) }
            .map { it to it.surfaceYAt(feetX, a) }
            .filter { (_, sy) -> sy >= feetY - dp(16) }
            .minByOrNull { (_, sy) -> sy }
            ?.first

    private fun launchBubbles(say: String) {
        if (appInFront || !screenOn || petStage == "hidden") return
        jsPerform("blow_bubbles")
        bubbles?.launch(petRect(), area(), count = 7)
        if (say.isNotBlank()) showBubbleText(say, 4200L)
    }

    fun onPetPageReady() {
        pageReady = true
        pendingModeCall?.invoke()
        pendingModeCall = null
        sendMood(force = true)
        syncQuietCompanionToJs()
        pushOrbitFishToJs()
    }

    private fun onMood(mood: String, energy: Float, express: Boolean) {
        if (express) moodToShowAt = SystemClock.uptimeMillis()
        sendMood(force = true, mood = mood, energy = energy)
    }

    private fun sendMood(force: Boolean, mood: String = HerMood.current(), energy: Float = HerMood.energy()) {
        if (!force && mood == sentMood && abs(energy - sentEnergy) < 0.05f) return
        if (!pageReady) return
        sentMood = mood
        sentEnergy = energy
        val m = JSONObject.quote(mood)
        web?.evaluateJavascript("window.nookling&&window.nookling.setMood&&window.nookling.setMood($m,$energy)", null)
    }

    fun onPeekTapped() {
        if (hideSeekActive && hideSeekHiding) {
            onHideSeekCaught(fromGrab = false)
            return
        }
        val invite = pendingGameInvite
        if (invite != null) {
            acceptPendingGameInvite(invite)
            return
        }
        stopWalk(tellPage = false)
        main.removeCallbacks(autoRetreat)
        petStage = "climbed"
        MemoryStore.get(this).logEvent("peek_tapped", "你探出脑袋后，主人点了你一下让你爬上来了")
        popups?.showActions(petRect(), area(), prefs.eyeEnabled, prefs.quietCompanionActive)
        updateNote()
        // Side/top edge climb-out: hop cleanly into screen gravity so she lands on a ledge or the floor instead of hovering!
        val edge = currentEdge
        if (edge != Prefs.EDGE_BOTTOM) {
            main.postDelayed({
                if (petStage != "climbed" || dragging || appInFront || !screenOn) return@postDelayed
                petStage = "float"
                syncJsStandingMode()
                refreshActiveLedges()
                val vx = when (edge) {
                    Prefs.EDGE_LEFT -> dp(120).toFloat()
                    Prefs.EDGE_RIGHT -> -dp(120).toFloat()
                    Prefs.EDGE_ISLAND -> Random.nextInt(-dp(65), dp(66)).toFloat()
                    else -> 0f
                }
                val vy = if (edge == Prefs.EDGE_TOP || edge == Prefs.EDGE_ISLAND) dp(45).toFloat() else -dp(110).toFloat()
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(vx, vy)
            }, 520L)
        } else {
            // Bottom edge: once pop_out finishes, she stands cleanly on the bottom floor in float stage.
            main.postDelayed({
                if (petStage == "climbed" && !dragging) {
                    petStage = "float"
                    syncJsStandingMode()
                    ensureGrounded()
                }
            }, 2400L)
        }
    }

    /** She popped out from below the bottom edge on her own: like a tap on the peek, without the action orbs. */
    fun onClimbedOut() {
        if (petStage != "peek") return
        stopWalk(tellPage = false)
        main.removeCallbacks(autoRetreat)
        petStage = "climbed"
        MemoryStore.get(this).logEvent("self_action", "自己从屏幕底下跳了出来，喊了一声「哈！」")
        updateNote()
        main.postDelayed({
            if (petStage == "climbed" && !dragging) {
                petStage = "float"
                syncJsStandingMode()
                ensureGrounded()
            }
        }, 2400L)
    }

    fun onBodyTapped() {
        if (hideSeekActive && hideSeekHiding) {
            onHideSeekCaught(fromGrab = false)
            return
        }
        val invite = pendingGameInvite
        if (invite != null) {
            acceptPendingGameInvite(invite)
            return
        }
        HerMood.touched()
        lastActivityAt = SystemClock.uptimeMillis()
        stopWalk(tellPage = false)
        stopRoam(clearVisual = false)
        main.removeCallbacks(autoRetreat)
        recordPhysical("主人刚才轻轻点了你一下")
        MemoryStore.get(this).logEvent("body_tap", "主人轻轻戳了你一下")

        val now = SystemClock.uptimeMillis()
        if (hangingOnIsland) {
            val isRepeatIslandTap = now - lastIslandPokeAt < 2600L
            lastIslandPokeAt = now
            if (isRepeatIslandTap) {
                islandPokeCount++
                if (islandPokeCount >= 2) {
                    islandPokeCount = 0
                    popups?.hideActions()
                    dropFromDynamicIsland("poke")
                    return
                }
            } else {
                islandPokeCount = 1
            }
            val kick = if (Random.nextBoolean()) 2.3f else -2.3f
            web?.evaluateJavascript("window.nookling&&window.nookling.islandSwing&&window.nookling.islandSwing($lastIslandSentTilt,$kick)", null)
            Haptics.poke(this)
            SoundFx.poke(this)
            showBubbleText(listOf("哎呀别推我，荡好高呀😆", "再戳我就要手滑掉下去啦！", "呜呼~荡起来了！").random(), 2200L)
            popups?.toggleActions(petRect(), area(), prefs.eyeEnabled, prefs.quietCompanionActive, prefs.activityMode)
            return
        }
        val isRepeatTap = now - lastBodyTapAt < 2200L
        lastBodyTapAt = now
        if (isRepeatTap && !prefs.quietCompanionActive) {
            popups?.hideActions()
            handlePokeReaction(
                kind = "body_poke",
                detail = "主人刚才连着戳了你一下",
                localLines = listOf("嗯？叫我呀", "戳我干嘛~", "在呢在呢", "痒一下！"),
            )
            return
        }
        popups?.toggleActions(petRect(), area(), prefs.eyeEnabled, prefs.quietCompanionActive, prefs.activityMode)
    }

    fun onPhysicalEvent(kind: String) {
        if (kind == "pop_out") { // her own jump out from the bottom edge, not a touch
            showBubbleText(listOf("哈！", "哈！！", "嘿！").random(), 1600L)
            return
        }
        lastActivityAt = SystemClock.uptimeMillis()
        if (kind == "drag_shake" && dragging) dragShakeReported = true
        HerMood.touched()
        if (kind == "drag_cling") {
            // Pulled along and holding on to the screen edge: she shouts at once, no model call (the drag is still going).
            if (dragging) dragShakeReported = true
            HerMood.set("sulky", 2, "被拖着走，扒着屏幕边不想走")
            val detail = "主人拖着你在屏幕上走，你死死扒住屏幕边不想被拖走"
            MemoryStore.get(this).logEvent(kind, detail)
            recordPhysical(detail)
            showBubbleText(listOf("别拖我了！", "放手放手！", "我不走——", "要去哪啦！").random(), 2600L)
            return
        }
        if (kind == "hold_hand") {
            HerMood.set("happy", 3, "牵了会儿小手")
            Haptics.palmPulse(this)
            SoundFx.poke(this)
            showBubbleText(listOf("牵住啦，手心暖暖的~", "嘿嘿，隔着玻璃牵一下手 ♥", "不松手哦~").random(), 3200L)
            MemoryStore.get(this).logEvent("glass_interact", "隔着玻璃轻轻牵了会儿手")
            return
        }
        if (kind == "gaze") {
            HerMood.set("cozy", 2, "一起发呆对视")
            Haptics.poke(this)
            showBubbleText(listOf("嗯…就这么安静看一会儿也挺好", "对上眼神啦，继续发会儿呆吧~").random(), 3000L)
            return
        }
        when (kind) {
            "head_pat" -> HerMood.set("happy", 3, "刚被摸了头")
            "rapid_poke" -> HerMood.set("sulky", 2, "被连着戳了好几下")
            "drag_shake" -> HerMood.set("sulky", 2, "被拎着甩来甩去")
            "wake_up" -> HerMood.set("sleepy", 1, "打盹被点醒了")
            "blow_bubbles" -> HerMood.set("happy", 2, "刚吹了一串泡泡")
        }
        stopWalk(tellPage = false)
        stopRoam(clearVisual = false)
        main.removeCallbacks(autoRetreat)
        val store = MemoryStore.get(this)

        // Configurable poke/pat AI response mode ("after_n" default | "local_only" | "always_ai")
        if (kind == "head_pat" || kind == "rapid_poke") {
            if (hangingOnIsland) {
                if (kind == "rapid_poke") {
                    dropFromDynamicIsland("poke")
                } else {
                    val kick = if (Random.nextBoolean()) 2.1f else -2.1f
                    web?.evaluateJavascript("window.nookling&&window.nookling.islandSwing&&window.nookling.islandSwing($lastIslandSentTilt,$kick)", null)
                    showBubbleText(listOf("挂在上面摸头好痒呀~", "别推别推要荡起来啦😆").random(), 2200L)
                }
                return
            }
            val detail = if (kind == "head_pat") "主人刚才摸了摸你的头" else "主人刚才连着戳了你好几下"
            val locals = if (kind == "head_pat") {
                listOf("头发乱啦", "嘿嘿", "摸头干嘛~", "还挺舒服的", "嗯哼~")
            } else {
                listOf("别戳了别戳了", "痒！！", "有事直说嘛", "再戳我闹脾气啦")
            }
            store.logEvent(kind, detail)
            recordPhysical(detail)
            if (prefs.quietCompanionActive) {
                if (kind == "head_pat") {
                    SoundFx.pop(this)
                    showBubbleText(listOf("嗯~", "嘿嘿", "我在这儿陪着你").random(), 1900L, proactive = false)
                }
                return
            }
            handlePokeReaction(kind, detail, locals)
            return
        }

        val (detail, fallback) = when (kind) {
            "blow_bubbles" -> "主人让你在屏幕上吹了一串泡泡" to listOf("呼——看泡泡", "飘上去啦").random()
            "wake_up" -> "你刚才坐着打了个盹，被主人点醒了" to listOf("嗯…我没睡", "醒啦醒啦").random()
            "drag_shake" -> "主人正拎着你在屏幕上晃来晃去" to listOf("晕了晕了！", "别甩我呀！").random()
            else -> return
        }
        store.logEvent(kind, detail)
        recordPhysical(detail)
        triggerAiReaction(kind, detail, fallback)
    }

    fun onHaptic(kind: String) {
        if (kind == "hold_hand") {
            HerMood.set("happy", 3, "牵了会儿小手")
            Haptics.palmPulse(this)
            SoundFx.poke(this)
            showBubbleText(listOf("牵住啦，手心暖暖的~", "嘿嘿，隔着玻璃牵一下手 ♥", "不松手哦~").random(), 3200L)
            MemoryStore.get(this).logEvent("glass_interact", "隔着玻璃轻轻牵了会儿手")
            return
        }
        if (kind == "gaze") {
            HerMood.set("cozy", 2, "一起发呆对视")
            Haptics.poke(this)
            showBubbleText(listOf("嗯…就这么安静看一会儿也挺好", "对上眼神啦，继续发会儿呆吧~").random(), 3000L)
            return
        }
        when (kind) {
            "knock" -> {
                Haptics.knockTap(this)
                SoundFx.knock(this)
            }
            "poke" -> {
                Haptics.poke(this)
                SoundFx.poke(this)
            }
            "land_soft" -> {
                Haptics.land(this, 0.36f)
                SoundFx.land(this, 0.36f)
            }
        }
    }

    fun onSfx(kind: String) {
        when {
            kind == "knock" -> SoundFx.knock(this)
            kind == "skate" -> SoundFx.skate(this)
            kind == "pop" -> SoundFx.pop(this)
            kind == "poke" -> SoundFx.poke(this)
            kind == "shy" -> SoundFx.shy(this)
            kind == "win" -> SoundFx.win(this)
            kind == "whoosh_up" -> SoundFx.whoosh(this, rising = true)
            kind == "whoosh_down" -> SoundFx.whoosh(this, rising = false)
            kind.startsWith("step:") -> {
                val scale = kind.substringAfter("step:").toFloatOrNull() ?: 0.7f
                SoundFx.step(this, scale)
            }
        }
    }

    private fun syncMusicPoll() {
        main.removeCallbacks(musicPollTick)
        val wantPoll = screenOn && !appInFront &&
            (prefs.musicGrooveEnabled || SystemClock.uptimeMillis() < musicPreviewUntilUp) &&
            petStage != "hidden"
        if (wantPoll) {
            main.postDelayed(musicPollTick, 2200L)
        }
    }

    private fun triggerMusicGroovePreview() {
        if (!screenOn) return
        if (petStage == "hidden") enterFloatMode()
        musicPreviewUntilUp = SystemClock.uptimeMillis() + 14_000L
        pollMusicStateFast()
        syncMusicPoll()
        SoundFx.equip(this)
        showBubbleText("听歌打节拍模式开启啦 ♪ ♫ 放歌时我会跟着节奏摇晃飘音符哦~", 4800L, proactive = false)
    }

    private fun pollMusicStateFast() {
        val nowUp = SystemClock.uptimeMillis()
        val previewOn = nowUp < musicPreviewUntilUp
        val enabled = (prefs.phoneStateAwareEnabled && prefs.musicGrooveEnabled) || previewOn
        if (!enabled || !screenOn || petStage == "hidden") {
            if (sentMusicPlaying) {
                sentMusicPlaying = false
                web?.evaluateJavascript("window.nookling&&window.nookling.setMusic&&window.nookling.setMusic(false)", null)
                if (hangingOnIsland) {
                    web?.evaluateJavascript("window.nookling&&window.nookling.islandSetMusic&&window.nookling.islandSetMusic(false)", null)
                }
            }
            return
        }
        val prevMusic = sentMusicPlaying
        val wantMusic = previewOn || PhoneState.snapshot(this).isMusicPlaying
        if (wantMusic != sentMusicPlaying) {
            sentMusicPlaying = wantMusic
            web?.evaluateJavascript("window.nookling&&window.nookling.setMusic&&window.nookling.setMusic($wantMusic)", null)
            if (hangingOnIsland) {
                web?.evaluateJavascript("window.nookling&&window.nookling.islandSetMusic&&window.nookling.islandSetMusic($wantMusic)", null)
            }
            // Auto-jump up to groove on the expanded Music Dynamic Island when real music starts!
            if (wantMusic && !prevMusic && !previewOn &&
                prefs.dynamicIslandEnabled && prefs.islandMusicHangEnabled &&
                petStage == "float" && !hangingOnIsland && !dragging && !falling && slidingRamp == null &&
                nowUp - lastMusicAutoIslandAt > 120_000L
            ) {
                lastMusicAutoIslandAt = nowUp
                if (jumpToDynamicIsland(forMusic = true)) return
            }
        }
    }

    private fun checkPhoneState() {
        pollMusicStateFast()
        syncMusicPoll()
        if (!prefs.phoneStateAwareEnabled) return
        val snap = PhoneState.snapshot(this)
        if (petStage == "hidden" || dragging || falling || slidingRamp != null || hangingOnIsland) return

        val now = System.currentTimeMillis()
        // Low battery sleepy nudge (<= 15%, not charging, once per 35 min)
        if (snap.isLowBattery && now - lastLowBatWarnAt > 35 * 60_000L) {
            lastLowBatWarnAt = now
            HerMood.set("sleepy", 5, "手机电量快见底了")
            val store = MemoryStore.get(this)
            val detail = "注意到手机电量只剩 ${snap.batteryPct}% 还没充电，困得坐下来了"
            store.logEvent("phone_state", detail)
            recordPhysical(detail)
            jsPerform("low_battery")
            showBubbleText("电量只剩 ${snap.batteryPct}% 啦，我也快撑不住了…", 6400L, proactive = true)
            return
        }

        // Gentle late-night care once per night if user stays on phone > 20 min past 00:00..04:59
        val today = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)
        if (snap.hour in 0..4 && today != lastLateNightWarnDay &&
            SystemClock.uptimeMillis() - screenSessionStartAt > 20 * 60_000L
        ) {
            lastLateNightWarnDay = today
            HerMood.set("sleepy", 5, "已经凌晨了主人还在看手机")
            val line = listOf(
                "都凌晨 ${snap.hour} 点啦，还不睡呀？",
                "这么晚还在熬夜，明天不困吗…",
                "我也困了，早点睡吧~",
            ).random()
            val store = MemoryStore.get(this)
            store.logEvent("phone_state", "深夜 ${snap.hour} 点提醒主人早点睡：「$line」")
            store.addMessage("assistant", line, "", false)
            jsPerform("call")
            showBubbleText(line, 12_000L, proactive = true)
        }
    }

    private fun onChargerPluggedIn() {
        if (!prefs.phoneStateAwareEnabled || !screenOn || appInFront || sensitiveHidden) return
        if (petStage == "hidden") return
        val snap = PhoneState.snapshot(this)
        Haptics.chargePlug(this)
        HerMood.set("excited", 3, "手机刚插上充电线")
        val store = MemoryStore.get(this)
        val detail = "感受到手机插上充电线啦（当前电量 ${snap.batteryPct}%）"
        store.logEvent("phone_state", detail)
        recordPhysical(detail)
        jsPerform("charge_plug")
        val fallback = if (snap.batteryPct <= 25) "插电啦！终于满血复活~" else listOf("插上电啦⚡", "充上电暖洋洋的~", "满血回能！").random()
        showBubbleText(fallback, 4200L)
    }

    /** Silently distills untidied chats into long-term memories & gently fades old unused experiences once a day. */
    private fun maybeAutoTidyAndFade() {
        val store = MemoryStore.get(this)
        val now = System.currentTimeMillis()

        // Gentle daily fading (local SQLite only, zero API cost)
        val lastFade = store.getMeta("last_fade_at", "0").toLongOrNull() ?: 0L
        if (now - lastFade > 24L * 3600_000L) {
            store.fadeOldExperiences(prefs.ownerName)
            store.setMeta("last_fade_at", now.toString())
        }

        if (!prefs.autoTidyEnabled || autoTidyBusy) return
        if (!ApiConnections.hasUsableApi(prefs)) return
        if (store.callsToday() >= (prefs.dailyCallCap - 4).coerceAtLeast(1)) return

        val lastTidy = store.getMeta("last_auto_tidy_at", "0").toLongOrNull() ?: 0L
        if (now - lastTidy < 4L * 3600_000L) return
        val untidied = store.untidiedMessageCount()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val needed = if (hour >= 21 || hour < 2) 4 else 10
        if (untidied < needed) return

        autoTidyBusy = true
        store.setMeta("last_auto_tidy_at", now.toString())
        Brain.tidyRecentChats(this) { _, _, _ ->
            autoTidyBusy = false
        }
    }

    private fun handlePokeReaction(kind: String, detail: String, localLines: List<String>) {
        Haptics.poke(this)
        val fallback = localLines.random()
        when (prefs.pokeAiMode) {
            Prefs.POKE_MODE_LOCAL -> {
                showBubbleText(fallback, 3200L)
            }
            Prefs.POKE_MODE_ALWAYS -> {
                triggerAiReaction(kind, detail, fallback)
            }
            else -> {
                // Default "after_n": first 1..(N-1) pokes respond instantly locally (0ms, 0 API calls);
                // hitting N consecutive pokes within 14s wakes her LLM brain to answer directly!
                val now = SystemClock.uptimeMillis()
                if (now - lastPokeWindowAt > 14_000L) pokeWindowCount = 0
                lastPokeWindowAt = now
                pokeWindowCount++
                val threshold = prefs.pokeAiThreshold
                val reached = (kind == "rapid_poke") || (pokeWindowCount >= threshold)
                if (!reached) {
                    showBubbleText(fallback, 3000L)
                } else {
                    val count = pokeWindowCount.coerceAtLeast(threshold)
                    pokeWindowCount = 0
                    val richDetail = "主人刚刚连续戳/摸了你 ${count} 下（$detail）"
                    triggerAiReaction(kind, richDetail, fallback)
                }
            }
        }
    }

    private fun triggerAiReaction(kind: String, detail: String, fallback: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastReactApiAt < REACT_COOLDOWN_MS) {
            showBubbleText(fallback, 3600L)
            return
        }
        lastReactApiAt = now
        val appInfo = AppTracker.currentApp(this, prefs)
        Brain.reactToInteraction(
            context = this,
            eventKind = kind,
            eventDetail = detail,
            screenState = currentScreenState(),
            appInfo = appInfo,
            fallback = fallback,
        ) { line ->
            if (petStage != "hidden" && petStage != "retreat") {
                showBubbleText(line, 4400L)
            }
        }
    }

    private fun recordPhysical(note: String) {
        lastPhysicalNote = note
        lastPhysicalAt = System.currentTimeMillis()
    }

    private fun consumePhysicalNote(): String {
        val fresh = System.currentTimeMillis() - lastPhysicalAt < 180_000L
        val note = if (fresh) lastPhysicalNote else ""
        lastPhysicalNote = ""
        return note
    }

    fun openQuickReply() {
        lastActivityAt = SystemClock.uptimeMillis()
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        chatOverlay?.dismiss()
        quickReply?.open(seedHerLine = lastSpeechText)
    }

    private fun handleQuickBubbleSend(text: String, onReply: (String) -> Unit) {
        HerMood.touched()
        lastActivityAt = SystemClock.uptimeMillis()
        handleQuietChatIntent(text)?.let { localReply ->
            onReply(localReply)
            return
        }
        if ("泡泡" in text) launchBubbles("")
        val appInfo = AppTracker.currentApp(this, prefs)
        val note = consumePhysicalNote()
        Brain.quickBubbleChat(this, text, appInfo, physicalNote = note) { reply ->
            onReply(reply)
            // A reply with a mood shows it (showBubbleText); a plain one gets her usual little gesture.
            if (SystemClock.uptimeMillis() - moodToShowAt > 5000L || HerMood.current() == HerMood.CALM) jsPerform("say")
            if (quickReply?.isOpen != true) {
                showBubbleText(reply, 6500L, proactive = true)
            } else {
                // Still animate her talking nod while the floating bubble stack displays the reply!
                val express = SystemClock.uptimeMillis() - moodToShowAt < 5000L
                moodToShowAt = 0L
                val talkMs = (reply.length * 160L + 500L).coerceIn(900L, 3200L)
                web?.evaluateJavascript("window.nookling&&window.nookling.talk&&window.nookling.talk($talkMs,$express)", null)
            }
        }
    }

    fun onUserRetreat() {
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        focusLock?.dismiss()
        quickReply?.dismiss()
        petStage = "retreat"
    }

    /** Instant foreground-app package update pushed by ScreenEyeService (<50ms latency, package name only). */
    fun onForegroundAppChanged(pkg: String) {
        if (!screenOn || pkg.isBlank()) return
        if (checkFocusLockForPackage(pkg, null)) return
        if (appInFront || pkg == packageName) return
        if (evaluateForegroundPackage(pkg, null)) return
        onForegroundSeatCheck(pkg)
    }

    // ---- Focus Screen-Lock Supervisor ("专注锁屏 · 管手机防刷") ----

    private fun startFocusLockSession(minutes: Int) {
        val m = minutes.coerceIn(1, 180)
        val endMs = System.currentTimeMillis() + m * 60_000L
        prefs.focusLockDurationMin = m
        prefs.focusLockEndAtMs = endMs
        launcherLingerSince = 0L
        lastFocusScoldAt = 0L
        focusLock?.dismiss()
        SoundFx.equip(this)
        Haptics.gameBonus(this)
        MemoryStore.get(this).logEvent("focus_lock", "开启了 $m 分钟专注锁屏监督，由她看管手机")
        syncFocusLockWatch()
        updateNote()
    }

    private fun cancelFocusLock(manual: Boolean) {
        val wasActive = prefs.focusLockEndAtMs > System.currentTimeMillis()
        prefs.focusLockEndAtMs = 0L
        launcherLingerSince = 0L
        focusLock?.dismiss()
        main.removeCallbacks(focusLockTick)
        if (manual && wasActive) {
            SoundFx.pop(this)
            MemoryStore.get(this).logEvent("focus_lock", "提前解除了专注锁屏")
            if (!appInFront && screenOn && petStage != "hidden") {
                showBubbleText("好吧好吧，先给你解锁啦~ 有急事办完记得回来继续专注哦", 4200L)
            }
        }
        updateNote()
    }

    private fun completeFocusLockSession() {
        val mins = prefs.focusLockDurationMin.coerceIn(1, 180)
        prefs.focusLockEndAtMs = 0L
        launcherLingerSince = 0L
        focusLock?.dismiss()
        main.removeCallbacks(focusLockTick)
        val reward = MemoryStore.get(this).recordFocusCompleted(mins)
        SoundFx.win(this)
        Haptics.gameWin(this)
        if (screenOn && !appInFront) {
            if (petStage == "hidden") enterFloatMode()
            jsPerform("game_cheer")
            showBubbleText("专注 $mins 分钟完成啦！你超自律的，奖励 +$reward⭐ 星光币，现在可以放心刷手机咯 🎉", 8500L, proactive = false)
        } else {
            Toast.makeText(this, "专注 $mins 分钟完成！获得 +$reward⭐ 星光币 🎉", Toast.LENGTH_LONG).show()
        }
        updateNote()
    }

    private fun syncFocusLockWatch() {
        main.removeCallbacks(focusLockTick)
        val endMs = prefs.focusLockEndAtMs
        if (endMs <= 0L) return
        val left = endMs - System.currentTimeMillis()
        if (left <= 0L) {
            completeFocusLockSession()
            return
        }
        // Check every 1.0s while screen is on, or wait smoothly until expiry when screen is off
        val delay = if (screenOn) 1000L else left.coerceAtMost(15_000L)
        main.postDelayed(focusLockTick, delay)
    }

    private fun stepFocusLockWatch() {
        val endMs = prefs.focusLockEndAtMs
        if (endMs <= 0L) return
        if (System.currentTimeMillis() >= endMs) {
            completeFocusLockSession()
            return
        }
        if (!screenOn) {
            focusLock?.dismiss()
            launcherLingerSince = 0L
            return
        }
        if (appInFront) {
            focusLock?.dismiss()
            launcherLingerSince = 0L
            return
        }
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null) {
            checkFocusLockForPackage(appInfo.packageName, appInfo.appName)
        }
    }

    /** Returns true when Focus Lock is active and intercepted [pkg]. */
    private fun checkFocusLockForPackage(pkg: String, knownName: String?): Boolean {
        val endMs = prefs.focusLockEndAtMs
        if (endMs <= 0L) return false
        if (System.currentTimeMillis() >= endMs) {
            completeFocusLockSession()
            return false
        }
        if (!screenOn) return false
        if (appInFront || pkg == packageName || AppTracker.isFocusAllowed(pkg, this, prefs)) {
            launcherLingerSince = 0L
            if (focusLock?.isOpen == true) focusLock?.dismiss()
            return false
        }
        if (AppTracker.isLauncher(pkg)) {
            val nowUp = SystemClock.uptimeMillis()
            if (launcherLingerSince == 0L) launcherLingerSince = nowUp
            if (nowUp - launcherLingerSince < 2800L) return false
            showFocusLockInterceptor("桌面", endMs)
            return true
        }
        launcherLingerSince = 0L
        val label = knownName?.takeIf { it.isNotBlank() } ?: AppTracker.appLabel(this, pkg)
        showFocusLockInterceptor(label, endMs)
        return true
    }

    private fun showFocusLockInterceptor(appLabel: String, endMs: Long) {
        val nowUp = SystemClock.uptimeMillis()
        if (focusLock?.isOpen != true || nowUp - lastFocusScoldAt > 3500L) {
            lastFocusScoldAt = nowUp
            Haptics.notifyKnock(this)
            SoundFx.knock(this)
        }
        focusLock?.show(appLabel, endMs, prefs.focusLockDurationMin)
    }

    /** Lightweight 1.4s fallback watcher ONLY when Accessibility is off, screen is on, and privacy/seats are active. */
    private fun syncPrivacyWatch() {
        main.removeCallbacks(privacyWatchTick)
        val needWatch = (petStage != "hidden" || sensitiveHidden || sensitiveHidingInProgress ||
            SeatStore.hasAny(prefs) || prefs.quietCompanionActive)
        val want = screenOn && !appInFront && needWatch &&
            !ScreenEyeService.running && AppTracker.hasPermission(this)
        if (want) {
            main.postDelayed(privacyWatchTick, 1400L)
        }
    }

    private fun stepPrivacyWatch() {
        if (!screenOn || appInFront) return
        if (ScreenEyeService.running) return
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null) {
            if (!evaluateForegroundPackage(appInfo.packageName, appInfo.appName)) {
                onForegroundSeatCheck(appInfo.packageName)
            }
        }
        syncPrivacyWatch()
    }

    /**
     * Checks whether [pkg] is in the user's "不能看的软件" checklist or built-in privacy list.
     * Returns true while inside a blocked/sensitive app (suppressing normal ticks).
     */
    private fun evaluateForegroundPackage(pkg: String, knownName: String?): Boolean {
        if (pkg.isBlank() || pkg == packageName) return sensitiveHidden || sensitiveHidingInProgress
        val userBlocked = AppTracker.isUserBlocked(pkg, prefs)
        val builtIn = AppTracker.isBuiltInSensitive(pkg)
        if (userBlocked || builtIn) {
            if (!sensitiveHidden && !sensitiveHidingInProgress) {
                val label = knownName?.takeIf { it.isNotBlank() } ?: AppTracker.appLabel(this, pkg)
                triggerShyPrivacyHide(pkg, label, isUserBlocked = userBlocked, isTest = false)
            } else {
                sensitiveLockedPkg = pkg
            }
            return true
        }
        if (sensitiveHidden || sensitiveHidingInProgress) {
            clearSensitivePrivacyShield()
        }
        return false
    }

    private fun triggerShyPrivacyHide(pkg: String, appName: String, isUserBlocked: Boolean, isTest: Boolean) {
        if (!screenOn) return
        if (!isTest && appInFront) return
        val gen = ++sensitiveHideGen
        recentWatchNotes.clear()
        lastWatchFrameHash = null
        bubbles?.dismiss()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        islandSnap?.hide()
        ledgeGuide?.dismissNow()
        ledgeEditor?.close()
        cancelHideAndSeek(restoreFloat = false)
        miniGames?.dismiss(notifyClosed = false)
        snackToss?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        stopFishing(notifyJs = true)
        pendingGameInvite = null

        // If she was already tucked away quietly, silently engage privacy shield without popping out!
        if (!isTest && petStage == "hidden") {
            sensitiveHidingInProgress = false
            sensitiveHidden = true
            restoreAfterSensitive = false
            sensitiveLockedPkg = pkg
            popups?.hideAll()
            clearIslandHangState(notifyJs = false)
            applyWindowVisibility()
            return
        }

        if (isTest && petStage == "hidden") {
            enterFloatMode()
        }

        // Visible on screen -> adorable flustered "哎呀我不能看我不能看！" reaction, then scurry off the nearest edge!
        sensitiveHidingInProgress = true
        sensitiveLockedPkg = pkg
        restoreAfterSensitive = !isTest
        stopBody()
        main.removeCallbacks(autoRetreat)
        if (hangingOnIsland) {
            clearIslandHangState(notifyJs = false)
        }

        val cleanName = appName.takeIf { it.isNotBlank() && it.length <= 12 && !it.contains('.') } ?: ""
        val line = when {
            isUserBlocked && cleanName.isNotBlank() && !isTest -> listOf(
                "哎呀！我不能看我不能看，赶紧藏起来🙈",
                "呀！「$cleanName」不能看！我马上闭眼躲起来🙈",
                "哎呀哎呀不能偷看这个！我先藏起来啦💦",
                "非礼勿视！我什么都没看到，赶紧溜啦🙈",
            ).random()
            isUserBlocked -> listOf(
                "哎呀！我不能看我不能看，赶紧藏起来🙈",
                "哎呀哎呀这个不能看！我马上闭眼躲起来💦",
                "非礼勿视！我什么都没看到，赶紧溜啦🙈",
            ).random()
            else -> listOf(
                "哎呀，涉及密码和隐私我不能看！赶紧藏起来🙈",
                "这个页面不能看不能看，我马上闭眼躲起来🙈",
            ).random()
        }

        val a = area()
        currentEdge = if (petRect().centerX() < a.centerX()) Prefs.EDGE_LEFT else Prefs.EDGE_RIGHT
        Haptics.poke(this)
        SoundFx.shy(this)
        jsPerform("shy_hide")
        showBubbleText(line, 1450L)

        main.postDelayed({
            if (gen != sensitiveHideGen || !sensitiveHidingInProgress) return@postDelayed
            startRetreat()
        }, 1350L)

        main.postDelayed({
            if (gen != sensitiveHideGen || !sensitiveHidingInProgress) return@postDelayed
            finalizeSensitiveHide(isTest)
        }, 2150L)
    }

    private fun finalizeSensitiveHide(isTest: Boolean) {
        sensitiveHidingInProgress = false
        if (isTest) {
            petStage = "hidden"
            applyWindowVisibility()
            // After previewing the shy hide-away, pop back out gently 1.5s later so user sees the full loop!
            val gen = sensitiveHideGen
            main.postDelayed({
                if (gen != sensitiveHideGen || appInFront || !screenOn || sensitiveHidden) return@postDelayed
                enterFloatMode()
                jsPerform("say")
                showBubbleText("好啦，刚才演练完躲起来啦~", 2800L)
            }, 1500L)
            return
        }
        sensitiveHidden = true
        petStage = "hidden"
        popups?.hideAll()
        applyWindowVisibility()
    }

    private fun clearSensitivePrivacyShield() {
        sensitiveHideGen++
        val shouldRestore = restoreAfterSensitive
        sensitiveHidingInProgress = false
        sensitiveHidden = false
        sensitiveLockedPkg = ""
        restoreAfterSensitive = false
        if (shouldRestore && !appInFront && screenOn && prefs.shown && prefs.appearanceMode != Prefs.MODE_HIDDEN) {
            if (shouldUseDepthRunIn()) {
                enterWithDepthRun(greeting = "", proactive = false)
            } else {
                enterFloatMode()
            }
        } else {
            applyWindowVisibility()
        }
    }

    private fun startRetreat(forceDepthRunOut: Boolean = false) {
        stopBody()
        pendingRunInDone = null
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        stopFishing(notifyJs = true)
        focusLock?.dismiss()
        quickReply?.dismiss()
        if (petStage == "hidden") return
        val depthOut = forceDepthRunOut || shouldUseDepthRunOut()
        petStage = "retreat"
        SoundFx.whoosh(this, rising = false)
        dispatchMode(if (depthOut) "run_out" else "retreat", currentEdge)
        main.postDelayed({ if (petStage == "retreat") onRetreatFinished() }, if (depthOut) 1850L else 900L)
    }

    fun onRetreatFinished() {
        if (sensitiveHidingInProgress) {
            finalizeSensitiveHide(isTest = (sensitiveLockedPkg == "com.example.preview"))
            return
        }
        if (previewDepthRunActive) {
            previewDepthRunActive = false
            petStage = "hidden"
            popups?.hideAll()
            applyWindowVisibility()
            main.postDelayed({
                if (!appInFront && screenOn && !sensitiveHidden && petStage == "hidden") {
                    enterWithDepthRun(greeting = "跑回来继续陪你啦~", proactive = false)
                }
            }, 950L)
            return
        }
        petStage = "hidden"
        popups?.hideAll()
        applyWindowVisibility()
        if (!prefs.screenMotionReactEnabled) {
            resetMotionPose()
        }
        syncMotionSensor()
        updateNote()
    }

    fun openChatOverlay() {
        HerMood.touched()
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        quickReply?.dismiss()
        val appInfo = AppTracker.currentApp(this, prefs)
        chatOverlay?.open(appInfo, null, physicalNote = consumePhysicalNote())
    }

    private fun promptAccessibilityPermission(openSettings: Boolean) {
        val msg = if (ScreenEyeService.isEnabledInSettings(this)) {
            "无障碍已开但被荣耀后台断开了：关掉再重开一次，并在「应用启动管理」设为手动管理即可固定"
        } else {
            "请先在系统「无障碍」里开启「小窝 · 眼睛看屏」"
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        if (openSettings) {
            runCatching {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun triggerEyeLook() {
        main.removeCallbacks(autoRetreat)
        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) {
            showBubbleText("这个页面涉及隐私，我不偷看哦~", 4000L)
            Toast.makeText(this, "当前在隐私保护应用内，已自动屏蔽看屏", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ScreenEyeService.running) {
            promptAccessibilityPermission(openSettings = true)
            return
        }

        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        focusLock?.dismiss()
        quickReply?.dismiss()
        if (chatOverlay?.isOpen == true) chatOverlay?.dismiss()
        root?.visibility = View.INVISIBLE

        main.postDelayed({
            ScreenEyeService.captureBase64Jpeg { base64, error ->
                applyWindowVisibility()
                if (error != null || base64 == null) {
                    Toast.makeText(this, error ?: "截屏失败", Toast.LENGTH_LONG).show()
                    showBubbleText(error ?: "没看清屏幕", 4000L)
                    return@captureBase64Jpeg
                }
                chatOverlay?.open(appInfo, autoScreenshotBase64 = base64)
            }
        }, 140L)
    }

    /**
     * Visual-grounding screen interaction: grabs one in-memory screenshot (never saved to disk),
     * asks the vision model for normalized [0..1000] coordinates of a chat input bar / message / post,
     * and smoothly walks her over to sit on it or point at it with a casual comment!
     */
    fun triggerVisualGroundingInteract(manual: Boolean, knownApp: AppUsageInfo? = null) {
        if (appInFront || !screenOn) return
        val appInfo = knownApp ?: AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) {
            if (manual) {
                showBubbleText("这个页面涉及隐私，我不看哦~", 4000L)
                Toast.makeText(this, "当前在隐私保护应用内，已自动屏蔽看屏互动", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (!ScreenEyeService.running) {
            if (manual) promptAccessibilityPermission(openSettings = true)
            return
        }

        if (petStage == "hidden" || hangingOnIsland) {
            clearIslandHangState(notifyJs = false)
            enterFloatMode()
        }
        main.removeCallbacks(autoRetreat)
        main.removeCallbacks(autoLeavePerch)
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        focusLock?.dismiss()
        quickReply?.dismiss()
        if (chatOverlay?.isOpen == true) chatOverlay?.dismiss()
        root?.visibility = View.INVISIBLE

        main.postDelayed({
            ScreenEyeService.captureBase64Jpeg { base64, error ->
                applyWindowVisibility()
                if (error != null || base64 == null) {
                    if (manual) showBubbleText(error ?: "没看清屏幕", 4000L)
                    return@captureBase64Jpeg
                }
                if (manual) showBubbleText("让我瞧瞧屏幕…", 2600L)
                val startPkg = appInfo?.packageName ?: ""
                Brain.lookAndLocate(this, appInfo, base64) { decision ->
                    if (appInFront || !screenOn || sensitiveHidden || petStage == "hidden" || dragging) return@lookAndLocate
                    // Abort if user switched app while the vision call was in flight!
                    val nowApp = AppTracker.currentApp(this, prefs)
                    if (nowApp != null && nowApp.isSensitive) return@lookAndLocate
                    if (startPkg.isNotEmpty() && nowApp != null && nowApp.packageName != startPkg) return@lookAndLocate

                    if (decision.isError) {
                        if (manual) showBubbleText(decision.say, 4200L)
                        return@lookAndLocate
                    }
                    if (decision.action == "stay" || decision.normX == null || decision.normY == null) {
                        if (decision.say.isNotBlank()) showBubbleText(decision.say, 6200L, proactive = true)
                        return@lookAndLocate
                    }
                    val p = params ?: return@lookAndLocate
                    val fb = fullDisplayBounds()
                    val a = area()
                    val px = fb.left + (fb.width() * (decision.normX / 1000f)).roundToInt()
                    val py = fb.top + (fb.height() * (decision.normY / 1000f)).roundToInt()

                    var pointSide = 1
                    val (tx, ty) = when (decision.action) {
                        "sit_on" -> {
                            val x = (px - p.width / 2).coerceIn(a.left, (a.right - p.width).coerceAtLeast(a.left))
                            val y = (py - (p.height * 0.74f).roundToInt()).coerceIn(a.top, (a.bottom - p.height).coerceAtLeast(a.top))
                            x to y
                        }
                        "point_at" -> {
                            val placeLeft = px > a.centerX()
                            pointSide = if (placeLeft) 1 else -1
                            val rawX = if (placeLeft) px - p.width - dp(8) else px + dp(8)
                            val x = rawX.coerceIn(a.left, (a.right - p.width).coerceAtLeast(a.left))
                            val y = (py - (p.height * 0.56f).roundToInt()).coerceIn(a.top, (a.bottom - p.height).coerceAtLeast(a.top))
                            x to y
                        }
                        else -> {
                            val x = (px - p.width / 2).coerceIn(a.left, (a.right - p.width).coerceAtLeast(a.left))
                            val y = (py - (p.height * 0.65f).roundToInt()).coerceIn(a.top, (a.bottom - p.height).coerceAtLeast(a.top))
                            x to y
                        }
                    }
                    startRoamTo(tx, ty, decision.action, pointSide, decision.say, startPkg)
                }
            }
        }, 140L)
    }

    // ---- Active Screen-Watching Companion ("主动陪刷模式") ----

    private fun scheduleNextWatch() {
        main.removeCallbacks(watchTicker)
        if (!prefs.activeWatchEnabled || !screenOn) return
        val baseMs = prefs.activeWatchSeconds * 1000L
        val jitter = Random.nextDouble(0.86, 1.16)
        main.postDelayed(watchTicker, (baseMs * jitter).toLong().coerceAtLeast(15_000L))
    }

    private fun toggleActiveWatchFromUi(): Boolean {
        val next = !prefs.activeWatchEnabled
        prefs.activeWatchEnabled = next
        if (next) {
            if (!ScreenEyeService.running) {
                promptAccessibilityPermission(openSettings = false)
            } else {
                Toast.makeText(this, "已开启主动陪刷（每 ${prefs.activeWatchSeconds} 秒画面变化时悄悄瞄一眼）", Toast.LENGTH_SHORT).show()
            }
            scheduleNextWatch()
        } else {
            main.removeCallbacks(watchTicker)
            Toast.makeText(this, "已暂停主动陪刷（随时可再打开）", Toast.LENGTH_SHORT).show()
        }
        updateNote()
        return next
    }

    private fun onActiveWatchTick() {
        if (!prefs.activeWatchEnabled) return
        runActiveScreenWatch(forceSpeak = false)
    }

    fun runActiveScreenWatch(forceSpeak: Boolean) {
        if (appInFront || !screenOn || sensitiveHidden || watchBusy) return
        if (dragging || falling || slidingRamp != null) return
        if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true || chatOverlay?.isOpen == true || quickReply?.isOpen == true || ledgeEditor?.isOpen == true) return
        if (!forceSpeak) {
            if (typing) return
            if (prefs.quietCompanionActive) return // Silent Companion Mode: pause active screen-watching completely
            if (prefs.appearanceMode == Prefs.MODE_HIDDEN) return
            if (System.currentTimeMillis() < prefs.dndUntilMs) return
            if (!prefs.shown) return
        }

        val appInfo = AppTracker.currentApp(this, prefs)
        if (appInfo != null && appInfo.isSensitive) {
            recentWatchNotes.clear()
            lastWatchFrameHash = null
            if (forceSpeak) Toast.makeText(this, "当前在隐私保护应用内，已自动屏蔽看屏", Toast.LENGTH_SHORT).show()
            return
        }
        if (!forceSpeak && appInfo != null && AppTracker.isNoReadApp(appInfo.packageName, prefs)) {
            return
        }
        if (!ScreenEyeService.running) {
            if (forceSpeak) promptAccessibilityPermission(openSettings = true)
            return
        }
        val visConn = ApiConnections.activeVision(prefs)
        if (visConn == null || !visConn.supportsVision) {
            if (forceSpeak) Toast.makeText(this, "当前未配置支持识图的模型（去设置里选 Gemini 或 OpenAI）", Toast.LENGTH_LONG).show()
            return
        }
        if (MemoryStore.get(this).callsToday() >= prefs.dailyCallCap) {
            if (forceSpeak) Toast.makeText(this, "今日调用次数上限已用完，可在设置里调高预算", Toast.LENGTH_SHORT).show()
            return
        }

        if (forceSpeak && petStage == "hidden") enterFloatMode()
        watchBusy = true

        // Keep pet visible during background watch -> ZERO visual flicker on screen!
        ScreenEyeService.captureWithHash(
            skipIfSimilarToHash = if (forceSpeak) null else lastWatchFrameHash,
            watchMode = true,
        ) { base64, dHash, error ->
            if (error == ScreenEyeService.ERR_UNCHANGED) {
                watchBusy = false
                return@captureWithHash
            }
            if (error != null || base64 == null) {
                watchBusy = false
                if (forceSpeak) showBubbleText(error ?: "没看清屏幕", 3600L)
                return@captureWithHash
            }
            lastWatchFrameHash = dHash

            // Keep volatile in-memory notes from the last 8 minutes (max 4 entries, NEVER saved to disk!)
            val nowMs = System.currentTimeMillis()
            while (recentWatchNotes.isNotEmpty() && nowMs - recentWatchNotes.first().first > 8 * 60_000L) {
                recentWatchNotes.removeFirst()
            }
            val formattedNotes = recentWatchNotes.map { (ts, note) ->
                val sec = ((nowMs - ts) / 1000L).coerceAtLeast(0L)
                val ago = if (sec < 50L) "刚刚" else "${sec / 60L}分钟前"
                "[$ago] $note"
            }

            val speakCooldownMs = when (prefs.activeWatchChattiness) {
                "lively" -> 25_000L
                "quiet" -> 75_000L
                else -> 45_000L
            }
            val canSpeakNow = forceSpeak || (SystemClock.uptimeMillis() - lastWatchSpokeAt >= speakCooldownMs)

            val startPkg = appInfo?.packageName ?: ""
            Brain.activeScreenWatch(
                context = this,
                appInfo = appInfo,
                screenshotBase64 = base64,
                recentScreenNotes = formattedNotes,
                forceSpeak = forceSpeak,
                canSpeakNow = canSpeakNow,
            ) { decision ->
                watchBusy = false
                if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress || dragging) return@activeScreenWatch
                if (!forceSpeak && (typing || prefs.quietCompanionActive || System.currentTimeMillis() < prefs.dndUntilMs || prefs.appearanceMode == Prefs.MODE_HIDDEN)) {
                    return@activeScreenWatch
                }
                val curApp = AppTracker.currentApp(this, prefs)
                if (curApp != null && curApp.isSensitive) return@activeScreenWatch
                if (startPkg.isNotEmpty() && curApp != null && curApp.packageName != startPkg && !forceSpeak) {
                    return@activeScreenWatch
                }

                if (decision.seen.isNotBlank()) {
                    val label = appInfo?.appName?.takeIf { it.isNotBlank() && !AppTracker.isLauncher(appInfo.packageName) }
                    val entry = if (label != null) "$label：${decision.seen}" else decision.seen
                    recentWatchNotes.addLast(System.currentTimeMillis() to entry)
                    while (recentWatchNotes.size > 4) recentWatchNotes.removeFirst()
                }

                if (decision.isError || decision.react == "quiet") return@activeScreenWatch

                val say = decision.say
                val isTalkReact = decision.react in setOf("comment", "laugh", "surprised", "knock_chat")
                if (isTalkReact && say.isNotBlank()) {
                    lastWatchSpokeAt = SystemClock.uptimeMillis()
                    MemoryStore.get(this).addMessage("assistant", say, appInfo?.appName ?: "", true)
                    if (petStage == "hidden") {
                        showPeekWithLine(say, alsoBubbles = false, proactive = true)
                        return@activeScreenWatch
                    }
                    when (decision.react) {
                        "laugh" -> {
                            HerMood.set("happy", 3, "陪主人刷屏时被逗笑了")
                            jsPerform("watch_laugh")
                            showBubbleText(say, 11_500L, proactive = true)
                        }
                        "surprised" -> {
                            HerMood.set("surprised", 2, "看到屏幕上的内容吓了一跳")
                            jsPerform("watch_surprised")
                            showBubbleText(say, 11_500L, proactive = true)
                        }
                        "knock_chat" -> {
                            jsPerform("call") // knock_screen + 3 synchronized glass-tap haptics!
                            showBubbleText(say, 15_000L, proactive = true)
                        }
                        else -> {
                            jsPerform("say")
                            showBubbleText(say, 11_000L, proactive = true)
                        }
                    }
                } else if (decision.react == "blow_bubbles" && petStage != "hidden") {
                    launchBubbles(say)
                } else if (decision.react == "hop_play" && petStage == "float") {
                    if (!tryHopToAnotherLedge(force = false)) onStrollWish()
                    if (say.isNotBlank()) showBubbleText(say, 4200L)
                }
            }
        }
    }

    fun triggerBackgroundClean() {
        if (cleaningBusy || !screenOn || appInFront || sensitiveHidden) return
        cleaningBusy = true
        lastActivityAt = SystemClock.uptimeMillis()
        popups?.hideAll()
        bubbles?.dismiss()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        if (hangingOnIsland) clearIslandHangState(notifyJs = true)
        if (petStage == "hidden") enterFloatMode()
        if (petStage == "peek" || petStage == "climbed") {
            petStage = "float"
            web?.evaluateJavascript("window.nookling&&window.nookling.setStandingMode&&window.nookling.setStandingMode()", null)
        }
        stopWalk(tellPage = false)

        Haptics.gameTap(this)
        SoundFx.whoosh(this, rising = true)
        web?.evaluateJavascript("window.nookling&&window.nookling.cleanSweep&&window.nookling.cleanSweep(2350)", null)

        var latestReport: BackgroundCleaner.CleanReport? = null
        var sweepFinished = false

        fun deliverFinish() {
            val rep = latestReport ?: return
            if (!sweepFinished) return
            cleaningBusy = false
            if (!screenOn || appInFront || sensitiveHidden) return
            web?.evaluateJavascript("window.nookling&&window.nookling.cleanFinish&&window.nookling.cleanFinish()", null)
            Haptics.gameWin(this)
            SoundFx.win(this)
            HerMood.set("happy", 3, "帮主人打扫完手机后台啦")
            MemoryStore.get(this).logEvent("clean_bg", "挥着魔法扫把帮主人清理了 ${rep.sweptCount} 个后台进程，自己稳稳留着")

            val musicNote = if (rep.keptMusic) "，听歌软件我也帮你留着没关 ♪" else ""
            val line = when {
                rep.freedMb >= 20 ->
                    "呼呼，扫干净啦！帮你整理了 ${rep.sweptCount} 个后台、腾出约 ${rep.freedMb} MB 内存（当前可用 ${rep.availGbText()} GB），我自己稳稳留着没扫掉哦 🧹✨$musicNote"
                rep.usedPctAfter < rep.usedPctBefore ->
                    "扫完啦！内存占用从 ${rep.usedPctBefore}% 降到 ${rep.usedPctAfter}%（可用 ${rep.availGbText()} GB），我自己乖乖留着呢 🧹✨$musicNote"
                else ->
                    "扫完啦！整理了 ${rep.sweptCount} 个后台并给手机瘦了身，当前可用内存 ${rep.availGbText()} GB，我自己稳稳留着没被清掉哦 🧹✨$musicNote"
            }
            showBubbleText(line, 6800L, proactive = false)
        }

        BackgroundCleaner.runClean(
            context = this,
            prefs = prefs,
            onVisualsReady = { visuals, pctBefore ->
                if (!cleaningBusy || !screenOn || appInFront || sensitiveHidden) return@runClean
                boostClean?.launch(
                    petRect = petRect(),
                    safeArea = area(),
                    visuals = visuals,
                    usedPctBefore = pctBefore,
                    onSweepDone = {
                        sweepFinished = true
                        deliverFinish()
                    },
                )
            },
            onDone = { report ->
                latestReport = report
                val badge = when {
                    report.freedMb >= 20 -> "✨ 释放 ${report.freedMb} MB · 可用 ${report.availGbText()} GB"
                    report.usedPctAfter < report.usedPctBefore -> "✨ 内存 ${report.usedPctBefore}% → ${report.usedPctAfter}% · 清理完成"
                    else -> "✨ 已整理 ${report.sweptCount} 个后台 · 可用 ${report.availGbText()} GB"
                }
                boostClean?.updateResultBadge(badge)
                if (sweepFinished) deliverFinish()
            },
        )

        // Safety timeout guard in case overlay couldn't attach
        main.postDelayed({
            if (cleaningBusy) {
                sweepFinished = true
                if (latestReport != null) deliverFinish()
                else {
                    cleaningBusy = false
                    web?.evaluateJavascript("window.nookling&&window.nookling.cleanFinish&&window.nookling.cleanFinish()", null)
                }
            }
        }, 4200L)
    }

    fun openHome() {
        popups?.hideAll()
        bubbles?.dismiss()
        boostClean?.dismiss()
        cleaningBusy = false
        quietOverlay?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        focusLock?.dismiss()
        cancelHideAndSeek(restoreFloat = false)
        miniGames?.dismiss(notifyClosed = false)
        snackToss?.dismiss(notifyClosed = false)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        pendingGameInvite = null
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        open(RoomActivity::class.java)
    }

    // ---- Floating Mini-Games, Snack-Toss Physics, Full-Screen Hide-and-Seek & Proactive Corner Invitations ----

    fun openMiniGameHub() {
        if (appInFront || !screenOn || sensitiveHidden) return
        cancelHideAndSeek(restoreFloat = false)
        snackToss?.dismiss(notifyClosed = false)
        pendingGameInvite = null
        popups?.hideAll()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        if (petStage == "hidden") enterFloatMode()
        lastActivityAt = SystemClock.uptimeMillis()
        miniGames?.openHub(petRect(), area())
    }

    fun openSnackToss() {
        if (appInFront || !screenOn || sensitiveHidden) return
        cancelHideAndSeek(restoreFloat = false)
        miniGames?.dismiss(notifyClosed = false)
        pendingGameInvite = null
        popups?.hideAll()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        if (petStage == "hidden" || hangingOnIsland) {
            clearIslandHangState(notifyJs = false)
            enterFloatMode()
        }
        refreshActiveLedges()
        lastActivityAt = SystemClock.uptimeMillis()
        snackToss?.open()
        jsPerform("game_cheer")
        showBubbleText("抛零食给我吧！划屏随便丢，我跑过去接✨", 3000L)
    }

    private fun launchSnackParabolicJump(targetFeetX: Float, targetFeetY: Float, dropDown: Boolean = false) {
        val p = params ?: return
        val a = area()
        val startFeetX = p.x + p.width * 0.5f
        val startFeetY = p.y + p.height * FOOT_Y_FRAC
        val clampedTargetX = targetFeetX.coerceIn(a.left + p.width * 0.5f, (a.right - p.width * 0.5f).coerceAtLeast(a.left + p.width * 0.5f))
        val dir = if (clampedTargetX >= startFeetX) 1 else -1

        stopWalk(tellPage = false)
        popups?.hideActions()
        if (dropDown) {
            passThroughUntilY = startFeetY + dp(28)
            val vx0 = ((clampedTargetX - startFeetX) * 1.45f).coerceIn(-dp(360).toFloat(), dp(360).toFloat())
            val vy0 = -dp(165).toFloat()
            web?.evaluateJavascript("window.nookling&&window.nookling.jumpStart&&window.nookling.jumpStart($dir)", null)
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
            startFall(vx0, vy0)
            return
        }

        val g = a.height().toFloat() * 2.6f
        val minApex = a.top + p.height * FOOT_Y_FRAC + dp(4)
        val topOfPair = minOf(startFeetY, targetFeetY)
        val desiredApex = topOfPair - dp(72)
        val apexY = desiredApex.coerceIn(minApex, (topOfPair - dp(20)).coerceAtLeast(minApex))
        val rise = (startFeetY - apexY).coerceAtLeast(dp(24).toFloat())
        val drop = (targetFeetY - apexY).coerceAtLeast(dp(18).toFloat())
        val tUp = sqrt(2f * rise / g)
        val tDown = sqrt(2f * drop / g)
        val totalT = (tUp + tDown).coerceIn(0.28f, 1.35f)
        val vy0 = -sqrt(2f * g * rise)
        val vx0 = ((clampedTargetX - startFeetX) / totalT).coerceIn(-a.width() * 1.45f, a.width() * 1.45f)

        passThroughUntilY = -1f
        web?.evaluateJavascript("window.nookling&&window.nookling.jumpStart&&window.nookling.jumpStart($dir)", null)
        web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
        startFall(vx0, vy0)
    }

    private fun chaseFlyingSnack(snackX: Float, snackY: Float, snackVx: Float, snackVy: Float) {
        val p = params ?: return
        if (appInFront || !screenOn || sensitiveHidden || dragging || slidingRamp != null || falling || hangingOnIsland) return
        if (petStage == "hidden") enterFloatMode()
        val a = area()
        val petCx = p.x + p.width * 0.5f
        val petFeetY = p.y + p.height * FOOT_Y_FRAC
        val snackSettled = abs(snackVx) < dp(130) && abs(snackVy) < dp(130)
        val predictedX = (snackX + snackVx * 0.22f).coerceIn(
            a.left + p.width * 0.5f,
            (a.right - p.width * 0.5f).coerceAtLeast(a.left + p.width * 0.5f),
        )
        val targetX = if (snackSettled) {
            snackX.coerceIn(a.left + p.width * 0.5f, (a.right - p.width * 0.5f).coerceAtLeast(a.left + p.width * 0.5f))
        } else predictedX

        // Check if the snack is resting on / hovering right above a flat invisible ledge!
        val snackLedge = activeLedges.firstOrNull {
            !it.isSlide &&
                it.containsX(targetX, a, padPx = dp(24).toFloat()) &&
                abs(it.surfaceYAt(targetX, a) - (snackY + dp(18))) <= dp(36)
        }
        val floorFeetY = floorY(p) + p.height * FOOT_Y_FRAC
        val targetFeetY = snackLedge?.surfaceYAt(targetX, a) ?: (snackY + dp(18)).coerceAtMost(floorFeetY)

        val curLedge = standingLedge
        val minX = if (curLedge != null && !curLedge.isSlide) {
            (curLedge.px1(a) - p.width * 0.42f).coerceAtLeast(a.left.toFloat())
        } else a.left.toFloat()
        val maxX = if (curLedge != null && !curLedge.isSlide) {
            (curLedge.px2(a) - p.width * 0.58f).coerceAtMost((a.right - p.width).toFloat()).coerceAtLeast(minX)
        } else (a.right - p.width).toFloat().coerceAtLeast(minX)

        val now = SystemClock.uptimeMillis()
        val sameLedge = curLedge != null && snackLedge != null && curLedge.id == snackLedge.id

        // 1) Snack is resting on (or perched near) a HIGHER platform -> vault straight up onto that platform!
        if (!sameLedge && targetFeetY < petFeetY - dp(54) && now - lastSnackLeapAt > 820L) {
            val horizGap = abs(targetX - petCx)
            val canWalkCloserFirst = horizGap > a.width() * 0.58f &&
                ((targetX > petCx && p.x < maxX - dp(24)) || (targetX < petCx && p.x > minX + dp(24)))
            if (snackLedge != null || snackSettled || horizGap < dp(150)) {
                if (!canWalkCloserFirst) {
                    lastSnackLeapAt = now
                    launchSnackParabolicJump(targetX, targetFeetY, dropDown = false)
                    return
                }
            }
        }

        // 2) She is perched on an upper ledge while the snack is BELOW her -> hop down off the ledge toward it!
        if (curLedge != null && !sameLedge && targetFeetY > petFeetY + dp(56) && now - lastSnackLeapAt > 750L) {
            lastSnackLeapAt = now
            launchSnackParabolicJump(targetX, targetFeetY, dropDown = true)
            return
        }

        // 3) She is on a ledge, and the snack is off past the left/right edge of her current ledge -> jump across!
        if (curLedge != null && !sameLedge && (targetX < curLedge.px1(a) - dp(18) || targetX > curLedge.px2(a) + dp(18))) {
            val nearEdge = (targetX < petCx && p.x <= minX + dp(34)) || (targetX > petCx && p.x >= maxX - dp(34))
            if (nearEdge && now - lastSnackLeapAt > 780L) {
                lastSnackLeapAt = now
                launchSnackParabolicJump(targetX, targetFeetY, dropDown = false)
                return
            }
        }

        // 4) Snack is arcing fast right above her head -> athletic mid-air snatch leap!
        val snackAbove = !snackSettled && snackY < p.y + p.height * 0.36f && snackY > p.y - dp(230)
        if (snackAbove && abs(snackX - petCx) < dp(115) && now - lastSnackLeapAt > 650L) {
            lastSnackLeapAt = now
            stopWalk(tellPage = false)
            val dir = if (snackX >= petCx) 1 else -1
            val vx = ((snackX - petCx) * 2.1f).coerceIn(-dp(340).toFloat(), dp(340).toFloat())
            val vy = -dp(Random.nextInt(440, 580)).toFloat()
            web?.evaluateJavascript("window.nookling&&window.nookling.jumpStart&&window.nookling.jumpStart($dir)", null)
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
            startFall(vx, vy)
            return
        }

        // 5) Same surface: sprint briskly toward the snack!
        val targetWinX = (targetX - p.width * 0.5f).coerceIn(minX, maxX)
        if (abs(targetWinX - p.x) < dp(10)) return
        walkMinX = minX
        walkMaxX = maxX
        walkTargetX = targetWinX
        walkDir = if (targetWinX >= p.x) 1 else -1
        walkSpeed = (p.height * 2.25f).coerceAtLeast(dp(240).toFloat())
        walkDelay = 0f
        bodyX = p.x.toFloat()
        bodyY = p.y.toFloat()
        walking = true
        web?.evaluateJavascript("window.nookling&&window.nookling.walk&&window.nookling.walk($walkDir)", null)
        queueFrame()
    }

    private fun onSnackCaughtByPet(snackName: String, sessionCount: Int) {
        stopWalk(tellPage = true)
        val coins = MemoryStore.get(this).recordSnackCaught(snackName)
        HerMood.set("happy", 3, "追着接住了主人抛来的$snackName")
        jsPerform("snack_catch")
        val msg = if (coins > 0) {
            "连吃 $sessionCount 颗啦！好香 +$coins⭐"
        } else {
            listOf("接住${snackName}啦！好吃✨", "啊呜！再来一颗再来一颗~", "超准！稳稳接住😆").random()
        }
        showBubbleText(msg, 2200L)
    }

    private fun onSnackMissedByPet() {
        stopWalk(tellPage = true)
        jsPerform("snack_miss")
        showBubbleText(listOf("诶跑掉啦！丢近一点嘛~", "飞太快没抓住！再来一颗").random(), 2000L)
    }

    fun openMiniGame(gameId: String) {
        if (appInFront || !screenOn || sensitiveHidden) return
        pendingGameInvite = null
        gameInvitePeeking = false
        popups?.hideAll()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        snackToss?.dismiss(notifyClosed = false)
        lastActivityAt = SystemClock.uptimeMillis()
        when (gameId) {
            MiniGameOverlay.GAME_HIDE -> startHideAndSeek()
            MiniGameOverlay.GAME_TOSS -> openSnackToss()
            MiniGameOverlay.GAME_LOOK -> {
                if (petStage == "hidden") enterFloatMode()
                miniGames?.openLookWay(petRect(), area())
            }
            MiniGameOverlay.GAME_GUESS -> {
                if (petStage == "hidden") enterFloatMode()
                miniGames?.openGuessWord(petRect(), area())
            }
            MiniGameOverlay.GAME_CHOICE -> {
                if (petStage == "hidden") enterFloatMode()
                miniGames?.openChoiceQuiz(petRect(), area())
            }
            else -> {
                if (petStage == "hidden") enterFloatMode()
                miniGames?.openTicTacToe(petRect(), area())
            }
        }
    }

    private fun triggerProactiveGameInvite() {
        if (prefs.quietCompanionActive) return
        if (appInFront || !screenOn || sensitiveHidden || hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true) return
        lastGameInviteAt = SystemClock.uptimeMillis()
        val candidates = listOf(
            MiniGameOverlay.GAME_LOOK,
            MiniGameOverlay.GAME_TOSS,
            MiniGameOverlay.GAME_GUESS,
            MiniGameOverlay.GAME_CHOICE,
            MiniGameOverlay.GAME_HIDE,
            MiniGameOverlay.GAME_TTT,
        )
        val gameId = RapportStore.pickWeightedGame(MemoryStore.get(this), candidates)
        val (line, cta) = when (gameId) {
            MiniGameOverlay.GAME_HIDE -> listOf(
                "好无聊呀，跟我玩一局躲猫猫嘛？我超会藏的！",
                "刷一会儿啦，要不要来找找我藏哪儿？",
            ).random() to "🫣 开始找她"
            MiniGameOverlay.GAME_LOOK -> listOf(
                "来比一局「看看这边」嘛？看我躲不躲得开！",
                "石头剪刀布！敢不敢跟我玩看看这边~",
            ).random() to "👉 来比划"
            MiniGameOverlay.GAME_TOSS -> listOf(
                "有点嘴馋啦，抛两颗小鱼干给我接嘛~",
                "歇一下手，丢颗星星糖看我蹦起来接！",
            ).random() to "🐟 抛给她接"
            MiniGameOverlay.GAME_GUESS -> listOf(
                "我心里偷偷想好了一个词，敢不敢来猜猜看？",
                "来玩一局「你问我猜」吧，看谁更机灵~",
            ).random() to "🤔 来猜词"
            MiniGameOverlay.GAME_CHOICE -> listOf(
                "我出 3 道二选一，赌我能全猜中你会选哪个！",
                "测测咱俩默契度嘛？只要 30 秒~",
            ).random() to "🎭 测默契"
            else -> listOf(
                "刷帖子有点累了吧，来一局井字棋？",
                "无聊啦，跟我下一局井字棋嘛~",
            ).random() to "⭕ 接招"
        }

        pendingGameInvite = gameId
        val wasHidden = (petStage == "hidden")
        gameInvitePeeking = wasHidden
        if (wasHidden) {
            stopBody()
            val edges = prefs.enabledEdges()
            val canIsland = prefs.dynamicIslandEnabled && prefs.islandPeekEnabled && currentIslandSpec() != null
            currentEdge = if (canIsland && Random.nextFloat() < 0.25f) Prefs.EDGE_ISLAND else edges.random()
            petStage = "peek"
            popups?.hideAll()
            params?.let {
                positionForEdge(it, currentEdge)
                updateLayout()
            }
            applyWindowVisibility()
            updateNote()
            dispatchMode("peek", currentEdge)
            main.removeCallbacks(autoRetreat)
        } else {
            jsPerform("call")
            Haptics.knockTap(this)
        }

        popups?.showSpeech(
            text = line,
            durationMs = 11_000L,
            petRect = petRect(),
            safeArea = area(),
            proactive = true,
            ctaLabel = cta,
            onCtaClick = {
                val target = pendingGameInvite ?: gameId
                acceptPendingGameInvite(target)
            },
            onTimeout = {
                val stillPending = pendingGameInvite != null
                val ignoredId = pendingGameInvite
                pendingGameInvite = null
                if (stillPending && ignoredId != null) {
                    // Multi-decision frequency: 1 ignored invite NEVER reduces frequency; only repeated ignores (>=3) gently scale down!
                    RapportStore.recordGameInviteOutcome(MemoryStore.get(this), ignoredId, "ignored")
                }
                if (stillPending && gameInvitePeeking && petStage == "peek" && !hideSeekActive && miniGames?.isOpen != true) {
                    gameInvitePeeking = false
                    startRetreat()
                } else {
                    gameInvitePeeking = false
                }
            },
        )
        MemoryStore.get(this).logEvent("self_action", "在屏幕角落探头邀请主人玩小游戏：「$line」")
    }

    private fun acceptPendingGameInvite(gameId: String) {
        pendingGameInvite = null
        RapportStore.recordGameInviteOutcome(MemoryStore.get(this), gameId, "accepted")
        val wasPeeking = gameInvitePeeking || petStage == "peek"
        gameInvitePeeking = false
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        if (gameId == MiniGameOverlay.GAME_HIDE) {
            if (wasPeeking) enterFloatMode()
            startHideAndSeek()
        } else {
            if (wasPeeking || petStage == "hidden") enterFloatMode()
            openMiniGame(gameId)
        }
    }

    fun startHideAndSeek() {
        if (appInFront || !screenOn || sensitiveHidden) return
        cancelHideAndSeek(restoreFloat = false)
        pendingGameInvite = null
        popups?.hideAll()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        stopBody()
        main.removeCallbacks(autoRetreat)

        hideSeekActive = true
        hideSeekHiding = false
        hideSeekDesktopMode = false
        hideSeekWaitingHome = false
        hideSeekStartFp = ""
        hideSeekVisitedFps.clear()
        hideSeekTargetNewPages = 1
        hideSeekTargetFp = null
        hideSeekTargetSpot = null
        hideSeekTargetIconRect = null
        hideSeekTargetIconMode = "icon_top"
        hideSeekFolderAnchorFrac = 0.5f
        hideSeekIconLabel = ""
        hideSeekPageOffset = 0
        hideSeekTargetPageOffset = null
        hideSeekVisibleOnPage = false
        hideSeekCapturing = false
        val gen = ++hideSeekGen
        lastActivityAt = SystemClock.uptimeMillis()

        if (petStage == "hidden" || hangingOnIsland) {
            clearIslandHangState(notifyJs = false)
            enterFloatMode()
        }
        jsPerform("game_cheer")

        val canDesktop = ScreenEyeService.running && Build.VERSION.SDK_INT >= 30
        if (canDesktop) {
            hideSeekDesktopMode = true
            hideSeekDurationMs = 30_000L
            ScreenEyeService.hideSeekMonitor = true
            val snap = ScreenEyeService.inspectLauncherPageNow()
            if (snap.isLauncher) {
                hideSeekWaitingHome = false
                hideSeekStartFp = snap.fingerprint
                if (snap.fingerprint.isNotEmpty()) hideSeekVisitedFps.add(snap.fingerprint)
                hideSeekTargetNewPages = if (Random.nextFloat() < 0.62f) 1 else 2
                showBubbleText("躲猫猫开始！3…2…1…我翻页藏进某个 App 后面啦，快翻桌面找我！", 1550L)
            } else {
                hideSeekWaitingHome = true
                hideSeekTargetNewPages = 1
                showBubbleText("躲猫猫开始！我溜回桌面藏在 App 后面啦，快回桌面翻页找我~", 1700L)
            }

            main.postDelayed({
                if (gen != hideSeekGen || !hideSeekActive || appInFront || !screenOn || sensitiveHidden) return@postDelayed
                popups?.hideAll()
                iconCover?.hide()
                // Vanish completely from the starting page so the owner flips desktop pages to find her!
                petStage = "hidden"
                applyWindowVisibility()
                updateNote()

                hideSeekHiding = true
                hideSeekVisibleOnPage = false
                hideSeekStartAt = SystemClock.uptimeMillis()
                hideSeekSamePageFallbackAt = hideSeekStartAt + 9_500L
                miniGames?.showHideSeekHud(
                    secondsLeft = (hideSeekDurationMs / 1000L).toInt(),
                    safe = area(),
                    desktopMode = true,
                    needGoHome = hideSeekWaitingHome,
                    onGoHome = { jumpToHomeScreen() },
                )
                main.removeCallbacks(hideSeekTicker)
                main.postDelayed(hideSeekTicker, 1000L)
            }, 1600L)
            return
        }

        // Classic Screen-Edge / Dynamic Island fallback when Accessibility (ScreenEyeService) isn't enabled
        hideSeekDurationMs = 15_000L
        showBubbleText("躲猫猫开始！3…2…1…不许偷看哦！", 1550L)
        main.postDelayed({
            if (gen != hideSeekGen || !hideSeekActive || appInFront || !screenOn || sensitiveHidden) return@postDelayed
            enterClassicHideSeekEdge()
        }, 1650L)
    }

    private fun jumpToHomeScreen() {
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(home)
        }
    }

    private fun enterClassicHideSeekEdge() {
        popups?.hideAll()
        iconCover?.hide()
        hideSeekDesktopMode = false
        ScreenEyeService.hideSeekMonitor = false
        val edgePool = mutableListOf(Prefs.EDGE_LEFT, Prefs.EDGE_RIGHT, Prefs.EDGE_TOP, Prefs.EDGE_BOTTOM)
        if (prefs.dynamicIslandEnabled && prefs.islandPeekEnabled && currentIslandSpec() != null) {
            edgePool.add(Prefs.EDGE_ISLAND)
            edgePool.add(Prefs.EDGE_ISLAND)
        }
        val edge = edgePool.random()
        hideSeekEdge = edge
        currentEdge = edge
        petStage = "peek"
        params?.let {
            positionForHideSeekEdge(it, edge)
            updateLayout()
        }
        applyWindowVisibility()
        updateNote()
        dispatchMode("hide_seek", edge)

        if (!hideSeekHiding) {
            hideSeekHiding = true
            hideSeekStartAt = SystemClock.uptimeMillis()
            miniGames?.showHideSeekHud((hideSeekDurationMs / 1000L).toInt(), area(), desktopMode = false)
            main.removeCallbacks(hideSeekTicker)
            main.postDelayed(hideSeekTicker, 1000L)
        }
    }

    /** Called immediately by ScreenEyeService when a horizontal Home Launcher swipe starts during Hide-and-Seek. */
    fun onHideSeekLauncherSwipe(dir: Int) {
        if (!hideSeekActive || !hideSeekHiding || !hideSeekDesktopMode) return
        // Instantly clear icon cover & pet so ZERO ghost cutout lingers while pages slide!
        iconCover?.hide()
        if (hideSeekVisibleOnPage || petStage != "hidden") {
            hideSeekVisibleOnPage = false
            petStage = "hidden"
            applyWindowVisibility()
        }
        hideSeekPageOffset += dir
    }

    /** Called by ScreenEyeService ~320ms after a Home Launcher page flip or foreground switch settles. */
    fun onHideSeekPageSettled(snap: ScreenEyeService.LauncherPageSnapshot) {
        if (!hideSeekActive || !hideSeekHiding || !hideSeekDesktopMode) return
        if (appInFront || !screenOn || sensitiveHidden) return

        val elapsedMs = SystemClock.uptimeMillis() - hideSeekStartAt
        val remSec = ((hideSeekDurationMs - elapsedMs + 999L) / 1000L).toInt().coerceAtLeast(0)

        if (!snap.isLauncher) {
            // User opened an app: hide her & cover cleanly until they return to the Home Screen
            iconCover?.hide()
            if (hideSeekVisibleOnPage || petStage != "hidden") {
                hideSeekVisibleOnPage = false
                petStage = "hidden"
                applyWindowVisibility()
            }
            miniGames?.updateHideSeekHud(remSec, desktopMode = true, needGoHome = true)
            return
        }

        if (hideSeekWaitingHome) {
            hideSeekWaitingHome = false
            hideSeekStartFp = snap.fingerprint
            if (snap.fingerprint.isNotEmpty()) hideSeekVisitedFps.add(snap.fingerprint)
            hideSeekPageOffset = 0
            hideSeekSamePageFallbackAt = SystemClock.uptimeMillis() + 8_500L
            miniGames?.updateHideSeekHud(remSec, desktopMode = true, needGoHome = false)
            // If user returned to Home from another app, let them flip 1 page (or reveal after fallback)
            return
        }
        miniGames?.updateHideSeekHud(remSec, desktopMode = true, needGoHome = false)

        // Path A: Launcher exposed real desktop icons & deterministic page fingerprint!
        if (snap.fingerprint.isNotEmpty() && snap.icons.isNotEmpty()) {
            val lockedFp = hideSeekTargetFp
            if (lockedFp != null) {
                if (isSameLauncherPage(snap.fingerprint, lockedFp)) {
                    if (!hideSeekVisibleOnPage) {
                        val spot = hideSeekTargetSpot ?: pickBestDesktopIcon(snap.icons)
                        hideSeekTargetSpot = spot
                        materializeBehindIcon(spot, hideSeekGen)
                    }
                } else {
                    // User swiped away from her hiding page without spotting her!
                    iconCover?.hide()
                    if (hideSeekVisibleOnPage || petStage != "hidden") {
                        hideSeekVisibleOnPage = false
                        petStage = "hidden"
                        applyWindowVisibility()
                    }
                }
                return
            }

            // Not locked yet: track distinct pages visited away from the starting page
            if (!isSameLauncherPage(snap.fingerprint, hideSeekStartFp)) {
                if (hideSeekVisitedFps.none { isSameLauncherPage(it, snap.fingerprint) }) {
                    hideSeekVisitedFps.add(snap.fingerprint)
                }
                val distinctOther = hideSeekVisitedFps.count { !isSameLauncherPage(it, hideSeekStartFp) }
                if (distinctOther >= hideSeekTargetNewPages) {
                    hideSeekTargetFp = snap.fingerprint
                    val spot = pickBestDesktopIcon(snap.icons)
                    hideSeekTargetSpot = spot
                    materializeBehindIcon(spot, hideSeekGen)
                }
            } else if (hideSeekVisitedFps.size >= 2 && hideSeekTargetNewPages > 1) {
                // Smart 2-page phone adaptation: user flipped to the only other page and came back -> unlock 1-page!
                hideSeekTargetNewPages = 1
            }
            return
        }

        // Path B: Fallback when custom launcher hides icon accessibility nodes (tracks relative swipe count + CV crop)
        val lockedOff = hideSeekTargetPageOffset
        if (lockedOff != null) {
            if (hideSeekPageOffset == lockedOff) {
                if (!hideSeekVisibleOnPage) materializeBehindIcon(null, hideSeekGen)
            } else {
                iconCover?.hide()
                if (hideSeekVisibleOnPage || petStage != "hidden") {
                    hideSeekVisibleOnPage = false
                    petStage = "hidden"
                    applyWindowVisibility()
                }
            }
        } else if (hideSeekPageOffset != 0 && abs(hideSeekPageOffset) >= hideSeekTargetNewPages) {
            hideSeekTargetPageOffset = hideSeekPageOffset
            materializeBehindIcon(null, hideSeekGen)
        }
    }

    /**
     * Fuzzy page-identity check tolerant of live clocks, notification badges, or dynamic folder previews:
     * two snapshots belong to the same Home page when >= 55% of icon/folder tokens overlap (or >= 3 shared tokens).
     */
    private fun isSameLauncherPage(fpA: String, fpB: String): Boolean {
        if (fpA == fpB) return true
        if (fpA.isBlank() || fpB.isBlank()) return false
        val setA = fpA.split('|').filter { it.isNotEmpty() }.toSet()
        val setB = fpB.split('|').filter { it.isNotEmpty() }.toSet()
        if (setA.isEmpty() || setB.isEmpty()) return false
        val shared = setA.count { it in setB }
        val minSize = minOf(setA.size, setB.size)
        return (shared * 100 / minSize >= 55) || (shared >= 3 && shared * 100 / maxOf(setA.size, setB.size) >= 40)
    }

    private fun pickBestDesktopIcon(icons: List<ScreenEyeService.LauncherIconSpot>): ScreenEyeService.LauncherIconSpot {
        val a = area()
        val safeTop = a.top + dp(62)
        val safeBottom = a.bottom - dp(84)
        val standalone = icons.filter { !it.isFolder }
        val folders = icons.filter { it.isFolder }

        val idealIcons = standalone.filter {
            it.iconRect.top >= safeTop && it.iconRect.bottom <= safeBottom &&
                it.iconRect.left >= a.left + dp(10) && it.iconRect.right <= a.right - dp(10)
        }
        val idealFolders = folders.filter {
            it.iconRect.top >= safeTop && it.iconRect.top <= safeBottom - dp(40) &&
                it.iconRect.left >= a.left + dp(4) && it.iconRect.right <= a.right - dp(4)
        }

        // Prefer standalone app icons when present (~68%), while seamlessly hiding behind Large Folders ("收纳栏") too!
        if (idealIcons.isNotEmpty() && (idealFolders.isEmpty() || Random.nextFloat() < 0.68f)) {
            return idealIcons.random()
        }
        if (idealFolders.isNotEmpty()) return idealFolders.random()
        if (standalone.isNotEmpty()) return standalone.random()
        return icons.random()
    }

    private fun materializeBehindIcon(spot: ScreenEyeService.LauncherIconSpot?, gen: Int) {
        if (hideSeekCapturing || gen != hideSeekGen || !hideSeekActive || !hideSeekHiding) return
        hideSeekCapturing = true

        // Hide pet & cover BEFORE taking the 1-frame icon cutout screenshot so her face never bakes into the icon!
        iconCover?.hide()
        if (petStage != "hidden") {
            petStage = "hidden"
            applyWindowVisibility()
        }

        main.postDelayed({
            if (gen != hideSeekGen || !hideSeekActive || !hideSeekHiding || appInFront || !screenOn || sensitiveHidden) {
                hideSeekCapturing = false
                return@postDelayed
            }
            ScreenEyeService.captureRawBitmap { bmp, _ ->
                post {
                    hideSeekCapturing = false
                    if (gen != hideSeekGen || !hideSeekActive || !hideSeekHiding || appInFront || !screenOn || sensitiveHidden) {
                        bmp?.recycle()
                        return@post
                    }
                    if (bmp == null) {
                        enterClassicHideSeekEdge()
                        return@post
                    }
                    try {
                        val cover = iconCover
                        val chosenSpot = spot ?: cover?.detectIconSpotFromScreenshot(bmp)
                        if (cover == null || chosenSpot == null) {
                            enterClassicHideSeekEdge()
                            return@post
                        }
                        val isFolder = chosenSpot.isFolder
                        val reusingLocked = hideSeekTargetIconRect != null && hideSeekTargetSpot != null && spot == hideSeekTargetSpot
                        val refined = if (reusingLocked) {
                            Rect(hideSeekTargetIconRect!!)
                        } else if (spot != null) {
                            if (isFolder) cover.refineFolderRectFromBitmap(bmp, spot)
                            else cover.refineIconRectFromBitmap(bmp, spot)
                        } else {
                            Rect(chosenSpot.iconRect)
                        }

                        // Choose peek side: strongly prefer top edge (especially for MagicOS Large Folders "收纳栏"!)
                        val a = area()
                        val mode = if (reusingLocked) {
                            hideSeekTargetIconMode
                        } else {
                            val modes = mutableListOf<String>()
                            if (refined.top >= a.top + dp(56)) {
                                modes.add("icon_top")
                                modes.add("icon_top")
                                modes.add("icon_top")
                            }
                            if (refined.left >= a.left + dp(52)) modes.add("icon_left")
                            if (refined.right <= a.right - dp(52)) modes.add("icon_right")
                            modes.ifEmpty { listOf("icon_top") }.random()
                        }

                        if (!reusingLocked) {
                            hideSeekFolderAnchorFrac = if (isFolder && mode == "icon_top") {
                                listOf(0.32f, 0.50f, 0.68f).random()
                            } else {
                                0.5f
                            }
                        }

                        val (coverRect, cornerStyle) = cover.coverPlanFor(refined, isFolder, mode)

                        hideSeekTargetIconRect = Rect(refined)
                        hideSeekTargetIconMode = mode
                        hideSeekIconLabel = chosenSpot.label
                        hideSeekEdge = mode
                        currentEdge = mode

                        // Exact coverRect.top-anchored placement:
                        // - Her eyes, cheeks, ears & ahoge ALWAYS peek cleanly 34..50dp above the app icon or 收纳栏 edge!
                        // - Her tucked feet stay strictly inside coverRect (ZERO bottom/opposite-side leak!).
                        val full = fullDisplayBounds()
                        params?.let { p ->
                            val maxX = (full.right - p.width).coerceAtLeast(full.left)
                            val maxY = (full.bottom - p.height).coerceAtLeast(full.top)
                            val maxFeetBottomY = (coverRect.bottom - (p.height * 0.74f).roundToInt() - 2).coerceIn(full.top, maxY)
                            when (mode) {
                                "icon_left" -> {
                                    val desiredX = coverRect.left - (p.width * 0.48f).roundToInt()
                                    val rightSafeX = if (coverRect.width() >= (p.width * 0.52f).roundToInt()) {
                                        minOf(desiredX, coverRect.right - p.width - 2)
                                    } else {
                                        desiredX
                                    }
                                    p.x = rightSafeX.coerceIn(full.left, maxX)
                                    val desiredY = coverRect.top - (p.height * 0.44f).roundToInt()
                                    p.y = minOf(desiredY, maxFeetBottomY).coerceIn(full.top, maxY)
                                }
                                "icon_right" -> {
                                    val desiredX = coverRect.right - (p.width * 0.52f).roundToInt()
                                    val leftSafeX = if (coverRect.width() >= (p.width * 0.52f).roundToInt()) {
                                        maxOf(desiredX, coverRect.left + 2)
                                    } else {
                                        desiredX
                                    }
                                    p.x = leftSafeX.coerceIn(full.left, maxX)
                                    val desiredY = coverRect.top - (p.height * 0.44f).roundToInt()
                                    p.y = minOf(desiredY, maxFeetBottomY).coerceIn(full.top, maxY)
                                }
                                else -> {
                                    val anchorX = coverRect.left + (coverRect.width() * hideSeekFolderAnchorFrac).roundToInt()
                                    p.x = (anchorX - p.width / 2).coerceIn(full.left, maxX)
                                    val desiredY = coverRect.top - (p.height * 0.49f).roundToInt()
                                    p.y = minOf(desiredY, maxFeetBottomY).coerceIn(full.top, maxY)
                                }
                            }
                            updateLayout()
                        }

                        petStage = "peek"
                        applyWindowVisibility()
                        dispatchMode("hide_seek", mode)

                        // Attach the pixel-exact squircle App Icon / 收纳栏 Top Cap DIRECTLY ABOVE her 3D window!
                        val shown = cover.show(bmp, coverRect, cornerStyle) {
                            onHideSeekCaught(fromGrab = false)
                        }
                        if (!shown) {
                            enterClassicHideSeekEdge()
                        } else {
                            hideSeekVisibleOnPage = true
                        }
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }
        }, 70L)
    }

    private fun positionForHideSeekEdge(p: WindowManager.LayoutParams, edge: String) {
        if (edge == Prefs.EDGE_ISLAND) {
            val spec = currentIslandSpec()
            if (spec != null) {
                val (ix, iy) = DynamicIsland.peekWindowPos(spec, p.width, p.height, fullDisplayBounds())
                p.x = ix
                p.y = iy
                return
            }
        }
        val a = area()
        val maxX = (a.right - p.width).coerceAtLeast(a.left)
        val maxY = (a.bottom - p.height).coerceAtLeast(a.top)
        when (edge) {
            Prefs.EDGE_LEFT -> {
                p.x = a.left
                p.y = (a.top + ((maxY - a.top) * Random.nextDouble(0.18, 0.80))).roundToInt()
            }
            Prefs.EDGE_RIGHT -> {
                p.x = maxX
                p.y = (a.top + ((maxY - a.top) * Random.nextDouble(0.18, 0.80))).roundToInt()
            }
            Prefs.EDGE_TOP -> {
                // Keep clear of the slim top-center Hide-and-Seek HUD pill!
                val pickLeft = Random.nextBoolean()
                val band = if (pickLeft) {
                    val hi = (a.centerX() - dp(155) - p.width).coerceAtLeast(a.left)
                    a.left..hi
                } else {
                    val lo = (a.centerX() + dp(155)).coerceAtMost(maxX)
                    lo..maxX
                }
                p.x = if (band.first < band.last) Random.nextInt(band.first, band.last + 1) else band.first
                p.y = a.top
            }
            else -> {
                p.x = (a.left + ((maxX - a.left) * Random.nextDouble(0.10, 0.88))).roundToInt()
                p.y = maxY
            }
        }
        clamp(p)
    }

    private fun stepHideSeekTick() {
        if (!hideSeekActive || !hideSeekHiding) return
        if (appInFront || !screenOn || sensitiveHidden) {
            cancelHideAndSeek(restoreFloat = false)
            return
        }
        val now = SystemClock.uptimeMillis()
        val elapsedMs = now - hideSeekStartAt
        val remSec = ((hideSeekDurationMs - elapsedMs + 999L) / 1000L).toInt().coerceAtLeast(0)
        if (elapsedMs >= hideSeekDurationMs) {
            onHideSeekTimeUp()
            return
        }

        // 1-Page Home Screen safety net: if the user stays on a single home page for 9.5s without flipping,
        // sneak right behind an app icon on the current page so single-page desktops never get stuck!
        if (hideSeekDesktopMode && !hideSeekWaitingHome && hideSeekTargetFp == null && hideSeekTargetPageOffset == null &&
            !hideSeekCapturing && now >= hideSeekSamePageFallbackAt
        ) {
            val snap = ScreenEyeService.inspectLauncherPageNow()
            if (snap.isLauncher) {
                if (snap.fingerprint.isNotEmpty() && snap.icons.isNotEmpty()) {
                    hideSeekTargetFp = snap.fingerprint
                    val spot = pickBestDesktopIcon(snap.icons)
                    hideSeekTargetSpot = spot
                    materializeBehindIcon(spot, hideSeekGen)
                } else {
                    hideSeekTargetPageOffset = hideSeekPageOffset
                    materializeBehindIcon(null, hideSeekGen)
                }
            }
        }

        miniGames?.updateHideSeekHud(remSec, desktopMode = hideSeekDesktopMode, needGoHome = hideSeekWaitingHome)
        main.postDelayed(hideSeekTicker, 1000L)
    }

    private fun onHideSeekCaught(fromGrab: Boolean) {
        if (!hideSeekActive || !hideSeekHiding) return
        main.removeCallbacks(hideSeekTicker)
        ScreenEyeService.hideSeekMonitor = false
        iconCover?.hide()
        val elapsedMs = (SystemClock.uptimeMillis() - hideSeekStartAt).coerceAtLeast(300L)
        val edge = hideSeekEdge
        val wasDesktop = hideSeekDesktopMode
        val hiddenApp = hideSeekIconLabel
        val durationSec = (hideSeekDurationMs / 1000L).toInt()
        hideSeekActive = false
        hideSeekHiding = false
        hideSeekDesktopMode = false
        hideSeekVisibleOnPage = false
        hideSeekCapturing = false
        lastActivityAt = SystemClock.uptimeMillis()

        val (stats, isNew, coinsEarned) = MemoryStore.get(this).recordHideSeek(found = true, elapsedMs = elapsedMs)
        Haptics.gameWin(this)
        SoundFx.win(this)
        HerMood.set("happy", 4, "玩躲猫猫被主人抓到了，超开心")
        miniGames?.dismiss(notifyClosed = false)

        val secStr = String.format(java.util.Locale.US, "%.1f", elapsedMs / 1000.0)
        val line = when {
            wasDesktop && hiddenApp.isNotBlank() && isNew ->
                "呀！躲在「$hiddenApp」后面才 $secStr 秒就被你翻页抓到了，破纪录啦😆 +$coinsEarned⭐"
            wasDesktop && hiddenApp.isNotBlank() ->
                listOf(
                    "呀！藏在「$hiddenApp」后面都被你翻页发现了！+$coinsEarned⭐",
                    "呜哇被抓包啦！本来以为「$hiddenApp」挡得严严实实呢😆",
                ).random()
            isNew ->
                "呀！才 $secStr 秒就被你抓到了，破纪录啦😆 +$coinsEarned⭐"
            else ->
                listOf("呀！被你 $secStr 秒就发现了！+$coinsEarned⭐", "呜哇被抓包了！$secStr 秒好快😆", "藏这么严实都被你找到啦~").random()
        }

        if (!fromGrab) {
            petStage = "climbed"
            applyWindowVisibility()
            dispatchMode("climbed", edge)
            hopOutFromHideEdge(edge)
        }
        main.postDelayed({
            if (!appInFront && screenOn && !sensitiveHidden) {
                jsPerform("game_found")
                showBubbleText(line, 3600L)
            }
        }, if (fromGrab) 80L else 280L)
        main.postDelayed({
            if (!appInFront && screenOn && !sensitiveHidden && !hideSeekActive) {
                miniGames?.showHideSeekResult(
                    found = true,
                    elapsedMs = elapsedMs,
                    isNewRecord = isNew,
                    coinsEarned = coinsEarned,
                    stats = stats,
                    petRect = petRect(),
                    safe = area(),
                    durationSec = durationSec,
                    hiddenAppName = hiddenApp,
                )
            }
        }, 1050L)
    }

    private fun onHideSeekTimeUp() {
        if (!hideSeekActive || !hideSeekHiding) return
        main.removeCallbacks(hideSeekTicker)
        ScreenEyeService.hideSeekMonitor = false
        iconCover?.hide()
        val edge = hideSeekEdge
        val wasDesktop = hideSeekDesktopMode
        val wasVisible = hideSeekVisibleOnPage
        val hiddenApp = hideSeekIconLabel
        val durationMs = hideSeekDurationMs
        val durationSec = (durationMs / 1000L).toInt()
        hideSeekActive = false
        hideSeekHiding = false
        hideSeekDesktopMode = false
        hideSeekVisibleOnPage = false
        hideSeekCapturing = false
        lastActivityAt = SystemClock.uptimeMillis()

        val (stats, _, coinsEarned) = MemoryStore.get(this).recordHideSeek(found = false, elapsedMs = durationMs)
        Haptics.gameLose(this)
        HerMood.set("happy", 3, "躲猫猫藏赢了主人，超得意")
        miniGames?.dismiss(notifyClosed = false)

        if (wasDesktop && !wasVisible) {
            enterFloatMode()
        } else {
            petStage = "climbed"
            applyWindowVisibility()
            dispatchMode("climbed", edge)
            hopOutFromHideEdge(edge)
        }
        val winLine = when {
            wasDesktop && hiddenApp.isNotBlank() ->
                "哈哈时间到！我一直躲在「$hiddenApp」后面你都没发现~😆"
            wasDesktop ->
                "哈哈时间到！我藏在别的桌面页的 App 后面你都没翻到~😆"
            else ->
                listOf("哈哈时间到！我就藏在这儿你都没发现~", "耶我藏赢啦！眼力不行哦😆").random()
        }
        main.postDelayed({
            if (!appInFront && screenOn && !sensitiveHidden) {
                jsPerform("game_win")
                showBubbleText(winLine, 3800L)
            }
        }, 320L)
        main.postDelayed({
            if (!appInFront && screenOn && !sensitiveHidden && !hideSeekActive) {
                miniGames?.showHideSeekResult(
                    found = false,
                    elapsedMs = durationMs,
                    isNewRecord = false,
                    coinsEarned = coinsEarned,
                    stats = stats,
                    petRect = petRect(),
                    safe = area(),
                    durationSec = durationSec,
                    hiddenAppName = hiddenApp,
                )
            }
        }, 1100L)
    }

    private fun hopOutFromHideEdge(edge: String) {
        if (edge.startsWith("icon_")) {
            main.postDelayed({
                if (petStage != "climbed" || dragging || appInFront || !screenOn) return@postDelayed
                petStage = "float"
                syncJsStandingMode()
                refreshActiveLedges()
                val vx = when (edge) {
                    "icon_left" -> -dp(85).toFloat()
                    "icon_right" -> dp(85).toFloat()
                    else -> Random.nextInt(-dp(55), dp(56)).toFloat()
                }
                val vy = -dp(135).toFloat()
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(vx, vy)
            }, 340L)
            return
        }
        if (edge != Prefs.EDGE_BOTTOM) {
            main.postDelayed({
                if (petStage != "climbed" || dragging || appInFront || !screenOn) return@postDelayed
                petStage = "float"
                syncJsStandingMode()
                refreshActiveLedges()
                val vx = when (edge) {
                    Prefs.EDGE_LEFT -> dp(125).toFloat()
                    Prefs.EDGE_RIGHT -> -dp(125).toFloat()
                    Prefs.EDGE_ISLAND -> Random.nextInt(-dp(75), dp(76)).toFloat()
                    else -> 0f
                }
                val vy = if (edge == Prefs.EDGE_TOP || edge == Prefs.EDGE_ISLAND) dp(45).toFloat() else -dp(110).toFloat()
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(vx, vy)
            }, 420L)
        } else {
            main.postDelayed({
                if (petStage == "climbed" && !dragging) {
                    petStage = "float"
                    syncJsStandingMode()
                    ensureGrounded()
                }
            }, 2200L)
        }
    }

    private fun cancelHideAndSeek(restoreFloat: Boolean) {
        if (!hideSeekActive && !hideSeekHiding && iconCover?.isShowing != true) return
        hideSeekGen++
        main.removeCallbacks(hideSeekTicker)
        ScreenEyeService.hideSeekMonitor = false
        iconCover?.hide()
        hideSeekActive = false
        hideSeekHiding = false
        hideSeekDesktopMode = false
        hideSeekVisibleOnPage = false
        hideSeekCapturing = false
        miniGames?.dismiss(notifyClosed = false)
        if (restoreFloat && !appInFront && screenOn && !sensitiveHidden) {
            enterFloatMode()
            showBubbleText("好呀，下次再玩躲猫猫~", 2400L)
        }
    }

    private fun showBubbleText(text: String, durationMs: Long, proactive: Boolean = false) {
        if (appInFront || !screenOn || sensitiveHidden || petStage == "hidden") return
        lastSpeechText = text.trim()
        // Never float a desktop speech bubble over an open ChatOverlay or QuickReplyOverlay!
        if (chatOverlay?.isOpen == true || quickReply?.isOpen == true) {
            popups?.hideAll()
            val express = SystemClock.uptimeMillis() - moodToShowAt < 5000L
            moodToShowAt = 0L
            val talkMs = (text.length * 160L + 500L).coerceIn(900L, 3200L)
            web?.evaluateJavascript("window.nookling&&window.nookling.talk&&window.nookling.talk($talkMs,$express)", null)
            return
        }
        popups?.showSpeech(text, durationMs, petRect(), area(), proactive = proactive)
        // She "says" it: nods along for about as long as it takes to say, and shows the mood a reply just set.
        val express = SystemClock.uptimeMillis() - moodToShowAt < 5000L
        moodToShowAt = 0L
        val talkMs = (text.length * 160L + 500L).coerceIn(900L, 3200L)
        web?.evaluateJavascript("window.nookling&&window.nookling.talk&&window.nookling.talk($talkMs,$express)", null)
    }

    private fun dispatchMode(mode: String, edge: String) {
        val call = {
            val m = JSONObject.quote(mode)
            val e = JSONObject.quote(edge)
            web?.evaluateJavascript("window.nookling&&window.nookling.setMode($m,$e)", null)
            Unit
        }
        if (pageReady) call() else pendingModeCall = call
    }

    private fun syncJsStandingMode() {
        if (!pageReady) return
        web?.evaluateJavascript("window.nookling&&window.nookling.setStandingMode&&window.nookling.setStandingMode()", null)
    }

    private fun jsPerform(action: String) {
        val a = JSONObject.quote(action)
        web?.evaluateJavascript("window.nookling&&window.nookling.perform($a)", null)
    }

    // ---- notification shade ----

    private fun makeChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(CHANNEL, "小窝屏幕陪伴", NotificationManager.IMPORTANCE_LOW).apply {
            description = "让她在屏幕边缘探头陪伴你"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun note(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openRoom = PendingIntent.getActivity(this, 0, Intent(this, RoomActivity::class.java), flags)
        val peekIntent = Intent(this, PetService::class.java).setAction(ACTION_PEEK_NOW)
        val peekPi = if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(this, 1, peekIntent, flags)
        else PendingIntent.getService(this, 1, peekIntent, flags)
        val toggleIntent = Intent(this, PetService::class.java).setAction(ACTION_TOGGLE)
        val togglePi = if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(this, 2, toggleIntent, flags)
        else PendingIntent.getService(this, 2, toggleIntent, flags)

        val watchTag = if (prefs.activeWatchEnabled && ScreenEyeService.running && !prefs.quietCompanionActive) " · 👀 主动陪刷中" else ""
        val status = when {
            prefs.appearanceMode == Prefs.MODE_HIDDEN && petStage == "hidden" ->
                "${prefs.herName}被永久隐藏在屋里了 · 点此回小家喊她出来"
            prefs.quietCompanionActive && petStage != "hidden" -> {
                val scene = SeatStore.sceneById(prefs.quietCompanionScene)
                "${prefs.herName}正在安静陪伴 · ${scene.emoji} ${scene.title}"
            }
            petStage != "hidden" ->
                "${prefs.herName}正在屏幕上陪你$watchTag"
            else ->
                "${prefs.herName}半隐藏在边缘$watchTag"
        }
        val watchToggleIntent = Intent(this, PetService::class.java).setAction(ACTION_TOGGLE_WATCH)
        val watchTogglePi = if (Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(this, 3, watchToggleIntent, flags)
        else PendingIntent.getService(this, 3, watchToggleIntent, flags)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle("小窝 · ${prefs.herName}")
            .setContentText(status)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(openRoom)
            .addAction(0, "探个头", peekPi)
            .addAction(0, if (petStage == "hidden") "出来" else "藏起来", togglePi)
            .addAction(0, if (prefs.activeWatchEnabled) "暂停陪刷" else "开启陪刷", watchTogglePi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun updateNote() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        getSystemService(NotificationManager::class.java).notify(NOTE, note())
    }

    // ---- overlay window positioning ----

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun area(): Rect {
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            val bars = m.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            val b = m.bounds
            return Rect(b.left + bars.left, b.top + bars.top, b.right - bars.right, b.bottom - bars.bottom)
        }
        val dm = resources.displayMetrics
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val top = if (id > 0) resources.getDimensionPixelSize(id) else 0
        return Rect(0, top, dm.widthPixels, dm.heightPixels)
    }

    private fun fullDisplayBounds(): Rect {
        if (Build.VERSION.SDK_INT >= 30) {
            return Rect(wm.currentWindowMetrics.bounds)
        }
        val dm = resources.displayMetrics
        return Rect(0, 0, dm.widthPixels, dm.heightPixels)
    }

    private fun petRect(): Rect {
        val p = params ?: return Rect(0, 0, dp(100), dp(136))
        return Rect(p.x, p.y, p.x + p.width, p.y + p.height)
    }

    private fun corner(p: WindowManager.LayoutParams) {
        val a = area()
        p.x = a.right - p.width - dp(GAP_DP)
        p.y = a.bottom - p.height - dp(LIFT_DP)
    }

    private fun positionForEdge(p: WindowManager.LayoutParams, edge: String) {
        if (edge == Prefs.EDGE_ISLAND) {
            val spec = currentIslandSpec()
            if (spec != null) {
                val (ix, iy) = DynamicIsland.peekWindowPos(spec, p.width, p.height, fullDisplayBounds())
                p.x = ix
                p.y = iy
                return
            }
        }
        val a = area()
        val maxX = (a.right - p.width).coerceAtLeast(a.left)
        val maxY = (a.bottom - p.height).coerceAtLeast(a.top)
        when (edge) {
            Prefs.EDGE_LEFT -> {
                p.x = a.left
                p.y = (a.top + ((maxY - a.top) * Random.nextDouble(0.28, 0.72))).roundToInt()
            }
            Prefs.EDGE_RIGHT -> {
                p.x = maxX
                p.y = (a.top + ((maxY - a.top) * Random.nextDouble(0.28, 0.72))).roundToInt()
            }
            Prefs.EDGE_TOP -> {
                p.x = (a.left + ((maxX - a.left) * Random.nextDouble(0.2, 0.8))).roundToInt()
                p.y = a.top
            }
            else -> {
                p.x = (a.left + ((maxX - a.left) * Random.nextDouble(0.18, 0.82))).roundToInt()
                p.y = maxY
            }
        }
        clamp(p)
    }

    private fun clamp(p: WindowManager.LayoutParams) {
        val a = area()
        p.x = if (p.width >= a.width()) a.left else p.x.coerceIn(a.left, a.right - p.width)
        val maxY = floorY(p).coerceAtLeast(a.top)
        p.y = if (p.height >= a.height()) a.top else p.y.coerceIn(a.top, maxY)
    }

    private fun updateLayout() {
        val r = root ?: return
        val p = params ?: return
        runCatching { wm.updateViewLayout(r, p) }.onFailure { Log.w(TAG, "could not update overlay", it) }
    }

    @Suppress("DEPRECATION")
    private fun openWindow() {
        pageReady = false
        val (wDp, hDp) = Prefs.windowDp(prefs.size)
        val p = WindowManager.LayoutParams(
            dp(wDp),
            dp(hDp),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.title = "小窝"
        if (Build.VERSION.SDK_INT >= 30) p.fitInsetsTypes = 0
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        corner(p)
        clamp(p)

        val frame = DragFrame(this, this)
        val view = Pages.webView(this, PetBridge(this), seeThrough = true) { gone ->
            if (gone === web) {
                closeWindow()
                main.postDelayed({ if (running && root == null) reopen() }, 2000)
            }
        }
        frame.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        wm.addView(frame, p)
        root = frame
        web = view
        params = p
        if (screenOn) view.resumeTimers()
        val accCsv = MemoryStore.get(this).activeAccessoriesCsv()
        view.loadUrl(Pages.petUrl(prefs.characterModel, prefs.renderStyle, accCsv))
        applyWindowVisibility()
        keyboard?.start()
    }

    private fun closeWindow() {
        popups?.hideAll()
        root?.let { r -> runCatching { wm.removeView(r) } }
        web?.let { v ->
            v.stopLoading()
            v.destroy()
        }
        root = null
        web = null
        params = null
        pageReady = false
    }

    private fun reopen() {
        val prevStage = petStage
        closeWindow()
        openWindow()
        if (prevStage == "float") enterFloatMode()
        else if (prevStage == "peek" || prevStage == "climbed") triggerPeekNow()
        else applyWindowVisibility()
    }

    private fun applyWindowVisibility() {
        val r = root ?: return
        val p = params ?: return
        val visible = petStage != "hidden" && !appInFront && !sensitiveHidden
        r.visibility = if (visible) View.VISIBLE else View.GONE
        val flags = if (visible) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (flags != p.flags) {
            p.flags = flags
            updateLayout()
        }
        val drawing = visible && screenOn
        if (!drawing) stopBody()
        if (drawing) {
            web?.onResume()
            refreshActiveLedges()
            ensureGrounded()
        } else {
            web?.onPause()
        }
        Pages.setAwake(web, drawing)

        // Side invisible knock handle (when hidden — never while actively playing desktop Hide-and-Seek!)
        val showKnock = petStage == "hidden" && !hideSeekActive && !appInFront && !sensitiveHidden && screenOn && prefs.edgeKnockEnabled
        if (showKnock) edgeKnock?.show(area()) else edgeKnock?.hide()
        syncMotionSensor()
        syncPrivacyWatch()
        if (drawing) pollMusicStateFast()
        syncMusicPoll()
        syncFocusLockWatch()
        SummonTileService.requestRefresh(this)
    }

    // ---- Screen Scroll + Phone Tilt / Upside-Down Flip / Face-Down Coordinated Reactions ----

    /** Receives strictly numeric 2D scroll deltas from ScreenEyeService (no text/content ever read). */
    fun onScreenScrolled(deltaX: Int, deltaY: Int) {
        if (!prefs.screenMotionReactEnabled || !screenOn || appInFront || sensitiveHidden) return
        if (petStage != "float" || dragging || falling || slidingRamp != null || upsideDownActive || tiltSlideDir != 0) return
        if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true ||
            chatOverlay?.isOpen == true || quickReply?.isOpen == true
        ) return

        val now = SystemClock.uptimeMillis()
        lastActivityAt = now

        // While hanging on the Dynamic Island, react playfully without ever letting go!
        if (hangingOnIsland) {
            if (abs(deltaX) >= dp(8) && abs(deltaX) >= abs(deltaY) * 0.65f) {
                val swingDir = if (deltaX > 0) -1f else 1f
                val kick = swingDir * (abs(deltaX) / dp(160).toFloat()).coerceIn(0.6f, 1.8f)
                web?.evaluateJavascript("window.nookling&&window.nookling.islandSwing&&window.nookling.islandSwing($lastIslandSentTilt,$kick)", null)
            } else if (abs(deltaY) >= dp(6) && now - lastScrollJsAt >= 50L) {
                lastScrollJsAt = now
                val normY = (deltaY / dp(110).toFloat()).coerceIn(-1f, 1f)
                web?.evaluateJavascript("window.nookling&&window.nookling.onScroll&&window.nookling.onScroll($normY)", null)
            }
            return
        }

        val horizDominant = abs(deltaX) >= dp(6) && abs(deltaX) >= abs(deltaY) * 0.65f
        val vertDominant = abs(deltaY) >= dp(6) && abs(deltaY) > abs(deltaX) * 0.65f

        if (horizDominant) {
            // Finger swiped LEFT (scrollX increased -> deltaX > 0): she ice-skates LEFT (-1)!
            // Finger swiped RIGHT (scrollX decreased -> deltaX < 0): she ice-skates RIGHT (+1)!
            val dir = if (deltaX > 0) -1 else 1
            val p = params ?: return
            stopWalk(tellPage = false)
            stopRoam(clearVisual = true)
            val mag = (abs(deltaX) / dp(150).toFloat()).coerceIn(0.32f, 1.0f)
            val targetVx = dir * (dp(290).toFloat() + mag * dp(390).toFloat())
            val maxV = dp(740).toFloat()
            bodyX = p.x.toFloat()
            bodyY = p.y.toFloat()
            bodyVx = if (skating && skateDir == dir) {
                (bodyVx * 0.45f + targetVx * 0.78f).coerceIn(-maxV, maxV)
            } else {
                targetVx * 0.95f
            }
            val changed = !skating || skateDir != dir
            sliding = false
            skating = true
            skateDir = dir
            val speedNorm = (abs(bodyVx) / dp(540).toFloat()).coerceIn(0.35f, 1f)
            if (changed || now - lastSkateJsAt >= 50L) {
                lastSkateJsAt = now
                web?.evaluateJavascript("window.nookling&&window.nookling.onSkate&&window.nookling.onSkate($dir,$speedNorm)", null)
            }
            queueFrame()
            return
        }

        if (vertDominant) {
            // Finger swiped UP (scrollY increased -> deltaY > 0): she tilts her head UP to look up!
            // Finger swiped DOWN (scrollY decreased -> deltaY < 0): she lowers her head to look down!
            val normY = (deltaY / dp(110).toFloat()).coerceIn(-1f, 1f)
            if (abs(normY) >= 0.06f && now - lastScrollJsAt >= 50L) {
                lastScrollJsAt = now
                web?.evaluateJavascript("window.nookling&&window.nookling.onScroll&&window.nookling.onScroll($normY)", null)
            }

            // Detect rapid binge-scrolling flings for a rare playful micro-reaction (45s cooldown)
            if (now - scrollBurstStartAt > 2200L) {
                scrollBurstStartAt = now
                scrollBurstSum = 0
            }
            scrollBurstSum += abs(deltaY)
            if (scrollBurstSum > dp(2400) && now - lastScrollBubbleAt > 45_000L) {
                lastScrollBubbleAt = now
                scrollBurstSum = 0
                Haptics.gameTap(this)
                showBubbleText(
                    listOf(
                        "刷好快！头发都吹乱啦~",
                        "慢点慢点，刚才那条我还没看清！",
                        "咻咻咻——抓紧屏幕别把我甩下去！",
                    ).random(),
                    2800L,
                )
            }
        }
    }

    private fun currentDisplayRotation(): Int =
        runCatching {
            getSystemService(DisplayManager::class.java)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
                ?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)

    private fun resetMotionPose() {
        steepTiltSince = 0L
        upsideDownSince = 0L
        faceDownSince = 0L
        wasFaceDownLong = false
        liveTiltX = 0f
        if (tiltSlideDir != 0) {
            tiltSlideDir = 0
            tiltAtWall = false
            web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide(0,0,false)", null)
        }
        if (skating) {
            skating = false
            skateDir = 0
            web?.evaluateJavascript("window.nookling&&window.nookling.skateEnd&&window.nookling.skateEnd()", null)
        }
        if (upsideDownActive) {
            upsideDownActive = false
            web?.evaluateJavascript("window.nookling&&window.nookling.setFlip&&window.nookling.setFlip(false)", null)
        }
        if (lastSentTiltX != 0f) {
            lastSentTiltX = 0f
            web?.evaluateJavascript("window.nookling&&window.nookling.setTilt&&window.nookling.setTilt(0)", null)
        }
    }

    private val motionListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val rawX = event.values[0]
            val rawY = event.values[1]
            val rawZ = event.values[2]
            val now = SystemClock.uptimeMillis()

            // 1) Hidden + Shake-to-Summon mode
            if (petStage == "hidden") {
                if (!prefs.shakeSummonEnabled) return
                val gForce = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ) / SensorManager.GRAVITY_EARTH
                if (abs(gForce - 1f) < 1.25f) return
                if (now - lastShakeSummonAt < 4000L) return
                if (shakePeakAt == 0L || now - shakePeakAt > 900L) {
                    shakePeakAt = now
                } else if (now - shakePeakAt >= 140L) {
                    shakePeakAt = 0L
                    lastShakeSummonAt = now
                    main.post { summonFromShortcut("轻轻摇了摇手机把你摇出来了") }
                }
                return
            }

            // 2) Live On-Screen Tilt / Upside-Down Flip / Face-Down / Dynamic Island Pendulum Swing
            val wantIslandMotion = hangingOnIsland && prefs.dynamicIslandEnabled
            if ((!prefs.screenMotionReactEnabled && !wantIslandMotion) || petStage != "float" || !screenOn || appInFront || sensitiveHidden) return
            if (dragging || hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true) return

            if (!filtInit) {
                filtGx = rawX; filtGy = rawY; filtGz = rawZ; filtInit = true
            } else {
                val a = 0.22f
                filtGx += a * (rawX - filtGx)
                filtGy += a * (rawY - filtGy)
                filtGz += a * (rawZ - filtGz)
            }

            // Remap gravity into current screen coordinates so tilt & upside-down work in portrait AND landscape!
            val (sx, sy) = when (currentDisplayRotation()) {
                Surface.ROTATION_90 -> -filtGy to filtGx
                Surface.ROTATION_180 -> -filtGx to -filtGy
                Surface.ROTATION_270 -> filtGy to -filtGx
                else -> filtGx to filtGy
            }
            val gz = filtGz

            // 2-island) Hanging on Dynamic Island: live gravity pendulum swing + shake-to-drop!
            if (hangingOnIsland) {
                val tiltX = (-sx / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
                val effTilt = if (abs(tiltX) < 0.08f) 0f else tiltX
                if (now - lastIslandSwingJsAt >= 70L && abs(effTilt - lastIslandSentTilt) >= 0.035f) {
                    lastIslandSwingJsAt = now
                    lastIslandSentTilt = effTilt
                    main.post {
                        web?.evaluateJavascript("window.nookling&&window.nookling.islandSwing&&window.nookling.islandSwing($effTilt,0)", null)
                    }
                }
                val gForce = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ) / SensorManager.GRAVITY_EARTH
                val deltaG = abs(gForce - 1f)
                if (deltaG > 1.45f && now - islandHangStartAt > 850L) {
                    islandShakePeakAt = 0L
                    main.post { dropFromDynamicIsland("shake") }
                } else if (deltaG > 1.05f && now - islandHangStartAt > 850L) {
                    if (islandShakePeakAt == 0L || now - islandShakePeakAt > 800L) {
                        islandShakePeakAt = now
                    } else if (now - islandShakePeakAt >= 120L) {
                        islandShakePeakAt = 0L
                        main.post { dropFromDynamicIsland("shake") }
                    }
                }
                return
            }

            // 2a) Face-down onto table -> flipped back face-up greeting
            if (gz < -7.8f) {
                if (faceDownSince == 0L) faceDownSince = now
                else if (now - faceDownSince >= 1800L) wasFaceDownLong = true
            } else if (gz > 5.8f && wasFaceDownLong) {
                wasFaceDownLong = false
                faceDownSince = 0L
                if (now - lastFaceUpBubbleAt > 35_000L) {
                    lastFaceUpBubbleAt = now
                    main.post {
                        if (petStage == "float" && !dragging && screenOn && !appInFront && !sensitiveHidden) {
                            jsPerform("stretch_yawn")
                            showBubbleText(
                                listOf(
                                    "刚才黑漆漆的，差点以为你要睡了~",
                                    "翻过来啦！刚才差点趴着打盹~",
                                ).random(),
                                3600L,
                            )
                        }
                    }
                }
            } else if (gz > -4.5f) {
                faceDownSince = 0L
            }

            // 2b) 180° Upside-Down Screen Flip!
            if (sy < -5.8f) {
                if (upsideDownSince == 0L) upsideDownSince = now
                if (!upsideDownActive && now - upsideDownSince >= 260L) {
                    upsideDownActive = true
                    steepTiltSince = 0L
                    main.post {
                        if (petStage != "float" || dragging || !screenOn || appInFront || sensitiveHidden) return@post
                        stopWalk(tellPage = false)
                        web?.evaluateJavascript("window.nookling&&window.nookling.setFlip&&window.nookling.setFlip(true)", null)
                        Haptics.poke(this@PetService)
                        if (now - lastFlipBubbleAt > 14_000L) {
                            lastFlipBubbleAt = now
                            HerMood.set("surprised", 2, "手机被主人倒着拿，天旋地转啦")
                            showBubbleText(
                                listOf(
                                    "天旋地转啦！！快把我翻回去！",
                                    "呜哇倒过来啦，头发都往上飘了！",
                                    "救命——要头朝下掉出去啦！",
                                ).random(),
                                3600L,
                            )
                        }
                    }
                }
                return
            } else {
                upsideDownSince = 0L
                if (upsideDownActive && sy > 4.0f) {
                    upsideDownActive = false
                    main.post {
                        web?.evaluateJavascript("window.nookling&&window.nookling.setFlip&&window.nookling.setFlip(false)", null)
                        Haptics.land(this@PetService, 0.35f)
                        if (petStage == "float" && screenOn && !appInFront && !sensitiveHidden && now - lastFlipBubbleAt > 8_000L) {
                            lastFlipBubbleAt = now
                            showBubbleText(
                                listOf("呼…终于正过来啦", "差点转晕了😵‍💫", "站稳啦，下次轻点翻嘛~").random(),
                                2800L,
                            )
                        }
                    }
                }
            }

            // 2c) Continuous gravity tilt lean & tightrope balance (arms spread & sway as phone tilts!)
            val tiltX = (-sx / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
            val effectiveTilt = if (abs(tiltX) < 0.12f) 0f else tiltX
            liveTiltX = effectiveTilt
            if (now - lastTiltJsAt >= 75L && abs(effectiveTilt - lastSentTiltX) >= 0.035f) {
                lastTiltJsAt = now
                lastSentTiltX = effectiveTilt
                main.post {
                    web?.evaluateJavascript("window.nookling&&window.nookling.setTilt&&window.nookling.setTilt($effectiveTilt)", null)
                }
            }

            // 2d) Steep side tilt -> continuous gravity-driven 3D slide across the floor/ledge + edge wall-brace!
            val wantSlide = abs(tiltX) > (if (tiltSlideDir != 0) 0.28f else 0.44f) && sy > -2.5f && !falling && slidingRamp == null
            if (wantSlide) {
                val pushDir = if (tiltX > 0f) 1 else -1
                if (tiltSlideDir == 0) {
                    if (steepTiltSince == 0L) steepTiltSince = now
                    if (now - steepTiltSince >= 220L) {
                        steepTiltSince = 0L
                        lastTiltSlideAt = now
                        main.post {
                            val p = params ?: return@post
                            if (petStage != "float" || dragging || falling || slidingRamp != null ||
                                hangingOnIsland || !screenOn || appInFront || sensitiveHidden || typing
                            ) return@post
                            val a = area()
                            val atWall = (pushDir > 0 && p.x >= a.right - p.width - dp(4)) ||
                                (pushDir < 0 && p.x <= a.left + dp(4))
                            stopWalk(tellPage = false)
                            stopRoam(clearVisual = true)
                            if (skating) {
                                skating = false
                                skateDir = 0
                            }
                            sliding = false
                            bodyX = p.x.toFloat()
                            bodyY = p.y.toFloat()
                            bodyVx = if (atWall) 0f else pushDir * dp(240).toFloat()
                            tiltSlideDir = pushDir
                            tiltAtWall = atWall
                            lastTiltSlideJsAt = SystemClock.uptimeMillis()
                            Haptics.gameTap(this@PetService)
                            web?.evaluateJavascript(
                                "window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide($pushDir,${if (atWall) 0.4f else 0.72f},$atWall)",
                                null,
                            )
                            queueFrame()
                            if (now - lastTiltBubbleAt > 12_000L) {
                                lastTiltBubbleAt = now
                                val line = if (atWall) {
                                    listOf("哎哟靠住边边啦，别再歪啦！", "抵住屏幕边啦抓稳抓稳~").random()
                                } else {
                                    listOf("哇地板歪啦要滑走了！", "抓稳抓稳要滑下去啦~", "诶屏幕倾斜啦——！").random()
                                }
                                showBubbleText(line, 2400L)
                            }
                        }
                    }
                } else if (pushDir != tiltSlideDir && abs(tiltX) > 0.34f) {
                    // Tilted smoothly to the opposite side: reverse gravity slide immediately!
                    main.post {
                        if (tiltSlideDir == 0 || dragging || falling) return@post
                        tiltSlideDir = pushDir
                        tiltAtWall = false
                        bodyVx = pushDir * dp(180).toFloat()
                        lastTiltSlideJsAt = SystemClock.uptimeMillis()
                        web?.evaluateJavascript(
                            "window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide($pushDir,0.65,false)",
                            null,
                        )
                        queueFrame()
                    }
                }
            } else {
                steepTiltSince = 0L
                if (tiltSlideDir != 0) {
                    main.post {
                        if (tiltSlideDir == 0) return@post
                        tiltSlideDir = 0
                        tiltAtWall = false
                        web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide(0,0,false)", null)
                        if (abs(bodyVx) > dp(40)) {
                            sliding = true
                            queueFrame()
                        }
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun syncMotionSensor() {
        val wantHiddenShake = petStage == "hidden" && prefs.shakeSummonEnabled
        val wantFloatMotion = petStage == "float" && (prefs.screenMotionReactEnabled || (hangingOnIsland && prefs.dynamicIslandEnabled))
        val want = screenOn && !appInFront && !sensitiveHidden && (wantHiddenShake || wantFloatMotion)
        if (want && !motionRegistered) {
            val sensor = accelSensor ?: return
            filtInit = false
            val ok = runCatching {
                sensorManager?.registerListener(motionListener, sensor, SensorManager.SENSOR_DELAY_UI)
            }.getOrDefault(false) ?: false
            if (ok) motionRegistered = true
        } else if (!want && motionRegistered) {
            unregisterMotionSensor()
        }
    }

    private fun unregisterMotionSensor() {
        if (motionRegistered) {
            runCatching { sensorManager?.unregisterListener(motionListener) }
            motionRegistered = false
        }
        shakePeakAt = 0L
        filtInit = false
        resetMotionPose()
    }

    // ---- Dynamic Island ("灵动岛 / 灵动胶囊") Hang, Pendulum Swing & Skydiving ----

    private fun currentIslandSpec(): DynamicIsland.Spec? =
        DynamicIsland.detect(this, wm, prefs, musicPlaying = sentMusicPlaying)

    fun jumpToDynamicIsland(forMusic: Boolean = false): Boolean {
        if (!prefs.dynamicIslandEnabled || !screenOn || appInFront || sensitiveHidden) return false
        val spec = currentIslandSpec() ?: return false
        if (petStage == "hidden") enterFloatMode()
        val p = params ?: return false
        if (hangingOnIsland) {
            if (forMusic) {
                islandMusicMode = true
                web?.evaluateJavascript("window.nookling&&window.nookling.islandSetMusic&&window.nookling.islandSetMusic(true)", null)
            }
            val kick = if (Random.nextBoolean()) 1.9f else -1.9f
            web?.evaluateJavascript("window.nookling&&window.nookling.islandSwing&&window.nookling.islandSwing($lastIslandSentTilt,$kick)", null)
            return true
        }
        val fb = fullDisplayBounds()
        val a = area()
        val (hx, hy) = DynamicIsland.hangWindowPos(spec, p.width, p.height, fb, gripYFrac = ISLAND_GRIP_Y_FRAC)

        // If already very close to the Dynamic Island, grab immediately!
        if (hypot((hx - p.x).toFloat(), (hy - p.y).toFloat()) < dp(90)) {
            attachToDynamicIsland(spec, via = if (forMusic) "music" else "jump", musicMode = forMusic, initialImpulse = 1.1f)
            return true
        }

        val g = a.height().toFloat() * 2.6f
        val rise = (p.y - hy).coerceAtLeast(dp(64)).toFloat() + dp(24)
        val vy0 = -sqrt(2f * g * rise)
        val tUp = sqrt(2f * rise / g).coerceIn(0.28f, 0.95f)
        val vx0 = ((hx - p.x) / tUp).coerceIn(-a.width() * 1.4f, a.width() * 1.4f)
        val dir = if (vx0 >= 0f) 1 else -1

        stopBody()
        popups?.hideActions()
        islandGrabTarget = spec
        islandGrabWindowY = hy.toFloat()
        islandMusicMode = forMusic
        web?.evaluateJavascript("window.nookling&&window.nookling.jumpStart&&window.nookling.jumpStart($dir)", null)
        main.postDelayed({
            if (petStage != "float" || dragging || appInFront || !screenOn || islandGrabTarget == null) return@postDelayed
            passThroughUntilY = -1f
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
            startFall(vx0, vy0)
        }, 140L)
        return true
    }

    private fun attachToDynamicIsland(
        spec: DynamicIsland.Spec,
        via: String,
        musicMode: Boolean,
        initialImpulse: Float = 0f,
        xOffsetPx: Int = 0,
    ) {
        val p = params ?: return
        val fb = fullDisplayBounds()
        val (hx, hy) = DynamicIsland.hangWindowPos(spec, p.width, p.height, fb, gripYFrac = ISLAND_GRIP_Y_FRAC, xOffsetPx = xOffsetPx)
        stopBody()
        petStage = "float"
        p.x = hx
        p.y = hy
        updateLayout()

        hangingOnIsland = true
        islandHungManually = (via == "drag")
        islandMusicMode = musicMode
        islandGrabTarget = null
        islandHangStartAt = SystemClock.uptimeMillis()
        islandPokeCount = 0
        islandShakePeakAt = 0L
        lastIslandSentTilt = 0f
        standingLedge = null
        popups?.hideActions()
        Haptics.land(this, 0.34f)
        HerMood.set("happy", 3, "双手抓住了手机顶部的灵动岛荡秋千")
        syncMotionSensor()

        val imp = initialImpulse.coerceIn(-2.5f, 2.5f)
        web?.evaluateJavascript("window.nookling&&window.nookling.islandHang&&window.nookling.islandHang($musicMode,$imp)", null)

        val stayForever = shouldNeverAutoDropIsland()
        val line = when (via) {
            "music" -> listOf("放歌啦！我要挂在灵动岛上跟着节拍晃腿 🎵", "音乐胶囊开啦，借我当小音箱听会儿~").random()
            "drag" -> if (stayForever) {
                listOf("抓稳灵动岛啦！我一直挂在上面陪你，想让我下来再拎我或连戳两下~", "挂稳啦！我就在上面一直陪着你，绝不挡你刷屏✨").random()
            } else {
                listOf("一把抓住灵动岛啦！左右歪手机帮我荡秋千~", "挂稳啦！上面凉快又不挡你刷屏✨", "呜呼！这根单杠手感不错😆").random()
            }
            else -> listOf("跳上来抓住灵动岛啦！看我荡秋千 🐒", "呜呼！稳稳抓紧灵动岛下沿啦✨").random()
        }
        MemoryStore.get(this).logEvent("island_hang", "双手抓住了手机顶部的灵动岛吊着荡秋千")
        recordPhysical("刚才双手挂在手机顶部的灵动岛上荡秋千")
        showBubbleText(line, 3200L)

        main.removeCallbacks(autoDropFromIsland)
        if (!stayForever) {
            val hangMs = when {
                musicMode -> 58_000L
                prefs.activityMode == Prefs.ACTIVITY_TOP_BAR -> Random.nextLong(42_000L, 68_000L)
                else -> Random.nextLong(26_000L, 42_000L)
            }
            main.postDelayed(autoDropFromIsland, hangMs)
        }
    }

    private fun onIslandTiredDrop() {
        if (!hangingOnIsland) return
        if (shouldNeverAutoDropIsland()) return
        if (sentMusicPlaying && prefs.islandMusicHangEnabled && SystemClock.uptimeMillis() - islandHangStartAt < 110_000L) {
            // Still enjoying music -> hang a bit longer!
            main.postDelayed(autoDropFromIsland, 24_000L)
            return
        }
        dropFromDynamicIsland("tired")
    }

    fun dropFromDynamicIsland(reason: String = "manual") {
        if (!hangingOnIsland) return
        val p = params ?: return
        val a = area()
        val inTopBar = (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR)
        clearIslandHangState(notifyJs = false)
        web?.evaluateJavascript("window.nookling&&window.nookling.islandDrop&&window.nookling.islandDrop()", null)
        Haptics.gameTap(this)

        // Skydiving combo: if user drew an invisible sloped slide below, aim right onto its top entry!
        refreshActiveLedges()
        val slide = if (inTopBar) null else activeLedges.firstOrNull { it.isSlide }
        var aimedSlide = false
        val dropVx = if (slide != null && reason != "settings") {
            val sDir = slide.slideDir(a)
            val frac = if (sDir > 0) 0.22f else 0.78f
            val tx = slide.px1(a) + (slide.px2(a) - slide.px1(a)) * frac
            val ty = slide.surfaceYAt(tx, a)
            val startFeetX = p.x + p.width * 0.5f
            val startFeetY = p.y + p.height * FOOT_Y_FRAC
            val dropH = (ty - startFeetY).coerceAtLeast(dp(60).toFloat())
            val g = a.height().toFloat() * 2.6f
            val tFall = sqrt(2f * dropH / g).coerceIn(0.25f, 1.15f)
            aimedSlide = true
            ((tx - startFeetX) / tFall).coerceIn(-a.width() * 0.9f, a.width() * 0.9f)
        } else {
            (lastIslandSentTilt * dp(210)).coerceIn(-dp(220).toFloat(), dp(220).toFloat())
        }

        val line = when {
            aimedSlide -> listOf("高空跳水——精准空降滑滑梯咯！", "松手啦！直接滑下去咯呜呼——").random()
            inTopBar && reason == "tired" -> listOf("换个姿势，去上面跑两步活动活动~", "下来在顶栏逛一会儿~").random()
            inTopBar && (reason == "poke" || reason == "shake") -> listOf("哎呀抓不稳啦，先站回顶栏喘口气~", "别戳啦手滑啦，我先落顶栏上！").random()
            reason == "shake" -> listOf("抓不住啦——要掉下去啦！", "别晃啦手机要地震了，手滑啦！").random()
            reason == "poke" -> listOf("痒死了手滑松开啦——！", "别戳啦抓不稳啦！").random()
            reason == "tired" -> listOf("胳膊酸啦…接住我呀！", "吊够啦，我跳下来咯~").random()
            reason == "manual" -> "松手空降咯——！"
            else -> ""
        }
        if (line.isNotBlank()) showBubbleText(line, 2400L)
        passThroughUntilY = -1f
        startFall(dropVx, dp(35).toFloat())
        syncMotionSensor()

        // Module 09 · Offer brief catch zone along her fall path; untouched -> she lands steadily on her own feet!
        if (!inTopBar && !aimedSlide && reason != "settings" && !appInFront && screenOn && !sensitiveHidden) {
            val catchCenterX = (p.x + p.width / 2 + dropVx * 0.35f).roundToInt()
            val catchY = (p.y + p.height + dp(130)).coerceAtMost(a.bottom - dp(120))
            glassTouch?.openCatchZone(
                centerX = catchCenterX,
                catchY = catchY,
                safeArea = a,
                onCaught = {
                    if (falling) {
                        stopBody()
                        HerMood.set("happy", 3, "从灵动岛跳下来被稳稳接住了")
                        jsPerform("game_cheer")
                        showBubbleText(listOf("稳稳接住啦！好有安全感 ✨", "哇被你一把接住咯 ♥", "嘿嘿，我就知道你会伸手接我~").random(), 3200L)
                        MemoryStore.get(this).logEvent("glass_interact", "从灵动岛落下时被主人伸手接住了")
                        main.postDelayed({
                            if (!dragging && !hangingOnIsland && petStage == "float") {
                                startFall(0f, dp(10).toFloat())
                            }
                        }, 650L)
                    }
                },
                onMissed = {
                    // Untouched: she lands steadily on her own feet with zero guilt!
                },
            )
        }
    }

    private fun clearIslandHangState(notifyJs: Boolean) {
        main.removeCallbacks(autoDropFromIsland)
        val was = hangingOnIsland
        hangingOnIsland = false
        islandHungManually = false
        islandMusicMode = false
        islandGrabTarget = null
        islandPokeCount = 0
        islandShakePeakAt = 0L
        lastIslandSentTilt = 0f
        if (was && notifyJs) {
            web?.evaluateJavascript("window.nookling&&window.nookling.islandDrop&&window.nookling.islandDrop()", null)
        }
    }

    // ---- Dragging + Edge Hide Zone Detection ----

    override fun shouldInterceptTapDirectly(): Boolean = hideSeekActive && hideSeekHiding

    override fun onDirectTap() {
        if (hideSeekActive && hideSeekHiding) {
            onHideSeekCaught(fromGrab = false)
        }
    }

    override fun onDragStart() {
        if (hideSeekActive && hideSeekHiding) {
            onHideSeekCaught(fromGrab = true)
        }
        pendingGameInvite = null
        HerMood.touched()
        lastActivityAt = SystemClock.uptimeMillis()
        clearIslandHangState(notifyJs = false)
        if (fishingActive) stopFishing(notifyJs = true)
        resetMotionPose()
        stopBody() // caught: in mid-air, mid-slide, or mid-stroll
        dragging = true
        dragShakeReported = false
        dragTrail.clear()
        main.removeCallbacks(autoRetreat)
        popups?.hideActions()
        quickReply?.dismiss()
        edgeWarnedThisDrag = false
        if (petStage == "peek" || petStage == "climbed") petStage = "float"
        val a = area()
        refreshActiveLedges()
        val drawnLedges = activeLedges.filter {
            !isVirtualLedge(it.id) || (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR && it.id == TOP_RAIL_LEDGE_ID)
        }
        if (prefs.dragLedgeGuidesEnabled && drawnLedges.isNotEmpty()) {
            ledgeGuide?.show(drawnLedges, a)
        }
        if (prefs.dynamicIslandEnabled) {
            currentIslandSpec()?.let { islandSnap?.show(it) }
        }
        val bottomInset = (fullDisplayBounds().bottom - a.bottom).coerceAtLeast(0)
        edgeHideZone?.show(bottomInset)
        web?.evaluateJavascript("window.nookling&&window.nookling.onDragStart()", null)
        showBubbleText(listOf("诶诶高了", "要搬家呀？", "拎我干嘛").random(), 2400L)
    }

    override fun onDrag(dx: Int, dy: Int, vx: Float, vy: Float, rawX: Float, rawY: Float) {
        val p = params ?: return
        p.x += dx
        p.y += dy
        val a = area()
        val minY = if (prefs.dynamicIslandEnabled) fullDisplayBounds().top else a.top
        val maxY = floorY(p).coerceAtLeast(minY)
        p.x = if (p.width >= a.width()) a.left else p.x.coerceIn(a.left, a.right - p.width)
        p.y = if (p.height >= a.height()) minY else p.y.coerceIn(minY, maxY)
        updateLayout()
        popups?.reposition(petRect(), a)
        if (prefs.dynamicIslandEnabled) {
            val spec = currentIslandSpec()
            val nearIsland = spec != null && DynamicIsland.isNearGrabZone(this, petRect(), spec)
            if (islandSnap?.setHot(nearIsland) == true && nearIsland) {
                Haptics.gameTap(this)
            }
        }
        if (prefs.dragLedgeGuidesEnabled && activeLedges.isNotEmpty()) {
            val predicted = findPredictedLandingLedge(p.x + p.width * 0.5f, p.y + p.height * FOOT_Y_FRAC, a)
            ledgeGuide?.setHighlighted(predicted?.id)
        }
        val t = SystemClock.uptimeMillis()
        dragTrail.addLast(Triple(t, p.x, p.y))
        while (dragTrail.size > 2 && t - dragTrail.first().first > 90L) dragTrail.removeFirst()

        val zone = edgeHideZone
        if (zone != null && zone.updateFinger(rawX, rawY, a, suppressForIsland = (islandSnap?.isHot == true))) {
            val target = zone.activeTarget
            if (target != HideDropTarget.NONE && !edgeWarnedThisDrag) {
                edgeWarnedThisDrag = true
                val detail = if (target == HideDropTarget.PERMANENT) {
                    "主人正把你拖到屏幕右边缘的「永久隐藏」区，像是嫌你挡路要把你彻底藏起来"
                } else {
                    "主人正把你拖到屏幕左边缘的「半隐藏」区，打算让你先躲到边上"
                }
                val fallback = if (target == HideDropTarget.PERMANENT) "诶…这是嫌我烦了吗" else "要把我藏边上呀？"
                jsPerform("drag_edge_warn")
                showBubbleText(fallback, 4000L)
                Brain.reactToInteraction(
                    context = this,
                    eventKind = "drag_edge_hover",
                    eventDetail = detail,
                    screenState = "on_screen",
                    appInfo = AppTracker.currentApp(this, prefs),
                    fallback = fallback,
                ) { line ->
                    if (edgeHideZone?.activeTarget != HideDropTarget.NONE) {
                        showBubbleText(line, 4000L)
                    }
                }
            }
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastDragJsAt >= 33L) {
            lastDragJsAt = now
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragMove($vx,$vy)", null)
        }
    }

    override fun onDragEnd(shaken: Boolean, rawX: Float, rawY: Float) {
        dragging = false
        ledgeGuide?.fadeOut()
        val snapIslandSpec = if (islandSnap?.isHot == true) currentIslandSpec() else null
        islandSnap?.hide()
        val drop = edgeHideZone?.activeTarget ?: HideDropTarget.NONE
        edgeHideZone?.hide()
        val p = params ?: return
        // How fast the window was moving as she was let go of (px/s); nothing if the finger had stopped.
        var vx = 0f
        var vy = 0f
        val now = SystemClock.uptimeMillis()
        if (dragTrail.size >= 2 && now - dragTrail.last().first < 60L) {
            val (t0, x0, y0) = dragTrail.first()
            val (t1, x1, y1) = dragTrail.last()
            val span = (t1 - t0).coerceAtLeast(1L) / 1000f
            vx = (x1 - x0) / span
            vy = (y1 - y0) / span
        }
        dragTrail.clear()
        val a = area()
        val activeStage = (petStage == "float" || petStage == "climbed")
        if (petStage == "climbed") {
            petStage = "float"
            syncJsStandingMode()
        }

        if (drop == HideDropTarget.NONE && activeStage && snapIslandSpec != null) {
            val xOff = DynamicIsland.horizontalOffsetOnPill(p.x + p.width / 2, snapIslandSpec)
            attachToDynamicIsland(
                spec = snapIslandSpec,
                via = "drag",
                musicMode = sentMusicPlaying,
                initialImpulse = (vx / dp(360).toFloat()).coerceIn(-2.2f, 2.2f),
                xOffsetPx = xOff,
            )
            return
        }
        val feetX = p.x + p.width * 0.5f
        val feetY = p.y + p.height * FOOT_Y_FRAC
        val onFloor = p.y >= floorY(p) - dp(4)
        val gentle = abs(vx) < dp(75) && abs(vy) < dp(160)
        val nearFlat = if (drop == HideDropTarget.NONE && activeStage && gentle) {
            findFlatLedgeNearFeet(feetX, feetY, a, dp(16).toFloat())
        } else null
        val nearSlide = if (drop == HideDropTarget.NONE && activeStage && nearFlat == null) {
            findSlideNearFeet(feetX, feetY, a, dp(20).toFloat())
        } else null

        if (nearFlat != null) {
            standingLedge = nearFlat
            p.y = (nearFlat.surfaceYAt(feetX, a) - p.height * FOOT_Y_FRAC).roundToInt().coerceIn(a.top, floorY(p))
            updateLayout()
            popups?.reposition(petRect(), a)
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd($shaken,false)", null)
            rememberSpot(p)
            if (isVirtualLedge(nearFlat.id)) {
                if (!(shaken && dragShakeReported) && !prefs.quietCompanionActive) {
                    val vLine = if (nearFlat.id == TOP_RAIL_LEDGE_ID) {
                        listOf("放回顶部跑道啦，这里视野超棒✨", "站稳啦~我在上面看着你刷手机").random()
                    } else {
                        listOf("站稳啦~", "这里视野不错", "放这儿刚刚好").random()
                    }
                    showBubbleText(vLine, 2600L)
                }
                return
            }
            val detail = "主人把你轻轻放到了屏幕中间的一条隐形落脚线上"
            MemoryStore.get(this).logEvent("drag_ledge", detail)
            recordPhysical(detail)
            val curApp = AppTracker.currentApp(this, prefs)
            val curPkg = curApp?.packageName?.takeIf { it.isNotBlank() && it != packageName } ?: lastSeenAppPkg
            val bindToApp = curPkg.isNotBlank() && !AppTracker.isLauncher(curPkg)
            val appLabel = if (bindToApp) {
                curApp?.appName?.takeIf { it.isNotBlank() } ?: AppTracker.appLabel(this, curPkg)
            } else {
                "通用"
            }
            val existingSeat = SeatStore.findForApp(prefs, if (bindToApp) curPkg else "", includeGlobal = !bindToApp)
            val alreadyThisLedge = existingSeat?.ledgeId == nearFlat.id
            if (!alreadyThisLedge && !(shaken && dragShakeReported)) {
                val prompt = if (bindToApp) {
                    "这根落脚线好舒服~ 要我以后在「${appLabel.take(8)}」都坐这里吗？"
                } else {
                    "这根落脚线好舒服~ 以后坐这里吗？"
                }
                popups?.showSpeech(
                    text = prompt,
                    durationMs = 5600L,
                    petRect = petRect(),
                    safeArea = a,
                    proactive = false,
                    ctaLabel = "🪑 以后坐这里",
                    onCtaClick = { pinCurrentSeat(forCurrentApp = bindToApp) },
                )
            } else if (!(shaken && dragShakeReported) && !prefs.quietCompanionActive) {
                triggerAiReaction("drag_move", detail, listOf("站稳啦~", "这里视野不错", "放这儿刚刚好").random())
            }
            return
        }

        if (nearSlide != null) {
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd($shaken,false)", null)
            startSlideOn(nearSlide, initialSpeed = maxOf(dp(115).toFloat(), abs(vx) * 0.5f))
            return
        }

        if (drop == HideDropTarget.NONE && activeStage && gentle && !onFloor && prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM) {
            // In Full-Screen Free Roam mode, gently placing her anywhere lets her perch right there!
            roamPerchLedge = buildLocalRoamPerch(a, feetX, feetY, wideTop = p.y <= a.top + dp(38))
            refreshActiveLedges()
            standingLedge = roamPerchLedge
            updateLayout()
            popups?.reposition(petRect(), a)
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd($shaken,false)", null)
            val nearLeft = p.x <= a.left + dp(18)
            val nearRight = p.x + p.width >= a.right - dp(18)
            if (nearLeft || nearRight) {
                val side = if (nearLeft) -1 else 1
                web?.evaluateJavascript("window.nookling&&window.nookling.leanSide&&window.nookling.leanSide($side)", null)
            }
            rememberSpot(p)
            if (!(shaken && dragShakeReported) && !prefs.quietCompanionActive) {
                showBubbleText(listOf("好呀，我就待在这儿陪你✨", "放这里刚刚好~", "视野真不错！").random(), 2400L)
            }
            return
        }

        val willFall = drop == HideDropTarget.NONE && activeStage && (!onFloor || abs(vx) > dp(60) || vy < -dp(200))
        if (prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM && willFall) {
            roamPerchLedge = null
            refreshActiveLedges()
        }
        if (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR && drop == HideDropTarget.NONE && p.y > a.top + dp(80)) {
            lastManualDownDragAt = SystemClock.uptimeMillis()
        }
        web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd($shaken,$willFall)", null)
        if (willFall) {
            // A strong deliberate downward throw lets her punch through one thin ledge below her!
            passThroughUntilY = if (vy > dp(720)) feetY + dp(85) else -1f
            startFall(vx, vy)
        }

        when (drop) {
            HideDropTarget.SEMI -> {
                performSemiHideFromDrag()
                return
            }
            HideDropTarget.PERMANENT -> {
                performPermanentHideFromDrag()
                return
            }
            HideDropTarget.NONE -> Unit
        }

        if (petStage == "float" && !willFall) rememberSpot(p)
        val detail = when {
            shaken -> "主人刚才把你拎起来晃得有点晕，然后松手了"
            willFall && !onFloor -> "主人刚才把你拎到半空就松了手，你掉到了屏幕底边"
            else -> "主人刚才把你拎起来换了个位置放好"
        }
        val fallback = when {
            shaken -> "头好晕…下次轻点嘛"
            willFall && !onFloor -> listOf("哎哟——", "摔、摔到了", "下次放稳点嘛").random()
            else -> "这位置视野不错"
        }
        val kind = if (shaken) "drag_shake" else "drag_move"
        MemoryStore.get(this).logEvent(kind, detail)
        recordPhysical(detail)
        // Shaking already got its reaction while it happened (the page reports it): not a second one on letting go.
        if (!(shaken && dragShakeReported)) triggerAiReaction(kind, detail, fallback)
    }

    // ---- her body: falling, landing, strolling ----

    /** The window's y when her actual boots (FOOT_Y_FRAC) stand cleanly on the bottom of the safe screen. */
    private fun floorY(p: WindowManager.LayoutParams): Int {
        val a = area()
        val fullBot = fullDisplayBounds().bottom
        val feetFlush = a.bottom - (p.height * FOOT_Y_FRAC).roundToInt() - dp(2)
        val maxWindowY = (fullBot - p.height).coerceAtLeast(a.top)
        return feetFlush.coerceIn(a.top, maxWindowY)
    }

    private fun startFall(vx: Float, vy: Float, keepIgnoreRamp: Boolean = false) {
        val p = params ?: return
        val cap = area().height() * 2.65f
        bodyX = p.x.toFloat()
        bodyY = p.y.toFloat()
        bodyVx = vx.coerceIn(-cap, cap)
        bodyVy = vy.coerceIn(-cap, cap)
        bounces = 0
        falling = true
        sliding = false
        walking = false
        standingLedge = null
        slidingRamp = null
        if (!keepIgnoreRamp) rampIgnoreLedgeId = ""
        lastAirJsAt = 0L
        queueFrame()
    }

    private fun startSlideOn(ramp: ScreenLedge, initialSpeed: Float) {
        val p = params ?: return
        val a = area()
        val dir = ramp.slideDir(a)
        if (dir == 0) return
        val feetX = (p.x + p.width * 0.5f).coerceIn(ramp.px1(a), ramp.px2(a))
        val sy = ramp.surfaceYAt(feetX, a)
        bodyX = (feetX - p.width * 0.5f).coerceIn(a.left.toFloat(), (a.right - p.width).toFloat().coerceAtLeast(a.left.toFloat()))
        bodyY = (sy - p.height * SLIDE_Y_FRAC).coerceIn(a.top.toFloat(), floorY(p).toFloat())
        p.x = bodyX.roundToInt()
        p.y = bodyY.roundToInt()
        updateLayout()

        falling = false
        sliding = false
        walking = false
        roaming = false
        standingLedge = null
        slidingRamp = ramp
        rampSpeed = initialSpeed.coerceIn(dp(105).toFloat(), a.height() * 0.65f)
        rampIgnoreLedgeId = ""
        passThroughUntilY = -1f
        popups?.hideActions()
        Haptics.slideStart(this)
        HerMood.set("happy", 3, "刚在屏幕上滑了一趟滑梯")

        val angleDeg = Math.toDegrees(ramp.slopeAngleRad(a).toDouble()).toFloat()
        web?.evaluateJavascript("window.nookling&&window.nookling.slide&&window.nookling.slide($dir,$angleDeg)", null)
        val now = SystemClock.uptimeMillis()
        if (now - lastSlideSayAt > 5500L) {
            lastSlideSayAt = now
            MemoryStore.get(this).logEvent("slide_ride", "顺着屏幕上的隐形滑梯开心地滑了一趟")
            recordPhysical("刚才顺着屏幕上的隐形滑梯滑了一趟")
            showBubbleText(listOf("呜呼——！", "咻——好爽！", "滑滑梯咯~", "起飞啦！").random(), 2200L)
        }
        queueFrame()
    }

    /** From the page, now and then while she stands about: stroll, run along top rail, roam the whole screen, or hop ledges! */
    fun onStrollWish() {
        if (!prefs.idleWanderEnabled || typing || prefs.quietCompanionActive || fishingActive) return
        if (petStage != "float" || dragging || falling || sliding || skating || tiltSlideDir != 0 ||
            walking || roaming || perchedOnLedge || slidingRamp != null || hangingOnIsland
        ) return
        if (!screenOn || appInFront || sensitiveHidden) return
        if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true || chatOverlay?.isOpen == true || quickReply?.isOpen == true || ledgeEditor?.isOpen == true) return
        val p = params ?: return
        val a = area()
        refreshActiveLedges()

        when (prefs.activityMode) {
            Prefs.ACTIVITY_TOP_BAR -> {
                if (performTopBarActivity(a, p)) return
            }
            Prefs.ACTIVITY_FREE_ROAM -> {
                if (performFreeRoamStep(a, p)) return
            }
            else -> Unit
        }

        // Classic mode: spontaneous fun ~14% chance to super-jump straight up and hang from the Dynamic Island!
        if (prefs.dynamicIslandEnabled && currentIslandSpec() != null && Random.nextFloat() < 0.14f) {
            if (jumpToDynamicIsland(forMusic = sentMusicPlaying)) return
        }

        // If user drew invisible ledges/slides, ~48% of the time hop playfully to another ledge or slide!
        val userLedges = activeLedges.filter { !isVirtualLedge(it.id) }
        if (userLedges.isNotEmpty() && Random.nextFloat() < 0.48f) {
            if (tryHopToAnotherLedge(force = false)) return
        }

        val curLedge = standingLedge
        val onCurrentSurface = if (curLedge != null) {
            abs((p.y + p.height * FOOT_Y_FRAC) - curLedge.surfaceYAt(p.x + p.width * 0.5f, a)) <= dp(12)
        } else {
            abs(p.y - floorY(p)) <= dp(6)
        }
        if (!onCurrentSurface) return

        startHorizontalWalkOnSurface(a, p, curLedge, allowJog = false)
    }

    private fun startHorizontalWalkOnSurface(
        a: Rect,
        p: WindowManager.LayoutParams,
        curLedge: ScreenLedge?,
        allowJog: Boolean,
    ): Boolean {
        val screenMinX = a.left.toFloat()
        val screenMaxX = (a.right - p.width).toFloat().coerceAtLeast(screenMinX)
        val minX = if (curLedge != null) {
            (curLedge.px1(a) - p.width * 0.36f).coerceIn(screenMinX, screenMaxX)
        } else screenMinX
        val maxX = if (curLedge != null) {
            (curLedge.px2(a) - p.width * 0.64f).coerceIn(minX, screenMaxX)
        } else screenMaxX
        val span = maxX - minX
        if (span < dp(32)) {
            if (curLedge != null && Random.nextFloat() < 0.55f) {
                web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
            }
            return false
        }
        var dir = if (Random.nextBoolean()) 1 else -1
        fun room(d: Int) = if (d > 0) maxX - p.x else p.x - minX
        if (room(dir) < span * 0.16f) dir = -dir
        val isJog = allowJog && room(dir) >= dp(64) && Random.nextFloat() < 0.55f
        val distFrac = if (isJog) Random.nextDouble(0.35, 0.78).toFloat() else Random.nextDouble(0.18, 0.55).toFloat()
        val dist = (span * distFrac).coerceAtMost(room(dir))
        if (dist < dp(20)) return false

        bodyX = p.x.toFloat()
        bodyY = p.y.toFloat()
        walkDir = dir
        walkMinX = minX
        walkMaxX = maxX
        walkTargetX = (bodyX + dir * dist).coerceIn(minX, maxX)
        val pace = if (isJog) 1.54f else 1.0f
        // Her walk clip covers about 0.85 m a second; jogging scales stride smoothly to match mixer.timeScale.
        walkSpeed = p.height * (0.85f * pace) / (1.45f * 1.14f)
        walkDelay = if (isJog) 0.16f else 0.28f
        walking = true
        popups?.hideActions()
        web?.evaluateJavascript("window.nookling&&window.nookling.walk&&window.nookling.walk($dir,$pace)", null)
        queueFrame()
        return true
    }

    /** Top Bar Resident Mode: runs, strolls, sits, or hangs right beneath the status bar / Dynamic Island! */
    private fun performTopBarActivity(a: Rect, p: WindowManager.LayoutParams): Boolean {
        val rail = activeLedges.firstOrNull { it.id == TOP_RAIL_LEDGE_ID } ?: return false
        val feetY = p.y + p.height * FOOT_Y_FRAC
        val onTopRail = standingLedge?.id == TOP_RAIL_LEDGE_ID ||
            abs(feetY - rail.surfaceYAt(p.x + p.width * 0.5f, a)) <= dp(16)

        if (!onTopRail) {
            // Respect a recent manual downward drag for ~22s before hopping back up to her top track
            if (SystemClock.uptimeMillis() - lastManualDownDragAt > 22_000L) {
                return hopOntoTopRail(say = false)
            }
            return false
        }
        standingLedge = rail

        // 18% chance to grab & swing on the Dynamic Island right above the top rail
        if (prefs.dynamicIslandEnabled && currentIslandSpec() != null && Random.nextFloat() < 0.18f) {
            if (jumpToDynamicIsland(forMusic = sentMusicPlaying)) return true
        }

        // 16% chance to take a cute breather right on the top edge (sit dangling legs or lean at corner)
        if (Random.nextFloat() < 0.16f) {
            val nearLeft = p.x <= a.left + dp(20)
            val nearRight = p.x + p.width >= a.right - dp(20)
            if ((nearLeft || nearRight) && Random.nextFloat() < 0.5f) {
                val side = if (nearLeft) -1 else 1
                web?.evaluateJavascript("window.nookling&&window.nookling.leanSide&&window.nookling.leanSide($side)", null)
            } else {
                web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
            }
            return true
        }

        return startHorizontalWalkOnSurface(a, p, rail, allowJog = true)
    }

    /** Full-Screen Free Roam Mode: freely walks, jogs, hops, and perches across all 4 screen edges without drawn ledges! */
    private fun performFreeRoamStep(a: Rect, p: WindowManager.LayoutParams): Boolean {
        val userLedges = activeLedges.filter { !isVirtualLedge(it.id) }
        if (userLedges.isNotEmpty() && Random.nextFloat() < 0.24f) {
            if (tryHopToAnotherLedge(force = false)) return true
        }
        if (prefs.dynamicIslandEnabled && currentIslandSpec() != null && Random.nextFloat() < 0.13f) {
            if (jumpToDynamicIsland(forMusic = sentMusicPlaying)) return true
        }
        // If already on a wide top rail perch, ~45% chance to run along the top before heading elsewhere!
        val cur = standingLedge
        if (cur != null && cur.id == ROAM_PERCH_LEDGE_ID && (cur.x2 - cur.x1) >= 0.65f && Random.nextFloat() < 0.45f) {
            if (startHorizontalWalkOnSurface(a, p, cur, allowJog = true)) return true
        }

        val minWinX = a.left
        val maxWinX = (a.right - p.width).coerceAtLeast(minWinX)
        val floor = floorY(p)
        val topWinY = (a.top + dp(4)).coerceIn(a.top, floor)
        val curCx = p.x + p.width * 0.5f
        val curCy = p.y + p.height * 0.5f
        val minTravel = hypot(a.width().toFloat(), a.height().toFloat()) * 0.18f

        var targetX = p.x
        var targetY = floor
        var leanSide = 0
        var wideTop = false
        var goFloor = false

        // Try up to 4 rolls so she genuinely travels to a fresh zone instead of twitching in place
        for (attempt in 0 until 4) {
            val roll = Random.nextFloat()
            when {
                roll < 0.26f -> {
                    // Zone A: Top rail strip (high visibility, never covers middle text)
                    wideTop = true
                    goFloor = false
                    leanSide = 0
                    val xFrac = Random.nextDouble(0.06, 0.94).toFloat()
                    targetX = (minWinX + (maxWinX - minWinX) * xFrac).roundToInt().coerceIn(minWinX, maxWinX)
                    targetY = topWinY
                }
                roll < 0.68f -> {
                    // Zone B: Left or right screen border perch (mid-upper to mid-lower, avoiding top-left back button)
                    wideTop = false
                    goFloor = false
                    val onLeft = Random.nextBoolean()
                    leanSide = if (onLeft) -1 else 1
                    targetX = if (onLeft) minWinX + dp(2) else (maxWinX - dp(2)).coerceAtLeast(minWinX)
                    val yMin = if (onLeft) 0.24 else 0.16
                    val yFrac = Random.nextDouble(yMin, 0.72).toFloat()
                    targetY = (topWinY + (floor - topWinY) * yFrac).roundToInt().coerceIn(topWinY, floor - dp(24))
                }
                roll < 0.84f -> {
                    // Zone C: Safe non-center corner perch (avoids parking dead-center over reading content)
                    wideTop = false
                    goFloor = false
                    val onLeft = Random.nextBoolean()
                    leanSide = if (onLeft) -1 else 1
                    val xFrac = if (onLeft) Random.nextDouble(0.02, 0.16).toFloat() else Random.nextDouble(0.84, 0.98).toFloat()
                    val yFrac = Random.nextDouble(0.20, 0.76).toFloat()
                    targetX = (minWinX + (maxWinX - minWinX) * xFrac).roundToInt().coerceIn(minWinX, maxWinX)
                    targetY = (topWinY + (floor - topWinY) * yFrac).roundToInt().coerceIn(topWinY, floor - dp(24))
                }
                else -> {
                    // Zone D: Bottom floor stroll
                    wideTop = false
                    goFloor = true
                    leanSide = 0
                    val xFrac = Random.nextDouble(0.06, 0.94).toFloat()
                    targetX = (minWinX + (maxWinX - minWinX) * xFrac).roundToInt().coerceIn(minWinX, maxWinX)
                    targetY = floor
                }
            }
            val dist = hypot((targetX + p.width * 0.5f) - curCx, (targetY + p.height * 0.5f) - curCy)
            if (dist >= minTravel || attempt == 3) break
        }

        val targetFeetX = targetX + p.width * 0.5f
        val targetFeetY = targetY + p.height * FOOT_Y_FRAC
        val useLeap = Random.nextFloat() < 0.46f
        if (useLeap) {
            roamPerchLedge = if (goFloor) null else buildLocalRoamPerch(a, targetFeetX, targetFeetY, wideTop = wideTop)
            roamLeanSide = leanSide
            refreshActiveLedges()
            leapTo(targetFeetX, targetFeetY)
        } else {
            roamPerchLedge = if (goFloor) null else buildLocalRoamPerch(a, targetFeetX, targetFeetY, wideTop = wideTop)
            roamLeanSide = leanSide
            val pace = if (Random.nextFloat() < 0.50f) 1.48f else 1.05f
            startRoamTo(
                targetX = targetX,
                targetY = targetY,
                action = "free_roam",
                pointSide = leanSide,
                say = "",
                appPkg = lastSeenAppPkg,
                pace = pace,
            )
        }
        return true
    }

    /**
     * Launches her along a true ballistic arc from her current spot to another invisible ledge,
     * the top entry of an invisible slide (so she rides it down!), or back down to the screen floor!
     */
    fun tryHopToAnotherLedge(force: Boolean): Boolean {
        if (petStage != "float" || dragging || falling || slidingRamp != null || hangingOnIsland || tiltSlideDir != 0) return false
        if (!screenOn || appInFront || sensitiveHidden) return false
        val p = params ?: return false
        val a = area()
        refreshActiveLedges()
        val userLedges = activeLedges.filter { !isVirtualLedge(it.id) }
        if (userLedges.isEmpty()) return false

        val others = userLedges.filter { it.id != standingLedge?.id }
        val slides = others.filter { it.isSlide }
        val targetLedge: ScreenLedge? = when {
            slides.isNotEmpty() && Random.nextFloat() < 0.55f -> slides.random()
            others.isNotEmpty() -> others.random()
            standingLedge != null && !isVirtualLedge(standingLedge?.id) -> null // jump back down to the bottom floor
            else -> userLedges.random()
        }

        val (targetFeetX, targetFeetY) = if (targetLedge == null) {
            val tx = (a.left + p.width * 0.6f + Random.nextFloat() * (a.width() - p.width * 1.2f).coerceAtLeast(10f))
            tx to (floorY(p) + p.height * FOOT_Y_FRAC)
        } else if (targetLedge.isSlide) {
            // Aim near the upper 18%..32% of the slide so she lands at the top and slides all the way down!
            val dir = targetLedge.slideDir(a)
            val frac = if (dir > 0) Random.nextDouble(0.14, 0.30).toFloat() else Random.nextDouble(0.70, 0.86).toFloat()
            val tx = targetLedge.px1(a) + (targetLedge.px2(a) - targetLedge.px1(a)) * frac
            val ty = targetLedge.surfaceYAt(tx, a)
            tx to ty
        } else {
            val pad = minOf(dp(22).toFloat(), targetLedge.lengthPx(a) * 0.2f)
            val tx = (targetLedge.px1(a) + pad) + Random.nextFloat() * (targetLedge.px2(a) - targetLedge.px1(a) - pad * 2f).coerceAtLeast(1f)
            tx to targetLedge.surfaceYAt(tx, a)
        }

        leapTo(targetFeetX, targetFeetY)
        if (force && targetLedge?.isSlide == true) {
            showBubbleText("我去滑滑梯啦~", 2000L)
        }
        return true
    }

    /** Crouch, then a ballistic arc that brings her feet down on (targetFeetX, targetFeetY), passing ledges above it. */
    private fun leapTo(targetFeetX: Float, targetFeetY: Float) {
        val p = params ?: return
        val a = area()
        val startFeetX = p.x + p.width * 0.5f
        val startFeetY = p.y + p.height * FOOT_Y_FRAC
        val g = a.height().toFloat() * 2.6f
        val lowestApex = minOf(startFeetY, targetFeetY) - dp(18)
        // Near the top of the screen there may be no room for a full hop: then just the little one.
        val minApex = minOf(a.top + p.height * FOOT_Y_FRAC + dp(8), lowestApex)
        val apexY = (minOf(startFeetY, targetFeetY) - dp(Random.nextInt(54, 108))).coerceIn(minApex, lowestApex)
        val rise = (startFeetY - apexY).coerceAtLeast(dp(18).toFloat())
        val drop = (targetFeetY - apexY).coerceAtLeast(dp(18).toFloat())
        val totalT = (sqrt(2f * rise / g) + sqrt(2f * drop / g)).coerceIn(0.32f, 1.25f)
        val vy0 = -sqrt(2f * g * rise)
        val vx0 = (targetFeetX - startFeetX) * 0.6f / (1f - exp(-0.6f * totalT)) // stepBody's air drag, made up for
        val dir = if (vx0 >= 0f) 1 else -1

        stopBody()
        popups?.hideActions()
        lastLeapAt = SystemClock.uptimeMillis()
        web?.evaluateJavascript("window.nookling&&window.nookling.jumpStart&&window.nookling.jumpStart($dir)", null)
        main.postDelayed({
            if (petStage != "float" || dragging || appInFront || !screenOn) return@postDelayed
            passThroughUntilY = targetFeetY - dp(6)
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
            startFall(vx0, vy0)
        }, 160L)
    }

    // ---- making way while the owner types ----

    /** From KeyboardWatch: how much of the bottom of the screen the keyboard covers now (0: closed). */
    private fun onKeyboardHeight(px: Int) {
        if (px >= dp(120)) { // less is only a toolbar (hardware keyboard, voice input)
            main.removeCallbacks(typingOver)
            keyboardPx = px
            keepClearOfTyping()
        } else if (keyboardPx > 0) {
            main.removeCallbacks(typingOver)
            main.postDelayed(typingOver, 320L) // going from one field to the next closes it for a moment
        }
    }

    /**
     * While the keyboard is up, whenever she has come to rest over it or over the line of text right above it, she
     * leaps to a ledge near the top and sits down there. Looks again every now and then, so it does not matter how she
     * got there: standing around, dropped, called out, woken by a message.
     */
    private fun keepClearOfTyping() {
        main.removeCallbacks(typingGuard)
        if (!typing) return
        main.postDelayed(typingGuard, TYPING_GUARD_MS)
        if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return
        if (hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true ||
            chatOverlay?.isOpen == true || ledgeEditor?.isOpen == true
        ) return
        val p = params ?: return
        val a = area()
        val clearY = fullDisplayBounds().bottom - keyboardPx - dp(72) // the text box sits right on the keyboard

        if (petStage == "peek") {
            if (p.y + p.height > clearY) startRetreat()
            return
        }
        if (petStage != "float" || pendingRunInDone != null) return
        if (dragging || falling || slidingRamp != null || hangingOnIsland || upsideDownActive) return
        if (SystemClock.uptimeMillis() - lastLeapAt < 400L) return

        val feetY = p.y + p.height * FOOT_Y_FRAC
        val onTypingLedge = standingLedge?.id == TYPING_LEDGE_ID
        val dodgeMode = prefs.typingDodgeMode

        if (onTypingLedge) {
            if (!typingSat && !sliding && !skating) {
                typingSat = true
                // Bubbles stay up for seconds, and up here this one would cover the app's back button.
                if (SystemClock.uptimeMillis() - lastTypingSayAt < 3000L) popups?.hideSpeech()
                if (typingLeanSide != 0) {
                    web?.evaluateJavascript("window.nookling&&window.nookling.leanSide&&window.nookling.leanSide($typingLeanSide)", null)
                } else {
                    web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
                }
            }
            return
        }

        // In default top-corner mode, if she is already comfortably above the keyboard + input bar, stay put!
        if (dodgeMode == Prefs.TYPING_TOP_CORNER && feetY <= clearY) {
            return
        }

        val clearYf = clearY.toFloat()
        val feetIfHigh = a.top + dp(52) + p.height * FOOT_Y_FRAC
        val feetIfTop = a.top + dp(4) + p.height * FOOT_Y_FRAC
        val minSafeFeetY = a.top + dp(4) + p.height * FOOT_Y_FRAC
        var chosenLeanSide = 0
        val ledgeY: Float = when (dodgeMode) {
            Prefs.TYPING_KEYBOARD_DESK -> {
                // Sit cleanly on the corner just above the keyboard & input bar like a little desk!
                val deskY = (fullDisplayBounds().bottom - keyboardPx - dp(60)).toFloat()
                if (deskY >= minSafeFeetY) deskY else -1f
            }
            Prefs.TYPING_SIDE_LEAN -> {
                // Lean gently against the left/right screen edge midway between title bar and keyboard.
                if (clearYf >= minSafeFeetY) {
                    val midY = ((feetIfHigh.coerceAtMost(clearYf)) * 0.45f + clearYf * 0.55f)
                        .coerceIn(minSafeFeetY, clearYf)
                    midY
                } else -1f
            }
            else -> when {
                feetIfHigh <= clearYf -> feetIfHigh
                feetIfTop <= clearYf -> feetIfTop
                else -> -1f
            }
        }
        if (ledgeY < 0f) {
            // landscape, or a tall keyboard: no room for her at all
            if (quickReply?.isOpen == true) return // leaving would close what the owner is writing to her
            typingTucked = true
            currentEdge = if (petRect().centerX() < a.centerX()) Prefs.EDGE_LEFT else Prefs.EDGE_RIGHT
            startRetreat()
            return
        }
        typingHome = p.x to p.y
        typingHomeSeatPkg = activeSeatPkg.takeIf { it.isNotBlank() || SeatStore.findGlobal(prefs) != null }
        typingRoamPerchBackup = roamPerchLedge

        // For keyboard desk mode, default toward left corner when centered so we never cover the Send button!
        val left = if (dodgeMode == Prefs.TYPING_KEYBOARD_DESK) {
            petRect().centerX() <= a.centerX() + dp(24)
        } else {
            petRect().centerX() < a.centerX()
        }
        if (dodgeMode == Prefs.TYPING_SIDE_LEAN) {
            chosenLeanSide = if (left) -1 else 1
        }
        val x0 = if (left) a.left.toFloat() else a.right - p.width * 0.8f
        fun fx(x: Float) = (x - a.left) / a.width().coerceAtLeast(1).toFloat()
        val y = ((ledgeY - a.top) / a.height().coerceAtLeast(1).toFloat()).coerceIn(0.04f, 0.96f)
        typingLedge = ScreenLedge(TYPING_LEDGE_ID, fx(x0), y, fx(x0 + p.width * 0.8f), y)
        typingLeanSide = chosenLeanSide
        typingSat = false
        refreshActiveLedges(lastSeenAppPkg)
        val targetFeetX = if (left) a.left + p.width * 0.5f else a.right - p.width * 0.5f
        leapTo(targetFeetX, ledgeY)
        val now = SystemClock.uptimeMillis()
        if (!prefs.quietCompanionActive && quickReply?.isOpen != true && (lastTypingSayAt == 0L || now - lastTypingSayAt > 10 * 60_000L)) {
            lastTypingSayAt = now
            val msg = when (dodgeMode) {
                Prefs.TYPING_KEYBOARD_DESK -> listOf("我坐键盘边角陪你打字~", "靠在输入框边上看你敲字✨", "不挡着你，我就坐这儿~").random()
                Prefs.TYPING_SIDE_LEAN -> listOf("我靠边边看你打字~", "贴着屏幕边让出位置咯✨", "靠墙等你打完字~").random()
                else -> listOf("你打字，我让让~", "让一让，别挡着你打字", "我去上面坐会儿~").random()
            }
            showBubbleText(msg, 1800L)
        }
    }

    /** The keyboard has gone: back to where she was (or back to her Favorite Seat / Top Rail cleanly!). */
    private fun onTypingOver() {
        main.removeCallbacks(typingOver)
        main.removeCallbacks(typingGuard)
        val home = typingHome
        val savedSeatPkg = typingHomeSeatPkg
        val savedRoamPerch = typingRoamPerchBackup
        val onTypingLedge = standingLedge?.id == TYPING_LEDGE_ID
        val wasLeaning = typingLeanSide != 0
        typingHome = null
        typingHomeSeatPkg = null
        typingRoamPerchBackup = null
        typingLeanSide = 0
        if (wasLeaning) {
            web?.evaluateJavascript("window.nookling&&window.nookling.clearSideLean&&window.nookling.clearSideLean()", null)
        }
        if (typingLedge != null) {
            typingLedge = null
            if (prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM && savedRoamPerch != null) {
                roamPerchLedge = savedRoamPerch
            }
            refreshActiveLedges(lastSeenAppPkg)
        }
        if (typingTucked) {
            typingTucked = false
            if (sensitiveHidden || sensitiveHidingInProgress) {
                restoreAfterSensitive = true
            } else if (prefs.shown && prefs.appearanceMode != Prefs.MODE_HIDDEN &&
                (petStage == "hidden" || petStage == "retreat")
            ) {
                // Out of sight (her own app is open, screen off) she is simply there again when it ends.
                if (!appInFront && screenOn && shouldUseDepthRunIn() && !prefs.quietCompanionActive) enterWithDepthRun() else enterFloatMode()
                if (savedSeatPkg != null || prefs.quietCompanionActive) {
                    handleAppSwitchedForSeat(lastSeenAppPkg)
                }
            }
            return
        }
        if (!onTypingLedge) return
        standingLedge = null
        val p = params ?: return
        if (petStage != "float" || dragging || falling || appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return
        val returnSeat = SeatStore.findForApp(prefs, lastSeenAppPkg, includeGlobal = prefs.quietCompanionActive)
        if (returnSeat != null) {
            val a = area()
            val resolved = SeatStore.resolve(returnSeat, activeLedges, a, p.width, p.height, FOOT_Y_FRAC, floorY(p))
            leapTo(
                resolved.x + p.width * 0.5f,
                resolved.y + p.height * FOOT_Y_FRAC,
            )
            return
        }
        if (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR) {
            if (hopOntoTopRail(say = false)) return
        }
        leapTo(
            (home?.first ?: p.x) + p.width * 0.5f,
            (home?.second ?: floorY(p)) + p.height * FOOT_Y_FRAC,
        )
    }

    /** Where to find her next time. Where she waits while the owner types is not it. */
    private fun rememberSpot(p: WindowManager.LayoutParams) {
        if (typingLedge == null) prefs.spot = p.x to p.y
    }

    /** Smoothly walks or jogs her across 2D screen coordinates to sit, point, or roam freely! */
    private fun startRoamTo(
        targetX: Int,
        targetY: Int,
        action: String,
        pointSide: Int,
        say: String,
        appPkg: String,
        pace: Float = 1.0f,
    ) {
        val p = params ?: return
        stopBody()
        main.removeCallbacks(autoLeavePerch)
        bodyX = p.x.toFloat()
        bodyY = p.y.toFloat()
        roamTargetX = targetX.toFloat()
        roamTargetY = targetY.toFloat()
        roamAction = action
        roamPointSide = pointSide
        roamSay = say
        roamStartAppPkg = appPkg
        perchedOnLedge = false

        val dx = roamTargetX - bodyX
        val dy = roamTargetY - bodyY
        val dist = hypot(dx, dy)
        if (dist < dp(16)) {
            p.x = targetX
            p.y = targetY
            updateLayout()
            arriveAtRoamSpot()
            return
        }
        val dir = if (dx >= 0f) 1 else -1
        roamSpeed = (p.height * 1.45f * pace).coerceAtLeast(dp(180).toFloat())
        roaming = true
        popups?.hideActions()
        web?.evaluateJavascript("window.nookling&&window.nookling.walk&&window.nookling.walk($dir,$pace)", null)
        queueFrame()
    }

    private fun arriveAtRoamSpot() {
        val p = params ?: return
        roaming = false
        val action = roamAction
        val side = roamPointSide
        val say = roamSay
        roamAction = ""
        roamSay = ""

        val offFloor = p.y < floorY(p) - dp(10)
        if (action == "free_roam") {
            perchedOnLedge = false
            val a = area()
            if (offFloor) {
                if (roamPerchLedge == null) {
                    roamPerchLedge = buildLocalRoamPerch(a, p.x + p.width * 0.5f, p.y + p.height * FOOT_Y_FRAC, wideTop = p.y <= a.top + dp(38))
                }
                refreshActiveLedges()
                standingLedge = roamPerchLedge
            } else {
                roamPerchLedge = null
                refreshActiveLedges()
                standingLedge = null
            }
            when {
                side != 0 && Random.nextFloat() < 0.55f ->
                    web?.evaluateJavascript("window.nookling&&window.nookling.leanSide&&window.nookling.leanSide($side)", null)
                offFloor && Random.nextFloat() < 0.48f ->
                    web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
                else ->
                    web?.evaluateJavascript("window.nookling&&window.nookling.walkEnd&&window.nookling.walkEnd()", null)
            }
            rememberSpot(p)
            return
        }

        perchedOnLedge = (action == "sit_on") || offFloor

        when (action) {
            "sit_on" -> web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
            "point_at" -> web?.evaluateJavascript("window.nookling&&window.nookling.pointAt&&window.nookling.pointAt($side)", null)
            else -> web?.evaluateJavascript("window.nookling&&window.nookling.walkEnd&&window.nookling.walkEnd()", null)
        }
        if (say.isNotBlank()) {
            showBubbleText(say, 12_000L, proactive = true)
        }
        if (perchedOnLedge) {
            main.removeCallbacks(autoLeavePerch)
            main.postDelayed(autoLeavePerch, 28_000L)
        } else {
            rememberSpot(p)
        }
    }

    private fun stopRoam(clearVisual: Boolean) {
        main.removeCallbacks(autoLeavePerch)
        if (roaming) {
            roaming = false
            roamAction = ""
            roamSay = ""
            if (clearVisual) web?.evaluateJavascript("window.nookling&&window.nookling.walkEnd&&window.nookling.walkEnd()", null)
        }
        if (perchedOnLedge && clearVisual) {
            perchedOnLedge = false
            web?.evaluateJavascript("window.nookling&&window.nookling.clearLedge&&window.nookling.clearLedge()", null)
        }
    }

    private fun leavePerchToFloor() {
        main.removeCallbacks(autoLeavePerch)
        val wasPerched = perchedOnLedge
        stopRoam(clearVisual = true)
        val p = params ?: return
        if (wasPerched && petStage == "float" && !dragging && p.y < floorY(p) - dp(8)) {
            web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
            startFall(0f, -dp(70).toFloat())
        }
    }

    private fun stopWalk(tellPage: Boolean) {
        if (!walking) return
        walking = false
        params?.let { rememberSpot(it) }
        if (tellPage) web?.evaluateJavascript("window.nookling&&window.nookling.walkEnd&&window.nookling.walkEnd()", null)
    }

    /** Stop every move where she is (caught, hidden, sent somewhere else). */
    private fun stopBody() {
        val wasWalking = walking || roaming
        val wasFalling = falling
        val wasSlide = slidingRamp != null
        val wasSkating = skating
        val wasTiltSlide = tiltSlideDir != 0
        main.removeCallbacks(autoLeavePerch)
        main.removeCallbacks(autoDropFromIsland)
        falling = false
        sliding = false
        skating = false
        skateDir = 0
        tiltSlideDir = 0
        tiltAtWall = false
        walking = false
        roaming = false
        perchedOnLedge = false
        slidingRamp = null
        islandGrabTarget = null
        if (hangingOnIsland) {
            hangingOnIsland = false
            islandMusicMode = false
        }
        roamAction = ""
        roamSay = ""
        if (wasSlide) web?.evaluateJavascript("window.nookling&&window.nookling.slideEnd&&window.nookling.slideEnd(false)", null)
        if (wasTiltSlide) web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide(0,0,false)", null)
        if (wasSkating) web?.evaluateJavascript("window.nookling&&window.nookling.skateEnd&&window.nookling.skateEnd()", null)
        if (wasWalking) web?.evaluateJavascript("window.nookling&&window.nookling.walkEnd&&window.nookling.walkEnd()", null)
        if (wasFalling) web?.evaluateJavascript("window.nookling&&window.nookling.land&&window.nookling.land(0)", null)
        choreographer.removeFrameCallback(frameCb)
        frameQueued = false
        lastFrameNs = 0L
    }

    private fun queueFrame() {
        if (frameQueued) return
        frameQueued = true
        choreographer.postFrameCallback(frameCb)
    }

    private fun stepBody(now: Long) {
        frameQueued = false
        val p = params ?: return
        if (!falling && !sliding && !skating && tiltSlideDir == 0 && !walking && !roaming && slidingRamp == null) {
            lastFrameNs = 0L
            return
        }
        val dt = if (lastFrameNs == 0L) 1f / 60f else ((now - lastFrameNs) / 1e9f).coerceIn(0f, 0.05f)
        lastFrameNs = now
        val a = area()
        val minX = a.left.toFloat()
        val maxX = (a.right - p.width).toFloat().coerceAtLeast(minX)
        val top = a.top.toFloat()
        val floor = floorY(p).toFloat()
        val h = a.height().toFloat()

        val ramp = slidingRamp
        if (ramp != null) {
            val ang = ramp.slopeAngleRad(a)
            val dir = ramp.slideDir(a)
            val sinA = abs(sin(ang)).coerceAtLeast(0.22f)
            val cosA = abs(cos(ang)).coerceAtLeast(0.42f)
            rampSpeed = (rampSpeed + h * 1.35f * sinA * dt).coerceAtMost(h * 0.85f)
            val curFeetX = bodyX + p.width * 0.5f
            val nextFeetX = curFeetX + dir * cosA * rampSpeed * dt
            val hitEnd = (dir > 0 && nextFeetX >= ramp.px2(a)) ||
                (dir < 0 && nextFeetX <= ramp.px1(a)) ||
                (nextFeetX - p.width * 0.5f <= minX && dir < 0) ||
                (nextFeetX - p.width * 0.5f >= maxX && dir > 0)

            if (hitEnd) {
                val endFeetX = nextFeetX.coerceIn(ramp.px1(a), ramp.px2(a))
                bodyX = (endFeetX - p.width * 0.5f).coerceIn(minX, maxX)
                bodyY = (ramp.surfaceYAt(endFeetX, a) - p.height * SLIDE_Y_FRAC).coerceIn(top, floor)
                p.x = bodyX.roundToInt()
                p.y = bodyY.roundToInt()
                updateLayout()
                val exitVx = dir * cosA * rampSpeed * 0.72f
                val exitVy = sinA * rampSpeed * 0.42f
                rampIgnoreLedgeId = ramp.id
                slidingRamp = null
                web?.evaluateJavascript("window.nookling&&window.nookling.slideEnd&&window.nookling.slideEnd(true)", null)
                startFall(exitVx, exitVy, keepIgnoreRamp = true)
                return
            } else {
                bodyX = (nextFeetX - p.width * 0.5f).coerceIn(minX, maxX)
                bodyY = (ramp.surfaceYAt(nextFeetX, a) - p.height * SLIDE_Y_FRAC).coerceIn(top, floor)
            }
        } else if (falling) {
            val prevFeetY = bodyY + p.height * FOOT_Y_FRAC
            bodyVy += h * 2.6f * dt // a fall from the top of the screen takes a bit under a second
            bodyVx *= exp(-0.6f * dt)
            bodyX += bodyVx * dt
            bodyY += bodyVy * dt
            if (bodyX < minX) { bodyX = minX; bodyVx = -bodyVx * 0.35f }
            if (bodyX > maxX) { bodyX = maxX; bodyVx = -bodyVx * 0.35f }

            // Dynamic Island super-jump snatch! Allow rising above status bar right up to pill bottom!
            val grabTarget = islandGrabTarget
            if (grabTarget != null) {
                if (bodyY <= islandGrabWindowY + dp(18) || (bodyVy >= -dp(45) && bodyY <= islandGrabWindowY + dp(96))) {
                    val catchSpec = grabTarget
                    val catchMusic = islandMusicMode
                    val catchImp = (bodyVx / dp(280).toFloat()).coerceIn(-1.8f, 1.8f)
                    attachToDynamicIsland(
                        spec = catchSpec,
                        via = if (catchMusic) "music" else "jump",
                        musicMode = catchMusic,
                        initialImpulse = catchImp,
                    )
                    return
                }
            } else if (bodyY < top) {
                val ceilTop = if (prefs.activityMode == Prefs.ACTIVITY_TOP_BAR || prefs.activityMode == Prefs.ACTIVITY_FREE_ROAM) {
                    (top - dp(14)).coerceAtLeast(fullDisplayBounds().top.toFloat())
                } else top
                if (bodyY < ceilTop) {
                    bodyY = ceilTop
                    bodyVy = 0f // bonk
                }
            }

            // One-way platform & slide collision (only catches while descending: bodyVy >= 0!)
            val nextFeetX = bodyX + p.width * 0.5f
            val nextFeetY = bodyY + p.height * FOOT_Y_FRAC
            val hitLedge = if (bodyVy >= 0f && activeLedges.isNotEmpty()) {
                activeLedges
                    .asSequence()
                    .filter { it.id != rampIgnoreLedgeId && it.containsX(nextFeetX, a, padPx = p.width * 0.14f) }
                    .map { it to it.surfaceYAt(nextFeetX, a) }
                    .filter { (_, sy) -> sy >= passThroughUntilY && prevFeetY <= sy + dp(14) && nextFeetY >= sy - dp(2) }
                    .minByOrNull { (_, sy) -> sy }
                    ?.first
            } else null

            if (hitLedge != null) {
                val sy = hitLedge.surfaceYAt(nextFeetX, a)
                val yFrac = if (hitLedge.isSlide) SLIDE_Y_FRAC else FOOT_Y_FRAC
                bodyY = (sy - p.height * yFrac).coerceIn(top, floor)
                rampIgnoreLedgeId = ""
                passThroughUntilY = -1f
                if (hitLedge.isSlide) {
                    p.x = bodyX.roundToInt()
                    p.y = bodyY.roundToInt()
                    updateLayout()
                    startSlideOn(hitLedge, initialSpeed = maxOf(dp(115).toFloat(), abs(bodyVx) * 0.55f + bodyVy * 0.32f))
                    return
                } else {
                    standingLedge = hitLedge
                    if (bounces == 0) {
                        val impact = (bodyVy / (h * 2.0f)).coerceIn(0f, 1f)
                        if (!typing) Haptics.land(this, impact)
                        web?.evaluateJavascript("window.nookling&&window.nookling.land&&window.nookling.land($impact)", null)
                        if (impact > 0.6f) HerMood.set("surprised", 1, "刚从半空落到了隐形落脚线上")
                    }
                    if (bodyVy > h * 0.6f && bounces < 1) {
                        bodyVy = -bodyVy * 0.18f
                        bounces++
                    } else {
                        bodyVy = 0f
                        falling = false
                        val stickyVirtual = (hitLedge.id == ROAM_PERCH_LEDGE_ID || hitLedge.id == TYPING_LEDGE_ID)
                        sliding = !stickyVirtual && abs(bodyVx) > dp(40)
                        if (stickyVirtual) bodyVx = 0f
                        if (hitLedge.id == ROAM_PERCH_LEDGE_ID) {
                            val lean = roamLeanSide
                            roamLeanSide = 0
                            main.postDelayed({
                                if (petStage == "float" && !dragging && !falling && !walking && !roaming && standingLedge?.id == ROAM_PERCH_LEDGE_ID) {
                                    when {
                                        lean != 0 && Random.nextFloat() < 0.55f ->
                                            web?.evaluateJavascript("window.nookling&&window.nookling.leanSide&&window.nookling.leanSide($lean)", null)
                                        Random.nextFloat() < 0.45f ->
                                            web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
                                    }
                                }
                            }, 280L)
                        }
                    }
                }
            } else if (bodyY >= floor) {
                bodyY = floor
                standingLedge = null
                rampIgnoreLedgeId = ""
                passThroughUntilY = -1f
                if (bounces == 0) {
                    val impact = (bodyVy / (h * 2.0f)).coerceIn(0f, 1f)
                    Haptics.land(this, impact)
                    web?.evaluateJavascript("window.nookling&&window.nookling.land&&window.nookling.land($impact)", null)
                    if (impact > 0.6f) HerMood.set("surprised", 1, "刚从半空摔到了屏幕底下")
                }
                if (bodyVy > h * 0.6f && bounces < 1) {
                    bodyVy = -bodyVy * 0.18f // one small hop
                    bounces++
                } else {
                    bodyVy = 0f
                    falling = false
                    sliding = abs(bodyVx) > dp(40)
                }
            } else if (bounces == 0 && SystemClock.uptimeMillis() - lastAirJsAt > 60L) { // not on the little hop
                lastAirJsAt = SystemClock.uptimeMillis()
                val dir = (bodyVx / (h * 0.5f)).coerceIn(-1f, 1f)
                web?.evaluateJavascript("window.nookling&&window.nookling.air&&window.nookling.air($dir)", null)
            }
        } else if (tiltSlideDir != 0) {
            // Continuous phone-tilt gravity slide across floor/ledge + edge wall-brace!
            val dir = tiltSlideDir
            val gAccel = a.width().toFloat() * 3.1f * liveTiltX
            bodyVx += gAccel * dt
            bodyVx *= exp(-2.2f * dt)
            val maxV = dp(560).toFloat()
            bodyVx = bodyVx.coerceIn(-maxV, maxV)
            bodyX += bodyVx * dt

            val curLedge = standingLedge
            if (curLedge != null && !curLedge.containsX(bodyX + p.width * 0.5f, a, padPx = p.width * 0.14f)) {
                // Slid past the end of an invisible ledge -> tumble cleanly off into gravity fall!
                tiltSlideDir = 0
                tiltAtWall = false
                standingLedge = null
                web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide(0,0,false)", null)
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(bodyVx * 0.85f, dp(30).toFloat())
                return
            }

            val hitLeft = bodyX <= minX && dir < 0
            val hitRight = bodyX >= maxX && dir > 0
            val nowAtWall = hitLeft || hitRight
            bodyX = bodyX.coerceIn(minX, maxX)
            if (nowAtWall) bodyVx = 0f

            val nowUp = SystemClock.uptimeMillis()
            val speedNorm = if (nowAtWall) 0.4f else (abs(bodyVx) / dp(460).toFloat()).coerceIn(0.35f, 1f)
            if (nowAtWall != tiltAtWall) {
                tiltAtWall = nowAtWall
                lastTiltSlideJsAt = nowUp
                if (nowAtWall) {
                    Haptics.land(this, 0.34f)
                    if (nowUp - lastTiltWallBubbleAt > 18_000L && nowUp - lastTiltBubbleAt > 2500L) {
                        lastTiltWallBubbleAt = nowUp
                        showBubbleText(listOf("哎哟撞到屏幕边啦！", "顶住边边停住啦~").random(), 2000L)
                    }
                }
                web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide($dir,$speedNorm,$nowAtWall)", null)
            } else if (nowUp - lastTiltSlideJsAt >= 95L) {
                lastTiltSlideJsAt = nowUp
                web?.evaluateJavascript("window.nookling&&window.nookling.setTiltSlide&&window.nookling.setTiltSlide($dir,$speedNorm,$nowAtWall)", null)
            }
        } else if (skating) {
            // Silky ice-skating glide following horizontal left/right screen swipes!
            bodyVx *= exp(-2.55f * dt)
            val curLedge = standingLedge
            val skateMinX = if (curLedge != null && !curLedge.isSlide) {
                (curLedge.px1(a) - p.width * 0.36f).coerceIn(minX, maxX)
            } else minX
            val skateMaxX = if (curLedge != null && !curLedge.isSlide) {
                (curLedge.px2(a) - p.width * 0.64f).coerceIn(skateMinX, maxX)
            } else maxX
            bodyX += bodyVx * dt
            if (bodyX <= skateMinX) {
                bodyX = skateMinX
                bodyVx = 0f
            } else if (bodyX >= skateMaxX) {
                bodyX = skateMaxX
                bodyVx = 0f
            }
            val nowUp = SystemClock.uptimeMillis()
            if (abs(bodyVx) < dp(24)) {
                skating = false
                skateDir = 0
                bodyVx = 0f
                web?.evaluateJavascript("window.nookling&&window.nookling.skateEnd&&window.nookling.skateEnd()", null)
            } else if (nowUp - lastSkateJsAt >= 90L) {
                lastSkateJsAt = nowUp
                val dir = if (bodyVx >= 0f) 1 else -1
                val speedNorm = (abs(bodyVx) / dp(540).toFloat()).coerceIn(0.28f, 1f)
                web?.evaluateJavascript("window.nookling&&window.nookling.onSkate&&window.nookling.onSkate($dir,$speedNorm)", null)
            }
        } else if (sliding) {
            bodyVx *= exp(-6f * dt)
            bodyX = (bodyX + bodyVx * dt).coerceIn(minX, maxX)
            val curLedge = standingLedge
            if (curLedge != null && !curLedge.containsX(bodyX + p.width * 0.5f, a, padPx = p.width * 0.14f)) {
                // Skidded past the edge of the invisible ledge -> tumble off!
                sliding = false
                standingLedge = null
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(bodyVx * 0.85f, dp(30).toFloat())
                return
            }
            if (abs(bodyVx) < dp(20)) sliding = false
        }

        if (walking) {
            if (walkDelay > 0f) walkDelay -= dt
            else {
                val boundMin = if (standingLedge != null) walkMinX else minX
                val boundMax = if (standingLedge != null) walkMaxX else maxX
                bodyX += walkDir * walkSpeed * dt
                val arrived = if (walkDir > 0) bodyX >= walkTargetX else bodyX <= walkTargetX
                if (arrived || bodyX <= boundMin || bodyX >= boundMax) {
                    bodyX = bodyX.coerceIn(boundMin, boundMax)
                    p.x = bodyX.roundToInt()
                    stopWalk(tellPage = true)
                    if (standingLedge != null && Random.nextFloat() < 0.35f) {
                        web?.evaluateJavascript("window.nookling&&window.nookling.sitOnSpot&&window.nookling.sitOnSpot()", null)
                    }
                }
            }
        }

        if (roaming) {
            val dx = roamTargetX - bodyX
            val dy = roamTargetY - bodyY
            val dist = hypot(dx, dy)
            val step = roamSpeed * dt
            if (dist <= step || dist < 4f) {
                bodyX = roamTargetX.coerceIn(minX, maxX)
                bodyY = roamTargetY.coerceIn(top, floor)
                p.x = bodyX.roundToInt()
                p.y = bodyY.roundToInt()
                updateLayout()
                popups?.reposition(petRect(), area())
                arriveAtRoamSpot()
                lastFrameNs = 0L
                return
            } else {
                bodyX = (bodyX + dx / dist * step).coerceIn(minX, maxX)
                bodyY = (bodyY + dy / dist * step).coerceIn(top, floor)
            }
        }

        p.x = bodyX.roundToInt()
        p.y = bodyY.roundToInt()
        updateLayout()
        popups?.reposition(petRect(), area())

        if (falling || sliding || skating || tiltSlideDir != 0 || walking || roaming || slidingRamp != null) queueFrame()
        else {
            lastFrameNs = 0L
            if (petStage == "float" && !perchedOnLedge) rememberSpot(p)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    main.removeCallbacks(watchTicker)
                    recentWatchNotes.clear()
                    lastWatchFrameHash = null
                    unregisterMotionSensor()
                    popups?.hideAll()
                    bubbles?.dismiss()
                    edgeHideZone?.hide()
                    islandSnap?.hide()
                    clearIslandHangState(notifyJs = false)
                    edgeKnock?.hide()
                    ledgeGuide?.dismissNow()
                    ledgeEditor?.close()
                    cancelHideAndSeek(restoreFloat = false)
                    miniGames?.dismiss(notifyClosed = false)
                    snackToss?.dismiss(notifyClosed = false)
                    knockSignal?.dismiss()
                    glassTouch?.dismiss()
                    stopFishing(notifyJs = false)
                    pendingGameInvite = null
                    quickReply?.dismiss()
                    chatOverlay?.dismiss()
                    focusLock?.dismiss()
                    launcherLingerSince = 0L
                    applyWindowVisibility()
                    web?.pauseTimers()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    val nowUp = SystemClock.uptimeMillis()
                    lastActivityAt = nowUp
                    screenSessionStartAt = nowUp
                    launcherLingerSince = 0L
                    web?.resumeTimers()
                    applyWindowVisibility()
                    scheduleNextWatch()
                    syncFocusLockWatch()
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    onChargerPluggedIn()
                }
            }
        }
    }

    // ---- long-press menu ----

    fun showMenu() {
        val now = SystemClock.uptimeMillis()
        if (now - lastMenu < MENU_AGAIN) return
        lastMenu = now
        val anchor = root ?: return
        popups?.hideAll()
        try {
            val popup = PopupMenu(ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Light), anchor, Gravity.END)
            val m = popup.menu
            if (prefs.eyeEnabled) {
                m.add(0, MENU_EYE, 0, "👁️ 看看屏幕")
                m.add(0, MENU_WATCH_NOW, 1, "👀 立刻陪刷瞄一眼")
                m.add(0, MENU_TOGGLE_WATCH, 2, if (prefs.activeWatchEnabled) "⏸️ 暂停主动陪刷" else "▶️ 开启主动陪刷")
                m.add(0, MENU_SCREEN_INTERACT, 3, "🏃 看屏定位互动")
            }
            m.add(0, MENU_EDIT_LEDGES, 4, "✏️ 画隐形落脚线 / 滑梯")
            m.add(0, MENU_HOP_LEDGE, 5, "🦘 跳去台阶 / 滑滑梯")
            if (prefs.dynamicIslandEnabled) {
                m.add(0, MENU_ISLAND_HANG, 6, if (hangingOnIsland) "🪂 从灵动岛松手跳下来" else "🐒 跳去抓灵动岛荡秋千")
                m.add(0, MENU_ISLAND_PEEK, 7, "🕳️ 从灵动岛探个头")
            }
            m.add(0, MENU_CHAT, 8, "💬 聊聊")
            m.add(
                0,
                MENU_QUIET_COMPANION,
                9,
                if (prefs.quietCompanionActive) "🔔 安静陪伴中（换场景 / 退出）" else "🤫 安静陪伴与专属座位",
            )
            if (standingLedge != null && !standingLedge!!.isSlide) {
                m.add(0, MENU_PIN_SEAT, 10, "🪑 以后坐这里（设为专属座位）")
            }
            m.add(0, MENU_GAMES, 11, "🎮 玩小游戏（6款互动玩法）")
            m.add(0, MENU_FISHING, 11, if (fishingActive) "🎣 收杆停止钓鱼" else "🎣 去高台钓鱼")
            m.add(0, MENU_GLASS_INTERACT, 11, "✋ 玻璃互动（贴手/击掌/靠靠/暗号/盖毯）")
            m.add(0, MENU_CLEAN_BG, 12, "🧹 魔法扫把清理后台")
            m.add(0, MENU_PROACTIVE_CHAT, 11, "敲屏发气泡聊一句")
            m.add(0, MENU_DECIDE, 11, "✨ 让她自己决定做点啥")
            m.add(0, MENU_STRETCH, 12, "🙆‍♀️ 伸个懒腰打哈欠")
            m.add(0, MENU_BUBBLE, 13, "🫧 吹个泡泡")
            m.add(0, MENU_PEEK, 14, "换条边探个头")
            val nextModelId = Prefs.nextModelId(prefs.characterModel)
            val nextModelLabel = "✨ 切换造型 → ${Prefs.modelDisplayName(nextModelId)}"
            val nextStyleId = Prefs.nextRenderStyle(prefs.renderStyle)
            val nextStyleLabel = "🎨 切换画风 → ${Prefs.renderStyleDisplayName(nextStyleId)}"
            m.add(0, MENU_SWITCH_MODEL, 15, nextModelLabel)
            m.add(0, MENU_SWITCH_STYLE, 16, nextStyleLabel)
            m.add(0, MENU_ROOM, 17, "🏠 回两层小家")
            m.add(0, MENU_MEMORY, 18, "📝 她的记忆")
            m.add(0, MENU_DND, 19, "🤫 一小时内先别打扰")
            m.add(0, MENU_HIDE_SEMI, 20, "🫣 半隐藏（偶尔探头）")
            m.add(0, MENU_HIDE_PERM, 21, "🏠 永久隐藏（回屋）")
            m.add(0, MENU_SETTINGS, 22, "⚙️ 设置")
            m.add(0, MENU_QUIT, 23, "退出陪伴服务")
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_EYE -> triggerEyeLook()
                    MENU_WATCH_NOW -> runActiveScreenWatch(forceSpeak = true)
                    MENU_TOGGLE_WATCH -> toggleActiveWatchFromUi()
                    MENU_SCREEN_INTERACT -> triggerVisualGroundingInteract(manual = true)
                    MENU_EDIT_LEDGES -> openLedgeEditor()
                    MENU_HOP_LEDGE -> {
                        if (!tryHopToAnotherLedge(force = true)) {
                            showBubbleText("还没画落脚线呢，长按我点「画隐形落脚线」试试~", 3800L)
                        }
                    }
                    MENU_ISLAND_HANG -> {
                        if (hangingOnIsland) {
                            dropFromDynamicIsland("manual")
                        } else if (!jumpToDynamicIsland(forMusic = sentMusicPlaying)) {
                            showBubbleText("先去设置里打开「灵动岛游乐场」试试吧~", 3400L)
                        }
                    }
                    MENU_ISLAND_PEEK -> triggerIslandPeekNow()
                    MENU_CHAT -> openChatOverlay()
                    MENU_QUIET_COMPANION -> openQuietCompanionSheet()
                    MENU_PIN_SEAT -> {
                        val curApp = AppTracker.currentApp(this, prefs)
                        val curPkg = curApp?.packageName?.takeIf { it.isNotBlank() && it != packageName } ?: lastSeenAppPkg
                        pinCurrentSeat(forCurrentApp = curPkg.isNotBlank() && !AppTracker.isLauncher(curPkg))
                    }
                    MENU_GAMES -> openMiniGameHub()
                    MENU_FISHING -> if (fishingActive) stopFishing(notifyJs = true, sayBye = true) else startHighLedgeFishing(autoIdle = false)
                    MENU_GLASS_INTERACT -> showGlassInteractMenu()
                    MENU_CLEAN_BG -> triggerBackgroundClean()
                    MENU_PROACTIVE_CHAT -> triggerProactiveBubbleChat()
                    MENU_DECIDE -> runAutonomousTurn(forceAct = true)
                    MENU_STRETCH -> {
                        if (petStage == "hidden") enterFloatMode()
                        jsPerform("stretch_yawn")
                        showBubbleText(listOf("唔嗯——伸个大懒腰~", "哈欠…有点舒服", "嘶——拉拉筋~").random(), 3800L)
                    }
                    MENU_BUBBLE -> {
                        launchBubbles("")
                        onPhysicalEvent("blow_bubbles")
                    }
                    MENU_PEEK -> triggerPeekNow()
                    MENU_SWITCH_MODEL -> {
                        val next = Prefs.nextModelId(prefs.characterModel)
                        prefs.characterModel = next
                        Toast.makeText(this, "正在换装：${Prefs.modelDisplayName(next)} ✨", Toast.LENGTH_SHORT).show()
                        reopen()
                    }
                    MENU_SWITCH_STYLE -> {
                        val next = Prefs.nextRenderStyle(prefs.renderStyle)
                        prefs.renderStyle = next
                        val label = Prefs.renderStyleDisplayName(next)
                        Toast.makeText(this, "已切换画风：$label", Toast.LENGTH_SHORT).show()
                        reopen()
                    }
                    MENU_ROOM -> openHome()
                    MENU_MEMORY -> {
                        popups?.hideAll()
                        cancelHideAndSeek(restoreFloat = false)
                        miniGames?.dismiss(notifyClosed = false)
                        snackToss?.dismiss(notifyClosed = false)
                        quickReply?.dismiss()
                        chatOverlay?.dismiss()
                        open(MemoryActivity::class.java)
                    }
                    MENU_DND -> {
                        prefs.dndUntilMs = System.currentTimeMillis() + 3600_000L
                        Toast.makeText(this, "好，这一小时先不打扰你", Toast.LENGTH_SHORT).show()
                        startRetreat()
                    }
                    MENU_HIDE_SEMI -> performSemiHideFromDrag()
                    MENU_HIDE_PERM -> performPermanentHideFromDrag()
                    MENU_SETTINGS -> open(SettingsActivity::class.java)
                    MENU_QUIT -> {
                        prefs.shown = true
                        stopSelf()
                    }
                }
                true
            }
            popup.show()
        } catch (e: Exception) {
            Log.w(TAG, "menu failed, opening settings", e)
            open(SettingsActivity::class.java)
        }
    }

    // ---- Silent Companion Mode & Per-App Favorite Seats ("无声陪伴与专属座位") ----

    fun openQuietCompanionSheet() {
        if (!screenOn) return
        lastActivityAt = SystemClock.uptimeMillis()
        main.removeCallbacks(autoRetreat)
        popups?.hideAll()
        quickReply?.dismiss()
        chatOverlay?.dismiss()
        miniGames?.dismiss(notifyClosed = false)
        if (petStage == "hidden" || petStage == "peek" || petStage == "retreat") {
            enterFloatMode()
        }
        quietOverlay?.open { buildQuietSheetState() }
    }

    private fun buildQuietSheetState(): QuietCompanionOverlay.SheetState {
        val curApp = AppTracker.currentApp(this, prefs)
        val pkg = curApp?.packageName?.takeIf { it.isNotBlank() && it != packageName } ?: lastSeenAppPkg
        val label = if (pkg.isNotBlank() && !AppTracker.isLauncher(pkg)) {
            curApp?.appName?.takeIf { it.isNotBlank() } ?: AppTracker.appLabel(this, pkg)
        } else {
            "桌面"
        }
        return QuietCompanionOverlay.SheetState(
            quietActive = prefs.quietCompanionActive,
            currentSceneId = SeatStore.normalizeScene(prefs.quietCompanionScene),
            onFlatLedge = standingLedge != null && !standingLedge!!.isSlide,
            currentAppPkg = pkg,
            currentAppLabel = label,
            activeSeatPkg = activeSeatPkg,
            savedSeats = SeatStore.load(prefs),
        )
    }

    fun enterQuietCompanion(sceneId: String? = null, speakFeedback: Boolean = true) {
        val cleanScene = SeatStore.normalizeScene(sceneId ?: prefs.quietCompanionScene)
        prefs.quietCompanionActive = true
        prefs.quietCompanionScene = cleanScene
        pendingGameInvite = null
        if (fishingActive) stopFishing(notifyJs = true)
        main.removeCallbacks(autoRetreat)
        if (petStage == "hidden" || petStage == "peek" || petStage == "retreat") {
            enterFloatMode()
        } else {
            stopWalk(tellPage = false)
            stopRoam(clearVisual = true)
            if (hangingOnIsland) {
                clearIslandHangState(notifyJs = true)
            }
        }
        syncQuietCompanionToJs()
        syncPrivacyWatch()
        updateNote()
        if (speakFeedback && screenOn && !appInFront && !sensitiveHidden) {
            val spec = SeatStore.sceneById(cleanScene)
            showBubbleText(spec.enterLine, 3400L, proactive = false)
        }
    }

    fun exitQuietCompanion(speakFeedback: Boolean = true) {
        val wasActive = prefs.quietCompanionActive
        prefs.quietCompanionActive = false
        // Reset ALL proactive clocks forward so ZERO suppressed notifications/comments/game invites ever back-send!
        val nowUp = SystemClock.uptimeMillis()
        lastActivityAt = nowUp
        lastWatchSpokeAt = nowUp
        lastGameInviteAt = nowUp
        pendingGameInvite = null
        scheduleNextAutonomous()
        syncQuietCompanionToJs()
        syncPrivacyWatch()
        updateNote()
        if (wasActive && speakFeedback && screenOn && !appInFront && !sensitiveHidden && petStage != "hidden") {
            Haptics.gameTap(this)
            showBubbleText("好呀，退出安静陪伴啦~ 有什么新鲜事随时聊", 3000L, proactive = false)
        }
    }

    private fun syncQuietCompanionToJs() {
        if (!pageReady) return
        val active = prefs.quietCompanionActive
        val sceneQ = JSONObject.quote(SeatStore.normalizeScene(prefs.quietCompanionScene))
        web?.evaluateJavascript(
            "window.nookling&&window.nookling.setQuietCompanion&&window.nookling.setQuietCompanion($active,$sceneQ)",
            null,
        )
    }

    /** Handles natural-language quiet triggers ("陪我一会儿", "并排看书", "不用安静了") offline with ZERO API calls. */
    private fun handleQuietChatIntent(text: String): String? {
        val intent = SeatStore.detectQuietIntent(text, prefs.quietCompanionActive) ?: return null
        val (enter, requestedScene) = intent
        val store = MemoryStore.get(this)
        val appName = AppTracker.currentApp(this, prefs)?.appName ?: ""
        store.addMessage("user", text, appName, false)
        return if (enter) {
            val sceneId = SeatStore.normalizeScene(requestedScene ?: prefs.quietCompanionScene)
            enterQuietCompanion(sceneId, speakFeedback = false)
            val reply = SeatStore.sceneById(sceneId).enterLine
            store.addMessage("assistant", reply, appName, false)
            Haptics.gameTap(this)
            SoundFx.equip(this)
            reply
        } else {
            exitQuietCompanion(speakFeedback = false)
            val reply = "好呀，那我恢复正常陪你聊天啦~ 刚才有啥想聊的吗？"
            store.addMessage("assistant", reply, appName, false)
            Haptics.gameTap(this)
            reply
        }
    }

    /** Pins her current flat ledge (or safe floor position) as a per-app or global Favorite Seat. */
    private fun pinCurrentSeat(forCurrentApp: Boolean) {
        val p = params ?: return
        val a = area()
        val curApp = AppTracker.currentApp(this, prefs)
        val pkg = if (forCurrentApp) {
            (curApp?.packageName?.takeIf { it.isNotBlank() && it != packageName } ?: lastSeenAppPkg)
                .takeIf { !AppTracker.isLauncher(it) } ?: ""
        } else {
            ""
        }
        val label = if (pkg.isBlank()) {
            "通用座位"
        } else {
            curApp?.appName?.takeIf { it.isNotBlank() } ?: AppTracker.appLabel(this, pkg)
        }
        val flatLedge = standingLedge?.takeIf { !it.isSlide && it.id != TYPING_LEDGE_ID }
        val feetX = p.x + p.width * 0.5f
        val feetY = p.y + p.height * FOOT_Y_FRAC
        val normX = ((feetX - a.left) / a.width().coerceAtLeast(1)).coerceIn(0.04f, 0.96f)
        val normY = ((feetY - a.top) / a.height().coerceAtLeast(1)).coerceIn(0.08f, 0.98f)
        val sceneId = SeatStore.normalizeScene(prefs.quietCompanionScene)

        SeatStore.upsert(
            prefs,
            FavoriteSeat(
                scopePkg = pkg,
                scopeLabel = label,
                ledgeId = flatLedge?.id ?: "",
                normX = normX,
                normY = normY,
                scene = sceneId,
            ),
        )
        activeSeatPkg = pkg
        // Immediately settle into her chosen quiet scene on the newly pinned seat!
        if (!prefs.quietCompanionActive) {
            enterQuietCompanion(sceneId, speakFeedback = false)
        } else {
            syncQuietCompanionToJs()
        }
        syncPrivacyWatch()
        Haptics.gameTap(this)
        SoundFx.equip(this)
        val sceneTitle = SeatStore.sceneById(sceneId).title
        val msg = if (pkg.isBlank()) {
            "记住啦！这里设为通用专属座位（$sceneTitle）🪑"
        } else {
            "记住啦！以后切回「${label.take(8)}」我就坐这里$sceneTitle 🪑"
        }
        showBubbleText(msg, 3600L, proactive = false)
        quietOverlay?.refresh()
    }

    /** Moves her cleanly to a saved Favorite Seat (falling back safely if its ledge was deleted or screen folded). */
    private fun goToFavoriteSeat(seat: FavoriteSeat, speakFeedback: Boolean) {
        if (!screenOn || appInFront || sensitiveHidden) return
        if (petStage == "hidden" || petStage == "peek" || petStage == "retreat") {
            enterFloatMode()
        }
        val p = params ?: return
        val a = area()
        stopBody()
        refreshActiveLedges(seat.scopePkg.ifBlank { lastSeenAppPkg })
        val resolved = SeatStore.resolve(seat, activeLedges, a, p.width, p.height, FOOT_Y_FRAC, floorY(p))
        p.x = resolved.x
        p.y = resolved.y
        standingLedge = resolved.ledge
        activeSeatPkg = seat.scopePkg
        clamp(p)
        updateLayout()
        popups?.reposition(petRect(), a)
        val sceneId = SeatStore.normalizeScene(seat.scene.ifBlank { prefs.quietCompanionScene })
        enterQuietCompanion(sceneId, speakFeedback = false)
        Haptics.gameTap(this)
        if (speakFeedback) {
            val hint = if (resolved.fellBack) "原落脚线不见啦，我先坐到稳妥位置陪你~" else "坐回「${seat.scopeLabel.take(8)}」专属座位啦 🪑"
            showBubbleText(hint, 2800L, proactive = false)
        }
    }

    /** Fast foreground package hook (works even with screen-reading OFF!) to restore per-app Favorite Seats. */
    private fun onForegroundSeatCheck(pkg: String) {
        if (pkg.isBlank() || pkg == packageName || pkg == lastSeenAppPkg) return
        // Immediately release temporary glass-touch / knock-signal windows on app switch so underlying apps are NEVER blocked!
        if (glassTouch?.isOpen == true) {
            glassTouch?.dismiss()
            pendingGlassPalmKind = ""
            web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract('',0)", null)
        }
        if (knockSignal?.isOpen == true) {
            knockSignal?.dismiss()
        }
        lastSeenAppPkg = pkg
        refreshActiveLedges(pkg)
        if ((roaming || perchedOnLedge) && roamStartAppPkg.isNotEmpty() && pkg != roamStartAppPkg) {
            leavePerchToFloor()
        }
        if (!handleAppSwitchedForSeat(pkg)) {
            if (standingLedge != null && activeLedges.none { it.id == standingLedge?.id } &&
                petStage == "float" && !dragging && !falling && slidingRamp == null
            ) {
                standingLedge = null
                web?.evaluateJavascript("window.nookling&&window.nookling.onDragEnd&&window.nookling.onDragEnd(false,true)", null)
                startFall(0f, 0f)
            }
        }
    }

    /**
     * Restores her onto the target app's Favorite Seat (or global seat while in Quiet Companion Mode).
     * Returns true if a seat placement was applied.
     */
    private fun handleAppSwitchedForSeat(pkg: String): Boolean {
        if (!screenOn || appInFront || sensitiveHidden || sensitiveHidingInProgress) return false
        if (dragging || hideSeekActive || miniGames?.isOpen == true || snackToss?.isOpen == true || ledgeEditor?.isOpen == true) return false
        if (typing) return false

        val appSeat = if (pkg.isNotBlank() && !AppTracker.isLauncher(pkg)) {
            SeatStore.findForApp(prefs, pkg, includeGlobal = false)
        } else {
            null
        }
        val seat = appSeat ?: (if (prefs.quietCompanionActive) SeatStore.findGlobal(prefs) else null)
        if (seat == null) {
            if (activeSeatPkg.isNotBlank() && activeSeatPkg != pkg) {
                activeSeatPkg = ""
            }
            return false
        }

        // Switching back into an app with a dedicated Favorite Seat brings her quietly to her seat!
        if ((petStage == "hidden" || petStage == "peek" || petStage == "retreat") &&
            prefs.shown && prefs.appearanceMode != Prefs.MODE_HIDDEN
        ) {
            enterFloatMode()
        }
        if (petStage != "float" && petStage != "climbed") return false
        val p = params ?: return false
        val a = area()
        stopBody()
        if (hangingOnIsland) clearIslandHangState(notifyJs = true)
        refreshActiveLedges(pkg)
        val resolved = SeatStore.resolve(seat, activeLedges, a, p.width, p.height, FOOT_Y_FRAC, floorY(p))
        p.x = resolved.x
        p.y = resolved.y
        standingLedge = resolved.ledge
        activeSeatPkg = seat.scopePkg
        petStage = "float"
        clamp(p)
        updateLayout()
        popups?.reposition(petRect(), a)
        val targetScene = SeatStore.normalizeScene(seat.scene.ifBlank { prefs.quietCompanionScene })
        if (appSeat != null || prefs.quietCompanionActive) {
            prefs.quietCompanionActive = true
            prefs.quietCompanionScene = targetScene
            syncQuietCompanionToJs()
            updateNote()
        }
        return true
    }

    /** Re-resolves the active Favorite Seat after fold/unfold/rotation or ledge deletion so she NEVER clips or disappears. */
    private fun reapplySeatAfterLayoutChange(): Boolean {
        val p = params ?: return false
        val seat = when {
            activeSeatPkg.isNotBlank() -> SeatStore.findForApp(prefs, activeSeatPkg, includeGlobal = false)
            prefs.quietCompanionActive -> SeatStore.findForApp(prefs, lastSeenAppPkg, includeGlobal = true)
            else -> null
        } ?: return false
        val a = area()
        val resolved = SeatStore.resolve(seat, activeLedges, a, p.width, p.height, FOOT_Y_FRAC, floorY(p))
        p.x = resolved.x
        p.y = resolved.y
        standingLedge = resolved.ledge
        clamp(p)
        return true
    }

    // ---- Modules 04, 07, 09 · Knock Signal, Sharing Choice & Across-the-Glass Tactile Interactions ----

    fun onHandAnchorUpdated(nx: Float, ny: Float) {
        lastHandNormX = nx.coerceIn(0.16f, 0.84f)
        lastHandNormY = ny.coerceIn(0.14f, 0.82f)
        val kind = pendingGlassPalmKind
        if (kind.isEmpty()) return
        pendingGlassPalmKind = ""
        if (appInFront || !screenOn || sensitiveHidden) return
        when (kind) {
            "palm_press" -> {
                glassTouch?.openPalmPress(
                    petRect = petRect(),
                    handNormX = lastHandNormX,
                    handNormY = lastHandNormY,
                    safeArea = area(),
                    onAligned = {
                        web?.evaluateJavascript("window.nookling&&window.nookling.setGlassPalmAligned&&window.nookling.setGlassPalmAligned(true)", null)
                        HerMood.set("happy", 3, "隔着玻璃贴了贴掌心")
                        showBubbleText(listOf("手心贴在一起暖暖的 ♥", "感受到你的温度啦~", "嗯，隔着玻璃也能碰到你").random(), 3200L)
                    },
                    onEnded = { completed ->
                        web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract('',0)", null)
                        if (completed) {
                            MemoryStore.get(this).logEvent("glass_interact", "隔着屏幕玻璃完成了掌心贴手互动")
                        }
                    },
                )
            }
            "high_five" -> {
                glassTouch?.openHighFive(
                    petRect = petRect(),
                    handNormX = lastHandNormX,
                    handNormY = lastHandNormY,
                    safeArea = area(),
                    onHit = {
                        web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract('',0)", null)
                        jsPerform("game_cheer")
                        HerMood.set("excited", 3, "开心击掌")
                        showBubbleText(listOf("啪！击掌成功✨", "耶！默契满分🙌", "好响亮的一下击掌~").random(), 3200L)
                        MemoryStore.get(this).logEvent("glass_interact", "隔着玻璃开心击了个掌")
                    },
                    onExpired = {
                        web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract('',0)", null)
                    },
                )
            }
        }
    }

    fun triggerKnockSignal(proactive: Boolean = false) {
        if (appInFront || !screenOn || sensitiveHidden) return
        if (petStage == "hidden") enterFloatMode()
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        jsPerform("knock_screen")
        SoundFx.knock(this)
        Haptics.knockTap(this)
        main.postDelayed({
            if (!appInFront && screenOn && !sensitiveHidden) {
                SoundFx.knock(this)
                Haptics.knockTap(this)
            }
        }, 230L)
        if (!proactive) {
            showBubbleText("叩叩~ 在我旁边轻点两下回暗号呀", 3200L, proactive = false)
        }
        knockSignal?.openBeside(petRect(), area())
    }

    fun showGlassInteractMenu() {
        val anchor = root ?: return
        popups?.hideAll()
        try {
            val popup = PopupMenu(ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Light), anchor, Gravity.END)
            val m = popup.menu
            m.add(0, 1, 0, "✋ 贴手（把手指对准她的掌心）")
            m.add(0, 2, 1, "🙌 击掌（拍一下她举起的手）")
            m.add(0, 3, 2, "🫧 靠靠（贴着玻璃蹭一下）")
            m.add(0, 4, 3, "👀 发呆对视")
            m.add(0, 5, 4, "🛏️ 给打盹的她盖上小毯子")
            m.add(0, 6, 5, "🚪 两下敲屏暗号互动（离线可用）")
            popup.setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    1 -> startGlassInteract("palm_press")
                    2 -> startGlassInteract("high_five")
                    3 -> startGlassInteract("lean")
                    4 -> startGlassInteract("gaze")
                    5 -> tuckNapBlanket()
                    6 -> triggerKnockSignal(proactive = false)
                }
                true
            }
            popup.show()
        } catch (_: Exception) {
        }
    }

    fun startGlassInteract(kind: String) {
        if (appInFront || !screenOn || sensitiveHidden) return
        if (petStage == "hidden") enterFloatMode()
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        val kq = JSONObject.quote(kind)
        when (kind) {
            "palm_press" -> {
                pendingGlassPalmKind = "palm_press"
                web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract($kq,8800)", null)
                showBubbleText("把手贴在玻璃上啦，对准我的掌心贴过来~", 3400L, proactive = false)
            }
            "high_five" -> {
                pendingGlassPalmKind = "high_five"
                web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract($kq,7000)", null)
                showBubbleText("举起手啦！来击个掌🙌", 3200L, proactive = false)
            }
            "lean" -> {
                web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract($kq,4200)", null)
                Haptics.palmPulse(this)
                SoundFx.poke(this)
                HerMood.set("cozy", 2, "贴着玻璃靠了一会儿")
                showBubbleText(listOf("靠在你这边歇一会儿~", "隔着玻璃轻轻靠一下 ♥").random(), 3200L, proactive = false)
            }
            "gaze" -> {
                web?.evaluateJavascript("window.nookling&&window.nookling.startGlassInteract&&window.nookling.startGlassInteract($kq,4500)", null)
                Haptics.poke(this)
                showBubbleText("嗯…就这样安静对视一会儿也挺好 ✨", 3200L, proactive = false)
            }
        }
    }

    fun tuckNapBlanket() {
        if (appInFront || !screenOn || sensitiveHidden) return
        if (petStage == "hidden") enterFloatMode()
        if (!prefs.quietCompanionActive || prefs.quietCompanionScene != "night_nap") {
            enterQuietCompanion("night_nap", speakFeedback = false)
        }
        web?.evaluateJavascript("window.nookling&&window.nookling.setNapBlanket&&window.nookling.setNapBlanket(true)", null)
        Haptics.palmPulse(this)
        SoundFx.equip(this)
        showBubbleText("唔…暖呼呼的小毯子盖好啦 🌙", 3000L, proactive = false)
        MemoryStore.get(this).logEvent("glass_interact", "给打盹的她轻轻盖上了小毯子")
    }

    /** Module 07 · Brings one concrete sharing question to the screen edge (or opens home to answer). */
    private fun presentShareChoiceOnScreen(share: PendingShare) {
        val cta = when (share.kind) {
            "bookmark_ready_show" -> "🐋 回小屋取名字"
            "bookmark_color" -> "🎨 帮她挑颜色"
            "try_hairpiece" -> "🎀 帮她挑发饰"
            else -> "🏠 一起拿主意"
        }
        if (petStage == "hidden") {
            showPeekWithLine(share.prompt, alsoBubbles = false, proactive = true)
            return
        }
        jsPerform("call")
        Haptics.knockTap(this)
        popups?.showSpeech(
            text = share.prompt,
            durationMs = 13_000L,
            petRect = petRect(),
            safeArea = area(),
            proactive = true,
            ctaLabel = cta,
            onCtaClick = {
                popups?.hideAll()
                openHome()
            },
            onTimeout = {},
        )
        MemoryStore.get(this).logEvent("share_prompt", "来找你分享并请你拿主意：「${share.title}」")
    }

    // ---- High-Ledge Cozy Fishing System (Manual + Long-Idle Auto-Fishing + Orbiting 3D Fish!) ----

    fun pushOrbitFishToJs() {
        if (!pageReady) return
        val json = FishStore.orbitFishJson(MemoryStore.get(this)).toString()
        val q = JSONObject.quote(json)
        web?.evaluateJavascript("window.nookling&&window.nookling.setOrbitFish&&window.nookling.setOrbitFish($q)", null)
    }

    fun onFishingRodTipUpdated(nx: Float, ny: Float) {
        if (!fishingActive) return
        val r = petRect()
        val screenX = r.left + r.width() * nx
        val screenY = r.top + r.height() * ny
        fishingOverlay?.updateRodTip(screenX, screenY)
    }

    fun startHighLedgeFishing(autoIdle: Boolean = false) {
        if (appInFront || !screenOn || sensitiveHidden || sensitiveHidingInProgress) return
        if (prefs.quietCompanionActive && autoIdle) return
        if (prefs.quietCompanionActive && !autoIdle) exitQuietCompanion(speakFeedback = false)
        if (petStage == "hidden" || petStage == "peek" || petStage == "retreat") enterFloatMode()
        val p = params ?: return
        val a = area()

        stopFishing(notifyJs = false)
        stopBody()
        clearIslandHangState(notifyJs = true)
        knockSignal?.dismiss()
        glassTouch?.dismiss()
        popups?.hideAll()

        // Pick best high perch: (1) highest user-drawn flat ledge in upper 58%, (2) Dynamic Island, (3) safe upper side ledge
        refreshActiveLedges()
        val highFlat = activeLedges
            .filter { !it.isSlide && it.id != TYPING_LEDGE_ID && it.py1(a) < a.top + a.height() * 0.58f }
            .minByOrNull { it.py1(a) }
        val island = if (highFlat == null && prefs.dynamicIslandEnabled) currentIslandSpec() else null

        var targetX: Int
        var targetY: Int
        var perchDesc: String
        fishingOnIsland = false

        when {
            highFlat != null -> {
                val midX = ((highFlat.px1(a) + highFlat.px2(a)) * 0.5f).roundToInt()
                val surfY = highFlat.surfaceYAt(midX.toFloat(), a).roundToInt()
                targetX = (midX - p.width / 2).coerceIn(a.left, (a.right - p.width).coerceAtLeast(a.left))
                targetY = (surfY - (p.height * FOOT_Y_FRAC).roundToInt()).coerceIn(a.top + dp(6), a.bottom - p.height)
                standingLedge = highFlat
                perchDesc = "跳上高台落脚线"
            }
            island != null -> {
                targetX = (island.pillRect.centerX() - p.width / 2).coerceIn(a.left, (a.right - p.width).coerceAtLeast(a.left))
                targetY = (island.pillRect.bottom - (p.height * 0.56f).roundToInt()).coerceIn(a.top + dp(4), a.bottom - p.height)
                standingLedge = null
                fishingOnIsland = true
                perchDesc = "爬上灵动岛高台"
            }
            else -> {
                val onRight = (p.x + p.width / 2) >= a.centerX()
                targetX = if (onRight) (a.right - p.width - dp(12)).coerceAtLeast(a.left) else (a.left + dp(12))
                targetY = (a.top + (a.height() * 0.16f).roundToInt()).coerceAtLeast(a.top + dp(28))
                standingLedge = null
                perchDesc = "跳到屏幕高处"
            }
        }

        p.x = targetX
        p.y = targetY
        clamp(p)
        updateLayout()

        fishingActive = true
        fishingStartedAt = SystemClock.uptimeMillis()
        lastAutoFishingAt = fishingStartedAt
        val gen = ++fishingGen

        val startRodX = p.x + p.width * 0.72f
        val startRodY = p.y + p.height * 0.34f
        fishingOverlay?.open(startRodX, startRodY, a)

        val intro = if (autoIdle) {
            listOf("闲着没事，我${perchDesc}挂机钓会儿鱼啦 🎣", "${perchDesc}甩一杆，你忙你的不用管我~").random()
        } else {
            listOf("好耶！${perchDesc}甩杆开钓咯 🎣", "坐稳啦，看看今天能从屏幕里钓出什么鱼~").random()
        }
        showBubbleText(intro, 3400L, proactive = false)
        beginFishingCastCycle(gen)
    }

    private fun setJsFishingState(phase: String, fishJson: String = "") {
        val pq = JSONObject.quote(phase)
        val fq = JSONObject.quote(fishJson)
        web?.evaluateJavascript(
            "window.nookling&&window.nookling.setFishingState&&window.nookling.setFishingState($pq,$fq)",
            null,
        )
    }

    private fun beginFishingCastCycle(gen: Int) {
        if (!fishingActive || gen != fishingGen) return
        // Auto pack up calmly after ~12 minutes so she doesn't stay perched forever
        if (SystemClock.uptimeMillis() - fishingStartedAt > 12 * 60_000L) {
            stopFishing(notifyJs = true, sayBye = true)
            return
        }
        fishingPhase = "cast"
        fishingOverlay?.setPhase("cast")
        setJsFishingState("cast")
        SoundFx.whoosh(this, rising = false)
        Haptics.gameTap(this)

        main.postDelayed({
            if (!fishingActive || gen != fishingGen) return@postDelayed
            fishingPhase = "wait"
            fishingOverlay?.setPhase("wait")
            setJsFishingState("wait")
            SoundFx.pop(this)

            val waitMs = Random.nextLong(12_000L, 25_000L)
            main.postDelayed({
                triggerFishingBite(gen)
            }, waitMs)
        }, 1550L)
    }

    private fun triggerFishingBite(gen: Int) {
        if (!fishingActive || gen != fishingGen) return
        if (appInFront || !screenOn || sensitiveHidden) {
            stopFishing(notifyJs = true)
            return
        }
        fishingPhase = "bite"
        fishingOverlay?.setPhase("bite")
        setJsFishingState("bite")
        Haptics.knockTap(this)
        SoundFx.notifyChime(this)

        var handled = false
        fishingOverlay?.showBiteTarget(area()) {
            if (!handled && fishingActive && gen == fishingGen) {
                handled = true
                resolveFishingReel(gen, isManual = true)
            }
        }

        // If user is busy and doesn't tap within 5.5s, dismiss touch ring & she gently auto-reels on her own!
        main.postDelayed({
            if (!handled && fishingActive && gen == fishingGen && fishingPhase == "bite") {
                handled = true
                fishingOverlay?.dismissBiteTouch()
                resolveFishingReel(gen, isManual = false)
            }
        }, 5600L)
    }

    private fun resolveFishingReel(gen: Int, isManual: Boolean) {
        if (!fishingActive || gen != fishingGen) return
        fishingPhase = "reel"
        fishingOverlay?.setPhase("reel")
        setJsFishingState("reel")
        if (isManual) Haptics.gameTap(this)

        val snap = PhoneState.snapshot(this)
        val store = MemoryStore.get(this)
        val outcome = FishStore.rollAndRecordCatch(
            store = store,
            isManual = isManual,
            onIsland = fishingOnIsland,
            isNight = snap.isLateNight || snap.hour >= 21 || snap.hour < 5,
            isMusic = sentMusicPlaying,
            isCharging = snap.isCharging,
        )

        main.postDelayed({
            if (!fishingActive || gen != fishingGen) return@postDelayed
            if (outcome.caught && outcome.species != null) {
                val sp = outcome.species
                fishingPhase = "catch"
                fishingOverlay?.setPhase("catch", sp.colorPrimary, sp.emoji)
                setJsFishingState("catch", sp.toCatalogJson().toString())
                Haptics.gameWin(this)
                SoundFx.win(this)
                HerMood.set(if (sp.rarity == "legendary" || sp.rarity == "rare") "excited" else "happy", 3, "钓到了${sp.name}")
                pushOrbitFishToJs()

                val prefix = when {
                    outcome.isNewSpecies -> "✨ 图鉴新收录！"
                    outcome.isNewRecord -> "📏 刷新最大纪录！"
                    isManual -> "🎣 漂亮拉杆！"
                    else -> "🎣 挂机小惊喜！"
                }
                val rar = FishStore.rarityLabel(sp.rarity)
                showBubbleText(
                    "$prefix 钓到${rar}「${sp.emoji}${sp.name}」(${outcome.sizeCm}cm) +${outcome.coinsEarned}⭐",
                    4600L,
                    proactive = false,
                )
            } else {
                fishingPhase = "wait"
                fishingOverlay?.setPhase("wait")
                setJsFishingState("wait")
                if (!typing) showBubbleText(outcome.missLine, 3000L, proactive = false)
            }

            main.postDelayed({
                if (fishingActive && gen == fishingGen) {
                    beginFishingCastCycle(gen)
                }
            }, 3400L)
        }, 1550L)
    }

    fun stopFishing(notifyJs: Boolean = true, sayBye: Boolean = false) {
        val was = fishingActive
        fishingActive = false
        fishingOnIsland = false
        fishingPhase = ""
        fishingGen++
        fishingOverlay?.dismiss()
        if (was && notifyJs) {
            setJsFishingState("")
            if (sayBye && !appInFront && screenOn && !sensitiveHidden) {
                showBubbleText("收好鱼竿啦，回小屋鱼图鉴就能看到钓到的鱼哦 🐟", 3200L, proactive = false)
            }
            if (petStage == "float" && !dragging && standingLedge == null) {
                startFall(0f, dp(10).toFloat())
            }
        }
    }

    private fun open(page: Class<*>) {
        startActivity(Intent(this, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
