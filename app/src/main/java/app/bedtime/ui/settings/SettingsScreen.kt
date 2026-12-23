package app.bedtime.ui.settings

import app.bedtime.ui.components.CardRadius
import app.bedtime.ui.components.LineIcons
import androidx.compose.runtime.LaunchedEffect

import androidx.compose.ui.focus.focusRequester

import androidx.compose.ui.focus.FocusRequester

import androidx.compose.material.icons.filled.DateRange

import app.bedtime.data.FolderIndex

import app.bedtime.data.AutoBackup

import androidx.compose.runtime.produceState

import android.content.Intent

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.Routes
import app.bedtime.data.AppSettings
import app.bedtime.data.Backup
import app.bedtime.data.BackupSeal
import app.bedtime.data.HomeStyle
import app.bedtime.data.Repository
import app.bedtime.data.Schedule
import app.bedtime.service.HomeRole
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.components.Chevron
import app.bedtime.ui.components.ObsidianToggle
import app.bedtime.ui.components.ObsidianTopBar
import app.bedtime.ui.components.OptionRow
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.components.SectionLabel
import app.bedtime.ui.components.Text
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.setup.SetupSteps
import app.bedtime.ui.theme.Obsidian
import app.bedtime.ui.widget.BlockWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The consolidated settings hubs (Option B): each groups related screens into clearly labeled cards,
 * while Notes, Microjournal and Habits stay one tap away on the first page.
 */
enum class SettingsPlace(val route: String, val title: String, val intro: String) {
    START(Routes.SETTINGS_START, "Get started", "Give refuge what it needs, set it up again, see how sessions work, and discover what else it does."),
    FOCUS(Routes.SETTINGS_FOCUS, "Focus & apps", "Your distracting apps, app groups, staying blocked during sessions, cover messages and check-ins."),
    SCREENS(Routes.SETTINGS_HOME, "Screens & search", "Refuge's home screen, lock screen, look, widgets, gestures, the app list and search."),
    ABOUT(Routes.SETTINGS_ABOUT, "Shortcuts & backup", "Start a block from a widget or tile, back up your settings and history, see credits, and check recent problems."),
    ;

    companion object {
        /** Resolves current and legacy hub routes to their consolidated [SettingsPlace]. */
        fun forRoute(route: String): SettingsPlace? = when (route) {
            Routes.SETTINGS_START -> START
            Routes.SETTINGS_FOCUS, Routes.SETTINGS_APPS -> FOCUS
            Routes.SETTINGS_HOME, Routes.SETTINGS_LOCK -> SCREENS
            Routes.SETTINGS_ABOUT, Routes.SETTINGS_SHORTCUTS -> ABOUT
            else -> null
        }
    }
}

