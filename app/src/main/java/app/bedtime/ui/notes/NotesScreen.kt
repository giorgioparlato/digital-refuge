package app.bedtime.ui.notes

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import app.bedtime.ui.components.LineIcons
import app.bedtime.data.TrashedNote
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.focus.focusRequester
import app.bedtime.data.DoneTodo
import app.bedtime.data.Todo
import kotlinx.coroutines.flow.first

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import app.bedtime.data.NoteShelf
import app.bedtime.data.NoteWidget

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlinx.coroutines.delay
import app.bedtime.data.Notes
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.data.Note
import app.bedtime.data.Repository
import app.bedtime.ui.components.AddCircleButton
import app.bedtime.ui.components.CardRadius
import app.bedtime.ui.components.ObsidianTopBar
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.components.SwipeToDelete
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.VerbatimText
import app.bedtime.ui.formatTime
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Your notes, kept in the app: quick ones from the minimal home's search, and any you write here. */
@Composable
fun NotesScreen(onBack: (() -> Unit)?, initialOpen: String? = null, onSettings: (() -> Unit)? = null, openJournal: Boolean = false, journalDay: Long? = null) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val notes by repo.notes.collectAsStateWithLifecycle(initialValue = null)
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val trash by repo.trash.collectAsStateWithLifecycle(initialValue = emptyList())
    // Straight into today's microjournal, prompts showing, when that's what was asked for (from the lock screen).
    var journal by rememberSaveable { mutableStateOf(openJournal || journalDay != null) }
    val journalEntries by repo.journal.collectAsStateWithLifecycle(initialValue = emptyList())
    if (journal) {
        JournalContent(onBack = { journal = false }, openToday = openJournal, openDay = journalDay)
        return
    }
    NotesContent(
        notes = notes ?: return,
        // Saved through to the end, even when the page closes as it saves.
        onSave = { id, text -> repo.keep { saveNote(id, text) } },
        onDelete = { id -> scope.launch { repo.deleteNote(id) } },
        onBack = onBack,
        initialOpen = initialOpen,
        // The microjournal's row once it's on, or once there's anything in it (your answers to "why?").
        onJournal = if (settings?.journalOn == true || journalEntries.isNotEmpty()) ({ journal = true }) else null,
        onSettings = onSettings,
        trash = trash,
        // A voice note's recordings, a tap from your audio player.
        onPlay = settings?.voiceFolder?.let { folder -> { file -> scope.launch { app.bedtime.voice.VoicePlayer.open(context, folder, file) } } },
        onRecord = settings?.takeIf { app.bedtime.data.Voice.ready(it) }?.let { { id -> context.startActivity(app.bedtime.voice.RecordActivity.intent(context, note = id)) } },
        view = settings?.notesView ?: app.bedtime.data.NotesView.LIST,
        onView = { v -> scope.launch { repo.updateSettings { it.copy(notesView = v) } } },
        sort = settings?.notesSort ?: app.bedtime.data.NotesSort.CUSTOM,
        onSort = { by -> scope.launch { repo.updateSettings { it.copy(notesSort = by) } } },
        shelf = ShelfHandlers(
            colour = { id, color -> scope.launch { repo.colourNote(id, color) } },
            move = { from, into -> scope.launch { repo.moveNote(from, into) } },
            merge = { ids -> scope.launch { repo.mergeNotes(ids) } },
            reorder = { ids -> scope.launch { repo.reorderNotes(ids) } },
            pin = { id, pinned -> scope.launch { repo.pinNote(id, pinned) } },
            label = { id, labels -> scope.launch { repo.labelNote(id, labels) } },
            restore = { note, at -> scope.launch { repo.restoreNote(note, at) } },
            forget = { id -> scope.launch { repo.forgetTrashed(id) } },
            remind = { id, at ->
                scope.launch {
                    repo.remindNote(id, at)
                    app.bedtime.service.NoteReminders.schedule(context, repo.notes.first())
                }
            },
        ),
    )
}

/** What a held note can do: move into another, merge with others, be pinned, labelled, coloured, put back, or remind you. */
internal class ShelfHandlers(
    val colour: (String, Long?) -> Unit = { _, _ -> },
    val move: (from: String, into: String) -> Unit = { _, _ -> },
    val merge: (List<String>) -> Unit = {},
    /** Your own order, after a card is dragged to a new place. */
    val reorder: (List<String>) -> Unit = {},
    val pin: (String, Boolean) -> Unit = { _, _ -> },
    val label: (String, List<String>) -> Unit = { _, _ -> },
    val restore: (Note, Int) -> Unit = { _, _ -> },
    /** Gone from the trash for good: one, or all with null. */
    val forget: (String?) -> Unit = {},
    val remind: (String, Long?) -> Unit = { _, _ -> },
)

