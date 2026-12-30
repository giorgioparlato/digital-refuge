package app.bedtime.ui.minimal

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bedtime.data.AppFont
import app.bedtime.data.HomeStyle
import app.bedtime.data.Module
import app.bedtime.data.Screen
import app.bedtime.ui.components.LineIcons
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.VerbatimText
import app.bedtime.ui.homestyle.HomePalette
import app.bedtime.ui.homestyle.WidgetOption
import app.bedtime.ui.homestyle.WidgetOptions
import app.bedtime.ui.homestyle.palette
import app.bedtime.ui.theme.AppFonts

/** Quick actions on the currently shown quote, shown at the top of the Quote widget sheet. */
class QuoteSheetActions(
    val favourite: Boolean,
    val onFavourite: () -> Unit,
    val onAnother: () -> Unit,
    val onHideQuote: () -> Unit,
)

/** What a long press on a widget can change from where it is. */
class WidgetHandlers(
    /** Takes it off this screen (or off the running session's own list for it). */
    val hide: () -> Unit = {},
    /** Saves a change to how it looks, made right here. */
    val change: (HomeStyle) -> Unit = {},
    /** Opens digital refuge on one of its pages ([app.bedtime.Routes]). */
    val open: (String) -> Unit = {},
    /** A habit in the habits widget, or not. */
    val habitShown: (habitId: String, shown: Boolean) -> Unit = { _, _ -> },
    /** The app behind the widget, such as the weather app, when there is one. */
    val openApp: (() -> Unit)? = null,
    /** The event widget's: hides the event it shows until that's over. */
    val hideEvent: (() -> Unit)? = null,
    /** Quick actions on the quote currently shown, when holding the Quote widget. */
    val quoteActions: QuoteSheetActions? = null,
)

/**
 * A long press on a widget: its options, the same as on the Widgets page ([WidgetOptions]), and a
 * quiet header pill to hide it from this screen.
 */
