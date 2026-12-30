package app.bedtime.engine

import app.bedtime.unlock.Escalation
import app.bedtime.data.TextSource
import app.bedtime.data.PauseKind
import app.bedtime.data.AppLimit
import app.bedtime.data.LimitRules
import app.bedtime.data.OutOfTime
import app.bedtime.data.UnlockConfig
import app.bedtime.data.UsageDay
import app.bedtime.data.UseEvent

/**
 * The pause before opening an app: how long, how long "open anyway" lasts once you leave, and the key
 * that pass is kept under — the app itself, or a whole limit — with the apps it covers.
 */
data class PauseRule(
    val seconds: Int,
    /** How long the pass lasts once granted; null until you leave the apps. */
    val openMinutes: Int? = null,
    val passKey: String,
    val group: Set<String>,
    val kind: PauseKind = PauseKind.WAIT,
    val textLength: Int = 40,
    val textSource: TextSource = TextSource.WORDS,
    val growth: Int = 0,
    /** With [kind] asking why: at least this many words. */
    val askWords: Int = 0,
) {
    /** The wait for the [opens]th open today (1 = the first), grown by [growth] per open before it, at most 8×. */
    fun secondsFor(opens: Int): Int = if (growth <= 0) seconds else Escalation.waitSeconds(seconds, (opens - 1).coerceAtLeast(0), 1 + growth / 100f)

    /** The typing for the [opens]th open today, grown the same way, at most 3×. */
    fun textLengthFor(opens: Int): Int = if (growth <= 0) textLength else Escalation.textLength(textLength, (opens - 1).coerceAtLeast(0), 1 + growth / 100f)
}

/** Pure rules for limits: what holds today, how much time is left, and what counts as loosening. */
object Limits {
    /** [limits] as they stand on [today]: looser rules that have come due take over, due deletions go. */
    fun settle(limits: List<AppLimit>, today: Long): List<AppLimit> =
        limits.filterNot { it.deleteFromDay != null && today >= it.deleteFromDay }
            .map { if (it.next != null && today >= it.nextFromDay) it.copy(rules = it.next, next = null) else it }

    /** The limits in force on [today] that include [pkg]. */
    fun covering(limits: List<AppLimit>, pkg: String, today: Long): List<AppLimit> =
        settle(limits, today).filter { pkg in it.rules.apps }

    /**
     * Seconds of [limit]'s budget left for [pkg] on [usage]'s day, counting [unsaved] seconds not yet
     * written down. Null when there's no budget to run out of: none set, or lifted for the day.
     */
    fun secondsLeft(limit: AppLimit, pkg: String, usage: UsageDay, unsaved: Map<String, Long> = emptyMap()): Long? {
        val rules = limit.rules
        val minutes = rules.dailyMinutes ?: return null
        if (limit.id in usage.lifted) return null
        val counted = if (rules.shared) rules.apps else setOf(pkg)
        val used = counted.sumOf { (usage.seconds[it] ?: 0L) + (unsaved[it] ?: 0L) }
        return minutes * 60L + extraMinutes(limit, usage) * 60L - used
    }

    /** Minutes of more time given to [limit] on [usage]'s day, whether set by the limit or chosen then. */
    fun extraMinutes(limit: AppLimit, usage: UsageDay): Int {
        val chosen = usage.extraMinutes[limit.id].orEmpty()
        // Older entries, from before a length could be chosen, each gave the limit's set minutes.
        val older = ((usage.extras[limit.id]?.size ?: 0) - chosen.size).coerceAtLeast(0)
        return chosen.sum() + older * limit.rules.extraMinutes
    }

    /**
     * Seconds used on [usage]'s day as the budget sees it: all the apps together when they share it,
     * otherwise the most-used one, since that's the one closest to running out.
     */
    fun usedSeconds(limit: AppLimit, usage: UsageDay): Long {
        val each = limit.rules.apps.map { usage.seconds[it] ?: 0L }
        return if (limit.rules.shared) each.sum() else each.maxOrNull() ?: 0L
    }

