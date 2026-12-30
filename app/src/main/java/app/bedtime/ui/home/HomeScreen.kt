package app.bedtime.ui.home

import app.bedtime.ui.components.LineIcons
import app.bedtime.data.Habit
import app.bedtime.data.HourRule
import app.bedtime.data.DayHours
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.components.ProgressRing
import app.bedtime.ui.components.SectionLabel
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import app.bedtime.ui.schedules.ScheduleItem
import app.bedtime.ui.components.ScheduleIcons
import app.bedtime.ui.components.AddCircleButton
import app.bedtime.ui.components.CardRadius
import app.bedtime.apps.AppCatalog
import app.bedtime.data.AppSettings
import app.bedtime.data.AppFont
import app.bedtime.data.Changelog
import app.bedtime.data.ChangelogEntry
import app.bedtime.data.DndMode
import app.bedtime.data.Quote
import app.bedtime.data.Repository
import app.bedtime.data.RuntimeState
import app.bedtime.data.Schedule
import app.bedtime.data.SessionLog
import app.bedtime.data.Templates
import app.bedtime.engine.ActiveState
import app.bedtime.engine.Engine
import app.bedtime.engine.Occurrence
import app.bedtime.engine.ScheduleEvaluator
import app.bedtime.service.DndController
import app.bedtime.service.GreyscaleController
import app.bedtime.service.SystemApps
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.components.CtaButton
import app.bedtime.ui.components.NumberStepper
import app.bedtime.ui.components.SectionCard
import app.bedtime.ui.components.StatusDot
import app.bedtime.ui.components.Tag
import app.bedtime.ui.components.Text
import app.bedtime.ui.create.TemplateGallery
import app.bedtime.ui.formatDuration
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.formatRelative
import app.bedtime.ui.formatTime
import app.bedtime.ui.pluralApps
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

internal data class HomeUiState(
    val schedules: List<Schedule>,
    val active: ActiveState?,
    val runtime: RuntimeState,
    val history: List<SessionLog>,
    val serviceOn: Boolean,
    val greyscaleOk: Boolean,
    val dndOk: Boolean,
    val now: Long,
    /** A block started moments ago, which can still be taken back as if it never began. */
    val undoBlockId: String? = null,
    /** What changed in the update you haven't seen yet. */
    val whatsNew: ChangelogEntry? = null,
    /** Whether this Android version supports system-wide greyscale (Android 15+). */
    val greyscaleSupported: Boolean = true,
)

