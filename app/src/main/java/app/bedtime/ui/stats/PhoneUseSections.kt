package app.bedtime.ui.stats

import app.bedtime.ui.components.LineIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import app.bedtime.data.HeatDay
import app.bedtime.data.UseHeat

import androidx.compose.runtime.remember

import app.bedtime.ui.components.LowercaseStrings

import androidx.compose.material3.rememberDatePickerState

import androidx.compose.material3.TextButton

import androidx.compose.material3.SelectableDates

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.DatePickerDialog

import androidx.compose.material3.DatePicker

import androidx.compose.material3.DropdownMenuItem

import androidx.compose.material3.DropdownMenu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bedtime.data.UseComparison
import app.bedtime.data.UseDay
import app.bedtime.data.UseMonths
import app.bedtime.data.UseWidget
import app.bedtime.data.UseWords
import app.bedtime.data.UsePeriod
import app.bedtime.data.UsePeriods
import app.bedtime.data.UsageMonth
import app.bedtime.data.Versus
import app.bedtime.ui.components.Chevron
import app.bedtime.ui.components.OptionRow
import app.bedtime.ui.components.SectionCard
import app.bedtime.ui.components.SegmentedChoice
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.UseDays
import app.bedtime.ui.components.VerbatimText
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.theme.Obsidian
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private fun time(seconds: Long) = formatMinutes(seconds / 60)


/**
 * Phone use one period at a time: a day, a week or a month, stepped back through with the arrows. Three
 * figures, each against what you chose to compare with (the period before, your usual, a year back);
 * the period in bars, with the compared one as faint outlines behind; and the apps, with how each moved.
 * Without usage access it's refuge's own count, and it says what's missing.
 */
