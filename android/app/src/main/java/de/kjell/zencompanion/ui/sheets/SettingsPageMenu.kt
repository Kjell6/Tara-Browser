package de.kjell.zencompanion.ui.sheets

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import de.kjell.zencompanion.ui.theme.ZenSheetTopBar
import de.kjell.zencompanion.ui.theme.LocalZenColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BrowserControlsMode
import de.kjell.zencompanion.data.PageMenuEditorGeometry
import de.kjell.zencompanion.data.PageMenuEditorGeometry.Target
import de.kjell.zencompanion.data.PageMenuEntry
import de.kjell.zencompanion.data.PageMenuExtension
import de.kjell.zencompanion.data.PageMenuItem
import de.kjell.zencompanion.data.PageMenuLayout
import de.kjell.zencompanion.data.PageMenuLayout.Refusal
import de.kjell.zencompanion.data.PageMenuLayout.Zone
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.screens.DestinationTileHeight
import de.kjell.zencompanion.ui.screens.MenuRowHeight
import de.kjell.zencompanion.ui.screens.PageMenuNames
import de.kjell.zencompanion.ui.screens.WideTileLabel
import de.kjell.zencompanion.ui.theme.ZenListCardShape
import de.kjell.zencompanion.ui.theme.ZenListSegmentGap
import de.kjell.zencompanion.ui.theme.ZenTileMinHeight
import de.kjell.zencompanion.ui.theme.zenListSegmentColor
import de.kjell.zencompanion.ui.theme.zenSegmentShape
import de.kjell.zencompanion.ui.theme.zenTileShape
import kotlin.math.roundToInt

/** How long a finger rests on an entry before it picks it up. */
private const val EntryHoldMs = 300L

/** The handle's own, shorter hold: it is where the thumb lands to scroll. */
private const val HandleHoldMs = 150L

/** The plus or minus, a full touch target. */
private val BadgeSide = 40.dp

/** How far the extensions stand in from the row that lists them. */
private val ListInset = 8.dp

private val EditorInset = 8.dp
private val PreviewInset = 12.dp

/**
 * An entry in the hand, and where the finger is on the page. [grip] is how far
 * along the entry it was taken, 0 to 1: the card keeps that spot under the finger.
 */
private data class Drag(val item: PageMenuEntry, val grip: Float, val point: Offset)