    /** Seconds in [limit]'s apps over the 7 days ending [today], and how often more time was taken. */
    fun week(limit: AppLimit, days: List<UsageDay>, today: Long): Pair<Long, Int> {
        val recent = days.filter { it.day in (today - 6)..today }
        return recent.sumOf { day -> limit.rules.apps.sumOf { day.seconds[it] ?: 0L } } to
            recent.sumOf { it.extras[limit.id]?.size ?: 0 }
    }

    /** Opens counted on [usage]'s day as [limit] sees them: all its apps together when shared, else [pkg]'s. */
    fun opensUsed(limit: AppLimit, pkg: String, usage: UsageDay): Int =
        if (limit.rules.shared) limit.rules.apps.sumOf { usage.launches[it] ?: 0 } else usage.launches[pkg] ?: 0

    /**
     * Opens of [pkg] left today under [limit]: its daily ones, plus one for each time more was taken.
     * Null when there's no count to run out of: none set, or lifted for the day.
     */
    fun opensLeft(limit: AppLimit, pkg: String, usage: UsageDay): Int? {
        val opens = limit.rules.dailyOpens ?: return null
        if (limit.id in usage.lifted) return null
        return opens + (usage.extras[limit.id]?.size ?: 0) - opensUsed(limit, pkg, usage)
    }

    /** The first limit with no opens of [pkg] left today, if any: opening it again is what it stops. */
    fun outOfOpens(limits: List<AppLimit>, pkg: String, usage: UsageDay): AppLimit? =
        covering(limits, pkg, usage.day).firstOrNull { (opensLeft(it, pkg, usage) ?: 1) <= 0 }

    /** Same as [outOfOpens], incorporating Android Usage Access [events] when available. */
    fun outOfOpens(
        limits: List<AppLimit>,
        pkg: String,
        usage: UsageDay,
        events: List<UseEvent>,
        dayStartMillis: Long,
        now: Long,
    ): AppLimit? = covering(limits, pkg, usage.day).firstOrNull { limit ->
        (opensLeft(limit, pkg, effectiveUsage(limit, usage, events, dayStartMillis, now)) ?: 1) <= 0
    }

    /** The first limit whose budget for [pkg] has run out, if any. */
    fun exhausted(limits: List<AppLimit>, pkg: String, usage: UsageDay, unsaved: Map<String, Long> = emptyMap()): AppLimit? =
        covering(limits, pkg, usage.day).firstOrNull { (secondsLeft(it, pkg, usage, unsaved) ?: 1L) <= 0L }

    /** Same as [exhausted], incorporating Android Usage Access [events] when available. */
    fun exhausted(
        limits: List<AppLimit>,
        pkg: String,
        usage: UsageDay,
        events: List<UseEvent>,
        dayStartMillis: Long,
        now: Long,
        unsaved: Map<String, Long> = emptyMap(),
    ): AppLimit? = covering(limits, pkg, usage.day).firstOrNull { limit ->
        (secondsLeft(limit, pkg, effectiveUsage(limit, usage, events, dayStartMillis, now, unsaved)) ?: 1L) <= 0L
    }

    /** The least time left for [pkg] across its limits, or null if none of them has a budget. */
    fun leastLeft(limits: List<AppLimit>, pkg: String, usage: UsageDay, unsaved: Map<String, Long> = emptyMap()): Long? =
        covering(limits, pkg, usage.day).mapNotNull { secondsLeft(it, pkg, usage, unsaved) }.minOrNull()

    /** Same as [leastLeft], incorporating Android Usage Access [events] when available. */
    fun leastLeft(
        limits: List<AppLimit>,
        pkg: String,
        usage: UsageDay,
        events: List<UseEvent>,
        dayStartMillis: Long,
        now: Long,
        unsaved: Map<String, Long> = emptyMap(),
    ): Long? = covering(limits, pkg, usage.day).mapNotNull { limit ->
        secondsLeft(limit, pkg, effectiveUsage(limit, usage, events, dayStartMillis, now, unsaved))
    }.minOrNull()

