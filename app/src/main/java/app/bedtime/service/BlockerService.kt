package app.bedtime.service

import app.bedtime.ui.blocked.WhyActivity

import app.bedtime.data.Why
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.bedtime.data.Voice

import app.bedtime.data.Shortcuts

import app.bedtime.data.FolderIndex

import android.os.SystemClock

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import app.bedtime.R
import app.bedtime.apps.AppCatalog
import app.bedtime.data.AppSettings
import app.bedtime.data.DndMode
import app.bedtime.data.HourlyUse
import app.bedtime.data.AutoBackup
import app.bedtime.data.LockNotifications
import app.bedtime.data.Problems
import app.bedtime.engine.Enforcement
import app.bedtime.engine.Verdict
import app.bedtime.data.Repository
import app.bedtime.engine.ActiveState
import app.bedtime.engine.Engine
import app.bedtime.ui.blocked.BlockedActivity
import android.app.KeyguardManager
import android.media.AudioManager
import android.os.PowerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import app.bedtime.ui.blocked.NudgeActivity
import app.bedtime.ui.lock.LockScreenActivity
import app.bedtime.ui.minimal.MinimalHomeActivity
import app.bedtime.ui.widget.BlockWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Watches which app comes to the foreground and covers it with our own screen when a schedule
 * forbids it. Also drives greyscale, Do Not Disturb, the lock screen, the session notification and
 * session history, since this service is the long-lived part of the app.
 */