/** The focus tab: what's running now, the blocks you can start, your limits today, and your schedules. */
@Composable
fun HomeScreen(
    onEdit: (String) -> Unit,
    onCreate: () -> Unit,
    onTemplate: (String) -> Unit,
    onSetup: () -> Unit,
    onUnlock: (String) -> Unit,
    onNotes: () -> Unit = {},
    /** What a long press on the notes button offers: a new note, today's microjournal, a to-do, a voice note. */
    notesShortcuts: List<Pair<String, () -> Unit>> = emptyList(),
    /** The notes button at the top; not there once notes have a tab of their own. */
    notesButton: Boolean = true,
    /** Check-ins in settings: ask why, moods, the nudge. */
    onWhy: () -> Unit = {},
    /** A limit to change, or a new one. */
    onEditLimit: (String) -> Unit = {},
    onCreateLimit: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val schedules: List<Schedule>? by repo.schedules.collectAsStateWithLifecycle(initialValue = null)
    val runtime by repo.runtime.collectAsStateWithLifecycle(initialValue = RuntimeState())
    val history by repo.history.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val usage by repo.usage.collectAsStateWithLifecycle(initialValue = emptyList())
    val active by Engine.state(context).collectAsStateWithLifecycle()
    var serviceOn by remember { mutableStateOf(true) }
    var greyscaleOk by remember { mutableStateOf(true) }
    var dndOk by remember { mutableStateOf(true) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleResumeEffect(Unit) {
        serviceOn = SystemApps.isAccessibilityServiceEnabled(context)
        greyscaleOk = GreyscaleController.isAvailable(context)
        dndOk = DndController.hasAccess(context)
        now = System.currentTimeMillis()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    // A block started a moment ago can still be taken back; this clock only runs for those seconds.
    var undoBlockId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(active) {
        while (true) {
            val at = System.currentTimeMillis()
            val fresh = active?.active?.firstOrNull { it.schedule.isBlock && Repository.canUndo(it.start, at) }
            undoBlockId = fresh?.schedule?.id
            if (fresh == null) break
            delay(fresh.start + Repository.UNDO_MS - at)
        }
    }
    // Show nothing for the split second before schedules load, rather than flashing the empty state.
    val loaded = schedules ?: return
    val style = settings.homeStyle
    val installed = remember { Changelog.installedVersion(context) }
    val todayEvents = app.bedtime.ui.components.rememberTodayUsageEvents().orEmpty()
    // Before the walk-through there's nothing to compare with; it marks the version as seen itself.
    val whatsNew = if (settings.onboarded) Changelog.unseen(settings.lastSeenVersion, installed) else null
    HomeContent(
        ui = HomeUiState(
            loaded, active, runtime, history, serviceOn, greyscaleOk, dndOk, now, undoBlockId = undoBlockId, whatsNew = whatsNew,
            greyscaleSupported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM,
        ),
        onEdit = onEdit,
        onCreate = onCreate,
        onTemplate = onTemplate,
        onStartBlock = { block, minutes -> scope.launch { repo.startBlock(block, minutes) } },
        onDuration = { block, minutes -> scope.launch { repo.upsert(block.copy(durationMinutes = minutes)) } },
        onSetup = onSetup,
        onUnlock = onUnlock,
        onUndo = { id -> scope.launch { repo.undoStart(id) } },
        onDismissWhatsNew = { scope.launch { repo.updateSettings { it.copy(lastSeenVersion = installed) } } },
        folded = settings.focusFolded,
        onFold = { section, fold -> scope.launch { repo.updateSettings { it.copy(focusFolded = if (fold) it.focusFolded + section else it.focusFolded - section) } } },
        onNotes = onNotes,
        notesShortcuts = notesShortcuts,
        notesButton = notesButton,
        onWhy = onWhy,
        limits = settings.limits,
        todayUsage = java.time.LocalDate.now().toEpochDay().let { day -> usage.lastOrNull { it.day == day } ?: app.bedtime.data.UsageDay(day) },
        todayEvents = todayEvents,
        onEditLimit = onEditLimit,
        onCreateLimit = onCreateLimit,
        isInstalled = { AppCatalog.isLaunchable(context, it) },
        onToggle = { schedule, on -> scope.launch { repo.upsert(schedule.copy(enabled = on)) } },
        onDelete = { schedule -> scope.launch { repo.delete(schedule.id) } },
    )
}

@Composable
internal fun HomeContent(
    ui: HomeUiState,
    onEdit: (String) -> Unit,
    onCreate: () -> Unit,
    onTemplate: (String) -> Unit,
    onStartBlock: (Schedule, Int) -> Unit,
    onDuration: (Schedule, Int) -> Unit = { _, _ -> },
    onSetup: () -> Unit,
    onUnlock: (String) -> Unit,
    onUndo: (String) -> Unit = {},
    onDismissWhatsNew: () -> Unit = {},
    onNotes: () -> Unit = {},
    notesShortcuts: List<Pair<String, () -> Unit>> = emptyList(),
    notesButton: Boolean = true,
    /** Check-ins in settings: ask why, moods, the nudge. */
    onWhy: () -> Unit = {},
    /** Your limits, with what's left of today; a tap changes one. */
    limits: List<app.bedtime.data.AppLimit> = emptyList(),
    todayUsage: app.bedtime.data.UsageDay? = null,
    todayEvents: List<app.bedtime.data.UseEvent> = emptyList(),
    onEditLimit: (String) -> Unit = {},
    onCreateLimit: () -> Unit = {},
    isInstalled: (String) -> Boolean = { false },
    onToggle: (Schedule, Boolean) -> Unit = { _, _ -> },
    onDelete: (Schedule) -> Unit = {},
    /** Sections folded to their heading, remembered until you open them again; and folding or opening one. */
    folded: Set<String> = emptySet(),
    onFold: (section: String, fold: Boolean) -> Unit = { _, _ -> },
) {
    val c = Obsidian.colors
    var editingLength by remember { mutableStateOf<Schedule?>(null) }
    editingLength?.let { block ->
        BlockLengthDialog(
            block = block,
            onDismiss = { editingLength = null },
            onDone = { minutes ->
                onDuration(block, minutes)
                editingLength = null
            },
        )
    }
    val usesDnd = ui.schedules.any { it.dnd != DndMode.OFF || it.hideNotifications }
    // Greyscale is optional and needs a computer, so missing it alone doesn't warrant the card.
    val needsSetup = !ui.serviceOn || (usesDnd && !ui.dndOk)
    val blocks = ui.schedules.filter { it.isBlock }

    val schedulesOnly = ui.schedules.filterNot { it.isBlock }
    val minuteOfDay = Instant.ofEpochMilli(ui.now).atZone(ZoneId.systemDefault()).toLocalTime().let { it.hour * 60 + it.minute }
    // Limits after blocks: what's left of today is what you look at; schedules, set up once, come last.
    val limitsSection: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        item(key = "limits-heading") {
            FoldHeading(
                "limits · today",
                limits.size,
                "limits" in folded,
                Modifier.padding(top = 12.dp),
                action = "+ limit",
                onAction = onCreateLimit,
            ) { onFold("limits", it) }
        }
        if ("limits" in folded) Unit else if (limits.isEmpty()) {
            item(key = "no-limits") {
                Text(
                    "No limits yet · give an app a daily budget, or a pause before it opens",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = PageGutter).fillMaxWidth().clip(RoundedCornerShape(CardRadius))
                        .background(c.bgSecondary).clickable(onClick = onCreateLimit).padding(16.dp),
                )
            }
        } else {
            val today = todayUsage ?: app.bedtime.data.UsageDay(java.time.LocalDate.now().toEpochDay())
            val dayStart = app.bedtime.service.UsageReader.dayStartMillis(today.day)
            items(limits.size, key = { "limit-" + limits[it].id }) { index ->
                val limit = limits[index]
                val effective = app.bedtime.engine.Limits.effectiveUsage(limit, today, todayEvents, dayStart, ui.now)
                Box(Modifier.padding(horizontal = PageGutter).padding(bottom = 8.dp)) {
                    app.bedtime.ui.limits.LimitCard(limit, effective, today.day, onClick = { onEditLimit(limit.id) })
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(c.bgPrimary)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
            item(key = "header") { HomeHeader(ui, onUnlock, onUndo, onNotes, notesShortcuts, notesButton) }
            if (needsSetup) {
                item(key = "setup") {
                    Box(Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) {
                        SetupChecklist(ui.serviceOn, if (ui.greyscaleSupported) ui.greyscaleOk else null, if (usesDnd) ui.dndOk else null, onSetup)
                    }
                }
            }
            if (ui.whatsNew != null) {
                item(key = "whats-new") {
                    Box(Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) { WhatsNewCard(ui.whatsNew, onDismissWhatsNew) }
                }
            }
            if (ui.schedules.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.padding(horizontal = PageGutter)) {
                        EmptyState(onCreate = onCreate, onTemplate = onTemplate, isInstalled = isInstalled)
                    }
                }
                limitsSection()
            } else {
                // Blocks first, all of them: starting one is what you come here for most.
                item(key = "blocks-heading") {
                    FoldHeading(
                        "blocks",
                        blocks.size,
                        "blocks" in folded,
                        action = "+ block",
                        onAction = { onTemplate(Templates.SCRATCH_BLOCK) },
                    ) { onFold("blocks", it) }
                }
                if ("blocks" !in folded) item(key = "blocks") {
                    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                    val shape = RoundedCornerShape(CardRadius)
                    Column(Modifier.padding(horizontal = PageGutter).fillMaxWidth().clip(shape).background(c.bgSecondary)) {
                        blocks.forEachIndexed { i, block ->
                            BlockRow(
                                block = block,
                                running = ui.active?.occurrenceOf(block.id),
                                onStart = {
                                    // One firm tick: the block has started.
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    onStartBlock(block, block.durationMinutes)
                                },
                                onEdit = { onEdit(block.id) },
                                onLength = { editingLength = block },
                            )
                            if (i < blocks.lastIndex) HorizontalDivider(color = c.border.copy(alpha = 0.6f))
                        }
                        if (blocks.isEmpty()) {
                            Text(
                                "No blocks yet · add one",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textMuted,
                                modifier = Modifier.fillMaxWidth().clickable(onClick = onCreate).padding(16.dp),
                            )
                        }
                    }
                }
                limitsSection()
                item(key = "schedules-heading") {
                    FoldHeading(
                        "schedules",
                        schedulesOnly.size,
                        "schedules" in folded,
                        Modifier.padding(top = 12.dp),
                        action = "+ schedule",
                        onAction = { onTemplate(Templates.SCRATCH_SCHEDULE) },
                    ) { onFold("schedules", it) }
                }
                if ("schedules" in folded) Unit else if (schedulesOnly.isEmpty()) {
                    item(key = "no-schedules") {
                        Text(
                            "No schedules yet · add one",
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.textMuted,
                            modifier = Modifier.padding(horizontal = PageGutter).fillMaxWidth().clip(RoundedCornerShape(CardRadius))
                                .background(c.bgSecondary).clickable(onClick = onCreate).padding(16.dp),
                        )
                    }
                }
                if ("schedules" !in folded) items(schedulesOnly.size, key = { schedulesOnly[it].id }) { index ->
                    val schedule = schedulesOnly[index]
                    Box(Modifier.padding(horizontal = PageGutter).padding(bottom = 8.dp)) {
                        ScheduleItem(
                            schedule,
                            ui.active,
                            ui.history,
                            ui.now,
                            minuteOfDay,
                            onEdit,
                            onToggle,
                            onDelete,
                            override = ui.runtime.overrides[schedule.id],
                        )
                    }
                }
            }
            // The check-ins live in settings; a way there from here too.
            item(key = "why") {
                Text(
                    "Focus settings: covers, journal, moods, a nudge ›",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.textMuted,
                    modifier = Modifier.padding(horizontal = PageGutter).clip(RoundedCornerShape(8.dp)).clickable(onClick = onWhy).padding(vertical = 12.dp),
                )
            }
        }
        if (ui.schedules.isNotEmpty()) {
            AddCircleButton("new block, schedule or limit", onClick = onCreate, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp))
        }
    }
}

