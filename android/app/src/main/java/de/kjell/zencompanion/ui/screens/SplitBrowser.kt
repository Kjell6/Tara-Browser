package de.kjell.zencompanion.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.SplitPane
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.components.Favicon
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.chrome
import kotlin.math.max

/**
 * State of the split UI while a split (or its picker) is on screen. The store
 * owns the split itself; this holds only what the animation, the bars and the
 * picker need across recompositions, as iOS `MiniBrowserView`'s split state.
 */
@Stable
class SplitUiState(val controller: SplitController) {
    /** The pane growing into (or out of) the whole page while entering/leaving. */
    var morphPane by mutableStateOf<SplitPane?>(null)
    var morphProgress by mutableFloatStateOf(0f)
    var morphEpoch = 0

    /** Swap pictures over the live pages, and how far the leap has run. */
    var swapSnapshot by mutableStateOf<SplitSwapSnapshot?>(null)
    var swapSlide by mutableFloatStateOf(0f)
    var swapEpoch = 0

    /** Which of the two split bar slots is the active half (0 first, 1 second). */
    var frontBarSlot by mutableIntStateOf(0)

    /** The picker's search uses the first page's address editor for the split. */
    var searchingForSplit by mutableStateOf(false)

    /** The split's bar slots need a resting pill that fades in after landing. */
    var restingBarShown by mutableStateOf(false)
}

@Composable
internal fun rememberSplitUiState(): SplitUiState {
    val controller = rememberSplitController()
    return remember(controller) { SplitUiState(controller) }
}

/** Insets and bar clearances for the split panes, all in dp. */
data class SplitLayoutInsets(
    val top: Float,
    val left: Float,
    val right: Float,
    val navigation: Float,
    /** The single-page bottom clearance (what the ordinary bar reserves). */
    val singleClearance: Float,
)

/** Bottom gap metrics of the split bars, in dp (ported from iOS metrics). */
internal const val SplitPillHeightDp = 24f
internal const val SplitPillGapDp = 6f
internal const val SplitActiveBarHeightDp = 44f
internal const val SplitActiveBarGapDp = 12f

/**
 * Air under the small pill: against the screen edge it sits just above the
 * gesture bar, otherwise 6 dp above the gap (iOS `splitMinimizedGapPadding`).
 */
internal fun splitPillBottomGap(touchesBottom: Boolean, navigationInset: Float): Float =
    if (!touchesBottom) {
        SplitPillGapDp
    } else {
        max(10f, navigationInset - 17f)
    }

/**
 * Air under the active split bar: its tailored bottom gap where the pane
 * touches the screen edge, and a small margin above the gap otherwise.
 */
internal fun splitActiveBottomGap(touchesBottom: Boolean, navigationInset: Float): Float =
    if (!touchesBottom) {
        SplitActiveBarGapDp
    } else {
        max(8f, navigationInset - 14f).coerceAtLeast(10f)
    }

/**
 * Height a split pane's page keeps clear at its foot for its bar: the full
 * one-row bar, or the small pill (iOS `splitPageClearance`).
 */
internal fun splitPageClearance(
    touchesBottom: Boolean,
    minimized: Boolean,
    navigationInset: Float,
): Float = if (minimized) {
    splitPillBottomGap(touchesBottom, navigationInset) + SplitPillHeightDp
} else {
    splitActiveBottomGap(touchesBottom, navigationInset) + SplitActiveBarHeightDp
}

/** The stable page layout size (dp) while the handle is dragged or settling. */
internal fun splitPaneContentSize(
    side: SplitPane,
    geo: SplitGeometry,
    controller: SplitController,
    morphPane: SplitPane?,
): androidx.compose.ui.geometry.Size? {
    val ratio = controller.contentRatio ?: return null
    if (morphPane != null || controller.closing) return null
    if (geo.sideBySide) {
        val frozen = SplitGeometry(
            size = geo.size,
            ratio = ratio,
            sideBySide = true,
            gap = geo.gap,
        )
        return frozen.paneFrame(side).size
    }
    val height = if (controller.dragging) {
        geo.usable * (1f - SplitStyle.minRatio)
    } else {
        val settled = SplitGeometry(
            size = geo.size,
            ratio = ratio,
            sideBySide = false,
            gap = geo.gap,
        )
        settled.paneFrame(side).height
    }
    return androidx.compose.ui.geometry.Size(geo.size.width, height)
}

/**
 * A minimal placeholder for the second pane's picker until the full
 * [SplitPagePicker] lands: other open pages as rows, a search field opening
 * the browser's own address editor, and a close control. Calls the same
 * callbacks the real picker uses (`onPickPage(id)`, `onSearch`, `onCancel`).
 */
@Composable
internal fun SplitPickerPlaceholder(
    pages: BrowserPages,
    excluding: String,
    openPages: List<OpenPage>,
    onPickPage: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val zen = LocalZenColors.current
    val choices = remember(openPages, excluding) {
        openPages.filter { it.id != excluding && it.url.isNotEmpty() }.sortedByDescending { it.lastUsedAt }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(zen.background)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = SplitViewText.splitView,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = zen.ink,
            )
            IconButton(onClick = onCancel) {
                Icon(Icons.Outlined.Close, contentDescription = stringResourceCancel(), tint = zen.ink)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(zen.chrome, RoundedCornerShape(22.dp))
                .clickable(onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = zen.ink.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = SplitViewText.searchPlaceholder,
                style = MaterialTheme.typography.bodyMedium,
                color = zen.ink.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            choices.forEach { page ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickPage(page.id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Favicon(urlString = page.url, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = page.title.ifEmpty { page.url },
                            style = MaterialTheme.typography.bodyMedium,
                            color = zen.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = page.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = zen.ink.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun stringResourceCancel(): String = androidx.compose.ui.res.stringResource(de.kjell.zencompanion.R.string.common_cancel)