@Composable
internal fun PhoneStats(
    use: UseDays,
    today: LocalDate,
    nowHour: Int,
    labels: Map<String, String>,
    onAllowAccess: (() -> Unit)?,
    /** Every month known, for the bars of the last months and for comparing months beyond the days kept. */
    months: Map<String, UsageMonth> = emptyMap(),
    /** Apps under one of your limits, marked in the list. */
    limitedApps: Set<String> = emptySet(),
    /** What you last chose to compare with; a week or a month falls back to the one before for a day's choices. */
    chosenVersus: Versus = Versus.LAST,
    onVersus: (Versus) -> Unit = {},
    /** The month first: its heatmap, then any day a tap away. */
    initialPeriod: UsePeriod = UsePeriod.MONTH,
    /** The tracker's budget and colours, for the month's heatmap. */
    homeStyle: app.bedtime.data.HomeStyle = app.bedtime.data.HomeStyle(),
    /** Sets the day's allowance for the whole phone (true) or distracting apps. */
    onBudget: (Boolean, Int) -> Unit = { _, _ -> },
    /** Sets the unlocks a day you mean to keep under, just to track. */
    onUnlockBudget: (Int) -> Unit = {},
    /** Another page of the app: which apps are distracting. */
    onOpen: (String) -> Unit = {},
    /** The month heatmap's colours, and choosing them. */
) {
    val c = Obsidian.colors
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var startDay by rememberSaveable { mutableLongStateOf(UsePeriods.start(initialPeriod, today).toEpochDay()) }
    val start = LocalDate.ofEpochDay(startDay)
    val currentStart = UsePeriods.start(period, today)
    fun go(to: UsePeriod, date: LocalDate) {
        period = to
        startDay = UsePeriods.start(to, date).toEpochDay()
    }
    // A day opened from a month: Back returns to that month rather than leaving.
    var fromMonth by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(enabled = fromMonth != null && period == UsePeriod.DAY) {
        fromMonth?.let { go(UsePeriod.MONTH, LocalDate.ofEpochDay(it)) }
        fromMonth = null
    }
    val openDay = { date: LocalDate ->
        if (period == UsePeriod.MONTH) fromMonth = start.toEpochDay()
        go(UsePeriod.DAY, date)
    }

    if (!use.fromAndroid && onAllowAccess != null) {
        SectionCard {
            OptionRow(
                LineIcons.Info,
                "Allow usage access",
                description = "For every app's time and the days from before refuge, from Android's own record. It stays on the phone. The hour dots work without it",
                onClick = onAllowAccess,
            ) { Chevron() }
        }
    }

    // The period's name, its arrows, and day, week or month, all on one line: a month's days fit on opening.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Step(LineIcons.KeyboardArrowLeft, "the one before", enabled = true) { startDay = UsePeriods.shift(period, start, -1).toEpochDay() }
        Text(periodLabel(period, start, today, short = true), style = MaterialTheme.typography.titleMedium, color = c.textNormal, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.weight(1f))
        Step(LineIcons.KeyboardArrowRight, "the one after", enabled = start < currentStart) { startDay = UsePeriods.shift(period, start, 1).toEpochDay() }
        Spacer(Modifier.width(4.dp))
        PeriodChoice(period) {
            fromMonth = null
            go(it, today)
        }
    }

    // A day can be set against averages and a day you pick; a week or a month, against the one before when one of those is chosen.
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val picked = pickedDay?.let(LocalDate::ofEpochDay)
    // A day picked lives only as long as the page; coming back, it's the day before again.
    val versus = Versus.on(period, chosenVersus).let { if (it == Versus.PICKED && picked == null) Versus.LAST else it }
    if (picking) {
        DayPickerDialog(
            initial = picked ?: start.minusDays(7),
            latest = today.minusDays(1),
            onPick = { day ->
                pickedDay = day.toEpochDay()
                picking = false
                onVersus(Versus.PICKED)
            },
            onDismiss = { picking = false },
        )
    }

    val dates = UsePeriods.dates(period, start)
    val inProgress = today in dates
    val elapsed = if (inProgress) dates.indexOf(today) + 1 else dates.size
    val monthRecord = if (period == UsePeriod.MONTH) months[UseMonths.key(start.toEpochDay())] else null
    val totals = if (period == UsePeriod.MONTH) {
        UsePeriods.monthTotals(use.days, dates, monthRecord, inProgress)
    } else {
        UsePeriods.totals(use.days, dates, slotsByHour = period == UsePeriod.DAY)
    }
    // A week or a month opens with a day on average over its days so far (or kept days if using a partial month record).
    val perDay = period != UsePeriod.DAY
    val monthDays = if (period == UsePeriod.MONTH && !inProgress && monthRecord != null && monthRecord.days > 0 && totals.total == monthRecord.total) {
        monthRecord.days
    } else {
        elapsed
    }
    val days = if (perDay) monthDays.coerceAtLeast(1) else 1
    val fromDays = when {
        versus == Versus.YEAR_AVG -> UsePeriods.yearAverage(months, start.year)
        versus == Versus.PICKED && picked == null -> null
        else -> UsePeriods.compare(use.days, period, start, versus, today, nowHour, picked)
    }
    // For months, prefer full month summaries over partial daily records (which only keep ~63 days).
    val comparison: UseComparison? = if (period == UsePeriod.MONTH) {
        UsePeriods.compareMonths(months, start, versus, days)?.let { cmp ->
            cmp.copy(
                unlocks = fromDays?.unlocks,
                slots = fromDays?.slots.orEmpty(),
                apps = cmp.apps.ifEmpty { fromDays?.apps.orEmpty() },
            )
        } ?: fromDays
    } else {
        fromDays
    }
    val against = versusWords(period, versus, start == currentStart, start, picked)
    // The week's bars and figures: the whole phone, or distracting apps alone; and a day tapped among them.
    var weekWhole by rememberSaveable { mutableStateOf(true) }
    var weekGlance by rememberSaveable { mutableStateOf<Long?>(null) }

    val so = if (period == UsePeriod.WEEK) "this week" else "this month"
    val month = period == UsePeriod.MONTH
    // The whole of it, for its size: the time and unlocks of every day so far, added up.
    val inAll = "In all: ${UseWords.short(totals.total)} on the phone · ${UseWords.short(totals.distracting)} distracting" + (totals.unlocks?.let { " · $it unlocks" } ?: "")
    val againstLine: @Composable () -> Unit = {
        Box {
            Text(
                "against $against" + (if (comparison == null) " · nothing to compare with" else "") + (if (inProgress) ", so far" else "") + "  ▾",
                style = MaterialTheme.typography.labelMedium,
                color = c.accentText,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "choose what to compare with") { choosing = true }.padding(vertical = 6.dp),
            )
            DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }, containerColor = c.bgSecondary) {
                Versus.options(period).forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (option == Versus.PICKED) "a day you pick…" else versusWords(period, option, start == currentStart, start, null),
                                color = if (option == versus) c.accentText else c.textNormal,
                            )
                        },
                        onClick = {
                            choosing = false
                            if (option == Versus.PICKED) picking = true else onVersus(option)
                        },
                    )
                }
            }
        }
    }
    // A month's figures in a slim card, so its days fit under them; the totals and the comparison wait under the days.
    SectionCard(subtitle = if (perDay && !month) "A day on average" + if (inProgress) ", $so so far" else "" else null) {
        Row(Modifier.fillMaxWidth()) {
            Figure(UseWords.short(totals.total / days), if (month) "a day on the phone" else "on the phone", totals.total / days, comparison?.total?.let { it / days }, Modifier.weight(1f))
            Figure(UseWords.short(totals.distracting / days), "distracting", totals.distracting / days, comparison?.distracting?.let { it / days }, Modifier.weight(1f))
            // Against your unlock budget, over the days so far, where you've chosen one.
            val unlocks = totals.unlocks?.let { it / days }
            Figure(unlocks?.toString() ?: "–", unlockBudgetOf(homeStyle)?.let { "of ${if (perDay) it else it * elapsed} unlocks" } ?: "unlocks", unlocks?.toLong(), comparison?.unlocks?.let { it / days }?.toLong(), Modifier.weight(1f))
        }
        if (!month) {
            if (perDay) {
                Spacer(Modifier.height(10.dp))
                Text(inAll, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            }
            Spacer(Modifier.height(12.dp))
            againstLine()
        }
    }

    if (period == UsePeriod.MONTH) {
        // The whole phone first; distracting apps and unlocks a tap away.
        var heatOf by rememberSaveable { mutableStateOf(HeatOf.PHONE) }
        val wholePhone = heatOf != HeatOf.DISTRACTING
        val heat = if (heatOf == HeatOf.UNLOCKS) UseHeat.unlocks(YearMonth.from(start), use.days, today)
        else UseHeat.month(YearMonth.from(start), use.days, months[UseMonths.key(start.toEpochDay())], wholePhone, today)
        // A day tapped: its total and top apps at a glance, the month still behind; the whole day a tap further.
        var glance by rememberSaveable { mutableStateOf<Long?>(null) }
        glance?.let(LocalDate::ofEpochDay)?.let { date ->
            DayGlance(
                date,
                use.days[date.toEpochDay()],
                heat.takeIf { heatOf != HeatOf.UNLOCKS }?.firstOrNull { it.date == date }?.amount,
                wholePhone,
                labels,
                use.distractingApps,
                limitedApps,
                today,
                onOpen = {
                    glance = null
                    openDay(date)
                },
                onDismiss = { glance = null },
            )
        }
        MonthHeat(
            heat,
            homeStyle,
            of = heatOf,
            onOf = { heatOf = it },
            onDay = { glance = it.toEpochDay() },
            onBudget = onBudget,
            onUnlockBudget = onUnlockBudget,
            today = today,
        )
        // Under the days: the month added up, its most, and what it's set against.
        SectionCard {
            Text(inAll, style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            val most = UseHeat.most(heat)
            Text(
                most?.let { "Most: ${if (heatOf == HeatOf.UNLOCKS) UseWords.unlocks((it.amount ?: 0).toInt()) else UseWords.short(it.amount ?: 0)}, " + it.date.format(DateTimeFormatter.ofPattern("EEEE d", Locale.getDefault())) }
                    ?: if (heatOf == HeatOf.UNLOCKS) "No unlocks kept for these days." else "Nothing kept for these days yet.",
                style = MaterialTheme.typography.labelMedium,
                color = c.textMuted,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            againstLine()
        }
    }

    // A month's days are on the heatmap; under its figures, how it sits among the months before.
    if (period == UsePeriod.MONTH) {
        // Six months, and more as they're kept, up to twelve.
        val count = UseMonths.span(months, YearMonth.from(start))
        val monthBudget = dailyBudgetSeconds(homeStyle, wholePhone = true)
        SectionCard(title = "The last $count months", subtitle = "A day on average in each month. Tap one for more") {
            val six = UseMonths.last(months, YearMonth.from(start), count)
            var tapped by rememberSaveable { mutableStateOf<String?>(null) }
            MonthBars(six, budget = monthBudget) { tapped = it.month }
            UseMonths.average(six)?.let { avg ->
                val low = six.filter { it.perDay != null }.takeIf { it.size >= 2 }?.minByOrNull { it.perDay ?: 0L }
                Spacer(Modifier.height(6.dp))
                Text(
                    "On average ${UseWords.short(avg)} a day" + (low?.let { " · the lowest ${UseWords.short(it.perDay ?: 0L)} in " + YearMonth.parse(it.month).month.getDisplayName(TextStyle.FULL, Locale.getDefault()) } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textMuted,
                )
            }
            Spacer(Modifier.height(10.dp))
            ChartKey(all = true, distracting = true, outline = null, budget = "budget · ${UseWords.compact((monthBudget / 60).toInt())}")
            tapped?.let { key -> six.firstOrNull { it.month == key } }?.let { month ->
                MonthGlance(
                    month,
                    before = months[YearMonth.parse(month.month).minusMonths(1).toString()],
                    useDays = use.days,
                    labels = labels,
                    distractingApps = use.distractingApps,
                    onOpen = {
                        tapped = null
                        go(UsePeriod.MONTH, YearMonth.parse(month.month).atDay(1))
                    },
                    onDismiss = { tapped = null },
                )
            }
        }
    } else SectionCard(
        title = if (period == UsePeriod.DAY) "By the hour" else "By the day",
        subtitle = buildString {
            if (period == UsePeriod.WEEK) {
                append(if (weekWhole) "Each day's time on the phone, with the part in distracting apps" else "Each day's time in distracting apps")
            } else {
                append("All of it, and the part in distracting apps")
            }
            if (comparison?.slots?.isNotEmpty() == true) append("; outlined, $against")
            if (period == UsePeriod.DAY) append(". A dot over an hour for its unlocks; tap an hour to see it") else append(". Tap a day to see it against ${dayWords(versus)}")
        },
    ) {
        val todayIndex = dates.indexOf(today).takeIf { it >= 0 && period != UsePeriod.DAY }
        if (period == UsePeriod.WEEK) {
            SegmentedChoice(options = listOf("On the phone", "Distracting"), selected = if (weekWhole) 0 else 1, onSelect = { weekWhole = it == 0 })
            Spacer(Modifier.height(12.dp))
        }
        // A week in distracting apps alone: those bars, and those outlines.
        val distractingOnly = period == UsePeriod.WEEK && !weekWhole
        val weekBudget = if (period == UsePeriod.WEEK) dailyBudgetSeconds(homeStyle, weekWhole) else null
        // A day's hour tapped, to read its minutes and unlocks under the chart.
        var hour by remember(start) { mutableStateOf<Int?>(null) }
        val context = LocalContext.current
        Bars(
            slots = if (distractingOnly) totals.slots.map { (_, d, u) -> Triple(d, d, u) } else totals.slots,
            ghost = if (distractingOnly) comparison?.distracted else comparison?.slots,
            figures = if (period == UsePeriod.WEEK) { i -> totals.slots[i].let { if (distractingOnly) it.second else it.first }.takeIf { dates[i] <= today }?.let(::barTime) } else null,
            axis = { i ->
                when (period) {
                    UsePeriod.DAY -> null
                    UsePeriod.WEEK -> dates[i].dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
                    UsePeriod.MONTH -> null
                }
            },
            // Days of a month and hours of a day are too narrow for their numbers: every week's first day, and
            // every second hour, go in a row of their own, every sixth hour with a faint line to find them by.
            axisEvery = when (period) {
                UsePeriod.MONTH -> 7
                UsePeriod.DAY -> 2
                UsePeriod.WEEK -> null
            },
            groupLabel = if (period == UsePeriod.DAY) { i -> "$i" } else { i -> "${i + 1}" },
            guideEvery = if (period == UsePeriod.DAY) 6 else null,
            marks = if (period == UsePeriod.DAY) totals.slots.map { it.third } else null,
            budget = weekBudget,
            showYAxis = period == UsePeriod.DAY,
            picked = if (period == UsePeriod.DAY) hour else todayIndex,
            onPick = when (period) {
                UsePeriod.DAY -> { i -> hour = if (hour == i) null else i }
                UsePeriod.WEEK -> { i -> if (dates[i] <= today) weekGlance = dates[i].toEpochDay() }
                UsePeriod.MONTH -> { i -> openDay(dates[i]) }
            },
        )
        Spacer(Modifier.height(10.dp))
        // What the grey, the clay rose, the outlines and the budget line are.
        ChartKey(
            all = !distractingOnly,
            distracting = true,
            outline = against.takeIf { comparison?.slots?.isNotEmpty() == true },
            budget = weekBudget?.let { "budget · ${UseWords.compact((it / 60).toInt())}" },
        )
        // A day of the week tapped: it against its own day of what the week is set against, the week still behind.
        weekGlance?.let(LocalDate::ofEpochDay)?.let { date ->
            val (dayVersus, dayPicked) = UsePeriods.dayOfWeekVersus(date, versus)
            WeekDayGlance(
                date = date,
                totals = UsePeriods.totals(use.days, listOf(date), slotsByHour = true, untilHour = if (date == today) nowHour else null),
                then = UsePeriods.compare(use.days, UsePeriod.DAY, date, dayVersus, today, nowHour, dayPicked),
                against = if (dayVersus == Versus.PICKED && dayPicked != null) "the " + dayPicked.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " before" else versusWords(UsePeriod.DAY, dayVersus, false, date),
                wholePhone = weekWhole,
                labels = labels,
                distractingApps = use.distractingApps,
                limitedApps = limitedApps,
                today = today,
                onOpen = {
                    weekGlance = null
                    openDay(date)
                },
                onDismiss = { weekGlance = null },
            )
        }
        if (period == UsePeriod.DAY) {
            // The hour tapped, in words; until then, the day's unlocks.
            Spacer(Modifier.height(10.dp))
            Text(
                hour?.let { h ->
                    val (all, distracting, unlocks) = totals.slots[h]
                    "${app.bedtime.ui.formatMinuteOfDay(context, h * 60)}–${app.bedtime.ui.formatMinuteOfDay(context, (h + 1) % 24 * 60)} · " +
                        "${barTime(all)} on the phone, ${barTime(distracting)} distracting · " + if (unlocks == 1) "1 unlock" else "$unlocks unlocks"
                } ?: totals.unlocks?.let { n -> (if (n == 1) "1 unlock" else "$n unlocks") + (totals.slots.maxOfOrNull { it.third }?.takeIf { it > 0 }?.let { ", the most $it in an hour" } ?: "") }.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = if (hour != null) c.textNormal else c.textMuted,
            )
        }
        if (period == UsePeriod.DAY) {
            // The day's worst hours, and those of what it's set against: the average day this year from the days kept.
            val here = UsePeriods.mostDistracted(totals.slots.map { it.second })
            val there = UsePeriods.mostDistracted(if (versus == Versus.YEAR_AVG) UsePeriods.yearHours(use.days, start) else comparison?.distracted.orEmpty())
            if (here.isNotEmpty() || there.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Most distracted", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
                if (here.isNotEmpty()) HoursLine(if (start == today) "today" else "this day", here)
                if (there.isNotEmpty()) HoursLine(against, there)
            }
        }
        if (period == UsePeriod.WEEK) {
            Spacer(Modifier.height(16.dp))
            Text("The last eight weeks", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
            Spacer(Modifier.height(8.dp))
            val weeks = (7L downTo 0L).map { back -> UsePeriods.shift(UsePeriod.WEEK, start, -back) }
            Bars(
                slots = weeks.map { w -> UsePeriods.totals(use.days, UsePeriods.dates(UsePeriod.WEEK, w), slotsByHour = false).let { Triple(it.total, it.distracting, 0) } },
                ghost = null,
                axis = { i -> weeks[i].format(DateTimeFormatter.ofPattern("d/M")) },
                picked = weeks.lastIndex,
                    height = 56,
                onPick = { i -> startDay = weeks[i].toEpochDay() },
            )
        }
    }

    var everything by rememberSaveable { mutableStateOf(false) }
    val ranked = totals.apps.filterValues { it >= 60 }.toList().sortedByDescending { it.second }
    // "Was it worth it?" over the period, beside each app with enough answers.
    val worthAnswers by app.bedtime.data.Repository.get(LocalContext.current).worth.collectAsStateWithLifecycle(initialValue = emptyList())
    val periodDays = remember(dates) { dates.map { it.toEpochDay() }.toSet() }
    val worthOf = remember(worthAnswers, periodDays) { worthAnswers.filter { it.day in periodDays && it.app != null }.groupBy { it.app!! } }
    SectionCard(
        title = "Apps",
        subtitle = if (use.fromAndroid) "Time and opens, and the change against $against; distracting ones marked" else "Only your distracting apps are counted without usage access",
    ) {
        (if (everything) ranked else ranked.take(8)).forEach { (pkg, seconds) ->
            AppRow(
                label = labels[pkg] ?: pkg,
                seconds = seconds,
                opens = totals.opens[pkg] ?: 0,
                then = comparison?.let { it.apps[pkg] ?: 0L },
                distracting = pkg in use.distractingApps,
                limited = pkg in limitedApps,
                worth = worthOf[pkg]?.let { app.bedtime.data.Worth.words(it) },
            )
        }
        if (ranked.isEmpty()) Text("Nothing here.", style = MaterialTheme.typography.bodyMedium, color = c.textFaint, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(4.dp))
        LinkLine(
            if (use.distractingApps.isEmpty()) "No distracting apps chosen yet. Choose them" else "Which apps are distracting",
            strong = use.distractingApps.isEmpty(),
        ) { onOpen(app.bedtime.Routes.DISTRACTION) }
        if (ranked.size > 8) {
            Text(
                if (everything) "Fewer" else "All ${ranked.size}",
                style = MaterialTheme.typography.labelLarge,
                color = c.accentText,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable { everything = !everything }.padding(vertical = 6.dp),
            )
        }
    }
}

/** Whose hours, and which: "today · 9–10 and 20–21". */
@Composable
private fun HoursLine(whose: String, hours: List<Int>) {
    val c = Obsidian.colors
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(whose, style = MaterialTheme.typography.bodyMedium, color = c.textFaint, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(UsePeriods.hourWords(hours), style = MaterialTheme.typography.bodyMedium, color = c.textNormal)
    }
}

/**
 * The heatmap's one scale: green for no time, cream at your budget, and red at the month's worst day,
 * so the reddest is always the worst there was. Mixed in Oklab, so the steps between look even.
 */
internal object HeatColours {
    // The app's own sage, cream and clay rose, so the worst day is the colour distracting time always is.
    private val GREEN = Color(0xFF58A87C)
    private val CREAM = Color(0xFFD7C0A3)
    private val RED = Color(0xFFD9826F)

    /** [seconds] on the month's scale: [budget] at cream, [most] (the month's worst) at red; red only past the budget. */
    fun at(seconds: Long, budget: Long, most: Long): Color {
        val within = budget.coerceAtLeast(1)
        return if (seconds <= within || most <= within) {
            mix(GREEN, CREAM, (seconds.toFloat() / within).coerceIn(0f, 1f))
        } else {
            mix(CREAM, RED, ((seconds - within).toFloat() / (most - within)).coerceIn(0f, 1f))
        }
    }

    private fun mix(from: Color, to: Color, t: Float): Color {
        val x = oklab(from)
        val y = oklab(to)
        val m = FloatArray(3) { x[it] + (y[it] - x[it]) * t }
        return fromOklab(m)
    }

    private fun lin(c: Float) = if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    private fun gamma(c: Float) = (if (c <= 0.0031308f) 12.92f * c else 1.055f * Math.pow(c.toDouble(), 1 / 2.4).toFloat() - 0.055f).coerceIn(0f, 1f)

    private fun oklab(c: Color): FloatArray {
        val r = lin(c.red); val g = lin(c.green); val b = lin(c.blue)
        val l = Math.cbrt((0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b))
        val m = Math.cbrt((0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b))
        val s = Math.cbrt((0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b))
        return floatArrayOf(
            (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat(),
            (1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s).toFloat(),
            (0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s).toFloat(),
        )
    }

    private fun fromOklab(lab: FloatArray): Color {
        val l = lab[0] + 0.3963377774f * lab[1] + 0.2158037573f * lab[2]
        val m = lab[0] - 0.1055613458f * lab[1] - 0.0638541728f * lab[2]
        val s = lab[0] - 0.0894841775f * lab[1] - 1.2914855480f * lab[2]
        val l3 = l * l * l; val m3 = m * m * m; val s3 = s * s * s
        return Color(
            gamma(4.0767416621f * l3 - 3.3077115913f * m3 + 0.2309699292f * s3),
            gamma(-1.2684380046f * l3 + 2.6097574011f * m3 - 0.3413193965f * s3),
            gamma(-0.0041960863f * l3 - 0.7034186147f * m3 + 1.7076147010f * s3),
        )
    }
}

/** What the month's heatmap shows: time on the phone, in distracting apps, or unlocks. */
internal enum class HeatOf { PHONE, DISTRACTING, UNLOCKS }

/** The unlocks a day you mean to keep under, from the home screen's tracker or the lock screen's; null for none. */
internal fun unlockBudgetOf(style: app.bedtime.data.HomeStyle): Int? = listOfNotNull(style.useWidget, style.lockUseWidget).firstNotNullOfOrNull { it.unlockBudget }

/**
 * The month a day at a time, each coloured by its time against the tracker's daily budget: green
 * within it, cream at it, deepening to red at the month's worst day. A tap shows that day at a
 * glance. Under it, the scale in times, the month's most, and the budget it's set against.
 */
@Composable
private fun MonthHeat(
    heat: List<HeatDay>,
    style: app.bedtime.data.HomeStyle,
    of: HeatOf,
    onOf: (HeatOf) -> Unit,
    onDay: (LocalDate) -> Unit,
    onBudget: (Boolean, Int) -> Unit,
    onUnlockBudget: (Int) -> Unit,
    today: LocalDate,
) {
    val c = Obsidian.colors
    val unlocks = of == HeatOf.UNLOCKS
    val wholePhone = of == HeatOf.PHONE
    // Your budget where you have one, on the home screen's tracker or the lock screen's.
    val widget = listOfNotNull(style.useWidget, style.lockUseWidget).firstOrNull { it.chosen(wholePhone) } ?: style.useWidget
    val unlockBudget = unlockBudgetOf(style)
    // Each against its own budget: the phone's, the distracting apps', or the unlocks'.
    val budget = if (unlocks) (unlockBudget ?: UseWidget.SUGGESTED_UNLOCKS).toLong() else widget.allowance(wholePhone) * 60L
    val chosen = if (unlocks) unlockBudget != null else widget.chosen(wholePhone)
    fun narrow(n: Long) = if (unlocks) "$n" else UseWords.compact((n / 60).toInt())
    val budgetWords = if (unlocks) "$budget unlocks" else formatMinutes(budget / 60)
    var settingBudget by remember { mutableStateOf(false) }
    if (settingBudget) {
        if (unlocks) {
            BudgetDialog("Unlocks in a day", budget.toInt(), UseWords.UNLOCK_BUDGETS, UseWords.UNLOCK_RANGE, { "$it" }, onDismiss = { settingBudget = false }) { n ->
                settingBudget = false
                onUnlockBudget(n)
            }
        } else {
            BudgetDialog(
                if (wholePhone) "A day on the phone" else "A day in distracting apps",
                widget.allowance(wholePhone),
                if (wholePhone) UseWords.PHONE_BUDGETS else UseWords.DISTRACTING_BUDGETS,
                UseWords.BUDGET_RANGE,
                UseWords::compact,
                onDismiss = { settingBudget = false },
            ) { minutes ->
                settingBudget = false
                onBudget(wholePhone, minutes)
            }
        }
    }
    // The worst day of the month is the reddest; within your budget, nothing is red.
    val top = UseHeat.most(heat)?.amount ?: 0L
    fun colour(n: Long): Color = HeatColours.at(n, budget, top)
    // No title: the days say what they are, and the whole month fits on opening.
    SectionCard {
        SegmentedChoice(options = listOf("On the phone", "Distracting", "Unlocks"), selected = of.ordinal, onSelect = { onOf(HeatOf.entries[it]) })
        Spacer(Modifier.height(10.dp))
        // Monday first, as the weeks are.
        Row(Modifier.fillMaxWidth()) {
            java.time.DayOfWeek.entries.forEach { d ->
                Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = c.textFaint, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
        val lead = heat.first().date.dayOfWeek.value - 1
        val cells: List<HeatDay?> = List(lead) { null } + heat
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val day = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f)) {
                        if (day != null) {
                            val seconds = day.amount
                            val shape = RoundedCornerShape(8.dp)
                            // Today stands out, outlined in the accent, and always opens.
                            val isToday = day.date == today
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(shape)
                                    .background(if (seconds != null && seconds > 0) colour(seconds) else Color.Transparent)
                                    .border(if (isToday) 2.dp else 1.dp, if (isToday) c.accent else c.border.copy(alpha = if (seconds == null) 0.4f else 0.8f), shape)
                                    .then(if (seconds != null || isToday) Modifier.clickable(onClickLabel = "this day at a glance") { onDay(day.date) } else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                // Dark numbers on the light end of the scale, light ones on the rest.
                                val filled = seconds != null && seconds > 0
                                Text(
                                    "${day.date.dayOfMonth}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isToday) androidx.compose.ui.text.font.FontWeight.Bold else null,
                                    color = when {
                                        filled && colour(seconds ?: 0).luminance() > 0.45f -> Color(0xFF2A2A2A)
                                        filled -> Color.White
                                        seconds == null && !isToday -> c.textFaint
                                        else -> c.textNormal
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // The scale itself, in times: nothing, your budget where it falls, and the month's most.
        val end = maxOf(top, budget)
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Brush.horizontalGradient((0..24).map { colour(end * it / 24) })))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val at = (budget.toFloat() / end).coerceIn(0.05f, 0.95f)
            Text("0", style = MaterialTheme.typography.labelSmall, color = c.textFaint)
            Spacer(Modifier.weight(at))
            Text("${narrow(budget)} budget", style = MaterialTheme.typography.labelSmall, color = c.textFaint)
            Spacer(Modifier.weight(1f - at))
            if (top > budget) Text(narrow(top), style = MaterialTheme.typography.labelSmall, color = c.textFaint)
        }
        Spacer(Modifier.height(6.dp))
        // The budget it's set against, and a way to choose it: until you have, a nudge to, on its own line.
        val what = when (of) {
            HeatOf.PHONE -> " on the phone"
            HeatOf.DISTRACTING -> " in distracting apps"
            HeatOf.UNLOCKS -> ""
        }
        if (!chosen) {
            LinkLine("No budget chosen yet, so $budgetWords a day$what is suggested. Choose yours", strong = true) { settingBudget = true }
        }
        // Today, so far, a way into its page; beside it, the budget, to change it.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val day = heat.firstOrNull { it.date == today }
            Box(Modifier.weight(1f)) {
                day?.let {
                    LinkLine("Today so far: " + if (unlocks) UseWords.unlocks((it.amount ?: 0).toInt(), budget.toInt()) else "${UseWords.short(it.amount ?: 0)} of $budgetWords", strong = true) { onDay(today) }
                }
            }
            if (chosen) {
                Text(
                    "Budget ›",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "change the budget") { settingBudget = true }.padding(vertical = 6.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

/** A line that leads somewhere, with "›": in the accent when it asks for something still to do ([strong]). */
@Composable
private fun LinkLine(text: String, strong: Boolean, onClick: () -> Unit) {
    val c = Obsidian.colors
    Text(
        "$text ›",
        style = MaterialTheme.typography.bodySmall,
        color = if (strong) c.accentText else c.textMuted,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    )
}

/**
 * A day from the month at a glance: its time on the phone or in distracting apps ([wholePhone]), and
 * the five apps that took most of it; then the whole day, if you want it. Days older than those kept
 * have only their total.
 */
@Composable
private fun DayGlance(
    date: LocalDate,
    day: UseDay?,
    total: Long?,
    wholePhone: Boolean,
    labels: Map<String, String>,
    distractingApps: Set<String>,
    limitedApps: Set<String>,
    today: LocalDate,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Obsidian.colors
    if (day == null) {
        // Only the day's total, this far back.
        app.bedtime.ui.minimal.HomeSheetDialog(onDismiss) {
            app.bedtime.ui.minimal.HomeSheet(c.bgPrimary, c.textFaint) {
                Text(periodLabel(UsePeriod.DAY, date, today), style = MaterialTheme.typography.titleLarge, color = c.textNormal)
                Spacer(Modifier.height(10.dp))
                Text(UseWords.short(total ?: 0L) + if (wholePhone) " on the phone" else " in distracting apps", style = MaterialTheme.typography.titleMedium, color = c.textNormal)
                Text("Only the day's total is kept this far back.", style = MaterialTheme.typography.bodySmall, color = c.textFaint)
            }
        }
        return
    }
    DaySheet(
        date, UsePeriods.totals(mapOf(date.toEpochDay() to day), listOf(date), slotsByHour = true), then = null, against = null,
        wholePhone, labels, distractingApps, today, onOpen, onDismiss,
    )
}

/** A time narrow enough to stand over a day's bar: "45m", "2h", "2h05". */
internal fun barTime(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 60 -> "${minutes}m"
        minutes % 60 == 0L -> "${minutes / 60}h"
        else -> "${minutes / 60}h" + "%02d".format(minutes % 60)
    }
}

/** What a week's day is set against, said of any day: "the same day a week before", "your usual one", "a year back". */
private fun dayWords(versus: Versus): String = when (versus) {
    Versus.USUAL -> "your usual one of that weekday"
    Versus.YEAR -> "the same day a year back"
    else -> "the same day a week before"
}

/**
 * A day of the week, set against its own day of the comparison: its three figures and how each moved,
 * then the apps that took most of it with their change; the whole day a tap further.
 */
@Composable
private fun WeekDayGlance(
    date: LocalDate,
    totals: app.bedtime.data.UseTotals,
    then: UseComparison?,
    against: String,
    wholePhone: Boolean,
    labels: Map<String, String>,
    distractingApps: Set<String>,
    limitedApps: Set<String>,
    today: LocalDate,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) = DaySheet(date, totals, then, against, wholePhone, labels, distractingApps, today, onOpen, onDismiss)

/**
 * A day tapped in insights, as a sheet like the one from the dots: distracting time and the phone at
 * all, each with how it moved against [against]; the day's hours, the compared day outlined behind and
 * a dot for unlocks, an hour a tap away; the apps used most (three, or six with "more"); and the whole day.
 */
@Composable
private fun DaySheet(
    date: LocalDate,
    totals: app.bedtime.data.UseTotals,
    then: UseComparison?,
    against: String?,
    wholePhone: Boolean,
    labels: Map<String, String>,
    distractingApps: Set<String>,
    today: LocalDate,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Obsidian.colors
    val context = LocalContext.current
    var hour by remember { mutableStateOf<Int?>(null) }
    var more by remember { mutableStateOf(false) }
    val top = totals.apps.filter { (pkg, seconds) -> seconds >= 60 && (wholePhone || pkg in distractingApps) }
        .toList().sortedByDescending { it.second }.take(6)
    app.bedtime.ui.minimal.HomeSheetDialog(onDismiss) {
        app.bedtime.ui.minimal.HomeSheet(c.bgPrimary, c.textFaint) {
            Text(periodLabel(UsePeriod.DAY, date, today), style = MaterialTheme.typography.titleLarge, color = c.textNormal)
            against?.let { Text("Against $it" + if (date == today) ", so far" else "", style = MaterialTheme.typography.bodySmall, color = c.textFaint) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlanceCard(UseWords.short(totals.distracting), listOfNotNull("distracting", moved(totals.distracting, then?.distracting)).joinToString(" · "), c.distracting, Modifier.weight(1f))
                GlanceCard(UseWords.short(totals.total), listOfNotNull("on the phone", moved(totals.total, then?.total)).joinToString(" · "), c.textNormal, Modifier.weight(1f))
            }
            if (totals.slots.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Bars(
                    slots = totals.slots,
                    ghost = then?.slots?.takeIf { it.isNotEmpty() },
                    axis = { null },
                    picked = hour,
                    height = 64,
                    onPick = { i -> hour = if (hour == i) null else i },
                    axisEvery = 2,
                    groupLabel = { i -> "$i" },
                    guideEvery = 6,
                    marks = totals.slots.map { it.third },
                    showYAxis = true,
                )
                Spacer(Modifier.height(8.dp))
                val picked = hour
                Text(
                    if (picked != null) {
                        val (all, distracting, unlocks) = totals.slots[picked]
                        "${app.bedtime.ui.formatMinuteOfDay(context, picked * 60)}–${app.bedtime.ui.formatMinuteOfDay(context, (picked + 1) % 24 * 60)} · " +
                            "${barTime(all)} on the phone, ${barTime(distracting)} distracting · " + if (unlocks == 1) "1 unlock" else "$unlocks unlocks"
                    } else {
                        listOfNotNull(
                            totals.unlocks?.let { n ->
                                (if (n == 1) "1 unlock" else "$n unlocks") + (then?.unlocks?.let { was -> (n - was).let { d -> if (d > 0) ", ↑ $d" else if (d < 0) ", ↓ ${-d}" else "" } } ?: "")
                            },
                            against?.takeIf { then?.slots?.isNotEmpty() == true }?.let { "outlined, $it" },
                            "tap an hour to see it",
                        ).joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (picked != null) c.textNormal else c.textFaint,
                )
            }
            if (top.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Used most", style = MaterialTheme.typography.labelLarge, color = c.textFaint)
                Spacer(Modifier.height(8.dp))
                val most = top.first().second.coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    top.take(if (more) 6 else 3).forEach { (pkg, seconds) ->
                        Column {
                            Row(verticalAlignment = Alignment.Bottom) {
                                VerbatimText(labels[pkg] ?: pkg, style = MaterialTheme.typography.bodyMedium, color = c.textNormal)
                                Text(" · ${totals.opens[pkg] ?: 0} opens", style = MaterialTheme.typography.labelSmall, color = c.textFaint, modifier = Modifier.weight(1f))
                                Text(UseWords.short(seconds), style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
                                then?.let { moved(seconds, it.apps[pkg] ?: 0L) }?.let { Text(" $it", style = MaterialTheme.typography.labelSmall, color = c.textFaint) }
                            }
                            Spacer(Modifier.height(4.dp))
                            Box(
                                Modifier.fillMaxWidth(seconds.toFloat() / most).height(5.dp).clip(RoundedCornerShape(50))
                                    .background(if (pkg in distractingApps) c.distracting else c.textNormal.copy(alpha = 0.25f)),
                            )
                        }
                    }
                }
                if (top.size > 3) {
                    Text(
                        if (more) "Fewer" else "More",
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textFaint,
                        modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { more = !more }.padding(vertical = 6.dp),
                    )
                }
            }
            SheetPill("The whole day ›", onOpen)
        }
    }
}

/** A figure on a small card of its own: the time, big, and what it is under it. */
@Composable
private fun GlanceCard(value: String, label: String, valueColour: Color, modifier: Modifier, compact: Boolean = false) {
    val c = Obsidian.colors
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(c.textNormal.copy(alpha = 0.06f)).padding(horizontal = if (compact) 11.dp else 14.dp, vertical = 12.dp)) {
        Text(value, style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, color = valueColour, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textFaint, maxLines = 1)
    }
}

/** The way on from a sheet, at its foot: the whole day, the month. */
@Composable
private fun SheetPill(label: String, onClick: () -> Unit) {
    val c = Obsidian.colors
    Box(
        Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.1f))
            .border(1.dp, c.accent.copy(alpha = 0.5f), RoundedCornerShape(50)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = c.accentText) }
}

/** How a time moved against [then]: "↑ 18m", "↓ 10m", or "the same"; nothing with nothing to compare. */
private fun moved(now: Long, then: Long?): String? = then?.let {
    val d = now - it
    when {
        kotlin.math.abs(d) < 60 -> "the same"
        d > 0 -> "↑ ${barTime(d)}"
        else -> "↓ ${barTime(-d)}"
    }
}

/** A day's budget, in minutes or unlocks ([format]): a few usual amounts ([presets]), or any other in [range]. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BudgetDialog(
    title: String,
    current: Int,
    presets: List<Int>,
    range: IntRange,
    format: (Int) -> String,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    val c = Obsidian.colors
    var minutes by remember { mutableIntStateOf(current) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSecondary,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { m ->
                        val on = m == minutes
                        Text(
                            format(m),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) c.bgPrimary else c.textMuted,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (on) c.accent else Color.Transparent)
                                .border(1.dp, if (on) c.accent else c.border, RoundedCornerShape(50))
                                .clickable { minutes = m }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                app.bedtime.ui.components.NumberStepper(minutes, { minutes = it }, range, step = 5, format = format)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(minutes) }) { Text("Save", color = c.accentText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
    )
}

/** "today", "yesterday", "wednesday 21 october"; "this week", "last week", "19 – 25 october"; "october", "october 2025". */
internal fun periodLabel(period: UsePeriod, start: LocalDate, today: LocalDate, short: Boolean = false): String {
    // Short, for the line it shares with day, week and month: "wed 25 nov", "16–22 nov", "nov 2025".
    val weekday = if (short) "EEE" else "EEEE"
    val month = if (short) "MMM" else "MMMM"
    return when (period) {
        UsePeriod.DAY -> when (start) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> start.format(DateTimeFormatter.ofPattern(if (start.year == today.year) "$weekday d $month" else "$weekday d $month yyyy", Locale.getDefault()))
        }
        UsePeriod.WEEK -> {
            val thisWeek = UsePeriods.start(UsePeriod.WEEK, today)
            when (start) {
                thisWeek -> "this week"
                thisWeek.minusWeeks(1) -> "last week"
                else -> {
                    val end = start.plusDays(6)
                    val from = if (start.month == end.month) start.dayOfMonth.toString() else start.format(DateTimeFormatter.ofPattern("d $month", Locale.getDefault()))
                    "$from – " + end.format(DateTimeFormatter.ofPattern("d $month", Locale.getDefault()))
                }
            }
        }
        UsePeriod.MONTH -> start.format(DateTimeFormatter.ofPattern(if (start.year == today.year) "MMMM" else "$month yyyy", Locale.getDefault()))
    }
}

/** Day, week or month, small enough to share a line with the period's name and arrows. */
@Composable
private fun PeriodChoice(period: UsePeriod, onPick: (UsePeriod) -> Unit) {
    val c = Obsidian.colors
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(c.bgSecondary).padding(3.dp)) {
        listOf(UsePeriod.DAY to "Day", UsePeriod.WEEK to "Week", UsePeriod.MONTH to "Month").forEach { (p, label) ->
            val on = p == period
            Box(
                Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) c.interactive else Color.Transparent)
                    .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onPick(p) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (on) c.textNormal else c.textMuted,
                    fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                )
            }
        }
    }
}

/** What the period is set against, in words: "yesterday", "your usual wednesday", "the month before", "a year back". */
internal fun versusWords(period: UsePeriod, versus: Versus, current: Boolean, start: LocalDate, picked: LocalDate? = null): String = when (versus) {
    Versus.LAST -> when (period) {
        UsePeriod.DAY -> if (current) "yesterday" else "the day before"
        UsePeriod.WEEK -> if (current) "last week" else "the week before"
        UsePeriod.MONTH -> if (current) "last month" else "the month before"
    }
    Versus.USUAL -> when (period) {
        UsePeriod.DAY -> "your usual " + start.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        UsePeriod.WEEK -> "your usual week"
        UsePeriod.MONTH -> "your usual month"
    }
    Versus.YEAR -> "a year back"
    Versus.WEEK_AVG -> "your 7-day average"
    Versus.MONTH_AVG -> "your 30-day average"
    Versus.YEAR_AVG -> "your average day this year"
    Versus.PICKED -> picked?.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())) ?: "a day you pick"
}

/** Android's own calendar, for a day to compare with: any day up to [latest]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPickerDialog(initial: LocalDate, latest: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val c = Obsidian.colors
    val utc = java.time.ZoneOffset.UTC
    val last = latest.atStartOfDay(utc).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.coerceAtMost(latest).atStartOfDay(utc).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= last
        },
    )
    LowercaseStrings {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { onPick(java.time.Instant.ofEpochMilli(it).atZone(utc).toLocalDate()) } }) {
                    Text("Compare", color = c.accentText)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.textMuted) } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun Step(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Obsidian.colors
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) c.textNormal else c.textFaint.copy(alpha = 0.4f))
    }
}

/** The user's daily budget in seconds, for either the whole phone or distracting apps. */
private fun dailyBudgetSeconds(style: app.bedtime.data.HomeStyle, wholePhone: Boolean): Long {
    val widget = listOfNotNull(style.useWidget, style.lockUseWidget).firstOrNull { it.chosen(wholePhone) } ?: style.useWidget
    return widget.allowance(wholePhone) * 60L
}

/** A figure, what it stands for, and how it moved as a compact semantic pill: less in sage, more in clay rose. */
@Composable
private fun Figure(value: String, label: String, now: Long?, then: Long?, modifier: Modifier) {
    val c = Obsidian.colors
    Column(modifier) {
        Text(value, fontSize = 21.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = c.textNormal)
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textFaint)
        Spacer(Modifier.height(5.dp))
        val change = if (now != null && then != null) UsePeriods.change(now, then) else null
        val (pillBg, pillFg, pillText) = when {
            change == null -> Triple(Color.Transparent, Color.Transparent, " ")
            change == 0 -> Triple(c.interactive, c.textFaint, "= same")
            change < 0 -> Triple(c.accent.copy(alpha = 0.14f), c.accentText, "↓ ${-change}%")
            else -> Triple(c.distracting.copy(alpha = 0.16f), c.distracting, "↑ $change%")
        }
        Text(
            pillText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            color = pillFg,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(pillBg)
                .padding(horizontal = if (change != null) 7.dp else 0.dp, vertical = 2.dp),
        )
    }
}