    /**
     * Start of [limit]'s counting window on [today]: local midnight, or [AppLimit.createdAt] on its
     * creation day so a brand-new limit created mid-day starts fresh.
     */
    fun windowStart(limit: AppLimit, today: Long, dayStartMillis: Long): Long =
        if (limit.createdDay == today && limit.createdAt > dayStartMillis) limit.createdAt else dayStartMillis

    /**
     * Foreground seconds spent in each package of [packages] from Android [events] within
     * [windowStart]..[now], matching [app.bedtime.data.PhoneUsage]'s RESUMED / PAUSED / SCREEN_OFF rules.
     */
    fun androidSeconds(events: List<UseEvent>, packages: Set<String>, windowStart: Long, now: Long): Map<String, Long> {
        if (events.isEmpty() || packages.isEmpty() || now <= windowStart) return emptyMap()
        val out = mutableMapOf<String, Long>()
        var current: String? = null
        var started = 0L
        fun close(at: Long) {
            val pkg = current
            if (pkg != null && pkg in packages) {
                val a = maxOf(started, windowStart)
                val b = minOf(at, now)
                if (b > a) out[pkg] = (out[pkg] ?: 0L) + (b - a)
            }
            current = null
        }
        for (e in events.sortedBy { it.at }) {
            if (e.at > now) break
            when (e.kind) {
                UseEvent.Kind.RESUMED -> if (current != e.pkg) {
                    close(e.at)
                    current = e.pkg
                    started = e.at
                }
                UseEvent.Kind.PAUSED -> if (current == e.pkg) close(e.at)
                UseEvent.Kind.SCREEN_OFF -> close(e.at)
                UseEvent.Kind.UNLOCK -> Unit
            }
        }
        close(now)
        return out.mapValues { it.value / 1000L }.filterValues { it > 0L }
    }

    /**
     * Distinct visits to each package in [packages] from Android [events] within [windowStart]..[now],
     * counting only visits lasting at least [minVisitMs] (so brief cover/pause flashes and the live
     * arrival being checked right now aren't counted as completed opens) and merging returns within
     * [sameVisitMs] as the same visit (matching LimitTracker).
     */
    fun androidOpens(
        events: List<UseEvent>,
        packages: Set<String>,
        windowStart: Long,
        now: Long,
        sameVisitMs: Long = 60_000L,
        minVisitMs: Long = 3_000L,
    ): Map<String, Int> {
        if (events.isEmpty() || packages.isEmpty() || now <= windowStart) return emptyMap()
        val out = mutableMapOf<String, Int>()
        var current: String? = null
        var started = 0L
        val lastLeft = mutableMapOf<String, Long>()
        fun close(at: Long) {
            val pkg = current
            current = null
            if (pkg == null) return
            val a = maxOf(started, windowStart)
            val b = minOf(at, now)
            if (pkg in packages && started >= windowStart && b - a >= minVisitMs) {
                val prevLeft = lastLeft[pkg]
                if (prevLeft == null || started - prevLeft >= sameVisitMs) {
                    out[pkg] = (out[pkg] ?: 0) + 1
                }
                lastLeft[pkg] = b
            }
        }
        for (e in events.sortedBy { it.at }) {
            if (e.at > now) break
            when (e.kind) {
                UseEvent.Kind.RESUMED -> if (current != e.pkg) {
                    close(e.at)
                    current = e.pkg
                    started = e.at
                }
                UseEvent.Kind.PAUSED -> if (current == e.pkg) close(e.at)
                UseEvent.Kind.SCREEN_OFF -> close(e.at)
                UseEvent.Kind.UNLOCK -> Unit
            }
        }
        close(now)
        return out
    }

