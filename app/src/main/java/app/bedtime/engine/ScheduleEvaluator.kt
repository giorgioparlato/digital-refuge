package app.bedtime.engine

import app.bedtime.data.DndMode
import app.bedtime.data.RuntimeState
import app.bedtime.data.Schedule
import app.bedtime.data.ScheduleKind
import app.bedtime.data.ScheduleOverride
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One concrete session of a schedule or run of a block, as epoch-millis [start, end). */
data class Occurrence(val schedule: Schedule, val start: Long, val end: Long)

/** What should be enforced right now. */
data class ActiveState(
    val active: List<Occurrence>,
    /** Next instant at which the result of [ScheduleEvaluator.evaluate] can change. */
    val nextBoundary: Long?,
) {
    val isActive: Boolean get() = active.isNotEmpty()

    val blocked: Set<String> = active.flatMapTo(mutableSetOf()) { it.schedule.shut }

    val greyscale: Boolean = active.any { it.schedule.greyscale }

    /** Strongest Do Not Disturb mode among active sessions. */
    val dnd: DndMode = active.maxOfOrNull { it.schedule.dnd } ?: DndMode.OFF

    val hideNotifications: Boolean = active.any { it.schedule.hideNotifications }

    /** Strictest wins: one lax block running alongside a firm schedule can't loosen the firm one. */
    val lockSettings: Boolean = active.any { it.schedule.lockSettings }

    val fullScreenAlert: Boolean = active.any { it.schedule.fullScreenAlert }

    /** Null when no active schedule shuts all but some apps; otherwise only the apps *every* such schedule allows. */
    val allowlist: Set<String>? = active
        .filter { it.schedule.allowsOnly }
        .map { it.schedule.allowed }
        .reduceOrNull { a, b -> a intersect b }

    /** The session whose quiet home screen shows, if any does. */
    val minimalOccurrence: Occurrence? get() = active.firstOrNull { it.schedule.minimalMode }

    /**
     * The apps on the quiet home screen: its schedule's own list, or the ones it allows; never one that
     * a running session shuts. Null shows your usual home apps, less the shut ones.
     */
    val quietHomeApps: Set<String>?
        get() {
            val schedule = minimalOccurrence?.schedule ?: return null
            val own = schedule.homeApps ?: schedule.allowed.takeIf { schedule.allowsOnly } ?: allowlist ?: return null
            return (allowlist?.let { own intersect it } ?: own) - blocked
        }

    fun occurrenceOf(scheduleId: String): Occurrence? = active.firstOrNull { it.schedule.id == scheduleId }

    /** The active occurrence that forbids [pkg], preferring an explicit block over minimal mode. */
    fun blockerOf(pkg: String): Occurrence? =
        active.firstOrNull { pkg in it.schedule.shut }
            ?: active.firstOrNull { it.schedule.allowsOnly && pkg !in it.schedule.allowed }

    companion object {
        val Idle = ActiveState(emptyList(), null)
    }
}

object ScheduleEvaluator {

    fun evaluate(now: Long, zone: ZoneId, schedules: List<Schedule>, runtime: RuntimeState): ActiveState {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val active = mutableListOf<Occurrence>()
        val boundaries = mutableListOf<Long>()

        for (schedule in schedules) {
            val candidates = if (schedule.kind == ScheduleKind.BLOCK) {
                // A block has at most one occurrence: its current run, if started.
                listOfNotNull(runtime.activeRuns[schedule.id]?.let { Occurrence(schedule, it.start, it.end) })
            } else {
                if (!schedule.enabled) continue
                // Yesterday covers sessions that cross midnight; a week ahead finds the next start.
                occurrences(schedule, today.minusDays(1), 9, zone)
            }
            val override = runtime.overrides[schedule.id]
            override?.pausedUntil?.let { boundaries += it }
            for (occurrence in candidates) {
                val effective = if (schedule.kind == ScheduleKind.RECURRING) adjusted(occurrence, override) ?: continue else occurrence
                boundaries += effective.start
                boundaries += effective.end
                if (now >= effective.start && now < effective.end && !isSuppressed(override, effective, now)) {
                    active += effective
                }
            }
        }
        return ActiveState(active, boundaries.filter { it > now }.minOrNull())
    }

    /**
     * Next time [schedule] starts after [now], taking any planned skip or shift in [override] into
     * account. Blocks never start by themselves.
     */
    fun nextStart(schedule: Schedule, now: Long, zone: ZoneId, override: ScheduleOverride? = null): Long? {
        if (!schedule.enabled || schedule.isBlock) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return occurrences(schedule, today.minusDays(1), 9, zone)
            .mapNotNull { adjusted(it, override) }
            .map { it.start }
            .firstOrNull { it > now }
    }

    /**
     * The next regular (unadjusted) occurrence of [schedule] that can still be skipped or shifted:
     * if [override] already targets a still-upcoming (or currently skipped) occurrence, that one;
     * otherwise the next occurrence whose regular start is after [now].
     */
    fun targetOccurrence(schedule: Schedule, now: Long, zone: ZoneId, override: ScheduleOverride? = null): Occurrence? {
        if (!schedule.enabled || schedule.isBlock) return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val list = occurrences(schedule, today.minusDays(1), 9, zone)
        if (override != null) {
            override.skippedOccurrenceStart?.let { target ->
                list.firstOrNull { it.start == target && it.end > now }?.let { return it }
            }
            override.shiftedOccurrenceStart?.takeIf { override.shiftMinutes != 0 }?.let { target ->
                list.firstOrNull { it.start == target }?.let { occ ->
                    val shifted = adjusted(occ, override)
                    if (shifted != null && shifted.start > now) return occ
                }
            }
        }
        return list.firstOrNull { it.start > now }
    }

    /**
     * [occurrence] after any planned skip or shift in [override]; null if this occurrence is skipped.
     * Shifting later keeps the regular end time unless the new start reaches or passes it, in which
     * case the whole window moves by the same offset so the session keeps its duration.
     */
    internal fun adjusted(occurrence: Occurrence, override: ScheduleOverride?): Occurrence? {
        if (override == null) return occurrence
        if (override.skippedOccurrenceStart == occurrence.start) return null
        if (override.shiftedOccurrenceStart == occurrence.start && override.shiftMinutes != 0) {
            val delta = override.shiftMinutes * 60_000L
            val newStart = occurrence.start + delta
            val newEnd = if (newStart < occurrence.end) occurrence.end else occurrence.end + delta
            return occurrence.copy(start = newStart, end = newEnd)
        }
        return occurrence
    }

    fun occurrences(schedule: Schedule, from: LocalDate, count: Int, zone: ZoneId): List<Occurrence> =
        (0 until count).mapNotNull { i ->
            val day = from.plusDays(i.toLong())
            if (day.dayOfWeek.value !in schedule.days) return@mapNotNull null
            val endDay = if (schedule.endMinute <= schedule.startMinute) day.plusDays(1) else day
            Occurrence(schedule, epoch(day, schedule.startMinute, zone), epoch(endDay, schedule.endMinute, zone))
        }

    private fun epoch(day: LocalDate, minuteOfDay: Int, zone: ZoneId): Long =
        day.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli()

    private fun isSuppressed(override: ScheduleOverride?, occurrence: Occurrence, now: Long): Boolean =
        override != null &&
            (override.endedOccurrenceStart == occurrence.start || (override.pausedUntil ?: 0L) > now)
}
