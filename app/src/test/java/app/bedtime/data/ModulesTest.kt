package app.bedtime.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModulesTest {
    @Test
    fun untilChangedTheyFollowTheOldSwitches() {
        val style = HomeStyle(showGreeting = false, showWeather = true, hoursOnHome = true, hoursOnLock = false, showQuote = true)
        assertEquals(
            listOf(Module.CLOCK, Module.DATE, Module.WEATHER, Module.HOURS, Module.QUOTE),
            Modules.shown(style, Screen.HOME),
        )
        assertEquals(listOf(Module.CLOCK, Module.DATE, Module.WEATHER, Module.QUOTE), Modules.shown(style, Screen.LOCK))
        // Saved before there were widgets, a style loads the same.
        val old = AppJson.decodeFromString(HomeStyle.serializer(), """{"showDate":false,"showCalendar":true}""")
        // The greeting, on in those days, is gone: saved, it's simply not shown.
        assertEquals(listOf(Module.CLOCK, Module.EVENT, Module.QUOTE), Modules.shown(old, Screen.HOME))
        val withIt = Modules.with(style, Screen.HOME, listOf(ModuleChoice(Module.GREETING), ModuleChoice(Module.CLOCK)))
        assert(Module.GREETING !in Modules.of(withIt, Screen.HOME).map { it.module })
    }

    @Test
    fun eachScreenItsOwnOrderAndSwitches() {
        val style = HomeStyle()
        val lock = Modules.switched(Modules.with(style, Screen.LOCK, listOf(ModuleChoice(Module.QUOTE), ModuleChoice(Module.CLOCK))), Screen.LOCK, Module.CLOCK, false)
        // The rest join at the end, off; the home screen is untouched.
        assertEquals(listOf(Module.QUOTE), Modules.shown(lock, Screen.LOCK))
        // Every widget but the greeting, which is gone.
        assertEquals(Module.entries.size - 1, Modules.of(lock, Screen.LOCK).size)
        assertEquals(Modules.shown(style, Screen.HOME), Modules.shown(lock, Screen.HOME))
        assertTrue(Modules.onAnywhere(lock, Module.CLOCK))
        val noClock = Modules.switched(lock, Screen.HOME, Module.CLOCK, false)
        assertFalse(Modules.onAnywhere(noClock, Module.CLOCK))
    }

    @Test
    fun aSessionCanBringItsOwn() {
        val usual = HomeStyle()
        val deepWork = Schedule(name = "Deep work", homeModules = listOf(ModuleChoice(Module.CLOCK), ModuleChoice(Module.HABITS)))
        val bed = Schedule(name = "Bed", homeModules = listOf(ModuleChoice(Module.QUOTE)), lockModules = listOf(ModuleChoice(Module.CLOCK)))
        // Nothing of its own: your usual ones.
        assertEquals(Modules.shown(usual, Screen.HOME), Modules.shown(Modules.during(usual, listOf(1L to Schedule())), Screen.HOME))
        assertEquals(listOf(Module.CLOCK, Module.HABITS), Modules.shown(Modules.during(usual, listOf(1L to deepWork)), Screen.HOME))
        // The one that started last wins, screen by screen.
        val both = Modules.during(usual, listOf(5L to bed, 9L to deepWork))
        assertEquals(listOf(Module.CLOCK, Module.HABITS), Modules.shown(both, Screen.HOME))
        assertEquals(listOf(Module.CLOCK), Modules.shown(both, Screen.LOCK))
    }

    @Test
    fun lockQuoteDefaultsToBottomAndSnapsWhenLastRendered() {
        val style = HomeStyle(showQuote = true)
        // By default on the lock screen, Quote is at the very end, even after turning on Habits or Now playing.
        assertEquals(Module.QUOTE, Modules.of(style, Screen.LOCK).last().module)
        val withHabits = Modules.switched(style, Screen.LOCK, Module.HABITS, true)
        assertEquals(Module.QUOTE, Modules.shown(withHabits, Screen.LOCK).last())
        val withMusic = Modules.switched(withHabits, Screen.LOCK, Module.NOW_PLAYING, true)
        assertEquals(Module.QUOTE, Modules.shown(withMusic, Screen.LOCK).last())

        // Trailing widgets that aren't rendered in-list (e.g. idle Now playing or Note beside clock) don't lift the quote.
        val quoteBeforeIdleMusic = listOf(Module.CLOCK, Module.DATE, Module.QUOTE, Module.NOW_PLAYING)
        assertTrue(Modules.quoteAtLockFoot(quoteBeforeIdleMusic, style, hasHours = false, hasHabits = false, hasNowPlaying = false, hasNoteInList = false, hasJournal = false))
        assertFalse(Modules.quoteAtLockFoot(quoteBeforeIdleMusic, style, hasHours = false, hasHabits = false, hasNowPlaying = true, hasNoteInList = false, hasJournal = false))

        // Dragging Quote above a visible widget moves it inline; dragging it to the end snaps it back to the foot.
        val quoteAboveHabits = listOf(Module.CLOCK, Module.DATE, Module.QUOTE, Module.HABITS)
        assertFalse(Modules.quoteAtLockFoot(quoteAboveHabits, style, hasHours = false, hasHabits = true, hasNowPlaying = false, hasNoteInList = false, hasJournal = false))
        val quoteAtEnd = listOf(Module.CLOCK, Module.DATE, Module.HABITS, Module.QUOTE)
        assertTrue(Modules.quoteAtLockFoot(quoteAtEnd, style, hasHours = false, hasHabits = true, hasNowPlaying = false, hasNoteInList = false, hasJournal = false))
    }

    @Test
    fun widgetFramesAreIndependentPerScreenAndDefaultToPlain() {
        val base = HomeStyle()
        assertEquals(WidgetFrame.PLAIN, base.frameFor(Screen.HOME, Module.HABITS))
        assertEquals(WidgetFrame.PLAIN, base.frameFor(Screen.LOCK, Module.QUOTE))

        val homeTinted = base.withFrame(Screen.HOME, Module.HABITS, WidgetFrame.SOFT_TINT)
        assertEquals(WidgetFrame.SOFT_TINT, homeTinted.frameFor(Screen.HOME, Module.HABITS))
        assertEquals(WidgetFrame.PLAIN, homeTinted.frameFor(Screen.LOCK, Module.HABITS))

        val lockRuled = homeTinted.withFrame(Screen.LOCK, Module.QUOTE, WidgetFrame.LEFT_RULE)
        assertEquals(WidgetFrame.LEFT_RULE, lockRuled.frameFor(Screen.LOCK, Module.QUOTE))
        assertEquals(WidgetFrame.PLAIN, lockRuled.frameFor(Screen.HOME, Module.QUOTE))

        val reset = lockRuled.withFrame(Screen.HOME, Module.HABITS, WidgetFrame.PLAIN)
        assertFalse(Module.HABITS in reset.homeFrames)
    }
}
