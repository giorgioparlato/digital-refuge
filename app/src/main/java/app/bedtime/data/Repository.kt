package app.bedtime.data

import java.time.LocalDateTime
import kotlinx.coroutines.launch
import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.bedtime.engine.Limits
import app.bedtime.engine.Occurrence
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import java.util.UUID

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "bedtime")

/**
 * What changes all day — usage, notes, habit marks, weather, timers — in a file of its own, so that
 * writing it doesn't rewrite the settings and schedules, or make everything reading those read again.
 * Moved over from [store] once, the first time it's opened.
 */
private val Context.days: DataStore<Preferences> by preferencesDataStore(
    name = "bedtime_days",
    produceMigrations = { context -> listOf(MoveToDays(context.store)) },
)

/** Carries the day-to-day keys from the old single file into [days], then takes them out of it. */
internal class MoveToDays(private val old: DataStore<Preferences>) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        Repository.DAY_KEYS.none { it in currentData } && old.data.first().let { prefs -> Repository.DAY_KEYS.any { it in prefs } }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val from = old.data.first()
        return currentData.toMutablePreferences().apply { Repository.DAY_KEYS.forEach { key -> from[key]?.let { this[key] = it } } }.toPreferences()
    }

    override suspend fun cleanUp() {
        old.edit { prefs -> Repository.DAY_KEYS.forEach { prefs.remove(it) } }
    }
}

/** Schedules, runtime state, settings and history, each stored as JSON under its own DataStore key; the rest in [days]. */
class Repository private constructor(context: Context) {
    /**
     * Writes that must finish whatever screen asked for them: a note or an entry saved as a page closes
     * would otherwise go with the page's own scope, half done.
     */
    private val writes = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** [block], run to the end even if the screen that asked has gone. */
    fun keep(block: suspend Repository.() -> Unit) {
        writes.launch { block() }
    }

    private val appContext = context.applicationContext
    private val store = context.store
    private val days = context.days

    private fun storeFor(key: Preferences.Key<String>): DataStore<Preferences> = if (key in DAY_KEYS) days else store

    val schedules: Flow<List<Schedule>> = observe(SCHEDULES, schedulesSerializer, emptyList())
    val runtime: Flow<RuntimeState> = observe(RUNTIME, RuntimeState.serializer(), RuntimeState())
    /** Latest settings seen by any active collector, so LockScreenActivity can render on frame 1 without waiting. */
    @Volatile
    var cachedSettings: AppSettings? = null
        private set

    val settings: Flow<AppSettings> = observe(SETTINGS, AppSettings.serializer(), AppSettings())
        .onEach { cachedSettings = it }
    val history: Flow<List<SessionLog>> = observe(HISTORY, historySerializer, emptyList())

    /** Time in limited apps, a day per entry, newest last. Kept apart so counting never re-runs the engine. */
    val usage: Flow<List<UsageDay>> = observe(USAGE, usageSerializer, emptyList())

    /** Your notes, newest first. Kept apart from the settings, which change far more often. */
    val notes: Flow<List<Note>> = observe(NOTES, notesSerializer, emptyList())

    suspend fun addNote(text: String, at: Long = System.currentTimeMillis()) =
        update(NOTES, notesSerializer, emptyList()) { listOf(Note(text = text, createdAt = at)) + it }

    /** [id]'s note set to [text], or a new note with that id if there isn't one yet. */
    suspend fun saveNote(id: String, text: String, at: Long = System.currentTimeMillis()) = update(NOTES, notesSerializer, emptyList()) { notes ->
        if (notes.any { it.id == id }) notes.map { if (it.id == id) it.copy(text = text, editedAt = at) else it } else listOf(Note(id, text, at)) + notes
    }

    suspend fun editNote(id: String, text: String) = update(NOTES, notesSerializer, emptyList()) { notes ->
        notes.map { if (it.id == id) it.copy(text = text, editedAt = System.currentTimeMillis()) else it }
    }

    /** A word from the look-up, and a little of its meaning, at the foot of the words note, begun if need be; once only. */
    suspend fun saveWord(word: String, meaning: String, at: Long = System.currentTimeMillis()) = update(NOTES, notesSerializer, emptyList()) { notes ->
        val note = notes.firstOrNull { it.id == Notes.WORDS_ID }
        when {
            note == null -> listOf(Note(Notes.WORDS_ID, "# words\n" + Notes.wordLine(word, meaning) + "\n", at)) + notes
            else -> Notes.withWord(note.text, word, meaning)?.let { text -> notes.map { if (it.id == Notes.WORDS_ID) it.copy(text = text, editedAt = at) else it } } ?: notes
        }
    }

    /** Adds [words] to the to-do note as an unticked item, starting the note if there isn't one yet. */
    suspend fun addTodo(words: String, at: Long = System.currentTimeMillis()) = update(NOTES, notesSerializer, emptyList()) { notes ->
        val item = Notes.line(words, LocalDateTime.now(), NoteStyle.TASK, withDate = false)
        if (notes.none { it.id == Notes.TODO_ID }) {
            listOf(Note(Notes.TODO_ID, "# to-do\n$item\n", at)) + notes
        } else {
            // Above those already done, which gather at the foot.
            notes.map { if (it.id == Notes.TODO_ID) it.copy(text = Todo.added(it.text, item), editedAt = at) else it }
        }
    }

