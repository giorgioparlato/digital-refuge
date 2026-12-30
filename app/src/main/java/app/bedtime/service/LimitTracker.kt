package app.bedtime.service

import app.bedtime.data.PauseKind
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import app.bedtime.apps.AppCatalog
import app.bedtime.data.AppLimit
import app.bedtime.data.Problems
import app.bedtime.data.Repository
import app.bedtime.data.UsageDay
import app.bedtime.data.UseEvent
import app.bedtime.engine.Limits
import app.bedtime.ui.blocked.BlockedActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * "Open anyway" passes from the pause before opening: for a set time from then, coming and going as you
 * like, or, without one, until you leave (back within a minute is the same visit). A pass is kept under
 * a key: the app's own package, or a whole limit's when "open anyway" lets you into all of its apps.
 * Kept in memory only: a restart asks afresh.
 */
object LimitPasses {
    private class Pass(val grantedAt: Long, var leftAt: Long? = null, var entered: Boolean = false)

    /** Long enough for the app to come up after "open anyway", short enough not to be saved for later. */
    private const val ON_ITS_WAY_MS = 15_000L

    private val passes = mutableMapOf<String, Pass>()

    @Synchronized
    fun grant(key: String, now: Long) {
        passes[key] = Pass(now)
    }

    /** Back this soon after leaving, without a set time open, is the same visit. */
    const val SAME_VISIT_MS = 60_000L

    /** An app under [key] just came to the front: whether it may, without the pause; [openMs] the time it's open for, or null. */
    @Synchronized
    fun admit(key: String, openMs: Long?, now: Long): Boolean {
        val pass = passes[key] ?: return false
        val left = pass.leftAt
        val ok = when {
            openMs != null -> now - pass.grantedAt < openMs
            left != null -> now - left <= SAME_VISIT_MS
            !pass.entered -> now - pass.grantedAt < ON_ITS_WAY_MS
            else -> true
        }
        if (ok) {
            pass.entered = true
            pass.leftAt = null
        } else {
            passes.remove(key)
        }
        return ok
    }

    /** When [key]'s time open, [openMs] long, is over; null without a pass. */
    @Synchronized
    fun endsAt(key: String, openMs: Long): Long? = passes[key]?.let { it.grantedAt + openMs }

    /** The app that came in under [key] went to the background; the minute to come back starts now. */
    @Synchronized
    fun left(key: String, now: Long) {
        passes[key]?.takeIf { it.entered }?.leftAt = now
    }
}

/**
 * Counts the time spent in apps that have a limit, and steps in when one is due: the pause before
 * opening, or the cover once a day's minutes are gone. Driven by [BlockerService], which knows what
 * is in front; the counting is by window changes, so it is close rather than exact.
 */
