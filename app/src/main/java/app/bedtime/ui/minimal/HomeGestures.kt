package app.bedtime.ui.minimal

import app.bedtime.ui.components.LineIcons
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.produceState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import app.bedtime.data.FolderIndex
import app.bedtime.data.Notes
import app.bedtime.ui.components.AppIcon
import app.bedtime.ui.components.BedtimeIcons
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.bedtime.data.HomeGesture
import app.bedtime.data.HomeStyle
import app.bedtime.data.NoteTarget
import app.bedtime.ui.components.Text
import app.bedtime.ui.homestyle.palette
import kotlin.math.abs

/** What a drag on the home screen meant: all apps (up), one of the gestures, or nothing at all. */
sealed interface HomeDrag {
    data object None : HomeDrag
    data object AllApps : HomeDrag
    data class Gesture(val gesture: HomeGesture) : HomeDrag
}

/** Reads a drag that travelled ([dx], [dy]): the longer way wins, and anything shorter than [minDistance] is nothing. */
fun readHomeDrag(dx: Float, dy: Float, minDistance: Float): HomeDrag = when {
    abs(dx) < minDistance && abs(dy) < minDistance -> HomeDrag.None
    abs(dy) >= abs(dx) -> if (dy < 0) HomeDrag.AllApps else HomeDrag.Gesture(HomeGesture.SWIPE_DOWN)
    dx < 0 -> HomeDrag.Gesture(HomeGesture.SWIPE_LEFT)
    else -> HomeDrag.Gesture(HomeGesture.SWIPE_RIGHT)
}

/**
 * A note written straight from the home screen or the lock screen: the words, then where they go, as
 * from the search: the app's own notes, or one of your files. With [lookUp], a single word also
 * brings your dictionaries' entries above where it goes; a second word takes them away and it's a
 * note again. What the words say to do ([offers]: a timer, an event, a block, a sum) sits first.
 */
@Composable
internal fun QuickNoteDialog(
    style: HomeStyle,
    targets: List<NoteTarget>,
    onSave: (String, NoteTarget?) -> Unit,
    onDismiss: () -> Unit,
    vault: String? = null,
    lookUp: LookUpWith? = null,
    offers: (String) -> List<DrawerResult> = { emptyList() },
    onOffer: (DrawerResult) -> Unit = {},
    initial: String = "",
    whole: Boolean = false,
    /** The microjournal as one more place for it, when the microjournal is on. */
    journal: JournalWith? = null,
    /** A voice note instead, once they're set up. */
    onRecord: (() -> Unit)? = null,
) {
    var words by remember { mutableStateOf(initial) }
    // A swipe puts it away only while there's no more than a word in it, so a note isn't lost to one.
    TopPanel(onDismiss, swipeAway = { lookUpWord(words) != null || words.isBlank() }) {
        QuickNoteContent(
            style, targets,
            onSave = { text, target -> onSave(text, target); onDismiss() },
            vault = vault,
            lookUp = lookUp,
            offers = offers,
            onOffer = { onOffer(it); onDismiss() },
            onClose = onDismiss,
            whole = whole,
            initial = initial,
            onWords = { words = it },
            journal = journal?.let { j -> JournalWith(j.moods) { text, moods -> j.onSave(text, moods); onDismiss() } },
            onRecord = onRecord?.let { record -> { onDismiss(); record() } },
        )
    }
}