@Composable
fun SettingsScreen(place: SettingsPlace? = null, onBack: (() -> Unit)? = null, onOpen: (String) -> Unit, searching: Boolean = false) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val schedules by repo.schedules.collectAsStateWithLifecycle(initialValue = emptyList())
    val engineState by app.bedtime.engine.Engine.state(context).collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    val canPinWidget = remember { BlockWidget.canPin(context) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    /** A sealed backup being imported, waiting for its passphrase. */
    var sealedImport by remember { mutableStateOf<String?>(null) }
    var askingFolder by remember { mutableStateOf(false) }
    var choosingPassphrase by remember { mutableStateOf(false) }
    val backupKey by repo.backupKey.collectAsStateWithLifecycle(initialValue = null)

    fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    fun style(change: (HomeStyle) -> HomeStyle) {
        scope.launch { repo.updateSettings { it.copy(homeStyle = change(it.homeStyle)) } }
    }

    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = repo.backupText()
                        checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(text.toByteArray()) }
                    }.isSuccess
                }
                say(if (saved) "settings saved to the file" else "couldn't write that file")
            }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }
    fun backUpNow() {
        scope.launch { say(if (AutoBackup.write(context)) "backed up" else "couldn't write to that folder; choose it again") }
    }
    // The weekly backup's folder: kept for good, then the first one is written straight away.
    val pickBackupFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val kept = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        if (!kept) {
            say("that folder can't be written to from here")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            repo.updateSettings { it.copy(backupFolder = uri.toString(), lastBackupAt = 0L) }
            backUpNow()
        }
    }
    suspend fun restoreFrom(raw: String?) {
        if (app.bedtime.engine.Engine.state(context).value?.isActive == true) {
            say("can't import settings while a session runs")
            return
        }
        val backup = raw?.let(Backup::decode)
        if (backup == null) {
            say("that file isn't a digital refuge backup")
        } else {
            val restored = repo.restore(backup)
            HomeRole.setOffered(context, restored.homeScreen)
            app.bedtime.service.SessionAlarms.schedule(context)
            app.bedtime.service.RainAlarm.schedule(context, restored.homeStyle)
            app.bedtime.service.NoteReminders.schedule(context, repo.notes.first())
            BlockWidget.updateAll(context)
            app.bedtime.engine.Engine.refresh()
            say("settings restored")
        }
    }
    if (askingFolder) {
        BackupFolderWarning(
            sealed = backupKey != null,
            journal = settings.backupJournal,
            onChoose = {
                askingFolder = false
                pickBackupFolder.launch(null)
            },
            onDismiss = { askingFolder = false },
        )
    }
    if (choosingPassphrase) {
        BackupPassphraseDialog(
            sealed = backupKey != null,
            onSet = { passphrase ->
                val key = withContext(Dispatchers.Default) { BackupSeal.key(passphrase) }
                choosingPassphrase = false
                scope.launch {
                    repo.setBackupKey(key)
                    say("backups sealed")
                    // This week's file again, sealed, if there's a folder to write it to.
                    if (settings.backupFolder?.let { AutoBackup.canWrite(context, it) } == true) backUpNow()
                }
            },
            onRemove = {
                choosingPassphrase = false
                scope.launch {
                    repo.setBackupKey(null)
                    say("backups are plain text again")
                }
            },
            onDismiss = { choosingPassphrase = false },
        )
    }
    sealedImport?.let { raw ->
        OpenSealedBackupDialog(
            onOpen = { passphrase ->
                val json = withContext(Dispatchers.Default) { BackupSeal.open(raw, passphrase) }
                if (json != null) {
                    sealedImport = null
                    scope.launch { restoreFrom(json) }
                }
                json != null
            },
            onDismiss = { sealedImport = null },
        )
    }
    val backupFolderName by produceState<String?>(null, settings.backupFolder) {
        value = settings.backupFolder?.let { withContext(Dispatchers.IO) { FolderIndex.folderName(context, Uri.parse(it)) } }
    }

    pendingImport?.let { uri ->
        val c = Obsidian.colors
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Import settings?", color = c.textNormal) },
            text = {
                Text(
                    "This replaces your schedules, blocks, limits and settings with the ones in the file.",
                    color = c.textMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        val raw = withContext(Dispatchers.IO) {
                            runCatching { checkNotNull(context.contentResolver.openInputStream(uri)).use { Backup.readText(it) } }.getOrNull()
                        }
                        if (raw != null && BackupSeal.isSealed(raw)) sealedImport = raw else restoreFrom(raw)
                    }
                }) { Text("Replace", color = c.accentText, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel", color = c.textMuted) } },
            containerColor = c.bgSecondary,
        )
    }
    // Permissions and the home app can change on Android's own pages, so they're read again on each return.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val missing = remember(resumes, schedules, settings.fullScreenReminder, settings.offCoverMinutes) {
        SetupSteps.missing(context, SetupSteps.needsDnd(schedules), SetupSteps.needsOverlay(settings))
    }
    val stepsLeft = missing.size
    val isDefaultHome = remember(resumes) { HomeRole.isDefault(context) }
    val backupWritable = remember(resumes, settings.backupFolder) { settings.backupFolder?.let { AutoBackup.canWrite(context, it) } ?: false }

    SettingsContent(
        searching = searching,
        place = place,
        settings = settings,
        blocks = schedules.filter { it.isBlock },
        schedules = schedules,
        onChange = { change -> scope.launch { repo.updateSettings(change) } },
        inSession = engineState?.isActive == true,
        setupStepsLeft = stepsLeft,
        nextStep = missing.firstOrNull(),
        onNeedOverlay = {
            // Switching a full screen on asks for what it needs right there, not in setup.
            if (!android.provider.Settings.canDrawOverlays(context)) {
                runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        },
        isDefaultHome = isDefaultHome,
        version = version,
        canPinWidget = canPinWidget,
        onBack = onBack,
        onOpen = onOpen,
        onNudge = { m -> scope.launch { repo.updateSettings { it.copy(runNudgeMinutes = m) } } },
        onWorth = { m -> scope.launch { repo.updateSettings { it.copy(worthMinutes = m) } } },
        onOffCover = { m ->
            scope.launch { repo.updateSettings { it.copy(offCoverMinutes = m) } }
            app.bedtime.service.OffCover.settingChanged(context, m)
        },
        onLockScreen = { on -> style { it.copy(lockScreen = on) } },
        onLockAlways = { on -> style { it.copy(lockAlways = on) } },
        onLockRequireLogo = { on -> style { it.copy(lockRequireLogo = on) } },
        onTileBlock = { id -> scope.launch { repo.updateSettings { it.copy(tileBlockId = id) } } },
        onAddWidget = { block -> BlockWidget.requestPin(context, block) },
        onExport = { exportFile.launch("digital-refuge-${LocalDate.now()}.json") },
        onImport = { pickFile.launch(arrayOf("application/json", "text/plain", "*/*")) },
        backupFolderName = backupFolderName,
        backupWritable = backupWritable,
        onWeeklyBackup = { on ->
            if (on) {
                askingFolder = true
            } else {
                settings.backupFolder?.let { old ->
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                }
                scope.launch { repo.updateSettings { it.copy(backupFolder = null) } }
            }
        },
        onChooseBackupFolder = { askingFolder = true },
        onBackUpNow = ::backUpNow,
        backupSealed = backupKey != null,
        onBackupPassphrase = { choosingPassphrase = true },
        onBackupJournal = { on -> scope.launch { repo.updateSettings { it.copy(backupJournal = on) } } },
    )
}