/** A section's name, a tap folding it to that and its count, or opening it again, with an optional quiet "+ …" action on the right. */
@Composable
private fun FoldHeading(
    title: String,
    count: Int,
    folded: Boolean,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    onFold: (Boolean) -> Unit,
) {
    val c = Obsidian.colors
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = PageGutter - 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = if (folded) "open $title" else "fold $title") { onFold(!folded) }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(if (folded) "$title · $count" else title)
            Icon(
                if (folded) LineIcons.KeyboardArrowRight else LineIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = c.accentText,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp).size(18.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = c.accentText,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/** The calm top of the screen: what is happening, in as few words as possible. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeHeader(
    ui: HomeUiState,
    onUnlock: (String) -> Unit,
    onUndo: (String) -> Unit,
    onNotes: () -> Unit,
    notesShortcuts: List<Pair<String, () -> Unit>> = emptyList(),
    notesButton: Boolean = true,
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    val state = ui.active
    val current = state?.active?.firstOrNull()

    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(c.fade, c.bgPrimary)))
            .padding(horizontal = PageGutter).padding(top = 30.dp, bottom = 26.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(BedtimeIcons.Refuge, contentDescription = null, tint = c.accent, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text("digital refuge", style = MaterialTheme.typography.labelLarge, color = c.textMuted, modifier = Modifier.weight(1f))
                // Your notes, a tap away when they have no tab of their own; held, straight to writing.
                if (notesButton) Box {
                    var menu by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).combinedClickable(
                            onClickLabel = "open your notes",
                            onLongClick = if (notesShortcuts.isEmpty()) null else ({ menu = true }),
                            onClick = onNotes,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(LineIcons.Edit, contentDescription = "your notes", tint = c.textMuted, modifier = Modifier.size(20.dp))
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.bgSecondary) {
                        notesShortcuts.forEach { (label, go) ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text(label, color = c.textNormal) }, onClick = {
                                menu = false
                                go()
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))

            if (current != null && state != null) {
                val title = if (state.active.size == 1) {
                    "${current.schedule.name} is on"
                } else {
                    "${state.active.size} sessions are on"
                }
                val progress = ((ui.now - current.start).toFloat() / (current.end - current.start)).coerceIn(0f, 1f)
                // A small ring for how much has passed, beside the words: compact, so the page
                // below still shows without scrolling.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(progress, Modifier.size(60.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, fontSize = 28.sp, fontFamily = app.bedtime.ui.theme.AppFonts.Serif, color = c.textNormal)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "for another ${formatDuration(current.end - ui.now)}, until ${formatTime(context, current.end)}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.textMuted,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val undoing = state.active.firstOrNull { it.schedule.id == ui.undoBlockId }
                    if (undoing != null) {
                        // Only for the first few seconds: a mis-tap costs nothing, a block you meant still holds.
                        Text(
                            if (state.active.size == 1) "undo" else "undo ${undoing.schedule.name}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accentText,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.18f))
                                .clickable(onClickLabel = "Undo starting ${undoing.schedule.name}") { onUndo(undoing.schedule.id) }
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                        )
                    }
                    if (state.blocked.isNotEmpty()) StatusChip("${pluralApps(state.blocked.size)} blocked")
                    if (state.minimalOccurrence != null) StatusChip("quiet home screen")
                    if (state.greyscale) StatusChip("greyscale")
                    if (state.dnd != DndMode.OFF) StatusChip("do not disturb")
                }
                Spacer(Modifier.height(6.dp))
                // Quiet on purpose: leaving early is there, not suggested.
                Row(
                    Modifier.offset(x = (-10).dp).clip(RoundedCornerShape(50))
                        .clickable(onClickLabel = "leave ${current.schedule.name} early") { onUnlock(current.schedule.id) }
                        .heightIn(min = 44.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(LineIcons.Lock, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("leave early", style = MaterialTheme.typography.labelLarge, color = c.textMuted)
                }
            } else {
                val paused = ui.schedules
                    .mapNotNull { s -> ui.runtime.overrides[s.id]?.pausedUntil?.takeIf { it > ui.now }?.let { s to it } }
                    .minByOrNull { it.second }
                val next = ui.schedules
                    .mapNotNull { s -> ScheduleEvaluator.nextStart(s, ui.now, ZoneId.systemDefault(), ui.runtime.overrides[s.id])?.let { s to it } }
                    .minByOrNull { it.second }
                val (title, body) = when {
                    paused != null -> "taking a break" to
                        "${paused.first.name} picks up again at ${formatTime(context, paused.second)}"
                    next != null -> "all clear for now" to
                        "${next.first.name} begins ${formatRelative(context, next.second)}"
                    ui.schedules.any { it.isBlock } -> "all clear" to "start a block whenever you need one"
                    else -> "all clear" to "none of your schedules are switched on"
                }
                Text(title, fontSize = 28.sp, fontFamily = app.bedtime.ui.theme.AppFonts.Serif, color = c.textNormal)
                Spacer(Modifier.height(8.dp))
                Text(body, style = MaterialTheme.typography.bodyLarge, color = c.textMuted)
            }
        }
    }
}

/** What a session does, as a quiet outlined chip: facts to glance at, not buttons. */
@Composable
private fun StatusChip(text: String) {
    val c = Obsidian.colors
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = c.textMuted,
        modifier = Modifier.border(1.dp, c.border, RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

/** A block as a row: the row opens it, the circle starts it, its length changes with a tap. While it runs, it says so instead. */
@Composable
private fun BlockRow(
    block: Schedule,
    running: Occurrence?,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onLength: () -> Unit,
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    Row(
        Modifier.fillMaxWidth()
            .background(if (running != null) c.accent.copy(alpha = 0.12f) else c.bgSecondary)
            .clickable(onClickLabel = "Edit ${block.name}", onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ScheduleIcons.of(block.icon), contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(block.name, style = MaterialTheme.typography.titleSmall, color = c.textNormal, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            if (running != null) {
                Text(
                    "until ${formatTime(context, running.end)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.accentText,
                    maxLines = 1,
                )
            } else {
                // Framed like a field so it reads as something you can tap and change.
                val chip = RoundedCornerShape(8.dp)
                Row(
                    Modifier.clip(chip).background(c.bgPrimaryAlt).border(1.dp, c.border, chip)
                        .clickable(onClickLabel = "Change how long ${block.name} runs", onClick = onLength)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(formatMinutes(block.durationMinutes.toLong()), style = MaterialTheme.typography.bodySmall, color = c.textNormal, maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                    Icon(LineIcons.KeyboardArrowDown, contentDescription = null, tint = c.textFaint, modifier = Modifier.size(13.dp))
                }
            }
        }
        if (running == null) {
            // Solid: starting a block is what this page is for.
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(c.accentFill)
                    .clickable(onClickLabel = "Start ${block.name}", onClick = onStart),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = c.textOnAccent, modifier = Modifier.size(20.dp)) }
        } else {
            Tag("on now", accent = true)
        }
    }
}

/** Set how long a block runs, straight from the home screen. */
@Composable
private fun BlockLengthDialog(block: Schedule, onDismiss: () -> Unit, onDone: (Int) -> Unit) {
    val c = Obsidian.colors
    var minutes by remember(block.id) { mutableIntStateOf(block.durationMinutes) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = c.bgSecondary) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("How long is ${block.name}?", style = MaterialTheme.typography.titleLarge, color = c.textNormal)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    NumberStepper(
                        minutes,
                        { minutes = it },
                        5..480,
                        step = 5,
                        suffix = " min",
                        presets = listOf(15, 25, 30, 45, 60, 90, 120, 180),
                        title = "length",
                    )
                }
                Text(
                    "This is the length it starts with from now on. You can still change it in the block's settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) }
                    Spacer(Modifier.width(8.dp))
                    CtaButton("Save", onClick = { onDone(minutes) }, compact = true)
                }
            }
        }
    }
}

