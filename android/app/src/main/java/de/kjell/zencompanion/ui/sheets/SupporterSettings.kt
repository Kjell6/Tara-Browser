package de.kjell.zencompanion.ui.sheets

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.R
import de.kjell.zencompanion.supporter.AppIconChoice
import de.kjell.zencompanion.supporter.SupporterDebug
import de.kjell.zencompanion.supporter.SupporterLoadState
import de.kjell.zencompanion.supporter.SupporterNotice
import de.kjell.zencompanion.supporter.SupporterState
import de.kjell.zencompanion.supporter.SupporterStore
import de.kjell.zencompanion.supporter.TipOption
import de.kjell.zencompanion.ui.browser.fragmentActivity
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.ZenLoadingIndicator
import de.kjell.zencompanion.util.Haptics
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** The Support card on the settings root; tips and the supporter icons live on their own subpage. */
@Composable
internal fun SettingsSupportSection(onOpenSupport: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionLabel(stringResource(R.string.settings_support_section))
        ZenListGroup {
            SupportCard(onClick = onOpenSupport)
        }
    }
}

/**
 * Title and subtitle on the left, three supporter app icons held like a hand
 * of cards on the right. Very large text moves the icons under the text,
 * right-aligned. The icons are decoration only; the whole card is one button.
 */
@Composable
private fun SupportCard(onClick: () -> Unit) {
    val stacked = LocalDensity.current.fontScale >= 2f
    val base = Modifier
        .fillMaxWidth()
        .heightIn(min = 88.dp)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {}
    val padding = Modifier.padding(start = 18.dp, end = 14.dp, top = 11.dp, bottom = 11.dp)
    if (stacked) {
        Column(
            modifier = base.then(padding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SupportCardText(Modifier.fillMaxWidth())
            SupportIconHand(Modifier.align(Alignment.End))
        }
    } else {
        Row(
            modifier = base.then(padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SupportCardText(Modifier.weight(1f))
            SupportIconHand()
        }
    }
}

@Composable
private fun SupportCardText(modifier: Modifier = Modifier) {
    val ink = LocalZenColors.current.ink
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = stringResource(R.string.settings_support),
            fontSize = 18.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink,
        )
        Text(
            text = stringResource(R.string.settings_support_subtitle),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = ink.copy(alpha = 0.5f),
        )
    }
}

/** Halftone in front, ASCII and Spray fanned out behind it. 98 × 66 dp. */
@Composable
private fun SupportIconHand(modifier: Modifier = Modifier) {
    val dark = LocalZenColors.current.isDark
    val smallShadow = Color.Black.copy(alpha = if (dark) 0.6f else 0.3f)
    val largeShadow = Color.Black.copy(alpha = if (dark) 0.4f else 0.14f)
    Box(
        modifier = modifier
            .size(width = 98.dp, height = 66.dp)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        SupportFanIcon(R.drawable.icon_preview_ascii, side = -1f, smallShadow, largeShadow)
        SupportFanIcon(R.drawable.icon_preview_spray, side = 1f, smallShadow, largeShadow)
        SupportFanIcon(R.drawable.icon_preview_halftone, side = 0f, smallShadow, largeShadow)
    }
}

private val SupportFanShape = RoundedCornerShape(percent = 23)

@Composable
private fun SupportFanIcon(
    @DrawableRes image: Int,
    side: Float,
    smallShadow: Color,
    largeShadow: Color,
) {
    val scale = if (side == 0f) 1f else 0.92f
    val rotation = side * 24f
    val offset = side * 6.72f
    Image(
        painter = painterResource(image),
        contentDescription = null,
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                // The hand holds the icons below their bottom edge (y 1.3).
                transformOrigin = TransformOrigin(0.5f, 1.3f)
                scaleX = scale
                scaleY = scale
                rotationZ = rotation
                translationX = offset.dp.toPx()
                translationY = (-3).dp.toPx()
            }
            .shadow(
                elevation = 6.dp,
                shape = SupportFanShape,
                ambientColor = largeShadow,
                spotColor = largeShadow,
            )
            .shadow(
                elevation = 2.5.dp,
                shape = SupportFanShape,
                ambientColor = smallShadow,
                spotColor = smallShadow,
            ),
    )
}