    /**
     * Effective [UsageDay] for [limit] up to [now], folding in [pending] seconds and Android Usage
     * Access [events] (when available). Callers should NOT pass [pending] again to [secondsLeft].
     */
    fun effectiveUsage(
        limit: AppLimit,
        usage: UsageDay,
        events: List<UseEvent>,
        dayStartMillis: Long,
        now: Long,
        pending: Map<String, Long> = emptyMap(),
    ): UsageDay {
        val pkgs = limit.rules.apps
        if (events.isEmpty()) {
            if (pending.isEmpty()) return usage
            return usage.copy(seconds = usage.seconds + pending.map { (k, v) -> k to (usage.seconds[k] ?: 0L) + v })
        }
        val start = windowStart(limit, usage.day, dayStartMillis)
        val aSec = androidSeconds(events, pkgs, start, now)
        val aOpens = if (limit.rules.dailyOpens != null) androidOpens(events, pkgs, start, now) else emptyMap()
        val freshToday = limit.createdDay == usage.day && limit.createdAt > dayStartMillis
        val mergedSec = usage.seconds + pkgs.associateWith { pkg ->
            val android = aSec[pkg] ?: 0L
            val pend = pending[pkg] ?: 0L
            if (freshToday) maxOf(android, pend) else maxOf((usage.seconds[pkg] ?: 0L) + pend, android)
        }
        val mergedOpens = if (limit.rules.dailyOpens == null) {
            usage.launches
        } else {
            usage.launches + pkgs.associateWith { pkg ->
                val android = aOpens[pkg] ?: 0
                if (freshToday) android else maxOf(usage.launches[pkg] ?: 0, android)
            }
        }
        return usage.copy(seconds = mergedSec, launches = mergedOpens)
    }

    /**
     * The pause before opening [pkg] if any limit asks for one: the longest pause, with its time open,
     * and the pass that "open anyway" grants — for the app alone, or for all of the strictest limit's
     * apps when it says so.
     */
    fun pauseFor(limits: List<AppLimit>, pkg: String, today: Long): PauseRule? {
        val pausing = covering(limits, pkg, today).filter { (it.rules.pauseSeconds ?: 0) > 0 }
        val strictest = pausing.maxByOrNull { it.rules.pauseSeconds ?: 0 } ?: return null
        return PauseRule(
            seconds = strictest.rules.pauseSeconds ?: 0,
            openMinutes = strictest.rules.openMinutes,
            passKey = if (strictest.rules.pauseForGroup) "limit:${strictest.id}" else pkg,
            group = if (strictest.rules.pauseForGroup) strictest.rules.apps else setOf(pkg),
            kind = strictest.rules.pauseKind,
            textLength = strictest.rules.pauseTextLength,
            textSource = strictest.rules.pauseTextSource,
            growth = strictest.rules.pauseGrowth,
            askWords = strictest.rules.askWords,
        )
    }

    /**
     * Stores [edited] over [existing] on [today]. Anything that makes the limit stricter applies at
     * once. Anything that loosens it — fewer apps, a shorter pause, more minutes, an easier way to
     * get more — is saved but waits for midnight, so it can't be used to get round today's limit.
     * A limit made today can be changed freely until the day ends: nothing has been given up yet.
     */
    fun save(existing: AppLimit?, edited: AppLimit, today: Long, now: Long = System.currentTimeMillis()): AppLimit {
        if (existing == null) return edited.copy(next = null, deleteFromDay = null, createdDay = today, createdAt = now)
        val current = settle(listOf(existing), today).firstOrNull() ?: existing
        val base = edited.copy(createdDay = current.createdDay, createdAt = current.createdAt, deleteFromDay = null)
        return when {
            current.createdDay == today || !isLooser(current.rules, edited.rules) -> base.copy(next = null)
            else -> base.copy(rules = current.rules, next = edited.rules, nextFromDay = today + 1)
        }
    }

