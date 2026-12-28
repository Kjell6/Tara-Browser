package de.kjell.zencompanion.ui.theme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupProperties

/**
 * The Expressive Material 3 menu, in the app's colors.
 *
 * A menu is a popup of one or more rounded groups ([ZenMenuGroup]); items
 * morph their corners as the finger moves between them. Items come in two
 * flavours: [ZenMenuItem] for actions and [ZenSelectableMenuItem] for a
 * single-choice list, where the current row shows a checkmark. Call sites pass
 * the item's [index] and the group's item count so the corners round off at
 * the top and bottom edges of the group.
 */

/** The popup itself. Put [ZenMenuGroup]s in it; separate them with [ZenMenuGroupGap]. */
@Composable
internal fun ZenMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the popup opens; the row's own corner by default. */
    positionProvider: DropdownMenuPopupPositionProvider? = null,
    /** Off, the keyboard stays up behind the menu. */
    takesFocus: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // A menu is placed once, at the anchor it was opened from. A turn or a
    // resized window moves that anchor, so an open menu closes instead of
    // hanging where it used to be.
    val windowSize = LocalWindowInfo.current.containerSize
    var openedWindowSize by remember { mutableStateOf(windowSize) }
    LaunchedEffect(windowSize) {
        // A window that has not been measured yet says nothing about a turn.
        if (windowSize.width <= 0 || windowSize.height <= 0) return@LaunchedEffect
        if (openedWindowSize == windowSize) return@LaunchedEffect
        openedWindowSize = windowSize
        if (expanded) onDismissRequest()
    }
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = PopupProperties(focusable = takesFocus),
        popupPositionProvider = positionProvider
            ?: MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below),
    ) {
        // Unlike DropdownMenu, the popup does not scroll by itself: a long
        // list (a space with many folders) must still reach its last row.
        // The scroll clips to its bounds, so it leaves the groups' shadows
        // room above and below instead of cutting them off square.
        // A popup opened from inside a flat card menu (the browser's site
        // permission chooser) is its own floating menu again, not a card on
        // the panel, so the card style stops at the popup's edge.
        CompositionLocalProvider(LocalMenuCardStyle provides null) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = MenuShadowRoom),
                content = content,
            )
        }
    }
}

/** Room the scrolling menu leaves for its groups' shadows. */
private val MenuShadowRoom = 6.dp

/**
 * The menu's placement at its row: its top at the anchor's bottom end and its
 * end edge at the anchor's, slid up just far enough to stay inside the window
 * when there is not room below.
 *
 * The default provider centres a menu that fits on neither side of its anchor,
 * so a long list (the page zoom steps) opened far from the top of the screen
 * landed hundreds of points above the row it belongs to. A list that cannot
 * fit anywhere keeps its row as its near edge instead, the way Android's own
 * dropdowns do.
 */
@Composable
internal fun rememberAnchoredMenuPositionProvider(): DropdownMenuPopupPositionProvider {
    val density = LocalDensity.current
    return remember(density) { AnchoredMenuPositionProvider(density) }
}

private class AnchoredMenuPositionProvider(
    private val density: Density,
) : DropdownMenuPopupPositionProvider {
    /** The menu grows out of its top end, where the row's value sits. */
    override val transformOrigin: TransformOrigin = TransformOrigin(1f, 0f)

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val margin = with(density) { MenuEdgeMargin.roundToPx() }
        val furthestEnd = (windowSize.width - margin - popupContentSize.width)
            .coerceAtLeast(margin)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(margin, furthestEnd)
        // Below the row when it fits, above it when that fits, and only
        // then as close to it as the window allows.
        val lowestTop = windowSize.height - margin - popupContentSize.height
        val aboveTop = anchorBounds.top - popupContentSize.height
        val y = when {
            anchorBounds.bottom <= lowestTop -> anchorBounds.bottom
            aboveTop >= margin -> aboveTop
            else -> lowestTop
        }
        return IntOffset(x, y.coerceAtLeast(margin))
    }
}

/** The finger on a surface whose long press opens a menu, and where it opened one. */
internal class MenuTouch {
    var coordinates: LayoutCoordinates? = null

    /** Where the finger now on the surface came down, in the window. */
    var finger: Offset? = null

    /** Where the last menu was opened; null when no finger did it (TalkBack). */
    var opened: Offset? = null
        private set

    fun open() {
        opened = finger
    }
}

/** Follows every touch in [touch] without taking it from anyone. */
internal fun Modifier.notesMenuTouch(touch: MenuTouch): Modifier = this
    .onPlaced { touch.coordinates = it }
    .pointerInput(touch) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touch.finger = touch.coordinates?.takeIf { it.isAttached }?.localToWindow(down.position)
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                touch.finger = null
            }
        }
    }