/**
 * The list of notes, or one open to edit. It's saved as you type ([onSave] with its id, new or not), so
 * nothing waits on leaving cleanly; a note left empty is deleted on the way out.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun NotesContent(
    notes: List<Note>,
    onSave: (id: String, text: String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: (() -> Unit)?,
    /** One of a note's recordings, by file, opened in your audio player. */
    onPlay: ((String) -> Unit)? = null,
    /** A voice note recorded into the note open, by its id, once they're set up. */
    onRecord: ((String) -> Unit)? = null,
    initialOpen: String? = null,
    /** The microjournal, when it's switched on: a row of its own at the top. */
    onJournal: (() -> Unit)? = null,
    /** Where quick notes go, the microjournal and the rest, from the top bar. */
    onSettings: (() -> Unit)? = null,
    shelf: ShelfHandlers = ShelfHandlers(),
    /** Notes deleted in the last month, to put back. */
    trash: List<TrashedNote> = emptyList(),
    /** A list, cards in two columns, or titles alone; and choosing which. */
    view: app.bedtime.data.NotesView = app.bedtime.data.NotesView.LIST,
    onView: (app.bedtime.data.NotesView) -> Unit = {},
    /** Your own order, or newest first by edit or by creation; and choosing which. */
    sort: app.bedtime.data.NotesSort = app.bedtime.data.NotesSort.CUSTOM,
    onSort: (app.bedtime.data.NotesSort) -> Unit = {},
) {
    // The note open to edit, by id; a new one gets its id as it opens.
    var open by rememberSaveable { mutableStateOf(initialOpen) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var reminding by remember { mutableStateOf<Note?>(null) }
    reminding?.let { note ->
        RemindDialog(note.remindAt, onDismiss = { reminding = null }) { at ->
            shelf.remind(note.id, at)
            reminding = null
        }
    }
    // Deleted with a moment to take it back.
    val deleteWithUndo: (Note) -> Unit = { note ->
        val at = notes.indexOfFirst { it.id == note.id }
        onDelete(note.id)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar("in the trash for a month", "undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) shelf.restore(note, at)
        }
    }
    val editing = open
    if (editing != null) {
        val note = notes.firstOrNull { it.id == editing }
        val todo = editing == Notes.TODO_ID
        val wordsNote = editing == Notes.WORDS_ID
        var editWordsRaw by rememberSaveable(editing) { mutableStateOf(false) }
        val savedWords = remember(note?.text, wordsNote) { if (wordsNote) Notes.savedWords(note?.text.orEmpty()) else emptyList() }
        if (wordsNote && !editWordsRaw && savedWords.isNotEmpty()) {
            WordsNoteReader(
                words = savedWords,
                onBack = { open = null },
                onEdit = { editWordsRaw = true },
                onRemind = note?.let { { reminding = it } },
                onDelete = note?.let { { open = null; deleteWithUndo(it) } },
            )
            return
        }
        // What the editor started from, fixed once it's open (the note itself changes as it's saved). The
        // to-do's done ones are kept apart, folded by when they were done, under what's still to do.
        val initial = remember(editing, editWordsRaw) { note?.text.orEmpty().let { if (todo) Todo.split(it).first else it } }
        var done by remember(editing) { mutableStateOf(if (todo) Todo.split(note?.text.orEmpty()).second else emptyList()) }
        val whole = { text: String -> if (todo) Todo.join(text, done) else text }
        val today = java.time.LocalDate.now()
        // A fresh editor for each note, so one never carries another's words.
        androidx.compose.runtime.key(editing, editWordsRaw) {
            NoteEditor(
                initial = initial,
                isNew = note == null && initial.isEmpty(),
                // A new note opens ready to write.
                focus = note == null && initial.isEmpty(),
                title = if (wordsNote) "Words" else null,
                onSave = { text -> whole(text).let { if (it.isNotBlank() && it != note?.text) onSave(editing, it) } },
                onDone = { text ->
                    val all = whole(text)
                    if (all.isBlank()) {
                        if (note != null) onDelete(editing)
                    } else if (all != note?.text) {
                        onSave(editing, all)
                    }
                    if (wordsNote && editWordsRaw && Notes.savedWords(all).isNotEmpty()) editWordsRaw = false else open = null
                },
                onDelete = note?.let { { open = null; deleteWithUndo(it) } },
                outside = remember(editing) { app.bedtime.voice.VoiceRecorder.notesEdits(editing) },
                actions = {
                    if (wordsNote && editWordsRaw) {
                        TextButton(onClick = {
                            editWordsRaw = false
                        }) { Text("Read", color = Obsidian.colors.accentText) }
                    }
                    if (onRecord != null && !todo) {
                        IconButton(onClick = { onRecord(editing) }) {
                            Icon(app.bedtime.ui.components.BedtimeIcons.Mic, contentDescription = "record a voice note into it", tint = Obsidian.colors.accentText)
                        }
                    }
                    if (note != null) {
                        IconButton(onClick = { reminding = note }) {
                            Icon(LineIcons.Notifications, contentDescription = "remind me", tint = if (note.remindAt != null) Obsidian.colors.accent else Obsidian.colors.textMuted)
                        }
                    }
                },
                saveWith = done,
                panel = if (onPlay == null || app.bedtime.data.Voice.recordings(initial).isEmpty()) null else { value, _ ->
                    Column(Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) {
                        RecordingChips(app.bedtime.data.Voice.recordings(value.text), onPlay)
                    }
                },
                onTick = if (!todo) null else { text, line ->
                    val (rest, nowDone) = Todo.split(Todo.toggled(Todo.join(text, done), line, today))
                    done = nowDone
                    rest
                },
                below = if (!todo) null else { set, current ->
                    DoneTodos(
                        done, today,
                        onUntick = { item ->
                            val all = Todo.join(current(), done)
                            val lines = all.lines()
                            val from = current().lines().size
                            val at = (from until lines.size).firstOrNull { lines[it] == item.lines.first() }
                            if (at != null) {
                                val (rest, nowDone) = Todo.split(Todo.toggled(all, at, today))
                                done = nowDone
                                set(rest)
                            }
                        },
                        onClear = { done = emptyList() },
                    )
                },
            )
        }
        return
    }
    val c = Obsidian.colors
    var trashOpen by rememberSaveable { mutableStateOf(false) }
    if (trashOpen) {
        TrashList(trash, onBack = { trashOpen = false }, onPutBack = { shelf.restore(it.note, it.at) }, onForget = shelf.forget)
        return
    }
    // Notes picked to merge, in the order picked; a held note's menu; and the dialogs it leads to.
    var picking by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<Note?>(null) }
    var labelling by remember { mutableStateOf<Note?>(null) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    // The page's own search: words anywhere in a note; null when closed.
    var searching by rememberSaveable { mutableStateOf<String?>(null) }
    val query = searching?.trim().orEmpty()
    BackHandler(enabled = searching != null && picking == null) { searching = null }
    val allLabels = NoteShelf.labels(notes)
    if (filter != null && filter !in allLabels) filter = null
    val selected = picking
    BackHandler(enabled = selected != null) { picking = null }
    moving?.let { note ->
        MoveIntoDialog(note, notes, onDismiss = { moving = null }) { into ->
            shelf.move(note.id, into)
            moving = null
        }
    }
    labelling?.let { note ->
        LabelsDialog(note.labels, allLabels, onDismiss = { labelling = null }) { labels ->
            shelf.label(note.id, labels)
            labelling = null
        }
    }
    var colouring by remember { mutableStateOf<Note?>(null) }
    colouring?.let { note ->
        ColourDialog(note.color, onDismiss = { colouring = null }) { color ->
            shelf.colour(note.id, color)
            colouring = null
        }
    }
    // A note's colour, tinting its card over the usual one; none leaves it as it was.
    val cardColour = { note: Note -> note.color?.let { Color(it).copy(alpha = 0.22f).compositeOver(c.bgSecondary) } ?: c.bgSecondary }
    val titles = view == app.bedtime.data.NotesView.TITLES
    // The to-do first, then those pinned, then the rest, each part in the order you sort by.
    val shown = NoteShelf.labelled(NoteShelf.sorted(notes, sort), filter).filter { query.isEmpty() || it.text.contains(query, ignoreCase = true) }
    // Notes can be dragged into your own order in any view (list, cards, or titles) when all notes are in view.
    val grid = androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState()
    val canDrag = selected == null && filter == null && query.isEmpty()
    val verticalGapPx = with(androidx.compose.ui.platform.LocalDensity.current) { (if (titles) 6.dp else 10.dp).toPx() }
    val twoColumns = view == app.bedtime.data.NotesView.CARDS
    // While one is dragged: the order as it stands, which card, and how far it's been moved.
    var dragOrder by remember { mutableStateOf<List<String>?>(null) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragBy by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Held until the saved order comes back, so the cards don't jump back for a moment.
    LaunchedEffect(notes) { if (dragging == null) dragOrder = null }
    val listed = dragOrder?.let { order -> shown.sortedBy { order.indexOf(it.id) } } ?: shown
    val latest = androidx.compose.runtime.rememberUpdatedState(listed)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // One note's card: tap to open (or pick, when merging), hold for its menu, swipe to the trash; in
    // cards, hold and move to drag it somewhere else.
    val noteCard: @Composable (Note) -> Unit = { note ->
        val order = selected?.indexOf(note.id)?.takeIf { it >= 0 }
        val lifted = dragging == note.id
        Box(
            Modifier
                .zIndex(if (lifted) 1f else 0f)
                .graphicsLayer {
                    if (lifted) {
                        translationX = if (twoColumns) dragBy.x else 0f
                        translationY = dragBy.y
                        scaleX = 1.03f
                        scaleY = 1.03f
                        shadowElevation = 12.dp.toPx()
                        shape = RoundedCornerShape(CardRadius)
                    }
                },
        ) {
        SwipeToDelete(onDelete = { deleteWithUndo(note) }, swipeAway = true, undoMillis = 0L) {
            Box {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CardRadius))
                        .background(if (order != null) c.accent.copy(alpha = 0.18f) else cardColour(note))
                        .combinedClickable(
                            onClickLabel = if (selected != null) "pick" else "edit",
                            onLongClickLabel = "more",
                            // Where cards can be dragged, the hold below opens the menu once you let go without moving.
                            onLongClick = if (canDrag) null else ({ if (selected == null) menuFor = note.id }),
                        ) {
                            when {
                                selected == null -> open = note.id
                                order != null -> picking = selected - note.id
                                else -> picking = selected + note.id
                            }
                        }
                        .then(
                            if (!canDrag) {
                                Modifier
                            } else {
                                Modifier.pointerInput(note.id, view) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        val before = latest.value.map { it.id }
                                        dragOrder = before
                                        dragging = note.id
                                        dragBy = androidx.compose.ui.geometry.Offset.Zero
                                        var moved = 0f
                                        while (true) {
                                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            // Every move and the lift are this drag's, so the tap underneath never opens the note.
                                            change.consume()
                                            if (!change.pressed) break
                                            val delta = change.positionChange()
                                            moved += delta.getDistance()
                                            dragBy += delta
                                            // The card under the dragged one's middle, in the same group, swaps places with it.
                                            val items = grid.layoutInfo.visibleItemsInfo
                                            val me = items.firstOrNull { it.key == note.id } ?: continue
                                            val middle = androidx.compose.ui.geometry.Offset(
                                                me.offset.x + me.size.width / 2f + (if (twoColumns) dragBy.x else 0f),
                                                me.offset.y + me.size.height / 2f + dragBy.y,
                                            )
                                            val over = items.firstOrNull { o ->
                                                if (o.key == note.id) return@firstOrNull false
                                                val sameCol = o.offset.x == me.offset.x
                                                if (sameCol) {
                                                    val overCenterY = o.offset.y + o.size.height / 2f
                                                    if (o.offset.y > me.offset.y) {
                                                        middle.y > overCenterY && middle.y <= o.offset.y + o.size.height
                                                    } else {
                                                        middle.y < overCenterY && middle.y >= o.offset.y
                                                    }
                                                } else {
                                                    middle.x >= o.offset.x && middle.x <= o.offset.x + o.size.width &&
                                                        middle.y >= o.offset.y && middle.y <= o.offset.y + o.size.height
                                                }
                                            } ?: continue
                                            val target = latest.value.firstOrNull { it.id == over.key } ?: continue
                                            if (NoteShelf.rank(target) != NoteShelf.rank(note)) continue
                                            val now = dragOrder ?: before
                                            dragOrder = now.toMutableList().apply {
                                                remove(note.id)
                                                add(now.indexOf(target.id), note.id)
                                            }
                                            // Adjust by the actual layout shift so cards of different heights never oscillate.
                                            val shiftX = (me.offset.x - over.offset.x).toFloat()
                                            val shiftY = if (me.offset.x == over.offset.x) {
                                                if (over.offset.y > me.offset.y) -(over.size.height + verticalGapPx)
                                                else (me.offset.y - over.offset.y).toFloat()
                                            } else {
                                                (me.offset.y - over.offset.y).toFloat()
                                            }
                                            dragBy += androidx.compose.ui.geometry.Offset(shiftX, shiftY)
                                        }
                                        val after = dragOrder
                                        dragging = null
                                        when {
                                            moved < viewConfiguration.touchSlop -> {
                                                dragOrder = null
                                                menuFor = note.id
                                            }
                                            after != null && after != before -> {
                                                if (sort != app.bedtime.data.NotesSort.CUSTOM) onSort(app.bedtime.data.NotesSort.CUSTOM)
                                                shelf.reorder(after)
                                            }
                                            else -> dragOrder = null
                                        }
                                    }
                                }
                            },
                        )
                        .padding(if (titles) 12.dp else 16.dp),
                ) {
                    val reminder = note.remindAt?.takeIf { it > System.currentTimeMillis() }
                    if (titles) {
                        // Titles alone: one line each, its order when picking and its pin, then the title.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            order?.let { Text("${it + 1}", style = MaterialTheme.typography.labelLarge, color = c.accentText) }
                            if (note.pinned) Text("pinned", style = MaterialTheme.typography.labelSmall, color = c.accentText)
                            VerbatimText(
                                androidx.compose.ui.text.AnnotatedString(app.bedtime.data.NoteWidget.title(note.text).ifBlank { "a note" }),
                                style = MaterialTheme.typography.bodyLarge,
                                color = c.textNormal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(whenWritten(LocalContext.current, note.editedAt), style = MaterialTheme.typography.labelSmall, color = c.textFaint)
                        }
                    } else {
                    if (note.pinned || note.labels.isNotEmpty() || order != null || reminder != null) {
                        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            order?.let { Text("${it + 1}", style = MaterialTheme.typography.labelLarge, color = c.accentText) }
                            if (note.pinned) Text("pinned", style = MaterialTheme.typography.labelSmall, color = c.accentText)
                            reminder?.let { Text("⏰ " + reminderWords(context, it), style = MaterialTheme.typography.labelSmall, color = c.accentText) }
                            note.labels.forEach { Text("#$it", style = MaterialTheme.typography.labelSmall, color = c.textMuted) }
                        }
                    }
                    VerbatimText(
                        // Searching, the words found are marked, and the note shows from where they are.
                        highlighted(Markdown.render(fromMatch(note.text, query), c.textFaint), query, c.accent.copy(alpha = 0.35f)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textNormal,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        whenWritten(LocalContext.current, note.editedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textFaint,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    }
                }
                DropdownMenu(expanded = menuFor == note.id, onDismissRequest = { menuFor = null }, containerColor = c.bgSecondary) {
                    val item = @Composable { label: String, action: () -> Unit ->
                        DropdownMenuItem(text = { Text(label, color = c.textNormal) }, onClick = {
                            menuFor = null
                            action()
                        })
                    }
                    if (note.id != Notes.TODO_ID) item(if (note.pinned) "Unpin" else "Pin near the top") { shelf.pin(note.id, !note.pinned) }
                    item("Labels…") { labelling = note }
                    item(if (note.color != null) "Colour…" else "A colour…") { colouring = note }
                    item(if (note.remindAt != null) "Reminder…" else "Remind me…") { reminding = note }
                    if (note.id != Notes.TODO_ID && notes.size > 1) item("Move into…") { moving = note }
                    if (notes.size > 1) item("Pick to merge") { picking = listOf(note.id) }
                    item("Share…") {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, note.text)
                        runCatching { context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    item("Copy") {
                        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("note", note.text))
                        android.widget.Toast.makeText(context, "note copied", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    if (note.id == Notes.TODO_ID && Todo.split(note.text).second.isNotEmpty()) item("Clear done") {
                        onSave(note.id, Todo.withoutDone(note.text))
                        scope.launch {
                            if (snackbar.showSnackbar("done ones cleared", "undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onSave(note.id, note.text)
                        }
                    }
                    item("Delete") { deleteWithUndo(note) }
                }
            }
        }
        }
    }
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            if (selected != null) {
                ObsidianTopBar(if (selected.size == 1) "1 picked" else "${selected.size} picked", onBack = { picking = null }, subtitle = "Tap notes in the order to merge them") {
                    TextButton(onClick = {
                        shelf.merge(selected)
                        picking = null
                    }, enabled = selected.size >= 2) { Text("Merge", color = if (selected.size >= 2) c.accentText else c.textFaint) }
                }
            } else {
                ObsidianTopBar("Notes", onBack = onBack, subtitle = "Written in Markdown, kept on this phone") {
                    IconButton(onClick = { searching = if (searching == null) "" else null }) { Icon(LineIcons.Search, contentDescription = "search your notes", tint = c.textMuted) }
                    // In what order: your own, or newest first by edit or by creation.
                    Box {
                        var sorting by remember { mutableStateOf(false) }
                        IconButton(onClick = { sorting = true }) { Icon(LineIcons.Sort, contentDescription = "sort notes", tint = c.textMuted) }
                        DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }, containerColor = c.bgSecondary) {
                            listOf(
                                app.bedtime.data.NotesSort.CUSTOM to "Your order",
                                app.bedtime.data.NotesSort.EDITED to "Last edited",
                                app.bedtime.data.NotesSort.CREATED to "Created",
                            ).forEach { (by, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = if (by == sort) c.accentText else c.textNormal) },
                                    onClick = {
                                        sorting = false
                                        onSort(by)
                                    },
                                )
                            }
                        }
                    }
                    // How they're shown: a list, cards in two columns, or titles alone.
                    Box {
                        var viewing by remember { mutableStateOf(false) }
                        IconButton(onClick = { viewing = true }) { Icon(app.bedtime.ui.components.BedtimeIcons.Grid, contentDescription = "how notes are shown", tint = c.textMuted) }
                        DropdownMenu(expanded = viewing, onDismissRequest = { viewing = false }, containerColor = c.bgSecondary) {
                            listOf(app.bedtime.data.NotesView.LIST to "A list", app.bedtime.data.NotesView.CARDS to "Cards in two columns", app.bedtime.data.NotesView.TITLES to "Titles only").forEach { (v, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = if (v == view) c.accentText else c.textNormal) },
                                    onClick = {
                                        viewing = false
                                        onView(v)
                                    },
                                )
                            }
                        }
                    }
                    if (onSettings != null) IconButton(onClick = onSettings) { Icon(LineIcons.Settings, contentDescription = "notes settings", tint = c.textMuted) }
                }
            }
        },
        floatingActionButton = { if (selected == null) AddCircleButton("new note", onClick = { open = java.util.UUID.randomUUID().toString() }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (notes.isEmpty() && onJournal == null) {
            Text(
                "No notes yet. Tap + to write one, or double tap the home or lock screen for a quick note.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
                modifier = Modifier.padding(padding).padding(horizontal = PageGutter, vertical = 8.dp),
            )
            return@Scaffold
        }
        // One lane for the list and titles, two for cards; everything but the notes spans the width.
        val wide = androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.FullLine
        androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid(
            state = grid,
            columns = androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells.Fixed(if (view == app.bedtime.data.NotesView.CARDS) 2 else 1),
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = PageGutter),
            verticalItemSpacing = if (titles) 6.dp else 10.dp,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            searching?.let { typed ->
                item(key = "search", span = wide) {
                    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    app.bedtime.ui.components.ObsidianTextField(
                        value = typed,
                        onValueChange = { searching = it },
                        placeholder = "Words in any note",
                        modifier = Modifier.focusRequester(focus),
                    )
                }
            }
            // The microjournal near the top: under your "why" answers when they're pinned, otherwise first.
            val journalRow = onJournal?.takeIf { selected == null && filter == null && query.isEmpty() }
            val whyOnTop = notes.any { it.id == app.bedtime.data.Why.NOTE_ID && it.pinned }
            if (journalRow != null && !whyOnTop) item(key = "journal", span = wide) { JournalRow(journalRow) }
            // Your labels and #tags, to see only one's notes.
            if (allLabels.isNotEmpty()) {
                item(key = "labels", span = wide) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (listOf<String?>(null) + allLabels).forEach { label -> LabelChip(label ?: "All", on = label == filter) { filter = label } }
                    }
                }
            }
            if (query.isNotEmpty() && shown.isEmpty()) {
                item(key = "none", span = wide) { Text("No note has “$query”.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted) }
            }
            items(listed, key = { it.id }, span = { note -> if (note.id == app.bedtime.data.Why.NOTE_ID && whyOnTop && journalRow != null) wide else androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.SingleLane }) { note ->
                if (note.id == app.bedtime.data.Why.NOTE_ID && whyOnTop && journalRow != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        noteCard(note)
                        JournalRow(journalRow)
                    }
                } else {
                    noteCard(note)
                }
            }
            // Deleted notes, a month each.
            if (trash.isNotEmpty() && selected == null && query.isEmpty() && filter == null) {
                item(key = "trash", span = wide) {
                    Text(
                        "Trash · ${trash.size} ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textMuted,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { trashOpen = true }.padding(vertical = 12.dp),
                    )
                }
            }
            item(key = "foot", span = wide) { Spacer(Modifier.height(80.dp)) }
        }
    }
}