/**
 * The Support subpage: the title and a short note, the thank-you app icons
 * as a carousel to swipe through, and the tips as tiles below. Swiping only
 * picks an icon; the button at the end sets it.
 */
@Composable
internal fun SupporterBody(store: SupporterStore) {
    val state by store.state.collectAsState()
    val context = LocalContext.current
    val activity = remember(context) { context.fragmentActivity() }
    val scope = rememberCoroutineScope()
    val choices = AppIconChoice.all
    val initialPage = remember {
        choices.indexOfFirst { it.id == state.currentIconId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { choices.size })

    LaunchedEffect(Unit) { store.loadProducts() }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SupporterHeader(state = state)

            Spacer(Modifier.height(16.dp))

            IconCarousel(
                state = state,
                pagerState = pagerState,
                choices = choices,
                onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
            )

            Spacer(Modifier.height(20.dp))

            TipsBlock(
                state = state,
                onPurchase = { option ->
                    scope.launch {
                        if (store.purchase(activity, option)) {
                            Haptics.perform(context, Haptics.Kind.CONFIRM)
                        }
                    }
                },
                onDebugTip = {
                    store.debugTip()
                    if (store.state.value.isSupporter) {
                        Haptics.perform(context, Haptics.Kind.CONFIRM)
                    }
                },
                onRestore = { scope.launch { store.restore() } },
                onDebugReset = { store.debugResetTip() },
                onRetry = { scope.launch { store.loadProducts() } },
            )

            Spacer(Modifier.height(20.dp))

            val selected = choices[pagerState.currentPage.coerceIn(0, choices.lastIndex)]
            UseIconButton(
                store = store,
                state = state,
                selected = selected,
                onClick = {
                    if (store.choose(selected)) Haptics.perform(context, Haptics.Kind.CONFIRM)
                },
            )
        }
    }
}

@Composable
private fun SupporterHeader(state: SupporterState) {
    val zen = LocalZenColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(
                if (state.isSupporter) R.string.supporter_thanks_title else R.string.supporter_title,
            ),
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            color = zen.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(
                if (state.isSupporter) R.string.supporter_detail_thanks else R.string.supporter_detail,
            ),
            fontSize = 15.5.sp,
            lineHeight = 21.sp,
            color = zen.ink.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun IconCarousel(
    state: SupporterState,
    pagerState: PagerState,
    choices: List<AppIconChoice>,
    onSelect: (Int) -> Unit,
) {
    val zen = LocalZenColors.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val itemSize = 168.dp

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .drop(1)
            .collect { Haptics.perform(context, Haptics.Kind.SELECTION) }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemSize + 52.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // The fan fades out toward both edges of the screen.
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.03f to Color.Transparent,
                            0.13f to Color.Black,
                            0.87f to Color.Black,
                            0.97f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            val sidePadding = ((maxWidth - itemSize) / 2).coerceAtLeast(0.dp)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = sidePadding),
                pageSize = PageSize.Fixed(itemSize),
                pageSpacing = 0.dp,
                beyondViewportPageCount = 3,
                verticalAlignment = Alignment.CenterVertically,
            ) { page ->
                val choice = choices[page]
                val isLocked = !choice.isFree && !state.isSupporter
                val isCurrent = state.currentIconId == choice.id
                val stateText = stringResource(
                    when {
                        isCurrent -> R.string.supporter_state_in_use
                        isLocked -> R.string.supporter_state_locked
                        else -> R.string.supporter_state_unlocked
                    },
                )
                val title = stringResource(choice.title)
                val interaction = remember(choice.id) { MutableInteractionSource() }
                val distance = abs(page - pagerState.currentPage)
                Box(
                    modifier = Modifier
                        .size(itemSize)
                        .zIndex(-distance.toFloat())
                        .graphicsLayer {
                            val offset = (pagerState.currentPage - page) +
                                pagerState.currentPageOffsetFraction
                            val a = abs(offset)
                            val side = if (offset > 0f) -1f else 1f
                            val near = min(a, 1f)
                            val tucked = (a - 1f).coerceIn(0f, 1f)
                            val beyond = (a - 2f).coerceAtLeast(0f)
                            val drawn = near * 0.62f + tucked * 0.3f + beyond
                            val scale = 1f - near * 0.26f - tucked * 0.1f
                            translationX = side * (drawn - a) * itemSize.toPx()
                            rotationY = -side * near * 45f
                            scaleX = scale
                            scaleY = scale
                            cameraDistance = 12f * density.density
                        }
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = stringResource(R.string.supporter_icon_hint),
                            role = Role.Button,
                        ) { onSelect(page) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = title
                            stateDescription = stateText
                            selected = page == pagerState.currentPage
                        },
                ) {
                    Image(
                        painter = painterResource(choice.preview),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .shadow(
                                elevation = 12.dp,
                                shape = RoundedCornerShape(percent = 23),
                                ambientColor = Color.Black.copy(alpha = if (zen.isDark) 0.35f else 0.18f),
                                spotColor = Color.Black.copy(alpha = if (zen.isDark) 0.5f else 0.25f),
                            ),
                    )
                    if (isLocked) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = (-4).dp, y = (-4).dp)
                                .size(28.dp)
                                .shadow(3.dp, CircleShape)
                                .background(zen.cell, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = zen.ink.copy(alpha = 0.8f),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            choices.forEachIndexed { index, _ ->
                Box(
                    Modifier
                        .size(6.dp)
                        .background(
                            zen.ink.copy(alpha = if (index == pagerState.currentPage) 0.85f else 0.2f),
                            CircleShape,
                        ),
                )
            }
        }
    }
}