/**
 * The placement of a long press's menu: at the finger, as Android's own context
 * menus open. Opened without a touch on the anchor (TalkBack), it sits in the
 * anchor's middle.
 */
@Composable
internal fun rememberTouchMenuPositionProvider(
    touch: MenuTouch,
    expanded: Boolean,
): DropdownMenuPopupPositionProvider {
    val density = LocalDensity.current
    // One per opening, kept while the menu fades out, so it never moves.
    val opening = remember(touch, density) { MenuOpening() }
    val provider = opening.provider.takeUnless { expanded && !opening.expanded }
        ?: TouchMenuPositionProvider(touch.opened?.round(), with(density) { MenuEdgeMargin.roundToPx() })
    opening.provider = provider
    opening.expanded = expanded
    return provider
}

private class MenuOpening {
    var expanded = false
    var provider: TouchMenuPositionProvider? = null
}

internal class TouchMenuPositionProvider(
    private val touch: IntOffset?,
    private val margin: Int,
) : DropdownMenuPopupPositionProvider {
    /** The menu grows out of the finger. */
    override var transformOrigin: TransformOrigin by mutableStateOf(TransformOrigin(0f, 0f))
        private set

    /** Settled once: the anchor may shrink under the open menu. */
    private var origin: IntOffset? = null

    // A taller submenu must not flip to the other side of the finger.
    // Always clamp from the first placement so Back restores it exactly.
    private var firstPosition: IntOffset? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val point = origin
            ?: (touch?.takeIf { anchorBounds.contains(it) } ?: anchorBounds.center).also { origin = it }
        val start = firstPosition ?: IntOffset(
            menuStart(point.x, popupContentSize.width, windowSize.width, margin),
            menuStart(point.y, popupContentSize.height, windowSize.height, margin),
        ).also {
            if (popupContentSize.width > 0 && popupContentSize.height > 0) firstPosition = it
        }
        val x = fitMenuStart(start.x, popupContentSize.width, windowSize.width, margin)
        val y = fitMenuStart(start.y, popupContentSize.height, windowSize.height, margin)
        transformOrigin = TransformOrigin(
            ((point.x - x) / popupContentSize.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
            ((point.y - y) / popupContentSize.height.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
        )
        return IntOffset(x, y)
    }
}

/**
 * Where a menu of [size] starts along one axis of a [window] when opened at
 * [touch]: after the finger when it fits there, else before it, else around it
 * and pushed inside the window. One too long for the margins gives them up
 * evenly, so its last row stays on screen.
 */
internal fun menuStart(touch: Int, size: Int, window: Int, margin: Int): Int = when {
    touch >= margin && touch + size <= window - margin -> touch
    touch <= window - margin && touch - size >= margin -> touch - size
    else -> fitMenuStart(touch - size / 2, size, window, margin)
}

private fun fitMenuStart(start: Int, size: Int, window: Int, margin: Int): Int =
    if (size > window - 2 * margin) ((window - size) / 2).coerceAtLeast(0)
    else start.coerceIn(margin, window - margin - size)

/** Air between an anchored menu and the window's edges. */
private val MenuEdgeMargin = 16.dp

/**
 * A menu group drawn as a flat card instead of the floating Expressive group:
 * the Settings card's corner and fill, no rim. Provided by a surface that is
 * already glass (the browser's page-menu panel), where a second floating card
 * and its hairline would stack one chrome on another.
 */
@Immutable
internal class MenuCardStyle(
    /** The card's corner radius, shared with the rows it presses. */
    val corner: Dp,
    /** The flat card fill. Cards draw no rim. */
    val containerColor: Color,
)

internal val LocalMenuCardStyle = compositionLocalOf<MenuCardStyle?> { null }

/**
 * One row's pressed shape inside a [MenuCardStyle] card: the card's own corner
 * at the ends of the group and square where rows meet, so a press never shows
 * a corner inside the card.
 */
private fun cardItemShape(index: Int, count: Int, corner: Dp): Shape = RoundedCornerShape(
    topStart = if (index == 0) corner else 0.dp,
    topEnd = if (index == 0) corner else 0.dp,
    bottomStart = if (index == count - 1) corner else 0.dp,
    bottomEnd = if (index == count - 1) corner else 0.dp,
)

/**
 * One rounded group inside [ZenMenu]. [index] of [count] decides whether the
 * group rounds off at both ends or joins the next group, the same way the
 * items inside it do.
 */
@Composable
internal fun ZenMenuGroup(
    index: Int,
    count: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    val card = LocalMenuCardStyle.current
    DropdownMenuGroup(
        shapes = if (card == null) {
            MenuDefaults.groupShape(index, count)
        } else {
            // Standalone cards: both ends wear the card's corner.
            val shape = RoundedCornerShape(card.corner)
            MenuDefaults.groupShapes(shape, shape)
        },
        // A card is flat on the glass: no tonal step, no shadow. A shadow under
        // the panel's cards would read as the outline the card just lost.
        tonalElevation = if (card != null) 0.dp else MenuDefaults.TonalElevation,
        shadowElevation = if (card != null) 0.dp else MenuDefaults.ShadowElevation,
        // The app's own surface container (never the baseline M3 purple-grey)
        // plus the hairline rim every popup card draws — or, on a glass panel,
        // the flat Settings card fill and no rim at all.
        containerColor = card?.containerColor ?: MaterialTheme.colorScheme.surfaceContainerLow,
        // A card's rows go edge to edge, the way a Settings card's rows do.
        contentPadding = if (card != null) {
            PaddingValues(0.dp)
        } else {
            MenuDefaults.DropdownMenuGroupContentPadding
        },
        content = content,
    )
}

/** Gap between two [ZenMenuGroup]s: the Expressive segment gap. */
@Composable
internal fun ZenMenuGroupGap() {
    Spacer(Modifier.height(MenuDefaults.GroupSpacing))
}

/** Quick actions side by side, icon over label, as the only content of a [ZenMenuGroup]. */
@Composable
internal fun ZenMenuTiles(tiles: List<ZenTile>) {
    Row {
        tiles.forEach { tile ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = tile.enabled, role = Role.Button, onClick = tile.onClick)
                    .graphicsLayer { alpha = if (tile.enabled) 1f else 0.38f }
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(imageVector = tile.icon, contentDescription = null)
                Text(text = tile.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** An action row: icon, label, optional second line and trailing content. */
@Composable
internal fun ZenMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors = MenuDefaults.itemColors(),
) {
    val card = LocalMenuCardStyle.current
    DropdownMenuItem(
        onClick = onClick,
        text = text,
        shape = if (card != null) {
            cardItemShape(index = index, count = count, corner = card.corner)
        } else {
            MenuDefaults.itemShape(index = index, count = count).shape
        },
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingContent = trailingContent,
        supportingText = supportingText,
        enabled = enabled,
        colors = colors,
    )
}

/**
 * A row in a single-choice list. The selected row is tinted with the app's
 * primary color and shows a checkmark; when [selectedLeadingIcon] is given (and
 * there is no [leadingIcon]) the checkmark slides into the leading slot, which
 * is how the Expressive selectable item marks a choice.
 */
@Composable
internal fun ZenSelectableMenuItem(
    selected: Boolean,
    onClick: () -> Unit,
    text: @Composable () -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    selectedLeadingIcon: @Composable (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: SelectableMenuItemColors = zenSelectableMenuItemColors(),
) {
    val card = LocalMenuCardStyle.current
    SelectableDropdownMenuItem(
        selected = selected,
        onClick = onClick,
        text = text,
        shapes = if (card != null) {
            val row = cardItemShape(index = index, count = count, corner = card.corner)
            MenuItemShapes(row, row)
        } else {
            MenuDefaults.itemShape(index = index, count = count)
        },
        modifier = modifier,
        leadingIcon = leadingIcon,
        selectedLeadingIcon = selectedLeadingIcon,
        trailingContent = trailingContent,
        enabled = enabled,
        colors = colors,
    )
}

/** The checkmark a selected row in a [ZenSelectableMenuItem] list shows. */
@Composable
internal fun ZenMenuCheck() {
    Icon(
        imageVector = Icons.Outlined.Check,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
    )
}

/**
 * Colors for [ZenMenuItem]. Pass [textColor] and [iconColor] for a destructive
 * or accented row; the defaults are the app's ink and quiet ink.
 */
@Composable
internal fun zenMenuItemColors(
    textColor: Color = Color.Unspecified,
    iconColor: Color = Color.Unspecified,
): MenuItemColors =
    MenuDefaults.itemColors(
        textColor = textColor,
        leadingIconColor = iconColor,
        trailingIconColor = iconColor,
    )

/**
 * Selectable row colors in the app's palette. The library default tints a
 * selected row with `tertiaryContainer`, which the app's color scheme never
 * sets, so it would land on the baseline purple; this keeps the app's primary.
 */
@Composable
internal fun zenSelectableMenuItemColors(): SelectableMenuItemColors =
    // The scheme now defines every role, so the Expressive default is the brand's.
    MenuDefaults.selectableItemColors()