/**
 * Columns, one a slot: all of it in the soft tone, the distracting part in clay rose from the foot, the
 * compared period as a faint outline behind, and an optional dashed daily [budget] line across the bars.
 */
@Composable
private fun Bars(
    slots: List<Triple<Long, Long, Int>>,
    ghost: List<Long>?,
    axis: (Int) -> String?,
    picked: Int?,
    height: Int = 110,
    onPick: ((Int) -> Unit)? = null,
    /** Labels only every so many slots, in a row under the bars, each as wide as its slots: for narrow ones. */
    axisEvery: Int? = null,
    /** Each slot's own figure over its bar, its time; null for none. */
    figures: ((Int) -> String?)? = null,
    /** With [axisEvery], each group's label, from its first slot; the day of the month by default. */
    groupLabel: (Int) -> String = { "${it + 1}" },
    /** Faint lines every so many slots, to find a slot by: a day's 6, 12 and 18. */
    guideEvery: Int? = null,
    /** A dot over each slot as big as its count against the most: a day's unlocks by the hour. */
    marks: List<Int>? = null,
    /** Optional daily budget target in seconds, drawn as a horizontal dashed sage line across the bar area. */
    budget: Long? = null,
    /** Adds a compact Y-axis (top, half, 0) and faint horizontal guide lines so hourly bar heights have clear scale. */
    showYAxis: Boolean = false,
) {
    val c = Obsidian.colors
    val rawMost = maxOf(slots.maxOfOrNull { it.first } ?: 0L, ghost?.maxOrNull() ?: 0L, budget ?: 0L).coerceAtLeast(1)
    val most = if (showYAxis) hourAxisCeiling(rawMost) else rawMost
    val gap = if (slots.size > 10) 2.dp else 6.dp
    val mostMarks = marks?.maxOrNull()?.coerceAtLeast(1) ?: 1
    val budgetLineColor = c.accentText.copy(alpha = 0.65f)
    val yAxisWidth = 28.dp
    val yAxisGap = 6.dp
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        if (showYAxis) {
            Column(
                Modifier
                    .width(yAxisWidth)
                    .padding(bottom = if (axisEvery == null) 20.dp else 0.dp)
                    .height(height.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text(barTime(most), style = MaterialTheme.typography.labelSmall, color = c.textFaint, maxLines = 1, softWrap = false)
                Text(barTime(most / 2), style = MaterialTheme.typography.labelSmall, color = c.textFaint, maxLines = 1, softWrap = false)
                Text("0", style = MaterialTheme.typography.labelSmall, color = c.textFaint, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(yAxisGap))
        }
        Row(
            Modifier.weight(1f).then(
                if (guideEvery != null) {
                    Modifier.drawBehind {
                        val g = gap.toPx()
                        val slot = (size.width - g * (slots.size - 1)) / slots.size
                        (guideEvery until slots.size step guideEvery).forEach { i ->
                            val x = i * (slot + g) - g / 2
                            drawLine(c.border, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), strokeWidth = 1.dp.toPx())
                        }
                    }
                } else {
                    Modifier
                },
            ),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Bottom,
        ) {
            slots.forEachIndexed { i, (all, distracting, unlocks) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).then(if (onPick != null) Modifier.clickable { onPick(i) } else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (figures != null) {
                        Text(figures(i) ?: "", style = MaterialTheme.typography.labelSmall, color = if (i == picked) c.textNormal else c.textMuted, maxLines = 1, softWrap = false)
                        Spacer(Modifier.height(4.dp))
                    }
                    if (marks != null) {
                        // Unlocks: none, no dot; the most in an hour, the biggest.
                        Box(Modifier.height(10.dp), contentAlignment = Alignment.Center) {
                            val n = marks.getOrNull(i) ?: 0
                            if (n > 0) {
                                Box(Modifier.size((3 + 5f * n / mostMarks).dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.textNormal.copy(alpha = if (i == picked) 0.9f else 0.5f)))
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(height.dp)
                            .drawBehind {
                                if (showYAxis) {
                                    val guide = c.border.copy(alpha = 0.45f)
                                    val stroke = 0.75.dp.toPx()
                                    drawLine(guide, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), strokeWidth = stroke)
                                    drawLine(guide, androidx.compose.ui.geometry.Offset(0f, size.height / 2f), androidx.compose.ui.geometry.Offset(size.width, size.height / 2f), strokeWidth = stroke)
                                    drawLine(guide, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), strokeWidth = stroke)
                                }
                                if (budget != null && budget > 0) {
                                    val y = size.height * (1f - budget.toFloat() / most)
                                    drawLine(
                                        budgetLineColor,
                                        androidx.compose.ui.geometry.Offset(0f, y),
                                        androidx.compose.ui.geometry.Offset(size.width, y),
                                        strokeWidth = 1.25.dp.toPx(),
                                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                                    )
                                }
                            },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        ghost?.getOrNull(i)?.takeIf { it > 0 }?.let { g ->
                            Box(Modifier.fillMaxWidth().height((height * g.toFloat() / most).dp).border(1.dp, c.textFaint.copy(alpha = 0.7f), RoundedCornerShape(3.dp)))
                        }
                        val bar = (height * all.toFloat() / most).dp
                        Box(Modifier.fillMaxWidth().height(bar).clip(RoundedCornerShape(3.dp)).background(c.textNormal.copy(alpha = if (i == picked) 0.35f else 0.18f))) {
                            val part = if (all > 0) distracting.toFloat() / all else 0f
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar * part).background(c.distracting.copy(alpha = if (i == picked) 1f else 0.8f)))
                        }
                    }
                    if (axisEvery == null) {
                        Spacer(Modifier.height(4.dp))
                        Text(axis(i) ?: "", style = MaterialTheme.typography.labelSmall, color = if (i == picked) c.textNormal else c.textFaint, maxLines = 1)
                    }
                }
            }
        }
    }
    if (axisEvery != null) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = if (showYAxis) yAxisWidth + yAxisGap else 0.dp)) {
            slots.indices.chunked(axisEvery).forEach { group ->
                Text(groupLabel(group.first()), style = MaterialTheme.typography.labelSmall, color = c.textFaint, maxLines = 1, modifier = Modifier.weight(group.size.toFloat()))
            }
        }
    }
}

