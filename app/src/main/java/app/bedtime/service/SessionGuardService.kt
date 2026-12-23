package app.bedtime.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import app.bedtime.data.DndMode
import app.bedtime.data.Repository
import app.bedtime.engine.ActiveState
import app.bedtime.engine.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Runs for as long as a session does, separately from [BlockerService], so that it survives the
 * accessibility service being switched off — which is exactly the moment it exists for.
 *
 * If blocking is off mid-session (an emergency break, or safe mode) it records it, keeps Do Not Disturb
 * and greyscale going so only apps are unblocked, and — once any granted break runs out — takes over
 * the screen with [TakeoverOverlay] until blocking is switched back on.
 */
class SessionGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Not cancelled on destroy, so giving the phone its sound and colour back can finish. */
    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var state: ActiveState? = null
    private var blockingOn = true

    /** So one switch-off is recorded once, not on every settings change. */
    private var recorded = false

    /** The end of the break already counted, so "take more minutes" on the reminder counts as another. */
    private var countedBreakEnd = 0L

    /** Whether the takeover could be drawn last time we looked, and whether losing it was counted. */
    private var overlayOk = true
    private var overlayRecorded = false

    private val accessibilityObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    override fun onCreate() {
        super.onCreate()
        blockingOn = BlockingState.isOn(this)
        // The session as the engine has it already, so the first notification names it rather than
        // saying nothing is running.
        state = Engine.state(this).value
        startForeground(NOTIFICATION_ID, SessionNotifier.build(this, state, blockingOn = blockingOn, breakEndsAt = 0))
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            false,
            accessibilityObserver,
        )
        scope.launch {
            Engine.state(this@SessionGuardService).filterNotNull().collect { next ->
                state = next
                if (!next.isActive) {
                    if (!blockingOn) release()
                    TakeoverOverlay.hide(this@SessionGuardService)
                    releaseScope.launch { SessionAlarms.schedule(applicationContext) }
                    stopSelf()
                } else {
                    refresh()
                }
            }
        }
        // Keep the reminder, break countdown and takeover current, and re-assert quiet/grey.
        scope.launch {
            var ticks = 0
            while (true) {
                delay(1_000)
                // Checked even while blocking is on, so losing the wall is caught before it matters.
                updateAlert()
                if (!blockingOn && ++ticks % 15 == 0) holdQuietAndGrey()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refresh()
        return START_STICKY
    }

    /** Re-reads whether blocking is on, records a switch-off once, and updates everything. */
    private fun refresh() {
        val nowOn = BlockingState.isOn(this)
        val wasOn = blockingOn
        blockingOn = nowOn
        when {
            wasOn && !nowOn -> {
                if (!recorded) {
                    recorded = true
                    // An emergency break sets its end before switching blocking off; anything else doesn't.
                    countedBreakEnd = BlockingState.breakEndsAt()
                    record(asBreak = BlockingState.isOnBreak())
                }
            }
            !wasOn && nowOn -> {
                recorded = false
                countedBreakEnd = 0L
                BlockingState.clearBreak()
                Engine.refresh() // Pick the session back up straight away.
            }
        }
        holdQuietAndGrey()
        updateAlert()
    }

    /**
     * Notices "display over other apps" being taken away while a session runs. It can't be stopped —
     * no app can hold its own permissions down — but the grace ends at once, it's counted like any
     * other escape, and the notification keeps asking for it back.
     */
    private fun checkOverlay() {
        val current = state ?: return
        if (!current.isActive || !current.fullScreenAlert) return
        val now = TakeoverOverlay.canShow(this)
        val was = overlayOk
        overlayOk = now
        if (was && !now) {
            BlockingState.clearBreak() // No wall to come back to, so the break stops being a favour.
            if (!overlayRecorded) {
                overlayRecorded = true
                val occurrence = current.active.firstOrNull()
                if (occurrence != null) {
                    scope.launch { Repository.get(this@SessionGuardService).recordPause(occurrence, System.currentTimeMillis()) }
                }
            }
        } else if (!was && now) {
            overlayRecorded = false
        }
    }

    /** Counts a way out of the running session: an emergency break, or blocking switched off otherwise. */
    private fun record(asBreak: Boolean) {
        val occurrence = state?.active?.firstOrNull() ?: return
        val repo = Repository.get(this)
        val at = System.currentTimeMillis()
        scope.launch { if (asBreak) repo.recordBreak(occurrence, at) else repo.recordPause(occurrence, at) }
    }

    /** Shows or hides the full-screen takeover and updates the ongoing notification for the phase. */
    private fun updateAlert() {
        checkOverlay()
        val breakEnd = BlockingState.breakEndsAt()
        if (!blockingOn && recorded && breakEnd > countedBreakEnd) {
            countedBreakEnd = breakEnd
            record(asBreak = true)
        }
        val current = state
        val takeover = !blockingOn &&
            current?.isActive == true &&
            current.fullScreenAlert &&
            !BlockingState.isOnBreak() &&
            !BlockingState.isOverlaySuppressed() &&
            !TakeoverOverlay.inCall(this)
        if (takeover) {
            val occurrence = current.active.maxByOrNull { it.end }
            val schedule = occurrence?.schedule
            TakeoverOverlay.show(
                this,
                schedule?.name ?: "your session",
                schedule?.breakMinutes ?: 1,
                schedule?.pauseEnabled == true,
                start = occurrence?.start ?: 0L,
                end = occurrence?.end ?: 0L,
                // A break was taken and blocking hasn't come back on since: the break has run out.
                afterBreak = BlockingState.breakEndsAt() > 0L,
                askMood = schedule?.moodAfterUnlock == true,
            )
        } else {
            TakeoverOverlay.hide(this)
        }
        // The break's end on the wall clock, to the second, so the notification counts down by itself.
        val breakEndsAt = if (!blockingOn && BlockingState.isOnBreak()) {
            (System.currentTimeMillis() + BlockingState.breakRemainingMs() + 500) / 1000 * 1000
        } else {
            0L
        }
        val overlayMissing = current?.isActive == true && current.fullScreenAlert && !overlayOk
        // Posted again only when what it says changes; checking each second costs nothing otherwise.
        // This only runs while a session does. Its own state can be a moment behind (a session's alarm
        // starts it before the engine looks again), so without a session in it, the engine's: the
        // notification never says "no session running" over a session that is.
        val shown = current?.takeIf { it.isActive } ?: Engine.state(this).value
        SessionNotifier.post(this, NOTIFICATION_ID, shown, blockingOn, breakEndsAt, overlayMissing)
    }

    /**
     * With the accessibility service off, keep the session's Do Not Disturb, held notifications and
     * greyscale (Android 15+ modes) going from here, so switching blocking off only unblocks apps.
     */
    private fun holdQuietAndGrey() {
        val current = state ?: return
        if (blockingOn || !current.isActive) return
        scope.launch {
            DndController.apply(this@SessionGuardService, current.dnd, current.hideNotifications)
            GreyscaleController.apply(this@SessionGuardService, wanted = current.greyscale)
        }
    }

    /** The session ended while blocking was off: give the phone its normal sound and colours back. */
    private fun release() {
        val context = applicationContext
        releaseScope.launch {
            GreyscaleController.apply(context, wanted = false)
            DndController.apply(context, DndMode.OFF, hide = false)
        }
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(accessibilityObserver)
        TakeoverOverlay.hide(this)
        scope.cancel()
        SessionNotifier.cancel(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 1

        /** Starts the guard, or wakes it, whenever a session is running. */
        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, SessionGuardService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, SessionGuardService::class.java)) }
        }
    }
}