@Composable
internal fun SettingsContent(
    place: SettingsPlace?,
    /** Opened from a page's search icon: only the search, ready to type in. */
    searching: Boolean = false,
    settings: AppSettings,
    blocks: List<Schedule>,
    /** Every schedule and block, for what each used to set alone. */
    schedules: List<Schedule> = emptyList(),
    onChange: ((AppSettings) -> AppSettings) -> Unit = {},
    /** A session running now: what guards every session can't be changed until it's over. */
    inSession: Boolean = false,
    setupStepsLeft: Int,
    /** What the first step left is for, said beside the count. */
    nextStep: String? = null,
    onNeedOverlay: () -> Unit = {},
    isDefaultHome: Boolean = false,
    version: String = "0.9.20",
    canPinWidget: Boolean = true,
    onBack: (() -> Unit)? = null,
    onOpen: (String) -> Unit = {},
    onLockScreen: (Boolean) -> Unit = {},
    onLockAlways: (Boolean) -> Unit = {},
    onLockRequireLogo: (Boolean) -> Unit = {},
    onTileBlock: (String) -> Unit = {},
    onAddWidget: (Schedule) -> Unit = {},
    onExport: () -> Unit = {},
    onImport: () -> Unit = {},
    /** The weekly backup's folder by name, and whether it can still be written to. */
    backupFolderName: String? = null,
    backupWritable: Boolean = false,
    onWeeklyBackup: (Boolean) -> Unit = {},
    onChooseBackupFolder: () -> Unit = {},
    onBackUpNow: () -> Unit = {},
    /** Whether backups and exports are sealed with a passphrase. */
    backupSealed: Boolean = false,
    onBackupPassphrase: () -> Unit = {},
    onBackupJournal: (Boolean) -> Unit = {},
    /** Minutes in a row on the phone before a nudge, or null for none. */
    onNudge: (Int?) -> Unit = {},
    /** Minutes in a distracting app before "was it worth it?", or null for never. */
    onWorth: (Int?) -> Unit = {},
    /** Minutes blocking may stay off outside a session before a full screen, or null for never. */
    onOffCover: (Int?) -> Unit = {},
) {
    val c = Obsidian.colors
    var query by rememberSaveable { mutableStateOf("") }
    var choosingNudge by remember { mutableStateOf(false) }
    if (choosingNudge) {
        MinutesDialog(
            "A nudge after time in a row",
            "After a long stretch on the phone, a full screen asks if you still want to be on it. Never during a call.",
            listOf(null, 5, 10, 15, 20, 30, 45),
            settings.runNudgeMinutes,
            onDismiss = { choosingNudge = false },
        ) {
            choosingNudge = false
            onNudge(it)
        }
    }
    var choosingWorth by remember { mutableStateOf(false) }
    if (choosingWorth) {
        MinutesDialog(
            "Was it worth it?",
            "After a while in one of your distracting apps, a small sheet asks if the time was worth it, once the app is left: once a day for each app, three times a day at most. The nudge after time in a row asks it too. The answers show beside the apps in insights.",
            listOf(null, 5, 10, 15, 30),
            settings.worthMinutes,
            onDismiss = { choosingWorth = false },
        ) {
            choosingWorth = false
            onWorth(it)
        }
    }
    var choosingOffCover by remember { mutableStateOf(false) }
    if (choosingOffCover) {
        MinutesDialog(
            "When blocking stays off",
            "If blocking stays switched off outside a session, a full screen asks you to switch it back on. Later asks again after the same time.",
            listOf(null, 1, 5, 10, 15, 30),
            settings.offCoverMinutes,
            onDismiss = { choosingOffCover = false },
        ) {
            choosingOffCover = false
            onOffCover(it)
        }
    }
    val backup = BackupRows(backupFolderName, backupWritable, onWeeklyBackup, onChooseBackupFolder, onBackUpNow, backupSealed, onBackupPassphrase, onBackupJournal)
    val entries = settingsEntries(settings, setupStepsLeft, nextStep, onNeedOverlay, isDefaultHome, onOpen, onLockScreen, onLockAlways, onLockRequireLogo, onExport, onImport, backup, onChooseNudge = { choosingNudge = true }, onChooseWorth = { choosingWorth = true }, onChooseOffCover = { choosingOffCover = true }, schedules = schedules, onChange = onChange, inSession = inSession)
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            ObsidianTopBar(
                place?.title ?: if (searching) "Find a setting" else "settings",
                onBack = onBack,
                subtitle = if (place == null && !searching) "set up once, then left alone" else null,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = PageGutter)) {
                if (place == null) {
                    SettingsSearch(query, { query = it }, focus = searching)
                    if (query.isNotBlank()) {
                        // Anything on any page, by its name or a word in it.
                        val found = entries.filter { it.matches(query) }
                        Spacer(Modifier.height(8.dp))
                        if (found.isEmpty()) {
                            Text("No setting with that name.", style = MaterialTheme.typography.bodyMedium, color = c.textFaint, modifier = Modifier.padding(vertical = 12.dp))
                        }
                        Rows(found)
                    } else if (!searching) {
                        val first = entries.filter { it.place == null && !it.searchOnly }
                        Spacer(Modifier.height(4.dp))
                        // Not a preference but a health check: the one row that can be wrong, so it sits alone.
                        Rows(first.take(1))
                        Spacer(Modifier.height(14.dp))
                        Rows(first.drop(1).filter { it.group == 1 })
                        val writingAndHabits = first.filter { it.group == 2 }
                        if (writingAndHabits.isNotEmpty()) {
                            SectionLabel("Writing & habits", Modifier.padding(start = 2.dp))
                            Rows(writingAndHabits)
                        }
                        Spacer(Modifier.height(14.dp))
                        Rows(first.filter { it.group == 3 })
                        Footer(version)
                    }
                } else {
                    Text(place.intro, style = MaterialTheme.typography.bodyMedium, color = c.textMuted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                    if (place == SettingsPlace.ABOUT) {
                        Shortcuts(blocks, settings.tileBlockId, canPinWidget, onTileBlock, onAddWidget)
                    }
                    val pageEntries = entries.filter { it.place == place && !it.searchOnly }
                    if (pageEntries.any { it.section != null }) {
                        pageEntries.groupBy { it.section }.forEach { (section, group) ->
                            section?.let { SectionLabel(it, Modifier.padding(start = 2.dp)) }
                            Rows(group)
                        }
                    } else {
                        Rows(pageEntries)
                    }
                    if (place == SettingsPlace.ABOUT) Footer(version)
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

/** A number of minutes to choose from [choices], or off (null): for the nudge and the cover when blocking stays off. */
@Composable
private fun MinutesDialog(title: String, body: String, choices: List<Int?>, current: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    val c = Obsidian.colors
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text(title, color = c.textNormal) },
        text = {
            Column {
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                choices.forEach { m ->
                    Text(
                        m?.let { "$it min" } ?: "Off",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (m == current) c.accentText else c.textNormal,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onPick(m) }.padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
    )
}

@Composable
private fun Rows(rows: List<Entry>) {
    if (rows.isEmpty()) return
    // A group's rows share one rounded surface, so each group reads as one thing.
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(CardRadius)).background(Obsidian.colors.bgSecondary)
            .padding(horizontal = 14.dp, vertical = 2.dp),
    ) {
        rows.forEachIndexed { i, e -> SettingsRow(e.icon, e.title, e.description, onClick = e.onClick, trailing = e.trailing ?: { Chevron() }, last = i == rows.lastIndex) }
    }
}

@Composable
private fun Footer(version: String) {
    Spacer(Modifier.height(18.dp))
    Text(
        "digital refuge $version · everything stays on this phone",
        style = MaterialTheme.typography.bodySmall,
        color = Obsidian.colors.textFaint,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp),
    )
    // Where refuge's code and releases live; a tap opens it in the browser.
    val context = LocalContext.current
    Text(
        "github.com/giorgioparlato/digital-refuge ›",
        style = MaterialTheme.typography.bodySmall,
        color = Obsidian.colors.textFaint,
        modifier = Modifier
            .clickable(onClickLabel = "open on github") {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/giorgioparlato/digital-refuge")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            .padding(start = 2.dp, top = 4.dp, bottom = 4.dp),
    )
    Text(
        "buy the creator a coffee ›",
        style = MaterialTheme.typography.bodySmall,
        color = Obsidian.colors.textFaint,
        modifier = Modifier
            .clickable(onClickLabel = "buy the creator a coffee") {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ko-fi.com/giorgiop")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            .padding(start = 2.dp, top = 4.dp, bottom = 4.dp),
    )
}

/**
 * Every setting, each in the one place it lives ([Entry.place]; null is the first page). The first
 * page lists its own rows, permissions first; each place's page lists its rows; the search looks
 * through all of them.
 */
private fun settingsEntries(
    s: AppSettings,
    stepsLeft: Int,
    nextStep: String?,
    onNeedOverlay: () -> Unit,
    isDefaultHome: Boolean,
    onOpen: (String) -> Unit,
    onLockScreen: (Boolean) -> Unit,
    onLockAlways: (Boolean) -> Unit,
    onLockRequireLogo: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    backup: BackupRows,
    onChooseNudge: () -> Unit = {},
    onChooseWorth: () -> Unit = {},
    onChooseOffCover: () -> Unit = {},
    schedules: List<Schedule> = emptyList(),
    onChange: ((AppSettings) -> AppSettings) -> Unit = {},
    inSession: Boolean = false,
): List<Entry> {
    val style = s.homeStyle
    fun go(route: String): () -> Unit = { onOpen(route) }
    return buildList {
        // ---------------------------------------------------------------- the first page
        val steps = when (stepsLeft) {
            0 -> "All set"
            1 -> "1 step left" + (nextStep?.let { " · $it" } ?: "")
            else -> "$stepsLeft steps left"
        }
        // Alone at the top: the one row that can be wrong, so its steps left show here too.
        add(Entry(null, LineIcons.Build, "Get started", "$steps · choose features · set up again · how it works", "get started start begin choose features modules extras", go(SettingsPlace.START.route)))

        // ---------------------------------------------------------------- get started
        val start = SettingsPlace.START
        add(
            Entry(
                start,
                LineIcons.Build,
                "Permissions & setup",
                steps,
                "permissions setup accessibility greyscale dnd do not disturb battery overlay notifications launcher",
                go(Routes.SETUP),
            ),
        )
        add(
            Entry(
                start,
                BedtimeIcons.Grid,
                "Choose features",
                app.bedtime.data.Features.summary(s),
                "choose features modules extras toggle hide show launcher lock screen notes microjournal habits voice",
                go(Routes.FEATURES),
            ),
        )
        add(Entry(start, BedtimeIcons.Leaf, "Set up again", "Go through setup again, starting from what you have now", "setup set up again intro walkthrough onboarding first run", go(Routes.WALKTHROUGH)))
        add(Entry(start, LineIcons.Info, "How it works", "What a session blocks, and how to leave early", "how it works help", go(Routes.ONBOARDING)))
        add(Entry(start, Icons.Default.Star, "Discover features", "See what refuge does, each with a short look at how it works", "discover features tour what else habits notes quick notes voice obsidian widgets search dictionary home screen lock screen insights", go(Routes.DISCOVER)))

        val launcherOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.LAUNCHER)
        val lockOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.LOCK_SCREEN)
        val notesOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.NOTES)
        val journalOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.JOURNAL)
        val habitsOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.HABITS)
        val voiceOn = app.bedtime.data.Features.isOn(s, app.bedtime.data.RefugeFeature.VOICE)

        // ---------------------------------------------------------------- first page: core hubs (group 1)
        val focusSummary = buildList {
            if (s.distractingApps.isNotEmpty()) add("${s.distractingApps.size} distracting")
            if (s.groups.isNotEmpty()) add(if (s.groups.size == 1) "1 group" else "${s.groups.size} groups")
            add("covers & check-ins")
        }.joinToString(" · ")
        add(
            Entry(
                null,
                BedtimeIcons.Target,
                "Focus & apps",
                focusSummary,
                "focus apps sessions groups always available distracting check-ins checkins pause journal ask why mood moods how do you feel nudge cover",
                go(SettingsPlace.FOCUS.route),
            ),
        )
        val screensSummary = buildList {
            add(if (app.bedtime.data.Features.everydayLauncherOn(s)) "launcher on" else "minimal in sessions")
            if (lockOn) {
                add(
                    when {
                        app.bedtime.data.Features.lockScreenAlwaysOn(s) -> "lock always"
                        style.lockScreen -> "lock in sessions"
                        else -> "lock off"
                    },
                )
            }
            add(if (launcherOn) "look, widgets & search" else "look & widgets")
        }.joinToString(" · ")
        add(
            Entry(
                null,
                LineIcons.Home,
                if (launcherOn) "Screens & search" else "Screens",
                screensSummary,
                "home screen lock screen minimal launcher look widgets gestures app list search keyword contacts folders calendar dictionary",
                go(SettingsPlace.SCREENS.route),
            ),
        )

        // ---------------------------------------------------------------- first page: writing & habits (group 2 — direct 1-tap links)
        if (notesOn) {
            add(
                Entry(
                    null,
                    LineIcons.Edit,
                    "Notes",
                    if (voiceOn) "Where quick notes go · the to-do · words · voice notes" else "Where quick notes go · the to-do · words",
                    "notes note quick to-do todo obsidian daily file words" + if (voiceOn) " voice" else "",
                    go(Routes.QUICK_NOTES),
                    group = 2,
                ),
            )
        }
        if (journalOn) {
            add(Entry(null, LineIcons.DateRange, "Microjournal", if (s.journalOn) "An entry a day · prompts · moods" else "Off", "journal journalling microjournal prompts struthless vent gratitude mindset diary", go(Routes.SETTINGS_JOURNAL), group = 2))
            add(Entry(null, LineIcons.Edit, "Journal sections and prompts", "Change, delete or add your own", "journal prompts sections struthless vent obligations mindset gratitude ideation trajectory", go(Routes.JOURNAL_PROMPTS), searchOnly = true))
        }
        if (habitsOn) {
            // Habits live in insights, or a tab of their own; here too, to be found.
            add(Entry(null, LineIcons.CheckCircle, "Habits", "Your habits, habit sets, and a tab for them", "habits habit streak sets tab", go(Routes.HABITS), group = 2))
        }

        // ---------------------------------------------------------------- first page: shortcuts & backup (group 3)
        add(
            Entry(
                null,
                LineIcons.Info,
                "Shortcuts & backup",
                "Widget & tile · export & import · credits · problems",
                "shortcuts widget tile quick settings start block about backup version help credits problems",
                go(SettingsPlace.ABOUT.route),
                group = 3,
            ),
        )

        // ---------------------------------------------------------------- focus & apps
        val focus = SettingsPlace.FOCUS
        add(
            Entry(
                focus,
                BedtimeIcons.Hourglass,
                "Distracting apps",
                (if (s.distractingApps.isEmpty()) "None yet" else "${s.distractingApps.size} apps") + " · what counts as a distracted hour",
                "distraction distracting tracker hours dots",
                go(Routes.DISTRACTION),
                section = "Apps",
            ),
        )
        add(
            Entry(
                focus,
                LineIcons.Warning,
                "Always-available apps",
                when (s.alwaysAvailable.size) {
                    0 -> "None yet · like maps, rides or your authenticator"
                    1 -> "1 app, never blocked, whichever session is on"
                    else -> "${s.alwaysAvailable.size} apps, never blocked, whichever session is on"
                },
                "always available emergency maps authenticator",
                go(Routes.ALWAYS_AVAILABLE),
                section = "Apps",
            ),
        )
        add(
            Entry(
                focus,
                BedtimeIcons.Grid,
                "App groups",
                when (s.groups.size) {
                    0 -> "Pick many apps at once with one tap"
                    1 -> "1 group"
                    else -> "${s.groups.size} groups"
                },
                "groups apps",
                go(Routes.GROUPS),
                section = "Apps",
            ),
        )
        // Both guard every session, so neither can be switched off while one runs.
        val locked = " · can't be changed while a session runs".takeIf { inSession }.orEmpty()
        add(
            Entry(
                focus,
                LineIcons.Lock,
                "Cover Android's off switches",
                "During a session, blocks the Android settings that would turn refuge off or uninstall it$locked",
                "cover off switches settings uninstall accessibility guard sessions",
                trailing = { ObsidianToggle(s.coversOffSwitches(schedules), { on -> onChange { it.copy(coverOffSwitches = on) } }, enabled = !inSession) },
                section = "Staying blocked",
            ),
        )
        add(
            Entry(
                focus,
                BedtimeIcons.Contrast,
                "Full-screen reminder",
                "If blocking is turned off during a session, a full screen stays up until you turn it back on$locked",
                "full screen reminder takeover overlay switched off sessions",
                trailing = { ObsidianToggle(s.remindsFullScreen, { on -> onChange { it.copy(fullScreenReminder = on) }; if (on) onNeedOverlay() }, enabled = !inSession) },
                section = "Staying blocked",
            ),
        )
        add(
            Entry(
                focus,
                BedtimeIcons.Contrast,
                "When blocking stays off",
                s.offCoverMinutes?.let { "Outside a session, a full screen after $it min, until you switch it back on" } ?: "Off",
                "blocking off accessibility switched off cover full screen reminder outside sessions later",
                onChooseOffCover,
                section = "Staying blocked",
            ),
        )
        add(
            Entry(
                focus,
                BedtimeIcons.Block,
                "Cover messages",
                "The messages you see when opening a blocked app · ${app.bedtime.data.CoverMessages.all(s).size}",
                "cover message messages words blocked",
                go(Routes.COVER_MESSAGES),
                section = "Staying blocked",
            ),
        )
        if (journalOn) {
            add(Entry(focus, LineIcons.Info, "Journal after unlocking", whyWords(s.askOnUnlock), "why ask why unlock unlocking question journal struthless", go(Routes.WHY), section = "Check-ins"))
        }
        add(
            Entry(
                focus,
                LineIcons.Notifications,
                "A nudge after time in a row",
                s.runNudgeMinutes?.let { "A reminder after $it min on the phone without a break" } ?: "Off",
                "nudge time in a row long stretch reminder minutes break",
                onChooseNudge,
                section = "Check-ins",
            ),
        )
        add(
            Entry(
                focus,
                LineIcons.CheckCircle,
                "Was it worth it?",
                s.worthMinutes?.let { "Asked after $it min or more in a distracting app" } ?: "Off",
                "worth it worth regret time well spent distracting apps ask after",
                onChooseWorth,
                section = "Check-ins",
            ),
        )
        add(
            Entry(
                focus,
                LineIcons.Notifications,
                "A note on Sunday evening",
                "Your week, once it's over; and in insights until Monday ends",
                "week weekly note sunday look back summary notification",
                trailing = { ObsidianToggle(s.weeklyNote, { on -> onChange { it.copy(weeklyNote = on) } }) },
                section = "Check-ins",
            ),
        )
        add(
            Entry(
                focus,
                LineIcons.Info,
                "Suggestions in insights",
                "One quiet suggestion at a time from your own patterns",
                "suggestions insights nudges patterns hints recommendations",
                trailing = { ObsidianToggle(s.insightNudges, { on -> onChange { it.copy(insightNudges = on) } }) },
                section = "Check-ins",
            ),
        )
        if (journalOn) {
            add(
                Entry(
                    focus,
                    LineIcons.Info,
                    "Moods",
                    moodsWords(s),
                    "mood moods feeling feelings tag tags hungry angry lonely tired bored happy anxious how do you feel now show open folded prompts unlock",
                    go(Routes.MOODS),
                    section = "Check-ins",
                ),
            )
        }

        // ---------------------------------------------------------------- screens & search
        val screens = SettingsPlace.SCREENS
        if (launcherOn) {
            add(
                Entry(
                    screens,
                    LineIcons.Home,
                    "Everyday launcher",
                    when {
                        !s.homeScreen -> "Off · only during quiet sessions"
                        isDefaultHome -> "On · refuge is your home screen"
                        else -> "On, but not your home app yet"
                    },
                    "launcher home screen default home app everyday",
                    go(Routes.LAUNCHER),
                    section = "When to show them",
                ),
            )
        }
        if (lockOn) {
            add(
                Entry(
                    screens,
                    LineIcons.Lock,
                    "Lock screen in sessions",
                    "Show refuge's lock screen while a schedule or block runs",
                    "lock screen sessions",
                    trailing = { ObsidianToggle(style.lockScreen, onLockScreen) },
                    section = "When to show them",
                ),
            )
            val everydayLauncher = app.bedtime.data.Features.everydayLauncherOn(s)
            add(
                Entry(
                    screens,
                    LineIcons.Lock,
                    "Lock screen outside sessions",
                    if (everydayLauncher) "All the time, as your launcher's" else "Only when refuge is your launcher",
                    "lock screen always launcher",
                    trailing = { ObsidianToggle(style.lockAlways && everydayLauncher, onLockAlways, enabled = everydayLauncher) },
                    section = "When to show them",
                ),
            )
            val lockActive = style.lockScreen || (everydayLauncher && style.lockAlways)
            add(
                Entry(
                    screens,
                    BedtimeIcons.Refuge,
                    "Unlock through lock screen",
                    if (lockActive) "Pause on refuge's lock screen on wake (even after fingerprint) — tap the logo to enter" else "Switch on a lock screen above first",
                    "lock screen logo unlock friction pause fingerprint tap mark",
                    trailing = { ObsidianToggle(style.lockRequireLogo && lockActive, onLockRequireLogo, enabled = lockActive) },
                    section = "When to show them",
                ),
            )
        }
        add(
            Entry(
                screens,
                LineIcons.Edit,
                "Look",
                if (lockOn) "Colours, sizes and fonts for home and lock screen" else "Colours, sizes and fonts",
                "colour color theme background accent text font size top space look status bar logo mark arrow notes button lock screen",
                go(Routes.HOME_STYLE),
                section = "Look, widgets & gestures",
            ),
        )
        add(
            Entry(
                screens,
                BedtimeIcons.Grid,
                "Widgets",
                if (lockOn) "Choose what the home and lock screen show, and in what order" else "Choose what the home screen shows, and in what order",
                "lock screen $WIDGET_WORDS",
                go(Routes.STYLE_SHOWN),
                section = "Look, widgets & gestures",
            ),
        )
        add(
            Entry(
                screens,
                LineIcons.Refresh,
                "Gestures",
                if (lockOn) "Swipes and double taps for home and lock screen" else "Swipes and double taps on the home screen",
                "gesture gestures swipe double tap home lock blocks camera screen off",
                go(Routes.STYLE_GESTURES),
                section = "Look, widgets & gestures",
            ),
        )
        add(
            Entry(
                screens,
                Icons.Default.Star,
                "The app list",
                "Favourites, hidden apps, your own names, keywords, sizes",
                "favourites favorites hidden hide apps rename names keyword icons app names size list",
                go(Routes.APP_LIST),
                section = if (launcherOn || lockOn) "Apps, search & notifications" else "Apps",
            ),
        )
        if (launcherOn) {
            add(
                Entry(
                    screens,
                    LineIcons.Search,
                    "Search",
                    "What it offers, keywords, contacts, folders, the calendar",
                    "search keyword keywords web maps contacts messaging whatsapp signal telegram alarm timer calculator settings pages files folder obsidian spotify blocks calendar events dictionary dictionaries look up definition meaning",
                    go(Routes.SEARCH),
                    section = "Apps, search & notifications",
                ),
            )
        }
        if (lockOn) {
            add(
                Entry(
                    screens,
                    LineIcons.Notifications,
                    "Lock-screen notifications",
                    if (style.lockNotifications) "From the apps and people you choose" else "Off",
                    "notifications messages reply replies people contacts circles groups lock screen rain alert weather your week sunday note",
                    go(Routes.STYLE_NOTIFICATIONS),
                    section = "Apps, search & notifications",
                ),
            )
        }

        // ---------------------------------------------------------------- shortcuts & backup
        val about = SettingsPlace.ABOUT
        add(Entry(about, BedtimeIcons.Grid, "Home-screen widget", "A one-tap button that starts a block", "widget home screen start block button", go(about.route), searchOnly = true))
        add(Entry(about, Icons.Default.Star, "Quick-settings tile", "Choose which block the “refuge” tile starts", "tile quick settings start block", go(about.route), searchOnly = true))
        val holds = "Saves your settings, history, notes, habits" + (if (s.backupJournal) ", screen time and microjournal" else " and screen time") +
            (if (backup.sealed) " in one file, sealed with your passphrase" else " in one file")
        add(Entry(about, LineIcons.Share, "Export settings", holds, "export backup save file", onExport, section = "Backup"))
        val importLocked = " · can't be imported while a session runs".takeIf { inSession }.orEmpty()
        add(
            Entry(
                about,
                BedtimeIcons.Refuge,
                "Import settings",
                "Replaces everything with a saved file$importLocked",
                "import restore backup file",
                onClick = if (inSession) null else onImport,
                trailing = if (inSession) ({}) else null,
                section = "Backup",
            ),
        )
        val folder = s.backupFolder
        add(
            Entry(
                about,
                LineIcons.DateRange,
                "Weekly backup",
                when {
                    folder == null -> "Off · saves a backup every week to a folder you choose, keeping the last ${AutoBackup.KEEP}"
                    !backup.writable -> "Can't write to ${backup.folderName ?: "that folder"} any more · tap to choose it again"
                    s.lastBackupAt == 0L -> "To ${backup.folderName ?: "your folder"} · none written yet"
                    else -> "To ${backup.folderName ?: "your folder"} · last on ${formatDay(s.lastBackupAt)}"
                },
                "backup automatic weekly folder save",
                onClick = if (folder != null && !backup.writable) backup.onChooseFolder else null,
                trailing = { ObsidianToggle(folder != null, backup.onWeekly) },
                section = "Backup",
            ),
        )
        if (folder != null && backup.writable) {
            add(Entry(about, LineIcons.Share, "Back up now", "Save this week's backup now", "backup now", backup.onNow, section = "Backup"))
        }
        add(
            Entry(
                about,
                LineIcons.Lock,
                "Backup passphrase",
                if (backup.sealed) "On · backups and exports open only with it" else "Off · anyone with the file can read it",
                "backup passphrase password encrypt seal export",
                backup.onPassphrase,
                section = "Backup",
            ),
        )
        add(
            Entry(
                about,
                BedtimeIcons.Leaf,
                "Microjournal in backups",
                if (s.backupJournal) "Journal lines, moods and why answers are included" else "Off · they stay on this phone",
                "backup export journal microjournal moods why include",
                trailing = { ObsidianToggle(s.backupJournal, backup.onJournal) },
                section = "Backup",
            ),
        )
        add(Entry(about, Icons.Default.Star, "Credits", "The people and open-source projects refuge is built on", "credits thanks struthless minimal phone clicks communicator alfred loop habits open source licence license whisper", go(Routes.CREDITS), section = "About"))
        add(Entry(about, LineIcons.Warning, "Recent problems", "Errors from the last days, to copy and send", "problems errors log crash bug", go(Routes.PROBLEMS), section = "About"))
    }
}

