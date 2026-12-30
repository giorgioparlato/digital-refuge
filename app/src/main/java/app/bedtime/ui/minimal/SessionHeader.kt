package app.bedtime.ui.minimal

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import app.bedtime.ui.components.LineIcons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.Icons
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import app.bedtime.ui.components.WeatherIcons
import app.bedtime.data.WeatherView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bedtime.data.HabitsPlace
import app.bedtime.data.HomeStyle
import app.bedtime.data.Module
import app.bedtime.data.Modules
import app.bedtime.data.Screen
import app.bedtime.data.Quote
import app.bedtime.data.WidgetFrame
import app.bedtime.data.credit
import app.bedtime.ui.theme.AppFonts
import androidx.compose.ui.text.font.FontStyle
import app.bedtime.ui.components.ScheduleIcons
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.styledTime
import app.bedtime.ui.homestyle.palette
import app.bedtime.ui.timeFormatter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The top of the minimal home and the lock screen: your widgets in your order (greeting, clock, date,
 * weather, next event, and the hours and quote handed in), then the session pill.
 *
 * The weather's sky and temperature sit beside the clock while the clock is shown, and its words or
 * next days at the end of the date line when it comes straight after the date, as they always have.
 * Moved elsewhere, they make a line of their own.
 */
@Composable
internal fun SessionHeader(
    now: LocalDateTime,
    /** The session in the pill; null outside sessions, and there's no pill. */
    scheduleName: String?,
    until: String?,
    style: HomeStyle,
    calendar: String? = null,
    /** Opens the week ahead from the calendar line; null where a tap means something else (the lock screen). */
    onCalendar: (() -> Unit)? = null,
    /** The sky and temperature beside the clock, and its words, today's range or the next days under them. */
    weather: WeatherView? = null,
    /** Opens the weather app, from a tap on the weather. */
    onWeather: (() -> Unit)? = null,
    /** The widgets shown, in order. */
    modules: List<Module> = Modules.shown(style, Screen.HOME),
    /** The session's mark on its pill. */
    scheduleIcon: String? = null,
    /** Today by the hour and the quote, drawn by the screen itself, in their places. */
    hours: (@Composable () -> Unit)? = null,
    quote: (@Composable () -> Unit)? = null,
    habits: (@Composable () -> Unit)? = null,
    nowPlaying: (@Composable () -> Unit)? = null,
    note: (@Composable () -> Unit)? = null,
    /** Today's microjournal, as a line: how many and when, never what. */
    journal: (@Composable () -> Unit)? = null,
    /** The note, small, beside the clock instead of in the list (only offered with a small clock and no weather there). */
    noteBeside: (@Composable () -> Unit)? = null,
    /** A long press on a widget: its own sheet, to hide or change it. */
    onHold: ((Module) -> Unit)? = null,
    /** Which screen this is, for the settings each has its own of. */
    screen: Screen = Screen.HOME,
    /** A tap on the clock (on the lock screen, the unlock, as anywhere there). */
    onClockTap: (() -> Unit)? = null,
    /** A double tap on the clock: its own gesture, or the screen's double tap. */
    onClockDoubleTap: (() -> Unit)? = null,
    /** Opens the focus page, from a tap on the session pill. */
    onSessionClick: (() -> Unit)? = null,
    /** A long press on the weather: the weather app, where it's given; otherwise the widget's sheet. */
) {
    val hold: (Module) -> (() -> Unit)? = { m -> onHold?.let { { it(m) } } }
    // Long-pressing a widget that has no tap of its own.
    val held: (Module) -> Modifier = { m ->
        if (onHold == null) Modifier else Modifier.pointerInput(m) { detectTapGestures(onLongPress = { onHold(m) }) }
    }
    val context = LocalContext.current
    val p = style.palette()
    val weatherTint = style.weatherColorFor(screen)?.let(::Color)
    val clock = style.clockSize.scale
    val clockShown = Module.CLOCK in modules
    val hasNow = weather != null && weather.temperature.isNotEmpty()
    val detail = weather != null && (weather.condition != null || weather.range != null || weather.days.isNotEmpty())
    val weatherAt = modules.indexOf(Module.WEATHER)
    val detailOnDate = detail && weatherAt > 0 && modules[weatherAt - 1] == Module.DATE
    // The pill follows the last of the clock's neighbours (greeting, clock, date, weather, next event),
    // before the hours and the quote, as it always has.
    val pillAfter = modules.indexOfLast { it in Modules.CLOCK_GROUP }
    // The note beside the clock takes a column of its own on the right, beside the greeting, clock and
    // date at the top, with room between.
    // The habits' dots under the date or beside the clock, where asked and where those are there to sit by.
    val habitsAt = when {
        habits == null || !style.habitsDots -> HabitsPlace.ROW
        style.habitsPlace == HabitsPlace.UNDER_DATE && Module.DATE in modules -> HabitsPlace.UNDER_DATE
        style.habitsPlace == HabitsPlace.BESIDE_CLOCK && clockShown && style.noteFitsBesideClock(screen) -> HabitsPlace.BESIDE_CLOCK
        else -> HabitsPlace.ROW
    }
    // What sits beside the clock, the note and the dots, one above the other in the widgets' order.
    val beside = modules.filter { (it == Module.NOTE && noteBeside != null) || (it == Module.HABITS && habitsAt == HabitsPlace.BESIDE_CLOCK) }
    val besideHead = if (beside.isNotEmpty()) modules.takeWhile { it == Module.CLOCK || it == Module.DATE }.size else 0
    val noteInList = besideHead == 0 || noteBeside == null
    val habitsInList = habitsAt == HabitsPlace.ROW || (habitsAt == HabitsPlace.BESIDE_CLOCK && besideHead == 0)
    // Stay compact beside the date whenever Date is full-width; otherwise fall back below the clock group.
    val dateIndex = modules.indexOf(Module.DATE)
    val inlinePill = dateIndex >= 0 && dateIndex >= besideHead
    val one: @Composable (Int, Module) -> Unit = { at, module ->
            when (module) {
                // Gone: never among the modules shown.
                Module.GREETING -> Unit
                Module.CLOCK -> Row(
                    if (onClockTap == null && onClockDoubleTap == null) {
                        held(Module.CLOCK)
                    } else {
                        Modifier.pointerInput(onClockTap, onClockDoubleTap, onHold) {
                            detectTapGestures(
                                onTap = onClockTap?.let { { _ -> it() } },
                                onDoubleTap = onClockDoubleTap?.let { { _ -> it() } },
                                onLongPress = onHold?.let { { _ -> it(Module.CLOCK) } },
                            )
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        styledTime(timeFormatter(context).format(now), suffixSize = (30 * clock).sp),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = (76 * clock).sp,
                            lineHeight = (84 * clock).sp,
                            fontFamily = AppFonts.clockFamily(context, style.clockFont, style.font),
                            fontFeatureSettings = "tnum",
                        ),
                        color = p.text,
                        maxLines = 1,
                    )
                    if (weather != null && hasNow && Module.WEATHER in modules) {
                        Spacer(Modifier.weight(1f))
                        WeatherBeside(weather, style, onWeather, hold(Module.WEATHER), weatherTint)
                    }
                }
                Module.DATE -> Row(held(Module.DATE).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()).format(now),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Normal,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (weather != null && detailOnDate) WeatherDetail(weather, style, onWeather, onWeatherHold = hold(Module.WEATHER), weatherTint = weatherTint)
                    if (inlinePill) {
                        SessionPill(
                            scheduleName,
                            until,
                            scheduleIcon,
                            style,
                            inline = true,
                            compact = weather != null && detailOnDate,
                            onClick = onSessionClick,
                        )
                    }
                }.also { if (habitsAt == HabitsPlace.UNDER_DATE) habits?.let { Column(held(Module.HABITS).padding(top = 4.dp)) { it() } } }
                Module.WEATHER -> if (weather != null) {
                    val nowHere = hasNow && !clockShown
                    if (nowHere || (detail && !detailOnDate)) {
                        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (nowHere) WeatherInline(weather, style, onWeather, hold(Module.WEATHER), weatherTint)
                            if (detail && !detailOnDate) WeatherDetail(weather, style, onWeather, start = if (nowHere) 12.dp else 0.dp, onWeatherHold = hold(Module.WEATHER), weatherTint = weatherTint)
                        }
                    }
                    if (weather.week.isNotEmpty()) WeatherWeek(weather, style, now, onWeather, hold(Module.WEATHER), weatherTint)
                }
                // Nothing coming today: a small calendar icon still opens the week ahead, unless you'd rather not.
                Module.EVENT -> if (calendar == null && style.calendarIcon(screen) && (onCalendar != null || onHold != null)) {
                    Icon(
                        LineIcons.DateRange,
                        contentDescription = "the week ahead",
                        tint = p.faint,
                        modifier = Modifier.padding(top = 6.dp).size(28.dp).clip(RoundedCornerShape(8.dp))
                            .tapAndHold("see the week ahead", onCalendar, hold(Module.EVENT)).padding(4.dp),
                    )
                } else if (calendar != null) {
                    Text(
                        calendar,
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.muted,
                        maxLines = if (style.calendarOneLine) 1 else Int.MAX_VALUE,
                        overflow = if (style.calendarOneLine) androidx.compose.ui.text.style.TextOverflow.Ellipsis else androidx.compose.ui.text.style.TextOverflow.Clip,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .then(if (onCalendar != null || onHold != null) Modifier.tapAndHold("see the week ahead", onCalendar, hold(Module.EVENT)) else Modifier),
                    )
                }
                Module.HOURS -> hours?.let { Column(held(Module.HOURS).padding(top = 12.dp)) { it() } }
                Module.QUOTE -> quote?.let { Column(held(Module.QUOTE).padding(top = 24.dp)) { it() } }
                Module.HABITS -> if (habitsInList) habits?.let { Column(held(Module.HABITS).padding(top = 22.dp)) { it() } }
                Module.NOW_PLAYING -> nowPlaying?.let { Column(held(Module.NOW_PLAYING).padding(top = 20.dp)) { it() } }
                Module.NOTE -> if (noteInList) note?.let { Column(held(Module.NOTE)) { it() } }
                Module.JOURNAL -> journal?.let { Column(Modifier.padding(top = 12.dp)) { it() } }
            }
            if (!inlinePill && at == pillAfter && at >= besideHead) SessionPill(scheduleName, until, scheduleIcon, style, onClick = onSessionClick)
    }
    fun frameableSlot(m: Module): (@Composable () -> Unit)? = when (m) {
        Module.HOURS -> hours
        Module.QUOTE -> quote
        Module.HABITS -> if (habitsInList) habits else null
        Module.NOW_PLAYING -> nowPlaying
        Module.JOURNAL -> journal
        else -> null
    }
    fun isFrameable(m: Module): Boolean = m == Module.HOURS || m == Module.QUOTE || (m == Module.HABITS && habitsInList) || m == Module.NOW_PLAYING || m == Module.JOURNAL
    fun holdMod(m: Module): Modifier = if (m == Module.JOURNAL) Modifier else held(m)
    fun plainTopGap(m: Module) = when (m) {
        Module.QUOTE -> 24.dp
        Module.HABITS -> 22.dp
        Module.NOW_PLAYING -> 20.dp
        else -> 12.dp
    }
    Column {
        if (!inlinePill && pillAfter < 0) SessionPill(scheduleName, until, scheduleIcon, style, onClick = onSessionClick)
        if (besideHead > 0) {
            // The clock as wide as it is (or as the note's chosen share leaves), and the note in all the room beside it.
            androidx.compose.ui.layout.Layout(
                content = {
                    Column { modules.take(besideHead).forEachIndexed { at, m -> one(at, m) } }
                    Column(Modifier.padding(start = 24.dp)) {
                        beside.forEach { m ->
                            if (m == Module.NOTE) noteBeside?.let { Box(Modifier.padding(top = 6.dp)) { it() } }
                            else habits?.let { Column(held(Module.HABITS).padding(top = 10.dp)) { it() } }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { parts, constraints ->
                // Its share as chosen, the clock's lines wrapping in the rest; or the clock what it needs.
                val share = style.noteBesideShare
                val clockWidth = if (share > 0) {
                    (constraints.maxWidth * (100 - share) / 100f).toInt()
                } else {
                    val needs = runCatching { parts[0].maxIntrinsicWidth(constraints.maxHeight) }.getOrDefault((constraints.maxWidth * 0.56f).toInt())
                    needs.coerceIn(0, (constraints.maxWidth * 0.62f).toInt())
                }
                val clock = parts[0].measure(androidx.compose.ui.unit.Constraints.fixedWidth(clockWidth))
                val room = (constraints.maxWidth - clock.width).coerceAtLeast(0)
                val note = parts[1].measure(androidx.compose.ui.unit.Constraints(minWidth = room, maxWidth = room))
                layout(constraints.maxWidth, maxOf(clock.height, note.height)) {
                    clock.place(0, 0)
                    note.place(clock.width, 0)
                }
            }
            if (!inlinePill && pillAfter in 0 until besideHead) SessionPill(scheduleName, until, scheduleIcon, style, onClick = onSessionClick)
        }
        val tail = modules.drop(besideHead)
        var i = 0
        while (i < tail.size) {
            val m = tail[i]
            val at = besideHead + i
            if (!isFrameable(m)) {
                one(at, m)
                i++
                continue
            }
            val slot = frameableSlot(m)
            if (slot == null) {
                i++
                continue
            }
            val frame = style.frameFor(screen, m)
            if (frame == WidgetFrame.SOFT_TINT || frame == WidgetFrame.RULES) {
                // Group consecutive visible widgets sharing Soft tint or Top & bottom rules into one cohesive block.
                val run = mutableListOf(m to slot)
                var j = i + 1
                while (j < tail.size && isFrameable(tail[j])) {
                    val nextSlot = frameableSlot(tail[j])
                    if (nextSlot == null) {
                        j++
                        continue
                    }
                    if (style.frameFor(screen, tail[j]) != frame) break
                    run.add(tail[j] to nextSlot)
                    j++
                }
                Spacer(Modifier.height(16.dp))
                if (frame == WidgetFrame.SOFT_TINT) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.text.copy(alpha = 0.055f)),
                    ) {
                        run.forEachIndexed { idx, (mod, content) ->
                            if (idx > 0) {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(p.faint.copy(alpha = 0.16f)))
                            }
                            Column(holdMod(mod).fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) { content() }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.faint.copy(alpha = 0.22f)))
                        run.forEachIndexed { idx, (mod, content) ->
                            if (idx > 0) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(p.faint.copy(alpha = 0.22f)))
                            }
                            Column(holdMod(mod).fillMaxWidth().padding(vertical = 10.dp)) { content() }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.faint.copy(alpha = 0.22f)))
                    }
                }
                i = j
            } else if (frame == WidgetFrame.LEFT_RULE) {
                Spacer(Modifier.height(plainTopGap(m)))
                FramedWidget(frame, style, holdMod(m)) { slot() }
                i++
            } else {
                Column(holdMod(m).padding(top = plainTopGap(m))) { slot() }
                i++
            }
        }
    }
}

