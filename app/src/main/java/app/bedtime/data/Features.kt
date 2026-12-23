package app.bedtime.data

/**
 * Optional parts of digital refuge that can be switched off from Settings › Get started › Choose
 * features. Core focus (schedules, focus blocks, limits and phone-use insights) is always on.
 * Turning a feature off hides its settings, tabs and widgets without deleting any saved data.
 */
enum class RefugeFeature(val title: String, val description: String) {
    LAUNCHER("Launcher", "Use refuge as your everyday home screen, with favourites and search"),
    LOCK_SCREEN("Lock screen", "Refuge's calm lock screen, with its own look, widgets, gestures and notifications"),
    NOTES("Notes", "Markdown notes, quick notes, to-do list and Obsidian folders"),
    JOURNAL("Microjournal", "A line a day, journal prompts and moods"),
    HABITS("Habits", "Habit tracker, streaks, year view and habit widgets"),
    VOICE("Voice notes", "Speak notes and journal lines with offline transcription"),
}

object Features {
    /** Whether [feature] is shown; null (older saves) keeps everything on so updates never hide existing setups. */
    fun isOn(settings: AppSettings, feature: RefugeFeature): Boolean = when (feature) {
        RefugeFeature.LAUNCHER -> settings.featureLauncher
        RefugeFeature.LOCK_SCREEN -> settings.featureLockScreen
        RefugeFeature.NOTES -> settings.featureNotes
        RefugeFeature.JOURNAL -> settings.featureJournal
        RefugeFeature.HABITS -> settings.featureHabits
        RefugeFeature.VOICE -> settings.featureVoice
    } ?: true

    /** [settings] with [feature] switched [on] or off; underlying data stays untouched. */
    fun with(settings: AppSettings, feature: RefugeFeature, on: Boolean): AppSettings = when (feature) {
        RefugeFeature.LAUNCHER -> settings.copy(featureLauncher = on, homeScreen = if (on) settings.homeScreen else false)
        RefugeFeature.LOCK_SCREEN -> settings.copy(featureLockScreen = on)
        RefugeFeature.NOTES -> settings.copy(featureNotes = on)
        RefugeFeature.JOURNAL -> settings.copy(featureJournal = on)
        RefugeFeature.HABITS -> settings.copy(featureHabits = on)
        RefugeFeature.VOICE -> settings.copy(featureVoice = on)
    }

    /** Whether refuge's everyday launcher is both switched on and enabled in Choose features. */
    fun everydayLauncherOn(settings: AppSettings): Boolean = settings.homeScreen && isOn(settings, RefugeFeature.LAUNCHER)

    /** Whether refuge's lock screen should appear during sessions. */
    fun lockScreenInSessionOn(settings: AppSettings): Boolean = isOn(settings, RefugeFeature.LOCK_SCREEN) && settings.homeStyle.lockScreen

    /** Whether refuge's lock screen should appear outside sessions too (requires everyday launcher). */
    fun lockScreenAlwaysOn(settings: AppSettings): Boolean =
        isOn(settings, RefugeFeature.LOCK_SCREEN) && everydayLauncherOn(settings) && settings.homeStyle.lockAlways

    /** Whether the microjournal is both switched on and enabled in Choose features. */
    fun journalActive(settings: AppSettings): Boolean = settings.journalOn && isOn(settings, RefugeFeature.JOURNAL)

    /** Whether a home/lock widget [module] belongs to an enabled feature. */
    fun moduleAllowed(settings: AppSettings, module: Module): Boolean = when (module) {
        Module.NOTE -> isOn(settings, RefugeFeature.NOTES)
        Module.JOURNAL -> isOn(settings, RefugeFeature.JOURNAL)
        Module.HABITS -> isOn(settings, RefugeFeature.HABITS)
        else -> true
    }

    fun enabledCount(settings: AppSettings): Int = RefugeFeature.entries.count { isOn(settings, it) }

    /** Compact status for the "Choose features" row in Settings › Get started. */
    fun summary(settings: AppSettings): String {
        val count = enabledCount(settings)
        val total = RefugeFeature.entries.size
        return when (count) {
            total -> "All $total on · turn off what you don't use"
            0 -> "Focus only · all extras hidden"
            else -> "$count of $total on · nothing is deleted when hidden"
        }
    }
}