/** What the weekly backup's rows need: its folder, whether it's still writable, and their actions. */
private class BackupRows(
    val folderName: String?,
    val writable: Boolean,
    val onWeekly: (Boolean) -> Unit,
    val onChooseFolder: () -> Unit,
    val onNow: () -> Unit,
    val sealed: Boolean,
    val onPassphrase: () -> Unit,
    val onJournal: (Boolean) -> Unit,
)

/** "28 october", the day a backup was written. */
private fun formatDay(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM"))

/** What the widget pages are found by: each widget's name and what it has. */
private const val WIDGET_WORDS =
    "widget widgets weather calendar event date greeting clock clock size hours distraction tracker budget unlocks habits quote quotes now playing music note colours"

/** Both shortcuts, each listing your blocks: add a widget for one, or pick the tile's. */
@Composable
private fun Shortcuts(blocks: List<Schedule>, tileBlockId: String?, canPinWidget: Boolean, onTileBlock: (String) -> Unit, onAddWidget: (Schedule) -> Unit) {
    val c = Obsidian.colors
    SectionLabel("home-screen widget")
    Text(
        if (canPinWidget) {
            "A one-tap button on your home screen that starts a block. Add one for:"
        } else {
            "Long-press your home screen → widgets → digital refuge, then pick a block."
        },
        style = MaterialTheme.typography.bodySmall,
        color = c.textFaint,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
    )
    if (blocks.isEmpty()) {
        Text("Create a focus block first.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
    } else if (canPinWidget) {
        blocks.forEachIndexed { index, block ->
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${block.name} · ${formatMinutes(block.durationMinutes.toLong())}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.textNormal,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onAddWidget(block) }) {
                        Text("Add", color = c.accentText, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (index < blocks.lastIndex) HorizontalDivider(color = c.border.copy(alpha = 0.5f))
            }
        }
    }

    SectionLabel("quick settings tile")
    Text(
        "Edit your quick settings and add the “refuge” tile. Tapping it starts:",
        style = MaterialTheme.typography.bodySmall,
        color = c.textFaint,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
    )
    if (blocks.isEmpty()) {
        Text("Create a focus block first.", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
    } else {
        val selected = blocks.firstOrNull { it.id == tileBlockId }?.id ?: blocks.first().id
        blocks.forEachIndexed { index, block ->
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onTileBlock(block.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = block.id == selected,
                        onClick = { onTileBlock(block.id) },
                        colors = RadioButtonDefaults.colors(selectedColor = c.accent, unselectedColor = c.textFaint),
                    )
                    Text(
                        "${block.name} · ${formatMinutes(block.durationMinutes.toLong())}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = c.textNormal,
                    )
                }
                if (index < blocks.lastIndex) {
                    HorizontalDivider(Modifier.padding(start = 50.dp), color = c.border.copy(alpha = 0.6f))
                }
            }
        }
    }
}

