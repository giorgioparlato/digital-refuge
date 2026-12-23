package app.bedtime.ui.edit

import app.bedtime.ui.components.LineIcons
import app.bedtime.ui.homestyle.ModuleListEditor
import app.bedtime.data.Screen
import app.bedtime.data.Modules
import app.bedtime.data.ModuleChoice
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material.icons.filled.Person
import app.bedtime.data.LockNotes
import app.bedtime.ui.components.ScheduleIcons
import app.bedtime.ui.components.ScheduleIconDialog
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import app.bedtime.ui.components.MessageChoiceRow
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.apps.AppCatalog
import app.bedtime.data.AppJson
import app.bedtime.data.DndMode
import app.bedtime.data.Hush
import app.bedtime.data.Strictness
import app.bedtime.data.EditWindow
import app.bedtime.engine.EditWindows
import app.bedtime.data.Repository
import app.bedtime.data.RuntimeState
import app.bedtime.data.Schedule
import app.bedtime.data.ScheduleOverride
import app.bedtime.data.Templates
import app.bedtime.data.UnlockMode
import app.bedtime.engine.Engine
import app.bedtime.engine.ScheduleEvaluator
import app.bedtime.service.DndController
import app.bedtime.service.GreyscaleController
import app.bedtime.service.SessionAlarms
import app.bedtime.service.SystemApps
import app.bedtime.ui.formatRelative
import app.bedtime.ui.schedules.formatShift
import app.bedtime.ui.components.SectionCard
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import java.time.ZoneId
import app.bedtime.ui.apps.AppPickerScreen
import app.bedtime.ui.apps.PickerMode
import app.bedtime.ui.components.AppIconStack
import app.bedtime.engine.Stats
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.components.IconBadge
import app.bedtime.ui.components.BottomActionBar
import app.bedtime.ui.components.Callout
import app.bedtime.ui.components.CalloutKind
import app.bedtime.ui.components.Chevron
import app.bedtime.ui.components.CtaButton
import app.bedtime.ui.components.DaySelector
import app.bedtime.ui.components.LowercaseStrings
import app.bedtime.ui.components.NumberStepper
import app.bedtime.ui.components.ObsidianTextField
import app.bedtime.ui.components.ObsidianToggle
import app.bedtime.ui.components.OptionRow
import app.bedtime.ui.components.QuickChip
import app.bedtime.ui.components.SectionLabel
import app.bedtime.ui.components.SegmentedChoice
import app.bedtime.ui.components.SubOptionRow
import app.bedtime.ui.components.styledTime
import app.bedtime.ui.components.TimeTile
import app.bedtime.ui.formatDays
import app.bedtime.ui.formatTime
import app.bedtime.ui.formatMinuteOfDay
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.is24Hour
import app.bedtime.ui.pluralApps
import app.bedtime.ui.scheduleMinutes
import app.bedtime.ui.theme.Obsidian
import app.bedtime.unlock.PasswordHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding

private val ScheduleSaver = Saver<Schedule, String>(
    save = { AppJson.encodeToString(Schedule.serializer(), it) },
    restore = { AppJson.decodeFromString(Schedule.serializer(), it) },
)

private const val PICK_BLOCKED = "blocked"
private const val PICK_ALLOWED = "allowed"
private const val PICK_HOME = "home"
private const val PICK_NOTE_APPS = "note-apps"
private const val PICK_NOTE_PEOPLE = "note-people"
/**
 * Why [draft] can't be saved yet, or null if it can. [newPassword] is what has been typed into the
 * password field, which stands in for a password the schedule doesn't have stored yet.
 */
internal fun scheduleProblem(draft: Schedule, newPassword: String): String? = when {
    !draft.isBlock && draft.days.isEmpty() -> "Pick at least one day for this schedule."
    !draft.isBlock && !EditWindows.leavesAWayIn(draft) ->
        "Every day needs at least ${EditWindows.MIN_DAILY_EDITABLE_MINUTES} minutes in a row when this can be " +
            "changed, so you can never be shut out of it. " +
            if (draft.editWindow != null) {
                "Widen the hours it can be changed, or move them clear of the hours it runs."
            } else {
                "Leave a longer gap between when it ends and when it starts again."
            }
    draft.unlock.passwordEnabled && !draft.unlock.hasPassword && newPassword.isBlank() ->
        "Choose a password, or switch off the password step."
    else -> null
}

private const val TIME_START = "start"
private const val TIME_END = "end"
private const val TIME_WINDOW_START = "windowstart"
private const val TIME_WINDOW_END = "windowend"

/**
 * Edits an existing schedule or block ([scheduleId]), or creates a new one from a [Templates] key
 * (including the "from scratch" keys).
 */
