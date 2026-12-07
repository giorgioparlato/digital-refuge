package app.bedtime.ui.limits

import kotlinx.coroutines.launch

import androidx.compose.runtime.rememberCoroutineScope

import app.bedtime.ui.components.SegmentedChoice

import app.bedtime.ui.components.SectionCard

import app.bedtime.ui.components.SectionLabel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.stats.HeatColours
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.ui.components.AddCircleButton
import app.bedtime.ui.components.CardRadius
import app.bedtime.data.AppLimit
import app.bedtime.data.Repository
import app.bedtime.data.UsageDay
import app.bedtime.engine.Limits
import app.bedtime.ui.components.CtaButton
import app.bedtime.ui.components.Text
import app.bedtime.ui.components.ObsidianTopBar
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.formatMinutes
import app.bedtime.ui.formatWaitSeconds
import app.bedtime.ui.pluralApps
import app.bedtime.ui.theme.Obsidian
import java.time.LocalDate

/** The limits tab: limits that hold every day. */
@Composable
fun LimitsScreen(onEdit: (String) -> Unit, onCreate: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
    val usage by repo.usage.collectAsStateWithLifecycle(initialValue = emptyList())
    val loaded = settings ?: return
    LimitsContent(
        limits = loaded.limits,
        usage = usage,
        today = LocalDate.now().toEpochDay(),
        onEdit = onEdit,
        onCreate = onCreate,
        runNudge = loaded.runNudgeMinutes,
        onRunNudge = { m -> scope.launch { repo.updateSettings { it.copy(runNudgeMinutes = m) } } },
    )
}

@Composable
internal fun LimitsContent(
    limits: List<AppLimit>,
    usage: List<UsageDay>,
    today: Long,
    onEdit: (String) -> Unit,
    onCreate: () -> Unit,
    /** Minutes in a row on the phone before a nudge, or null for none. */
    runNudge: Int? = null,
    onRunNudge: (Int?) -> Unit = {},
) {
    val c = Obsidian.colors
    val todayUsage = usage.lastOrNull { it.day == today } ?: UsageDay(today)
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = { ObsidianTopBar("limits", subtitle = "every day, not only in a session") },
        floatingActionButton = {
            if (limits.isNotEmpty()) {
                AddCircleButton("new limit", onClick = onCreate)
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (limits.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(
                            "No limits yet. Add one to set a daily time budget or a pause before an app opens.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.textMuted,
                        )
                        Spacer(Modifier.height(16.dp))
                        CtaButton("Create a limit", onClick = onCreate, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            items(limits.size, key = { limits[it].id }) { index ->
                LimitCard(limits[index], todayUsage, today, onClick = { onEdit(limits[index].id) })
            }
            // Not one app's limit but the whole phone's: how long in a row before a nudge.
            item(key = "nudge") {
                SectionLabel("the whole phone", Modifier.padding(top = 8.dp))
                SectionCard(title = "A nudge after time in a row", subtitle = "After so long on the phone without the screen going off, in any app, a full screen asks if it's still what you meant to do. Never during a call") {
                    val nudges = listOf<Int?>(null, 5, 10, 15, 20, 30, 45)
                    SegmentedChoice(
                        options = nudges.map { it?.toString() ?: "Off" },
                        selected = nudges.indexOf(runNudge).coerceAtLeast(0),
                        onSelect = { onRunNudge(nudges[it]) },
                    )
                    Text("Minutes", style = MaterialTheme.typography.labelMedium, color = c.textMuted, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/** What a limit does, in a line. */
internal fun limitSummary(limit: AppLimit): String {
    val rules = limit.rules
    return buildList {
        add(pluralApps(rules.apps.size))
        rules.pauseSeconds?.takeIf { it > 0 }?.let { add("${formatWaitSeconds(it)} pause") }
        rules.dailyMinutes?.let { add("${formatMinutes(it.toLong())} a day" + if (!rules.shared && rules.apps.size > 1) " each" else "") }
        rules.dailyOpens?.let { add(opensADay(it) + if (!rules.shared && rules.apps.size > 1) " each" else "") }
    }.joinToString(" · ")
}

/**
 * A limit card sharing the focus tab's icon-and-card grammar: leading icon, name and remaining time
 * cleanly aligned, and a thin bottom progress rail that warms from sage through cream to clay rose
 * as the daily budget fills up (so progress never slices across the text).
 */
@Composable
internal fun LimitCard(limit: AppLimit, today: UsageDay, todayDay: Long, onClick: () -> Unit) {
    val c = Obsidian.colors
    val shape = RoundedCornerShape(CardRadius)
    val rules = limit.rules
    val budget = rules.dailyMinutes
    val lifted = limit.id in today.lifted
    val extra = Limits.extraMinutes(limit, today)
    val total = (budget ?: 0) + extra
    val used = Limits.usedSeconds(limit, today) / 60
    val pause = rules.pauseSeconds?.takeIf { it > 0 }?.let { "${formatWaitSeconds(it)} pause" }
    val tide = if (budget == null || lifted) 0f else (used.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    val opensLeft = Limits.opensLeft(limit, rules.apps.firstOrNull().orEmpty(), today)?.takeIf { rules.shared || rules.apps.size == 1 }
    val depleted = (budget != null && !lifted && used >= total) || (budget == null && opensLeft != null && opensLeft <= 0)
    val left = when {
        budget == null && opensLeft != null -> if (opensLeft <= 0) "no opens left" else if (opensLeft == 1) "1 open left" else "$opensLeft opens left"
        budget == null -> pause.orEmpty()
        lifted -> "lifted today"
        used >= total -> "none left"
        else -> "${formatMinutes(total - used)} left"
    }
    val details = buildList {
        budget?.let { add("${formatMinutes(it.toLong())} a day" + if (!rules.shared && rules.apps.size > 1) " each" else "") }
        rules.dailyOpens?.let { add(opensADay(it) + if (!rules.shared && rules.apps.size > 1) " each" else "") }
        if (budget == null || rules.apps.size > 1) add(pluralApps(rules.apps.size))
        if (budget != null && pause != null) add(pause)
        if (extra > 0) add("$extra extra today")
        when {
            limit.deleteFromDay != null -> add("ends at midnight")
            limit.next != null && limit.nextFromDay > todayDay -> add("looser from tomorrow")
        }
    }.joinToString(" · ")
    // Smooth sage → cream → clay rose along the daily budget rail (halfway = cream, full = clay rose).
    val railColor = if (tide > 0f) HeatColours.at((tide * 1000).toLong(), 500L, 1000L) else c.accent
    val statusColor = if (depleted || tide >= 0.8f) c.distracting else c.textNormal
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.bgSecondary)
            .clickable(onClickLabel = "Edit ${limit.name}", onClick = onClick),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                BedtimeIcons.Hourglass,
                contentDescription = null,
                tint = if (depleted || tide >= 0.8f) c.distracting else c.accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        limit.name.ifBlank { "unnamed limit" },
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textNormal,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        left,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (depleted || tide >= 0.8f) FontWeight.Medium else null,
                        color = statusColor,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(details, style = MaterialTheme.typography.bodySmall, color = c.textSoft)
            }
        }
        if (budget != null && !lifted) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(c.interactive)) {
                if (tide > 0f) {
                    Box(Modifier.fillMaxWidth(tide).height(3.dp).background(railColor))
                }
            }
        }
    }
}