/** A note's colour: one of a few soft ones, or none, as it starts. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColourDialog(current: Long?, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    val c = Obsidian.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text("A colour") },
        text = {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (listOf<Long?>(null) + NoteShelf.COLOURS).forEach { colour ->
                    val on = colour == current
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colour?.let { Color(it).copy(alpha = 0.55f).compositeOver(c.bgSecondary) } ?: c.bgPrimary)
                            .border(if (on) 2.dp else 1.dp, if (on) c.textNormal else c.border, androidx.compose.foundation.shape.CircleShape)
                            .clickable(onClickLabel = if (colour == null) "no colour" else "this colour") { onPick(colour) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (colour == null) Text("–", color = c.textMuted)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = c.textMuted) } },
    )
}

/** Notes deleted in the last month: each put back where it was, or gone for good; or all of them, emptied. */
@Composable
private fun TrashList(trash: List<TrashedNote>, onBack: () -> Unit, onPutBack: (TrashedNote) -> Unit, onForget: (String?) -> Unit) {
    val c = Obsidian.colors
    var emptying by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    if (emptying) {
        AlertDialog(
            onDismissRequest = { emptying = false },
            containerColor = c.bgSecondary,
            title = { Text("Empty the trash?") },
            text = { Text(if (trash.size == 1) "The note in it goes for good." else "The ${trash.size} notes in it go for good.", color = c.textMuted) },
            confirmButton = {
                TextButton(onClick = {
                    emptying = false
                    onForget(null)
                }) { Text("Empty", color = c.accentText) }
            },
            dismissButton = { TextButton(onClick = { emptying = false }) { Text("Cancel", color = c.textMuted) } },
        )
    }
    val now = System.currentTimeMillis()
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            ObsidianTopBar("Trash", onBack = onBack, subtitle = "Deleted notes stay a month, then go") {
                if (trash.isNotEmpty()) TextButton(onClick = { emptying = true }) { Text("Empty", color = c.accentText) }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = PageGutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (trash.isEmpty()) item { Text("Nothing in the trash.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted) }
            items(trash, key = { it.note.id }) { item ->
                // A swipe aside deletes it for good, as one in your notes puts it here.
                SwipeToDelete(onDelete = { onForget(item.note.id) }) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(CardRadius)).background(c.bgSecondary).padding(16.dp)) {
                        VerbatimText(Markdown.render(item.note.text, c.textFaint), style = MaterialTheme.typography.bodyMedium, color = c.textMuted, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val left = NoteShelf.daysLeft(item, now)
                            Text(if (left == 1L) "goes tomorrow · swipe to delete now" else "goes in $left days · swipe to delete now", style = MaterialTheme.typography.labelSmall, color = c.textFaint, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onPutBack(item) }) { Text("Put back", color = c.accentText) }
                        }
                    }
                }
            }
        }
    }
}