/** Wraps a single widget (such as the lock screen's bottom-anchored quote) in its chosen [WidgetFrame]. */
@Composable
internal fun FramedWidget(
    frame: WidgetFrame,
    style: HomeStyle,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val p = style.palette()
    when (frame) {
        WidgetFrame.PLAIN -> Column(modifier.fillMaxWidth()) { content() }
        WidgetFrame.SOFT_TINT -> Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(p.text.copy(alpha = 0.055f))
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) { content() }
        WidgetFrame.RULES -> Column(modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.faint.copy(alpha = 0.22f)))
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) { content() }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.faint.copy(alpha = 0.22f)))
        }
        WidgetFrame.LEFT_RULE -> Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(p.accent.copy(alpha = 0.48f)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { content() }
        }
    }
}

/** The session's name and end, with its mark; nothing outside sessions. */
@Composable
private fun SessionPill(
    scheduleName: String?,
    until: String?,
    scheduleIcon: String?,
    style: HomeStyle,
    inline: Boolean = false,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    if (scheduleName == null || until == null) return
    val p = style.palette()
    // How much of the session has passed, as a thin line along the pill's bottom edge.
    val context = androidx.compose.ui.platform.LocalContext.current
    val progress = if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        null
    } else {
        val state by app.bedtime.engine.Engine.state(context).collectAsStateWithLifecycle()
        val now = app.bedtime.ui.components.rememberNow(everySecond = false)
        state?.active?.filter { it.schedule.name == scheduleName }?.maxByOrNull { it.end }?.let { o ->
            val at = now.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            ((at - o.start).toFloat() / (o.end - o.start).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
    }
    if (!inline) Spacer(Modifier.height(12.dp))
    val showEnd = !compact && (!inline || scheduleName.length <= 14)
    val label = if (showEnd) "$scheduleName · $until" else scheduleName
    Box(
        Modifier
            .then(if (inline) Modifier.padding(start = 10.dp) else Modifier)
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .clip(RoundedCornerShape(99.dp))
            .background(p.chip)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "open focus", onClick = onClick) else Modifier),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(ScheduleIcons.of(scheduleIcon), contentDescription = null, tint = p.accent, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (progress != null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(p.text.copy(alpha = 0.08f)),
            ) {
                Box(Modifier.fillMaxWidth(progress).height(2.dp).background(p.accent.copy(alpha = 0.55f)))
            }
        }
    }
}

