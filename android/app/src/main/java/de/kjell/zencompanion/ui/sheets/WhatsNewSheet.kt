package de.kjell.zencompanion.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.WhatsNewFeature
import de.kjell.zencompanion.data.WhatsNewItem
import de.kjell.zencompanion.data.WhatsNewRelease
import de.kjell.zencompanion.data.WhatsNewTint
import de.kjell.zencompanion.ui.components.openURLExternally
import de.kjell.zencompanion.ui.onboarding.OnboardingPrimaryButton
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlinx.coroutines.launch

private val CardShape = RoundedCornerShape(34.dp)
private val RowShape = RoundedCornerShape(26.dp)
private val CardGap = 16.dp
private const val CardShare = 0.86f
private const val CardAspect = 400f / 620f

/**
 * The What's New sheet: a card to swipe for every big change of the release,
 * then a page with the small ones. What it shows is [WhatsNewRelease]; the
 * pictures are in `WhatsNewScenes.kt`. White on deep colours, whatever theme
 * the system has.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(onDismiss: () -> Unit) {
    val features = remember { WhatsNewRelease.features }
    val items = remember { WhatsNewRelease.items }
    val tints = remember { features.map { it.tint } + if (items.isEmpty()) emptyList() else listOf(WhatsNewTint.Forest) }
    val pager = rememberPagerState { tints.size }
    val scope = rememberCoroutineScope()

    ZenSheet(
        onDismiss = onDismiss,
        skipPartiallyExpanded = true,
        // The pages' colours reach under the handle and the navigation bar.
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
        containerColor = Color(tints.first().deep),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .pageColors(tints, pager)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.6f))
            // Alone, the last page has this as its own large title.
            if (features.isNotEmpty()) {
                Text(
                    stringResource(R.string.whats_new_title),
                    color = Color.White,
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
                )
            }
            HorizontalPager(
                state = pager,
                // The neighbours peek in from their places off screen.
                beyondViewportPageCount = tints.size,
                userScrollEnabled = tints.size > 1,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                if (page < features.size) {
                    FeaturePage(page, features, pager, hasLink = items.isEmpty())
                } else {
                    ListPage(page, items, pager, isAlone = features.isEmpty())
                }
            }
            if (tints.size > 1) Dots(pager, Modifier.padding(top = 10.dp))
            Box(Modifier.padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 16.dp)) {
                val isLast = pager.targetPage >= tints.lastIndex
                OnboardingPrimaryButton(
                    stringResource(if (isLast) R.string.common_done else R.string.whats_new_next),
                    onClick = {
                        if (isLast) onDismiss() else scope.launch { pager.animateScrollToPage(pager.targetPage + 1) }
                    },
                    container = Color.White,
                    content = Color.Black,
                )
            }
        }
    }
}

/** How far the reader has swiped, in pages. Read it while drawing, not while composing. */
private val PagerState.progress: Float get() = currentPage + currentPageOffsetFraction

/** Each page's colour, blending into the next with the swipe. */
private fun Modifier.pageColors(tints: List<WhatsNewTint>, pager: PagerState) = drawBehind {
    val centre = Offset(size.width * 0.3f, size.height * 0.12f)
    val radius = 0.75f * hypot(size.width * 0.7f, size.height * 0.88f)
    tints.forEachIndexed { index, tint ->
        val alpha = if (index == 0) 1f else (pager.progress - index + 1).coerceIn(0f, 1f)
        if (alpha == 0f) return@forEachIndexed
        val light = Color(tint.light)
        drawRect(Color(tint.deep), alpha = alpha)
        drawRect(Brush.radialGradient(listOf(light, light.copy(alpha = 0f)), centre, radius), alpha = alpha)
    }
}

/**
 * One big change: the card, title and text below it. The pager moves whole
 * pages; the cards are drawn closer together, so the next one peeks in.
 */
