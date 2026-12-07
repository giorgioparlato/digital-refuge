package app.bedtime.engine

import app.bedtime.data.AppLimit
import app.bedtime.data.AppSettings
import app.bedtime.data.LimitRules
import app.bedtime.data.MoodMark
import app.bedtime.data.Moods
import app.bedtime.data.PauseKind
import app.bedtime.data.Schedule
import app.bedtime.data.ScheduleKind
import app.bedtime.data.SessionLog
import app.bedtime.data.UsageDay
import app.bedtime.data.UseDay
import app.bedtime.data.Worth
import app.bedtime.data.WorthAnswer
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Where tapping an insight suggestion's action takes you. */
sealed class NudgeAction {
    data class NewLimit(val draft: AppLimit) : NudgeAction()
    data class NewSchedule(val draft: Schedule) : NudgeAction()
    data class EditLimit(val limitId: String) : NudgeAction()
    data class EditSchedule(val scheduleId: String) : NudgeAction()
}

/** One calm, relative-ranked suggestion derived purely on-device from the user's own history. */
data class InsightNudge(
    /** Stable key for 30-day dismissal, e.g. "worth:com.instagram.android" or "peak_hour:21". */
    val key: String,
    /** Short quiet category shown above the copy, e.g. "worth it" or "heaviest hour". */
    val tag: String,
    /** Plain lowercase observation + suggestion. */
    val message: String,
    /** Primary action button label. */
    val actionLabel: String,
    /** Destination editor (pre-filled new draft or existing rule). */
    val action: NudgeAction,
)

/** Everything [InsightNudges.pick] needs, kept pure for deterministic evaluation and unit testing. */
data class NudgeInputs(
    val today: Long,
    val zone: ZoneId,
    val days: Map<Long, UseDay>,
    val worth: List<WorthAnswer>,
    val history: List<SessionLog>,
    val usage: List<UsageDay>,
    val limits: List<AppLimit>,
    val schedules: List<Schedule>,
    val distractingApps: Set<String>,
    val moodMarks: List<MoodMark>,
    val journalEnabled: Boolean,
    val moodsEnabled: Boolean,
    val enabled: Boolean,
    val dismissed: Map<String, Long>,
    val quietDay: Long,
    val is24Hour: Boolean = false,
    val label: (String) -> String = { it },
)

/**
 * Pure, deterministic suggestion engine for Insights.
 *
 * Uses relative ranking against the user's own baseline (with small sample-size guards) rather than
 * global absolute cutoffs, and returns at most one suggestion at a time.
 */
object InsightNudges {
    /** Days a dismissed suggestion stays quiet before it can surface again. */
    const val DISMISS_COOLDOWN_DAYS = 30L

    /** Days Insights stays completely quiet after dismissing any suggestion (rest of that day). */
    const val QUIET_AFTER_DISMISS_DAYS = 1L

    private const val WORTH_WINDOW_DAYS = 30L
    private const val RECENT_WINDOW_DAYS = 14L
    private const val OPENS_WINDOW_DAYS = 7L
    private const val MIN_DAYS = 3
    private const val EDGE_MINUTES = 20L
    private const val MIN_SESSION_FOR_EDGE_MIN = 60L

    /** Records a dismissal (30-day per-suggestion cooldown + rest-of-day quiet) and prunes old entries. */
    fun dismiss(settings: AppSettings, key: String, today: Long): AppSettings {
        val active = settings.dismissedNudges.filterValues { today - it < DISMISS_COOLDOWN_DAYS }
        return settings.copy(
            dismissedNudges = active + (key to today),
            nudgeQuietDay = today,
        )
    }