/** The sky and temperature on a line, for when the clock isn't there to sit beside. */
@Composable
private fun WeatherInline(weather: WeatherView, style: HomeStyle, onWeather: (() -> Unit)?, onWeatherHold: (() -> Unit)? = null, weatherTint: Color? = null) {
    val p = style.palette()
    val tint = weatherTint ?: p.text
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .tapAndHold("today's rain by the hour", onWeather, onWeatherHold)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        weather.icon?.let { Icon(WeatherIcons.of(it), contentDescription = null, tint = tint, modifier = Modifier.padding(end = 6.dp).size(22.dp)) }
        Text(weather.temperature, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal, color = tint, maxLines = 1)
    }
}

/** A quote in the home style's quieter colours, with its author underneath. */
@Composable
internal fun QuoteBlock(quote: Quote, style: HomeStyle, modifier: Modifier = Modifier) {
    val p = style.palette()
    val scale = style.textSize.scale
    // Serifs read a size smaller than Inter at the same number, so they get a point more.
    val serif = AppFonts.quoteStyle(style.quoteFont) == FontStyle.Italic
    Column(modifier) {
        Text(
            "“${quote.text}”",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = ((if (serif) 18 else 17) * scale).sp,
                lineHeight = ((if (serif) 27 else 25) * scale).sp,
                fontFamily = AppFonts.family(LocalContext.current, style.quoteFont),
                fontStyle = AppFonts.quoteStyle(style.quoteFont),
            ),
            color = p.muted,
        )
        quote.credit()?.let { credit ->
            Spacer(Modifier.height(8.dp))
            Text("— $credit", style = MaterialTheme.typography.labelMedium, color = p.faint)
        }
    }
}

