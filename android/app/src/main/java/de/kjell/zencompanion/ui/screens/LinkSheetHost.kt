package de.kjell.zencompanion.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.ForceDarkSchedule
import de.kjell.zencompanion.ui.browser.PeekOrigin
import de.kjell.zencompanion.ui.browser.SpacePeekOverlay
import de.kjell.zencompanion.ui.browser.SpacePeekScrim
import de.kjell.zencompanion.sync.SendTabProvider
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.LinkSheet
import de.kjell.zencompanion.ui.browser.LinkSheetControls
import de.kjell.zencompanion.ui.browser.LinkSheetPull
import de.kjell.zencompanion.ui.browser.LocalLinkSheet
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.util.Haptics
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/** What stays free above the sheet, below the status bar. */
private val SheetTopGap = 10.dp

/** The strip above the page, where the handle lies. */
private val SheetHandleStrip = 18.dp

/** Material's own sheet keeps this much of a wide window free on either side. */
private val WideWindowMargin = 56.dp
private val WideWindow = 640.dp
private val SheetCorner = 28.dp
private const val SheetScrim = 0.4f

/**
 * Material's bottom sheet around the browser on the link sheet's own pages.
 *
 * In the window itself, not in one of its own as `ModalBottomSheet` has: the
 * page's live view can then move into the browser, and the keyboard, a video
 * on the whole display and a link's preview work as they do for a tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkSheetHost(
    sheet: LinkSheet,
    browser: BrowserPages,
    /** The page is a tab of [browser] now, and the one in front. */
    onKept: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (sheet.isShown) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val state = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        LaunchedEffect(sheet.isWanted, sheet.openings) {
            if (sheet.isWanted) {
                state.show()
            } else {
                state.hide()
                if (!state.isVisible) sheet.finish()
            }
        }

        val bounds = remember { arrayOf(Rect.Zero) }
        val dispatcher = remember { NestedScrollDispatcher() }
        val keptNow by rememberUpdatedState(onKept)
        val strip = with(LocalDensity.current) { SheetHandleStrip.toPx() }
        val barTop = remember { floatArrayOf(0f) }
        val controls = remember(sheet, browser, strip) {
            var keeping = false
            LinkSheetControls(
                onKeep = {
                    if (!keeping && sheet.isWanted) {
                        keeping = true
                        scope.launch {
                            val at = bounds[0]
                            val picture = (context as? Activity)?.let { windowPicture(it) }
                            val cover = LinkSheet.Kept(
                                picture = picture,
                                bounds = at,
                                pageTop = at.top + strip,
                                // Without a bar all of it is page.
                                barTop = barTop[0].takeIf { it > at.top + strip && it < at.bottom } ?: at.bottom,
                            )
                            // The picture is up before the page leaves the sheet: its
                            // view shows nothing for a moment on the way.
                            if (sheet.isWanted) {
                                sheet.kept = cover
                                try {
                                    repeat(2) { withFrameNanos { } }
                                } finally {
                                    // The sheet went meanwhile, or the whole window.
                                    if (!isActive || !sheet.isWanted) sheet.kept = null
                                }
                            }
                            keeping = false
                            if (!sheet.isWanted) return@launch
                            Haptics.perform(context, Haptics.Kind.SELECTION)
                            sheet.keep(browser, cover)
                            keptNow()
                            cover.opens = true
                        }
                    }
                },
                onClose = sheet::close,
                onBarTop = { barTop[0] = it },
                // The sheet moves with whatever scrolls inside it, and tells
                // it so through nested scrolling. The page is a view and joins in here.
                pull = object : LinkSheetPull {
                    override fun by(dy: Float) {
                        val by = Offset(0f, dy)
                        if (dy > 0f) {
                            dispatcher.dispatchPostScroll(Offset.Zero, by, NestedScrollSource.UserInput)
                        } else {
                            dispatcher.dispatchPreScroll(by, NestedScrollSource.UserInput)
                        }
                    }

                    override fun end(velocity: Float) {
                        scope.launch {
                            val all = Velocity(0f, velocity)
                            val used = dispatcher.dispatchPreFling(all)
                            if (used != all || velocity == 0f) dispatcher.dispatchPostFling(used, all - used)
                        }
                    }
                },
            )
        }

        BoxWithConstraints(modifier.fillMaxSize()) {
            val height = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val down = runCatching { state.requireOffset() }.getOrDefault(height)
                        drawRect(Color.Black, alpha = SheetScrim * (1f - down / height).coerceIn(0f, 1f))
                    }
                    .clearAndSetSemantics { }
                    .pointerInput(sheet) { detectTapGestures { sheet.close() } },
            )
            val ground = sheetGround(sheet.pages)
            BottomSheet(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = SheetTopGap)
                    .padding(horizontal = if (maxWidth > WideWindow) WideWindowMargin else 0.dp),
                state = state,
                onDismissRequest = { sheet.finish() },
                maxWidth = Dp.Unspecified,
                // Back goes through the page's own history first.
                backHandlerEnabled = false,
                dragHandle = null,
                contentWindowInsets = { WindowInsets(0) },
                shape = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner),
                containerColor = ground,
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { bounds[0] = it.boundsInWindow() }
                        .nestedScroll(remember { object : NestedScrollConnection {} }, dispatcher),
                ) {
                    Box(Modifier.fillMaxWidth().height(SheetHandleStrip), contentAlignment = Alignment.Center) {
                        val ink = if (ground.luminance() < 0.5f) Color.White else Color.Black
                        Box(Modifier.size(36.dp, 4.dp).background(ink.copy(alpha = 0.35f), CircleShape))
                    }
                    CompositionLocalProvider(
                        LocalLinkSheet provides controls,
                        LocalSpacesDrawer provides null,
                    ) {
                        Box(Modifier.weight(1f)) { content() }
                    }
                }
            }
        }
    }
    sheet.kept?.let { kept -> KeptCover(kept, onGone = { if (sheet.kept === kept) sheet.kept = null }) }
}