    /** Picks at most one suggestion in priority order, or null when disabled, quiet, or nothing stands out. */
    fun pick(input: NudgeInputs): InsightNudge? {
        if (!input.enabled) return null
        if (input.quietDay > 0L && input.today - input.quietDay < QUIET_AFTER_DISMISS_DAYS) return null

        val activeLimits = input.limits.filter { it.deleteFromDay == null || it.deleteFromDay > input.today }
        val coveredApps = activeLimits.flatMap { it.rules.apps }.toSet()
        val pausedApps = activeLimits.filter { (it.rules.pauseSeconds ?: 0) > 0 }.flatMap { it.rules.apps }.toSet()
        val dailyBudgetApps = activeLimits.filter { it.rules.dailyMinutes != null || it.rules.dailyOpens != null }
            .flatMap { it.rules.apps }.toSet()
        val journalPausedApps = activeLimits.filter { (it.rules.pauseSeconds ?: 0) > 0 && it.rules.pauseKind == PauseKind.ASK }
            .flatMap { it.rules.apps }.toSet()
        val coveredHours = coveredHours(input.schedules)

        return notWorthIt(input, coveredApps)
            ?: mostEscapedSchedule(input)
            ?: mostExtendedLimit(input, activeLimits)
            ?: heaviestDistractingHour(input, coveredHours)
            ?: lateNightUse(input, coveredHours)
            ?: heaviestDistractingApp(input, dailyBudgetApps)
            ?: mostOpenedDistractingApp(input, pausedApps)
            ?: mostUnlockedHour(input, coveredHours)
            ?: moodAppLoop(input, journalPausedApps)
    }

    private fun isDismissed(input: NudgeInputs, key: String): Boolean {
        val dismissedAt = input.dismissed[key] ?: return false
        return input.today - dismissedAt < DISMISS_COOLDOWN_DAYS
    }

    // 1. Most often "not really worth it" without any limit yet
    private fun notWorthIt(input: NudgeInputs, coveredApps: Set<String>): InsightNudge? {
        val since = input.today - WORTH_WINDOW_DAYS + 1
        val candidates = input.worth
            .filter { it.day in since..input.today && it.app != null && it.app !in coveredApps }
            .groupBy { it.app!! }
            .mapNotNull { (pkg, answers) ->
                if (answers.size < Worth.ENOUGH) return@mapNotNull null
                val notWorth = answers.count { !it.worth }
                val worth = answers.size - notWorth
                if (notWorth <= worth) return@mapNotNull null
                Triple(pkg, notWorth, answers.size)
            }
            .sortedWith(
                compareByDescending<Triple<String, Int, Int>> { it.second }
                    .thenBy { (it.third - it.second).toDouble() / it.third }
                    .thenBy { it.first },
            )

        val (pkg, notWorth, total) = candidates.firstOrNull { !isDismissed(input, "worth:${it.first}") } ?: return null
        val name = input.label(pkg)
        return InsightNudge(
            key = "worth:$pkg",
            tag = "worth it",
            message = "$name was \"not really worth it\" $notWorth of $total times — add a brief pause?",
            actionLabel = "add 10 s pause",
            action = NudgeAction.NewLimit(
                AppLimit(
                    name = name,
                    rules = LimitRules(apps = setOf(pkg), pauseSeconds = 10, pauseKind = PauseKind.WAIT),
                    createdDay = input.today,
                ),
            ),
        )
    }