/** "today 18:00", "tomorrow 09:00", "fri 6 nov 09:00": when a reminder is. */
private fun reminderWords(context: android.content.Context, at: Long): String {
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = java.time.LocalDate.now()
    val day = when (date) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(date)
    }
    return "$day ${formatTime(context, at)}".lowercase()
}

/** [text] from a line or so before the first line with [query], so what was found shows in the card. */
private fun fromMatch(text: String, query: String): String {
    if (query.isEmpty()) return text
    val lines = text.lines()
    val at = lines.indexOfFirst { it.contains(query, ignoreCase = true) }
    return if (at < 6) text else lines.drop(at - 1).joinToString("\n")
}

/** [text] with every [query] in it marked in [colour]. */
private fun highlighted(text: androidx.compose.ui.text.AnnotatedString, query: String, colour: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.AnnotatedString {
    if (query.isEmpty()) return text
    return androidx.compose.ui.text.AnnotatedString.Builder(text).apply {
        var from = text.text.indexOf(query, ignoreCase = true)
        while (from >= 0) {
            addStyle(androidx.compose.ui.text.SpanStyle(background = colour), from, from + query.length)
            from = text.text.indexOf(query, from + query.length, ignoreCase = true)
        }
    }.toAnnotatedString()
}

/**
 * The to-do's done ones, under what's still to do: folded by when they were done (this week open, the
 * rest a tap away), each unticked with a tap on its box, and all cleared at once.
 */
@Composable
private fun DoneTodos(done: List<DoneTodo>, today: java.time.LocalDate, onUntick: (DoneTodo) -> Unit, onClear: () -> Unit) {
    if (done.isEmpty()) return
    val c = Obsidian.colors
    var clearing by remember { mutableStateOf(false) }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            containerColor = c.bgSecondary,
            title = { Text(if (done.size == 1) "Clear the one done?" else "Clear the ${done.size} done?") },
            confirmButton = {
                TextButton(onClick = {
                    clearing = false
                    onClear()
                }) { Text("Clear", color = c.accentText) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel", color = c.textMuted) } },
        )
    }
    val groups = Todo.groups(done, today)
    var openGroups by remember { mutableStateOf(setOfNotNull(groups.firstOrNull()?.first?.takeIf { it == "This week" })) }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Done · ${done.size}", style = MaterialTheme.typography.labelLarge, color = c.accentText, modifier = Modifier.weight(1f))
            Text("clear", style = MaterialTheme.typography.labelLarge, color = c.textMuted, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { clearing = true }.padding(horizontal = 8.dp, vertical = 6.dp))
        }
        groups.forEach { (name, items) ->
            val isOpen = name in openGroups
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { openGroups = if (isOpen) openGroups - name else openGroups + name }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("$name · ${items.size}", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.weight(1f))
                Icon(if (isOpen) LineIcons.KeyboardArrowUp else LineIcons.KeyboardArrowDown, contentDescription = null, tint = c.textFaint)
            }
            if (isOpen) {
                items.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "not done after all") { onUntick(item) },
                            contentAlignment = Alignment.Center,
                        ) { Icon(LineIcons.Check, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp)) }
                        VerbatimText(
                            androidx.compose.ui.text.AnnotatedString(item.text),
                            style = MaterialTheme.typography.bodyMedium.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough),
                            color = c.textFaint,
                            modifier = Modifier.weight(1f),
                        )
                        item.date?.let { Text(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(it), style = MaterialTheme.typography.labelSmall, color = c.textFaint) }
                    }
                }
            }
        }
    }
}

