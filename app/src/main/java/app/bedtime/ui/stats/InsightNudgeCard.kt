package app.bedtime.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.bedtime.engine.InsightNudge
import app.bedtime.ui.components.Text
import app.bedtime.ui.theme.Obsidian

/**
 * One quiet, actionable suggestion card in Insights, derived purely on-device from the user's own
 * relative patterns. Dismissing hides this suggestion for 30 days and keeps Insights quiet for the
 * rest of the day; the overflow menu also lets the user turn off suggestions altogether.
 */
@Composable
internal fun InsightNudgeCard(
    nudge: InsightNudge,
    onAct: () -> Unit,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Obsidian.colors
    var menu by remember { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.bgSecondary)
            .border(1.dp, c.accent.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "suggestion · ${nudge.tag}",
                style = MaterialTheme.typography.labelSmall,
                color = c.textFaint,
            )
            Box {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClickLabel = "suggestion options", onClick = { menu = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "suggestion options",
                        tint = c.textFaint,
                        modifier = Modifier.size(16.dp),
                    )
                }
                DropdownMenu(
                    expanded = menu,
                    onDismissRequest = { menu = false },
                    containerColor = c.bgSecondary,
                ) {
                    DropdownMenuItem(
                        text = { Text("Dismiss for 30 days", color = c.textNormal) },
                        onClick = {
                            menu = false
                            onDismiss()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Don't show suggestions", color = c.textMuted) },
                        onClick = {
                            menu = false
                            onTurnOff()
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            nudge.message,
            style = MaterialTheme.typography.bodyMedium,
            color = c.textNormal,
            modifier = Modifier.padding(end = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(c.accent.copy(alpha = 0.16f))
                    .clickable(onClick = onAct)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(
                    nudge.actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = c.accentText,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                "Not now",
                style = MaterialTheme.typography.labelLarge,
                color = c.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}