@Composable
internal fun SettingsCustomizeControlsBody(
    onBack: () -> Unit,
    onDone: () -> Unit,
    controlsMode: BrowserControlsMode,
    onSetControlsMode: (BrowserControlsMode) -> Unit,
    layout: PageMenuLayout,
    names: PageMenuNames,
    scrollState: ScrollState,
    onSetLayout: (PageMenuLayout) -> Unit,
) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    val reduced = rememberReducedMotion()
    val growth by animateFloatAsState(
        targetValue = if (isEditing) 1f else 0f,
        animationSpec = when {
            reduced -> snap()
            isEditing -> tween(460, easing = CubicBezierEasing(0.2f, 0.85f, 0.2f, 1f))
            else -> tween(300, easing = CubicBezierEasing(0.25f, 0.9f, 0.3f, 1f))
        },
        label = "pageMenuEditor",
    )
    val close = { isEditing = false }
    BackHandler(enabled = isEditing, onBack = close)
    val colors = LocalZenColors.current
    var picture by remember { mutableStateOf(Offset.Zero) }
    Column(Modifier.settingsSheetPage()) {
        ZenSheetTopBar(
            title = stringResource(if (isEditing) R.string.page_menu_edit_spoken else R.string.settings_customize_controls),
            onBack = if (isEditing) null else onBack,
            onClose = if (isEditing) null else onDone,
        ) {
            if (isEditing) {
                Button(onClick = close, modifier = Modifier.padding(end = 12.dp)) {
                    Text(stringResource(R.string.page_menu_save))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val covered = isEditing || growth > 0f
            Column(
                Modifier.fillMaxWidth()
                    .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier)
                    .verticalScroll(scrollState, enabled = !covered)
                    .padding(horizontal = 16.dp + EditorInset).padding(top = EditorInset, bottom = SheetContentBottomSpacing),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SettingsSectionLabel(stringResource(R.string.settings_toolbar))
                SettingsToolbarPicker(selected = controlsMode, onSelect = onSetControlsMode)
                Box(Modifier.padding(top = 20.dp)) {
                    SettingsSectionLabel(stringResource(R.string.page_menu_title))
                }
                // Only the sheet belongs in this picture. The toolbar has its own preview above.
                Box(
                    Modifier.fillMaxWidth().clip(ZenListCardShape).background(colors.cell)
                        // The labeled Edit button below provides the same accessibility action.
                        .clearAndSetSemantics { hideFromAccessibility() }
                        .clickable(enabled = !covered) { isEditing = true },
                ) {
                    MockPageLines()
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.12f)))
                    Column(
                        Modifier.padding(top = 58.dp).fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            )
                            .padding(horizontal = PreviewInset).padding(bottom = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(vertical = 10.dp).size(32.dp, 4.dp)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
                        Box(Modifier.onGloballyPositioned { picture = it.positionInRoot() }) {
                            PageMenuEditorSection(layout, names, false, false, scrollState, onSetLayout)
                        }
                    }
                }
                val spoken = stringResource(R.string.page_menu_edit_spoken)
                Button(
                    onClick = { isEditing = true },
                    enabled = !covered,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = spoken },
                ) { Text(stringResource(R.string.page_menu_edit)) }
            }
            if (covered) {
                val editorScroll = rememberScrollState()
                var origin by remember { mutableStateOf(Offset.Zero) }
                Box(Modifier.matchParentSize().graphicsLayer { alpha = (growth / 0.6f).coerceAtMost(1f) }
                    .background(colors.grouped))
                // Measure outside the transformed layer so scrolling also updates the return path.
                Box(Modifier.fillMaxSize().verticalScroll(editorScroll, enabled = isEditing)
                    .padding(horizontal = 16.dp + EditorInset).padding(top = EditorInset, bottom = SheetContentBottomSpacing)
                    .onGloballyPositioned { origin = it.positionInRoot() }) {
                    Box(Modifier.graphicsLayer {
                        val left = 1f - growth
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = (picture.x - origin.x) * left
                        translationY = (picture.y - origin.y) * left
                        scaleX = 1f - 2 * (PreviewInset - EditorInset).toPx() / size.width.coerceAtLeast(1f) * left
                        scaleY = scaleX
                        alpha = (growth / 0.35f).coerceAtMost(1f)
                    }) {
                        PageMenuEditorSection(layout, names, true, isEditing, editorScroll, onSetLayout)
                    }
                }
            }
        }
    }
}

/**
 * The preview and editor share entry placement. Only the editor accepts drags.
 * Plus and minus move an entry between the
 * menu's first page and Site Settings, or out of sight. What an entry may do
 * and where a finger points is [PageMenuLayout]'s and
 * [PageMenuEditorGeometry]'s; this only draws it.
 */
@Composable
private fun PageMenuEditorSection(
    layout: PageMenuLayout,
    names: PageMenuNames,
    showsEditor: Boolean,
    editable: Boolean,
    scrollState: ScrollState,
    onSetLayout: (PageMenuLayout) -> Unit,
) {
    val installed = names.extensions?.map { it.id }
    // A removed extension gives its place up.
    LaunchedEffect(installed, layout) {
        val kept = layout.keepingExtensions(installed ?: return@LaunchedEffect)
        if (kept != layout) onSetLayout(kept)
    }
    // Whether the list of extensions under Not Shown is open.
    var listsExtensions by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val width = constraints.maxWidth.toFloat()
            val metrics = with(density) {
                // The heights grow with the text, like the menu's own.
                val scale = fontScale.coerceAtLeast(1f)
                PageMenuEditorGeometry.Metrics(
                    rowHeight = MenuRowHeight.toPx() * scale,
                    wideTileHeight = DestinationTileHeight.toPx() * scale,
                    tileHeight = ZenTileMinHeight.toPx() * scale,
                    captionHeight = 30.dp.toPx() * scale,
                    gap = 10.dp.toPx(),
                    tileGap = ZenListSegmentGap.toPx(),
                    sectionGap = 24.dp.toPx(),
                    edge = 6.dp.toPx(),
                )
            }
            val geometry = remember(layout, width, metrics, installed, listsExtensions, showsEditor) {
                PageMenuEditorGeometry(layout, width, metrics, installed.orEmpty(), listsExtensions, showsEditor)
            }
            PageMenuEditor(
                geometry, names, showsEditor, editable, scrollState, onSetLayout,
                listsExtensions = listsExtensions,
                onListExtensions = { listsExtensions = !listsExtensions },
            )
        }
        if (showsEditor) {
            FilledTonalButton(
                onClick = { onSetLayout(PageMenuLayout.STANDARD) },
                enabled = editable && layout != PageMenuLayout.STANDARD,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.page_menu_reset))
            }
        }
    }
}