/**
 * When to be reminded of a note: an hour from now, three, this evening, tomorrow or next week
 * morning, or a day and time of your own; and, when one is set, taking it away.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RemindDialog(current: Long?, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    val c = Obsidian.colors
    val context = LocalContext.current
    var choosingDay by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val chosenDay = day
    when {
        chosenDay != null -> {
            val time = androidx.compose.material3.rememberTimePickerState(9, 0, android.text.format.DateFormat.is24HourFormat(context))
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.bgSecondary,
                title = { Text("At what time?") },
                text = { androidx.compose.material3.TimePicker(time) },
                confirmButton = {
                    TextButton(onClick = {
                        onPick(chosenDay.atTime(time.hour, time.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }) { Text("Remind me", color = c.accentText) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
            )
        }
        choosingDay -> {
            val utc = java.time.ZoneOffset.UTC
            val today = java.time.LocalDate.now()
            val state = androidx.compose.material3.rememberDatePickerState(
                initialSelectedDateMillis = today.plusDays(1).atStartOfDay(utc).toInstant().toEpochMilli(),
                selectableDates = object : androidx.compose.material3.SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = !Instant.ofEpochMilli(utcTimeMillis).atZone(utc).toLocalDate().isBefore(today)
                },
            )
            androidx.compose.material3.DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(onClick = { state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(utc).toLocalDate() } }) { Text("Next", color = c.accentText) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
            ) { androidx.compose.material3.DatePicker(state) }
        }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = c.bgSecondary,
            title = { Text("Remind me") },
            text = {
                Column {
                    current?.takeIf { it > System.currentTimeMillis() }?.let {
                        Text("Set for " + reminderWords(context, it), style = MaterialTheme.typography.bodyMedium, color = c.accentText, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    NoteShelf.reminderChoices(java.time.LocalDateTime.now()).forEach { (label, at) ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(at) }.padding(vertical = 12.dp)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, color = c.textNormal, modifier = Modifier.weight(1f))
                            Text(reminderWords(context, at), style = MaterialTheme.typography.bodySmall, color = c.textFaint)
                        }
                    }
                    Text("A day and time…", style = MaterialTheme.typography.bodyLarge, color = c.accentText, modifier = Modifier.fillMaxWidth().clickable { choosingDay = true }.padding(vertical = 12.dp))
                    if (current != null) {
                        Text("No reminder", style = MaterialTheme.typography.bodyLarge, color = c.textMuted, modifier = Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
        )
    }
}

/** The microjournal's row in your notes. */
@Composable
private fun JournalRow(onClick: () -> Unit) {
    val c = Obsidian.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(CardRadius)).background(c.bgSecondary).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Microjournal", style = MaterialTheme.typography.titleSmall, color = c.textNormal)
            Text("A few lines a day, with prompts if you want them", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        app.bedtime.ui.components.Chevron()
    }
}