@Composable
fun ScheduleEditScreen(
    scheduleId: String?,
    template: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onUnlock: (String) -> Unit,
    onSetup: () -> Unit,
    onHowItWorks: () -> Unit = {},
    onDuplicated: (String) -> Unit = {},
    initialDraft: Schedule? = null,
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val appSettings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val state by Engine.state(context).collectAsStateWithLifecycle()
    val runtime by repo.runtime.collectAsStateWithLifecycle(initialValue = RuntimeState())
    val history by repo.history.collectAsStateWithLifecycle(initialValue = emptyList())
    val essentials = remember { SystemApps.essentials(context) }

    var original by rememberSaveable(stateSaver = ScheduleSaver) {
        mutableStateOf(
            (
                initialDraft?.copy(allowedApps = initialDraft.allowedApps.ifEmpty { essentials })
                    ?: template?.let { key -> Templates.instantiate(key, { AppCatalog.isLaunchable(context, it) }, essentials) }
                    ?: Schedule(name = "", allowedApps = essentials)
                ).settled(),
        )
    }
    var draft by rememberSaveable(stateSaver = ScheduleSaver) { mutableStateOf(original) }
    var loaded by rememberSaveable { mutableStateOf(scheduleId == null) }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTime by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var greyscaleAvailable by remember { mutableStateOf(GreyscaleController.isAvailable(context)) }
    var dndAvailable by remember { mutableStateOf(DndController.hasAccess(context)) }
    // Ticks so an editing window that closes (or opens) while the screen is open is noticed.
    var nowMinuteOfDay by remember { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            nowMinuteOfDay = LocalTime.now().let { it.hour * 60 + it.minute }
        }
    }
    LifecycleResumeEffect(Unit) {
        greyscaleAvailable = GreyscaleController.isAvailable(context)
        dndAvailable = DndController.hasAccess(context)
        onPauseOrDispose { }
    }

    LaunchedEffect(scheduleId) {
        if (!loaded && scheduleId != null) {
            repo.schedules.first().firstOrNull { it.id == scheduleId }?.settled()?.let {
                original = it
                draft = it
            }
            loaded = true
        }
    }
    if (!loaded) return

    // While a schedule is enforcing, editing it would be an escape hatch around the unlock challenge.
    val running = scheduleId != null && state?.occurrenceOf(scheduleId) != null
    // And unlocking early mustn't hand over the settings either, or the challenge buys a free rewrite.
    val lockedUntil = if (scheduleId != null && !draft.editAfterUnlock) {
        Stats.lockedUntil(history, scheduleId, System.currentTimeMillis())
    } else {
        null
    }
    // An existing schedule can also name the only hours it may be touched in. A new one can't yet:
    // the window is being chosen right now, so it would shut the door on the way in.
    val shutWindow = original.editWindow?.takeIf { !EditWindows.isOpen(it, nowMinuteOfDay) }
    val readOnly = running || lockedUntil != null || shutWindow != null
    val dirty = !readOnly && (draft != original || newPassword.isNotEmpty())

    // People are picked from your contacts, asked for the first time they're needed.
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) picking = PICK_NOTE_PEOPLE
    }
    when (picking) {
        PICK_BLOCKED -> {
            AppPickerScreen("Apps to shut", draft.blockedApps, PickerMode.BLOCK, onDone = {
                draft = draft.copy(blockedApps = it)
                picking = null
            }, onBack = { picking = null })
            return
        }
        PICK_ALLOWED -> {
            AppPickerScreen("Apps left open", draft.allowedApps, PickerMode.ALLOW, onDone = {
                draft = draft.copy(allowedApps = it)
                picking = null
            }, onBack = { picking = null })
            return
        }
        // Its quiet home screen's apps: from those it leaves open, or any it doesn't shut.
        PICK_HOME -> {
            val usual = draft.homeApps ?: if (draft.allowsOnly) draft.allowedApps else appSettings?.homeFavourites.orEmpty().toSet() - draft.blockedApps
            AppPickerScreen(
                "On its home screen",
                usual,
                PickerMode.FAVOURITE,
                onDone = {
                    draft = draft.copy(homeApps = it)
                    picking = null
                },
                onBack = { picking = null },
                within = draft.allowedApps.takeIf { draft.allowsOnly },
                except = if (draft.allowsOnly) emptySet() else draft.blockedApps,
            )
            return
        }
        PICK_NOTE_APPS -> {
            AppPickerScreen("Notifications from", draft.lockNoteApps, PickerMode.NOTIFY, onDone = {
                draft = draft.copy(lockNoteApps = it)
                picking = null
            }, onBack = { picking = null })
            return
        }
        PICK_NOTE_PEOPLE -> {
            app.bedtime.ui.settings.PeoplePickerScreen("Notifications from", draft.lockNotePeople, onDone = {
                draft = draft.copy(lockNotePeople = it)
                picking = null
            }, onBack = { picking = null })
            return
        }
    }

    fun requestBack() {
        if (dirty) confirmDiscard = true else onBack()
    }
    BackHandler { requestBack() }

    editingTime?.let { which ->
        val window = draft.editWindow ?: EditWindow()
        TimePickerDialog(
            title = when (which) {
                TIME_START -> "Starts at"
                TIME_END -> "Ends at"
                TIME_WINDOW_START -> "Can be changed from"
                else -> "Can be changed until"
            },
            initialMinute = when (which) {
                TIME_START -> draft.startMinute
                TIME_END -> draft.endMinute
                TIME_WINDOW_START -> window.startMinute
                else -> window.endMinute
            },
            onDismiss = { editingTime = null },
            onConfirm = { minute ->
                draft = when (which) {
                    TIME_START -> draft.copy(startMinute = minute)
                    TIME_END -> draft.copy(endMinute = minute)
                    TIME_WINDOW_START -> draft.copy(editWindow = window.copy(startMinute = minute))
                    else -> draft.copy(editWindow = window.copy(endMinute = minute))
                }
                editingTime = null
            },
        )
    }

    fun save() {
        val problem = scheduleProblem(draft, newPassword)
        if (problem != null) {
            error = problem
            return
        }
        saving = true
        scope.launch {
            var toSave = draft.copy(name = draft.name.trim().ifEmpty { if (draft.isBlock) "Focus block" else "Schedule" })
            if (toSave.unlock.passwordEnabled && newPassword.isNotBlank()) {
                val (hash, salt) = withContext(Dispatchers.Default) { PasswordHasher.hash(newPassword) }
                toSave = toSave.copy(unlock = toSave.unlock.copy(passwordHash = hash, passwordSalt = salt))
            }
            repo.upsert(toSave)
            onSaved()
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = c.bgSecondary,
            title = { Text("Delete “${draft.name}”?") },
            text = { Text("This can't be undone.", color = c.textMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        repo.delete(draft.id)
                        onSaved()
                    }
                }) { Text("Delete", color = c.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it", color = c.textMuted) } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = c.bgSecondary,
            title = { Text("Discard changes?") },
            text = { Text("Your edits won't be saved.", color = c.textMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard", color = c.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = c.textMuted) } },
        )
    }

    ScheduleEditContent(
        circles = appSettings?.homeStyle?.let(app.bedtime.data.Circles::of).orEmpty(),
        draft = draft,
        onDraftChange = {
            draft = it
            error = null
        },
        isNew = scheduleId == null,
        readOnly = readOnly,
        lockedUntil = lockedUntil,
        shutWindow = shutWindow,
        override = scheduleId?.let { runtime.overrides[it] },
        onPlanSkip = { occStart ->
            scheduleId?.let { id ->
                scope.launch {
                    repo.planSkip(id, occStart)
                    SessionAlarms.schedule(context)
                }
            }
        },
        onPlanShift = { occStart, minutes ->
            scheduleId?.let { id ->
                scope.launch {
                    repo.planShift(id, occStart, minutes)
                    SessionAlarms.schedule(context)
                }
            }
        },
        onClearPlan = {
            scheduleId?.let { id ->
                scope.launch {
                    repo.clearPlan(id)
                    SessionAlarms.schedule(context)
                }
            }
        },
        newPassword = newPassword,
        onNewPasswordChange = { newPassword = it },
        greyscaleAvailable = greyscaleAvailable,
        dndAvailable = dndAvailable,
        error = error,
        saving = saving,
        onBack = ::requestBack,
        onSave = ::save,
        onDelete = { confirmDelete = true },
        // Copies what is saved, not what is on screen, so it is offered only once there is nothing unsaved.
        onDuplicate = { scheduleId?.let { id -> scope.launch { repo.duplicate(id)?.let(onDuplicated) } } },
        canDuplicate = scheduleId != null && !dirty,
        onUnlock = { scheduleId?.let(onUnlock) },
        onPickBlocked = { picking = PICK_BLOCKED },
        onPickAllowed = { picking = PICK_ALLOWED },
        onPickHome = { picking = PICK_HOME },
        onPickNoteApps = { picking = PICK_NOTE_APPS },
        onPickNotePeople = {
            if (app.bedtime.data.ContactSearch.canRead(context)) picking = PICK_NOTE_PEOPLE else askContacts.launch(android.Manifest.permission.READ_CONTACTS)
        },
        onEditStart = { editingTime = TIME_START },
        onEditEnd = { editingTime = TIME_END },
        onEditWindowStart = { editingTime = TIME_WINDOW_START },
        onEditWindowEnd = { editingTime = TIME_WINDOW_END },
        onOpenSetup = onSetup,
        usualHome = appSettings?.let { Modules.of(it.homeStyle, Screen.HOME) }.orEmpty(),
        usualLock = appSettings?.let { Modules.of(it.homeStyle, Screen.LOCK) }.orEmpty(),
        onHowItWorks = onHowItWorks,
        appLabel = { AppCatalog.label(context, it) },
        essentials = essentials,
    )
}

/** Which fold is open. Only one at a time, so the page never grows past a screenful of scrolling. */
private const val SECTION_SHUTS = "shuts"
private const val SECTION_FEELS = "feels"
private const val SECTION_LEAVING = "leaving"
private const val SECTION_MORE = "more"

/** The line "what it shuts" shows while it is shut. */
internal fun shutsSummary(draft: Schedule): String = when {
    draft.allowsOnly -> "all but ${pluralApps(draft.allowedApps.size)}"
    draft.blockedApps.isEmpty() -> "nothing shut yet"
    else -> pluralApps(draft.blockedApps.size)
}

/** The line "how the phone feels" shows while it is shut. */
internal fun feelsSummary(draft: Schedule): String = buildList {
    if (draft.greyscale) add("greyscale")
    if (draft.minimalMode) add("quiet home screen")
    when (draft.dnd) {
        DndMode.PRIORITY -> add("priority rings")
        DndMode.SILENCE -> add("nothing rings")
        DndMode.OFF -> Unit
    }
    if (draft.hideNotifications && draft.dnd != DndMode.OFF) add("out of sight")
    when (draft.lockNotes) {
        LockNotes.OWN -> add("lock screen: only these")
        LockNotes.NONE -> add("lock screen: none")
        LockNotes.USUAL -> Unit
    }
}.ifEmpty { listOf("as usual") }.joinToString(" · ")

/** The line "more options" shows while it is shut: what's set beyond the usual, or what's in it. */
internal fun moreSummary(draft: Schedule, changeable: String?): String = buildList {
    add(if (draft.pauseEnabled) "emergency break ${draft.breakMinutes} min" else "no emergency break")
    if (draft.askWhy) add("journal after unlocking")
    if (draft.homeModules != null || draft.lockModules != null) add("its own widgets")
    if (draft.editAfterUnlock) add("changeable after leaving early")
    if (changeable != null) add("changeable $changeable")
}.joinToString(" · ")

/** The line "how hard to leave" shows while it is shut: the steps in order, then what they buy. */
internal fun leavingSummary(draft: Schedule, hasNewPassword: Boolean): String {
    val steps = unlockSteps(draft.unlock, hasNewPassword)
    if (steps.isEmpty()) return "a single tap — no steps picked"
    val then = when (draft.unlockAction.mode) {
        UnlockMode.END_SESSION -> if (draft.isBlock) "ends the block" else "off until its next start"
        UnlockMode.PAUSE -> "a ${draft.unlockAction.pauseMinutes}-minute break"
        UnlockMode.CHOOSE -> "as long as you say"
    }
    return "${steps.joinToString(", then ")} · $then"
}

@Composable
internal fun ScheduleEditContent(
    draft: Schedule,
    onDraftChange: (Schedule) -> Unit,
    isNew: Boolean,
    readOnly: Boolean,
    lockedUntil: Long? = null,
    shutWindow: EditWindow? = null,
    newPassword: String,
    onNewPasswordChange: (String) -> Unit,
    greyscaleAvailable: Boolean,
    dndAvailable: Boolean,
    error: String?,
    saving: Boolean,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit = {},
    canDuplicate: Boolean = false,
    onUnlock: () -> Unit,
    onPickBlocked: () -> Unit,
    onPickAllowed: () -> Unit,
    onPickHome: () -> Unit = {},
    onPickNoteApps: () -> Unit = {},
    onPickNotePeople: () -> Unit = {},
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    onEditWindowStart: () -> Unit = {},
    onEditWindowEnd: () -> Unit = {},
    onOpenSetup: () -> Unit,
    /** Your usual widgets on each screen, to start a session's own from. */
    usualHome: List<ModuleChoice> = emptyList(),
    usualLock: List<ModuleChoice> = emptyList(),
    onHowItWorks: () -> Unit = {},
    appLabel: (String) -> String = { it },
    /** Your circles, which "only these" can let through. */
    circles: List<app.bedtime.data.Circle> = emptyList(),
    /** Pre-filled as allowed apps when minimal mode is switched on with none chosen yet. */
    essentials: Set<String> = emptySet(),
    /** Planned one-off skip or shift on the next occurrence of this recurring schedule. */
    override: ScheduleOverride? = null,
    onPlanSkip: (Long) -> Unit = {},
    onPlanShift: (Long, Int) -> Unit = { _, _ -> },
    onClearPlan: () -> Unit = {},
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    val editable = !readOnly
    val unlock = draft.unlock
    val isBlock = draft.isBlock
    // A new schedule opens on its first question answered — what it does — rather than on three shut doors.
    var open by rememberSaveable { mutableStateOf<String?>(if (isNew) SECTION_SHUTS else null) }
    var renaming by rememberSaveable { mutableStateOf(false) }

    fun toggle(section: String) {
        open = if (open == section) null else section
    }

    var pickingIcon by rememberSaveable { mutableStateOf(false) }
    if (pickingIcon) {
        ScheduleIconDialog(draft.icon, onDismiss = { pickingIcon = false }, onPick = { onDraftChange(draft.copy(icon = it)); pickingIcon = false })
    }
    if (renaming) {
        RenameDialog(
            name = draft.name,
            title = if (isBlock) "Name this block" else "Name this schedule",
            placeholder = if (isBlock) "e.g. Deep work" else "e.g. Bedtime",
            onDismiss = { renaming = false },
            onDone = { onDraftChange(draft.copy(name = it)); renaming = false },
        )
    }

    Scaffold(
        containerColor = c.bgPrimary,
        bottomBar = {
            BottomActionBar {
                if (shutWindow != null) {
                    CtaButton(
                        "Can be changed from ${formatMinuteOfDay(context, shutWindow.startMinute)}",
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (lockedUntil != null) {
                    CtaButton(
                        "Locked until ${formatTime(context, lockedUntil)}",
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (readOnly) {
                    CtaButton("Unlock to make changes", onClick = onUnlock, modifier = Modifier.fillMaxWidth())
                } else {
                    CtaButton(
                        when {
                            saving -> "Saving…"
                            isNew && isBlock -> "Create block"
                            isNew -> "Create schedule"
                            else -> "Save changes"
                        },
                        onClick = onSave,
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .verticalScroll(rememberScrollState()),
        ) {
            ScheduleHeader(
                draft = draft,
                editable = editable,
                onBack = onBack,
                onHowItWorks = onHowItWorks,
                onRename = { renaming = true },
                onIcon = { pickingIcon = true },
                onDraftChange = onDraftChange,
                onEditStart = onEditStart,
                onEditEnd = onEditEnd,
            )
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (readOnly) {
                    Callout(
                        title = when {
                            shutWindow != null -> "Outside the hours you set"
                            lockedUntil != null -> "You left this one early"
                            isBlock -> "This block is running"
                            else -> "This schedule is on right now"
                        },
                        body = if (shutWindow != null) {
                            "You chose to let this one be changed only between " +
                                "${formatMinuteOfDay(context, shutWindow.startMinute)} and " +
                                "${formatMinuteOfDay(context, shutWindow.endMinute)}. Until then it can't be edited, " +
                                "switched off or deleted."
                        } else if (lockedUntil != null) {
                            "Its settings stay shut until ${formatTime(context, lockedUntil)}, when it would have ended — " +
                                "otherwise unlocking would be a way to soften it and start again. You can change that under " +
                                "\"the ways around it\"."
                        } else {
                            "You can't change or delete it until you leave early or it ends."
                        },
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
                if (error != null) {
                    Callout(
                        title = "Almost there",
                        kind = CalloutKind.WARNING,
                        body = error,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
                if (!isNew && !isBlock && draft.enabled && editable) {
                    val now = System.currentTimeMillis()
                    val zone = ZoneId.systemDefault()
                    val target = remember(draft, now / 60_000L, override) {
                        ScheduleEvaluator.targetOccurrence(draft, now, zone, override)
                    }
                    if (target != null) {
                        val skipping = override?.skippedOccurrenceStart == target.start
                        val shiftMinutes = if (override?.shiftedOccurrenceStart == target.start) override.shiftMinutes else 0
                        val subtitle = when {
                            skipping -> "skipping ${formatRelative(context, target.start)} · resumes as usual after"
                            shiftMinutes != 0 -> {
                                val adjusted = ScheduleEvaluator.adjusted(target, override)
                                val at = adjusted?.let { formatRelative(context, it.start) } ?: formatRelative(context, target.start)
                                "starts $at (${formatShift(shiftMinutes)}) · usual times after"
                            }
                            else -> "next: ${formatRelative(context, target.start)} · change once without editing the schedule"
                        }
                        Spacer(Modifier.height(12.dp))
                        SectionCard(title = "Just next time", subtitle = subtitle) {
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                QuickChip("Usual", selected = !skipping && shiftMinutes == 0) { onClearPlan() }
                                QuickChip("−30 min", selected = !skipping && shiftMinutes == -30) { onPlanShift(target.start, -30) }
                                QuickChip("+30 min", selected = !skipping && shiftMinutes == 30) { onPlanShift(target.start, 30) }
                                QuickChip("+1 h", selected = !skipping && shiftMinutes == 60) { onPlanShift(target.start, 60) }
                                QuickChip("+2 h", selected = !skipping && shiftMinutes == 120) { onPlanShift(target.start, 120) }
                                QuickChip("Skip once", selected = skipping) { onPlanSkip(target.start) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // ---------------------------------------------------------------- what it shuts
                FoldSection(
                    title = "What it shuts",
                    icon = BedtimeIcons.Block,
                    summary = shutsSummary(draft),
                    open = open == SECTION_SHUTS,
                    onToggle = { toggle(SECTION_SHUTS) },
                ) {
                    SegmentedChoice(
                        options = listOf("These apps", "All but these"),
                        selected = if (draft.allowsOnly) 1 else 0,
                        onSelect = { i ->
                            val allowOnly = i == 1
                            val allowed = if (allowOnly && draft.allowedApps.isEmpty()) essentials else draft.allowedApps
                            onDraftChange(draft.copy(allowOnly = allowOnly, allowedApps = allowed))
                        },
                        enabled = editable,
                    )
                    Spacer(Modifier.height(6.dp))
                    if (draft.allowsOnly) {
                        OptionRow(
                            BedtimeIcons.Grid,
                            "Apps left open",
                            description = if (draft.allowedApps.isEmpty()) "None yet · tap to choose" else pluralApps(draft.allowedApps.size),
                            enabled = editable,
                            onClick = onPickAllowed,
                        ) {
                            AppIconStack(draft.allowedApps.sorted(), appLabel)
                            Chevron()
                        }
                    } else {
                        OptionRow(
                            BedtimeIcons.Block,
                            "Apps to shut",
                            description = if (draft.blockedApps.isEmpty()) "None yet · tap to choose" else pluralApps(draft.blockedApps.size),
                            enabled = editable,
                            onClick = onPickBlocked,
                        ) {
                            AppIconStack(draft.blockedApps.sorted(), appLabel)
                            Chevron()
                        }
                    }
                    Text(
                        "The phone app and your always-available apps stay open either way.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                // ---------------------------------------------------------------- how the phone feels
                FoldSection(
                    title = "How the phone feels",
                    icon = BedtimeIcons.Contrast,
                    summary = feelsSummary(draft),
                    open = open == SECTION_FEELS,
                    onToggle = { toggle(SECTION_FEELS) },
                ) {
                    OptionRow(
                        BedtimeIcons.Contrast,
                        "Greyscale",
                        description = when {
                            greyscaleAvailable -> "Turns the whole screen black and white, refuge included"
                            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM -> "Needs Android 15 or newer"
                            else -> "Needs Do Not Disturb access (see Setup)"
                        },
                        enabled = editable,
                    ) { ObsidianToggle(draft.greyscale, { onDraftChange(draft.copy(greyscale = it)) }, enabled = editable) }
                    OptionRow(
                        LineIcons.Home,
                        "Quiet home screen",
                        description = "Minimal homescreen, shows the apps and widgets you choose",
                        enabled = editable,
                    ) { ObsidianToggle(draft.minimalMode, { on -> onDraftChange(draft.copy(minimalMode = on)) }, enabled = editable) }
                    AnimatedVisibility(draft.minimalMode) {
                        val own = draft.homeApps?.let { apps -> if (draft.allowsOnly) apps intersect draft.allowedApps else apps - draft.blockedApps }
                        OptionRow(
                            BedtimeIcons.Grid,
                            "On its home screen",
                            description = when {
                                own != null -> "${pluralApps(own.size)}, plus the phone app"
                                draft.allowsOnly -> "The apps that stay open · tap to choose"
                                else -> "Your usual home apps, minus the blocked ones · tap to choose"
                            },
                            enabled = editable,
                            onClick = onPickHome,
                        ) {
                            own?.let { AppIconStack(it.sorted(), appLabel) }
                            Chevron()
                        }
                    }

                    SectionLabel("Notifications")
                    StartFrom(Hush.entries.map { it.label }, Hush.of(draft)?.ordinal, editable) { i -> onDraftChange(Hush.entries[i].applied(draft)) }
                    Text("Who can ring", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                    SegmentedChoice(
                        options = listOf("Everyone", "Priority", "No one"),
                        selected = draft.dnd.ordinal,
                        onSelect = { i ->
                            val dnd = DndMode.entries[i]
                            // With everyone ringing, nothing is silenced to keep out of sight.
                            onDraftChange(draft.copy(dnd = dnd, hideNotifications = draft.hideNotifications && dnd != DndMode.OFF))
                        },
                        enabled = editable,
                    )
                    Text(
                        when (draft.dnd) {
                            DndMode.OFF -> "Calls and notifications as usual."
                            DndMode.PRIORITY -> "Only your priority contacts and apps make a sound. Music, videos and alarms still play."
                            DndMode.SILENCE -> "Nothing rings or buzzes. Music, videos and alarms still play."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    AnimatedVisibility(draft.dnd != DndMode.OFF) {
                        Column {
                            Text("What's silenced", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                            SegmentedChoice(
                                options = listOf("Still shows", "Out of sight"),
                                selected = if (draft.hideNotifications) 1 else 0,
                                onSelect = { onDraftChange(draft.copy(hideNotifications = it == 1)) },
                                enabled = editable,
                            )
                            Text(
                                if (draft.hideNotifications) "No banners or icons. They all come back when it ends." else "Silent, but still there to look at.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    Text("On refuge's lock screen", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                    SegmentedChoice(
                        options = listOf("As usual", "Only these", "None"),
                        selected = draft.lockNotes.ordinal,
                        onSelect = { onDraftChange(draft.copy(lockNotes = LockNotes.entries[it])) },
                        enabled = editable,
                    )
                    AnimatedVisibility(draft.lockNotes == LockNotes.OWN) {
                        Column {
                            OptionRow(
                                LineIcons.Notifications,
                                "From these apps",
                                description = if (draft.lockNoteApps.isEmpty()) "None yet" else pluralApps(draft.lockNoteApps.size),
                                enabled = editable,
                                onClick = onPickNoteApps,
                            ) { Chevron() }
                            OptionRow(
                                LineIcons.Person,
                                "And these people",
                                description = if (draft.lockNotePeople.isEmpty()) "Nobody yet" else draft.lockNotePeople.sorted().joinToString(", "),
                                enabled = editable,
                                onClick = onPickNotePeople,
                            ) { Chevron() }
                            if (circles.isNotEmpty()) {
                                Text("And these circles", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    circles.forEach { circle ->
                                        val on = circle.id in draft.lockNoteCircles
                                        QuickChip(circle.name, on, editable) {
                                            onDraftChange(draft.copy(lockNoteCircles = if (on) draft.lockNoteCircles - circle.id else draft.lockNoteCircles + circle.id))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        when (draft.lockNotes) {
                            LockNotes.USUAL -> "The apps and circles you chose for the lock screen."
                            LockNotes.OWN -> "Show only these while it runs."
                            LockNotes.NONE -> "Nothing on refuge's lock screen while it runs."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    AnimatedVisibility(draft.dnd != DndMode.OFF && !dndAvailable) {
                        Callout(
                            title = "Needs do not disturb access",
                            kind = CalloutKind.INFO,
                            body = "So refuge can quiet your phone while this runs. Android's page for it opens; come back when it's on.",
                            actionLabel = "Allow",
                            // Straight to Android's page for it, not to setup; back here, the note goes once it's on.
                            onAction = { runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                // ---------------------------------------------------------------- leaving early
                FoldSection(
                    title = "Leaving early",
                    icon = LineIcons.Lock,
                    summary = leavingSummary(draft, newPassword.isNotBlank()),
                    open = open == SECTION_LEAVING,
                    onToggle = { toggle(SECTION_LEAVING) },
                ) {
                    SectionLabel("How leaving early works")
                    StartFrom(Strictness.entries.map { it.label }, Strictness.of(unlock)?.ordinal, editable) { i ->
                        onDraftChange(draft.copy(unlock = Strictness.entries[i].applied(unlock)))
                    }
                    Spacer(Modifier.height(6.dp))
                    UnlockStepsEditor(unlock, { u -> onDraftChange(draft.copy(unlock = u)) }, editable, newPassword, onNewPasswordChange)
                    SectionLabel("What unlocking gets you")
                    SegmentedChoice(
                        // Three to a row, so the words are short; the line below says each in full.
                        options = listOf(if (isBlock) "End it" else "End today", "Set break", "You choose"),
                        selected = draft.unlockAction.mode.ordinal,
                        onSelect = { onDraftChange(draft.copy(unlockAction = draft.unlockAction.copy(mode = UnlockMode.entries[it]))) },
                        enabled = editable,
                    )
                    Text(
                        when (draft.unlockAction.mode) {
                            UnlockMode.END_SESSION -> if (isBlock) "The block stops there." else "The schedule stays off until its next start."
                            UnlockMode.PAUSE -> "It switches itself back on after your break."
                            UnlockMode.CHOOSE ->
                                "When you leave early, choose for how long: a few minutes, or the rest of " +
                                    (if (isBlock) "the block." else "the session.") + " The steps are the same either way."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    )
                    AnimatedVisibility(draft.unlockAction.mode == UnlockMode.PAUSE) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("How long the break lasts", style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.weight(1f))
                            NumberStepper(
                                draft.unlockAction.pauseMinutes,
                                { v -> onDraftChange(draft.copy(unlockAction = draft.unlockAction.copy(pauseMinutes = v))) },
                                1..240,
                                suffix = " min",
                                enabled = editable,
                                presets = listOf(5, 10, 15, 20, 30, 45, 60),
                                title = "break length",
                            )
                        }
                    }
                    AnimatedVisibility(draft.unlockAction.mode == UnlockMode.PAUSE) {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("How do you feel now?", style = MaterialTheme.typography.bodyMedium, color = c.textNormal)
                                Text("Your moods to tap, once the break is over", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                            }
                            ObsidianToggle(draft.moodAfterUnlock, { on -> onDraftChange(draft.copy(moodAfterUnlock = on)) })
                        }
                    }
                }

                // ---------------------------------------------------------------- more options
                FoldSection(
                    title = "More options",
                    icon = LineIcons.Settings,
                    summary = moreSummary(
                        draft,
                        draft.editWindow?.let { "${formatMinuteOfDay(context, it.startMinute)}–${formatMinuteOfDay(context, it.endMinute)}" },
                    ),
                    open = open == SECTION_MORE,
                    onToggle = { toggle(SECTION_MORE) },
                ) {
                    MessageChoiceRow(
                        "What the cover says",
                        draft.message,
                        { onDraftChange(draft.copy(message = it)) },
                        enabled = editable,
                    )
                    // Switching it off asks first: some apps won't open while refuge watches, and this is the way to let them.
                    var confirmNoBreak by remember { mutableStateOf(false) }
                    if (confirmNoBreak) {
                        AlertDialog(
                            onDismissRequest = { confirmNoBreak = false },
                            containerColor = c.bgSecondary,
                            title = { Text("Keep the emergency break?") },
                            text = {
                                Text(
                                    "Some apps, banking ones especially, may ask you to switch digital refuge off before they'll open, for security reasons. " +
                                        "The emergency break lets you do that for a minute without unlocking. Without it, the only way is the steps.",
                                    color = c.textMuted,
                                )
                            },
                            confirmButton = { TextButton(onClick = { confirmNoBreak = false }) { Text("Keep it on", color = c.accentText, fontWeight = FontWeight.SemiBold) } },
                            dismissButton = {
                                TextButton(onClick = {
                                    confirmNoBreak = false
                                    onDraftChange(draft.copy(pauseEnabled = false))
                                }) { Text("Turn it off", color = c.textMuted) }
                            },
                        )
                    }
                    OptionRow(
                        BedtimeIcons.Hourglass,
                        "Emergency break",
                        description = "A minute with no steps, for what can't wait",
                        enabled = editable,
                    ) {
                        ObsidianToggle(
                            draft.pauseEnabled,
                            { on -> if (on) onDraftChange(draft.copy(pauseEnabled = true)) else confirmNoBreak = true },
                            enabled = editable,
                        )
                    }
                    AnimatedVisibility(draft.pauseEnabled) {
                        SubOptionRow("How long it lasts") {
                            NumberStepper(
                                draft.breakMinutes,
                                { v -> onDraftChange(draft.copy(breakMinutes = v)) },
                                1..60,
                                suffix = " min",
                                enabled = editable,
                                presets = listOf(1, 2, 3, 5, 10),
                                title = "emergency break",
                            )
                        }
                    }
                    OptionRow(LineIcons.Info, "Journal after each unlock", description = "While it runs, asks why you unlocked and how you feel. One tap to skip", enabled = editable) {
                        ObsidianToggle(draft.askWhy, { on -> onDraftChange(draft.copy(askWhy = on)) }, enabled = editable)
                    }
                    AnimatedVisibility(draft.askWhy) {
                        SubOptionRow("Words, at least") {
                            NumberStepper(
                                draft.askWhyWords,
                                { v -> onDraftChange(draft.copy(askWhyWords = v)) },
                                0..300,
                                step = 5,
                                enabled = editable,
                                presets = listOf(0, 10, 20, 30, 50),
                                title = "words",
                                format = { if (it == 0) "none" else "$it" },
                            )
                        }
                    }

                    SectionLabel("Its own widgets")
                    var lock by rememberSaveable { mutableStateOf(false) }
                    SegmentedChoice(options = listOf("Home screen", "Lock screen"), selected = if (lock) 1 else 0, onSelect = { lock = it == 1 })
                    val ownWidgets = if (lock) draft.lockModules else draft.homeModules
                    fun setOwn(list: List<ModuleChoice>?) = onDraftChange(if (lock) draft.copy(lockModules = list) else draft.copy(homeModules = list))
                    Spacer(Modifier.height(10.dp))
                    SegmentedChoice(
                        options = listOf("As usual", "Its own"),
                        selected = if (ownWidgets == null) 0 else 1,
                        onSelect = { setOwn(if (it == 0) null else ownWidgets ?: if (lock) usualLock else usualHome) },
                        enabled = editable,
                    )
                    Text(
                        if (ownWidgets == null) {
                            "While it runs, the ${if (lock) "lock screen" else "quiet home screen"} shows your usual widgets."
                        } else {
                            "While it runs, these instead, in this order. If another session with its own starts later, its own win."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                    if (ownWidgets != null) ModuleListEditor(ownWidgets, enabled = editable, onChange = { setOwn(it) })

                    SectionLabel("Changing it")
                    // Whether this page itself can be changed: after leaving early, and at what hours.
                    OptionRow(
                        LineIcons.Lock,
                        "Keep this shut after leaving early",
                        description = "If you leave early, it stays blocked until it would have ended",
                        enabled = editable,
                    ) {
                        ObsidianToggle(
                            !draft.editAfterUnlock,
                            { on -> onDraftChange(draft.copy(editAfterUnlock = !on)) },
                            enabled = editable,
                        )
                    }
                    if (!isBlock) {
                        OptionRow(
                            LineIcons.Lock,
                            "Changeable only at certain hours",
                            description = "Outside them it can't be edited, switched off or deleted.",
                            enabled = editable,
                        ) {
                            ObsidianToggle(
                                draft.editWindow != null,
                                { on -> onDraftChange(draft.copy(editWindow = if (on) EditWindow() else null)) },
                                enabled = editable,
                            )
                        }
                        AnimatedVisibility(draft.editWindow != null) {
                            val window = draft.editWindow ?: EditWindow()
                            Column(Modifier.padding(top = 8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    TimeTile(
                                        "From",
                                        formatMinuteOfDay(context, window.startMinute),
                                        Modifier.weight(1f),
                                        enabled = editable,
                                        onClick = onEditWindowStart,
                                    )
                                    TimeTile(
                                        "Until",
                                        formatMinuteOfDay(context, window.endMinute),
                                        Modifier.weight(1f),
                                        caption = if (window.endMinute <= window.startMinute) "next day" else null,
                                        enabled = editable,
                                        onClick = onEditWindowEnd,
                                    )
                                }
                                Text(
                                    "Outside these hours you can't edit, turn off or delete this schedule.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        }
                    }
                }

                if (!isNew) {
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TextButton(onClick = onDuplicate, enabled = canDuplicate) {
                            Text(
                                if (isBlock) "Duplicate block" else "Duplicate schedule",
                                color = if (canDuplicate) c.accentText else c.textFaint,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        if (editable) {
                            TextButton(onClick = onDelete) {
                                Text(if (isBlock) "Delete block" else "Delete schedule", color = c.red, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * The top of an editor: the back arrow, the name (tap to rename), an optional ⓘ, and under them on
 * the home screen's fade whatever the thing being edited is mostly about.
 */
@Composable
internal fun EditorHeader(
    name: String,
    placeholder: String,
    editable: Boolean,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onInfo: (() -> Unit)? = null,
    /** Its mark, tapped to choose another; none for limits. */
    icon: ImageVector? = null,
    onIcon: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Obsidian.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(c.fade, c.bgPrimary)))
            .statusBarsPadding()
            .padding(horizontal = PageGutter)
            .padding(top = 26.dp, bottom = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                LineIcons.ArrowBack,
                contentDescription = "Back",
                tint = c.textMuted,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(4.dp).size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = "its mark",
                    tint = c.accent,
                    modifier = Modifier.clip(CircleShape).clickable(enabled = editable && onIcon != null) { onIcon?.invoke() }.padding(4.dp).size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = editable, onClickLabel = "rename", onClick = onRename)
                    .padding(vertical = 4.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name.ifBlank { placeholder }, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = c.textNormal)
                if (editable) {
                    Spacer(Modifier.width(8.dp))
                    Icon(LineIcons.Create, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(15.dp))
                }
            }
            if (onInfo != null) {
                Icon(
                    LineIcons.Info,
                    contentDescription = "How it works",
                    tint = c.textMuted,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onInfo).padding(4.dp).size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        content()
    }
}

/**
 * The top of the page: the back arrow, the name, and then the thing you came to change — the hours
 * for a schedule, the length for a block — on the home screen's fade.
 */
@Composable
private fun ScheduleHeader(
    draft: Schedule,
    editable: Boolean,
    onBack: () -> Unit,
    onHowItWorks: () -> Unit,
    onRename: () -> Unit,
    onIcon: () -> Unit,
    onDraftChange: (Schedule) -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    EditorHeader(
        name = draft.name,
        placeholder = if (draft.isBlock) "name this block" else "name this schedule",
        editable = editable,
        onBack = onBack,
        onRename = onRename,
        onInfo = onHowItWorks,
        icon = ScheduleIcons.of(draft.icon),
        onIcon = onIcon,
    ) {
        if (draft.isBlock) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    formatMinutes(draft.durationMinutes.toLong()),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Light,
                    color = c.textNormal,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "you can change it each time you start the block",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
            )
            Spacer(Modifier.height(16.dp))
            NumberStepper(
                draft.durationMinutes,
                { onDraftChange(draft.copy(durationMinutes = it)) },
                5..480,
                step = 5,
                suffix = " min",
                enabled = editable,
                presets = listOf(15, 25, 30, 45, 60, 90, 120, 180),
                title = "default length",
            )
        } else {
            // A 12-hour clock adds " pm" to both ends, so the am/pm shrinks and nothing wraps.
            val big = if (is24Hour(context)) 40.sp else 34.sp
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    styledTime(formatMinuteOfDay(context, draft.startMinute), suffixSize = big * 0.5f),
                    fontSize = big,
                    fontWeight = FontWeight.Light,
                    color = c.textNormal,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = editable, onClickLabel = "change the start", onClick = onEditStart)
                        .padding(horizontal = 4.dp),
                )
                Text(" \u2192 ", fontSize = 24.sp, color = c.textFaint, modifier = Modifier.padding(bottom = 5.dp))
                Text(
                    styledTime(formatMinuteOfDay(context, draft.endMinute), suffixSize = big * 0.5f),
                    fontSize = big,
                    fontWeight = FontWeight.Light,
                    color = c.textNormal,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = editable, onClickLabel = "change the end", onClick = onEditEnd)
                        .padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${formatDays(draft.days)} · ${formatMinutes(scheduleMinutes(draft).toLong())} each time" +
                    if (draft.endMinute <= draft.startMinute) " · ends next day" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
            )
            Spacer(Modifier.height(16.dp))
            DaySelector(draft.days, onChange = { onDraftChange(draft.copy(days = it)) }, enabled = editable)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickChip("Every day", draft.days.size == 7, editable) { onDraftChange(draft.copy(days = (1..7).toSet())) }
                QuickChip("Weekdays", draft.days == (1..5).toSet(), editable) { onDraftChange(draft.copy(days = (1..5).toSet())) }
                QuickChip("Weekends", draft.days == setOf(6, 7), editable) { onDraftChange(draft.copy(days = setOf(6, 7))) }
            }
        }
    }
}

/** A heading that opens where it stands, carrying its section's whole answer while shut. */
@Composable
internal fun FoldSection(
    title: String,
    summary: String,
    open: Boolean,
    onToggle: () -> Unit,
    note: String? = null,
    /** A small tile before the title, so each section can be found by its shape as well as its name. */
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Obsidian.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle)
                .heightIn(min = 64.dp)
                .padding(vertical = 10.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                IconBadge(icon, size = 36.dp)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (open) c.accentText else c.textNormal,
                )
                Spacer(Modifier.height(2.dp))
                Text(summary, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
            Icon(
                if (open) LineIcons.KeyboardArrowUp else LineIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 2.dp, bottom = 10.dp)) {
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                content()
            }
        }
        HorizontalDivider(color = c.border.copy(alpha = if (open) 0f else 0.5f))
    }
}

/** Renaming, kept off the page itself: it is read far more often than it is changed. */
@Composable
internal fun RenameDialog(name: String, title: String, placeholder: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val c = Obsidian.colors
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text(title) },
        text = {
            ObsidianTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = placeholder,
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(text) }) { Text("Done", color = c.accentText, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
    )
}

/** Start/end time: Android's clock dial (hour first, then minutes), following the phone's 12/24-hour setting. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimePickerDialog(title: String, initialMinute: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initialMinute / 60, initialMinute % 60, is24Hour(context))
    Dialog(onDismissRequest = onDismiss) {
        TimeDialContent(title, state, onDismiss, onConfirm = { onConfirm(state.hour * 60 + state.minute) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialContent(title: String, state: TimePickerState, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val c = Obsidian.colors
    Surface(shape = RoundedCornerShape(20.dp), color = c.bgSecondary) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.textNormal, modifier = Modifier.fillMaxWidth())
            LowercaseStrings {
                TimePicker(
                    state = state,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = c.bgPrimaryAlt,
                        clockDialSelectedContentColor = c.textOnAccent,
                        clockDialUnselectedContentColor = c.textNormal,
                        selectorColor = c.accentFill,
                        containerColor = c.bgSecondary,
                        periodSelectorBorderColor = c.border,
                        periodSelectorSelectedContainerColor = c.accentFill,
                        periodSelectorUnselectedContainerColor = Color.Transparent,
                        periodSelectorSelectedContentColor = c.textOnAccent,
                        periodSelectorUnselectedContentColor = c.textMuted,
                        timeSelectorSelectedContainerColor = c.accentFill,
                        timeSelectorUnselectedContainerColor = c.bgPrimaryAlt,
                        timeSelectorSelectedContentColor = c.textOnAccent,
                        timeSelectorUnselectedContentColor = c.textNormal,
                    ),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("cancel", color = c.textMuted) }
                TextButton(onClick = onConfirm) {
                    Text("done", color = c.accentText, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** "Start from": chips that fill in what's below them, which stays yours to change; [chosen] lit while it still matches. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun StartFrom(labels: List<String>, chosen: Int?, enabled: Boolean, onPick: (Int) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Start from", style = MaterialTheme.typography.bodySmall, color = Obsidian.colors.textMuted, modifier = Modifier.align(Alignment.CenterVertically))
        labels.forEachIndexed { i, label -> QuickChip(label, chosen == i, enabled) { onPick(i) } }
    }
}
