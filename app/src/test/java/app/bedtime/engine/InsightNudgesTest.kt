package app.bedtime.engine

import app.bedtime.data.AppLimit
import app.bedtime.data.AppSettings
import app.bedtime.data.LimitRules
import app.bedtime.data.MoodMark
import app.bedtime.data.PauseKind
import app.bedtime.data.Schedule
import app.bedtime.data.SessionLog
import app.bedtime.data.UsageDay
import app.bedtime.data.UseDay
import app.bedtime.data.WorthAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class InsightNudgesTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 7).toEpochDay()

    private fun epochAt(day: Long, hour: Int, minute: Int = 0): Long =
        LocalDate.ofEpochDay(day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun baseInputs(
        days: Map<Long, UseDay> = emptyMap(),
        worth: List<WorthAnswer> = emptyList(),
        history: List<SessionLog> = emptyList(),
        usage: List<UsageDay> = emptyList(),
        limits: List<AppLimit> = emptyList(),
        schedules: List<Schedule> = emptyList(),
        distractingApps: Set<String> = setOf("com.ig", "com.yt", "com.reddit"),
        moodMarks: List<MoodMark> = emptyList(),
        journalEnabled: Boolean = true,
        moodsEnabled: Boolean = true,
        enabled: Boolean = true,
        dismissed: Map<String, Long> = emptyMap(),
        quietDay: Long = 0L,
        is24Hour: Boolean = false,
    ) = NudgeInputs(
        today = today,
        zone = zone,
        days = days,
        worth = worth,
        history = history,
        usage = usage,
        limits = limits,
        schedules = schedules,
        distractingApps = distractingApps,
        moodMarks = moodMarks,
        journalEnabled = journalEnabled,
        moodsEnabled = moodsEnabled,
        enabled = enabled,
        dismissed = dismissed,
        quietDay = quietDay,
        is24Hour = is24Hour,
        label = {
            when (it) {
                "com.ig" -> "Instagram"
                "com.yt" -> "YouTube"
                "com.reddit" -> "Reddit"
                else -> it
            }
        },
    )

    @Test
    fun `case 1 picks app marked not worth it most often without a limit`() {
        val worth = listOf(
            WorthAnswer(today - 1, "com.ig", 600, worth = false),
            WorthAnswer(today - 2, "com.ig", 600, worth = false),
            WorthAnswer(today - 3, "com.ig", 600, worth = false),
            WorthAnswer(today - 4, "com.ig", 600, worth = true),
            WorthAnswer(today - 1, "com.yt", 600, worth = false),
            WorthAnswer(today - 2, "com.yt", 600, worth = false),
            WorthAnswer(today - 3, "com.yt", 600, worth = true),
        )
        val nudge = InsightNudges.pick(baseInputs(worth = worth))
        assertNotNull(nudge)
        assertEquals("worth:com.ig", nudge!!.key)
        assertTrue(nudge.message.contains("Instagram"))
        assertTrue(nudge.message.contains("3 of 4"))
        val action = nudge.action as NudgeAction.NewLimit
        assertEquals(setOf("com.ig"), action.draft.rules.apps)
        assertEquals(10, action.draft.rules.pauseSeconds)
    }

    @Test
    fun `case 2 picks most escaped schedule and detects near-end unlocks`() {
        val bedtime = Schedule(id = "bed", name = "Bedtime", startMinute = 22 * 60, endMinute = 7 * 60)
        val history = (1..4).map { back ->
            val start = epochAt(today - back, 22, 0)
            val end = epochAt(today - back + 1, 7, 0)
            val escaped = if (back <= 3) listOf(end - 10 * 60_000L) else emptyList()
            SessionLog("bed", "Bedtime", start, end, unlockTimes = escaped)
        }
        val nudge = InsightNudges.pick(baseInputs(schedules = listOf(bedtime), history = history))
        assertNotNull(nudge)
        assertEquals("escaped_schedule:bed", nudge!!.key)
        assertTrue(nudge.message.contains("near the end"))
        assertEquals(NudgeAction.EditSchedule("bed"), nudge.action)
    }

    @Test
    fun `case 3 picks most extended active limit`() {
        val limit = AppLimit(id = "lim1", name = "Social", rules = LimitRules(apps = setOf("com.ig"), dailyMinutes = 30))
        val usage = (0..5).map { back ->
            UsageDay(
                day = today - back,
                extras = if (back < 4) mapOf("lim1" to listOf(1000L)) else emptyMap(),
            )
        }
        val nudge = InsightNudges.pick(baseInputs(limits = listOf(limit), usage = usage))
        assertNotNull(nudge)
        assertEquals("extended_limit:lim1", nudge!!.key)
        assertTrue(nudge.message.contains("Social"))
        assertTrue(nudge.message.contains("4 of the last 6"))
        assertEquals(NudgeAction.EditLimit("lim1"), nudge.action)
    }

    @Test
    fun `case 4 picks heaviest uncovered distracting hour with top apps and widens to 2h cluster`() {
        val days = (0..4).associate { back ->
            val d = today - back
            d to UseDay(
                day = d,
                all = mapOf(21 to 1200L, 22 to 900L, 14 to 300L),
                distracting = mapOf(21 to 1200L, 22 to 900L, 14 to 300L),
                apps = mapOf("com.ig" to 1200L, "com.yt" to 900L),
                hourApps = mapOf(
                    21 to mapOf("com.ig" to 800L, "com.yt" to 400L),
                    22 to mapOf("com.ig" to 400L, "com.yt" to 500L),
                ),
            )
        }
        val nudge = InsightNudges.pick(baseInputs(days = days))
        assertNotNull(nudge)
        assertEquals("peak_hour:21", nudge!!.key)
        assertTrue(nudge.message.contains("9–11 pm"))
        assertTrue(nudge.message.contains("Instagram"))
        assertTrue(nudge.message.contains("YouTube"))
        val action = nudge.action as NudgeAction.NewSchedule
        assertEquals(21 * 60, action.draft.startMinute)
        assertEquals(23 * 60, action.draft.endMinute)
        assertEquals(setOf("com.ig", "com.yt"), action.draft.blockedApps)
    }

    @Test
    fun `case 5 detects late night use without bedtime schedule and mentions late apps`() {
        val days = (0..5).associate { back ->
            val d = today - back
            d to UseDay(
                day = d,
                all = mapOf(0 to 600L, 12 to 600L),
                distracting = emptyMap(),
                hourApps = mapOf(0 to mapOf("com.yt" to 600L)),
            )
        }
        val nudge = InsightNudges.pick(baseInputs(days = days))
        assertNotNull(nudge)
        assertEquals("late_night", nudge!!.key)
        assertTrue(nudge.message.contains("YouTube"))
        val action = nudge.action as NudgeAction.NewSchedule
        assertEquals(23 * 60, action.draft.startMinute)
        assertEquals(7 * 60, action.draft.endMinute)
        assertEquals(setOf("com.yt"), action.draft.blockedApps)
    }

    @Test
    fun `case 6 picks heaviest uncovered distracting app with relative daily cap`() {
        // Cover all hours with a schedule so hour nudges don't fire first.
        val allDay = Schedule(id = "all", name = "All", startMinute = 0, endMinute = 0)
        val days = (0..4).associate { back ->
            val d = today - back
            d to UseDay(
                day = d,
                all = mapOf(12 to 2400L),
                distracting = mapOf(12 to 2400L),
                apps = mapOf("com.yt" to 2400L), // 40 min/day -> 75% = 30 min
            )
        }
        val nudge = InsightNudges.pick(baseInputs(days = days, schedules = listOf(allDay)))
        assertNotNull(nudge)
        assertEquals("top_app:com.yt", nudge!!.key)
        val action = nudge.action as NudgeAction.NewLimit
        assertEquals(30, action.draft.rules.dailyMinutes)
    }

    @Test
    fun `case 7 picks most opened distracting app without pause`() {
        val allDay = Schedule(id = "all", name = "All", startMinute = 0, endMinute = 0)
        // Give com.reddit a daily budget (no pause) so case 6 skips it and case 7 picks it!
        val budgetOnly = AppLimit(id = "b1", name = "Reddit", rules = LimitRules(apps = setOf("com.reddit"), pauseSeconds = null, dailyMinutes = 60))
        val days = (0..4).associate { back ->
            val d = today - back
            d to UseDay(
                day = d,
                all = mapOf(12 to 600L),
                apps = mapOf("com.reddit" to 600L),
                opens = mapOf("com.reddit" to 12),
                complete = true,
            )
        }
        val nudge = InsightNudges.pick(baseInputs(days = days, schedules = listOf(allDay), limits = listOf(budgetOnly)))
        assertNotNull(nudge)
        assertEquals("top_opens:com.reddit", nudge!!.key)
        assertTrue(nudge.message.contains("12×"))
        val action = nudge.action as NudgeAction.NewLimit
        assertEquals(10, action.draft.rules.pauseSeconds)
    }

    @Test
    fun `case 8 picks most unlocked uncovered hour with top apps`() {
        val days = (0..4).associate { back ->
            val d = today - back
            d to UseDay(
                day = d,
                all = mapOf(8 to 300L, 12 to 300L, 15 to 300L),
                unlockHours = mapOf(8 to 10, 12 to 2, 15 to 2),
                hourApps = mapOf(8 to mapOf("com.ig" to 240L)),
            )
        }
        val nudge = InsightNudges.pick(baseInputs(days = days))
        assertNotNull(nudge)
        assertEquals("unlock_hour:8", nudge!!.key)
        assertTrue(nudge.message.contains("8–9 am"))
        assertTrue(nudge.message.contains("Instagram"))
        val action = nudge.action as NudgeAction.NewSchedule
        assertEquals(8 * 60, action.draft.startMinute)
        assertEquals(9 * 60, action.draft.endMinute)
        assertEquals(setOf("com.ig"), action.draft.blockedApps)
    }

    @Test
    fun `case 9 detects mood to app loop when microjournal is on`() {
        val marks = listOf(
            MoodMark(epochAt(today - 1, 18), "bored", from = "com.ig", wentOn = true),
            MoodMark(epochAt(today - 2, 19), "bored", from = "com.ig", wentOn = true),
            MoodMark(epochAt(today - 3, 20), "bored", from = "com.ig", wentOn = false),
        )
        val nudge = InsightNudges.pick(baseInputs(moodMarks = marks))
        assertNotNull(nudge)
        assertEquals("mood_app:bored:com.ig", nudge!!.key)
        val action = nudge.action as NudgeAction.NewLimit
        assertEquals(PauseKind.ASK, action.draft.rules.pauseKind)

        // Disabled when microjournal is off
        assertNull(InsightNudges.pick(baseInputs(moodMarks = marks, journalEnabled = false)))
    }

    @Test
    fun `dismiss enforces 1-day quiet and 30-day per-nudge cooldown, and enabled=false turns all off`() {
        val worth = listOf(
            WorthAnswer(today - 1, "com.ig", 600, worth = false),
            WorthAnswer(today - 2, "com.ig", 600, worth = false),
            WorthAnswer(today - 3, "com.ig", 600, worth = false),
            WorthAnswer(today - 1, "com.yt", 600, worth = false),
            WorthAnswer(today - 2, "com.yt", 600, worth = false),
            WorthAnswer(today - 3, "com.yt", 600, worth = false),
        )
        val settings = InsightNudges.dismiss(AppSettings(), "worth:com.ig", today)
        assertEquals(today, settings.nudgeQuietDay)
        assertEquals(today, settings.dismissedNudges["worth:com.ig"])

        // Same day: completely quiet even though com.yt is also eligible
        assertNull(InsightNudges.pick(baseInputs(worth = worth, dismissed = settings.dismissedNudges, quietDay = settings.nudgeQuietDay)))

        // Next day: com.ig still suppressed for 30 days, so com.yt surfaces
        val tomorrow = InsightNudges.pick(
            baseInputs(worth = worth, dismissed = settings.dismissedNudges, quietDay = settings.nudgeQuietDay).copy(today = today + 1),
        )
        assertNotNull(tomorrow)
        assertEquals("worth:com.yt", tomorrow!!.key)

        // 30 days later: com.ig eligible again (using fresh worth answers)
        val later = today + 30
        val freshWorth = listOf(
            WorthAnswer(later - 1, "com.ig", 600, worth = false),
            WorthAnswer(later - 2, "com.ig", 600, worth = false),
            WorthAnswer(later - 3, "com.ig", 600, worth = false),
        )
        val after30 = InsightNudges.pick(
            baseInputs(worth = freshWorth, dismissed = settings.dismissedNudges, quietDay = settings.nudgeQuietDay).copy(today = later),
        )
        assertNotNull(after30)
        assertEquals("worth:com.ig", after30!!.key)

        // Master off switch suppresses everything
        assertNull(InsightNudges.pick(baseInputs(worth = worth, enabled = false)))
    }
}