/** A label to filter by, or "all"; the one in use filled. */
@Composable
private fun LabelChip(label: String, on: Boolean, onClick: () -> Unit) {
    val c = Obsidian.colors
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = if (on) c.bgPrimary else c.textMuted,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) c.accent else androidx.compose.ui.graphics.Color.Transparent)
            .border(1.dp, if (on) c.accent else c.border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Another note to move [note] into, by its title; it goes to the end of that one. */
@Composable
private fun MoveIntoDialog(note: Note, notes: List<Note>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = Obsidian.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text("Move into") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(NoteShelf.ordered(notes).filter { it.id != note.id }, key = { it.id }) { other ->
                    VerbatimText(
                        androidx.compose.ui.text.AnnotatedString(NoteWidget.title(other.text).ifBlank { "A note" }),
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.textNormal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(other.id) }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
    )
}

/** A note's labels: those in use to switch on or off, and a new one. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LabelsDialog(current: List<String>, all: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val c = Obsidian.colors
    var chosen by remember { mutableStateOf(current) }
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text("Labels") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val shown = (all + chosen).distinctBy { it.lowercase() }
                if (shown.isNotEmpty()) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.forEach { label ->
                            val on = chosen.any { it.equals(label, ignoreCase = true) }
                            LabelChip(label, on) { chosen = if (on) chosen.filterNot { it.equals(label, ignoreCase = true) } else chosen + label }
                        }
                    }
                }
                app.bedtime.ui.components.ObsidianTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    placeholder = "A new label, like books",
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                        if (typed.isNotBlank()) chosen = chosen + typed.trim()
                        typed = ""
                    }),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(if (typed.isNotBlank()) chosen + typed.trim() else chosen) }) { Text("Save", color = c.accentText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
    )
}

/**
 * One note, styled as Markdown as you type, with a few marks a tap away; saved when you go back. A
 * [title] of its own, more buttons at the top ([actions]), and a [panel] above the text, which can
 * put words in where the cursor is, serve the microjournal; a change to [saveWith] saves too.
 */
@Composable
internal fun NoteEditor(
    initial: String,
    isNew: Boolean,
    onSave: (String) -> Unit,
    onDone: (String) -> Unit,
    onDelete: (() -> Unit)?,
    title: String? = null,
    actions: @Composable () -> Unit = {},
    /** Above the text: it reads the text with its cursor, and changes it there. */
    panel: (@Composable (value: TextFieldValue, edit: ((TextFieldValue) -> TextFieldValue) -> Unit) -> Unit)? = null,
    saveWith: Any? = null,
    /** Typing read first by the note's own rules (the microjournal's timed lines); null leaves it to the lists'. */
    onType: ((old: TextFieldValue, new: TextFieldValue) -> TextFieldValue?)? = null,
    /** The keyboard up as it opens, ready to write. */
    focus: Boolean = false,
    /** Changes made to the note from elsewhere while it's open (a voice note's line, then its words), taken in here. */
    outside: kotlinx.coroutines.flow.Flow<(String) -> String>? = null,
    /** A box ticked or unticked at a line: the text it leaves, when the note does more than tick it (the to-do's). */
    onTick: ((text: String, line: Int) -> String)? = null,
    /** Under the text, scrolling with it: the to-do's done ones; it can set the text, and read it. */
    below: (@Composable (set: (String) -> Unit, current: () -> String) -> Unit)? = null,
) {
    val c = Obsidian.colors
    val context = LocalContext.current
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val hasDictionaries by androidx.compose.runtime.produceState(false) {
        this.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.bedtime.data.StarDicts.names(context).isNotEmpty() }
    }
    var lookupWord by remember { mutableStateOf<String?>(null) }
    val cursorWord = remember(value.text, value.selection, hasDictionaries) {
        if (!hasDictionaries) null else Notes.wordUnderCursor(value.text, value.selection.min, value.selection.max)
    }
    lookupWord?.let { w ->
        app.bedtime.ui.minimal.WordLookupDialog(
            word = w,
            style = app.bedtime.data.HomeStyle(background = c.bgSecondary.toArgb().toLong() and 0xFFFFFFFFL, accent = c.accent.toArgb().toLong() and 0xFFFFFFFFL, textColor = c.textNormal.toArgb().toLong() and 0xFFFFFFFFL),
            onDismiss = { lookupWord = null },
        )
    }
    // Undo and redo, as Obsidian has them: what was written before, a pause in typing (or a mark) at a time.
    var undo by remember { mutableStateOf(emptyList<TextFieldValue>()) }
    var redo by remember { mutableStateOf(emptyList<TextFieldValue>()) }
    var lastStep by remember { mutableStateOf(0L) }
    val edit: (TextFieldValue, Boolean) -> Unit = { changed, step ->
        // Numbered lists count on by themselves, whatever was added or taken out in between.
        val new = Markdown.renumbered(changed)
        if (new.text != value.text) {
            val now = System.currentTimeMillis()
            if (step || undo.isEmpty() || now - lastStep > UNDO_PAUSE_MS) undo = (undo + value).takeLast(UNDO_STEPS)
            lastStep = now
            redo = emptyList()
        }
        value = new
    }
    // Once closed by its own back or delete, it's dealt with; otherwise (another tab, home, the screen
    // off, anything that takes the page away) what's written is saved there and then, not 0.6 s later.
    var finished by remember { mutableStateOf(false) }
    val latest by androidx.compose.runtime.rememberUpdatedState(value.text)
    val saveNow by androidx.compose.runtime.rememberUpdatedState(onSave)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (!finished) saveNow(latest) } }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { if (!finished) saveNow(latest) }
    BackHandler {
        finished = true
        onDone(value.text)
    }
    if (outside != null) LaunchedEffect(outside) {
        outside.collect { change ->
            val text = change(value.text)
            if (text != value.text) {
                // Writing at the end, the cursor stays at the end; elsewhere, where it was.
                val atEnd = value.selection.start >= value.text.trimEnd().length
                value = TextFieldValue(text, TextRange(if (atEnd) text.length else value.selection.start.coerceAtMost(text.length)))
            }
        }
    }
    val focusText = remember { androidx.compose.ui.focus.FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { focusText.requestFocus() } }
    // Saved a moment after you pause typing.
    LaunchedEffect(value.text, saveWith) {
        delay(600)
        onSave(value.text)
    }
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            ObsidianTopBar(title ?: if (isNew) "New note" else "Note", onBack = {
                finished = true
                onDone(value.text)
            }) {
                actions()
                if (onDelete != null) {
                    IconButton(onClick = {
                        finished = true
                        onDelete()
                    }) { Icon(LineIcons.Delete, contentDescription = "delete", tint = c.textMuted) }
                }
            }
        },
    ) { padding ->
        // What the bars around the page already took is taken off the keyboard's height, so the key bar
        // sits right on the keyboard rather than a tab bar's height above it.
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            panel?.invoke(value) { change -> edit(change(value), true) }
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            // The note grows inside a scrolling page, so its boxes can be drawn where its lines are.
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
            BasicTextField(
                value = value,
                onValueChange = { new ->
                    val ticked = Markdown.tickOnTap(value, new)
                    when {
                        ticked != null && onTick != null -> {
                            val line = value.text.substring(0, new.selection.start).count { it == '\n' }
                            val text = onTick(value.text, line)
                            // The cursor stays at the end of the line where the item was, so the page doesn't jump.
                            val end = text.lines().take(line + 1).sumOf { it.length + 1 } - 1
                            value = TextFieldValue(text, TextRange(end.coerceIn(0, text.length)))
                            // Moved elsewhere with what it does, a tick isn't undone here: untick it instead.
                            undo = emptyList()
                            redo = emptyList()
                        }
                        ticked != null -> edit(ticked, true)
                        else -> edit(onType?.invoke(value, new) ?: Markdown.continueList(value, new), false)
                    }
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textNormal),
                cursorBrush = SolidColor(c.accent),
                visualTransformation = remember(c.textFaint, c.accent) { MarkdownTransformation(c.textFaint, c.accent) },
                onTextLayout = { layout = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = if (below != null) 160.dp else 400.dp).todoBoxes(value.text, { layout }, c.textNormal.copy(alpha = 0.18f), c.accent)
                    .then(if (focus) Modifier.focusRequester(focusText) else Modifier),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.TopStart) {
                        if (value.text.isEmpty()) VerbatimText("# A title\n\n- a list\n- [ ] a to-do", style = MaterialTheme.typography.bodyLarge, color = c.textFaint)
                        field()
                    }
                },
            )
            below?.invoke({ text ->
                value = TextFieldValue(text, TextRange(text.length))
                undo = emptyList()
                redo = emptyList()
            }, { value.text })
            Spacer(Modifier.height(24.dp))
            }
            if (cursorWord != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(c.bgPrimaryAlt)
                        .padding(horizontal = PageGutter, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "look up “$cursorWord” ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.accentText,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { lookupWord = cursorWord }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            MarkdownBar(
                canUndo = undo.isNotEmpty(),
                canRedo = redo.isNotEmpty(),
                onUndo = {
                    redo = redo + value
                    value = undo.last()
                    undo = undo.dropLast(1)
                },
                onRedo = {
                    undo = undo + value
                    value = redo.last()
                    redo = redo.dropLast(1)
                },
            ) { change -> edit(change(value), true) }
        }
    }
}