class BlockerService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var state: ActiveState? = null
    private var settings = AppSettings()
    private var alwaysAllowed: Set<String> = emptySet()

    /** Windows that float over the current app (shade, keyboards) and don't change what's "in front". */
    private var overlays: Set<String> = emptySet()

    /** The app we believe is in front: the last window that was a move to somewhere else, not a float. */
    private var lastPackage: String? = null

    /** Time on the phone in a row, for the nudge, and the nudge waiting for its moment. */
    private val runClock = RunClock()
    private var nudgeJob: Job? = null

    /** Whether the screen in front is the recent-apps view, which minimal mode lets through. */
    private var recentsInFront = false

    /** The settle timer for the window change we have not acted on yet. */
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSettle: Runnable? = null

    /** Settings and the package installer: where the screens that switch blocking off live. */
    private var guardedPackages: Set<String> = emptySet()

    /** Every app that can act as a home screen, so pressing Home still lands on the minimal one. */
    private var homePackages: Set<String> = emptySet()

    /** The last of refuge's own activities in front, to tell its home and lock screens from the rest. */
    private var ownScreen: String? = null

    /** Whether a package can be opened from the launcher. Asked once per package, not per window. */
    private val launchable = mutableMapOf<String, Boolean>()

    /** Whether a window's class is one of its app's activities, by "package/class". Asked once each. */
    private val activityClasses = mutableMapOf<String, Boolean>()
    private val guardNames by lazy { setOf(getString(R.string.accessibility_label), getString(R.string.app_name)) }
    private var receiverRegistered = false
    private var packagesRegistered = false

    private val packagesChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshSystemPackages(force = true)
            // Uninstalled, not just updated: its keyword and your name for it go with it.
            val gone = intent.data?.schemeSpecificPart
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false) && gone != null) {
                releaseScope.launch { Repository.get(applicationContext).forgetGoneApps { it != gone } }
            }
        }
    }

    /** When the system packages were last read (elapsed realtime). */
    private var packagesReadAt = 0L
    private var watchersRegistered = false

    /** Do Not Disturb switched off from quick settings mid-session: switch it straight back on. */
    private val zenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val current = state ?: return
            val owner = current.active.firstOrNull { it.schedule.dnd != DndMode.OFF || it.schedule.hideNotifications } ?: return
            scope.launch {
                if (DndController.apply(this@BlockerService, current.dnd, current.hideNotifications)) {
                    notice("Do Not Disturb stays on during ${owner.schedule.name}.")
                }
            }
        }
    }

    /** Our greyscale mode (Android 15+) switched off by hand mid-session: switch it straight back on. */
    private val modeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (ModeGreyscale.isSelfChange()) return
            val owner = state?.active?.firstOrNull { it.schedule.greyscale } ?: return
            if (!ModeGreyscale.isUserDeactivation(context, intent)) return
            ModeGreyscale.apply(context, on = true, reassert = true)
            notice("Greyscale stays on during ${owner.schedule.name}.")
        }
    }
    private var modeReceiverRegistered = false

    /** Not cancelled on destroy, so restoring colours and sound can finish after the service stops. */
    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Time in limited apps, the pause before opening them, and the cover once their minutes are gone. */
    private val limitTracker by lazy { LimitTracker(this, scope, releaseScope) }
    private val distractionClock by lazy { DistractionClock(Repository.get(this), releaseScope, packageName) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                // Locked again (or about to be): the next unlock may ask why, and the stretch on the phone is over.
                lockedSinceOff = true
                handler.removeCallbacks(longStretch)
                // Nothing is being used with the screen off, whatever was last in front.
                limitTracker.moveTo(null)
                limitTracker.flush()
                distractionClock.moveTo(null)
                // Put down, not left for something else: "was it worth it?" waits for the next stretch.
                worthApp = null
                // Put down in Obsidian: its sync waits for the next unlock, as one from the lock screen does.
                if (lastPackage == FolderIndex.OBSIDIAN) syncAfterObsidian(locked = true)
                // The weekly backup, when one is due: the phone is put down, so nothing is waiting on it.
                if (AutoBackup.due(settings, System.currentTimeMillis())) releaseScope.launch { AutoBackup.write(applicationContext) }
                runClock.stop()
                nudgeJob?.cancel()
                lastLockLaunchAt = 0L
                holdingUnlockForGate = false
                val show = shouldShowLockScreen()
                pendingLockGate = show
                if (show) {
                    showLockVeil(settings.homeStyle.on(app.bedtime.data.Screen.LOCK).background.toInt(), autoClear = false)
                } else {
                    clearLockVeil()
                }
                return
            }
            // A phone without a lock: on is in; locked (or friction-gated), launch LockScreenActivity immediately under
            // the staged sleep curtain (never occluding keyguard while asleep so side fingerprint wakes cleanly).
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                if (!isLockGateActive()) ensureRun()
                onScreenWake()
            }
            // Back in, so whatever is in front starts counting again (and may be due its pause).
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                if (isLockGateActive()) {
                    holdingUnlockForGate = true
                    onScreenWake()
                } else {
                    clearLockVeil()
                    completeUnlock()
                }
            }
            Engine.refresh()
            refreshSystemPackages()
            // Re-assert greyscale in case it was switched off from quick settings.
            applyGreyscale()
        }
    }

    override fun onServiceConnected() {
        BlockingState.service = this
        // Back on: the cover for it being left off, and its alarm, go.
        OffCover.blockingOn(this)
        // Already unlocked as blocking comes on: the run counts from now.
        if (getSystemService(PowerManager::class.java)?.isInteractive == true && getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false) {
            runClock.start(System.currentTimeMillis())
        }
        BlockingState.clearBreak()
        // Just switched back on, probably from our own Settings page: let the user finish there.
        SettingsGuard.graceUntil = System.currentTimeMillis() + SettingsGuard.GRACE_MS
        refreshSystemPackages(force = true)
        // An app installed, removed or updated: what's launchable, a home or a keyboard may have changed.
        ContextCompat.registerReceiver(
            this,
            packagesChanged,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        packagesRegistered = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        registerDisplayWatcher()
        ContextCompat.registerReceiver(
            this,
            zenReceiver,
            IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        watchersRegistered = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            ContextCompat.registerReceiver(
                this,
                modeReceiver,
                IntentFilter(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            modeReceiverRegistered = true
        }

        val repo = Repository.get(this)
        limitTracker.start()
        // A voice note left on the way when refuge was last closed: taken on from where it was.
        app.bedtime.voice.VoiceFiling.resume(this)
        // A while in an app with a limit, and gone from it: how do you feel now?
        limitTracker.onLeft = { pkg, minutes -> askMoodAfter("after $minutes min on ${AppCatalog.label(this, pkg).lowercase()}") }
        // Your blocks on the app icon's long press, kept as they change.
        scope.launch {
            kotlinx.coroutines.flow.combine(repo.schedules, repo.settings.map { Voice.ready(it) }.distinctUntilChanged()) { s, v -> s to v }
                .collect { (schedules, voice) -> BlockShortcuts.update(this@BlockerService, schedules, voice) }
        }
        scope.launch {
            repo.settings.collect {
                val nudgeChanged = it.runNudgeMinutes != settings.runNudgeMinutes
                val rainChanged = it.homeStyle.rainAlert != settings.homeStyle.rainAlert || it.homeStyle.rainAlertMinute != settings.homeStyle.rainAlertMinute
                settings = it
                if (nudgeChanged) scheduleNudge()
                if (rainChanged) RainAlarm.schedule(this@BlockerService, it.homeStyle)
                limitTracker.limits = it.limits
                distractionClock.distracting = it.distractingApps
                applyGreyscale()
            }
        }
        scope.launch {
            Engine.state(this@BlockerService).filterNotNull().collect { next ->
                state = next
                applyGreyscale()
                DndController.apply(this@BlockerService, next.dnd, next.hideNotifications)
                BlockWidget.updateAll(this@BlockerService)
                // The guard keeps the notification and watches for blocking being switched off.
                if (next.isActive) {
                    SessionGuardService.start(this@BlockerService)
                    enforce(lastPackage)
                    repo.recordOccurrences(next.active)
                } else {
                    SessionGuardService.stop(this@BlockerService)
                }
                SessionAlarms.schedule(this@BlockerService)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!isLockGateActive()) {
            ensureRun()
            // A window with the lock gone: unlocked, even if Android's broadcast never came.
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false) {
                if (holdingUnlockForGate) {
                    passLockGate()
                } else if (lockedSinceOff) {
                    noticedUnlock()
                }
            }
        }
        val pkg = event.packageName?.toString() ?: return
        // A keyboard or the notification shade appearing is not a move to another app, so it must not
        // become what we think is in front: that both bounced people out of apps a session allows and
        // left the app actually in front unexamined when the session came back.
        if (pkg in overlays) return
        val className: String? = event.className?.toString()
        // First, and on every window of Settings: its fragments and dialogs are not activities of their
        // own, and the cover over them can't wait for the settle either — the event's text dies with it.
        if (guardSettings(pkg, event)) return
        // A window whose class is not an activity of its own app was drawn over whatever you are using
        // rather than opened by you. The launcher's rotation hint is one of those, which is why turning
        // the phone sideways threw you out of an app the session allowed. Without a class name we can't
        // tell, so it counts as an app, as it always did.
        if (className != null && !isActivity(pkg, className)) return
        // Which of refuge's screens: its home and lock screens aren't counted as use, the rest is.
        if (pkg == packageName && className != null) ownScreen = className
        // Leaving Obsidian: what you wrote there goes out with the same sync as a quick note's, if asked.
        if (lastPackage == FolderIndex.OBSIDIAN && pkg != FolderIndex.OBSIDIAN) syncAfterObsidian(locked = false)
        lastPackage = pkg
        recentsInFront = RecentsScreens.matches(className)
        val boundary = state?.nextBoundary
        if (boundary != null && System.currentTimeMillis() >= boundary) {
            // A session has just started or ended, so what we hold is stale: an app the new state
            // allows could be bounced by the old one. The refresh re-runs enforce(lastPackage) itself.
            Engine.refresh()
            return
        }
        settle(pkg)
    }

    /**
     * Acts on a window change only once it has held for a moment.
     *
     * One window event is not proof that you went somewhere else. Apps open full-screen windows
     * belonging to other packages — an in-app browser tab, a system picker, the launcher's own
     * overview during an edge swipe — and each of those used to count as leaving, which is how you
     * could be thrown back to the minimal home while never leaving the app you were allowed to use.
     * A window that really is the foreground app is still there a moment later; a flash is not,
     * because the app underneath comes back and takes this timer with it.
     */
    /** The "then" shortcut after Obsidian, now, or once unlocked ([locked]); only with one chosen and this on. */
    private fun syncAfterObsidian(locked: Boolean) {
        val shortcut = settings.afterNoteShortcut ?: return
        if (!settings.syncAfterObsidian) return
        if (locked) app.bedtime.data.Notes.syncWhenUnlocked(this) else releaseScope.launch { Shortcuts.start(this@BlockerService, shortcut, passing = true) }
    }

    private fun settle(pkg: String) {
        pendingSettle?.let(handler::removeCallbacks)
        // enforce() re-reads the state, so a session ending before this runs leaves it with nothing to do.
        val task = Runnable {
            pendingSettle = null
            enforce(pkg)
        }
        pendingSettle = task
        handler.postDelayed(task, SETTLE_MS)
    }

    /**
     * During a session, covers the screens that would switch blocking off or uninstall the app. The
     * deliberate ways out stay on the cover itself: the one-minute pause and the unlock steps.
     */
    private fun guardSettings(pkg: String, event: AccessibilityEvent): Boolean {
        val current = state ?: return false
        if (!current.isActive || !current.lockSettings) return false
        if (System.currentTimeMillis() < SettingsGuard.graceUntil) return false
        val texts = buildList {
            addAll(event.text)
            event.contentDescription?.let(::add)
        }
        if (!SettingsGuard.matches(pkg, texts, guardedPackages, guardNames)) return false
        Problems.attempt("covering a settings screen") { startActivity(BlockedActivity.settingsIntent(this)) }
        return true
    }

    /**
     * Whether greyscale has been taken back since blocking came on. While it was off (an emergency break,
     * say) greyscale may have been switched off by hand with nothing here to see it, so the first time
     * it's wanted it's switched off and on again, whatever Android says its state is.
     */
    private var greyscaleRetaken = false

    private fun applyGreyscale() {
        val wanted = state?.greyscale == true
        GreyscaleController.apply(this, wanted = wanted, reassert = wanted && !greyscaleRetaken)
        if (wanted) greyscaleRetaken = true
    }

    private var lockVeil: android.view.View? = null
    private val clearVeilRunnable = Runnable { clearLockVeil() }
    private var lastLockLaunchAt = 0L
    private var pendingLockGate = false
    private var holdingUnlockForGate = false
    private var displayListenerRegistered = false
    private var lastDisplayState = android.view.Display.STATE_UNKNOWN

    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != android.view.Display.DEFAULT_DISPLAY) return
            val state = getSystemService(android.hardware.display.DisplayManager::class.java)
                ?.getDisplay(displayId)?.state ?: return
            // Ignore refresh-rate, brightness, or rotation changes while the display state hasn't transitioned.
            if (state == lastDisplayState) return
            val previous = lastDisplayState
            lastDisplayState = state
            when (state) {
                // Keep AoD untouched if a user has it enabled; keep curtain ready while truly off.
                android.view.Display.STATE_DOZE, android.view.Display.STATE_DOZE_SUSPEND -> {
                    lockVeil?.visibility = android.view.View.GONE
                }
                android.view.Display.STATE_OFF -> {
                    lockVeil?.visibility = android.view.View.VISIBLE
                }
                android.view.Display.STATE_ON -> {
                    if (previous != android.view.Display.STATE_UNKNOWN) {
                        lockVeil?.visibility = android.view.View.VISIBLE
                        onScreenWake()
                    }
                }
            }
        }
    }

    private fun registerDisplayWatcher() {
        if (displayListenerRegistered) return
        val dm = getSystemService(android.hardware.display.DisplayManager::class.java) ?: return
        lastDisplayState = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.state
            ?: android.view.Display.STATE_UNKNOWN
        dm.registerDisplayListener(displayListener, handler)
        displayListenerRegistered = true
    }

    private fun shouldShowLockScreen(): Boolean {
        val inSession = state?.isActive == true && settings.homeStyle.lockScreen
        val always = settings.homeScreen && settings.homeStyle.lockAlways
        if (!inSession && !always) return false
        // While a navigation app gives directions, its own view shows over Android's lock screen; ours
        // would cover it. Without notification access, a navigation app in front when the screen went off.
        if (LockNotifications.navigating.value || lastPackage in LockNotifications.NAVIGATION_APPS) return false
        // Never put a curtain or lock screen over an active phone call when the proximity sensor blanks the screen.
        val audio = getSystemService(android.media.AudioManager::class.java)
        if (audio != null && audio.mode != android.media.AudioManager.MODE_NORMAL) return false
        return true
    }

    /**
     * Places a non-focusable, non-touchable accessibility overlay matching the lock screen's background
     * colour so waking locked never flashes Android's default lock screen, while keeping Android's
     * keyguard un-occluded (no Activity alive while asleep) so screen-off fingerprint unlocks cleanly.
     */
    private fun showLockVeil(color: Int, autoClear: Boolean) {
        handler.removeCallbacks(clearVeilRunnable)
        val wm = getSystemService(android.view.WindowManager::class.java) ?: return
        val existing = lockVeil
        if (existing != null) {
            existing.setBackgroundColor(color)
            existing.visibility = android.view.View.VISIBLE
            if (autoClear) handler.postDelayed(clearVeilRunnable, 1_200L)
            return
        }
        val view = android.view.View(this).apply { setBackgroundColor(color) }
        val params = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.OPAQUE,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        runCatching {
            wm.addView(view, params)
            lockVeil = view
            if (autoClear) handler.postDelayed(clearVeilRunnable, 1_200L)
        }
    }

    /** Removes the sleep/wake curtain unconditionally (on unlock, wake-without-lock, or shutdown). */
    fun clearLockVeil() {
        handler.removeCallbacks(clearVeilRunnable)
        val view = lockVeil ?: return
        lockVeil = null
        runCatching { getSystemService(android.view.WindowManager::class.java)?.removeViewImmediate(view) }
    }

    /** Removes the curtain only while awake, so a closing LockScreenActivity never wipes a curtain just staged at SCREEN_OFF. */
    fun clearLockVeilIfAwake() {
        if (getSystemService(android.os.PowerManager::class.java)?.isInteractive == true) clearLockVeil()
    }

    private fun isLockGateActive(): Boolean =
        settings.homeStyle.lockRequireLogo && shouldShowLockScreen() && (
            pendingLockGate ||
                LockScreenActivity.isVisible ||
                (lastLockLaunchAt != 0L && android.os.SystemClock.elapsedRealtime() - lastLockLaunchAt < 1_200L)
            )

    private fun completeUnlock(from: android.content.Context? = null) {
        lastPackage?.let(::settle)
        runClock.start(System.currentTimeMillis())
        scheduleNudge()
        // Counted here too, so the tracker can show unlocks without usage access.
        releaseScope.launch { Repository.get(this@BlockerService).addUnlock(HourlyUse.today(), java.time.LocalTime.now().hour) }
        // Sunday evening's look back on the week, if asked for and not yet given.
        releaseScope.launch { LookBackNotifier.maybePost(applicationContext) }
        noticedUnlock(from)
        // A note added to a file on the lock screen: its sync, now that you're in.
        releaseScope.launch { app.bedtime.data.Notes.syncIfWaiting(applicationContext, Repository.get(applicationContext)) }
    }

    /** Called when the user deliberately passes refuge's lock screen (logo tap, app/notification open, or leaving unlocked). */
    fun passLockGate(from: android.content.Context? = null) {
        pendingLockGate = false
        lastLockLaunchAt = 0L
        clearLockVeil()
        val deferred = holdingUnlockForGate
        holdingUnlockForGate = false
        if (deferred) {
            completeUnlock(from)
        } else {
            noticedUnlock(from)
        }
    }

    /**
     * Screen just woke: if unlocked (e.g. side fingerprint from screen off) and logo-gating is off,
     * drop the curtain at once; if locked (or logo-gating is on for this wake), arm the curtain's safety
     * timeout and start [LockScreenActivity] under it.
     */
    private fun onScreenWake() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val requireLogo = settings.homeStyle.lockRequireLogo
        if (!shouldShowLockScreen()) {
            pendingLockGate = false
            clearLockVeil()
            return
        }
        val locked = keyguard?.isKeyguardLocked == true
        if (!locked && (!requireLogo || !pendingLockGate)) {
            clearLockVeil()
            return
        }
        if (LockScreenActivity.isVisible) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastLockLaunchAt < 600L) return
        lastLockLaunchAt = now
        pendingLockGate = false
        showLockVeil(settings.homeStyle.on(app.bedtime.data.Screen.LOCK).background.toInt(), autoClear = true)
        Problems.attempt("showing the lock screen") { startActivity(LockScreenActivity.intent(this, requireLogo = requireLogo)) }
    }

    /** When "how do you feel now?" was last asked, so it's never asked twice in a row. */
    private var moodAskedAt = 0L

    /** "How do you feel now?", about [what], when you've asked for it and there are moods to tap; not twice within a while. */
    fun askMoodAfter(what: String, delayMs: Long = 700) {
        handler.postDelayed({
            val now = System.currentTimeMillis()
            val awake = getSystemService(android.os.PowerManager::class.java)?.isInteractive == true
            if (Why.moods(settings).isNotEmpty() && awake && Why.due(maxOf(moodAskedAt, worthAskedAt), now, MOOD_AGAIN_MS)) {
                moodAskedAt = now
                Problems.attempt("asking how you feel") { startActivity(app.bedtime.ui.blocked.MoodAfterActivity.intent(this, what)) }
            }
        }, delayMs)
    }

    /** The distracting app in front, and since when, for "was it worth it?" once it's left. */
    private var worthApp: String? = null
    private var worthSince = 0L
    /** When it was last asked, and which apps today (and how many), so it's rare. */
    private var worthAskedAt = 0L
    private var worthDay = -1L
    private val worthAskedToday = mutableSetOf<String>()

    /**
     * [pkg] in front now. Leaving a distracting app for anything else after a while may ask "was it
     * worth it?". One of refuge's own covers or sheets coming up over it isn't leaving: the stretch
     * goes on until you're somewhere else.
     */
    private fun worthMove(pkg: String?) {
        val own = pkg == packageName && (ownScreen?.contains(".ui.blocked.") == true || ownScreen?.endsWith("LockScreenActivity") == true)
        if (own) return
        val from = worthApp
        val now = System.currentTimeMillis()
        if (from != null && pkg != from) askWorth(from, (now - worthSince) / 1000)
        if (pkg != from) {
            worthApp = pkg?.takeIf { it in settings.distractingApps }
            worthSince = now
        }
    }

    private fun askWorth(left: String, seconds: Long) {
        val today = java.time.LocalDate.now().toEpochDay()
        if (today != worthDay) {
            worthDay = today
            worthAskedToday.clear()
        }
        val now = System.currentTimeMillis()
        if (!app.bedtime.data.Worth.due(settings.worthMinutes, seconds, left, worthAskedToday, worthAskedToday.size, maxOf(moodAskedAt, worthAskedAt), now)) return
        worthAskedAt = now
        worthAskedToday += left
        handler.postDelayed({
            val awake = getSystemService(android.os.PowerManager::class.java)?.isInteractive == true
            if (awake && !inCall()) Problems.attempt("asking if it was worth it") { startActivity(app.bedtime.ui.blocked.WorthActivity.intent(this, left, seconds)) }
        }, 700)
    }

    private fun notice(message: String) {
        Toast.makeText(this, message.lowercase(), Toast.LENGTH_SHORT).show()
    }

    /**
     * Reads which packages are the system's own: always allowed, keyboards and overlays, homes, and
     * those to guard. With [force] (an app came or went) it also forgets what it knew of each app;
     * otherwise it reads again at most every ten minutes, for a keyboard or home chosen in Settings.
     */
    private fun refreshSystemPackages(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - packagesReadAt < PACKAGES_EVERY_MS) return
        packagesReadAt = now
        if (force) {
            launchable.clear()
            activityClasses.clear()
        }
        alwaysAllowed = SystemApps.alwaysAllowed(this)
        overlays = SystemApps.keyboards(this) + "com.android.systemui"
        homePackages = runCatching {
            packageManager
                .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }
                .toSet()
        }.getOrDefault(emptySet())
        // Settings (accessibility toggle, App info) plus whichever app handles uninstalling this one.
        val uninstaller = runCatching {
            packageManager.resolveActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)),
                0,
            )?.activityInfo?.packageName
        }.getOrNull()
        guardedPackages = setOfNotNull(SystemApps.settingsPackage(this), "com.android.settings", uninstaller) +
            SettingsGuard.INSTALLER_PACKAGES
    }

    private fun enforce(pkg: String?) {
        // Whatever window we were waiting on is no longer the question; this is.
        pendingSettle?.let(handler::removeCallbacks)
        pendingSettle = null
        // Counted first, before anything below can return: our own covers stop the clock too.
        val arrived = limitTracker.moveTo(pkg)
        distractionClock.moveTo(pkg?.let { app.bedtime.data.OwnScreens.marked(it, ownScreen, packageName) })
        worthMove(pkg)
        if (pkg == null) return
        when (Enforcement.decide(pkg, packageName, state, alwaysAllowed, settings.alwaysAvailable, recentsInFront, ::opensAsApp, homePackages)) {
            Verdict.LET_THROUGH -> Unit
            Verdict.COVER -> Problems.attempt("covering a blocked app") { startActivity(BlockedActivity.intent(this, pkg)) }
            // In minimal mode the stock launcher and recents are "not allowed" too, so Home lands here.
            Verdict.MINIMAL_HOME -> Problems.attempt("going to the minimal home") { startActivity(MinimalHomeActivity.intent(this)) }
            // Limits hold every day, and inside a session for the apps it lets through.
            Verdict.CHECK_LIMITS -> limitTracker.check(pkg, arrived)
        }
    }

    /** When "why?" was last asked after an unlock, and whether the phone has been locked since the screen went off. */
    private var whyAfterUnlock = 0L
    private var lockedSinceOff = false

    /**
     * Unlocked, however it was noticed first: Android's "unlocked" broadcast (not always sent), refuge's
     * lock screen leaving ([from], which then opens the question itself, being in front), or the first
     * window after the lock has gone. Once each time the screen was off.
     */
    fun noticedUnlock(from: android.content.Context? = null) {
        clearLockVeil()
        if (!lockedSinceOff) return
        lockedSinceOff = false
        askWhyAfterUnlock(from)
        // A long while on the phone in one go, if you've asked to hear about it: until the screen goes off.
        handler.removeCallbacks(longStretch)
        settings.moodAfterMinutes.takeIf { it > 0 }?.let { handler.postDelayed(longStretch, it * 60_000L) }
    }

    private val longStretch = Runnable { askMoodAfter("after ${settings.moodAfterMinutes} min on the phone", delayMs = 0) }

    /** "Why am I unlocking my phone right now?", just after an unlock, over whatever it opened to. */
    private fun askWhyAfterUnlock(from: android.content.Context?) {
        val now = System.currentTimeMillis()
        // A running session's own "ask why" first, with its words; otherwise only if it's always asked.
        val words = Why.afterUnlock(settings.askOnUnlock, state?.active.orEmpty().map { it.schedule }) ?: return
        if (!Why.due(whyAfterUnlock, now, Why.UNLOCK_AGAIN_MS)) return
        whyAfterUnlock = now
        if (from != null) {
            Problems.attempt("asking why") { from.startActivity(WhyActivity.intent(from, words = words)) }
        } else {
            handler.postDelayed({ Problems.attempt("asking why") { startActivity(WhyActivity.intent(this, words = words)) } }, 700)
        }
    }

    /**
     * Whether a window belongs to something the user could have opened themselves.
     *
     * Plenty of windows are not apps: the keyboard, an autofill or suggestion popup, a play-services
     * prompt, a system service. Those appear *over* the app you are already in — most often the moment
     * a text field takes focus — and treating one as "you have gone somewhere else" would throw you out
     * of an app the session allows. Home screens count, so pressing Home still lands on the minimal one.
     */
    private fun opensAsApp(pkg: String): Boolean =
        pkg in homePackages || launchable.getOrPut(pkg) { AppCatalog.isLaunchable(this, pkg) }

    /**
     * Whether [className] is an activity of [pkg], rather than a view in a window the app has put up
     * over something else. Asking the package manager settles it without guessing at class names,
     * which differ by launcher and by manufacturer.
     */
    private fun isActivity(pkg: String, className: String): Boolean =
        activityClasses.getOrPut("$pkg/$className") {
            runCatching { packageManager.getActivityInfo(ComponentName(pkg, className), 0) }.isSuccess
        }

    override fun onInterrupt() = Unit

    /**
     * The nudge for this run, if you've asked for one: after its minutes in a row, never during a call
     * (it waits a minute at a time). Shown, the count begins again, so the next comes as long after.
     */
    private fun scheduleNudge() {
        nudgeJob?.cancel()
        val minutes = settings.runNudgeMinutes ?: return
        val due = runClock.dueAt(minutes) ?: return
        nudgeJob = scope.launch {
            delay((due - System.currentTimeMillis()).coerceAtLeast(0))
            while (inCall()) delay(60_000)
            // "Was it worth it?" on the nudge too, when it's asked at all: answered there, without leaving the app.
            val about = lastPackage?.takeIf { it != packageName && it !in homePackages }
            runCatching { startActivity(NudgeActivity.intent(this@BlockerService, minutes, ask = settings.worthMinutes != null, app = about)) }
            restartRun()
        }
    }

    /**
     * A run that should be counting but isn't: the screen is on and unlocked, yet Android's unlock notice
     * never came (some ways of unlocking skip it). Checked at screen-on and on every app switch.
     */
    private fun ensureRun() {
        if (runClock.since != null) return
        val on = getSystemService(PowerManager::class.java)?.isInteractive == true
        val unlocked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
        if (!on || !unlocked) return
        runClock.start(System.currentTimeMillis())
        scheduleNudge()
    }

    /** Carrying on past the nudge: the count begins again from now. */
    internal fun restartRun() {
        runClock.restart(System.currentTimeMillis())
        scheduleNudge()
    }

    private fun inCall(): Boolean =
        getSystemService(AudioManager::class.java)?.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }

    /**
     * Switched off. Outside a session, give the phone its normal colours and sounds back. Mid-session,
     * [SessionGuardService] keeps Do Not Disturb and greyscale going, so switching blocking off only
     * unblocks apps.
     */
    override fun onUnbind(intent: Intent?): Boolean {
        pendingLockGate = false
        holdingUnlockForGate = false
        clearLockVeil()
        val context = applicationContext
        BlockingState.service = null
        // Being switched off is exactly when the alarm matters: nothing else will be left running
        // to notice the next session starting.
        releaseScope.launch { SessionAlarms.schedule(context) }
        // Off outside a session: a full screen after a while, if you asked for one.
        OffCover.blockingOff(context)
        if (state?.isActive != true) {
            releaseScope.launch {
                GreyscaleController.apply(context, wanted = false)
                DndController.apply(context, DndMode.OFF, hide = false)
            }
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (displayListenerRegistered) {
            getSystemService(android.hardware.display.DisplayManager::class.java)?.unregisterDisplayListener(displayListener)
            displayListenerRegistered = false
        }
        pendingLockGate = false
        holdingUnlockForGate = false
        clearLockVeil()
        BlockingState.service = null
        pendingSettle?.let(handler::removeCallbacks)
        limitTracker.stop()
        distractionClock.moveTo(null)
        if (receiverRegistered) unregisterReceiver(receiver)
        if (packagesRegistered) unregisterReceiver(packagesChanged)
        if (watchersRegistered) unregisterReceiver(zenReceiver)
        if (modeReceiverRegistered) unregisterReceiver(modeReceiver)
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        /** Long enough to let a flashed window be replaced by the app underneath, short enough not to be seen. */
        const val SETTLE_MS = 250L

        /** "How do you feel now?" at most this often. */
        const val MOOD_AGAIN_MS = 15 * 60_000L

        /** How often, at most, the system's packages are read again without an app having changed. */
        const val PACKAGES_EVERY_MS = 10 * 60_000L
    }
}