/** A row on the bare background, with a hairline under it unless it closes its group. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: (() -> Unit)? = null,
    last: Boolean = false,
    trailing: @Composable () -> Unit = { Chevron() },
) {
    val c = Obsidian.colors
    Column {
        OptionRow(icon, title, description = description, onClick = onClick, trailing = trailing)
        if (!last) HorizontalDivider(Modifier.padding(start = 50.dp), color = c.border.copy(alpha = 0.6f))
    }
}

/**
 * One setting: the page it's on (null for the first), how it reads, other words it's found by, and
 * what a tap does (or its switch). [searchOnly] ones are found by the search but not listed.
 */
private class Entry(
    val place: SettingsPlace?,
    val icon: ImageVector,
    val title: String,
    val description: String,
    val words: String,
    val onClick: (() -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val searchOnly: Boolean = false,
    /** On the first page: 1 the main list, 2 writing & habits, 3 at the foot. */
    val group: Int = 1,
    /** Inside a hub page: groups rows under a muted section label when set. */
    val section: String? = null,
) {
    fun matches(query: String): Boolean {
        val q = query.trim().lowercase()
        return listOf(title, description, words, place?.title.orEmpty()).any { it.lowercase().contains(q) }
    }
}

/** "Find a setting": filters every page's settings as you type. */
@Composable
private fun SettingsSearch(query: String, onQuery: (String) -> Unit, focus: Boolean = false) {
    val c = Obsidian.colors
    val focusRequester = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(14.dp)).background(c.bgSecondary).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LineIcons.Search, contentDescription = null, tint = c.textFaint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textNormal),
            cursorBrush = SolidColor(c.accent),
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            decorationBox = { field ->
                Box {
                    // One line, whatever the screen's width.
                    if (query.isEmpty()) Text("Find a setting", style = MaterialTheme.typography.bodyLarge, color = c.textFaint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        if (query.isNotEmpty()) {
            Icon(LineIcons.Clear, contentDescription = "clear", tint = c.textFaint, modifier = Modifier.size(20.dp).clip(RoundedCornerShape(50)).clickable { onQuery("") })
        }
    }
}

/** "Never", "During sessions", "Always": when "why?" is asked. */
private fun whyWords(mode: app.bedtime.data.AskWhen): String = when (mode) {
    app.bedtime.data.AskWhen.OFF -> "Never"
    app.bedtime.data.AskWhen.SESSIONS -> "During sessions"
    app.bedtime.data.AskWhen.ALWAYS -> "Always"
}
