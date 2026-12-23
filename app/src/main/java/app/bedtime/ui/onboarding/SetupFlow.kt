package app.bedtime.ui.onboarding

import app.bedtime.ui.components.LineIcons
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.Routes
import app.bedtime.apps.AppCatalog
import app.bedtime.data.Changelog
import app.bedtime.data.HourlyUse
import app.bedtime.data.LimitChoice
import app.bedtime.data.Onboarding
import app.bedtime.data.Repository
import app.bedtime.data.SetupApp
import app.bedtime.data.SetupStep
import app.bedtime.data.UseWidget
import app.bedtime.data.UseWords
import app.bedtime.service.DndController
import app.bedtime.service.SystemApps
import app.bedtime.service.UsageReader
import app.bedtime.ui.components.AppIcon
import app.bedtime.ui.components.CtaButton
import app.bedtime.ui.components.ObsidianToggle
import app.bedtime.ui.components.PlainButton
import app.bedtime.ui.components.QuickChip
import app.bedtime.data.Strictness
import app.bedtime.ui.components.SectionCard
import app.bedtime.ui.components.SegmentedChoice
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.TimeTile
import app.bedtime.ui.components.VerbatimText
import app.bedtime.ui.components.rememberUseDays
import app.bedtime.ui.edit.TimePickerDialog
import app.bedtime.ui.formatMinuteOfDay
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.setup.AccessibilityHow
import app.bedtime.ui.setup.tryStart
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Setting refuge up for yourself, the first time or again: a step a screen, each saved as you go on
 * (so leaving half way keeps what was done), the optional ones left with "not now", and a summary.
 * First launch runs [SetupStep.FIRST_RUN] so you reach the app quickly; [full] walks through every step.
 * [onDone] gets the pages to open after, in order, as asked for: the tour, then the everyday launcher's.
 */