/** How long a pause in typing makes a new step to undo, and how many steps are kept. */
private const val UNDO_PAUSE_MS = 1_000L
private const val UNDO_STEPS = 100

/** The marks Obsidian keeps above its keyboard: undo and redo, brackets, bold, italic, headings, a list, a to-do, and indenting. */
@Composable
private fun MarkdownBar(canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit, onEdit: ((TextFieldValue) -> TextFieldValue) -> Unit) {
    val c = Obsidian.colors
    // The keys in small groups that belong together, each group on its own soft pill.
    Row(
        Modifier.fillMaxWidth().background(c.bgPrimaryAlt).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KeyGroup {
            BarKey("↶", "undo", icon = LineIcons.Undo, enabled = canUndo, onClick = onUndo)
            BarKey("↷", "redo", icon = LineIcons.Redo, enabled = canRedo, onClick = onRedo)
        }
        KeyGroup {
            BarKey("•", "list", icon = LineIcons.List) { onEdit { Markdown.toggleLine(it, "- ") } }
            BarKey("☐", "to-do", icon = LineIcons.Todo) { onEdit { Markdown.toggleLine(it, "- [ ] ") } }
        }
        KeyGroup {
            BarKey("→", "indent", icon = LineIcons.Indent) { onEdit { Markdown.indent(it, inward = true) } }
            BarKey("←", "outdent", icon = LineIcons.Outdent) { onEdit { Markdown.indent(it, inward = false) } }
        }
        KeyGroup {
            BarKey("H", "heading: tap again for a smaller one") { onEdit { Markdown.cycleHeading(it) } }
            BarKey("B", "bold", bold = true) { onEdit { Markdown.wrap(it, "**") } }
            BarKey("I", "italic", italic = true) { onEdit { Markdown.wrap(it, "*") } }
        }
        KeyGroup {
            BarKey("↑", "move the line up", icon = LineIcons.KeyboardArrowUp) { onEdit { Markdown.moveLine(it, up = true) } }
            BarKey("↓", "move the line down", icon = LineIcons.KeyboardArrowDown) { onEdit { Markdown.moveLine(it, up = false) } }
        }
        KeyGroup {
            BarKey("[", "bracket") { onEdit { Markdown.insert(it, "[") } }
            BarKey("]", "closing bracket") { onEdit { Markdown.insert(it, "]") } }
        }
    }
}