    /** What's been marked for each habit, by day. */
    val habitMarks: Flow<List<HabitMark>> = observe(HABIT_MARKS, habitMarksSerializer, emptyList())

    /** [habit]'s mark on [day] set to [value]; 0 takes it away. */
    suspend fun markHabit(habit: String, day: Long, value: Int) = update(HABIT_MARKS, habitMarksSerializer, emptyList()) { marks ->
        marks.filterNot { it.habit == habit && it.day == day } + listOfNotNull(HabitMark(habit, day, value).takeIf { value > 0 })
    }

    /** A habit gone, and its marks with it. */
    suspend fun deleteHabit(id: String) {
        updateSettings { it.copy(habits = it.habits.filterNot { h -> h.id == id }) }
        update(HABIT_MARKS, habitMarksSerializer, emptyList()) { marks -> marks.filterNot { it.habit == id } }
    }

    /** Answers to "was it worth it?", oldest first. */
    val worth: Flow<List<WorthAnswer>> = observe(WORTH, worthSerializer, emptyList())

    suspend fun addWorth(answer: WorthAnswer) = update(WORTH, worthSerializer, emptyList()) { Worth.added(it, answer) }

    /** The microjournal's entries, a day each. */
    val journal: Flow<List<JournalEntry>> = observe(JOURNAL, journalSerializer, emptyList())

    /** Sets [day]'s entry; one left empty goes. */
    suspend fun saveJournal(day: Long, text: String, aims: List<String>, at: Long = System.currentTimeMillis()) =
        update(JOURNAL, journalSerializer, emptyList()) { Journal.saved(it, day, text, aims, at) }


