package app.bedtime.ui.minimal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.bedtime.Routes
import app.bedtime.data.HomeStyle
import app.bedtime.data.Module
import app.bedtime.data.ModuleChoice
import app.bedtime.data.Screen
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.components.LineIcons
import app.bedtime.ui.components.Text
import app.bedtime.ui.homestyle.HomePalette
import app.bedtime.ui.homestyle.palette

/**
 * A long press on an empty spot: compact toggle chips for this screen's widgets (no scrolling wall),
 * three quick tiles for Order, Look, and Gestures, and a quiet link to all settings.
 */
@Composable
internal fun ScreenSheet(
    screen: Screen,
    style: HomeStyle,
    widgets: List<ModuleChoice>,
    sessionOwned: Boolean,
    onSwitch: (Module, Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    HomeSheetDialog(onDismiss) { ScreenSheetContent(screen, style, widgets, sessionOwned, onSwitch, { onOpen(it); onDismiss() }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreenSheetContent(
    screen: Screen,
    style: HomeStyle,
    widgets: List<ModuleChoice>,
    sessionOwned: Boolean,
    onSwitch: (Module, Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    val p = style.palette()
    val shownCount = widgets.count { it.on }
    Column(
        Modifier
            .fillMaxWidth()
            .sheetSurface(p.background, p.faint)
            .padding(top = 10.dp, bottom = 18.dp, start = 20.dp, end = 20.dp),
    ) {
        SheetHandle(p.faint)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (screen == Screen.HOME) "This screen" else "The lock screen",
                style = MaterialTheme.typography.titleMedium,
                color = p.text,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$shownCount shown",
                style = MaterialTheme.typography.labelMedium,
                color = p.faint,
            )
        }
        Text(
            if (sessionOwned) {
                "Widgets while this session runs · hold one on screen to style it"
            } else {
                "Tap to show or hide · hold any widget on screen to style it"
            },
            style = MaterialTheme.typography.bodySmall,
            color = p.faint,
            modifier = Modifier.padding(top = 3.dp, bottom = 14.dp),
        )

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            widgets.forEach { choice ->
                val shape = RoundedCornerShape(99.dp)
                Row(
                    Modifier
                        .clip(shape)
                        .background(if (choice.on) p.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .border(1.dp, if (choice.on) p.accent.copy(alpha = 0.7f) else p.faint.copy(alpha = 0.35f), shape)
                        .clickable(onClickLabel = "${if (choice.on) "hide" else "show"} ${choice.module.label}") {
                            onSwitch(choice.module, !choice.on)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (choice.on) {
                        Icon(LineIcons.Check, contentDescription = null, tint = p.accent, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        chipLabel(choice.module),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (choice.on) p.text else p.faint,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(LineIcons.Menu, "Order", p, Modifier.weight(1f)) {
                onOpen(if (screen == Screen.HOME) Routes.STYLE_SHOWN else Routes.STYLE_SHOWN_LOCK)
            }
            QuickTile(BedtimeIcons.Sun, "Look", p, Modifier.weight(1f)) {
                onOpen(if (screen == Screen.HOME) Routes.HOME_STYLE else Routes.HOME_STYLE_LOCK)
            }
            QuickTile(LineIcons.Settings, "Gestures", p, Modifier.weight(1f)) {
                onOpen(if (screen == Screen.HOME) Routes.STYLE_GESTURES else Routes.STYLE_SWIPES)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpen(Routes.SETTINGS) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("All settings", style = MaterialTheme.typography.labelLarge, color = p.faint)
            Spacer(Modifier.width(4.dp))
            Icon(LineIcons.KeyboardArrowRight, contentDescription = null, tint = p.faint, modifier = Modifier.size(16.dp))
        }
    }
}

private fun chipLabel(module: Module): String = when (module) {
    Module.EVENT -> "Next event"
    Module.HOURS -> "Hours"
    Module.JOURNAL -> "Journal"
    else -> module.label
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, p: HomePalette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(p.text.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(5.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = p.text)
    }
}