    // 2. Most-escaped active schedule (distinguishing mid-session vs start/end escapes)
    private fun mostEscapedSchedule(input: NudgeInputs): InsightNudge? {
        val since = input.today - RECENT_WINDOW_DAYS + 1
        val activeSchedules = input.schedules.filter { !it.isBlock && it.enabled }.associateBy { it.id }
        if (activeSchedules.isEmpty()) return null

        val runsBySchedule = input.history
            .filter { log ->
                log.scheduleId in activeSchedules &&
                    Instant.ofEpochMilli(log.start).atZone(input.zone).toLocalDate().toEpochDay() in since..input.today
            }
            .groupBy { it.scheduleId }

        data class Candidate(val schedule: Schedule, val runs: List<SessionLog>, val escapedRuns: Int)

        val candidates = runsBySchedule.mapNotNull { (id, runs) ->
            val schedule = activeSchedules[id] ?: return@mapNotNull null
            if (runs.size < MIN_DAYS) return@mapNotNull null
            val escapedRuns = runs.count { it.escapes > 0 || it.endedEarlyAt != null }
            if (escapedRuns < 2) return@mapNotNull null
            Candidate(schedule, runs, escapedRuns)
        }.sortedWith(
            compareByDescending<Candidate> { it.escapedRuns.toDouble() / it.runs.size }
                .thenByDescending { it.escapedRuns }
                .thenBy { it.schedule.id },
        )

        val picked = candidates.firstOrNull { !isDismissed(input, "escaped_schedule:${it.schedule.id}") } ?: return null
        val edgeMs = EDGE_MINUTES * 60_000L
        val minSessionMs = MIN_SESSION_FOR_EDGE_MIN * 60_000L
        val timedEscapes = picked.runs.flatMap { run ->
            val duration = run.end - run.start
            if (duration < minSessionMs) emptyList()
            else {
                val moments = run.escapeTimes.ifEmpty { listOfNotNull(run.endedEarlyAt) }
                moments.map { at ->
                    when {
                        at - run.start <= edgeMs -> -1 // near start
                        run.end - at <= edgeMs -> 1 // near end
                        else -> 0 // mid-session
                    }
                }
            }
        }
        val nearEnd = timedEscapes.count { it == 1 }
        val nearStart = timedEscapes.count { it == -1 }
        val name = picked.schedule.name.ifBlank { "this schedule" }
        val (message, actionLabel) = when {
            timedEscapes.isNotEmpty() && nearEnd * 5 >= timedEscapes.size * 3 ->
                "$name was unlocked near the end ${picked.escapedRuns} of the last ${picked.runs.size} times — adjust its hours?" to "adjust hours"
            timedEscapes.isNotEmpty() && nearStart * 5 >= timedEscapes.size * 3 ->
                "$name was unlocked right after starting ${picked.escapedRuns} of the last ${picked.runs.size} times — shift its start?" to "adjust hours"
            else ->
                "$name was left early ${picked.escapedRuns} of the last ${picked.runs.size} times — make leaving a little firmer?" to "tune schedule"
        }
        return InsightNudge(
            key = "escaped_schedule:${picked.schedule.id}",
            tag = "sessions",
            message = message,
            actionLabel = actionLabel,
            action = NudgeAction.EditSchedule(picked.schedule.id),
        )
    }

    // 3. Most-extended active limit (extra time taken or lifted)
    private fun mostExtendedLimit(input: NudgeInputs, activeLimits: List<AppLimit>): InsightNudge? {
        val since = input.today - RECENT_WINDOW_DAYS + 1
        val recentUsage = input.usage.filter { it.day in since..input.today }
        if (recentUsage.size < MIN_DAYS) return null

        val budgeted = activeLimits.filter { it.rules.dailyMinutes != null || it.rules.dailyOpens != null }
        val candidates = budgeted.mapNotNull { limit ->
            val extendedDays = recentUsage.count { u -> limit.id in u.lifted || !u.extras[limit.id].isNullOrEmpty() }
            if (extendedDays < 2) return@mapNotNull null
            limit to extendedDays
        }.sortedWith(compareByDescending<Pair<AppLimit, Int>> { it.second }.thenBy { it.first.id })

        val (limit, extendedDays) = candidates.firstOrNull { !isDismissed(input, "extended_limit:${it.first.id}") } ?: return null
        val name = limit.name.ifBlank { "your limit" }
        return InsightNudge(
            key = "extended_limit:${limit.id}",
            tag = "limits",
            message = "$name got extra time on $extendedDays of the last ${recentUsage.size} days — tune the budget or steps?",
            actionLabel = "tune limit",
            action = NudgeAction.EditLimit(limit.id),
        )
    }