@Composable
private fun FeaturePage(page: Int, features: List<WhatsNewFeature>, pager: PagerState, hasLink: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageWidth = maxWidth
        // Beside its text a card has no room for a neighbour.
        val sideways = maxWidth > maxHeight
        val card = Modifier
            .graphicsLayer {
                val distance = page - pager.progress
                val whole = pageWidth.toPx()
                val step = size.width + CardGap.toPx()
                val last = features.lastIndex.toFloat()
                // Whole pages again from the last card on: the list fills its page.
                val travelled = min(pager.progress, last) * step + (pager.progress - last).coerceAtLeast(0f) * whole
                if (!sideways) translationX = page * step - travelled - distance * whole
                val scale = 1 - 0.06f * min(1f, abs(distance))
                scaleX = scale
                scaleY = scale
            }
            .aspectRatio(CardAspect)
            .shadow(18.dp, CardShape)
            .clip(CardShape)
            .background(Color(0xFFF2F7F5))
            .clearAndSetSemantics {}
        val text = Modifier.graphicsLayer { alpha = (1 - 2.2f * abs(page - pager.progress)).coerceIn(0f, 1f) }
        val feature = features[page]
        val isPlaying = pager.targetPage == page
        if (sideways) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WhatsNewSceneView(feature.scene, isPlaying, card.fillMaxHeight())
                FeatureText(feature, features, hasLink, text.width(pageWidth * 0.45f))
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f, fill = false).width(pageWidth * CardShare), contentAlignment = Alignment.TopCenter) {
                    WhatsNewSceneView(feature.scene, isPlaying, card)
                }
                FeatureText(feature, features, hasLink, text.padding(top = 16.dp).width(pageWidth * CardShare))
            }
        }
    }
}

/** All texts of the release share one height, so the cards above them share a size. */
@Composable
private fun FeatureText(feature: WhatsNewFeature, features: List<WhatsNewFeature>, hasLink: Boolean, modifier: Modifier) {
    Box(modifier) {
        features.forEach { other ->
            if (other !== feature) FeatureText(other, hasLink, Modifier.alpha(0f).clearAndSetSemantics {})
        }
        FeatureText(feature, hasLink, Modifier)
    }
}

@Composable
private fun FeatureText(feature: WhatsNewFeature, hasLink: Boolean, modifier: Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(feature.title),
            color = Color.White,
            fontSize = 27.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(feature.detail),
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 17.sp,
            lineHeight = 23.sp,
        )
        if (hasLink) ChangelogLink()
    }
}

/** The small changes, a card each. Swiped in, they arrive one after another. */
@Composable
private fun ListPage(page: Int, items: List<WhatsNewItem>, pager: PagerState, isAlone: Boolean) {
    fun Modifier.arrival(index: Int, delay: Dp = 18.dp) = graphicsLayer {
        translationX = (page - pager.progress).coerceAtLeast(0f) * delay.toPx() * (index + 1)
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text(
            stringResource(if (isAlone) R.string.whats_new_title else R.string.whats_new_also),
            color = Color.White,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 20.dp).semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.forEachIndexed { index, item -> NoteRow(item, Modifier.arrival(index)) }
        }
        ChangelogLink(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).arrival(items.size))
    }
}

@Composable
private fun NoteRow(item: WhatsNewItem, modifier: Modifier) {
    val context = LocalContext.current
    val link = item.url?.let { url -> Modifier.clickable { openURLExternally(context, url) } } ?: Modifier
    Row(
        modifier
            .fillMaxWidth()
            .then(link)
            .background(Color.White.copy(alpha = 0.16f), RowShape)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(item.title), color = Color.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(stringResource(item.detail), color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun ChangelogLink(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    TextButton(
        onClick = { openURLExternally(context, WhatsNewRelease.changelogURL) },
        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
        modifier = modifier,
    ) {
        Text(stringResource(R.string.whats_new_changelog), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.padding(start = 6.dp).size(15.dp),
        )
    }
}

/** The dot of the page in front is a pill; it grows and shrinks with the swipe. */
@Composable
private fun Dots(pager: PagerState, modifier: Modifier) {
    val count = pager.pageCount
    val label = stringResource(R.string.whats_new_page, pager.targetPage + 1, count)
    Box(
        modifier
            .size(width = 7.dp * count + 7.dp * (count - 1) + 15.dp, height = 7.dp)
            .semantics { contentDescription = label }
            .drawBehind {
                var x = 0f
                repeat(count) { index ->
                    val near = (1 - abs(index - pager.progress)).coerceIn(0f, 1f)
                    val width = (7.dp + 15.dp * near).toPx()
                    drawRoundRect(
                        Color.White.copy(alpha = 0.4f + 0.6f * near),
                        topLeft = Offset(x, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(size.height / 2),
                    )
                    x += width + 7.dp.toPx()
                }
            },
    )
}