/** Tidy ceiling in seconds for an hourly Y-axis (10m, 20m, 30m, 40m, or 1h) so the scale reads cleanly. */
internal fun hourAxisCeiling(maxSeconds: Long): Long = when {
    maxSeconds <= 10 * 60L -> 10 * 60L
    maxSeconds <= 20 * 60L -> 20 * 60L
    maxSeconds <= 30 * 60L -> 30 * 60L
    maxSeconds <= 40 * 60L -> 40 * 60L
    else -> 60 * 60L
}

/** A column a month, as tall as its daily average on the phone, the distracting part in clay rose, with optional dashed [budget] line. */
@Composable
private fun MonthBars(months: List<UsageMonth>, budget: Long? = null, onMonth: (UsageMonth) -> Unit) {
    val c = Obsidian.colors
    val most = maxOf(months.maxOf { it.perDay ?: 0L }, budget ?: 0L).coerceAtLeast(1)
    // More than seven are too narrow for a time each and a short name: this month's and the highest's
    // times alone, and each month's first letter.
    val slim = months.size > 7
    val highest = months.indices.maxByOrNull { months[it].perDay ?: 0L }
    val average = UseMonths.average(months)
    val gap = if (slim) 5.dp else 10.dp
    val avgLine = c.textFaint.copy(alpha = 0.5f)
    val budgetLine = c.accentText.copy(alpha = 0.65f)
    Column(Modifier.fillMaxWidth()) {
        // The bars from a shared foot, with the average and daily budget as faint dashed lines behind.
        Row(
            Modifier.fillMaxWidth().height(86.dp).drawBehind {
                average?.let { avg ->
                    val y = size.height - 64.dp.toPx() * avg / most
                    drawLine(avgLine, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
                }
                budget?.takeIf { it > 0 }?.let { b ->
                    val y = size.height - 64.dp.toPx() * b / most
                    drawLine(budgetLine, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1.25.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))
                }
            },
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Bottom,
        ) {
            months.forEachIndexed { i, month ->
                val current = i == months.lastIndex
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).then(if (month.perDay != null) Modifier.clickable(onClickLabel = "this month at a glance") { onMonth(month) } else Modifier),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val all = month.perDay ?: 0L
                    // The day on average, over its bar.
                    if (all > 0 && (!slim || current || i == highest)) Text(barTime(all), style = MaterialTheme.typography.labelSmall, color = if (current) c.textNormal else c.textMuted, maxLines = 1, softWrap = false)
                    val bar = (64 * all.toFloat() / most).dp
                    Box(Modifier.fillMaxWidth().height(bar).clip(RoundedCornerShape(3.dp)).background(c.textNormal.copy(alpha = if (current) 0.3f else 0.16f))) {
                        val part = if (all > 0) (month.distractingPerDay ?: 0L).toFloat() / all else 0f
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar * part).background(c.distracting.copy(alpha = if (current) 1f else 0.7f)))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
            months.forEachIndexed { i, month ->
                val name = YearMonth.parse(month.month).month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                Text(
                    if (slim) name.take(1) else name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == months.lastIndex) c.textNormal else c.textFaint,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** What a chart's marks are: the grey for all of it, clay rose for distracting apps, the outline for what it's set against, and dashed sage for your budget. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChartKey(all: Boolean, distracting: Boolean, outline: String?, budget: String? = null) {
    val c = Obsidian.colors
    @Composable
    fun Swatch(fill: Color?, label: String) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 14.dp, bottom = 4.dp)) {
            Box(
                Modifier.size(10.dp).clip(RoundedCornerShape(2.dp))
                    .then(if (fill != null) Modifier.background(fill) else Modifier.border(1.dp, c.textFaint, RoundedCornerShape(2.dp))),
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = c.textMuted)
        }
    }
    androidx.compose.foundation.layout.FlowRow {
        if (all) Swatch(c.textNormal.copy(alpha = 0.25f), "on the phone")
        if (distracting) Swatch(c.distracting, "in distracting apps")
        if (outline != null) Swatch(null, outline)
        if (budget != null) {
            val lineColor = c.accentText.copy(alpha = 0.75f)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 14.dp, bottom = 4.dp)) {
                Box(
                    Modifier.width(14.dp).height(10.dp).drawBehind {
                        val y = size.height / 2f
                        drawLine(
                            lineColor,
                            androidx.compose.ui.geometry.Offset(0f, y),
                            androidx.compose.ui.geometry.Offset(size.width, y),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
                        )
                    },
                )
                Spacer(Modifier.width(6.dp))
                Text(budget, style = MaterialTheme.typography.labelSmall, color = c.accentText)
            }
        }
    }
}

