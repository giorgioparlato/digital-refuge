package app.bedtime.engine

import app.bedtime.data.AppLimit
import app.bedtime.data.LimitRules
import app.bedtime.data.OutOfTime
import app.bedtime.data.UnlockConfig
import app.bedtime.data.UsageDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitsTest {
    private val today = 20_000L
    private val social = AppLimit(
        id = "social",
        name = "social",
        rules = LimitRules(apps = setOf("a", "b"), pauseSeconds = 10, dailyMinutes = 30, shared = true),
        createdDay = today - 5,
    )

    @Test
    fun sharedBudgetCountsEveryAppTogether() {
        val usage = UsageDay(today, seconds = mapOf("a" to 20 * 60L, "b" to 9 * 60L))
        assertEquals(60L, Limits.secondsLeft(social, "a", usage))
        assertNull(Limits.exhausted(listOf(social), "b", usage))
        // Unsaved seconds from the app in front count too.
        assertEquals(social, Limits.exhausted(listOf(social), "b", usage, mapOf("b" to 60L)))
    }

    @Test
    fun eachAppBudgetCountsOnlyThatApp() {
        val each = social.copy(rules = social.rules.copy(shared = false))
        val usage = UsageDay(today, seconds = mapOf("a" to 31 * 60L, "b" to 5 * 60L))
        assertEquals(each, Limits.exhausted(listOf(each), "a", usage))
        assertNull(Limits.exhausted(listOf(each), "b", usage))
    }

    @Test
    fun moreTimeAndLiftingExtendTheBudget() {
        val spent = UsageDay(today, seconds = mapOf("a" to 30 * 60L))
        assertEquals(0L, Limits.secondsLeft(social, "a", spent))
        val extra = spent.copy(extras = mapOf("social" to listOf(1L)))
        assertEquals(15 * 60L, Limits.secondsLeft(social, "a", extra))
        assertNull(Limits.secondsLeft(social, "a", spent.copy(lifted = setOf("social"))))
    }

    @Test
    fun noBudgetNeverRunsOut() {
        val pauseOnly = social.copy(rules = social.rules.copy(dailyMinutes = null))
        assertNull(Limits.exhausted(listOf(pauseOnly), "a", UsageDay(today, seconds = mapOf("a" to 99_999L))))
    }

    @Test
    fun strictestPauseWinsWithItsTimeOpen() {
        val other = AppLimit(id = "x", rules = LimitRules(apps = setOf("a"), pauseSeconds = 30, openMinutes = 10))
        assertEquals(PauseRule(30, 10, "a", setOf("a")), Limits.pauseFor(listOf(social, other), "a", today))
        assertEquals(PauseRule(10, null, "b", setOf("b")), Limits.pauseFor(listOf(social, other), "b", today))
        assertNull(Limits.pauseFor(listOf(social), "c", today))
    }

    @Test
    fun aGroupPassCoversEveryAppOfItsLimit() {
        val group = social.copy(rules = social.rules.copy(pauseForGroup = true))
        assertEquals(PauseRule(10, null, "limit:social", setOf("a", "b")), Limits.pauseFor(listOf(group), "b", today))
        assertTrue(Limits.isLooser(social.rules, group.rules))
        assertFalse(Limits.isLooser(group.rules, social.rules))
    }

    @Test
    fun chosenExtraMinutesCountAsGivenAndOlderOnesAsSet() {
        val spent = UsageDay(today, seconds = mapOf("a" to 30 * 60L))
        // Two older grants (15 min each, the set amount) and one chosen 40.
        val usage = spent.copy(extras = mapOf("social" to listOf(1L, 2L, 3L)), extraMinutes = mapOf("social" to listOf(40)))
        assertEquals(70, Limits.extraMinutes(social, usage))
        assertEquals(70 * 60L, Limits.secondsLeft(social, "a", usage))
        assertTrue(Limits.isLooser(social.rules, social.rules.copy(outOfTime = OutOfTime.CHOOSE)))
    }

    @Test
    fun looseningIsRecognised() {
        val rules = social.rules
        assertTrue(Limits.isLooser(rules, rules.copy(apps = setOf("a"))))
        assertTrue(Limits.isLooser(rules, rules.copy(pauseSeconds = 5)))
        assertTrue(Limits.isLooser(rules, rules.copy(pauseSeconds = null)))
        // Longer open after the pause, or until you leave, is looser; a time where there was none isn't.
        val timed = rules.copy(openMinutes = 10)
        assertTrue(Limits.isLooser(timed, timed.copy(openMinutes = 20)))
        assertTrue(Limits.isLooser(timed, rules))
        assertFalse(Limits.isLooser(rules, timed))
        assertTrue(Limits.isLooser(rules, rules.copy(dailyMinutes = 45)))
        assertTrue(Limits.isLooser(rules, rules.copy(dailyMinutes = null)))
        assertTrue(Limits.isLooser(rules, rules.copy(shared = false)))
        assertTrue(Limits.isLooser(rules, rules.copy(outOfTime = OutOfTime.REST_OF_DAY)))
        assertTrue(Limits.isLooser(rules, rules.copy(extraMinutes = 30)))
        assertTrue(Limits.isLooser(rules, rules.copy(unlock = UnlockConfig(textEnabled = false))))

        assertFalse(Limits.isLooser(rules, rules))
        assertFalse(Limits.isLooser(rules, rules.copy(apps = setOf("a", "b", "c"))))
        assertFalse(Limits.isLooser(rules, rules.copy(pauseSeconds = 20, dailyMinutes = 20)))
        assertFalse(Limits.isLooser(rules, rules.copy(outOfTime = OutOfTime.TOMORROW)))
        // Adding a budget where there was none only tightens.
        assertFalse(Limits.isLooser(rules.copy(dailyMinutes = null), rules))
    }

    @Test
    fun tighteningAppliesNowAndLooseningWaitsForMidnight() {
        val tighter = Limits.save(social, social.copy(rules = social.rules.copy(dailyMinutes = 20)), today)
        assertEquals(20, tighter.rules.dailyMinutes)
        assertNull(tighter.next)

        val looser = Limits.save(social, social.copy(name = "feeds", rules = social.rules.copy(dailyMinutes = 60)), today)
        assertEquals("feeds", looser.name) // The name is no loosening.
        assertEquals(30, looser.rules.dailyMinutes)
        assertEquals(60, looser.next?.dailyMinutes)
        assertEquals(today + 1, looser.nextFromDay)

        val tomorrow = Limits.settle(listOf(looser), today + 1).single()
        assertEquals(60, tomorrow.rules.dailyMinutes)
        assertNull(tomorrow.next)
    }

    @Test
    fun aLimitMadeTodayCanBeChangedOrDeletedFreely() {
        val fresh = Limits.save(null, social.copy(createdDay = 0), today)
        assertEquals(today, fresh.createdDay)
        val looser = Limits.save(fresh, fresh.copy(rules = fresh.rules.copy(dailyMinutes = 90)), today)
        assertEquals(90, looser.rules.dailyMinutes)
        assertNull(Limits.delete(fresh, today))
    }

    @Test
    fun deletingAnOlderLimitWaitsForMidnight() {
        val deleting = Limits.delete(social, today)!!
        assertEquals(1, Limits.settle(listOf(deleting), today).size)
        assertTrue(Limits.settle(listOf(deleting), today + 1).isEmpty())
        // Saving it again in the meantime keeps it.
        assertNull(Limits.save(deleting, deleting, today).deleteFromDay)
    }

    @Test
    fun usedSecondsAndWeek() {
        val usage = UsageDay(today, seconds = mapOf("a" to 600L, "b" to 300L), extras = mapOf("social" to listOf(1L, 2L)))
        assertEquals(900L, Limits.usedSeconds(social, usage))
        assertEquals(600L, Limits.usedSeconds(social.copy(rules = social.rules.copy(shared = false)), usage))
        val old = UsageDay(today - 7, seconds = mapOf("a" to 10_000L))
        assertEquals(900L to 2, Limits.week(social, listOf(old, usage), today))
    }

    @Test
    fun thePauseGrowsWithEachOpenToday() {
        val wait = PauseRule(seconds = 10, passKey = "x", group = setOf("x"), growth = 50)
        assertEquals(10, wait.secondsFor(1))
        assertEquals(15, wait.secondsFor(2))
        assertEquals(23, wait.secondsFor(3))
        // Never more than eight times the start.
        assertEquals(80, wait.secondsFor(20))
        val typing = PauseRule(seconds = 10, passKey = "x", group = setOf("x"), kind = app.bedtime.data.PauseKind.TYPING, textLength = 40, growth = 100)
        assertEquals(40, typing.textLengthFor(1))
        assertEquals(80, typing.textLengthFor(2))
        // Never more than three times as much to type.
        assertEquals(120, typing.textLengthFor(5))
        // No growth: the same each time.
        assertEquals(10, wait.copy(growth = 0).secondsFor(7))
    }

    @Test
    fun easingThePauseWaitsForMidnight() {
        val typing = app.bedtime.data.LimitRules(apps = setOf("x"), pauseSeconds = 10, pauseKind = app.bedtime.data.PauseKind.TYPING, pauseTextLength = 60, pauseGrowth = 50)
        assertTrue(Limits.isLooser(typing, typing.copy(pauseKind = app.bedtime.data.PauseKind.WAIT)))
        assertTrue(Limits.isLooser(typing, typing.copy(pauseKind = app.bedtime.data.PauseKind.ASK)))
        assertTrue(Limits.isLooser(typing, typing.copy(pauseTextLength = 40)))
        assertTrue(Limits.isLooser(typing, typing.copy(pauseGrowth = 25)))
        val wait = app.bedtime.data.LimitRules(apps = setOf("x"), pauseSeconds = 15, pauseKind = app.bedtime.data.PauseKind.WAIT)
        assertTrue(Limits.isLooser(wait, wait.copy(pauseKind = app.bedtime.data.PauseKind.ASK, askWords = 0)))
        val askWorded = app.bedtime.data.LimitRules(apps = setOf("x"), pauseSeconds = 10, pauseKind = app.bedtime.data.PauseKind.ASK, askWords = 30)
        assertTrue(Limits.isLooser(askWorded, askWorded.copy(askWords = 10)))
        assertTrue(Limits.isLooser(askWorded, askWorded.copy(pauseKind = app.bedtime.data.PauseKind.WAIT)))
        // Harder is fine at once.
        assertFalse(Limits.isLooser(typing, typing.copy(pauseTextLength = 100, pauseGrowth = 100)))
        assertFalse(Limits.isLooser(typing.copy(pauseKind = app.bedtime.data.PauseKind.WAIT), typing))
        assertFalse(Limits.isLooser(askWorded.copy(askWords = 0), askWorded.copy(pauseKind = app.bedtime.data.PauseKind.WAIT)))
        assertFalse(Limits.isLooser(askWorded.copy(askWords = 10), askWorded))
    }

    private val counted = social.copy(rules = social.rules.copy(dailyMinutes = null, dailyOpens = 3))

    @Test
    fun opensAreCountedTogetherWhenShared() {
        val usage = UsageDay(today, launches = mapOf("a" to 2, "b" to 1))
        assertEquals(0, Limits.opensLeft(counted, "a", usage))
        assertEquals(counted, Limits.outOfOpens(listOf(counted), "b", usage))
        val each = counted.copy(rules = counted.rules.copy(shared = false))
        assertEquals(1, Limits.opensLeft(each, "a", usage))
        assertNull(Limits.outOfOpens(listOf(each), "b", usage))
    }

    @Test
    fun takingMoreGivesOneMoreOpenAndLiftingEndsTheCount() {
        val out = UsageDay(today, launches = mapOf("a" to 3))
        assertEquals(1, Limits.opensLeft(counted, "a", out.copy(extras = mapOf("social" to listOf(1L)), extraMinutes = mapOf("social" to listOf(0)))))
        assertNull(Limits.opensLeft(counted, "a", out.copy(lifted = setOf("social"))))
        // Opens don't touch the minutes, which have no budget here.
        assertNull(Limits.secondsLeft(counted, "a", out))
    }

    @Test
    fun moreOpensOrNoneWaitForMidnight() {
        assertTrue(Limits.isLooser(counted.rules, counted.rules.copy(dailyOpens = 4)))
        assertTrue(Limits.isLooser(counted.rules, counted.rules.copy(dailyOpens = null, pauseSeconds = 10)))
        assertFalse(Limits.isLooser(counted.rules, counted.rules.copy(dailyOpens = 2)))
        assertFalse(Limits.isLooser(social.rules, social.rules.copy(dailyOpens = 5)))
    }

    @Test
    fun usageAccessCountsTimeWhileAccessibilityWasOffAndFreshLimitsStartAtCreation() {
        val midnight = 1_700_000_000_000L
        val min = 60_000L
        val events = listOf(
            // 40 min on "a" in the morning (09:00–09:40)
            app.bedtime.data.UseEvent(midnight + 540 * min, app.bedtime.data.UseEvent.Kind.RESUMED, "a"),
            app.bedtime.data.UseEvent(midnight + 580 * min, app.bedtime.data.UseEvent.Kind.PAUSED, "a"),
            // 20 min on "a" in the afternoon (16:10–16:30)
            app.bedtime.data.UseEvent(midnight + 970 * min, app.bedtime.data.UseEvent.Kind.RESUMED, "a"),
            app.bedtime.data.UseEvent(midnight + 990 * min, app.bedtime.data.UseEvent.Kind.PAUSED, "a"),
            // Return within 30 s (same visit) for 5 min (16:30:30–16:35:30)
            app.bedtime.data.UseEvent(midnight + 990 * min + 30_000L, app.bedtime.data.UseEvent.Kind.RESUMED, "a"),
            app.bedtime.data.UseEvent(midnight + 995 * min + 30_000L, app.bedtime.data.UseEvent.Kind.SCREEN_OFF, ""),
        )
        val now = midnight + 1_000 * min
        // Older limit (made days ago): sees all 65 min from midnight even if Refuge's own counter only recorded 10 min.
        val refugeOnly = UsageDay(today, seconds = mapOf("a" to 600L))
        val olderEffective = Limits.effectiveUsage(social, refugeOnly, events, midnight, now)
        assertEquals(65 * 60L, olderEffective.seconds["a"])
        assertEquals(social, Limits.exhausted(listOf(social), "a", refugeOnly, events, midnight, now))

        // Brand-new limit created at 16:00 (midnight + 960 min): ignores the 40 min from 09:00 and counts only 25 min since 16:00.
        val fresh = Limits.save(null, social.copy(id = "fresh", createdDay = 0, createdAt = 0L), today, now = midnight + 960 * min)
        assertEquals(midnight + 960 * min, fresh.createdAt)
        val freshEffective = Limits.effectiveUsage(fresh, refugeOnly, events, midnight, now)
        assertEquals(25 * 60L, freshEffective.seconds["a"])
        assertNull(Limits.exhausted(listOf(fresh), "a", refugeOnly, events, midnight, now))

        // Opens from Usage Access: morning visit + afternoon visit (30s return merged as same visit) = 2 opens for older, 1 for fresh.
        // A 500ms flash (e.g. pause cover "Never mind" or live arrival just starting) is NOT counted as an open.
        val withFlash = events + listOf(
            app.bedtime.data.UseEvent(now - 500L, app.bedtime.data.UseEvent.Kind.RESUMED, "a"),
        )
        assertEquals(2, Limits.androidOpens(withFlash, setOf("a"), midnight, now)["a"])
        assertEquals(1, Limits.androidOpens(withFlash, setOf("a"), fresh.createdAt, now)["a"])

        // Without Usage Access (empty events), falls back cleanly to Refuge's own count + pending.
        val fallback = Limits.effectiveUsage(fresh, refugeOnly, emptyList(), midnight, now, pending = mapOf("a" to 120L))
        assertEquals(720L, fallback.seconds["a"])
    }
}