    /** Deletes now if the limit was made today; otherwise marks it to go at midnight. Null means gone. */
    fun delete(existing: AppLimit, today: Long): AppLimit? =
        if (existing.createdDay == today) null else existing.copy(deleteFromDay = today + 1)

    /** Whether [new] lets you off more lightly than [old] in any way at all. */
    fun isLooser(old: LimitRules, new: LimitRules): Boolean =
        !new.apps.containsAll(old.apps) ||
            (new.pauseSeconds ?: 0) < (old.pauseSeconds ?: 0) ||
            ((old.pauseSeconds ?: 0) > 0 && old.openMinutes != null && (new.openMinutes ?: Int.MAX_VALUE) > old.openMinutes) ||
            ((old.pauseSeconds ?: 0) > 0 && !old.pauseForGroup && new.pauseForGroup) ||
            ((old.pauseSeconds ?: 0) > 0 && pauseLooser(old, new)) ||
            budgetLooser(old, new) ||
            opensLooser(old, new) ||
            isLooser(old.unlock, new.unlock)

    /**
     * Typing swapped for a wait or journal, a wait swapped for a journal, a worded journal swapped for
     * a plain wait, fewer words or characters required, or a pause that grows less with each open.
     */
    private fun pauseLooser(old: LimitRules, new: LimitRules): Boolean =
        (old.pauseKind == PauseKind.TYPING && new.pauseKind != PauseKind.TYPING) ||
            (old.pauseKind == PauseKind.WAIT && new.pauseKind == PauseKind.ASK) ||
            (old.pauseKind == PauseKind.ASK && new.pauseKind == PauseKind.WAIT && old.askWords > 0) ||
            (old.pauseKind == PauseKind.ASK && new.pauseKind == PauseKind.ASK && new.askWords < old.askWords) ||
            (old.pauseKind == PauseKind.TYPING && new.pauseKind == PauseKind.TYPING && new.pauseTextLength < old.pauseTextLength) ||
            new.pauseGrowth < old.pauseGrowth

    private fun budgetLooser(old: LimitRules, new: LimitRules): Boolean {
        val oldMinutes = old.dailyMinutes ?: return false
        val newMinutes = new.dailyMinutes ?: return true
        if (newMinutes > oldMinutes) return true
        // "Each app gets the minutes in full" allows more than "shared between them".
        if (old.shared && !new.shared && new.apps.size > 1) return true
        if (new.outOfTime.ordinal > old.outOfTime.ordinal) return true
        return new.outOfTime == OutOfTime.MORE_TIME && old.outOfTime == OutOfTime.MORE_TIME && new.extraMinutes > old.extraMinutes
    }

    /** More opens, none counted any more, or shared opens split between the apps. */
    private fun opensLooser(old: LimitRules, new: LimitRules): Boolean {
        val oldOpens = old.dailyOpens ?: return false
        val newOpens = new.dailyOpens ?: return true
        if (newOpens > oldOpens) return true
        if (old.shared && !new.shared && new.apps.size > 1) return true
        // With no budget of minutes, how running out ends is the opens' alone.
        return old.dailyMinutes == null && new.outOfTime.ordinal > old.outOfTime.ordinal
    }

    /** Whether the unlock steps got easier: a step dropped, or made shorter. */
    fun isLooser(old: UnlockConfig, new: UnlockConfig): Boolean =
        (old.waitEnabled && (!new.waitEnabled || new.waitDurationSeconds < old.waitDurationSeconds)) ||
            (old.textEnabled && (!new.textEnabled || new.textLength < old.textLength)) ||
            (old.writeEnabled && (!new.writeEnabled || new.writeWords < old.writeWords)) ||
            (old.passwordEnabled && old.hasPassword && !new.passwordEnabled) ||
            (old.escalate && (!new.escalate || new.escalateFactor < old.escalateFactor))
}
