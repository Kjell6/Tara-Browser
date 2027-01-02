package de.kjell.zencompanion.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R

/*
 * The shared Material 3 pieces every list screen is built from: the sheet's
 * top bar, page heading and section label, segmented rows for long (lazy)
 * lists, swipe-to-delete, the search field, the empty state and the quick
 * action tiles. A screen composes these instead of drawing its own, so every
 * list in the app looks and behaves the same.
 *
 * Short, fixed groups use [ZenListGroup]; a LazyColumn gives each row
 * [zenLazySegment] with its index in the group instead, which draws the same
 * segments one item at a time.
 */

/** The segment shape for row [index] of [count]: large outer, small inner corners. */
internal fun zenSegmentShape(index: Int, count: Int): Shape {
    val top = if (index == 0) ZenListCardCorner else ZenListSegmentCorner
    val bottom = if (index == count - 1) ZenListCardCorner else ZenListSegmentCorner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/**
 * One row of a segmented group inside a LazyColumn: the same fill, corners
 * and gaps as [ZenListGroup], applied per item so a long list still composes
 * only what is on screen.
 */
@Composable
internal fun Modifier.zenLazySegment(index: Int, count: Int): Modifier {
    val shape = zenSegmentShape(index, count)
    return this
        .padding(top = if (index > 0) ZenListSegmentGap else 0.dp)
        .fillMaxWidth()
        .clip(shape)
        .background(zenListSegmentColor())
}

/**
 * The top bar of a sheet page: native `TopAppBar` with an optional back
 * arrow, the page's actions and a close button, on the sheet's own fill.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ZenSheetTopBar(
    title: String,
    onClose: (() -> Unit)?,
    onBack: (() -> Unit)? = null,
    /** What closing means: "Cancel" where the sheet has a button that applies. */
    closeLabel: String = stringResource(R.string.common_done),
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                    )
                }
            }
        },
        actions = {
            actions()
            if (onClose != null) {
                IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = closeLabel,
                    )
                }
            }
        },
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
    )
}

/** A page's own title above its list, announced as a heading. */
@Composable
internal fun ZenPageHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .padding(start = 16.dp, top = 4.dp, bottom = 16.dp)
            .semantics { heading() },
    )
}

/**
 * The label above a group: Material's list subheader. [spaced] adds the gap
 * that separates it from the group before it, for lists that place labels
 * as their own items.
 */
@Composable
internal fun ZenListSectionLabel(text: String, modifier: Modifier = Modifier, spaced: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(start = 16.dp, top = if (spaced) 24.dp else 8.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

/**
 * A row that leaves its list with a swipe to the start, Material's
 * swipe-to-dismiss with the error colour behind it. The row underneath gets
 * the segment's own opaque fill, so the red never shows through at rest, and
 * TalkBack gets the same delete as an action. With [onRestore] a swipe to the
 * end takes the row out of the list the other way, back to where it came from,
 * or, when it [keepsRowOnRestore], lets the row settle again.
 *
 * A swipe that is no delete brings its own [icon] and, with [destructive] off,
 * a calm colour. [rowColor] is the fill the row stands on.
 */
@Composable
internal fun ZenSwipeToDelete(
    deleteLabel: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    restoreLabel: String = "",
    onRestore: (() -> Unit)? = null,
    keepsRowOnRestore: Boolean = false,
    restoreIcon: ImageVector = Icons.AutoMirrored.Outlined.Undo,
    icon: ImageVector = Icons.Outlined.Delete,
    destructive: Boolean = true,
    rowColor: Color = zenListSegmentColor(),
    content: @Composable () -> Unit,
) {
    // The state keeps the first callback it was given, and a row can change under its key.
    val delete by rememberUpdatedState(onDelete)
    val restore by rememberUpdatedState(onRestore)
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> delete()
                SwipeToDismissBoxValue.StartToEnd -> {
                    restore?.invoke()
                    if (keepsRowOnRestore) return@rememberSwipeToDismissBoxState false
                }
                SwipeToDismissBoxValue.Settled -> return@rememberSwipeToDismissBoxState false
            }
            true
        },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier.semantics {
            customActions = listOfNotNull(
                onRestore?.let {
                    CustomAccessibilityAction(restoreLabel) {
                        it()
                        true
                    }
                },
                CustomAccessibilityAction(deleteLabel) {
                    onDelete()
                    true
                },
            )
        },
        enableDismissFromStartToEnd = onRestore != null,
        backgroundContent = {
            // Only while a swipe is under way: drawn at rest, the colour bled
            // through the anti-aliased rounded corners as a thin rim.
            val direction = state.dismissDirection
            if (direction == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
            val restores = direction == SwipeToDismissBoxValue.StartToEnd
            val colors = MaterialTheme.colorScheme
            val (fill, tint) = when {
                restores -> colors.primary to colors.onPrimary
                destructive -> colors.error to colors.onError
                else -> colors.secondary to colors.onSecondary
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fill),
                contentAlignment = if (restores) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // A bin says it all; anything else is put in words. TalkBack
                    // has the same words as the row's action.
                    if (!restores && !destructive) {
                        Text(
                            text = deleteLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = tint,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                    Icon(
                        imageVector = if (restores) restoreIcon else icon,
                        contentDescription = null,
                        tint = tint,
                    )
                }
            }
        },
    ) {
        Box(Modifier.background(rowColor)) { content() }
    }
}