internal class LimitTracker(
    private val context: Context,
    private val scope: CoroutineScope,
    /** For writes, which must finish even as the service goes away. */
    private val writeScope: CoroutineScope,
) {
    private val repo = Repository.get(context)
    private val handler = Handler(Looper.getMainLooper())

    /** Set by [BlockerService] from the settings. */
    var limits: List<AppLimit> = emptyList()

    /** The latest saved usage, newest day last. */
    private var usage: List<UsageDay> = emptyList()

    /** The app in front, whether or not it's limited, and since when we've counted it (elapsed realtime). */
    private var current: String? = null
    private var since = 0L

    /** The pass the app in front came in on, which starts its grace when it's left, and the apps it covers. */
    private var currentPass: String? = null
    private var currentPassApps: Set<String> = emptySet()

    /** The app in front that was let in (not covered), and when each such app was last left (elapsed realtime). */
    private var letIn: String? = null
    private val lastLeft = mutableMapOf<String, Long>()

    /** Milliseconds counted but not yet written down, by package. */
    private val unsaved = mutableMapOf<String, Long>()

    /** Seconds sent to storage but not yet seen coming back, so they aren't briefly forgotten. */
    private val writing = mutableMapOf<String, Long>()

    /** Packages already told "a minute left" today, so the toast comes once. */
    private val warned = mutableSetOf<String>()
    private var warnedDay = 0L

    /** Today's Android Usage Access events, cached briefly so limits count time even while accessibility was off. */
    @Volatile private var androidEvents: List<UseEvent> = emptyList()
    @Volatile private var androidFetchedAt = 0L
    @Volatile private var androidDay = 0L

    private val tick = Runnable { onTick() }

    fun start() {
        scope.launch {
            repo.usage.collect {
                usage = it
                writing.clear()
            }
        }
        refreshAndroidEventsAsync()
    }

    private fun refreshAndroidEventsAsync() {
        scope.launch(Dispatchers.IO) { readAndroidEvents() }
    }

    private fun readAndroidEvents(): List<UseEvent> {
        val now = System.currentTimeMillis()
        val day = today()
        val events = UsageReader.todayEvents(context, now = now)
        androidEvents = events
        androidFetchedAt = SystemClock.elapsedRealtime()
        androidDay = day
        return events
    }

    /** Returns today's Android events, refreshing synchronously only when stale by >10 s or on a new day. */
    private fun currentAndroidEvents(): List<UseEvent> {
        val day = today()
        val stale = androidDay != day || SystemClock.elapsedRealtime() - androidFetchedAt > ANDROID_STALE_MS
        return if (stale) readAndroidEvents() else androidEvents
    }

    private fun today(): Long = LocalDate.now().toEpochDay()

    private fun todayUsage(): UsageDay = usage.lastOrNull { it.day == today() } ?: UsageDay(today())

    private fun limited(pkg: String): Boolean = limits.any { pkg in it.rules.apps }

    private var closing: Runnable? = null

    /**
     * Once [key]'s time open is over: the pause again over whichever of its apps is in front, and "how do
     * you feel now?" where one of [pkg]'s limits asks it.
     */
    private fun closeWhenOver(pkg: String, key: String, openMs: Long, minutes: Int) {
        val end = LimitPasses.endsAt(key, openMs) ?: return
        closing?.let(handler::removeCallbacks)
        closing = Runnable {
            closing = null
            val inFront = current
            if (inFront != null && inFront in currentPassApps) {
                // As a new arrival: the pass has run out, so it's the pause.
                letIn = null
                check(inFront, arrived = true)
            }
            if (limits.any { pkg in it.rules.apps && it.rules.moodAfter && it.rules.openMinutes != null }) onLeft?.invoke(pkg, minutes)
        }.also { handler.postDelayed(it, (end - System.currentTimeMillis()).coerceAtLeast(0L)) }
    }

    /** An app with a limit left after a while in it, and for how many minutes: for "how do you feel now?". */
    var onLeft: ((pkg: String, minutes: Int) -> Unit)? = null

    /** Time in the apps of limits that ask, across going between them and coming back within their grace. */
    private var moodSpent = 0L
    private var moodLater: Runnable? = null
    private var moodApps = emptySet<String>()

    /**
     * "How do you feel now?" about [pkg], a minute after leaving the [asking] limits' apps, unless
     * you're back first: back that soon, it's the same visit.
     */
    private fun askOnceClosed(pkg: String, asking: List<AppLimit>) {
        val minutes = (moodSpent / 60_000L).coerceAtLeast(1).toInt()
        val grace = LimitPasses.SAME_VISIT_MS / 60_000L
        moodApps = asking.flatMap { it.rules.apps }.toSet()
        moodLater?.let(handler::removeCallbacks)
        moodLater = Runnable {
            moodLater = null
            moodApps = emptySet()
            moodSpent = 0L
            onLeft?.invoke(pkg, minutes)
        }.also { handler.postDelayed(it, grace * 60_000L) }
    }

    /**
     * [pkg] is now in front, or nothing is (the screen went off). Returns true if it's a different
     * app from the one before, which is when the pause before opening is due.
     */
    fun moveTo(pkg: String?): Boolean {
        val previous = current
        if (pkg == previous) return false
        stopCounting()
        // Going straight from one of a pass's apps to another isn't leaving it.
        if (pkg == null || pkg !in currentPassApps) {
            currentPass?.let { LimitPasses.left(it, System.currentTimeMillis()) }
            currentPass = null
            currentPassApps = emptySet()
        }
        // Back in a limit's apps within the minute that's the same visit: not asked yet.
        if (pkg != null && pkg in moodApps) moodLater?.let {
            handler.removeCallbacks(it)
            moodLater = null
        }
        // Only a visit that was let in can be "back within a minute"; one stopped at a cover wasn't an open.
        if (previous != null && previous == letIn) {
            lastLeft[previous] = SystemClock.elapsedRealtime()
            // With a time open, it's asked when that's over instead.
            val asking = limits.filter { previous in it.rules.apps && it.rules.moodAfter && it.rules.openMinutes == null }
            if (asking.isNotEmpty()) {
                moodSpent += SystemClock.elapsedRealtime() - since
                when {
                    // The phone put down: the stretch is over, and there's no one to ask.
                    pkg == null -> moodSpent = 0L
                    limited(pkg) -> Unit
                    moodSpent < AFTER_MS -> moodSpent = 0L
                    else -> askOnceClosed(previous, asking)
                }
            }
        }
        letIn = null
        current = pkg
        since = SystemClock.elapsedRealtime()
        return true
    }

    /**
     * Applies [pkg]'s limits now that it's in front: the cover if its minutes are gone, otherwise the
     * pause if it has just [arrived]. Returns true if something was put over it.
     */
    fun check(pkg: String, arrived: Boolean): Boolean {
        if (!limited(pkg)) return false
        val day = todayUsage()
        val pending = pendingSeconds()
        val now = System.currentTimeMillis()
        val dayStart = UsageReader.dayStartMillis(day.day)
        val events = currentAndroidEvents()
        Limits.exhausted(limits, pkg, day, events, dayStart, now, pending)?.let { limit ->
            // Written down first, so the cover sees the same minutes we do.
            flush()
            cover(BlockedActivity.limitIntent(context, pkg, limit.id))
            return true
        }
        if (arrived) {
            // Back within a minute is the same visit, not another open.
            val fresh = lastLeft[pkg]?.let { SystemClock.elapsedRealtime() - it < OPEN_AGAIN_MS } != true
            if (fresh) {
                Limits.outOfOpens(limits, pkg, day, events, dayStart, now)?.let { limit ->
                    cover(BlockedActivity.limitIntent(context, pkg, limit.id, opens = true))
                    return true
                }
            }
            val pause = Limits.pauseFor(limits, pkg, day.day)
            if (pause != null) {
                val openMs = pause.openMinutes?.let { it * 60_000L }
                if (LimitPasses.admit(pause.passKey, openMs, System.currentTimeMillis())) {
                    currentPass = pause.passKey
                    currentPassApps = pause.group
                    if (openMs != null) closeWhenOver(pkg, pause.passKey, openMs, pause.openMinutes ?: 0)
                } else {
                    writeScope.launch { repo.recordOpen(day.day, pkg) }
                    // A pass for the whole limit counts its apps' openings together, too.
                    val opens = pause.group.sumOf { day.opens[it] ?: 0 } + 1
                    cover(
                        BlockedActivity.pauseIntent(
                            context, pkg, pause.secondsFor(opens), opens, pause.passKey,
                            typing = if (pause.kind == PauseKind.TYPING) pause.textLengthFor(opens) else 0,
                            source = pause.textSource,
                            ask = pause.kind == PauseKind.ASK,
                            askWords = pause.askWords,
                        ),
                    )
                    return true
                }
            }
            if (fresh && limits.any { pkg in it.rules.apps && it.rules.dailyOpens != null }) writeScope.launch { repo.recordLaunch(day.day, pkg) }
            letIn = pkg
        }
        scheduleTick(pkg)
        return false
    }

    /** Writes down what has been counted, e.g. as the screen goes off. */
    fun flush() {
        if (current != null) {
            stopCounting()
            since = SystemClock.elapsedRealtime()
        }
        save()
    }

    fun stop() {
        handler.removeCallbacks(tick)
        moveTo(null)
        save()
    }

    /** Adds the time since [since] to the app in front, if it's one being counted. */
    private fun stopCounting() {
        handler.removeCallbacks(tick)
        val pkg = current ?: return
        if (!limited(pkg)) return
        val ms = SystemClock.elapsedRealtime() - since
        if (ms > 0) unsaved[pkg] = (unsaved[pkg] ?: 0L) + ms
    }

    private fun pendingSeconds(): Map<String, Long> {
        val running = current?.takeIf { limited(it) }?.let { it to SystemClock.elapsedRealtime() - since }
        return (unsaved.keys + writing.keys + listOfNotNull(running?.first)).associateWith { pkg ->
            (writing[pkg] ?: 0L) + ((unsaved[pkg] ?: 0L) + (if (pkg == running?.first) running.second else 0L)) / 1000
        }
    }

    private fun save() {
        if (unsaved.isEmpty()) return
        val seconds = unsaved.mapValues { it.value / 1000 }.filterValues { it > 0 }
        // Keep the leftover milliseconds, so short visits still add up.
        unsaved.replaceAll { _, ms -> ms % 1000 }
        if (seconds.isEmpty()) return
        seconds.forEach { (pkg, s) -> writing[pkg] = (writing[pkg] ?: 0L) + s }
        val day = today()
        writeScope.launch { repo.addUsage(day, seconds) }
    }

    /** While a limited app is in front, look again when its time runs out, and at least each minute. */
    private fun scheduleTick(pkg: String) {
        handler.removeCallbacks(tick)
        val day = todayUsage()
        val now = System.currentTimeMillis()
        val left = Limits.leastLeft(limits, pkg, day, androidEvents, UsageReader.dayStartMillis(day.day), now, pendingSeconds())
        val wait = if (left == null) 60_000L else ((left - if (left > 60) 60 else 0) * 1000L).coerceIn(1_000L, 60_000L)
        handler.postDelayed(tick, wait)
    }

    private fun onTick() {
        val pkg = current ?: return
        flush()
        val day = todayUsage()
        val now = System.currentTimeMillis()
        val events = currentAndroidEvents()
        val left = Limits.leastLeft(limits, pkg, day, events, UsageReader.dayStartMillis(day.day), now, pendingSeconds())
        if (left != null && left in 1..60) warn(pkg)
        check(pkg, arrived = false)
    }

    private fun warn(pkg: String) {
        if (warnedDay != today()) {
            warned.clear()
            warnedDay = today()
        }
        if (!warned.add(pkg)) return
        val label = AppCatalog.label(context, pkg)
        Toast.makeText(context, "about a minute of $label left today".lowercase(), Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Coming back to an app sooner than this after leaving it isn't counted as opening it again. */
        const val OPEN_AGAIN_MS = 60_000L

        /** At least this long in a limit's apps, for leaving them to ask "how do you feel now?", where the limit does. */
        const val AFTER_MS = 60_000L

        /** How long today's cached Android Usage Access events stay fresh before re-querying. */
        const val ANDROID_STALE_MS = 10_000L
    }

    private fun cover(intent: android.content.Intent) {
        handler.removeCallbacks(tick)
        Problems.attempt("covering a limited app") { context.startActivity(intent) }
    }
}