/** Shown once after an update: a few lines on what changed, gone for good after "got it". */
@Composable
private fun WhatsNewCard(entry: ChangelogEntry, onDismiss: () -> Unit) {
    val c = Obsidian.colors
    SectionCard(title = "new in ${entry.versionName}") {
        entry.lines.forEach { line ->
            Row(Modifier.padding(vertical = 4.dp)) {
                Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).background(c.accent))
                Spacer(Modifier.width(12.dp))
                Text(line, style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("got it", color = c.accentText, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun SetupChecklist(serviceOn: Boolean, greyscaleOk: Boolean?, dndOk: Boolean?, onSetup: () -> Unit) {
    SectionCard(title = "Finish setting up", subtitle = "A few one-time steps and digital refuge is ready.") {
        ChecklistRow(serviceOn, "Let digital refuge see which app is open", "Needed for blocking and minimal mode")
        if (greyscaleOk != null) ChecklistRow(greyscaleOk, "Allow greyscale", "Optional · via Do Not Disturb access")
        if (dndOk != null) ChecklistRow(dndOk, "Allow Do Not Disturb", "Lets sessions quiet your phone and hold notifications")
        Spacer(Modifier.height(10.dp))
        CtaButton("Continue setup", onClick = onSetup, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ChecklistRow(done: Boolean, title: String, subtitle: String) {
    val c = Obsidian.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(done)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (done) c.textMuted else c.textNormal,
                textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textFaint)
        }
    }
}

@Composable
private fun EmptyState(onCreate: () -> Unit, onTemplate: (String) -> Unit, isInstalled: (String) -> Boolean) {
    val c = Obsidian.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Set quiet hours or start a focus block. Distracting apps step aside, your screen can fade to grey and notifications wait for you.",
            style = MaterialTheme.typography.bodyLarge,
            color = c.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        CtaButton("Create your own", onClick = onCreate, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Text(
            "Or start from a template",
            style = MaterialTheme.typography.labelLarge,
            color = c.textMuted,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, start = 4.dp),
        )
        TemplateGallery(onPick = onTemplate, isInstalled = isInstalled)
    }
}