/** The sky and temperature beside the clock, no taller than it; a tap opens the weather app. */
@Composable
private fun WeatherBeside(weather: WeatherView, style: HomeStyle, onWeather: (() -> Unit)?, onWeatherHold: (() -> Unit)? = null, weatherTint: Color? = null) {
    val p = style.palette()
    val tint = weatherTint ?: p.text
    val clock = style.clockSize.scale
    Column(
        Modifier
            .padding(start = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .tapAndHold("today's rain by the hour", onWeather, onWeatherHold)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        weather.icon?.let { Icon(WeatherIcons.of(it), contentDescription = null, tint = tint, modifier = Modifier.size((32 * clock).coerceAtLeast(20f).dp)) }
        Text(weather.temperature, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Normal, color = tint, maxLines = 1)
    }
}

/**
 * The rest of the weather, at the end of the date line: the sky's words, today's range, or the next
 * two days as small skies with their highs.
 */
@Composable
private fun WeatherDetail(weather: WeatherView, style: HomeStyle, onWeather: (() -> Unit)?, start: androidx.compose.ui.unit.Dp = 12.dp, onWeatherHold: (() -> Unit)? = null, weatherTint: Color? = null) {
    val p = style.palette()
    Row(
        Modifier
            .padding(start = start)
            .clip(RoundedCornerShape(10.dp))
            .tapAndHold("today's rain by the hour", onWeather, onWeatherHold)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        (weather.condition ?: weather.range)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = p.faint, maxLines = 1) }
        weather.days.forEach { day ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                day.icon?.let { Icon(WeatherIcons.of(it), contentDescription = null, tint = weatherTint ?: p.muted, modifier = Modifier.padding(end = 3.dp).size(16.dp)) }
                Text(day.high?.let { "$it°" }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = p.faint)
            }
        }
    }
}