    // 4. Heaviest uncovered distracting hour (or 2-hour block), citing top apps used then
    private fun heaviestDistractingHour(input: NudgeInputs, coveredHours: Set<Int>): InsightNudge? {
        val recent = recentUsedDays(input.days, input.today, RECENT_WINDOW_DAYS)
        if (recent.size < MIN_DAYS) return null

        val totalsByHour = (0..23).associateWith { h -> recent.sumOf { it.distracting[h] ?: 0L } }
        val activeTotals = totalsByHour.values.filter { it > 0L }
        if (activeTotals.isEmpty()) return null
        val avgActiveHour = activeTotals.sum() / activeTotals.size

        val candidates = (0..23)
            .filter { h -> h !in coveredHours }
            .mapNotNull { h ->
                val total = totalsByHour[h] ?: 0L
                val daysHit = recent.count { (it.distracting[h] ?: 0L) > 0L }
                if (daysHit < 2 || total <= 0L || total < avgActiveHour) return@mapNotNull null
                h to total
            }
            .sortedWith(compareByDescending<Pair<Int, Long>> { it.second }.thenBy { it.first })

        val (peakHour, peakTotal) = candidates.firstOrNull { !isDismissed(input, "peak_hour:${it.first}") } ?: return null
        val nextHour = (peakHour + 1) % 24
        val widen = nextHour !in coveredHours && (totalsByHour[nextHour] ?: 0L) * 5 >= peakTotal * 3
        val hours = if (widen) listOf(peakHour, nextHour) else listOf(peakHour)
        val endHour = (peakHour + hours.size) % 24

        val topApps = topAppsInHours(recent, hours, prefer = input.distractingApps, limit = 2)
        val scheduleApps = appsForSchedule(recent, hours, prefer = input.distractingApps, fallback = input.distractingApps)
        val windowText = formatHourWindow(peakHour, endHour, input.is24Hour)
        val appNote = appsPhrase(topApps, input.label)

        return InsightNudge(
            key = "peak_hour:$peakHour",
            tag = "heaviest hour",
            message = "$windowText is your heaviest distracting ${if (widen) "stretch" else "hour"}$appNote — set a quiet schedule?",
            actionLabel = "set schedule",
            action = NudgeAction.NewSchedule(
                Schedule(
                    name = windowName(peakHour),
                    icon = windowIcon(peakHour),
                    kind = ScheduleKind.RECURRING,
                    days = (1..7).toSet(),
                    startMinute = peakHour * 60,
                    endMinute = endHour * 60,
                    allowOnly = false,
                    blockedApps = scheduleApps,
                ),
            ),
        )
    }

    // 5. Late-night phone use without bedtime coverage, citing top late-night apps & optional morning mood link
    private fun lateNightUse(input: NudgeInputs, coveredHours: Set<Int>): InsightNudge? {
        if (isDismissed(input, "late_night")) return null
        // Already covered if at least two of 23:00, 00:00, 01:00 have a schedule.
        if (listOf(23, 0, 1).count { it in coveredHours } >= 2) return null

        val recent = recentUsedDays(input.days, input.today, RECENT_WINDOW_DAYS)
        if (recent.size < MIN_DAYS) return null

        val lateNights = (input.today - RECENT_WINDOW_DAYS + 1..input.today).count { d ->
            val nightSeconds = (input.days[d - 1]?.all?.get(23) ?: 0L) + (0..4).sumOf { h -> input.days[d]?.all?.get(h) ?: 0L }
            nightSeconds >= Moods.LATE_SECONDS
        }
        if (lateNights < MIN_DAYS) return null

        val lateHours = listOf(23, 0, 1, 2, 3, 4)
        val topApps = topAppsInHours(recent, lateHours, prefer = input.distractingApps, limit = 2)
        val scheduleApps = appsForSchedule(recent, lateHours, prefer = input.distractingApps, fallback = input.distractingApps)
        val appNote = appsPhrase(topApps, input.label)

        val linkedMood = if (input.journalEnabled && input.moodsEnabled) {
            val since = input.today - WORTH_WINDOW_DAYS + 1
            val recentMarks = input.moodMarks.filter { Instant.ofEpochMilli(it.at).atZone(input.zone).toLocalDate().toEpochDay() >= since }
            Moods.afterLateNights(recentMarks, input.days, input.zone).firstOrNull()?.mood
        } else {
            null
        }

        val message = if (linkedMood != null) {
            "late nights on the phone$appNote often go with $linkedMood mornings — set a bedtime schedule?"
        } else {
            "you've been on the phone late $lateNights of the last $RECENT_WINDOW_DAYS nights$appNote — set a bedtime schedule?"
        }
        return InsightNudge(
            key = "late_night",
            tag = "late nights",
            message = message,
            actionLabel = "set bedtime",
            action = NudgeAction.NewSchedule(
                Schedule(
                    name = "Bedtime",
                    icon = "moon",
                    kind = ScheduleKind.RECURRING,
                    days = (1..7).toSet(),
                    startMinute = 23 * 60,
                    endMinute = 7 * 60,
                    allowOnly = false,
                    blockedApps = scheduleApps,
                ),
            ),
        )
    }