/** A long-pressed link's preview over the sheet. It opens in the sheet's own page: there are no tabs and no splits. */
@Composable
internal fun LinkSheetPeek(
    pages: BrowserPages,
    signedIn: Boolean,
    forceDark: Boolean,
    forceDarkSchedule: ForceDarkSchedule,
    sendTabProvider: SendTabProvider,
) {
    val peek = pages.peek ?: return
    var shown by remember(peek) { mutableStateOf(false) }
    var closeRequest by remember(peek) { mutableIntStateOf(0) }
    BackHandler { closeRequest += 1 }
    SpacePeekScrim(shown = shown, depth = 0.6f, onTap = { closeRequest += 1 })
    SpacePeekOverlay(
        peek = peek,
        stripWidth = 0.dp,
        forceDark = forceDark,
        forceDarkSchedule = forceDarkSchedule,
        closeRequest = closeRequest,
        openLabelRes = R.string.browser_open_here,
        anchor = pages.peekAnchor,
        lift = pages.peekLift,
        placeholderColor = (pages.peekOrigin as? PeekOrigin.Link)?.session?.viewModel?.state?.value?.siteThemeColor,
        onPeekLink = { url -> pages.peekLink(url, peek) },
        onShown = { shown = true },
        onDismissing = { shown = false },
        onClose = { pages.endPeek() },
        onOpen = { pages.openPeekInPlace() },
        signedIn = signedIn,
        sendTabProvider = sendTabProvider,
    )
}

/** The page's own colour, carried on into the strip above it. */
@Composable
private fun sheetGround(pages: BrowserPages): Color {
    val state = pages.active?.viewModel?.state?.collectAsState()?.value
    val own = state?.siteThemeColor.takeIf { state?.pageError == null }
    return animateColorAsState(own ?: MaterialTheme.colorScheme.surface, tween(200), label = "sheetGround").value
}

/** iOS uses the same curve and times. */
private val MorphEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val MORPH_MS = 480
private const val PAGE_FADE_AT_MS = 300
private const val PAGE_FADE_MS = 180
/** The tab's own bar takes a moment to show the page's address. */
private const val BAR_FADE_AT_MS = 200
private const val BAR_FADE_MS = 220

/**
 * The sheet becomes the tab. The tab is already there, under a picture of the
 * window from just before. In it the sheet opens to the whole screen, the page
 * glides to the very place it has in the tab, and only then the picture goes.
 * At the bottom nothing moves: the sheet's buttons fade into the tab's.
 */
