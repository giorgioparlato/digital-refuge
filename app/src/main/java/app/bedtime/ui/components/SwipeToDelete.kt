package app.bedtime.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Default grace window before a swipe-delete commits, giving a calm one-tap undo. */
const val SWIPE_DELETE_UNDO_MS = 5_000L

/**
 * Swipe a row left to reveal a red "delete" button behind it; deleting takes a second tap on that
 * button, so it never happens by accident. Swiping right closes it again. With [swipeAway], where a
 * deletion can be undone (notes go to a trash), a swipe most of the way across deletes it at once.
 *
 * When [undoMillis] > 0 (5 seconds by default), tapping delete replaces the row with a short
 * countdown bar and an "undo" button before [onDelete] actually runs. Leaving the screen while the
 * countdown is running still commits the deletion (unless the row became locked).
 *
 * [panel] should match the screen behind the row, so the red button only shows once revealed.
 */
@Composable
fun SwipeToDelete(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    panel: Color = Obsidian.colors.bgPrimary,
    swipeAway: Boolean = false,
    undoMillis: Long = SWIPE_DELETE_UNDO_MS,
    undoLabel: String = "deleting",
    content: @Composable () -> Unit,
) {
    val c = Obsidian.colors
    val scope = rememberCoroutineScope()
    val latestOnDelete by rememberUpdatedState(onDelete)
    val latestEnabled by rememberUpdatedState(enabled)
    var pendingDelete by remember { mutableStateOf(false) }
    var committed by remember { mutableStateOf(false) }

    // If the row becomes locked (e.g. a schedule just started), cancel any pending deletion immediately.
    LaunchedEffect(enabled) {
        if (!enabled) pendingDelete = false
    }

    // If the user leaves the screen while the 5-second grace timer is running, finish the deletion.
    DisposableEffect(Unit) {
        onDispose {
            if (pendingDelete && !committed && latestEnabled) {
                committed = true
                latestOnDelete()
            }
        }
    }

    if (!enabled) {
        // Locked: no reveal, so deleting can't be a way around a session.
        Box(modifier.fillMaxWidth().background(panel)) { content() }
        return
    }

    if (pendingDelete && undoMillis > 0L) {
        val remaining = remember { Animatable(1f) }
        LaunchedEffect(pendingDelete, undoMillis) {
            remaining.snapTo(1f)
            remaining.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = undoMillis.toInt(), easing = LinearEasing),
            )
            if (pendingDelete && !committed && latestEnabled) {
                committed = true
                pendingDelete = false
                latestOnDelete()
            }
        }
        val secondsLeft = ceil(remaining.value * undoMillis / 1000.0).toInt().coerceAtLeast(1)
        val shape = RoundedCornerShape(CardRadius)
        Column(
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.bgSecondary),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$undoLabel · ${secondsLeft}s",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "undo",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accentText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.accent.copy(alpha = 0.16f))
                        .clickable(onClickLabel = "undo delete") { pendingDelete = false }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height(3.dp).background(c.interactive)) {
                Box(
                    Modifier
                        .fillMaxWidth(remaining.value.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(c.red.copy(alpha = 0.75f)),
                )
            }
        }
        return
    }

    fun triggerDelete() {
        if (undoMillis > 0L) {
            committed = false
            pendingDelete = true
        } else {
            latestOnDelete()
        }
    }

    val revealPx = with(LocalDensity.current) { 96.dp.toPx() }
    val offset = remember { Animatable(0f) }

    var width by remember { mutableFloatStateOf(0f) }
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }) {
        // The delete button, revealed as the row slides left.
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            Box(
                Modifier
                    .width(88.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(CardRadius))
                    .background(c.red)
                    .clickable(onClickLabel = "delete") {
                        scope.launch { offset.animateTo(0f) }
                        triggerDelete()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("delete", color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            }
        }
        // The row itself, draggable and drawn over the button.
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .fillMaxWidth()
                .background(panel)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, dx ->
                            val furthest = if (swipeAway) -width else -revealPx
                            scope.launch { offset.snapTo((offset.value + dx).coerceIn(furthest, 0f)) }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (swipeAway && offset.value < -width * 0.45f) {
                                    // Most of the way across: gone, with the undo the list offers.
                                    offset.animateTo(-width)
                                    triggerDelete()
                                    offset.snapTo(0f)
                                } else {
                                    offset.animateTo(if (offset.value < -revealPx / 2) -revealPx else 0f)
                                }
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}
