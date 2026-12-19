package app.bedtime.ui.minimal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.RectangleShape
import app.bedtime.data.HomeStyle
import app.bedtime.ui.homestyle.palette

/**
 * Hosts sheets and top panels inline inside a WindowManager overlay (where Android forbids creating
 * child Dialog / ModalBottomSheet windows with a Service context). Null inside Activities, which keep
 * using normal Dialog / ModalBottomSheet windows.
 */
@Stable
internal class OverlayModalHost {
    internal class Entry(
        val onDismiss: () -> Unit,
        val bottomSheet: Boolean,
        val content: @Composable () -> Unit,
    )

    internal val entries = mutableStateListOf<Entry>()
    private var typingCount by mutableStateOf(0)

    val needsFocus: Boolean get() = entries.isNotEmpty() || typingCount > 0

    fun push(entry: Entry) {
        entries.add(entry)
    }

    fun remove(entry: Entry) {
        entries.remove(entry)
    }

    fun dismissTop(): Boolean {
        val top = entries.lastOrNull() ?: return false
        top.onDismiss()
        return true
    }

    fun clearAll() {
        entries.toList().forEach { it.onDismiss() }
        entries.clear()
        typingCount = 0
    }

    fun onTyping(active: Boolean) {
        typingCount = (typingCount + if (active) 1 else -1).coerceAtLeast(0)
    }
}

internal val LocalOverlayModalHost = staticCompositionLocalOf<OverlayModalHost?> { null }

/** Renders any sheets or panels pushed onto [host], above the overlay's main content. */
@Composable
internal fun OverlayModalLayer(host: OverlayModalHost) {
    host.entries.forEach { entry ->
        if (entry.bottomSheet) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = entry.onDismiss,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    entry.content()
                }
            }
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
            ) {
                entry.content()
            }
        }
    }
}

/**
 * A sheet from the bottom of the screen, for what a widget's tap or hold opens. Dragging it down, a
 * tap beside it or Back puts it away; a list inside it scrolls first, and only once it's back at its
 * top does a drag down move the sheet. Material's sheet carries the motion; the look is [HomeSheet]'s
 * own, so it's drawn transparent with no handle of its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeSheetDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val overlayHost = LocalOverlayModalHost.current
    if (overlayHost != null) {
        val latestDismiss = androidx.compose.runtime.rememberUpdatedState(onDismiss)
        val latestContent = androidx.compose.runtime.rememberUpdatedState(content)
        val entry = remember {
            OverlayModalHost.Entry(
                onDismiss = { latestDismiss.value() },
                bottomSheet = true,
                content = { latestContent.value() },
            )
        }
        DisposableEffect(overlayHost, entry) {
            overlayHost.push(entry)
            onDispose { overlayHost.remove(entry) }
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) { content() }
}

private val SheetShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)

/** The sheet itself, a shade lifted from the home's background, with rounded top corners. */
@Composable
internal fun HomeSheet(style: HomeStyle, content: @Composable ColumnScope.() -> Unit) {
    val p = style.palette()
    HomeSheet(p.background, p.faint, content)
}

/** The same, from the screen's [background] and [faint] colours. */
@Composable
internal fun HomeSheet(background: Color, faint: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .sheetSurface(background, faint)
            .padding(horizontal = 22.dp)
            .padding(top = 10.dp, bottom = 18.dp),
    ) {
        SheetHandle(faint)
        content()
    }
}

/**
 * What every sheet from the bottom stands on: a shade lifted from the screen's [background], rounded
 * at the top and clear of the gesture bar.
 */
internal fun Modifier.sheetSurface(background: Color, faint: Color): Modifier {
    val lift = if (background.luminance() > 0.5f) Color(0x14000000) else Color(0x1AFFFFFF)
    return this
        .clip(SheetShape)
        .background(lift.compositeOver(background))
        .border(1.dp, faint.copy(alpha = 0.2f), SheetShape)
        .navigationBarsPadding()
}

/** The small bar at the top of a sheet, saying it came up from below and can go back down. */
@Composable
internal fun SheetHandle(faint: Color) {
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(faint.copy(alpha = 0.4f)))
    }
}