@Composable
private fun TipsBlock(
    state: SupporterState,
    onPurchase: (TipOption) -> Unit,
    onDebugTip: () -> Unit,
    onRestore: () -> Unit,
    onDebugReset: () -> Unit,
    onRetry: () -> Unit,
) {
    val zen = LocalZenColors.current
    val density = LocalDensity.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        when (state.loadState) {
            SupporterLoadState.LOADING -> Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                contentAlignment = Alignment.Center,
            ) {
                ZenLoadingIndicator()
            }
            SupporterLoadState.READY -> TipGrid(
                options = state.tips,
                purchasingProductId = state.purchasingProductId,
                ownedTipIds = state.ownedTipIds,
                columns = if (density.fontScale >= 2f) 2 else 3,
                onPurchase = onPurchase,
            )
            SupporterLoadState.UNAVAILABLE -> if (SupporterDebug.enabled) {
                TipGrid(
                    options = SupporterDebug.previewTips,
                    purchasingProductId = state.purchasingProductId,
                    ownedTipIds = emptySet(),
                    columns = if (density.fontScale >= 2f) 2 else 3,
                    onPurchase = { onDebugTip() },
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                ) {
                    Text(
                        text = stringResource(R.string.supporter_unavailable),
                        fontSize = 15.sp,
                        color = zen.ink.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onRetry) {
                        Text(
                            text = stringResource(R.string.supporter_try_again),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = zen.accent,
                        )
                    }
                }
            }
        }

        if (state.isAwaitingApproval && !state.isSupporter) {
            NoticeText(stringResource(R.string.supporter_awaiting_approval))
        }

        state.notice?.let { notice ->
            NoticeText(
                when (notice) {
                    SupporterNotice.NothingToRestore -> stringResource(R.string.supporter_nothing_to_restore)
                    is SupporterNotice.Failed -> notice.message
                },
            )
        }

        Footnote(
            isSupporter = state.isSupporter,
            isRestoring = state.isRestoring,
            onRestore = onRestore,
            onDebugReset = onDebugReset,
        )
    }
}

