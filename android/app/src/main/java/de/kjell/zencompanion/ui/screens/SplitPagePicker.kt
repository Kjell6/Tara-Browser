package de.kjell.zencompanion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.components.Favicon
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.chrome
import kotlin.math.max
import kotlin.math.min

/**
 * The picker's card and control sizes, in dp, from the pane's own bounds.
 * Port of the maths in iOS `SplitPagePicker`.
 */
internal data class SplitPickerMetrics(
    val bottom: Float,
    val topPadding: Float,
    val contentWidth: Float,
    val cardWidth: Float,
    val cardHeight: Float,
    val aspect: Float,
)

internal fun splitPickerMetrics(
    width: Float,
    height: Float,
    pageAspect: Float,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
    safeLeading: Float = 0f,
    safeTrailing: Float = 0f,
): SplitPickerMetrics {
    val bottom = max(16f, if (safeBottom > 0f) safeBottom - 8f else 20f)
    val searchHeight = 46f
    val topPadding = max(24f, safeTop + 12f)
    val titleHeight = 18f
    val titleGap = 8f
    val aspect = (if (pageAspect.isFinite()) pageAspect else 0.5f).coerceIn(0.25f, 3f)
    val contentWidth = max(0f, width - safeLeading - safeTrailing)
    val maxImageHeight = max(
        72f,
        height - searchHeight - 12f - bottom - topPadding - 4f - titleGap - titleHeight,
    )
    val widthLimit = min(280f, max(96f, (contentWidth - 48f) * 0.72f))
    val imageHeight = max(72f, min(maxImageHeight, widthLimit / aspect))
    val imageWidth = max(72f, imageHeight * aspect)
    return SplitPickerMetrics(
        bottom = bottom,
        topPadding = topPadding,
        contentWidth = contentWidth,
        cardWidth = imageWidth,
        cardHeight = imageHeight,
        aspect = aspect,
    )
}

/** Other open pages the picker offers, newest first, excluding the first half. */
internal fun splitPickerChoices(pages: List<OpenPage>, excluding: String): List<OpenPage> =
    pages
        .filter { it.id != excluding && it.url.isNotEmpty() }
        .sortedByDescending { it.lastUsedAt }

/**
 * The picker for a split's second pane: other open pages as picture cards,
 * newest first, and a field for a new address or search. The cards are the
 * tab switcher's cards: the page's own proportions, top-cropped picture,
 * rounded corners and its icon and name below. Port of iOS `SplitPagePicker`.
 *
 * All safe-area parameters and [pageAspect] are in dp, the pane's width /
 * height for the cards. [onSearch] only opens the browser's address editor;
 * the field here never takes text itself.
 */
@Composable
internal fun SplitPagePicker(
    pages: BrowserPages,
    excluding: String,
    pageAspect: Float,
    modifier: Modifier = Modifier,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
    safeLeading: Float = 0f,
    safeTrailing: Float = 0f,
    onPickPage: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val zen = LocalZenColors.current
    val allPages by pages.store.pages.collectAsState()
    val choices = remember(allPages, excluding) { splitPickerChoices(allPages, excluding) }
    val background = remember(zen.background, zen.space) {
        Brush.verticalGradient(listOf(zen.background, zen.space))
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(background)
            .semantics { isTraversalGroup = true },
    ) {
        val metrics = remember(
            maxWidth,
            maxHeight,
            pageAspect,
            safeTop,
            safeBottom,
            safeLeading,
            safeTrailing,
        ) {
            splitPickerMetrics(
                width = maxWidth.value,
                height = maxHeight.value,
                pageAspect = pageAspect,
                safeTop = safeTop,
                safeBottom = safeBottom,
                safeLeading = safeLeading,
                safeTrailing = safeTrailing,
            )
        }
        val privateLabel = stringResource(R.string.kept_private_tab)
        val newPageLabel = stringResource(R.string.kept_new_page)
        val cancelLabel = stringResource(R.string.common_cancel)
        Column(Modifier.fillMaxSize()) {
            if (choices.isEmpty()) {
                // As on iOS: no cards leaves the pane empty above the controls.
                Spacer(Modifier.weight(1f))
            } else {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = (18f + safeLeading).dp,
                        end = (18f + safeTrailing).dp,
                        top = metrics.topPadding.dp,
                        bottom = 4.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(choices, key = { it.id }) { page ->
                        SplitPickerCard(
                            page = page,
                            pages = pages,
                            widthDp = metrics.cardWidth,
                            heightDp = metrics.cardHeight,
                            title = pageCardTitle(page, privateLabel, newPageLabel),
                            onPick = { onPickPage(page.id) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = (18f + safeLeading).dp,
                        end = (18f + safeTrailing).dp,
                        bottom = metrics.bottom.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(zen.chrome)
                        .clickable(role = Role.Button, onClick = onSearch)
                        .semantics { contentDescription = SplitViewText.searchPlaceholder }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = zen.ink.copy(alpha = 0.6f),
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = SplitViewText.searchPlaceholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = zen.ink.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(zen.chrome)
                        .clickable(role = Role.Button, onClick = onCancel)
                        .semantics { contentDescription = cancelLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = zen.ink,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

/** One card of the picker: the page's picture in its deck shape, icon and name below. */
@Composable
private fun SplitPickerCard(
    page: OpenPage,
    pages: BrowserPages,
    widthDp: Float,
    heightDp: Float,
    title: String,
    onPick: () -> Unit,
) {
    val zen = LocalZenColors.current
    val surface = MaterialTheme.colorScheme.surface
    val session = remember(page.id) { pages.session(page.id) }
    val shape = remember(GridCardCorner) { RoundedCornerShape(GridCardCorner) }
    val inSplit = remember(page.id) { pages.store.splitContaining(page.id) != null }
    LaunchedEffect(page.id) { session?.let(pages::loadShot) }
    DisposableEffect(page.id) { onDispose { session?.let(pages::dropShot) } }
    Column(
        modifier = Modifier
            .width(widthDp.dp)
            .clickable(role = Role.Button, onClick = onPick)
            .semantics { contentDescription = title },
    ) {
        Box(
            modifier = Modifier
                .size(widthDp.dp, heightDp.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.2f),
                    spotColor = Color.Black.copy(alpha = 0.2f),
                )
                .clip(shape)
                .background(surface),
        ) {
            if (page.isPrivate) {
                PrivatePageCover()
            } else {
                OpenPageShot(
                    page = page,
                    session = session,
                    surface = surface,
                    // Half a split has a half's picture: filled to the card's
                    // height it would be far too large.
                    contentScale = if (inSplit) ContentScale.FillWidth else ContentScale.Crop,
                )
            }
            Box(Modifier.fillMaxSize().border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.width(widthDp.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (page.isPrivate) {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = null,
                    tint = zen.ink,
                    modifier = Modifier.size(width = 14.dp, height = 11.dp),
                )
            } else if (page.url.isNotEmpty()) {
                Favicon(urlString = page.url, size = 14.dp)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = zen.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
