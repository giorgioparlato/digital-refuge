package app.bedtime.ui.schedules

import androidx.compose.foundation.layout.size
import app.bedtime.ui.components.ScheduleIcons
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bedtime.ui.components.CardRadius
import app.bedtime.data.DndMode
import app.bedtime.data.EditWindow
import app.bedtime.data.Schedule
import app.bedtime.data.ScheduleOverride
import app.bedtime.data.SessionLog
import app.bedtime.engine.ActiveState
import app.bedtime.engine.EditWindows
import app.bedtime.engine.ScheduleEvaluator
import app.bedtime.engine.Stats
import app.bedtime.ui.components.ObsidianToggle
import app.bedtime.ui.components.SwipeToDelete
import app.bedtime.ui.components.Tag
import app.bedtime.ui.components.Text
import app.bedtime.ui.formatDays
import app.bedtime.ui.formatMinuteOfDay
import app.bedtime.ui.formatRelative
import app.bedtime.ui.formatTime
import app.bedtime.ui.pluralApps
import app.bedtime.ui.theme.Obsidian
import java.time.ZoneId

/** The schedules tab: the hours that look after themselves. */
/** A schedule as a card that opens it, with its switch, and a swipe to delete it when that's allowed. */
@Composable
internal fun ScheduleItem(
    schedule: Schedule,
    active: ActiveState?,
    history: List<SessionLog>,
    now: Long,
    minuteOfDay: Int,
    onEdit: (String) -> Unit,
    onToggle: (Schedule, Boolean) -> Unit,
    onDelete: (Schedule) -> Unit,
    override: ScheduleOverride? = null,
) {
    val running = active?.occurrenceOf(schedule.id) != null
    // The same lock the editor honours: switching a schedule off, or deleting it, would
    // otherwise walk straight around the unlock steps.
    val lockedUntil = if (schedule.editAfterUnlock) null else Stats.lockedUntil(history, schedule.id, now)
    // And the hours it may be changed in, if it names any.
    val shut = schedule.editWindow?.takeIf { !EditWindows.isOpen(it, minuteOfDay) }
    SwipeToDelete(
        onDelete = { onDelete(schedule) },
        enabled = !running && lockedUntil == null && shut == null,
        undoLabel = "deleting ${schedule.name}",
    ) {
        ScheduleCard(
            schedule = schedule,
            running = running,
            lockedUntil = lockedUntil,
            shutWindow = shut,
            now = now,
            override = override,
            onClick = { onEdit(schedule.id) },
            onToggle = { onToggle(schedule, it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleCard(
    schedule: Schedule,
    running: Boolean,
    lockedUntil: Long?,
    shutWindow: EditWindow?,
    now: Long,
    override: ScheduleOverride?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val c = Obsidian.colors
    val shape = RoundedCornerShape(CardRadius)
    val zone = ZoneId.systemDefault()
    val next = remember(schedule, now, override) { ScheduleEvaluator.nextStart(schedule, now, zone, override) }
    val target = remember(schedule, now, override) { ScheduleEvaluator.targetOccurrence(schedule, now, zone, override) }
    val skippingNext = target != null && override?.skippedOccurrenceStart == target.start
    val shiftMinutes = if (target != null && override?.shiftedOccurrenceStart == target.start) override.shiftMinutes else 0
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (running) c.accent.copy(alpha = 0.10f) else c.bgSecondary)
            .then(if (running) Modifier.border(1.dp, c.accentFill, shape) else Modifier)
            .clickable(onClickLabel = "Edit ${schedule.name}", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(ScheduleIcons.of(schedule.icon), contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).alpha(if (schedule.enabled) 1f else 0.6f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(schedule.name, style = MaterialTheme.typography.titleSmall, color = c.textNormal)
                    if (running) {
                        Spacer(Modifier.width(8.dp))
                        Tag("on now", accent = true)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    "${formatMinuteOfDay(context, schedule.startMinute)} – ${formatMinuteOfDay(context, schedule.endMinute)} · " +
                        formatDays(schedule.days),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
            }
            Spacer(Modifier.width(12.dp))
            ObsidianToggle(schedule.enabled, onToggle, enabled = !running && lockedUntil == null && shutWindow == null)
        }
        val tags = buildList {
            if (schedule.allowsOnly) add("all but ${pluralApps(schedule.allowed.size)} shut") else if (schedule.shut.isNotEmpty()) add("${pluralApps(schedule.shut.size)} shut")
            if (schedule.minimalMode) add("quiet home screen")
            if (schedule.greyscale) add("greyscale")
            when (schedule.dnd) {
                DndMode.PRIORITY -> add("priority only")
                DndMode.SILENCE -> add("silent")
                DndMode.OFF -> Unit
            }
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { Tag(it) }
            }
        }
        if (shutWindow != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                "can be changed from ${formatMinuteOfDay(context, shutWindow.startMinute)}",
                style = MaterialTheme.typography.labelMedium,
                color = c.textFaint,
            )
        } else if (lockedUntil != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                "locked until ${formatTime(context, lockedUntil)}",
                style = MaterialTheme.typography.labelMedium,
                color = c.textFaint,
            )
        } else if (!running && schedule.enabled && next != null) {
            Spacer(Modifier.height(10.dp))
            val statusLine = when {
                skippingNext -> "skipping next · starts ${formatRelative(context, next)}"
                shiftMinutes != 0 -> "starts ${formatRelative(context, next)} · shifted ${formatShift(shiftMinutes)}"
                else -> "starts ${formatRelative(context, next)}"
            }
            Text(
                statusLine,
                style = MaterialTheme.typography.labelMedium,
                color = if (skippingNext || shiftMinutes != 0) c.textMuted else c.accentText,
            )
        }
    }
}

/** "+1 h", "+30 min", "−30 min". */
internal fun formatShift(minutes: Int): String {
    val sign = if (minutes > 0) "+" else "−"
    val abs = kotlin.math.abs(minutes)
    return if (abs % 60 == 0) "$sign${abs / 60} h" else "$sign$abs min"
}