@Composable
private fun KeptCover(kept: LinkSheet.Kept, onGone: () -> Unit) {
    val still = rememberReducedMotion()
    val open = remember(kept) { Animatable(0f) }
    val pageAlpha = remember(kept) { Animatable(1f) }
    val barAlpha = remember(kept) { Animatable(1f) }
    val picture = remember(kept) { kept.picture?.asImageBitmap() }
    val ground = remember(kept) {
        kept.picture?.let { picture ->
            // Beside the handle, in the strip above the page.
            val x = (kept.bounds.left + kept.bounds.width / 4).toInt().coerceIn(0, picture.width - 1)
            val y = ((kept.bounds.top + kept.pageTop) / 2).toInt().coerceIn(0, picture.height - 1)
            Color(picture.getPixel(x, y))
        } ?: Color.Transparent
    }
    val scales = remember(kept) { kept.picture?.let { it.width > kept.bounds.width + 1f } == true }
    LaunchedEffect(kept, kept.opens) {
        if (!kept.opens) return@LaunchedEffect
        if (picture != null && still) {
            pageAlpha.animateTo(0f, tween(200))
        } else if (picture != null) {
            // The page's view needs a moment in its new place.
            repeat(2) { withFrameNanos { } }
            coroutineScope {
                launch { open.animateTo(1f, tween(MORPH_MS, easing = MorphEasing)) }
                launch { barAlpha.animateTo(0f, tween(BAR_FADE_MS, delayMillis = BAR_FADE_AT_MS)) }
                // On a wide window the page takes on new lines: it goes sooner.
                launch { pageAlpha.animateTo(0f, tween(PAGE_FADE_MS, delayMillis = if (scales) 90 else PAGE_FADE_AT_MS)) }
            }
        }
        onGone()
    }
    if (picture == null) return
    val statusBar = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    val shape = remember { Path() }
    val rounded = remember { Path() }
    // It takes the touches: "New tab" lies where "Keep tab" was, and a second
    // tap would land there.
    val touches = Modifier.pointerInput(kept) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    }
    Canvas(Modifier.fillMaxSize().then(touches).clearAndSetSemantics { }) {
        if (still) {
            drawImage(picture, alpha = pageAlpha.value)
            return@Canvas
        }
        val p = open.value
        val from = kept.bounds
        val corner = SheetCorner.toPx()
        // It ends just off the screen, so its corners leave with it.
        val sheet = lerp(from, Rect(-corner, -corner, size.width + corner, size.height + corner), p)
        shape.rewind()
        shape.addRoundRect(
            RoundRect(sheet, topLeft = CornerRadius(corner), topRight = CornerRadius(corner)),
        )
        val scale = lerp(1f, size.width / from.width, p)
        val left = lerp(from.left, 0f, p)
        val pageTop = lerp(kept.pageTop, statusBar, p)
        val barTop = lerp(kept.barTop, size.height - (from.bottom - kept.barTop) * size.width / from.width, p)
        clipPath(shape) {
            drawRect(
                ground,
                topLeft = sheet.topLeft,
                size = Size(sheet.width, (pageTop + corner - sheet.top).coerceAtLeast(0f)),
                alpha = pageAlpha.value,
            )
            // The sheet's corners reach down into the page: what shows behind them stays out.
            rounded.rewind()
            rounded.addRoundRect(
                RoundRect(
                    Rect(left, pageTop - (kept.pageTop - from.top) * scale, left + from.width * scale, size.height + corner),
                    CornerRadius((corner + 2.dp.toPx()) * scale),
                ),
            )
            clipPath(rounded) {
                part(picture, Rect(from.left, kept.pageTop, from.right, kept.barTop), Offset(left, pageTop), scale, pageAlpha.value)
            }
            val handle = 30.dp.toPx()
            part(
                picture,
                Rect(from.center.x - handle, from.top, from.center.x + handle, kept.pageTop),
                Offset(sheet.center.x - handle, sheet.top),
                1f,
                (1f - p * 2f).coerceAtLeast(0f),
            )
            part(picture, Rect(from.left, kept.barTop, from.right, from.bottom), Offset(left, barTop), scale, barAlpha.value)
        }
        clipPath(shape, ClipOp.Difference) { drawImage(picture) }
    }
}

/** Draws what [picture] shows in [source] with its top left corner at [to]. */
private fun DrawScope.part(picture: ImageBitmap, source: Rect, to: Offset, scale: Float, alpha: Float) {
    if (alpha <= 0f || source.isEmpty) return
    withTransform({
        translate(to.x, to.y)
        scale(scale, scale, Offset.Zero)
        clipRect(0f, 0f, source.width, source.height)
    }) {
        drawImage(picture, topLeft = -source.topLeft, alpha = alpha)
    }
}

/** What the window shows. Null when the system has no picture to give. */
private suspend fun windowPicture(activity: Activity): Bitmap? {
    val window = activity.window ?: return null
    val root = window.decorView
    if (root.width <= 0 || root.height <= 0) return null
    return suspendCancellableCoroutine { waiting ->
        val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(window, picture, { result ->
                if (waiting.isActive) waiting.resume(picture.takeIf { result == PixelCopy.SUCCESS })
            }, Handler(Looper.getMainLooper()))
        }.onFailure { if (waiting.isActive) waiting.resume(null) }
    }
}