@Composable
internal fun QuickNoteContent(
    style: HomeStyle,
    targets: List<NoteTarget>,
    onSave: (String, NoteTarget?) -> Unit,
    initial: String = "",
    focus: Boolean = true,
    vault: String? = null,
    lookUp: LookUpWith? = null,
    offers: (String) -> List<DrawerResult> = { emptyList() },
    onOffer: (DrawerResult) -> Unit = {},
    whole: Boolean = false,
    /** Hears the words as they change: the dialog, to know whether a swipe may close it. */
    onWords: ((String) -> Unit)? = null,
    /** An × at the top, to put it away. */
    onClose: (() -> Unit)? = null,
    /** The microjournal, when it's on: a line in today's entry, with how you feel if you like. */
    journal: JournalWith? = null,
    /** A voice note instead of writing, once they're set up. */
    onRecord: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val p = style.palette()
    // The words with the cursor, so a prompt goes in where you're writing.
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val text = field.text
    /** The words looked up before this one by tapping, to go back through. */
    var back by remember { mutableStateOf(emptyList<String>()) }
    val setField: (TextFieldValue) -> Unit = {
        field = it
        onWords?.invoke(it.text)
    }
    val setText: (String) -> Unit = { setField(TextFieldValue(it, TextRange(it.length))) }
    var reading by remember { mutableStateOf<FoundNote?>(null) }
    var feeling by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val hasDictionaries by produceState(false, lookUp) {
        if (lookUp != null) value = withContext(Dispatchers.IO) { app.bedtime.data.StarDicts.names(context).isNotEmpty() }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(p.background)
            .border(1.dp, p.faint.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
            // A tap on the panel stays on it; only one beside it puts it away.
            .pointerInput(Unit) { detectTapGestures { } }
            // However long the words, where they go stays within reach.
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        reading?.let { note ->
            NoteReader(note, style) { reading = null }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("A quick note", style = MaterialTheme.typography.titleMedium, color = p.text, modifier = Modifier.weight(1f))
            if (onRecord != null) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(50)).clickable(onClickLabel = "record a voice note", onClick = onRecord), contentAlignment = Alignment.Center) {
                    Icon(BedtimeIcons.Mic, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
                }
            }
            if (onClose != null) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(50)).clickable(onClickLabel = "close", onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(LineIcons.Close, contentDescription = null, tint = p.faint, modifier = Modifier.size(20.dp))
                }
            }
        }
        BasicTextField(
            value = field,
            onValueChange = {
                setField(it)
                back = emptyList()
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text),
            cursorBrush = SolidColor(p.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
            modifier = Modifier
                .fillMaxWidth()
                // A long paste scrolls inside the box rather than pushing the choices off the screen.
                .heightIn(min = 96.dp, max = 240.dp)
                .focusRequester(focusRequester)
                .border(1.dp, p.faint.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) {
                        Text(
                            when {
                                hasDictionaries -> "What's on your mind, or a word to look up"
                                else -> "What's on your mind"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = p.faint,
                        )
                    }
                    field()
                }
            },
        )
        back.lastOrNull()?.let { previous ->
            Text(
                "‹ back to $previous",
                style = MaterialTheme.typography.labelLarge,
                color = p.accent,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                    setText(previous)
                    back = back.dropLast(1)
                }.padding(vertical = 2.dp),
            )
        }
        // What the words say to do, first: a timer, an event, a block, a sum.
        remember(text) { offers(text) }.forEach { offer -> OfferRow(offer, style) { onOffer(offer) } }
        val word = lookUpWord(text)
        if (lookUp != null && word != null) {
            WordResults(
                style, word, lookUp, vault, whole,
                onWord = { tapped ->
                    // Another word from an entry: looked up in its place, with a way back.
                    if (!tapped.equals(word, ignoreCase = true)) {
                        back = back + word
                        setText(tapped)
                    }
                },
                onRead = { reading = it },
            )
            Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(p.faint.copy(alpha = 0.25f)))
        }
        val ready = text.isNotBlank()
        // Going to the microjournal: how you feel first, if you like, or straight in.
        if (journal != null && feeling) {
            JournalMoods(journal.moods, style, onDone = { moods -> journal.onSave(text.trim(), moods) }, onBack = { feeling = false })
            return@Column
        }
        (listOf<NoteTarget?>(null) + targets).forEachIndexed { i, target ->
            if (i == 1 && journal != null) {
                TargetRow(BedtimeIcons.Book, "Add to today's microjournal", ready, style) {
                    if (journal.moods.isEmpty()) journal.onSave(text.trim(), emptyList()) else feeling = true
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = ready) { onSave(text.trim(), target) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Where it goes, at a glance: refuge's mark, Obsidian's own icon for your vault, or a file.
                Box(Modifier.size(22.dp).alpha(if (ready) 1f else 0.5f), contentAlignment = Alignment.Center) {
                    when {
                        target == null || target.uri.startsWith("refuge:") ->
                            Icon(BedtimeIcons.Refuge, contentDescription = "refuge notes", tint = p.accent, modifier = Modifier.size(22.dp))
                        vault != null && Notes.inFolder(target.uri, vault) -> AppIcon(FolderIndex.OBSIDIAN, "Obsidian", 22.dp)
                        else -> Icon(if (target.daily) LineIcons.DateRange else LineIcons.Edit, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    target?.let { if (it.daily) "Add to today's note in ${it.name}" else "Add to ${it.name}" } ?: "Save in refuge notes",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (ready) p.text else p.faint,
                )
            }
        }
        if (targets.isEmpty() && journal != null) {
            TargetRow(BedtimeIcons.Book, "Add to today's microjournal", ready, style) {
                if (journal.moods.isEmpty()) journal.onSave(text.trim(), emptyList()) else feeling = true
            }
        }
    }
}

/** The microjournal as one more place for a quick note: the moods to offer first, and saving with those picked. */
class JournalWith(val moods: List<String>, val onSave: (text: String, moods: List<String>) -> Unit)

/** The microjournal for the quick note when it's on: the line goes in today's entry, and says so. */
internal fun journalWith(context: android.content.Context, repo: app.bedtime.data.Repository, scope: kotlinx.coroutines.CoroutineScope, settings: app.bedtime.data.AppSettings): JournalWith? =
    if (!app.bedtime.data.Features.journalActive(settings)) null else JournalWith(app.bedtime.data.Why.moods(settings)) { text, moods ->
        scope.launch {
            repo.addJournalLine(text, moods)
            android.widget.Toast.makeText(context, "added to today's microjournal", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

/** One more place a note can go, in the same look as the others. */
@Composable
private fun TargetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, ready: Boolean, style: HomeStyle, onClick: () -> Unit) {
    val p = style.palette()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(enabled = ready, onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp).alpha(if (ready) 1f else 0.5f), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = if (ready) p.text else p.faint)
    }
}

/** Something shared straight to the microjournal: what it is, then how you feel, or skip. */
@Composable
internal fun JournalShareDialog(text: String, style: HomeStyle, journal: JournalWith, onDismiss: () -> Unit) {
    if (text.isBlank()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val p = style.palette()
    if (journal.moods.isEmpty()) {
        LaunchedEffect(Unit) {
            journal.onSave(text, emptyList())
            onDismiss()
        }
        return
    }
    TopPanel(onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(p.background)
                .border(1.dp, p.faint.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("To today's microjournal", style = MaterialTheme.typography.titleMedium, color = p.text)
            app.bedtime.ui.components.VerbatimText(text.take(300), style = MaterialTheme.typography.bodyMedium, color = p.faint)
            JournalMoods(journal.moods, style, onDone = { moods ->
                journal.onSave(text, moods)
                onDismiss()
            }, onBack = onDismiss)
        }
    }
}

/** How you feel, before a line goes in the microjournal: tap any, or skip. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun JournalMoods(moods: List<String>, style: HomeStyle, onDone: (List<String>) -> Unit, onBack: () -> Unit) {
    val p = style.palette()
    var picked by remember { mutableStateOf(emptyList<String>()) }
    Text("How do you feel?", style = MaterialTheme.typography.bodyLarge, color = p.text)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        moods.forEach { mood ->
            val on = mood in picked
            Text(
                mood,
                style = MaterialTheme.typography.labelLarge,
                color = if (on) p.background else p.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) p.accent else p.background)
                    .border(1.dp, if (on) p.accent else p.faint.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .clickable { picked = if (on) picked - mood else picked + mood }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("‹", style = MaterialTheme.typography.titleMedium, color = p.faint, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 8.dp))
        Spacer(Modifier.weight(1f))
        Text(
            if (picked.isEmpty()) "Skip, just add it" else "Add it",
            style = MaterialTheme.typography.labelLarge,
            color = p.accent,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onDone(picked) }.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Something the words say to do, above where the note goes: start a timer, add an event, start a block, copy a sum. */
@Composable
private fun OfferRow(offer: DrawerResult, style: HomeStyle, onClick: () -> Unit) {
    val context = LocalContext.current
    val p = style.palette()
    val (icon, label) = when (offer) {
        is DrawerResult.Clock -> Icons.Default.PlayArrow to app.bedtime.data.ClockActions.label(offer.action) { h, m ->
            app.bedtime.ui.formatTime(context, java.time.LocalDate.now().atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()).lowercase()
        }
        is DrawerResult.AddEvent -> LineIcons.DateRange to AppDrawer.eventLabel(offer.event) {
            app.bedtime.ui.formatTime(context, it.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
        }
        is DrawerResult.StartBlock -> app.bedtime.ui.components.ScheduleIcons.of(offer.block.icon) to
            "start ${offer.block.name.lowercase()} · ${app.bedtime.ui.formatMinutes(offer.block.durationMinutes.toLong())}"
        is DrawerResult.Calculation -> LineIcons.Add to "= ${offer.answer} · copy"
        else -> return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, p.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = p.accent)
    }
}