@Composable
private fun PageMenuEditor(
    geometry: PageMenuEditorGeometry,
    names: PageMenuNames,
    showsEditor: Boolean,
    editable: Boolean,
    scrollState: ScrollState,
    onSetLayout: (PageMenuLayout) -> Unit,
    listsExtensions: Boolean,
    onListExtensions: () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var drag by remember { mutableStateOf<Drag?>(null) }
    // Why the entry in the hand cannot go where the finger is.
    var refusal by remember { mutableStateOf<Refusal?>(null) }
    val now by rememberUpdatedState(geometry)
    val setLayout by rememberUpdatedState(onSetLayout)
    val editing by rememberUpdatedState(editable)

    fun dragTo(point: Offset) {
        if (!editing) return
        val held = drag ?: return
        val item = held.item
        drag = held.copy(point = point)
        val target = now.target(item, point)
        refusal = (target as? Target.Refused)?.refusal
        if (target !is Target.To) return
        val moved = now.layout.moved(item, target.place)
        if (moved == now.layout) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        setLayout(moved)
    }

    /** What a touch there picks up, and after how long a hold. */
    fun lift(point: Offset): Pair<PageMenuEntry, Long>? = with(density) {
        if (!editing) return null
        val (item, frame) = now.items.entries.firstOrNull { it.value.contains(point) } ?: return null
        if (now.layout.placeOf(item).zone.isTiles) {
            // The minus sits on the corner.
            val onBadge = point.x < frame.left + 26.dp.toPx() && point.y < frame.top + 24.dp.toPx()
            return if (onBadge && now.layout.canRemove(item)) null else item to EntryHoldMs
        }
        val inset = if (item in now.restingExtensions) ListInset else 0.dp
        if (point.x < frame.left + (48.dp + inset).toPx()) return null
        item to if (point.x > frame.right - 56.dp.toPx()) HandleHoldMs else EntryHoldMs
    }

    // Near the visible top or bottom edge the page scrolls along.
    LaunchedEffect(drag?.item) {
        if (drag == null) return@LaunchedEffect
        val inset = with(density) { EditorInset.toPx() }
        val zone = with(density) { 72.dp.toPx() }
        val speed = with(density) { 620.dp.toPx() }
        var last = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val seconds = (frame - last) / 1_000_000_000f
            last = frame
            val point = drag?.point ?: break
            val y = point.y + inset - scrollState.value
            val depth = when {
                y < zone -> ((y - zone) / zone).coerceAtLeast(-1f)
                y > scrollState.viewportSize - zone -> ((y - scrollState.viewportSize + zone) / zone).coerceAtMost(1f)
                else -> 0f
            }
            if (depth == 0f) continue
            val moved = scrollState.scrollBy(depth * speed * seconds)
            // The finger stays on the screen while the page runs under it.
            if (moved != 0f) dragTo(point + Offset(0f, moved))
        }
    }

    // Closing starts before the exit animation ends: stop dragging at once,
    // while the editor geometry stays on screen until it has shrunk away.
    LaunchedEffect(editable) {
        if (!editable) {
            drag = null
            refusal = null
        }
    }

    val sheetColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        Modifier
            .fillMaxWidth()
            .height(with(density) { geometry.height.toDp() })
            .drawBehind {
                if (showsEditor) {
                    // Surround only the main menu. Keep the captions and drop targets in place.
                    val bottom = geometry.cards.last { it.zone == Zone.BOTTOM }.frame.bottom
                    val inset = EditorInset.toPx()
                    drawRoundRect(
                        color = sheetColor,
                        topLeft = Offset(-inset, -inset),
                        size = Size(size.width + 2 * inset, bottom + 2 * inset),
                        cornerRadius = CornerRadius(28.dp.toPx()),
                    )
                }
            }
            // On the whole menu rather than on each entry: the finger keeps
            // its hold while the entries under it change places.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val (item, hold) = lift(down.position) ?: return@awaitEachGesture
                    // Let go, or on the way to a scroll: not a hold.
                    val ended = withTimeoutOrNull(hold) {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val slop = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (change.isConsumed || slop || change.changedToUpIgnoreConsumed()) break
                        }
                    }
                    if (ended != null) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val grip = now.items[item]?.let { (down.position.x - it.left) / it.width } ?: 0.5f
                    drag = Drag(item, grip.coerceIn(0.06f, 0.94f), down.position)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                break
                            }
                            if (change.positionChange() != Offset.Zero) dragTo(change.position)
                            change.consume()
                        }
                    } finally {
                        drag = null
                        refusal = null
                    }
                }
            },
    ) {
        geometry.cards.filter { it.isEmpty && !it.zone.isTiles }.forEach { card ->
            Surface(shape = ZenListCardShape, color = zenListSegmentColor(), modifier = Modifier.placed(card.frame)) {
                Box(contentAlignment = Alignment.CenterStart) {
                    Text(
                        text = stringResource(
                            when (card.zone) {
                                Zone.HIDDEN -> R.string.page_menu_hidden_empty
                                Zone.SITE -> R.string.page_menu_site_empty
                                else -> R.string.page_menu_main_empty
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
        geometry.captions.forEachIndexed { index, top ->
            Caption(index, Modifier.absoluteOffset { IntOffset(0, top.roundToInt()) })
        }
        // One flat list: an entry stays the same composable while it moves
        // from a card to the tiles, so it glides there.
        val entries = PageMenuItem.entries + names.extensions.orEmpty().map { PageMenuExtension(it.id) }
        entries.forEach { item ->
            val frame = geometry.items[item] ?: return@forEach
            key(item) {
                Entry(
                    item = item,
                    names = names,
                    geometry = geometry,
                    showsEditor = showsEditor,
                    editable = editable,
                    onSetLayout = {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSetLayout(it)
                    },
                    modifier = Modifier
                        .gliding(frame)
                        // The place it would take stays visible under the finger.
                        .alpha(if (drag?.item == item) 0.3f else 1f),
                )
            }
        }
        geometry.extensionsRow?.let { frame ->
            ExtensionsRow(geometry, names, listsExtensions, editable, onListExtensions, Modifier.gliding(frame))
        }
        drag?.let { Hand(it, names, refusal, geometry) }
    }
}

@Composable
private fun Caption(index: Int, modifier: Modifier) {
    Text(
        text = stringResource(if (index == 0) R.string.page_menu_in_site_settings else R.string.page_menu_hidden),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = modifier
            .padding(horizontal = 16.dp)
            .semantics {
                heading()
                traversalIndex = (index + 1) * 1000f
            },
    )
}

@Composable
private fun Entry(
    item: PageMenuEntry,
    names: PageMenuNames,
    geometry: PageMenuEditorGeometry,
    showsEditor: Boolean,
    editable: Boolean,
    onSetLayout: (PageMenuLayout) -> Unit,
    modifier: Modifier,
) {
    val layout = geometry.layout
    val place = layout.placeOf(item)
    val title = names.name(item)
    val resting = item in geometry.restingExtensions
    val zoneName = stringResource(
        when (place.zone) {
            Zone.TOP -> R.string.page_menu_top_tiles
            Zone.MAIN -> R.string.page_menu_main
            Zone.BOTTOM -> R.string.page_menu_bottom_tiles
            Zone.SITE -> R.string.browser_site_settings
            Zone.HIDDEN -> R.string.page_menu_hidden
        },
    )
    // It has a place, but shows in the menu only while it is on.
    val note = stringResource(R.string.extension_state_off)
        .takeIf { item is PageMenuExtension && names.extension(item)?.isOn == false }
    val adds = place.zone == Zone.SITE || place.zone == Zone.HIDDEN
    val actions = listOfNotNull(
        R.string.page_menu_move_up to { layout.stepped(item, -1) },
        R.string.page_menu_move_down to { layout.stepped(item, 1) },
        (R.string.page_menu_add to { layout.added(item) }).takeIf { adds },
        (R.string.page_menu_remove to { layout.removed(item) }).takeIf { layout.canRemove(item) },
    ).map { (name, change) ->
        CustomAccessibilityAction(stringResource(name)) {
            onSetLayout(change())
            true
        }
    }
    val order = listOf(Zone.TOP, Zone.MAIN, Zone.BOTTOM, Zone.SITE, Zone.HIDDEN)
        .flatMap(layout::items).indexOf(item) + 1 + when (place.zone) {
            Zone.SITE -> 1000
            Zone.HIDDEN -> 2000
            else -> 0
        }
    Box(
        modifier.clearAndSetSemantics {
            contentDescription = title
            stateDescription = listOfNotNull(zoneName, note).joinToString(", ")
            // The list of extensions follows the row that opens it.
            traversalIndex = if (resting) 2900f + geometry.restingExtensions.indexOf(item) else order.toFloat()
            if (editable) customActions = actions
        },
    ) {
        val badge: @Composable (Modifier) -> Unit = { badgeModifier ->
            AnimatedVisibility(
                visible = showsEditor && (adds || layout.canRemove(item)),
                enter = fadeIn() + scaleIn(initialScale = 0.4f),
                exit = fadeOut() + scaleOut(targetScale = 0.4f),
                modifier = badgeModifier,
            ) {
                IconButton(
                    onClick = { onSetLayout(if (adds) layout.added(item) else layout.removed(item)) },
                    enabled = editable,
                    modifier = Modifier.size(BadgeSide),
                ) {
                    // The sign is cut out of the disc: this is its colour.
                    val sign = if (adds) Color.White else MaterialTheme.colorScheme.onError
                    Box(Modifier.size(12.dp).background(sign, CircleShape))
                    Icon(
                        imageVector = if (adds) Icons.Filled.AddCircle else Icons.Filled.RemoveCircle,
                        contentDescription = null,
                        tint = if (adds) AddGreen else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        val tiles = layout.items(place.zone).size
        val hidden = layout.items(Zone.HIDDEN).size
        when {
            place.zone.isTiles && PageMenuLayout.tilesAreWide(tiles) -> {
                Surface(shape = ZenListCardShape, color = zenListSegmentColor(), modifier = Modifier.fillMaxSize()) {
                    WideTileLabel(title, shrinks = item is PageMenuItem) { names.Icon(item, MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                badge(Modifier.absoluteOffset(x = (-10).dp, y = (-12).dp))
            }
            place.zone.isTiles -> {
                val rows = PageMenuLayout.tileRows(tiles)
                val row = if (rows.size > 1 && place.index >= rows[0]) 1 else 0
                val index = if (row == 1) place.index - rows[0] else place.index
                Surface(
                    shape = zenTileShape(index, rows[row], row, rows.size),
                    color = zenListSegmentColor(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    SmallTileLabel(item, names)
                }
                badge(Modifier.absoluteOffset(x = (-10).dp, y = (-12).dp))
            }
            else -> EntryRow(
                title = title,
                index = if (resting) hidden + 1 + geometry.restingExtensions.indexOf(item) else place.index,
                count = if (place.zone == Zone.HIDDEN) geometry.hiddenRows else layout.groups(place.zone)[place.group].size,
                inset = if (resting) ListInset else 0.dp,
                note = note,
                showsEditor = showsEditor,
                icon = { names.Icon(item, MaterialTheme.colorScheme.onSurfaceVariant) },
                badge = badge,
            )
        }
    }
}

/**
 * Opens the list of extensions that have no place in the menu: its arrow stands
 * where the other rows have their plus.
 */
@Composable
private fun ExtensionsRow(
    geometry: PageMenuEditorGeometry,
    names: PageMenuNames,
    isOpen: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val index = geometry.layout.items(Zone.HIDDEN).size
    val turn by animateFloatAsState(
        if (isOpen) 90f else 0f, if (rememberReducedMotion()) snap() else spring(stiffness = 700f), label = "listArrow",
    )
    val state = stringResource(if (isOpen) R.string.page_menu_list_open else R.string.page_menu_list_closed)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(top = if (index > 0) ZenListSegmentGap else 0.dp)
            .clip(zenSegmentShape(index, geometry.hiddenRows))
            .background(zenListSegmentColor())
            .clickable(enabled = enabled, role = Role.Button, onClick = onToggle)
            .semantics {
                stateDescription = state
                traversalIndex = 2800f
            }
            .padding(start = 4.dp, end = 20.dp),
    ) {
        Box(Modifier.size(BadgeSide), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.rotate(turn),
            )
        }
        names.Icon(PageMenuItem.EXTENSIONS, MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = stringResource(R.string.page_menu_your_extensions),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        Text(
            text = geometry.restingExtensions.size.toString(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** An entry in a card: one segment of it, as in the menu. */
@Composable
private fun EntryRow(
    title: String,
    index: Int,
    count: Int,
    inset: Dp,
    note: String?,
    showsEditor: Boolean,
    icon: @Composable () -> Unit,
    badge: @Composable (Modifier) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxSize()
            .padding(top = if (index > 0) ZenListSegmentGap else 0.dp)
            .clip(zenSegmentShape(index, count))
            .background(zenListSegmentColor())
            .padding(start = 4.dp + inset, end = 16.dp),
    ) {
        // While the menu is only looked at, the icon stands where the menu has it.
        val slot by animateDpAsState(
            if (showsEditor) BadgeSide else 12.dp,
            if (rememberReducedMotion()) snap() else spring(stiffness = 700f), label = "badgeSlot",
        )
        Box(Modifier.width(slot).height(BadgeSide)) { badge(Modifier.requiredSize(BadgeSide)) }
        icon()
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
        )
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        AnimatedVisibility(showsEditor, enter = fadeIn(), exit = fadeOut()) {
            Icon(
                imageVector = Icons.Outlined.DragHandle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The entry as it is carried: in the shape of the place it has right now, a row,
 * a wide tile or a small one. Over it, why it cannot be dropped there.
 */
@Composable
private fun Hand(drag: Drag, names: PageMenuNames, refusal: Refusal?, geometry: PageMenuEditorGeometry) {
    val density = LocalDensity.current
    val zone = geometry.layout.placeOf(drag.item).zone
    val size = geometry.items[drag.item]?.size ?: return
    val spec = if (rememberReducedMotion()) snap<Dp>() else spring(stiffness = 700f)
    val width by animateDpAsState(with(density) { size.width.toDp() }, spec, label = "handWidth")
    val height by animateDpAsState(with(density) { size.height.toDp() }, spec, label = "handHeight")
    Box(
        Modifier
            .zIndex(10f)
            .clearAndSetSemantics { }
            // The taken spot stays under the finger at every size on the way.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(width.roundToPx(), height.roundToPx()))
                layout(0, 0) {
                    placeable.place(
                        (drag.point.x - placeable.width * drag.grip).roundToInt(),
                        (drag.point.y - placeable.height / 2f).roundToInt(),
                    )
                }
            },
    ) {
        Surface(
            shape = ZenListCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 3.dp,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                zone.isTiles && PageMenuLayout.tilesAreWide(geometry.layout.items(zone).size) ->
                    WideTileLabel(names.name(drag.item), shrinks = drag.item is PageMenuItem) {
                        names.Icon(drag.item, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                zone.isTiles -> SmallTileLabel(drag.item, names)
                else -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    names.Icon(drag.item, MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = names.name(drag.item),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (refusal != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                // Wider than a small tile, and over it.
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .wrapContentSize(unbounded = true)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, 0) { placeable.place(0, -placeable.height - 8.dp.roundToPx()) }
                    },
            ) {
                Text(
                    text = when (refusal) {
                        Refusal.StaysInMenu -> stringResource(R.string.page_menu_stays)
                        Refusal.NeedsRow -> stringResource(R.string.page_menu_needs_row)
                        is Refusal.Full -> stringResource(R.string.page_menu_full, refusal.limit)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** A small tile's icon over its short name. */
@Composable
private fun SmallTileLabel(item: PageMenuEntry, names: PageMenuNames) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        modifier = Modifier.padding(horizontal = 6.dp),
    ) {
        names.Icon(item)
        Text(
            text = names.shortName(item),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The plus: the same green in Light and Dark, as the sign itself is white. */
private val AddGreen = Color(0xFF2E9E4F)

@Composable
private fun Modifier.placed(frame: Rect): Modifier = with(LocalDensity.current) {
    absoluteOffset(frame.left.toDp(), frame.top.toDp()).size(frame.width.toDp(), frame.height.toDp())
}

/** At its frame, and gliding to a new one. */
@Composable
private fun Modifier.gliding(frame: Rect): Modifier = with(LocalDensity.current) {
    val spec = if (rememberReducedMotion()) snap<Dp>() else spring(stiffness = 700f)
    val left by animateDpAsState(frame.left.toDp(), spec, label = "entryLeft")
    val top by animateDpAsState(frame.top.toDp(), spec, label = "entryTop")
    val width by animateDpAsState(frame.width.toDp(), spec, label = "entryWidth")
    val height by animateDpAsState(frame.height.toDp(), spec, label = "entryHeight")
    absoluteOffset(left, top).size(width, height)
}