    /** A note moved into another, merged with others, pinned or labelled, as [NoteShelf] does it. */
    suspend fun moveNote(from: String, into: String) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.movedInto(it, from, into, System.currentTimeMillis()) }

    /** The notes in the order of [ids], after a card is dragged to a new place. */
    suspend fun reorderNotes(ids: List<String>) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.reordered(it, ids) }

    suspend fun mergeNotes(ids: List<String>) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.merged(it, ids, System.currentTimeMillis()) }

    suspend fun pinNote(id: String, pinned: Boolean) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.pinned(it, id, pinned) }

    suspend fun remindNote(id: String, at: Long?) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.reminded(it, id, at) }

    /** An answer to "why?", in today's microjournal entry under its heading, newest first, with the moods tapped. */
    /** An answer to "why?", about [from] ("unlocking", or the app), with whether you [wentOn], for the moods' insights. */
    suspend fun addWhy(line: String, moods: List<String> = emptyList(), from: String? = null, wentOn: Boolean? = null, at: Long = System.currentTimeMillis()) =
        update(JOURNAL, journalSerializer, emptyList()) { Journal.answered(it, java.time.LocalDate.now().toEpochDay(), line, moods, at, from, wentOn) }

    /** A mood tapped in the microjournal, or tapped off again. */
    suspend fun addMood(day: Long, mood: String, at: Long = System.currentTimeMillis()) =
        update(JOURNAL, journalSerializer, emptyList()) { Journal.moodAdded(it, day, mood, at) }

    /** [mood] taken off a line again: its latest tap on [day] goes. */
    suspend fun removeLatestMood(day: Long, mood: String) =
        update(JOURNAL, journalSerializer, emptyList()) { entries ->
            entries.firstOrNull { it.day == day }?.moods?.filter { it.mood == mood }?.maxByOrNull { it.at }
                ?.let { Journal.moodRemoved(entries, day, it) } ?: entries
        }

    /** A voice note's line at the foot of [day]'s entry, its words to follow. */
    suspend fun addVoiceLine(day: Long, line: String) =
        update(JOURNAL, journalSerializer, emptyList()) { Journal.answered(it, day, line, emptyList(), System.currentTimeMillis()) }

    /** The words of the voice note [file] in [day]'s entry, once heard; none leaves just the recording. */
    suspend fun voiceTranscribed(day: Long, file: String, words: String?) =
        update(JOURNAL, journalSerializer, emptyList()) { entries -> entries.map { if (it.day == day) it.copy(text = Voice.transcribed(it.text, file, words)) else it } }

    /** A voice note's line at the foot of note [id], or the note begun with it if it isn't saved yet. */
    suspend fun addToNote(id: String, line: String) = update(NOTES, notesSerializer, emptyList()) { notes ->
        if (notes.any { it.id == id }) notes.map { if (it.id == id) it.copy(text = Journal.withLine(it.text, line), editedAt = System.currentTimeMillis()) else it }
        else listOf(Note(id, line, System.currentTimeMillis())) + notes
    }

    /** The words of the voice note [file] in the note made for it, once heard. */
    suspend fun voiceNoteTranscribed(file: String, words: String?) =
        update(NOTES, notesSerializer, emptyList()) { notes -> notes.map { if (file in it.text) it.copy(text = Voice.transcribed(it.text, file, words)) else it } }

    /** A quick note as a line at the foot of today's microjournal entry, timed now, with the moods picked for it. */
    suspend fun addJournalLine(text: String, moods: List<String>, after: Boolean = false, at: Long = System.currentTimeMillis()) {
        val time = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
        val line = Journal.line(time.toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), text, moods)
        update(JOURNAL, journalSerializer, emptyList()) { Journal.answered(it, time.toLocalDate().toEpochDay(), line, moods, at, after = after) }
    }

    /** A mood of your own among those to tap, from now on. */
    suspend fun addMoodTag(mood: String, tone: String? = null) = updateSettings { s ->
        val moods = s.moodTags ?: Why.MOODS
        val coloured = if (tone == null) s else s.copy(moodColours = (s.moodColours ?: emptyMap()) + (mood to tone))
        if (mood in moods) coloured else coloured.copy(moodTags = moods + mood)
    }

    /** A mood's colour changed, one of [Why.TONES]. */
    suspend fun setMoodTone(mood: String, tone: String) = updateSettings { s -> s.copy(moodColours = (s.moodColours ?: emptyMap()) + (mood to tone)) }

    /** A mood renamed, in the moods to tap and in every entry that has it; its colour goes with it, or [tone] if given. */
    suspend fun renameMoodTag(old: String, new: String, tone: String? = null) {
        updateSettings { s ->
            s.copy(
                moodTags = (s.moodTags ?: Why.MOODS).map { if (it == old) new else it }.distinct(),
                moodColours = (s.moodColours ?: emptyMap()) - old + (new to (tone ?: Why.toneOf(s, old))),
            )
        }
        update(JOURNAL, journalSerializer, emptyList()) { Journal.moodRenamed(it, old, new) }
    }

    /** Notes deleted in the last month, newest first. */
    val trash: Flow<List<TrashedNote>> = observe(NOTES_TRASH, trashSerializer, emptyList()).map { NoteShelf.keptTrash(it, System.currentTimeMillis()).sortedByDescending { t -> t.deletedAt } }

    /** Puts back a note from the trash, where it was. */
    suspend fun restoreNote(note: Note, at: Int) {
        update(NOTES, notesSerializer, emptyList()) { notes ->
            if (notes.any { it.id == note.id }) notes else notes.toMutableList().apply { add(at.coerceIn(0, size), note) }
        }
        update(NOTES_TRASH, trashSerializer, emptyList()) { trash -> trash.filterNot { it.note.id == note.id } }
    }

    /** Gone from the trash for good: one, or all of it. */
    suspend fun forgetTrashed(id: String?) = update(NOTES_TRASH, trashSerializer, emptyList()) { trash -> if (id == null) emptyList() else trash.filterNot { it.note.id == id } }

    suspend fun colourNote(id: String, color: Long?) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.coloured(it, id, color) }

    suspend fun labelNote(id: String, labels: List<String>) = update(NOTES, notesSerializer, emptyList()) { NoteShelf.withLabels(it, id, labels) }

    /** Into the trash for a month, where it was kept; a note left empty just goes. */
    suspend fun deleteNote(id: String) {
        var gone: TrashedNote? = null
        update(NOTES, notesSerializer, emptyList()) { notes ->
            val at = notes.indexOfFirst { it.id == id }
            if (at >= 0 && notes[at].text.isNotBlank()) gone = TrashedNote(notes[at], System.currentTimeMillis(), at)
            notes.filterNot { it.id == id }
        }
        gone?.let { item ->
            update(NOTES_TRASH, trashSerializer, emptyList()) { trash -> NoteShelf.keptTrash(trash.filterNot { it.note.id == item.note.id } + item, item.deletedAt) }
        }
    }

    /** The latest weather Breezy Weather sent, if any. */
    val weather: Flow<WeatherNow?> = observe(WEATHER, WeatherNow.serializer().nullable, null)

    suspend fun saveWeather(weather: WeatherNow) = update(WEATHER, WeatherNow.serializer().nullable, null) { weather }

    /** When the timers set from the search end, for the lock screen's countdown. */
    val timers: Flow<List<Long>> = observe(TIMERS, timersSerializer, emptyList())

    /** A timer set from the search, ending at [end]; those already over are dropped. */
    suspend fun addTimer(end: Long, now: Long = System.currentTimeMillis()) =
        update(TIMERS, timersSerializer, emptyList()) { ends -> ends.filter { it > now } + end }

    /** Apps and conversations quieted on the lock screen, each until its session ends. */
    val lockQuiet: Flow<Map<String, Long>> = observe(LOCK_QUIET, quietSerializer, emptyMap())

    suspend fun upsert(schedule: Schedule) = updateSchedules { list ->
        if (list.any { it.id == schedule.id }) list.map { if (it.id == schedule.id) schedule else it }
        else list + schedule
    }

    /**
     * Copies the schedule or block [id] under a fresh name, and returns the copy's id.
     *
     * The copy arrives switched off and with no hours restricting when it can be changed. Both are
     * there to stop a copy being born out of reach: a duplicate of a schedule that is running right
     * now would be running too, and a duplicate of one that can only be changed in the morning
     * couldn't be touched until then. Everything else carries over, which is the point of it.
     */
    suspend fun duplicate(id: String): String? {
        var copyId: String? = null
        updateSchedules { list ->
            val index = list.indexOfFirst { it.id == id }
            if (index < 0) return@updateSchedules list
            val copy = list[index].copy(
                id = UUID.randomUUID().toString(),
                name = copyName(list[index].name, list.mapTo(mutableSetOf()) { it.name }),
                enabled = false,
                editWindow = null,
            )
            copyId = copy.id
            list.toMutableList().also { it.add(index + 1, copy) }
        }
        return copyId
    }

    suspend fun delete(id: String) {
        updateSchedules { list -> list.filterNot { it.id == id } }
        updateRuntime {
            it.copy(overrides = it.overrides - id, activeRuns = it.activeRuns - id)
        }
        updateSettings { if (it.tileBlockId == id) it.copy(tileBlockId = null) else it }
    }

    suspend fun updateSchedules(transform: (List<Schedule>) -> List<Schedule>) =
        update(SCHEDULES, schedulesSerializer, emptyList(), transform)

    suspend fun updateRuntime(transform: (RuntimeState) -> RuntimeState) =
        update(RUNTIME, RuntimeState.serializer(), RuntimeState(), transform)

    /** Skips one upcoming occurrence of [scheduleId], identified by its regular [occurrenceStart]. */
    suspend fun planSkip(scheduleId: String, occurrenceStart: Long) = updateRuntime { state ->
        val base = state.overrides[scheduleId] ?: ScheduleOverride()
        state.copy(
            overrides = state.overrides + (
                scheduleId to base.copy(
                    skippedOccurrenceStart = occurrenceStart,
                    shiftedOccurrenceStart = null,
                    shiftMinutes = 0,
                )
            ),
        )
    }

    /** Shifts one upcoming occurrence of [scheduleId] by [shiftMinutes]; 0 returns it to usual. */
    suspend fun planShift(scheduleId: String, occurrenceStart: Long, shiftMinutes: Int) {
        if (shiftMinutes == 0) {
            clearPlan(scheduleId)
            return
        }
        updateRuntime { state ->
            val base = state.overrides[scheduleId] ?: ScheduleOverride()
            state.copy(
                overrides = state.overrides + (
                    scheduleId to base.copy(
                        skippedOccurrenceStart = null,
                        shiftedOccurrenceStart = occurrenceStart,
                        shiftMinutes = shiftMinutes,
                    )
                ),
            )
        }
    }

    /** Removes any planned one-off skip or shift on [scheduleId], keeping unlock state intact. */
    suspend fun clearPlan(scheduleId: String) = updateRuntime { state ->
        val base = state.overrides[scheduleId] ?: return@updateRuntime state
        val cleaned = base.copy(skippedOccurrenceStart = null, shiftedOccurrenceStart = null, shiftMinutes = 0)
        val overrides = if (cleaned.endedOccurrenceStart == null && cleaned.pausedUntil == null) {
            state.overrides - scheduleId
        } else {
            state.overrides + (scheduleId to cleaned)
        }
        state.copy(overrides = overrides)
    }

    /** Hides one event from the event widget until it ends ([end]); the ones already over are forgotten. */
    suspend fun hideEvent(key: String, end: Long, now: Long = System.currentTimeMillis()) =
        updateRuntime { it.copy(hiddenEvents = it.hiddenEvents.filterValues { over -> over > now } + (key to end)) }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) =
        update(SETTINGS, AppSettings.serializer(), AppSettings(), transform)

    /** Starts [schedule] (a block) now for [minutes], clearing leftovers from a previous run. */
    suspend fun startBlock(schedule: Schedule, minutes: Int) {
        val now = System.currentTimeMillis()
        updateRuntime {
            it.copy(
                activeRuns = it.activeRuns + (schedule.id to Run(now, now + minutes * 60_000L)),
                overrides = it.overrides - schedule.id,
            )
        }
    }

    /**
     * Takes back a block started moments ago, as if it had never begun: no history and no escape.
     * Only within [UNDO_MS] of its start, so a mis-tap costs nothing while a block you meant still
     * can't be left this way. Returns false once that moment has passed.
     */
    suspend fun undoStart(id: String): Boolean {
        val now = System.currentTimeMillis()
        var undone = false
        // One edit for both keys, so the session never lingers in the history without its run.
        store.edit { prefs ->
            val runtime = decode(prefs[RUNTIME], RuntimeState.serializer(), RuntimeState())
            val run = runtime.activeRuns[id]
            if (run == null || !canUndo(run.start, now)) return@edit
            prefs[RUNTIME] = AppJson.encodeToString(RuntimeState.serializer(), runtime.copy(activeRuns = runtime.activeRuns - id))
            val history = decode(prefs[HISTORY], historySerializer, emptyList())
            prefs[HISTORY] = AppJson.encodeToString(historySerializer, history.filterNot { it.scheduleId == id && it.start == run.start })
            undone = true
        }
        return undone
    }

    /** Adds history entries for occurrences seen for the first time. */
    suspend fun recordOccurrences(active: List<Occurrence>) = update(HISTORY, historySerializer, emptyList()) { log ->
        val fresh = active.filter { occ -> log.none { it.scheduleId == occ.schedule.id && it.start == occ.start } }
        if (fresh.isEmpty()) log
        else (log + fresh.map { SessionLog(it.schedule.id, it.schedule.name, it.start, it.end) }).takeLast(MAX_HISTORY)
    }

    suspend fun recordUnlock(occurrence: Occurrence, endedEarly: Boolean, at: Long) = recordEscape(occurrence) {
        it.copy(unlockTimes = it.unlockTimes + at, endedEarlyAt = if (endedEarly) at else it.endedEarlyAt)
    }

    /** Notes that blocking was switched off during [occurrence], so the stats show it. */
    suspend fun recordPause(occurrence: Occurrence, at: Long) = recordEscape(occurrence) { it.copy(pausedAt = it.pausedAt + at) }

    /** Notes an emergency break taken during [occurrence]. */
    suspend fun recordBreak(occurrence: Occurrence, at: Long) = recordEscape(occurrence) { it.copy(breakTimes = it.breakTimes + at) }

    private suspend fun recordEscape(occurrence: Occurrence, change: (SessionLog) -> SessionLog) =
        update(HISTORY, historySerializer, emptyList()) { log ->
            val index = log.indexOfFirst { it.scheduleId == occurrence.schedule.id && it.start == occurrence.start }
            val base = if (index >= 0) log[index] else {
                SessionLog(occurrence.schedule.id, occurrence.schedule.name, occurrence.start, occurrence.end)
            }
            val entry = change(base)
            if (index >= 0) log.toMutableList().also { it[index] = entry } else (log + entry).takeLast(MAX_HISTORY)
        }

    /** Saves a new or edited limit; loosening waits for midnight (see [Limits.save]). */
    suspend fun saveLimit(limit: AppLimit, today: Long) = updateSettings { settings ->
        val existing = settings.limits.firstOrNull { it.id == limit.id }
        val saved = Limits.save(existing, limit, today)
        val limits = if (existing == null) settings.limits + saved else settings.limits.map { if (it.id == limit.id) saved else it }
        settings.copy(limits = Limits.settle(limits, today))
    }

    /** Deletes a limit at once if it was made today, otherwise at midnight. */
    suspend fun deleteLimit(id: String, today: Long) = updateSettings { settings ->
        val limits = settings.limits.mapNotNull { if (it.id == id) Limits.delete(it, today) else it }
        settings.copy(limits = Limits.settle(limits, today))
    }

    /**
     * Changes [day]'s usage, creating it if needed, and keeps only the last [USAGE_DAYS] days; a day that
     * leaves goes into its month's totals, so months last.
     */
    suspend fun updateUsage(day: Long, transform: (UsageDay) -> UsageDay) {
        days.edit { prefs ->
            val (kept, months) = rolled(
                decode(prefs[USAGE], usageSerializer, emptyList()),
                { decode(prefs[USAGE_MONTHS], monthsSerializer, emptyList()) },
                day,
                transform,
            )
            prefs[USAGE] = AppJson.encodeToString(usageSerializer, kept)
            if (months != null) prefs[USAGE_MONTHS] = AppJson.encodeToString(monthsSerializer, months)
        }
    }

    /**
     * Android's months from before refuge counted any of its own, kept so they stay after Android lets
     * them go (it keeps about six). Never one refuge has days for, so nothing is counted twice.
     */
    suspend fun keepEarlierMonths(fromAndroid: Map<String, UsageMonth>, today: java.time.LocalDate) {
        if (fromAndroid.isEmpty()) return
        days.edit { prefs ->
            val months = decode(prefs[USAGE_MONTHS], monthsSerializer, emptyList())
            val usage = decode(prefs[USAGE], usageSerializer, emptyList())
            earlier(months, usage, fromAndroid, today)?.let { prefs[USAGE_MONTHS] = AppJson.encodeToString(monthsSerializer, it) }
        }
    }

    /** Months from days no longer kept one by one: what refuge counted itself. */
    val usageMonths: Flow<List<UsageMonth>> = observe(USAGE_MONTHS, monthsSerializer, emptyList())

    /** Quiets [key] on the lock screen until [until], dropping entries already over. */
    suspend fun quiet(key: String, until: Long) = update(LOCK_QUIET, quietSerializer, emptyMap()) { quiet ->
        val now = System.currentTimeMillis()
        quiet.filterValues { it > now } + (key to until)
    }

    /** Adds time spent in front, by package. */
    suspend fun addUsage(day: Long, seconds: Map<String, Long>) = updateUsage(day) { usage ->
        usage.copy(seconds = usage.seconds + seconds.map { (pkg, s) -> pkg to (usage.seconds[pkg] ?: 0L) + s })
    }

    /** One more open of the limited app [pkg] on [day]. */
    suspend fun recordLaunch(day: Long, pkg: String) = updateUsage(day) { it.copy(launches = it.launches + (pkg to (it.launches[pkg] ?: 0) + 1)) }

    /** One more unlock on [day], in [hour]. */
    suspend fun addUnlock(day: Long, hour: Int) = updateUsage(day) {
        it.copy(unlocks = (it.unlocks ?: 0) + 1, unlockHours = it.unlockHours + (hour to (it.unlockHours[hour] ?: 0) + 1))
    }

    /** Adds time to [day], by hour: in distracting apps, and in any app; and to each distracting app in [apps]. */
    suspend fun addHourly(day: Long, distracting: Map<Int, Long>, all: Map<Int, Long>, apps: Map<String, Long> = emptyMap()) = updateUsage(day) { usage ->
        usage.copy(
            hourly = usage.hourly + distracting.map { (hour, s) -> hour to (usage.hourly[hour] ?: 0L) + s },
            hourlyAll = usage.hourlyAll + all.map { (hour, s) -> hour to (usage.hourlyAll[hour] ?: 0L) + s },
            distractingSeconds = usage.distractingSeconds + apps.filterValues { it > 0 }.map { (app, s) -> app to (usage.distractingSeconds[app] ?: 0L) + s },
        )
    }

    /** Counts one more time the pause before opening [pkg] was shown. */
    suspend fun recordOpen(day: Long, pkg: String) = updateUsage(day) { it.copy(opens = it.opens + (pkg to (it.opens[pkg] ?: 0) + 1)) }

    /** Gives [limitId] [minutes] more today, or with null lifts it for the rest of the day. */
    suspend fun grantLimit(day: Long, limitId: String, at: Long, minutes: Int?) = updateUsage(day) {
        val taken = it.copy(extras = it.extras + (limitId to it.extras[limitId].orEmpty() + at))
        if (minutes == null) {
            taken.copy(lifted = taken.lifted + limitId)
        } else {
            taken.copy(extraMinutes = taken.extraMinutes + (limitId to taken.extraMinutes[limitId].orEmpty() + minutes))
        }
    }

    /**
     * Moves a minimal home still on the old default green to the sage, once. Doing it once, and
     * remembering, is what lets the old green be picked again afterwards without being moved back.
     */
    suspend fun migrateHomeGreen() = updateSettings {
        if (it.homeGreenMigrated) it else it.copy(homeStyle = it.homeStyle.withCurrentGreen(), homeGreenMigrated = true)
    }

    /** Changes your quote choices: your own quotes, favourites, hidden ones, and which rotate. */
    suspend fun updateQuotes(transform: (QuotePrefs) -> QuotePrefs) = updateSettings { it.copy(quotes = transform(it.quotes)) }

    /** Fills the always-available list once with suggested apps that are installed. */
    /**
     * Forgets what you set for apps that are gone, those [installed] says no to: their keywords, your
     * names for them, their place among favourites. What sessions and limits hold stays, so putting an
     * app back can't be a way round them.
     */
    suspend fun forgetGoneApps(installed: (String) -> Boolean) = updateSettings { it.withoutGoneApps(installed) }

    suspend fun seedAlwaysAvailable(suggested: Set<String>) = updateSettings {
        if (it.alwaysAvailableSeeded) it else it.copy(alwaysAvailable = it.alwaysAvailable + suggested, alwaysAvailableSeeded = true)
    }

    /** Creates the starter groups once ("Social & feeds", "Essentials"); empty ones are skipped. */
    suspend fun seedGroups(social: Set<String>, essentials: Set<String>) = updateSettings { settings ->
        if (settings.groupsSeeded) {
            settings
        } else {
            val starters = listOfNotNull(
                AppGroup(name = "Social & feeds", packages = social).takeIf { social.isNotEmpty() },
                AppGroup(name = "Essentials", packages = essentials).takeIf { essentials.isNotEmpty() },
            )
            settings.copy(groups = settings.groups + starters, groupsSeeded = true)
        }
    }

    suspend fun saveGroup(group: AppGroup) = updateSettings { settings ->
        val groups = if (settings.groups.any { it.id == group.id }) {
            settings.groups.map { if (it.id == group.id) group else it }
        } else {
            settings.groups + group
        }
        settings.copy(groups = groups)
    }

    suspend fun deleteGroup(id: String) = updateSettings { it.copy(groups = it.groups.filterNot { group -> group.id == id }) }

    /**
     * Everything worth keeping across a reinstall. Running sessions are left out on purpose, and the
     * microjournal unless you've asked for it in backups.
     */
    suspend fun snapshot(): Backup = Backup(
        exportedAt = System.currentTimeMillis(),
        schedules = schedules.first(),
        settings = settings.first(),
        history = history.first(),
        notes = notes.first(),
        journal = if (settings.first().backupJournal) journal.first() else emptyList(),
        habitMarks = habitMarks.first(),
        worth = worth.first(),
        usage = usage.first(),
        usageMonths = usageMonths.first(),
    )

    /** The key backups are sealed with, made from your passphrase; null writes them as plain text. Never in a backup. */
    val backupKey: Flow<BackupKey?> = observe(BACKUP_KEY, BackupKey.serializer().nullable, null)

    suspend fun setBackupKey(key: BackupKey?) = update(BACKUP_KEY, BackupKey.serializer().nullable, null) { key }

    /** A backup file's text: [snapshot], sealed when there's a passphrase. Slow then: call it off the main thread. */
    suspend fun backupText(): String {
        val json = Backup.encode(snapshot())
        return backupKey.first()?.let { BackupSeal.seal(json, it) } ?: json
    }

    /**
     * Replaces schedules, settings and history with [backup], and the notes, habit marks and phone use
     * too when it has them (an older backup hasn't, and shouldn't wipe yours). Runtime state is left alone.
     * Returns the sanitized [AppSettings] actually saved for this phone.
     */
    suspend fun restore(backup: Backup): AppSettings {
        // Where this phone writes its weekly backups, and whether they hold the microjournal, are this phone's, not the file's.
        val here = settings.first()
        val persisted = runCatching { appContext.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        val readable = persisted.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        val writable = persisted.filter { it.isWritePermission }.map { it.uri.toString() }.toSet()
        val hasModel = app.bedtime.voice.VoiceRecorder.modelFile(appContext).exists()
        val restored = sanitizedForRestore(backup.settings, here, readable::contains, writable::contains, hasModel)
        store.edit { prefs ->
            prefs[SCHEDULES] = AppJson.encodeToString(schedulesSerializer, backup.schedules)
            prefs[SETTINGS] = AppJson.encodeToString(AppSettings.serializer(), restored)
            prefs[HISTORY] = AppJson.encodeToString(historySerializer, backup.history)
        }
        days.edit { prefs ->
            if (backup.notes.isNotEmpty()) prefs[NOTES] = AppJson.encodeToString(notesSerializer, backup.notes)
            // The microjournal, joined with this phone's: a day in both keeps this phone's.
            if (backup.journal.isNotEmpty()) {
                val here = decode(prefs[JOURNAL], journalSerializer, emptyList())
                prefs[JOURNAL] = AppJson.encodeToString(journalSerializer, (backup.journal.associateBy { it.day } + here.associateBy { it.day }).values.sortedBy { it.day })
            }
            if (backup.habitMarks.isNotEmpty()) prefs[HABIT_MARKS] = AppJson.encodeToString(habitMarksSerializer, backup.habitMarks)
            // "Was it worth it?", joined with this phone's answers.
            if (backup.worth.isNotEmpty()) {
                val here = decode(prefs[WORTH], worthSerializer, emptyList())
                prefs[WORTH] = AppJson.encodeToString(worthSerializer, (backup.worth + here).distinctBy { it.at to it.app }.sortedBy { it.at }.takeLast(Worth.KEPT))
            }
            // Phone use, only from files that have it, joined with what this phone has counted since.
            if (backup.usage.isNotEmpty()) {
                val here = decode(prefs[USAGE], usageSerializer, emptyList())
                prefs[USAGE] = AppJson.encodeToString(usageSerializer, merged(backup.usage, here))
            }
            if (backup.usageMonths.isNotEmpty()) {
                val here = decode(prefs[USAGE_MONTHS], monthsSerializer, emptyList())
                prefs[USAGE_MONTHS] = AppJson.encodeToString(monthsSerializer, (backup.usageMonths.associateBy { it.month } + here.associateBy { it.month }).values.sortedBy { it.month }.takeLast(MONTHS_KEPT))
            }
        }
        return restored
    }

    private fun <T> observe(key: Preferences.Key<String>, serializer: KSerializer<T>, default: T): Flow<T> =
        storeFor(key).data.map { decode(it[key], serializer, default) }.distinctUntilChanged()

    private suspend fun <T> update(key: Preferences.Key<String>, serializer: KSerializer<T>, default: T, transform: (T) -> T) {
        storeFor(key).edit { prefs ->
            prefs[key] = AppJson.encodeToString(serializer, transform(decode(prefs[key], serializer, default)))
        }
    }

    private fun <T> decode(raw: String?, serializer: KSerializer<T>, default: T): T =
        raw?.let { Problems.attempt("reading ${serializer.descriptor.serialName}") { AppJson.decodeFromString(serializer, it) } } ?: default

    companion object {
        private val SCHEDULES = stringPreferencesKey("schedules")
        private val RUNTIME = stringPreferencesKey("runtime")
        private val SETTINGS = stringPreferencesKey("settings")
        private val HISTORY = stringPreferencesKey("history")
        private val USAGE = stringPreferencesKey("usage")
        private val LOCK_QUIET = stringPreferencesKey("lockQuiet")
        private val TIMERS = stringPreferencesKey("timers")
        private val USAGE_MONTHS = stringPreferencesKey("usageMonths")
        private val monthsSerializer = ListSerializer(UsageMonth.serializer())
        private const val MONTHS_KEPT = 24
        private val NOTES = stringPreferencesKey("notes")
        private val JOURNAL = stringPreferencesKey("journal")
        private val WORTH = stringPreferencesKey("worth")
        private val worthSerializer = ListSerializer(WorthAnswer.serializer())
        private val NOTES_TRASH = stringPreferencesKey("notes_trash")
        private val trashSerializer = ListSerializer(TrashedNote.serializer())
        private val journalSerializer = ListSerializer(JournalEntry.serializer())
        private val WEATHER = stringPreferencesKey("weather")
        private val BACKUP_KEY = stringPreferencesKey("backupKey")
        private val notesSerializer = ListSerializer(Note.serializer())
        private val HABIT_MARKS = stringPreferencesKey("habit_marks")
        private val habitMarksSerializer = ListSerializer(HabitMark.serializer())

        /** The keys kept in the day-to-day file rather than with the settings. */
        internal val DAY_KEYS: Set<Preferences.Key<String>> by lazy { setOf(USAGE, USAGE_MONTHS, NOTES, NOTES_TRASH, JOURNAL, HABIT_MARKS, WEATHER, TIMERS, LOCK_QUIET, WORTH) }
        private val quietSerializer = MapSerializer(String.serializer(), Long.serializer())
        private val timersSerializer = ListSerializer(Long.serializer())
        /** About three years of nightly sessions, or several months of a busy mix: still a small file. */
        private const val MAX_HISTORY = 1000
        /** Nine weeks: enough for a week against the usual of the four before, and the last eight weeks. */
        private const val USAGE_DAYS = 63
        private val usageSerializer = ListSerializer(UsageDay.serializer())

        /**
         * [days] with [day] changed by [transform] (made if it isn't there), the last [USAGE_DAYS] kept;
         * and if any fell out, [months] with them added, the last [MONTHS_KEPT] kept, else null.
         */
        internal fun rolled(days: List<UsageDay>, months: () -> List<UsageMonth>, day: Long, transform: (UsageDay) -> UsageDay): Pair<List<UsageDay>, List<UsageMonth>?> {
            val today = days.lastOrNull { it.day == day } ?: UsageDay(day)
            val all = (days.filterNot { it.day == day } + transform(today)).sortedBy { it.day }
            val gone = all.dropLast(USAGE_DAYS)
            val kept = if (gone.isEmpty()) null else PhoneUsage.fromRecords(gone).values.sortedBy { it.day }.fold(months()) { m, d -> UseMonths.add(m, d) }.takeLast(MONTHS_KEPT)
            return all.takeLast(USAGE_DAYS) to kept
        }

        /**
         * [months] with those of [fromAndroid] from before the first month refuge has anything of (its
         * months, its [usage] days, or this one), the last [MONTHS_KEPT] kept; null if none are new.
         */
        internal fun earlier(months: List<UsageMonth>, usage: List<UsageDay>, fromAndroid: Map<String, UsageMonth>, today: java.time.LocalDate): List<UsageMonth>? {
            val first = (months.map { it.month } + usage.map { UseMonths.key(it.day) } + UseMonths.key(today.toEpochDay())).min()
            val have = months.map { it.month }.toSet()
            val added = fromAndroid.values.filter { it.month < first && it.month !in have && it.days > 0 && it.total > 0 }
            if (added.isEmpty()) return null
            return (months + added).sortedBy { it.month }.takeLast(MONTHS_KEPT)
        }

        /** The file's days and this phone's together; a day in both keeps this phone's, which counted it live. */
        internal fun merged(fromFile: List<UsageDay>, here: List<UsageDay>): List<UsageDay> =
            (fromFile.associateBy { it.day } + here.associateBy { it.day }).values.sortedBy { it.day }.takeLast(USAGE_DAYS)

        /**
         * Prepares restored settings for this device: keeps this phone's weekly backup setup and
         * onboarded state, and drops stale folder/file URIs or Whisper model names that don't have
         * access or files on this device.
         */
        internal fun sanitizedForRestore(
            fromBackup: AppSettings,
            here: AppSettings,
            canReadUri: (String) -> Boolean,
            canWriteUri: (String) -> Boolean,
            hasWhisperModel: Boolean,
        ): AppSettings {
            val voiceFolder = fromBackup.voiceFolder?.takeIf(canWriteUri)
            val voiceModel = fromBackup.voiceModel?.takeIf { hasWhisperModel }
            val notesExportFolder = fromBackup.notesExportFolder?.takeIf(canWriteUri)
            val notesAutoExport = fromBackup.notesAutoExport && notesExportFolder != null
            val obsidianVault = fromBackup.obsidianVault?.takeIf(canReadUri)
            val filesFolder = fromBackup.filesFolder?.takeIf(canReadUri)
            val filesFolders = fromBackup.filesFolders.filter(canReadUri)
            val noteTargets = fromBackup.noteTargets.filter { it.uri.startsWith("refuge:") || canWriteUri(it.uri) }
            val effectiveHome = fromBackup.homeScreen && Features.isOn(fromBackup, RefugeFeature.LAUNCHER)
            return fromBackup.copy(
                onboarded = true,
                homeScreen = effectiveHome,
                backupFolder = here.backupFolder,
                lastBackupAt = here.lastBackupAt,
                backupJournal = here.backupJournal,
                voiceFolder = voiceFolder,
                voiceModel = voiceModel,
                notesExportFolder = notesExportFolder,
                notesAutoExport = notesAutoExport,
                obsidianVault = obsidianVault,
                filesFolder = filesFolder,
                filesFolders = filesFolders,
                noteTargets = noteTargets,
            )
        }

        /** How long after starting a block it can still be taken back with "undo". */
        const val UNDO_MS = 10_000L

        /** Whether a block that started at [start] can still be undone at [now]. */
        fun canUndo(start: Long, now: Long): Boolean = now - start in 0 until UNDO_MS
        private val schedulesSerializer = ListSerializer(Schedule.serializer())
        private val historySerializer = ListSerializer(SessionLog.serializer())

        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository = instance ?: synchronized(this) {
            instance ?: Repository(context.applicationContext).also { instance = it }
        }
    }
}

/**
 * "Bedtime" becomes "Bedtime copy", then "Bedtime copy 2" and on, never landing on a name already
 * in use — two schedules with the same name would be indistinguishable everywhere they are listed.
 */
internal fun copyName(name: String, taken: Set<String>): String {
    // Copying a copy counts on from it rather than stacking: "Bedtime copy 2", never "Bedtime copy copy".
    val root = COPY_SUFFIX.find(name)?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: name
    val base = "$root copy"
    if (base !in taken) return base
    var n = 2
    while ("$base $n" in taken) n++
    return "$base $n"
}

private val COPY_SUFFIX = Regex("""^(.*?)\s+copy(?:\s+\d+)?$""")