@Composable
internal fun WidgetSheet(
    module: Module,
    style: HomeStyle,
    sessionOwned: Boolean,
    handlers: WidgetHandlers,
    onDismiss: () -> Unit,
    notes: List<app.bedtime.data.Note> = emptyList(),
    screen: Screen = Screen.HOME,
    habits: List<app.bedtime.data.Habit> = emptyList(),
) {
    HomeSheetDialog(onDismiss) { WidgetSheetContent(module, style, sessionOwned, handlers, onDismiss, notes, screen, habits) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WidgetSheetContent(
    module: Module,
    style: HomeStyle,
    sessionOwned: Boolean,
    handlers: WidgetHandlers,
    onDone: () -> Unit = {},
    /** Your refuge notes, for the note widget to show one of. */
    notes: List<app.bedtime.data.Note> = emptyList(),
    screen: Screen = Screen.HOME,
    /** Your habits, to choose which the widget shows. */
    habits: List<app.bedtime.data.Habit> = emptyList(),
) {
    val p = style.palette()
    val options = WidgetOptions.of(module, style, screen, handlers.change, notes, habits, handlers.habitShown)
    val controls = options.filter { it !is WidgetOption.Hint && it !is WidgetOption.Link }
    val links = options.filterIsInstance<WidgetOption.Link>()
    val quoteActions = handlers.quoteActions?.takeIf { module == Module.QUOTE }
    val hasTopContent = controls.isNotEmpty() || quoteActions != null || (handlers.hideEvent != null && module == Module.EVENT)

    // A sheet from the bottom, matching the calm ScreenSheet language.
    Column(
        Modifier
            .fillMaxWidth()
            .sheetSurface(p.background, p.faint)
            .padding(top = 10.dp, bottom = 18.dp),
    ) {
        SheetHandle(p.faint)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = if (sessionOwned) 2.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                module.label,
                style = MaterialTheme.typography.titleMedium,
                color = p.text,
                modifier = Modifier.weight(1f),
            )
            HidePill(p) {
                handlers.hide()
                onDone()
            }
        }
        if (sessionOwned) {
            Text(
                "For this session only",
                style = MaterialTheme.typography.bodySmall,
                color = p.faint,
                modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
            )
        }

        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
            quoteActions?.let { qa ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 2.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickActionTile(
                        icon = if (qa.favourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        label = if (qa.favourite) "Saved" else "Favourite",
                        tint = if (qa.favourite) p.accent else p.text,
                        textColor = if (qa.favourite) p.accent else p.text,
                        p = p,
                        modifier = Modifier.weight(1f),
                        onClick = qa.onFavourite,
                    )
                    QuickActionTile(
                        icon = LineIcons.Refresh,
                        label = "Another",
                        tint = p.text,
                        textColor = p.text,
                        p = p,
                        modifier = Modifier.weight(1f),
                        onClick = qa.onAnother,
                    )
                    QuickActionTile(
                        icon = LineIcons.Clear,
                        label = "Never show",
                        tint = p.faint,
                        textColor = p.faint,
                        p = p,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            qa.onHideQuote()
                            onDone()
                        },
                    )
                }
            }

            handlers.hideEvent?.takeIf { module == Module.EVENT }?.let { hide ->
                LinkRow("Hide this event until it's over", p, trailingIcon = LineIcons.Clear) {
                    hide()
                    onDone()
                }
            }

            var i = 0
            while (i < controls.size) {
                val option = controls[i]
                when {
                    // Group 2+ consecutive colour pickers (e.g., Calm + Distracted hours) behind one calm expandable row.
                    option is WidgetOption.Colour && i + 1 < controls.size && controls[i + 1] is WidgetOption.Colour -> {
                        val group = mutableListOf<WidgetOption.Colour>()
                        while (i < controls.size && controls[i] is WidgetOption.Colour) {
                            group += controls[i] as WidgetOption.Colour
                            i++
                        }
                        CollapsibleColours(module, group, p)
                    }
                    // Group consecutive short toggles on the Distraction tracker into compact wrapping chips.
                    module == Module.HOURS && option is WidgetOption.Switch -> {
                        val group = mutableListOf<WidgetOption.Switch>()
                        while (i < controls.size && controls[i] is WidgetOption.Switch) {
                            group += controls[i] as WidgetOption.Switch
                            i++
                        }
                        Label("Also show", p)
                        FlowRow(
                            Modifier.padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            group.forEach { sw ->
                                ToggleChip(shortHoursSwitchLabel(sw.label), sw.on, p, enabled = sw.enabled) { sw.set(!sw.on) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    else -> {
                        i++
                        when (option) {
                            is WidgetOption.Choice<*> -> {
                                @Suppress("UNCHECKED_CAST")
                                val choice = option as WidgetOption.Choice<Any?>
                                val context = LocalContext.current
                                Label(choice.label, p)
                                FlowRow(
                                    Modifier.padding(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    choice.options.forEach { (name, value) ->
                                        val appFont = value as? AppFont
                                        val clockFont = value as? app.bedtime.data.ClockFont
                                        val fontFamily = when {
                                            appFont != null -> AppFonts.family(context, appFont)
                                            clockFont != null -> AppFonts.clockFamily(context, clockFont, style.font)
                                            choice.label == "Font" && value == null -> AppFonts.family(context, style.font)
                                            else -> null
                                        }
                                        val fontStyle = appFont?.let { AppFonts.quoteStyle(it) }
                                        Chip(
                                            name,
                                            value == choice.selected,
                                            p,
                                            fontFamily = fontFamily,
                                            fontStyle = fontStyle,
                                        ) { choice.pick(value) }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            is WidgetOption.Switch -> Ticked(option.label, option.on, p, enabled = option.enabled) { option.set(!option.on) }
                            is WidgetOption.Minutes -> {
                                Label(option.label, p)
                                var other by remember { mutableStateOf(false) }
                                FlowRow(
                                    Modifier.padding(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    option.presets.forEach { m -> Chip(option.format(m), m == option.value, p) { option.set(m) } }
                                    if (option.value !in option.presets) Chip(option.format(option.value), true, p) { other = true }
                                    Chip("Other…", false, p) { other = true }
                                }
                                if (other) OtherMinutes(option) { other = false }
                                Spacer(Modifier.height(8.dp))
                            }
                            is WidgetOption.Colour -> {
                                Label(option.label, p)
                                ColourSwatchRow(option, p)
                                Spacer(Modifier.height(8.dp))
                            }
                            is WidgetOption.Pick -> {
                                CollapsiblePick(module, option, p)
                                Spacer(Modifier.height(8.dp))
                            }
                            is WidgetOption.Ticks -> {
                                Label(if (screen == Screen.HOME) "Shown on this screen" else "Shown on the lock screen", p)
                                if (option.items.isEmpty()) {
                                    Text("No habits yet.", style = MaterialTheme.typography.bodyMedium, color = p.faint, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                                } else {
                                    FlowRow(
                                        Modifier.padding(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        option.items.forEach { (id, name, on) ->
                                            ToggleChip(name, on, p, verbatim = true) { option.set(id, !on) }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            is WidgetOption.Hint, is WidgetOption.Link -> Unit
                        }
                    }
                }
            }

            val bottomLinks = buildList<Pair<String, () -> Unit>> {
                handlers.openApp?.let { open ->
                    add("Open the ${module.label.lowercase()} app" to open)
                }
                links.forEach { link ->
                    add(link.label to { handlers.open(link.route) })
                }
            }
            if (bottomLinks.isNotEmpty()) {
                if (hasTopContent) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                            .height(1.dp)
                            .background(p.faint.copy(alpha = 0.16f)),
                    )
                }
                bottomLinks.forEach { (label, onClick) ->
                    LinkRow(label, p) {
                        onClick()
                        onDone()
                    }
                }
            }
        }
    }
}

private fun shortHoursSwitchLabel(label: String): String = when (label) {
    "Time on the phone" -> "Phone time"
    "Time in distracting apps" -> "Distracting"
    else -> label
}

private fun shortAutoLabel(automatic: String): String = when (automatic) {
    "Automatic" -> "Auto"
    "The screen's own" -> "None"
    else -> automatic
}

@Composable
private fun HidePill(p: HomePalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(99.dp)
    Row(
        Modifier
            .clip(shape)
            .border(1.dp, p.faint.copy(alpha = 0.35f), shape)
            .clickable(onClickLabel = "Hide from this screen", onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(LineIcons.Clear, contentDescription = null, tint = p.faint, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text("Hide", style = MaterialTheme.typography.labelMedium, color = p.faint)
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    textColor: Color,
    p: HomePalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(p.text.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CollapsibleColours(module: Module, group: List<WidgetOption.Colour>, p: HomePalette) {
    var open by remember(module) { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Colours", style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            group.forEach { option ->
                val dot = option.selected?.let(::Color) ?: if (option.automatic == "Accent") p.accent else p.text
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(dot)
                        .border(1.dp, p.text.copy(alpha = 0.25f), CircleShape),
                )
            }
            Spacer(Modifier.width(2.dp))
            Icon(
                if (open) LineIcons.KeyboardArrowUp else LineIcons.KeyboardArrowDown,
                contentDescription = if (open) "collapse colours" else "expand colours",
                tint = p.faint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (open) {
        Column(Modifier.padding(bottom = 8.dp)) {
            group.forEach { option ->
                Label(option.label, p)
                ColourSwatchRow(option, p)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColourSwatchRow(option: WidgetOption.Colour, p: HomePalette) {
    val custom = option.selected != null && option.presets.none { it.second == option.selected }
    FlowRow(
        Modifier.padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        option.automatic?.let { auto ->
            Box(Modifier.align(Alignment.CenterVertically)) {
                Chip(shortAutoLabel(auto), option.selected == null, p) { option.pick(null) }
            }
        }
        option.presets.forEach { (name, value) ->
            ColorSwatch(Color(value), name, value == option.selected, p, Modifier.align(Alignment.CenterVertically)) { option.pick(value) }
        }
        if (custom) {
            ColorSwatch(Color(option.selected!!), "Custom", selected = true, p = p, modifier = Modifier.align(Alignment.CenterVertically)) {}
        }
    }
}

@Composable
private fun ColorSwatch(color: Color, name: String, selected: Boolean, p: HomePalette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(30.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, p.accent, CircleShape) else Modifier)
            .clickable(onClick = onClick)
            .semantics { contentDescription = name }
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, p.text.copy(alpha = 0.22f), CircleShape),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollapsiblePick(module: Module, option: WidgetOption.Pick, p: HomePalette) {
    if (option.items.isEmpty()) {
        Text(option.empty, style = MaterialTheme.typography.bodyMedium, color = p.faint, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        return
    }
    var open by remember(module) { mutableStateOf(false) }
    val currentName = option.items.firstOrNull { it.first == option.selected }?.second ?: option.items.first().second
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.text.copy(alpha = 0.06f))
            .clickable { open = !open }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Showing", style = MaterialTheme.typography.labelSmall, color = p.faint)
            VerbatimText(androidx.compose.ui.text.AnnotatedString(currentName), style = MaterialTheme.typography.bodyMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(if (open) "Done" else "Change", style = MaterialTheme.typography.labelMedium, color = p.faint)
        Spacer(Modifier.width(2.dp))
        Icon(
            if (open) LineIcons.KeyboardArrowUp else LineIcons.KeyboardArrowDown,
            contentDescription = null,
            tint = p.faint,
            modifier = Modifier.size(16.dp),
        )
    }
    if (open) {
        Spacer(Modifier.height(6.dp))
        FlowRow(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            option.items.forEach { (id, name) ->
                Chip(name, id == option.selected, p, verbatim = true) {
                    option.pick(id)
                    open = false
                }
            }
        }
    }
}

@Composable
private fun Label(text: String, p: HomePalette) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = p.faint, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
}

/** A line that's on or off, with a tick when it's on. */
@Composable
private fun Ticked(label: String, on: Boolean, p: HomePalette, enabled: Boolean = true, verbatim: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val colour = if (on && enabled) p.text else p.faint
        if (verbatim) {
            VerbatimText(label, style = MaterialTheme.typography.bodyMedium, color = colour, modifier = Modifier.weight(1f))
        } else {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colour, modifier = Modifier.weight(1f))
        }
        if (on) Icon(LineIcons.Check, contentDescription = "on", tint = p.accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    p: HomePalette,
    verbatim: Boolean = false,
    fontFamily: FontFamily? = null,
    fontStyle: FontStyle? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(99.dp)
    val mod = Modifier
        .clip(shape)
        .background(if (selected) p.accent.copy(alpha = 0.18f) else Color.Transparent)
        .border(1.dp, if (selected) p.accent.copy(alpha = 0.7f) else p.faint.copy(alpha = 0.35f), shape)
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 7.dp)
    val color = if (selected) p.text else p.faint
    val textStyle = if (fontFamily != null || fontStyle != null) {
        MaterialTheme.typography.labelLarge.copy(
            fontFamily = fontFamily ?: MaterialTheme.typography.labelLarge.fontFamily,
            fontStyle = fontStyle ?: MaterialTheme.typography.labelLarge.fontStyle,
        )
    } else {
        MaterialTheme.typography.labelLarge
    }
    if (verbatim) {
        VerbatimText(label, style = textStyle, color = color, modifier = mod)
    } else {
        Text(label, style = textStyle, color = color, modifier = mod)
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, p: HomePalette, enabled: Boolean = true, verbatim: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(99.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (on && enabled) p.accent.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, if (on && enabled) p.accent.copy(alpha = 0.7f) else p.faint.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (on) {
            Icon(LineIcons.Check, contentDescription = null, tint = if (enabled) p.accent else p.faint, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        val color = if (on && enabled) p.text else p.faint
        if (verbatim) {
            VerbatimText(label, style = MaterialTheme.typography.labelLarge, color = color)
        } else {
            Text(label, style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

@Composable
private fun LinkRow(
    label: String,
    p: HomePalette,
    trailingIcon: ImageVector = LineIcons.KeyboardArrowRight,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = p.text, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Icon(trailingIcon, contentDescription = null, tint = p.faint, modifier = Modifier.size(18.dp))
    }
}

/** Any number of minutes for [option], typed or stepped, in a dialog of the app's own. */
@Composable
private fun OtherMinutes(option: WidgetOption.Minutes, onDone: () -> Unit) {
    val c = app.bedtime.ui.theme.Obsidian.colors
    var minutes by remember { mutableStateOf(option.value) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDone,
        containerColor = c.bgSecondary,
        title = { Text(option.label) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                app.bedtime.ui.components.NumberStepper(minutes, { minutes = it }, option.range, step = option.step, presets = option.presets, title = option.label, format = option.format)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                option.set(minutes)
                onDone()
            }) { Text("Done", color = c.accentText) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDone) { Text("Cancel", color = c.textMuted) } },
    )
}