@Composable
fun SetupFlow(onDone: (List<String>) -> Unit, full: Boolean = false) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val schedules by repo.schedules.collectAsStateWithLifecycle(initialValue = null)
    val use = rememberUseDays(8, live = false)
    val today = HourlyUse.today()

    // Every app with an icon but the phone's essentials, with this week's time and Android's category.
    val apps by produceState<List<SetupApp>?>(null, use) {
        val week = ((today - 6)..today).mapNotNull { use.days[it] }
        val excluded = SystemApps.essentials(context)
        value = withContext(Dispatchers.IO) {
            AppCatalog.launchableApps(context).filter { it.packageName !in excluded }.map { app ->
                val category = runCatching { context.packageManager.getApplicationInfo(app.packageName, 0).category }.getOrDefault(-1)
                SetupApp(app.packageName, app.label, week.sumOf { it.apps[app.packageName] ?: 0L }, Onboarding.pulling(category))
            }
        }
    }
    val s = settings ?: return
    val list = apps ?: return
    val scheduleList = schedules ?: return

    val steps = if (full) SetupStep.FULL else SetupStep.FIRST_RUN
    var at by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[at.coerceAtMost(steps.lastIndex)]
    // The steps left for now: nothing of theirs is saved.
    var leftNames by rememberSaveable { mutableStateOf(listOf<String>()) }
    val left = leftNames.map { SetupStep.valueOf(it) }.toSet()

    // What's chosen along the way, starting from what's already set (setup can be gone through again).
    var distracting by rememberSaveable { mutableStateOf(s.distractingApps.ifEmpty { Onboarding.suggestedDistracting(list) }.toList()) }
    val weekAll = list.sumOf { it.weekSeconds } / 7 / 60
    // What the later steps shut and limit: the apps ticked, or what was there before if that step was left.
    val shuts = if (SetupStep.APPS in left) s.distractingApps else distracting.toSet()
    val weekDistracting = list.filter { it.pkg in shuts }.sumOf { it.weekSeconds } / 7 / 60
    // 0: distracting apps, 1: the whole phone.
    var budgetFor by rememberSaveable { mutableIntStateOf(0) }
    var budget by rememberSaveable { mutableIntStateOf(-1) }
    val existing = Onboarding.existingBedtime(scheduleList)
    var start by rememberSaveable { mutableIntStateOf(existing?.startMinute ?: (22 * 60 + 30)) }
    var end by rememberSaveable { mutableIntStateOf(existing?.endMinute ?: (7 * 60)) }
    var greyscale by rememberSaveable { mutableStateOf(existing?.greyscale ?: false) }
    var minimal by rememberSaveable { mutableStateOf(existing?.minimalMode ?: false) }
    var quiet by rememberSaveable { mutableStateOf(existing?.hideNotifications ?: false) }
    var nights by rememberSaveable { mutableStateOf(existing?.days?.toList() ?: (1..7).toList()) }
    // Firm to start with, or whichever the bedtime made before is; null for steps of its own.
    var firmness by rememberSaveable { mutableStateOf(existing?.let { Strictness.of(it.unlock)?.name } ?: if (existing == null) Strictness.FIRM.name else null) }
    val limitChoices = remember { mutableStateMapOf<String, LimitChoice>() }
    var always by rememberSaveable { mutableStateOf(s.alwaysAvailable.toList()) }
    var launcher by rememberSaveable { mutableStateOf(s.homeScreen) }

    val back = { if (at > 0) at-- }
    BackHandler(enabled = at > 0) { back() }

    // Each step saved as you go on from it, outliving this screen if you skip straight out.
    fun save(done: SetupStep) {
        val pickedDistracting = distracting.toSet()
        val whole = budgetFor == 1
        val chosenBudget = budget
        val avgWeek = if (whole) weekAll else weekDistracting
        val schedulesNow = scheduleList
        val startNow = start
        val endNow = end
        val shutsNow = shuts
        val greyNow = greyscale
        val minNow = minimal
        val quietNow = quiet
        val nightsNow = nights.toSet()
        val firmnessNow = firmness?.let(Strictness::valueOf)
        val existingLimits = s.limits
        val pickedLimits = limitChoices.toMap()
        val alwaysNow = always.toSet()
        repo.keep {
            when (done) {
                SetupStep.APPS -> updateSettings { it.copy(distractingApps = pickedDistracting) }
                SetupStep.BUDGET -> {
                    val minutes = chosenBudget.takeIf { it > 0 } ?: Onboarding.suggestedBudget(avgWeek.toInt(), UseWidget().allowance(whole))
                    updateSettings { it.copy(homeStyle = it.homeStyle.copy(useWidget = it.homeStyle.useWidget.withAllowance(whole, minutes))) }
                }
                SetupStep.BEDTIME -> upsert(
                    Onboarding.bedtime(Onboarding.existingBedtime(schedulesNow), startNow, endNow, shutsNow, greyNow, minNow, quietNow, nightsNow, firmnessNow),
                )
                SetupStep.LIMITS -> {
                    val limited = existingLimits.flatMap { it.rules.apps }.toSet()
                    Onboarding.worst(list, shutsNow).filter { it.pkg !in limited }.forEach { app ->
                        Onboarding.limit(app, pickedLimits[app.pkg] ?: LimitChoice.NONE, today)?.let { saveLimit(it, today) }
                    }
                }
                SetupStep.ALWAYS -> updateSettings { it.copy(alwaysAvailable = alwaysNow, alwaysAvailableSeeded = true) }
                else -> Unit
            }
        }
    }
    fun finish(tour: Boolean = false) {
        val installed = Changelog.installedVersion(context)
        val routes = listOfNotNull(Routes.DISCOVER.takeIf { tour }, Routes.LAUNCHER.takeIf { launcher && !s.homeScreen })
        onDone(routes)
        repo.keep { updateSettings { it.copy(onboarded = true, lastSeenVersion = if (it.onboarded) it.lastSeenVersion else installed) } }
    }
    val next = {
        save(step)
        leftNames = (left - step).map { it.name }
        if (step == SetupStep.DONE) finish() else at++
    }
    val notNow = {
        leftNames = (left + step).map { it.name }
        at++
    }

    val c = Obsidian.colors
    Scaffold(containerColor = c.bgPrimary) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Where you are, and a way out of the whole thing.
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    steps.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (i <= at) c.accentFill else c.interactive))
                    }
                }
                Text(
                    if (step == SetupStep.DONE) "" else "Skip setup",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.textFaint,
                    modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = step != SetupStep.DONE) { finish() }.padding(6.dp),
                )
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (step) {
                    SetupStep.APPS -> Apps(list, distracting.toSet(), use.fromAndroid) { pkg -> distracting = if (pkg in distracting) distracting - pkg else distracting + pkg }
                    SetupStep.BUDGET -> Budget(use.fromAndroid, weekAll.toInt(), weekDistracting.toInt(), budgetFor, { budgetFor = it }, budget, { budget = it })
                    SetupStep.BEDTIME -> Bedtime(
                        start, { start = it }, end, { end = it },
                        greyscale, { greyscale = it }, minimal, { minimal = it }, quiet, { quiet = it }, shuts.size,
                        nights.toSet(), { nights = it.toList() }, firmness?.let(Strictness::valueOf), { firmness = it.name },
                    )
                    SetupStep.LIMITS -> Limits(Onboarding.worst(list, shuts), s.limits.flatMap { it.rules.apps }.toSet(), limitChoices)
                    SetupStep.ALWAYS -> Always(list, always.toSet()) { pkg -> always = if (pkg in always) always - pkg else always + pkg }
                    SetupStep.PERMISSION -> Permission(SetupStep.BEDTIME !in left && (quiet || greyscale))
                    SetupStep.HOME -> Home(launcher) { launcher = it }
                    SetupStep.DONE -> Done(
                        onTour = { save(step); finish(tour = true) },
                        lines = buildList {
                            add("Distracting apps" to (if (SetupStep.APPS in left) "not now" else if (distracting.isEmpty()) "none" else "${distracting.size}"))
                            if (SetupStep.BUDGET in steps) {
                                add(
                                    "A day's budget" to if (SetupStep.BUDGET in left) {
                                        "not now"
                                    } else {
                                        formatMinutes(
                                            (budget.takeIf { it > 0 } ?: Onboarding.suggestedBudget((if (budgetFor == 1) weekAll else weekDistracting).toInt(), UseWidget().allowance(budgetFor == 1))).toLong(),
                                        ) + if (budgetFor == 1) " on the phone" else " in distracting apps"
                                    },
                                )
                            }
                            add("Bedtime" to if (SetupStep.BEDTIME in left) "not now" else "${formatMinuteOfDay(context, start)} – ${formatMinuteOfDay(context, end)}")
                            if (SetupStep.LIMITS in steps) {
                                add("Limits" to if (SetupStep.LIMITS in left) "not now" else limitChoices.values.count { it != LimitChoice.NONE }.let { if (it == 0) "none" else "$it" })
                            }
                            if (SetupStep.ALWAYS in steps) {
                                add("Always available" to if (SetupStep.ALWAYS in left) "not now" else "${always.size}")
                            }
                        },
                        launcherToggle = if (SetupStep.HOME in steps) null else (launcher to { launcher = it }),
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (at > 0) {
                    Text(
                        "Back",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textMuted,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { back() }.padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                if (step.optional) {
                    PlainButton("Not now", onClick = { notNow() }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                }
                CtaButton(
                    if (step == SetupStep.DONE) "Start" else "Next",
                    onClick = { next() },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Title(title: String, body: String) {
    val c = Obsidian.colors
    Text(title, fontSize = 26.sp, color = c.textNormal)
    Text(body, style = MaterialTheme.typography.bodyLarge, color = c.textMuted)
}

@Composable
internal fun Apps(apps: List<SetupApp>, chosen: Set<String>, measured: Boolean, onToggle: (String) -> Unit) {
    Title("Your distracting apps", "Pick distracting apps, useful for other features, including tracking screen time")
    UsageAccess(measured, "to see how long each app took this week")
    var everything by rememberSaveable { mutableStateOf(false) }
    val shown = if (everything) apps.sortedWith(compareByDescending<SetupApp> { it.weekSeconds }.thenBy { it.label.lowercase() }) else Onboarding.candidates(apps, chosen)
    SectionCard {
        shown.forEach { app -> AppTick(app, app.pkg in chosen, if (measured && app.weekSeconds >= 60) UseWords.short(app.weekSeconds / 7) + " a day" else null) { onToggle(app.pkg) } }
        if (!everything) More("All apps") { everything = true }
    }
}

@Composable
internal fun Budget(measured: Boolean, all: Int, distracting: Int, budgetFor: Int, onFor: (Int) -> Unit, budget: Int, onBudget: (Int) -> Unit) {
    val c = Obsidian.colors
    Title("A day's budget", "Set how much phone time a day feels right. Only for tracking screen time")
    UsageAccess(measured, "to start from what you do now")
    if (measured) {
        Text(
            "Lately, on an average day: ${formatMinutes(all.toLong())} on the phone, ${formatMinutes(distracting.toLong())} in your distracting apps.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.textNormal,
        )
    }
    SegmentedChoice(listOf("Distracting apps", "Whole phone"), budgetFor, onFor)
    val whole = budgetFor == 1
    val suggested = Onboarding.suggestedBudget(if (whole) all else distracting, UseWidget().allowance(whole))
    val now = if (budget > 0) budget else suggested
    val options = ((if (whole) UseWords.PHONE_BUDGETS else UseWords.DISTRACTING_BUDGETS) + suggested).distinct().sorted()
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { m -> QuickChip(UseWords.compact(m) + if (m == suggested && measured) " · suggested" else "", selected = m == now) { onBudget(m) } }
    }
    if (measured) Text("Suggested: a little under what you do now.", style = MaterialTheme.typography.bodySmall, color = c.textFaint)
}

@Composable
internal fun Bedtime(
    start: Int, onStart: (Int) -> Unit,
    end: Int, onEnd: (Int) -> Unit,
    greyscale: Boolean, onGreyscale: (Boolean) -> Unit,
    minimal: Boolean, onMinimal: (Boolean) -> Unit,
    quiet: Boolean, onQuiet: (Boolean) -> Unit,
    apps: Int,
    nights: Set<Int> = (1..7).toSet(), onNights: (Set<Int>) -> Unit = {},
    firmness: Strictness? = Strictness.FIRM, onFirmness: (Strictness) -> Unit = {},
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    Title("A bedtime", "Choose when your distracting apps get blocked at night. To open one early, you go through a few steps first.")
    SectionCard {
        var picking by rememberSaveable { mutableStateOf<String?>(null) }
        picking?.let { which ->
            TimePickerDialog(if (which == "start") "Phone down at" else "Until", if (which == "start") start else end, onDismiss = { picking = null }) { minute ->
                if (which == "start") onStart(minute) else onEnd(minute)
                picking = null
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeTile("Phone down at", formatMinuteOfDay(context, start), Modifier.weight(1f)) { picking = "start" }
            TimeTile("Until", formatMinuteOfDay(context, end), Modifier.weight(1f)) { picking = "end" }
        }
        Text(
            if (apps == 0) "No distracting apps chosen, so nothing is shut yet." else "Shuts your ${if (apps == 1) "distracting app" else "$apps distracting apps"}.",
            style = MaterialTheme.typography.bodySmall,
            color = c.textFaint,
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
        )
        // The nights it starts on: every one, or those before a working day, or any you pick.
        Text("Nights", style = MaterialTheme.typography.labelLarge, color = c.textMuted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
        app.bedtime.ui.components.DaySelector(nights, onChange = onNights)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickChip("Every night", nights.size == 7) { onNights((1..7).toSet()) }
            QuickChip("Before a weekday", nights == setOf(7, 1, 2, 3, 4)) { onNights(setOf(7, 1, 2, 3, 4)) }
        }
        // How hard leaving early is: a starting point, its steps changed later on the bedtime's page.
        Text("Leaving early", style = MaterialTheme.typography.labelLarge, color = c.textMuted, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Strictness.entries.forEach { s -> QuickChip(s.label, firmness == s) { onFirmness(s) } }
        }
        Text(
            when (firmness) {
                Strictness.GENTLE -> "A 30-second wait."
                Strictness.FIRM -> "A 10-minute wait, then a passage to copy."
                Strictness.STRICT -> "A 10-minute wait and a passage, each longer every time that night."
                null -> "Steps of your own, kept as they are."
            },
            style = MaterialTheme.typography.bodySmall,
            color = c.textFaint,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
        )
        Line("Greyscale", "Colours drain away; on Android 15 and newer, with do not disturb access", greyscale, onGreyscale)
        Line("Refuge's quiet home screen", "The time and your few apps as words", minimal, onMinimal)
        Line("Silence notifications", "Held back until morning; alarms and music are never silenced", quiet, onQuiet)
    }
}

@Composable
internal fun Limits(worst: List<SetupApp>, limited: Set<String>, choices: MutableMap<String, LimitChoice>) {
    val c = Obsidian.colors
    Title("Limits for every day", "Set a daily time limit, or a short pause before opening, for the apps you use most. Limits work all day, not only at bedtime.")
    Text(
        "Here each app gets its own limit. One limit can also cover several apps together, like all your social apps: set that up in focus › limits.",
        style = MaterialTheme.typography.bodyMedium,
        color = c.textMuted,
    )
    if (worst.isEmpty()) {
        Text("No distracting apps chosen yet. You can add limits any time in focus.", style = MaterialTheme.typography.bodyMedium, color = c.textFaint)
        return
    }
    worst.forEach { app ->
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app.pkg, app.label, 28.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    VerbatimText(app.label, style = MaterialTheme.typography.bodyLarge, color = c.textNormal)
                    if (app.weekSeconds >= 60) Text(UseWords.short(app.weekSeconds / 7) + " a day lately", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
            }
            if (app.pkg in limited) {
                Text("Already has a limit.", style = MaterialTheme.typography.bodySmall, color = c.textFaint, modifier = Modifier.padding(top = 8.dp))
            } else {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LimitChoice.entries.forEach { choice -> QuickChip(choice.label, selected = (choices[app.pkg] ?: LimitChoice.NONE) == choice) { choices[app.pkg] = choice } }
                }
            }
        }
    }
}

@Composable
internal fun Always(apps: List<SetupApp>, chosen: Set<String>, onToggle: (String) -> Unit) {
    Title("Always available", "These apps are never blocked, like maps, rides, your bank or your authenticator.")
    var everything by rememberSaveable { mutableStateOf(false) }
    val suggested = SystemApps.ALWAYS_AVAILABLE_SUGGESTIONS.toSet()
    val shown = if (everything) apps.sortedBy { it.label.lowercase() } else apps.filter { it.pkg in suggested || it.pkg in chosen }.sortedBy { it.label.lowercase() }
    SectionCard {
        shown.forEach { app -> AppTick(app, app.pkg in chosen, null) { onToggle(app.pkg) } }
        if (shown.isEmpty()) Text("None of the usual ones are installed.", style = MaterialTheme.typography.bodySmall, color = Obsidian.colors.textFaint)
        if (!everything) More("All apps") { everything = true }
    }
}

@Composable
private fun Permission(dndToo: Boolean) {
    val context = LocalContext.current
    val c = Obsidian.colors
    var serviceOn by remember { mutableStateOf(false) }
    var dndOk by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        serviceOn = app.bedtime.service.SystemApps.isAccessibilityServiceEnabled(context)
        dndOk = DndController.hasAccess(context)
        onPauseOrDispose { }
    }
    Title("One permission", "Refuge needs this to notice when a blocked app opens. It only sees which app is open, never what's in it.")
    SectionCard {
        if (serviceOn) Text("On. That's all refuge needs.", style = MaterialTheme.typography.bodyMedium, color = c.accentText, modifier = Modifier.padding(bottom = 8.dp))
        AccessibilityHow(
            serviceOn,
            onOpenAppInfo = { context.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
            onOpenAccessibility = { context.tryStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )
    }
    if (dndToo && !dndOk) {
        SectionCard {
            Text("Do not disturb access", style = MaterialTheme.typography.bodyLarge, color = c.textNormal)
            Text("For silencing and greyscale at bedtime.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(bottom = 10.dp))
            PlainButton("Open do not disturb access", onClick = { context.tryStart(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }, modifier = Modifier.fillMaxWidth())
        }
    }
    Text("The other permissions (notifications, battery, full-screen reminder) are in settings › get started, whenever you want them.", style = MaterialTheme.typography.bodySmall, color = c.textFaint)
}

@Composable
internal fun Home(on: Boolean, onOn: (Boolean) -> Unit) {
    Title("A quieter home screen", "Use refuge's calm home screen: the time, a few widgets and your apps as words. Use it all the time, or only at bedtime.")
    SectionCard {
        Line("Use it as my home screen", "Android asks once setup is done; switch back any time in settings › home screen", on, onOn)
    }
}

@Composable
internal fun Done(
    lines: List<Pair<String, String>>,
    onTour: () -> Unit,
    launcherToggle: Pair<Boolean, (Boolean) -> Unit>? = null,
) {
    val c = Obsidian.colors
    Title("You're set", "You can change all of this later in settings.")
    SectionCard {
        lines.forEach { (what, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(what, style = MaterialTheme.typography.bodyLarge, color = c.textNormal, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodyLarge, color = c.textMuted)
            }
        }
    }
    if (launcherToggle != null) {
        SectionCard {
            Line(
                "Use refuge as my home screen",
                "Optional · a calm launcher with your apps as words; switch back any time in settings",
                launcherToggle.first,
                launcherToggle.second,
            )
        }
    }
    Text(
        "Daily limits, a screen-time budget, always-available apps, notes, habits and more are waiting in focus and settings whenever you want them.",
        style = MaterialTheme.typography.bodySmall,
        color = c.textFaint,
    )
    More("Discover features", onTour)
}

/** Usage access asked for with its reason, where it isn't given; refuge comes back here after. */
@Composable
private fun UsageAccess(measured: Boolean, why: String) {
    if (measured) return
    val context = LocalContext.current
    val c = Obsidian.colors
    SectionCard {
        Text("Allow usage access $why", style = MaterialTheme.typography.bodyLarge, color = c.textNormal)
        Text("Lets refuge see your past screen time, from Android's own records. It stays on the phone. Without it, refuge starts counting from now.", style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(bottom = 10.dp))
        PlainButton("Allow usage access", onClick = { UsageReader.openAccessSettings(context) }, modifier = Modifier.fillMaxWidth())
    }
}

/** An app with its icon, a line of how much it's used, and its tick. */
@Composable
private fun AppTick(app: SetupApp, on: Boolean, detail: String?, onToggle: () -> Unit) {
    val c = Obsidian.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = if (on) "untick ${app.label}" else "tick ${app.label}", onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app.pkg, app.label, 28.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            VerbatimText(app.label, style = MaterialTheme.typography.bodyLarge, color = c.textNormal)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (on) c.accentFill else Color.Transparent).border(1.5.dp, if (on) c.accentFill else c.textFaint, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (on) Icon(LineIcons.Check, contentDescription = null, tint = c.textOnAccent, modifier = Modifier.size(14.dp)) }
    }
}

@Composable
private fun More(label: String, onClick: () -> Unit) {
    Text(
        "$label ›",
        style = MaterialTheme.typography.labelLarge,
        color = Obsidian.colors.accentText,
        modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    )
}

@Composable
private fun Line(title: String, description: String?, on: Boolean, onOn: (Boolean) -> Unit) {
    val c = Obsidian.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textNormal)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
        }
        Spacer(Modifier.width(12.dp))
        ObsidianToggle(on, onOn)
    }
}