/**
 * A month from the last ones at a glance: total hours, its day on average on the phone and in
 * distracting apps, against the month before, its calendar heatmap, its most used apps in order,
 * and the way into the whole month.
 */
@Composable
private fun MonthGlance(
    month: UsageMonth,
    before: UsageMonth?,
    useDays: Map<Long, UseDay>,
    labels: Map<String, String>,
    distractingApps: Set<String>,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Obsidian.colors
    val ym = YearMonth.parse(month.month)
    val all = month.perDay ?: 0L
    val distracting = month.distractingPerDay ?: 0L
    fun change(now: Long, then: Long?): String? = then?.takeIf { it > 0 }?.let { UsePeriods.change(now, it) }?.let {
        when {
            it == 0 -> "the same"
            it < 0 -> "↓ ${-it}%"
            else -> "↑ $it%"
        }
    }
    // Each day shaded by its time in distracting apps; the whole phone's, for months kept only that way.
    val shading = month.dailyDistracting.ifEmpty { month.daily }
    val busiest = shading.maxByOrNull { it.value }
    // Apps for this month: from the month's own breakdown, or summed from kept days in that month.
    val appTotals = remember(month, useDays) {
        val raw = month.apps.ifEmpty {
            val from = ym.atDay(1).toEpochDay()
            val to = ym.atEndOfMonth().toEpochDay()
            buildMap<String, Long> {
                (from..to).mapNotNull { useDays[it] }.forEach { d ->
                    d.apps.forEach { (pkg, s) -> if (s > 0) put(pkg, (get(pkg) ?: 0L) + s) }
                }
            }
        }
        raw.filterValues { it >= 60 }.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }
    var moreApps by remember { mutableStateOf(false) }
    app.bedtime.ui.minimal.HomeSheetDialog(onDismiss) {
        app.bedtime.ui.minimal.HomeSheet(c.bgPrimary, c.textFaint) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + ym.year, style = MaterialTheme.typography.titleLarge, color = c.textNormal)
                val subtitle = listOfNotNull(
                    "${UseWords.short(month.total)} total",
                    if (month.total > 0) "${month.distracting * 100 / month.total}% distracting" else null,
                    "${month.days} days",
                    before?.let { "vs " + YearMonth.parse(it.month).month.getDisplayName(TextStyle.SHORT, Locale.getDefault()) },
                ).joinToString(" · ")
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textMuted, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlanceCard(UseWords.short(month.total), "total", c.textNormal, Modifier.weight(1f), compact = true)
                    GlanceCard(UseWords.short(all), listOfNotNull("a day", change(all, before?.perDay)).joinToString(" · "), c.textNormal, Modifier.weight(1f), compact = true)
                    GlanceCard(UseWords.short(distracting), listOfNotNull("distracting/d", change(distracting, before?.distractingPerDay)).joinToString(" · "), c.distracting, Modifier.weight(1f), compact = true)
                }
                if (shading.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    val most = shading.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                    val lead = ym.atDay(1).dayOfWeek.value - 1
                    val cells = List(lead) { null } + (1..ym.lengthOfMonth()).toList()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = c.textFaint, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                            }
                        }
                        cells.chunked(7).forEach { week ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                (week + List(7 - week.size) { null }).forEach { day ->
                                    Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                                        if (day != null) {
                                            val share = (shading[day] ?: 0L).toFloat() / most
                                            Box(
                                                Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))
                                                    .background(if (month.dailyDistracting.isEmpty()) c.textNormal.copy(alpha = 0.06f + 0.4f * share) else c.distracting.copy(alpha = 0.12f + 0.75f * share))
                                                    .then(if (day == busiest?.key) Modifier.border(1.5.dp, c.textNormal, RoundedCornerShape(6.dp)) else Modifier),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text("$day", style = MaterialTheme.typography.labelSmall, color = if (share > 0.65f) c.bgPrimary else c.textNormal)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        (if (month.dailyDistracting.isEmpty()) "Darker, more time on the phone" else "Darker, more time in distracting apps") +
                            (busiest?.let { (day, seconds) -> " · busiest, " + ym.atDay(day).format(DateTimeFormatter.ofPattern("EEEE d", Locale.getDefault())) + ": " + UseWords.short(seconds) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textFaint,
                    )
                }
                if (appTotals.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Used most", style = MaterialTheme.typography.labelLarge, color = c.textFaint)
                    Spacer(Modifier.height(8.dp))
                    val topSeconds = appTotals.first().second.coerceAtLeast(1)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        (if (moreApps) appTotals else appTotals.take(5)).forEach { (pkg, seconds) ->
                            Column {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    VerbatimText(labels[pkg] ?: pkg, style = MaterialTheme.typography.bodyMedium, color = c.textNormal, modifier = Modifier.weight(1f))
                                    Spacer(Modifier.width(8.dp))
                                    Text(UseWords.short(seconds), style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
                                }
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    Modifier.fillMaxWidth(seconds.toFloat() / topSeconds).height(5.dp).clip(RoundedCornerShape(50))
                                        .background(if (pkg in distractingApps) c.distracting else c.textNormal.copy(alpha = 0.25f)),
                                )
                            }
                        }
                    }
                    if (appTotals.size > 5) {
                        Text(
                            if (moreApps) "Fewer" else "All ${appTotals.size} apps",
                            style = MaterialTheme.typography.labelLarge,
                            color = c.textFaint,
                            modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { moreApps = !moreApps }.padding(vertical = 6.dp),
                        )
                    }
                }
            }
            SheetPill("The month ›", onOpen)
        }
    }
}

/** An app over the period: its time and opens, and how it moved against the comparison ("+20 min", "new"). */
@Composable
private fun AppRow(label: String, seconds: Long, opens: Int, then: Long?, distracting: Boolean, limited: Boolean, worth: String? = null) {
    val c = Obsidian.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (distracting) c.distracting else Color.Transparent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            VerbatimText(label, style = MaterialTheme.typography.bodyMedium, color = c.textNormal)
            listOfNotNull("limited".takeIf { limited }, worth).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = c.textFaint)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time(seconds) + if (opens > 0) " · ${opens}×" else "", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            if (then != null) {
                val diff = (seconds - then) / 60
                Text(
                    when {
                        then < 60 -> "new"
                        diff == 0L -> "the same"
                        diff > 0 -> "+${formatMinutes(diff)}"
                        else -> "−${formatMinutes(-diff)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        then < 60 || diff > 0 -> c.textNormal
                        diff < 0 -> c.accentText
                        else -> c.textFaint
                    },
                )
            }
        }
    }
}
