package app.bedtime.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesTest {
    @Test
    fun allSixOptionalFeaturesDefaultToOnForExistingSaves() {
        val fresh = AppSettings()
        assertEquals(6, RefugeFeature.entries.size)
        RefugeFeature.entries.forEach { assertTrue(Features.isOn(fresh, it)) }
        assertEquals(6, Features.enabledCount(fresh))
        assertTrue(Features.summary(fresh).startsWith("All 6 on"))
    }

    @Test
    fun togglingFeaturesIsIndependentAndUpdatesWidgetsAndVoiceReady() {
        val voiceConfigured = AppSettings(voiceOn = true, voiceFolder = "content://v", voiceModel = "/m.bin")
        assertTrue(Voice.ready(voiceConfigured))

        val withoutVoice = Features.with(voiceConfigured, RefugeFeature.VOICE, false)
        assertFalse(Features.isOn(withoutVoice, RefugeFeature.VOICE))
        assertFalse(Voice.ready(withoutVoice))
        // Other features stay on independently (Launcher vs Lock screen, Notes vs Microjournal).
        assertTrue(Features.isOn(withoutVoice, RefugeFeature.NOTES))
        assertTrue(Features.isOn(withoutVoice, RefugeFeature.JOURNAL))
        assertTrue(Features.isOn(withoutVoice, RefugeFeature.LAUNCHER))
        assertTrue(Features.isOn(withoutVoice, RefugeFeature.LOCK_SCREEN))

        val noNotesYesJournal = Features.with(withoutVoice, RefugeFeature.NOTES, false)
        assertFalse(Features.moduleAllowed(noNotesYesJournal, Module.NOTE))
        assertTrue(Features.moduleAllowed(noNotesYesJournal, Module.JOURNAL))
        assertTrue(Features.moduleAllowed(noNotesYesJournal, Module.CLOCK))
        assertEquals(4, Features.enabledCount(noNotesYesJournal))

        val focusOnly = RefugeFeature.entries.fold(freshSettings()) { acc, f -> Features.with(acc, f, false) }
        assertEquals(0, Features.enabledCount(focusOnly))
        assertTrue(Features.summary(focusOnly).startsWith("Focus only"))
    }

    @Test
    fun disablingLauncherLockScreenOrJournalTurnsOffRuntimeBehavior() {
        val active = AppSettings(
            homeScreen = true,
            journalOn = true,
            homeStyle = HomeStyle(lockScreen = true, lockAlways = true),
        )
        assertTrue(Features.everydayLauncherOn(active))
        assertTrue(Features.lockScreenInSessionOn(active))
        assertTrue(Features.lockScreenAlwaysOn(active))
        assertTrue(Features.journalActive(active))

        val withoutLauncher = Features.with(active, RefugeFeature.LAUNCHER, false)
        assertFalse(withoutLauncher.homeScreen)
        assertFalse(Features.everydayLauncherOn(withoutLauncher))
        assertFalse(Features.lockScreenAlwaysOn(withoutLauncher))
        assertTrue(Features.lockScreenInSessionOn(withoutLauncher))

        val withoutLock = Features.with(active, RefugeFeature.LOCK_SCREEN, false)
        assertFalse(Features.lockScreenInSessionOn(withoutLock))
        assertFalse(Features.lockScreenAlwaysOn(withoutLock))

        val withoutJournal = Features.with(active, RefugeFeature.JOURNAL, false)
        assertFalse(Features.journalActive(withoutJournal))
    }

    private fun freshSettings() = AppSettings()
}
