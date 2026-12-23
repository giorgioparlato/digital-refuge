package app.bedtime.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bedtime.data.AppSettings
import app.bedtime.data.Features
import app.bedtime.data.RefugeFeature
import app.bedtime.data.Repository
import app.bedtime.ui.components.BedtimeIcons
import app.bedtime.ui.components.CardRadius
import app.bedtime.ui.components.LineIcons
import app.bedtime.ui.components.ObsidianToggle
import app.bedtime.ui.components.ObsidianTopBar
import app.bedtime.ui.components.OptionRow
import app.bedtime.ui.components.PageGutter
import app.bedtime.ui.components.SectionLabel
import app.bedtime.ui.components.Text
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.launch

/** Choose which optional parts of refuge are shown; turning one off hides it without deleting data. */
@Composable
fun ChooseFeaturesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { Repository.get(context) }
    val scope = rememberCoroutineScope()
    val settings by repo.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    ChooseFeaturesContent(
        settings = settings,
        onToggle = { feature, on ->
            if (feature == RefugeFeature.LAUNCHER && !on) app.bedtime.service.HomeRole.setOffered(context, false)
            if (feature == RefugeFeature.JOURNAL) app.bedtime.ui.minimal.ShareActivity.syncJournalShare(context, on && settings.journalOn)
            scope.launch { repo.updateSettings { Features.with(it, feature, on) } }
        },
        onBack = onBack,
    )
}

@Composable
internal fun ChooseFeaturesContent(
    settings: AppSettings,
    onToggle: (RefugeFeature, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val c = Obsidian.colors
    val screens = listOf(RefugeFeature.LAUNCHER, RefugeFeature.LOCK_SCREEN)
    val writingAndHabits = listOf(RefugeFeature.NOTES, RefugeFeature.JOURNAL, RefugeFeature.HABITS, RefugeFeature.VOICE)
    Scaffold(
        containerColor = c.bgPrimary,
        topBar = {
            ObsidianTopBar(
                "Choose features",
                onBack = onBack,
                subtitle = "keep only the parts of refuge you use",
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PageGutter),
        ) {
            Text(
                "Schedules, focus blocks, limits and phone-use insights are always on. Switch off any of the extras below to hide them from settings, tabs and widgets — your data stays safe on this phone if you turn them back on.",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
            SectionLabel("Screens", Modifier.padding(start = 2.dp))
            FeatureCard(screens, settings, onToggle)
            SectionLabel("Writing & habits", Modifier.padding(start = 2.dp))
            FeatureCard(writingAndHabits, settings, onToggle)
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun FeatureCard(
    features: List<RefugeFeature>,
    settings: AppSettings,
    onToggle: (RefugeFeature, Boolean) -> Unit,
) {
    val c = Obsidian.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(c.bgSecondary)
            .padding(horizontal = 14.dp, vertical = 2.dp),
    ) {
        features.forEachIndexed { index, feature ->
            val on = Features.isOn(settings, feature)
            OptionRow(
                icon = feature.icon(),
                title = feature.title,
                description = feature.description,
                onClick = { onToggle(feature, !on) },
                trailing = { ObsidianToggle(on, { onToggle(feature, it) }) },
            )
            if (index < features.lastIndex) {
                HorizontalDivider(Modifier.padding(start = 50.dp), color = c.border.copy(alpha = 0.6f))
            }
        }
    }
}

private fun RefugeFeature.icon(): ImageVector = when (this) {
    RefugeFeature.LAUNCHER -> LineIcons.Home
    RefugeFeature.LOCK_SCREEN -> LineIcons.Lock
    RefugeFeature.NOTES -> LineIcons.Edit
    RefugeFeature.JOURNAL -> LineIcons.DateRange
    RefugeFeature.HABITS -> LineIcons.CheckCircle
    RefugeFeature.VOICE -> BedtimeIcons.Mic
}