@Composable
private fun NoticeText(text: String) {
    val dark = LocalZenColors.current.isDark
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = if (dark) Color(0xFFFFB74D) else Color(0xFFB45309),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TipGrid(
    options: List<TipOption>,
    purchasingProductId: String?,
    ownedTipIds: Set<String>,
    columns: Int,
    onPurchase: (TipOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        options.chunked(columns).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                row.forEach { option ->
                    val isOwned = option.id in ownedTipIds
                    TipTile(
                        option = option,
                        isPurchasing = purchasingProductId == option.id,
                        isOwned = isOwned,
                        enabled = purchasingProductId == null && !isOwned,
                        onClick = { onPurchase(option) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** One tip as its own tile: the price large, the name under it. */
@Composable
private fun TipTile(
    option: TipOption,
    isPurchasing: Boolean,
    isOwned: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    val givenLabel = stringResource(R.string.supporter_given)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = zen.cell,
        modifier = modifier
            .heightIn(min = 80.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = if (isOwned) {
                    "${option.name}, ${option.price}, $givenLabel"
                } else {
                    "${option.name}, ${option.price}"
                }
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = option.price,
                    style = TextStyle(
                        brush = Brush.verticalGradient(
                            listOf(zen.ink, zen.ink.copy(alpha = 0.62f)),
                        ),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 22.sp),
                    modifier = Modifier.graphicsLayer { alpha = if (isPurchasing) 0f else 1f },
                )
                if (isPurchasing) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            }
            Text(
                text = if (isOwned) givenLabel else option.name,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = zen.ink.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun Footnote(
    isSupporter: Boolean,
    isRestoring: Boolean,
    onRestore: () -> Unit,
    onDebugReset: () -> Unit,
) {
    val zen = LocalZenColors.current
    val fontScale = LocalDensity.current.fontScale
    val linkColor = zen.ink.copy(alpha = 0.45f)

    @Composable
    fun NoteText(text: String) {
        Text(
            text = text,
            fontSize = 13.sp,
            color = zen.ink.copy(alpha = 0.45f),
            textAlign = TextAlign.Center,
        )
    }

    @Composable
    fun Link(label: String, isBusy: Boolean, onClick: () -> Unit) {
        TextButton(
            onClick = onClick,
            enabled = !isBusy,
            colors = ButtonDefaults.textButtonColors(
                contentColor = linkColor,
                disabledContentColor = linkColor,
            ),
            contentPadding = PaddingValues(horizontal = 6.dp),
            modifier = Modifier.heightIn(min = 36.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    textDecoration = TextDecoration.Underline,
                )
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.5.dp,
                        color = linkColor,
                    )
                }
            }
        }
    }

    if (fontScale >= 1.4f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            NoteText(stringResource(R.string.supporter_no_subscription))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isSupporter) {
                    Link(stringResource(R.string.supporter_restore), isRestoring, onRestore)
                }
                if (SupporterDebug.enabled && isSupporter) {
                    Link(SupporterDebug.resetLabel, false, onDebugReset)
                }
            }
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                NoteText(stringResource(R.string.supporter_no_subscription))
                if (!isSupporter) {
                    Text("·", fontSize = 13.sp, color = linkColor)
                    Link(stringResource(R.string.supporter_restore), isRestoring, onRestore)
                }
                if (SupporterDebug.enabled && isSupporter) {
                    Text("·", fontSize = 13.sp, color = linkColor)
                    Link(SupporterDebug.resetLabel, false, onDebugReset)
                }
            }
        }
    }
}

@Composable
private fun UseIconButton(
    store: SupporterStore,
    state: SupporterState,
    selected: AppIconChoice,
    onClick: () -> Unit,
) {
    val zen = LocalZenColors.current
    val isCurrent = store.isCurrent(selected)
    val isLocked = store.isLocked(selected)
    val quiet = isCurrent || isLocked
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onClick,
            enabled = !quiet,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (quiet) zen.lift else zen.accent,
                contentColor = if (quiet) zen.ink.copy(alpha = 0.7f) else zen.paper,
                disabledContainerColor = if (quiet) zen.lift else zen.accent,
                disabledContentColor = if (quiet) zen.ink.copy(alpha = 0.7f) else zen.paper,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLocked) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                } else if (isCurrent) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = stringResource(
                        when {
                            isLocked -> R.string.supporter_locked
                            isCurrent -> R.string.supporter_in_use
                            else -> R.string.supporter_use_icon
                        },
                    ),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (isCurrent && state.isIconPending) {
            Text(
                text = stringResource(R.string.supporter_icon_pending),
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = zen.ink.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