/** Five days on a line of their own under the date: each day's name, its sky, and its high over its low. */
@Composable
private fun WeatherWeek(weather: WeatherView, style: HomeStyle, now: LocalDateTime, onWeather: (() -> Unit)?, onWeatherHold: (() -> Unit)? = null, weatherTint: Color? = null) {
    val p = style.palette()
    val iconTint = weatherTint ?: p.text
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .tapAndHold("today's rain by the hour", onWeather, onWeatherHold)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        weather.week.forEach { day ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (day.offset == 0) "Today" else DateTimeFormatter.ofPattern("EEE", Locale.getDefault()).format(now.plusDays(day.offset.toLong())),
                    style = MaterialTheme.typography.labelMedium,
                    color = p.faint,
                )
                Box(Modifier.padding(vertical = 5.dp).size(22.dp), contentAlignment = Alignment.Center) {
                    day.icon?.let { Icon(WeatherIcons.of(it), contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp)) }
                }
                Text(day.high?.let { "$it°" }.orEmpty(), style = MaterialTheme.typography.labelLarge, color = p.text)
                Text(day.low?.let { "$it°" }.orEmpty(), style = MaterialTheme.typography.labelMedium, color = p.faint)
            }
        }
    }
}

/** A tap does [onTap] and a long press [onHold], either of which may be missing. */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.tapAndHold(label: String, onTap: (() -> Unit)?, onHold: (() -> Unit)?): Modifier =
    if (onTap == null && onHold == null) this else combinedClickable(onClickLabel = label, onLongClick = onHold, onClick = onTap ?: {})