/** A search field in Material's search-bar shape: full pill, segment fill, no underline. */
@Composable
internal fun ZenSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.browser_clear_search))
                }
            }
        } else {
            null
        },
        placeholder = { Text(placeholder) },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = zenListSegmentColor(),
            unfocusedContainerColor = zenListSegmentColor(),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/** What an empty list or page says: one line of quiet grey type. */
@Composable
internal fun ZenEmptyState(
    text: String,
    modifier: Modifier = Modifier,
    /** An optional way out of the state, under the line. */
    action: (@Composable () -> Unit)? = null,
    /** False inside a sheet sized to its content: the state takes only its own height. */
    fillHeight: Boolean = true,
) {
    Box(
        if (fillHeight) modifier.fillMaxSize() else modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            action?.invoke()
        }
    }
}

/** One quick action: icon over label. */
internal data class ZenTile(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    /** The tile is a switch, and on: null for one that only acts. */
    val checked: Boolean? = null,
    /** Drawn over the tile in its own box, for a menu anchored to it. */
    val anchored: (@Composable () -> Unit)? = null,
    /** Stands in for [icon]: a picture in its own colours. */
    val picture: (@Composable () -> Unit)? = null,
) {
    @Composable
    fun Icon(tint: Color = LocalContentColor.current) =
        picture?.invoke() ?: Icon(imageVector = icon, contentDescription = null, tint = tint)
}

/** The fill of a tile that is a switch, turned on. */
@Composable
internal fun zenTileColor(checked: Boolean): Color =
    if (checked) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f).compositeOver(zenListSegmentColor())
    } else {
        zenListSegmentColor()
    }

/** What a tile that is a switch tells TalkBack. */
internal fun Modifier.zenTileSemantics(checked: Boolean?): Modifier =
    if (checked == null) this else semantics { toggleableState = ToggleableState(checked) }

/**
 * The corners of tile [index] of [count] in row [row] of [rows]: large where
 * the block of tiles ends, small where tiles meet.
 */
internal fun zenTileShape(index: Int, count: Int, row: Int, rows: Int): Shape {
    fun corner(outer: Boolean) = if (outer) ZenListCardCorner else ZenListSegmentCorner
    return RoundedCornerShape(
        topStart = corner(row == 0 && index == 0),
        topEnd = corner(row == 0 && index == count - 1),
        bottomEnd = corner(row == rows - 1 && index == count - 1),
        bottomStart = corner(row == rows - 1 && index == 0),
    )
}

/**
 * Rows of quick actions as one connected group: the segmented list turned
 * on its side, with the large corner on the outer ends and the small corner
 * where tiles meet. Each tile is an equal share of its row's width.
 */
@Composable
internal fun ZenTileRows(rows: List<List<ZenTile>>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ZenListSegmentGap)) {
        rows.forEachIndexed { row, tiles -> ZenTileRow(tiles, row, rows.size) }
    }
}

@Composable
private fun ZenTileRow(tiles: List<ZenTile>, row: Int, rows: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ZenListSegmentGap),
    ) {
        tiles.forEachIndexed { index, tile ->
            val shape = zenTileShape(index, tiles.size, row, rows)
            Box(Modifier.weight(1f)) {
            Surface(
                onClick = tile.onClick,
                enabled = tile.enabled,
                shape = shape,
                color = zenTileColor(tile.checked == true),
                modifier = Modifier
                    .fillMaxWidth()
                    .zenTileSemantics(tile.checked)
                    .heightIn(min = ZenTileMinHeight),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (tile.enabled) 1f else 0.38f }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    tile.Icon()
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tile.label,
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = if (tile.picture == null) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            tile.anchored?.invoke()
            }
        }
    }
}

internal val ZenTileMinHeight: Dp = 64.dp