    // 6. Heaviest uncovered distracting app by time -> relative daily cap (~75% of recent avg)
    private fun heaviestDistractingApp(input: NudgeInputs, dailyBudgetApps: Set<String>): InsightNudge? {
        val recent = recentUsedDays(input.days, input.today, RECENT_WINDOW_DAYS)
        if (recent.size < MIN_DAYS) return null

        val totals = mutableMapOf<String, Long>()
        val daysUsed = mutableMapOf<String, Int>()
        recent.forEach { d ->
            d.apps.forEach { (pkg, s) ->
                if (pkg in input.distractingApps && pkg !in dailyBudgetApps && s > 0L) {
                    totals[pkg] = (totals[pkg] ?: 0L) + s
                    daysUsed[pkg] = (daysUsed[pkg] ?: 0) + 1
                }
            }
        }
        val uncoveredTotal = totals.values.sum()
        if (uncoveredTotal <= 0L) return null

        val candidates = totals.entries
            .filter { (pkg, s) ->
                val avgMin = (s / recent.size) / 60L
                (daysUsed[pkg] ?: 0) >= MIN_DAYS && avgMin >= 5L && s * 4 >= uncoveredTotal
            }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })

        val (pkg, totalSec) = candidates.firstOrNull { !isDismissed(input, "top_app:${it.key}") } ?: return null
        val avgMin = (totalSec / recent.size / 60L).coerceAtLeast(5L)
        val suggestedMin = (((avgMin * 0.75) / 5.0).roundToInt().coerceAtLeast(1) * 5).coerceAtMost((avgMin - 5L).coerceAtLeast(5L).toInt())
        val name = input.label(pkg)
        return InsightNudge(
            key = "top_app:$pkg",
            tag = "top app",
            message = "$name was your heaviest distracting app (${formatShortMinutes(avgMin)}/day) — try a ${formatShortMinutes(suggestedMin.toLong())} daily limit?",
            actionLabel = "set ${formatShortMinutes(suggestedMin.toLong())} limit",
            action = NudgeAction.NewLimit(
                AppLimit(
                    name = name,
                    rules = LimitRules(apps = setOf(pkg), pauseSeconds = null, dailyMinutes = suggestedMin),
                    createdDay = input.today,
                ),
            ),
        )
    }

    // 7. Most frequently opened distracting app without an open pause
    private fun mostOpenedDistractingApp(input: NudgeInputs, pausedApps: Set<String>): InsightNudge? {
        val recent = recentUsedDays(input.days, input.today, OPENS_WINDOW_DAYS).filter { it.complete && it.opens.isNotEmpty() }
        if (recent.size < MIN_DAYS) return null

        val totalOpens = mutableMapOf<String, Int>()
        val daysOpened = mutableMapOf<String, Int>()
        recent.forEach { d ->
            d.opens.forEach { (pkg, n) ->
                if (pkg in input.distractingApps && pkg !in pausedApps && n > 0) {
                    totalOpens[pkg] = (totalOpens[pkg] ?: 0) + n
                    daysOpened[pkg] = (daysOpened[pkg] ?: 0) + 1
                }
            }
        }
        val candidates = totalOpens.entries
            .filter { (pkg, n) -> (daysOpened[pkg] ?: 0) >= MIN_DAYS && n / recent.size >= 3 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })

        val (pkg, opens) = candidates.firstOrNull { !isDismissed(input, "top_opens:${it.key}") } ?: return null
        val avgOpens = (opens.toDouble() / recent.size).roundToInt().coerceAtLeast(1)
        val name = input.label(pkg)
        return InsightNudge(
            key = "top_opens:$pkg",
            tag = "frequent opens",
            message = "$name is the distracting app you open most (~$avgOpens× a day) — add a brief pause?",
            actionLabel = "add 10 s pause",
            action = NudgeAction.NewLimit(
                AppLimit(
                    name = name,
                    rules = LimitRules(apps = setOf(pkg), pauseSeconds = 10, pauseKind = PauseKind.WAIT),
                    createdDay = input.today,
                ),
            ),
        )
    }

    // 8. Most-unlocked uncovered hour, citing top apps used then
    private fun mostUnlockedHour(input: NudgeInputs, coveredHours: Set<Int>): InsightNudge? {
        val recent = recentUsedDays(input.days, input.today, RECENT_WINDOW_DAYS).filter { it.unlockHours.isNotEmpty() }
        if (recent.size < MIN_DAYS) return null

        val totalsByHour = (0..23).associateWith { h -> recent.sumOf { it.unlockHours[h] ?: 0 } }
        val nonZero = totalsByHour.values.filter { it > 0 }.sorted()
        if (nonZero.isEmpty()) return null
        val median = nonZero[nonZero.size / 2]

        val candidates = (0..23)
            .filter { h -> h !in coveredHours }
            .mapNotNull { h ->
                val total = totalsByHour[h] ?: 0
                val daysHit = recent.count { (it.unlockHours[h] ?: 0) > 0 }
                if (daysHit < MIN_DAYS || total < 3 || total * 2 < median * 3) return@mapNotNull null
                h to total
            }
            .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })

        val (peakHour, _) = candidates.firstOrNull { !isDismissed(input, "unlock_hour:${it.first}") } ?: return null
        val endHour = (peakHour + 1) % 24
        val hours = listOf(peakHour)
        val topApps = topAppsInHours(recent, hours, prefer = input.distractingApps, limit = 2)
        val scheduleApps = appsForSchedule(recent, hours, prefer = input.distractingApps, fallback = input.distractingApps)
        val windowText = formatHourWindow(peakHour, endHour, input.is24Hour)
        val appNote = appsPhrase(topApps, input.label)

        return InsightNudge(
            key = "unlock_hour:$peakHour",
            tag = "most unlocks",
            message = "you unlock your phone most between $windowText$appNote — try a quiet schedule?",
            actionLabel = "set schedule",
            action = NudgeAction.NewSchedule(
                Schedule(
                    name = windowName(peakHour),
                    icon = windowIcon(peakHour),
                    kind = ScheduleKind.RECURRING,
                    days = (1..7).toSet(),
                    startMinute = peakHour * 60,
                    endMinute = endHour * 60,
                    allowOnly = false,
                    blockedApps = scheduleApps,
                ),
            ),
        )
    }

    // 9. Mood -> app loop (microjournal bridge)
    private fun moodAppLoop(input: NudgeInputs, journalPausedApps: Set<String>): InsightNudge? {
        if (!input.journalEnabled || !input.moodsEnabled) return null
        val since = input.today - WORTH_WINDOW_DAYS + 1
        val recentMarks = input.moodMarks.filter { Instant.ofEpochMilli(it.at).atZone(input.zone).toLocalDate().toEpochDay() >= since }
        if (recentMarks.isEmpty()) return null

        data class Loop(val mood: String, val pkg: String, val count: Int)

        val candidates = Moods.counts(recentMarks).mapNotNull { (mood, _) ->
            val next = Moods.next(recentMarks, mood) ?: return@mapNotNull null
            val pkg = next.app ?: return@mapNotNull null
            if (pkg in journalPausedApps) return@mapNotNull null
            val wentOnCount = recentMarks.count { it.mood == mood && it.wentOn == true && it.from == pkg }
            if (wentOnCount < 2) return@mapNotNull null
            Loop(mood, pkg, wentOnCount)
        }.sortedWith(compareByDescending<Loop> { it.count }.thenBy { it.mood }.thenBy { it.pkg })

        val picked = candidates.firstOrNull { !isDismissed(input, "mood_app:${it.mood}:${it.pkg}") } ?: return null
        val name = input.label(picked.pkg)
        return InsightNudge(
            key = "mood_app:${picked.mood}:${picked.pkg}",
            tag = "moods",
            message = "when you feel ${picked.mood}, you often open $name — add a journal pause before it?",
            actionLabel = "add journal pause",
            action = NudgeAction.NewLimit(
                AppLimit(
                    name = name,
                    rules = LimitRules(apps = setOf(picked.pkg), pauseSeconds = 10, pauseKind = PauseKind.ASK),
                    createdDay = input.today,
                ),
            ),
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun recentUsedDays(days: Map<Long, UseDay>, today: Long, span: Long): List<UseDay> {
        val since = today - span + 1
        return days.values.filter { it.day in since..today && it.total > 0L }
    }

    /** Hours (0–23) whose midpoint falls inside at least one enabled repeating schedule. */
    internal fun coveredHours(schedules: List<Schedule>): Set<Int> {
        val repeating = schedules.filter { !it.isBlock && it.enabled && it.days.isNotEmpty() }
        if (repeating.isEmpty()) return emptySet()
        return (0..23).filter { hour ->
            val mid = hour * 60 + 30
            repeating.any { s ->
                if (s.startMinute == s.endMinute) true
                else if (s.startMinute < s.endMinute) mid in s.startMinute until s.endMinute
                else mid >= s.startMinute || mid < s.endMinute
            }
        }.toSet()
    }

    /**
     * Most-used apps during [hours] over [days], preferring apps in [prefer] when any were used there.
     * Drops apps with less than a minute across the whole window.
     */
    internal fun topAppsInHours(days: List<UseDay>, hours: List<Int>, prefer: Set<String>, limit: Int = 2): List<String> {
        val totals = mutableMapOf<String, Long>()
        days.forEach { d ->
            hours.forEach { h ->
                d.hourApps[h]?.forEach { (pkg, s) ->
                    if (s > 0L) totals[pkg] = (totals[pkg] ?: 0L) + s
                }
            }
        }
        val filtered = totals.filterValues { it >= 60L }
        if (filtered.isEmpty()) return emptyList()
        val preferred = filtered.filterKeys { it in prefer }
        val pool = preferred.ifEmpty { filtered }
        return pool.entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    /** Apps to pre-select on a suggested schedule for [hours]: up to 4 top apps used then, else [fallback]. */
    private fun appsForSchedule(days: List<UseDay>, hours: List<Int>, prefer: Set<String>, fallback: Set<String>): Set<String> =
        topAppsInHours(days, hours, prefer, limit = 4).toSet().ifEmpty { fallback }

    private fun appsPhrase(pkgs: List<String>, label: (String) -> String): String = when (pkgs.size) {
        0 -> ""
        1 -> " (mostly ${label(pkgs[0])})"
        else -> " (mostly ${label(pkgs[0])} and ${label(pkgs[1])})"
    }

    internal fun formatHourWindow(startHour: Int, endHour: Int, is24Hour: Boolean): String {
        if (is24Hour) return "%02d:00–%02d:00".format(startHour, endHour)
        fun period(h: Int) = if (h % 24 < 12) "am" else "pm"
        fun clock12(h: Int): Int = when (val m = h % 12) {
            0 -> 12
            else -> m
        }
        val startP = period(startHour)
        val endP = period(endHour)
        return if (startP == endP) {
            "${clock12(startHour)}–${clock12(endHour)} $endP"
        } else {
            "${clock12(startHour)} $startP–${clock12(endHour)} $endP"
        }
    }

    private fun windowName(hour: Int): String = when (hour) {
        in 5..11 -> "Slow morning"
        in 12..16 -> "Afternoon focus"
        in 17..21 -> "Evening quiet"
        else -> "Late night"
    }

    private fun windowIcon(hour: Int): String = when (hour) {
        in 5..11 -> "sun"
        in 12..16 -> "leaf"
        in 17..21 -> "lotus"
        else -> "moon"
    }

    private fun formatShortMinutes(minutes: Long): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