@Composable
private fun KeyGroup(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Obsidian.colors.bgSecondary).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
private fun BarKey(
    label: String,
    description: String,
    bold: Boolean = false,
    italic: Boolean = false,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = Obsidian.colors
    val tint = if (enabled) c.textNormal else c.textFaint.copy(alpha = 0.5f)
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp))
        } else {
            VerbatimText(
                label,
                color = tint,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
                ),
            )
        }
    }
}

/**
 * Saved words note in reading mode: each saved word is a tappable card that opens its full formatted
 * dictionary definition (or its saved full definition if no dictionary has it); Edit switches to Markdown.
 */
@Composable
private fun WordsNoteReader(
    words: List<Notes.SavedWord>,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onRemind: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val c = Obsidian.colors
    var lookingUp by remember { mutableStateOf<Notes.SavedWord?>(null) }
    BackHandler(onBack = onBack)
    lookingUp?.let { item ->
        app.bedtime.ui.minimal.WordLookupDialog(
            word = item.word,
            fallbackMeaning = item.body,
            style = app.bedtime.data.HomeStyle(
                background = c.bgSecondary.toArgb().toLong() and 0xFFFFFFFFL,
                accent = c.accent.toArgb().toLong() and 0xFFFFFFFFL,
                textColor = c.textNormal.toArgb().toLong() and 0xFFFFFFFFL,
            ),
            onDismiss = { lookingUp = null },
        )
    }
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            ObsidianTopBar("Words", onBack = onBack) {
                IconButton(onClick = onEdit) { Icon(LineIcons.Edit, contentDescription = "edit markdown", tint = c.accentText) }
                if (onRemind != null) {
                    IconButton(onClick = onRemind) { Icon(LineIcons.Notifications, contentDescription = "remind me", tint = c.textMuted) }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) { Icon(LineIcons.Delete, contentDescription = "delete", tint = c.textMuted) }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "hint") {
                Text(
                    "Tap any word for its full definition.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textFaint,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            items(words.size, key = { "${it}-${words[it].word}" }) { i ->
                val item = words[i]
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CardRadius))
                        .background(c.bgSecondary)
                        .clickable(onClickLabel = "open full definition of ${item.word}") { lookingUp = item }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        VerbatimText(
                            item.word,
                            style = MaterialTheme.typography.titleSmall,
                            color = c.textNormal,
                            modifier = Modifier.weight(1f),
                        )
                        app.bedtime.ui.components.Chevron()
                    }
                    if (item.body.isNotEmpty()) {
                        VerbatimText(
                            androidx.compose.ui.text.AnnotatedString(item.body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textMuted,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** "25 oct 2026, 22:41": when a note was last written. */
private fun whenWritten(context: android.content.Context, at: Long): String =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) +
        ", " + formatTime(context, at)
