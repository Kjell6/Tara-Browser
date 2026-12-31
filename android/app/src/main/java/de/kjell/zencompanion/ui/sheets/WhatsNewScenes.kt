package de.kjell.zencompanion.ui.sheets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.PageMenuItem
import de.kjell.zencompanion.data.PageMenuItem.*
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.WhatsNewScene
import de.kjell.zencompanion.ui.onboarding.ChromeMock
import de.kjell.zencompanion.ui.onboarding.Fingertip
import de.kjell.zencompanion.ui.onboarding.RoomNotesMail
import de.kjell.zencompanion.ui.screens.PageCountBadge
import de.kjell.zencompanion.ui.screens.TabGroupHand
import de.kjell.zencompanion.ui.screens.PageMenuNames
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.NebelwaldBackground
import de.kjell.zencompanion.ui.theme.zenColors
import kotlin.math.*

internal val WhatsNewCanvasWidth = 400.dp
internal val WhatsNewCanvasHeight = 620.dp

private enum class Page(val image: Int, val title: String) {
    Article(R.drawable.news_article, "Room Notes"),
    Guide(R.drawable.news_guide, "Oak care"),
    Table(R.drawable.news_table, "Sora table"),
    Collection(R.drawable.news_collection, "New in"),
    Shelf(R.drawable.news_shelf, "Ledge shelf"),
    Avenhus(R.drawable.news_avenhus, "Avenhus"),
    Rumlune(R.drawable.news_rumlune, "Rumlune"),
    Offer(R.drawable.news_offer, "Sora table"),
}

@Composable
internal fun WhatsNewSceneView(scene: WhatsNewScene, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val (duration, still) = when (scene) {
        WhatsNewScene.Split -> 8.9f to 3.95f
        WhatsNewScene.Groups -> 7.8f to 1.6f
        WhatsNewScene.Links -> 7.2f to 2f
        WhatsNewScene.Views -> 2.95f to 1.2f
        WhatsNewScene.Menu -> 8.35f to 0f
        WhatsNewScene.Extensions -> 8.8f to 4f
    }
    var time by remember(scene, isPlaying) { mutableFloatStateOf(still) }
    LaunchedEffect(scene, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        val motionScale = coroutineContext[MotionDurationScale]
        var start = withFrameNanos { it }
        while (true) {
            withFrameNanos { frame ->
                // The system's animation scale can change while the card plays.
                val scale = motionScale?.scaleFactor ?: 1f
                if (scale <= 0f) {
                    time = still
                    start = frame
                } else {
                    time = (((frame - start) / 1e9 / scale) % duration).toFloat()
                }
            }
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / WhatsNewCanvasWidth, maxHeight / WhatsNewCanvasHeight)
        // The illustration scales as a whole. User font size applies to the actual notes below it.
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, 1f),
            LocalZenColors provides remember { zenColors(false) },
            LocalContentColor provides Color.Black,
        ) {
            Box(Modifier.requiredSize(400.dp, 620.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = true
            }) {
                NebelwaldBackground(drifts = { false })
                val frame = Frame(time)
                when (scene) {
                    WhatsNewScene.Split -> Split(frame)
                    WhatsNewScene.Groups -> Groups(frame)
                    WhatsNewScene.Links -> Links(frame)
                    WhatsNewScene.Views -> Views(frame)
                    WhatsNewScene.Menu -> {
                        Dim(0.22f)
                        Menu(time)
                    }
                    WhatsNewScene.Extensions -> Extensions(frame)
                }
            }
        }
    }
}

private fun springStep(dt: Float, response: Float, damping: Float): Float {
    val phase = max(0f, dt) * 2 * PI.toFloat() / response
    if (damping >= 1) return 1 - exp(-phase) * (1 + phase)
    val frequency = sqrt(1 - damping * damping)
    return 1 - exp(-damping * phase) * (cos(frequency * phase) + damping / frequency * sin(frequency * phase))
}

private class Frame(val t: Float) {
    fun linear(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

    fun dragPhase(a: Float, b: Float): Float {
        val p = linear(a, b)
        return if (p < .5f) 4 * p * p * p else 1 - 4 * (1 - p).pow(3)
    }

    fun spring(start: Float, response: Float, damping: Float) = springStep(t - start, response, damping).coerceAtMost(1f)

    fun progress(a: Float, b: Float): Float {
        val p = ((t - a) / (b - a)).coerceIn(0f, 1f)
        return p * p * (3 - 2 * p)
    }

    @Composable
    fun finger(x: Float, y: Float, a: Float, b: Float, dark: Boolean = false) {
        if (t !in (a - .13f)..(b + .13f)) return
        val alpha = progress(a - .13f, a) - progress(b, b + .13f)
        Fingertip(x, y, alpha, 1 - .16f * alpha, if (dark) Color.White else Color.Black)
    }
}

@Composable
private fun Site(page: Page, modifier: Modifier = Modifier) {
    Image(painterResource(page.image), null, modifier.requiredSize(400.dp, 620.dp), contentScale = ContentScale.FillBounds)
}

@Composable
private fun Dim(alpha: Float) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
}

private val splitGround = Color(0xFFFBFBFA)
private val splitPane = Color(0xFFEFEFEE)
private val splitRim = Color(0xFFDDE0DE)

@Composable
private fun Pane(page: Page, h: Float, y: Float, radius: Float, opacity: Float = 1f, topInset: Float = 0f) {
    Box(
        Modifier.offset(y = y.dp).requiredSize(400.dp, max(1f, h).dp).alpha(opacity)
            .clip(RoundedCornerShape(radius.dp)).background(if (topInset > 0f) splitGround else Color.Transparent),
    ) {
        Site(page, Modifier.offset(y = topInset.dp).wrapContentSize(Alignment.TopStart, unbounded = true))
    }
}

@Composable
private fun Split(frame: Frame) = with(frame) {
    val open = spring(1.36f, .42f, .9f)
    val pick = spring(3.34f, .32f, .9f)
    val drag = 116 * dragPhase(4.18f, 4.62f) - 242 * dragPhase(4.7f, 5.14f) + 126 * dragPhase(5.22f, 5.66f)
    val swap = spring(6.32f, .42f, .86f)
    val close = spring(8f, .36f, .92f)
    val top = (620 - 341 * open + drag - 225 * dragPhase(7.18f, 7.98f)) * (1 - close)
    val gap = 14 * open * (1 - close)
    val bottom = 620 - top - gap
    val radius = 36 * open * (1 - close)
    val menu = spring(.46f, .34f, .92f) - spring(1.32f, .28f, .92f)
    val topClearance = 39f * open * (1 - close)
    Dim(1f)
    Pane(Page.Article, top + (bottom - top) * swap, (top + gap) * swap, radius, topInset = topClearance * (1 - swap))
    if (pick < 1) {
        Column(
            Modifier.offset(y = (620 - bottom).dp).requiredSize(400.dp, 328.dp).alpha(1 - pick)
                .clip(RoundedCornerShape(36.dp)).background(surface).padding(top = 28.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.offset(x = (-23 + 34 * dragPhase(2.42f, 2.86f)).dp).requiredWidth(409.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(Page.Guide, Page.Table, Page.Collection).forEach {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(it.image), null, Modifier.size(127.dp, 197.dp).shadow(5.dp, RoundedCornerShape(16.dp)))
                        Text(it.title, fontSize = 13.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.weight(1f).height(48.dp).background(Color.White, CircleShape).padding(12.dp)) {
                    Icon(Icons.Outlined.Search, null)
                    Text("Search…")
                }
                Icon(Icons.Outlined.Close, null, Modifier.size(48.dp).background(Color.White, CircleShape).padding(12.dp))
            }
        }
    }
    if (pick > 0) Pane(Page.Table, bottom + (top - bottom) * swap, (top + gap) * (1 - swap), radius, pick * (1 - close), topInset = topClearance * swap)
    if (t < 8) {
        val held = t in 4.16f..5.72f || t >= 7.1f
        val width = if (held) 56f else 40f
        Box(Modifier.offset((200 - width / 2).dp, (top + gap / 2 - 2.5f).dp).size(width.dp, 5.dp).alpha(open * if (held) .85f else .5f).background(Color.White, CircleShape))
        Box(Modifier.offset(y = 10.dp).fillMaxWidth().alpha(open * (1 - dragPhase(7.18f, 7.98f)) * (1 - 4 * swap * (1 - swap))), contentAlignment = Alignment.Center) {
            Row(
                Modifier.height(24.dp).background(splitPane, CircleShape).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (swap < .5f) "roomnotes.com" else "underwood.shop", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        // The active split bar stands on its own tinted ground, like the pane's bar in the app.
        Box(Modifier.offset(0.dp, 553.dp).requiredSize(400.dp, 67.dp).alpha(pick)) {
            Box(Modifier.fillMaxSize().background(splitGround))
            Box(Modifier.fillMaxWidth().height(1.dp).background(splitRim))
        }
        Box(Modifier.offset(0.dp, 558.dp).requiredSize(400.dp, 44.dp).padding(horizontal = 16.dp).alpha(pick)) {
            Box(Modifier.align(Alignment.CenterStart).size(40.dp).background(splitPane, CircleShape), contentAlignment = Alignment.Center) {
                PageCountBadge(count = 3, color = Color.Black, small = true)
            }
            Row(
                Modifier.align(Alignment.Center).height(40.dp).widthIn(min = 96.dp, max = 220.dp)
                    .background(splitPane, CircleShape).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(if (t < 6.78f) "underwood.shop" else "roomnotes.com", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Box(Modifier.align(Alignment.CenterEnd).size(40.dp).background(splitPane, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.MoreVert, null, Modifier.size(24.dp))
            }
        }
    }
    if (t < 1.36f || close >= .86f) ChromeMock(listOf("roomnotes.com"), 0f, 0f, Modifier)
    if (menu > 0) {
        Dim(.22f * menu)
        Menu(0f, 590 * (1 - menu))
    }
    finger(355f, 578f, .3f, .46f)
    finger(165f, layouts.first().center(SPLIT_VIEW), 1.02f, 1.21f)
    finger(252 + 34 * dragPhase(2.42f, 2.86f), 389f, 2.25f, 2.88f)
    finger(211f, 420f, 3.12f, 3.42f)
    finger(200f, top + 7, 4.16f, 5.7f)
    finger(200f, 286f, 6.03f, 6.07f)
    finger(200f, 286f, 6.26f, 6.3f)
    finger(200f, top + 7, 7.08f, 7.98f)
}

private data class TabFrame(val x: Float, val y: Float, val w: Float, val h: Float)

private fun slot(index: Int, focus: Float, last: Float = 2f): TabFrame {
    val d = index - focus
    val scale = 1 + .01527f * d.coerceIn(-4f, 2f)
    val shift = if (d < 0) .369f * .669f * (2.39f.pow(d) - 1) else .3876f * (2.29f.pow(d) - 1)
    val near = (1 - last + focus).coerceIn(0f, 1f)
    val x = 116 + 400 * shift - 53.5f * near * near * (3 - 2 * near)
    return TabFrame(x, 298 - 198 * scale, 275 * scale, 396 * scale)
}

@Composable
private fun Caption(page: Page, grid: Boolean, modifier: Modifier) {
    val shop = page == Page.Table || page == Page.Shelf || page == Page.Collection
    val color = if (shop) Color.Black else if (page == Page.Rumlune) Color(0xFF650000) else Color(0xFF24406E)
    val size = if (grid) 13 else 22
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(size.dp).background(color, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            Text(if (shop) "U" else if (page == Page.Avenhus) "A" else "R", color = Color.White, fontSize = (size * .65f).sp, lineHeight = size.sp)
        }
        Text(page.title, fontWeight = FontWeight.SemiBold, fontSize = if (grid) 13.sp else 16.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun Tab(page: Page, rect: TabFrame, label: Float, grid: Float = 0f, angle: Float = 0f,
                scale: Float = 1f, dim: Float = 0f, pageWidth: Float = rect.w) {
    Box(Modifier.offset(rect.x.dp, rect.y.dp).requiredSize(rect.w.dp, rect.h.dp).graphicsLayer {
        transformOrigin = TransformOrigin(.5f, 1f)
        rotationZ = angle
        scaleX = scale
        scaleY = scale
    }) {
        Box(Modifier.fillMaxSize().shadow(10.dp, RoundedCornerShape((30 - 14 * grid).dp))) {
            Image(painterResource(page.image), null, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(pageWidth.dp, (pageWidth * 1.55f).dp), contentScale = ContentScale.FillBounds)
            if (dim > 0) Dim(dim)
        }
        if (label > 0) Caption(page, false, Modifier.offset(20.dp, (-30).dp).alpha(label))
        if (grid > .5f) Caption(page, true, Modifier.offset(y = (rect.h + 7).dp).alpha(2 * grid - 1))
    }
}

@Composable
private fun Overview() {
    ChromeMock(emptyList(), 0f, 1f, Modifier.offset(y = (-2).dp))
}

private val viewTabs = listOf(Page.Rumlune, Page.Table, Page.Avenhus, Page.Article)
private val linkTabs = listOf(Page.Rumlune, Page.Table, Page.Avenhus, Page.Shelf)

@Composable
private fun Deck(tabs: List<Page>, grid: Float, focus: Float = 3f, scale: Float = 1f) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        transformOrigin = TransformOrigin(.5f, 300f / 620)
        scaleX = scale
        scaleY = scale
    }) {
        tabs.forEachIndexed { i, page ->
            val d = slot(i, focus, 3f)
            val x = d.x + (28 + 181 * (i % 2) - d.x) * grid
            val y = d.y + (76 + 243.75f * (i / 2) - d.y) * grid
            val rect = TabFrame(x, y, d.w + (163 - d.w) * grid, d.h + (203.75f - d.h) * grid)
            Tab(page, rect, if (i == focus.toInt()) max(0f, 1 - 2.5f * grid) else 0f, grid)
        }
    }
}

@Composable
private fun Views(frame: Frame) = with(frame) {
    val inward = spring(.26f + .34f * 48 / 56, .38f, 1f)
    val outward = spring(1.58f + .5f * 27.2f / 82, .42f, 1f)
    val pinch = linear(.26f, .6f)
    val spread = linear(1.58f, 2.08f)
    val zoom = .08f * (1 - exp(-spread * 164 / 68))
    val scale = 1 - min(.32f, pinch * 56 / 150) * (1 - inward) + min(.044f, zoom) * (1 - outward)
    Deck(viewTabs, inward - outward, 1f, scale)
    for (sign in listOf(-1, 1)) {
        finger(200 + (75 - 28 * pinch) * sign, 300f, .29f, .76f)
        finger(200 + (34 + 41 * spread) * sign, 300f, 1.61f, 2.18f)
    }
}

@Composable
private fun Member(page: Page, index: Int, outer: TabFrame, focus: Float, open: Float) {
    val spread = (3.4f - 2.25f) / 2.75f
    val behind = 2 - index
    val folded = 1 - open
    val target = slot(index, focus)
    val factor = outer.w / 275
    val width = TabGroupHand.width(3, 275f, 396f, 30f, spread)
    val scale = TabGroupHand.scale(behind, 275f, 396f, 30f, spread)
    val shift = TabGroupHand.shift(behind, width, 396f, 30f, scale, spread)
    val lift = scale * TabGroupHand.lift(behind, width, 30f, spread)
    val x = (outer.x + outer.w - (width - shift) * factor) * folded + target.x * open
    val y = (outer.y - lift * factor) * folded + target.y * open
    val rect = TabFrame(x, y, width * factor * folded + target.w * open, outer.h * folded + target.h * open)
    Tab(page, rect, max(0f, 1 - abs(index - focus) * 1.55f) * max(0f, 2 * open - 1),
        angle = TabGroupHand.angle(behind, spread) * folded, scale = scale * folded + open,
        dim = behind * .075f * folded, pageWidth = outer.w * folded + target.w * open)
}

@Composable
private fun Groups(frame: Frame) = with(frame) {
    val focus = 1 + dragPhase(.45f, 1.1f) - dragPhase(6.32f, 6.92f)
    val edge = dragPhase(4.82f, 5.5f)
    val open = spring(2.18f, .46f, .86f) * (1 - .54f * edge) * (1 - spring(5.5f, .38f, .9f))
    val swipe = dragPhase(3.45f, 4.1f)
    val inside = 2 - (200 * swipe + 10 * spring(4.1f, .32f, .88f)) / 210
    val outer = slot(2, focus)
    Overview()
    Box(Modifier.fillMaxSize().alpha(1 - open)) {
        Tab(Page.Article, slot(0, focus), 0f)
        Tab(Page.Guide, slot(1, focus), max(0f, 1 - (focus - 1) * 1.55f))
    }
    Text("Underwood", Modifier.offset((outer.x + 20).dp, 70.dp)
        .alpha(max(0f, 1 - 2 * open) * max(0f, 1 - (2 - focus) * 1.55f)), fontWeight = FontWeight.Bold)
    Row(Modifier.offset(18.dp, 20.dp).alpha(((open - .45f) / .4f).coerceIn(0f, 1f)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, Modifier.size(44.dp).background(surface, CircleShape).padding(11.dp))
        Text("Underwood", fontWeight = FontWeight.Bold)
        Icon(Icons.Outlined.KeyboardArrowDown, null)
    }
    listOf(Page.Collection, Page.Shelf, Page.Table).forEachIndexed { i, page -> Member(page, i, outer, inside, open) }
    finger(310 - 210 * dragPhase(.45f, 1.1f), 300f, .4f, 1.1f)
    finger(200f, 298f, 2f, 2.2f)
    finger(100 + 200 * swipe, 300f, 3.4f, 4.1f)
    finger(16 + 216 * edge, 300f, 4.82f, 5.5f)
    finger(100 + 200 * dragPhase(6.32f, 6.92f), 300f, 6.32f, 6.92f)
}

private val panel = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val surface = Color(0xFFF0F3F4)

@Composable
private fun Address(domain: String, modifier: Modifier = Modifier) {
    Row(
        modifier.requiredSize(348.dp, 46.dp).background(Color.White, CircleShape).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
        Text(domain, fontSize = 16.sp, maxLines = 1)
        Icon(Icons.Outlined.Refresh, null)
    }
}

@Composable
private fun Links(frame: Frame) = with(frame) {
    val app = progress(.8f, 1.16f) - progress(6.36f, 6.64f)
    // Rise during the swipe, finishing after Tara has settled.
    val sheet = progress(.8f, 1.51f) - spring(5.34f, .34f, .9f)
    val scroll = dragPhase(3.72f, 4.18f)
    val reach = progress(4.62f, 4.92f)
    Box(Modifier.fillMaxSize().offset(x = (400 * (1 - app)).dp).clipToBounds()) {
        Overview()
        Deck(linkTabs, 0f)
        Dim(.26f * sheet)
        Box(Modifier.offset(y = (10 + 610 * (1 - sheet)).dp).requiredSize(400.dp, 610.dp).shadow(12.dp, panel).background(surface)) {
            Image(painterResource(Page.Article.image), null, Modifier.offset(y = (16 - 118 * scroll).dp).requiredSize(400.dp, 620.dp))
            Box(Modifier.offset(182.dp, 7.dp).size(36.dp, 5.dp).background(Color.Gray, CircleShape))
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Address("roomnotes.com/calmer-living", Modifier.align(Alignment.CenterHorizontally))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Close, null, Modifier.size(48.dp).background(Color.White, CircleShape).padding(12.dp))
                    Text("Keep tab", Modifier.background(Color.White, CircleShape).padding(horizontal = 32.dp, vertical = 12.dp))
                    Icon(Icons.Outlined.MoreVert, null, Modifier.size(48.dp).background(Color.White, CircleShape).padding(12.dp))
                }
            }
        }
        finger(210f, 348 - 118 * scroll, 3.72f, 4.18f)
        finger(224 - 182 * reach, 420 + 158 * reach, 4.75f, 5.19f)
    }
    Box(Modifier.fillMaxSize().offset(x = (-400 * app).dp).background(Color.White)) {
        RoomNotesMail(t in 0.5f..0.66f)
        finger(164f, 348f, .42f, .72f)
    }
}

@Composable
private fun Extensions(frame: Frame) = with(frame) {
    val menu = spring(.58f, .36f, .9f) - spring(1.66f, .26f, .9f)
    val list = spring(1.9f, .32f, .9f) - spring(2.74f, .28f, .9f)
    val popup = spring(2.92f, .38f, .88f) - spring(5.48f, .36f, .9f)
    val discount = spring(6.16f, .46f, .86f)
    val flash = sin(PI.toFloat() * progress(6.16f, 6.96f))
    Box(Modifier.fillMaxSize().background(Color(0xFFEFF0EA))) {
        Box(Modifier.fillMaxWidth().height(372.dp).clipToBounds()) {
            Site(Page.Offer, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true))
        }
        Box(Modifier.offset(y = (372 + 30 * discount).dp).fillMaxWidth().height(248.dp).clipToBounds()) {
            Site(Page.Offer, Modifier.wrapContentSize(Alignment.BottomStart, unbounded = true))
        }
    }
    Box(
        Modifier.offset(308.dp, 315.dp).size(72.dp, 32.dp).scale(1 + .13f * sin(PI.toFloat() * progress(6.16f, 6.74f)))
            .background(Color(0xFFC4552D).copy(alpha = flash), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("€${(740 - 74 * discount).roundToInt()}", color = if (flash > .4f) Color.White else Color.Black, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
    Text("SORA10 applied · you save €74", Modifier.offset(22.dp, 376.dp).alpha(discount)
        .background(Color(0xFFFBE4DA), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
        color = Color(0xFFA84522), fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    ChromeMock(listOf("underwood.shop"), 0f, 0f, Modifier)
    Dim(.28f * maxOf(menu, list, popup))
    if (menu > 0) Menu(0f, 590 * (1 - menu), "underwood.shop")
    if (list > 0) ExtensionList(346 + 310 * (1 - list))
    if (popup > 0) Coupon(184 + 470 * (1 - popup), t >= 5.08f)
    finger(355f, 578f, .34f, .5f)
    val reach = (1 - linear(1.14f, 1.42f)).pow(3)
    finger(289 + 80 * reach, layouts.first().center(EXTENSIONS) + 96 * reach, 1.26f, 1.64f)
    val select = (1 - linear(2.2f, 2.46f)).pow(3)
    finger(200 + 34 * select, 446 + 30 * select, 2.32f, 2.68f)
    val apply = (1 - linear(4.56f, 4.84f)).pow(3)
    finger(200 - 26 * apply, 558 + 42 * apply, 4.68f, 5.16f, dark = true)
}

@Composable
private fun ExtensionList(y: Float) {
    Column(
        Modifier.offset(y = y.dp).size(400.dp, 274.dp).background(surface, panel).padding(horizontal = 26.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
            Text("Extensions", fontWeight = FontWeight.Bold)
        }
        Column(Modifier.background(Color.White, RoundedCornerShape(22.dp))) {
            listOf(R.drawable.news_coupon to "Coupon Finder", R.drawable.news_watch to "Price Watch").forEach { (icon, name) ->
                Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(icon), null, Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)))
                    Text(name)
                }
            }
        }
        Address("underwood.shop")
    }
}

@Composable
private fun Coupon(y: Float, applied: Boolean) {
    Column(
        Modifier.offset(y = y.dp).size(400.dp, 436.dp).background(Color(0xFFFAF5ED), panel).padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Box(Modifier.size(36.dp, 5.dp).background(Color.LightGray, CircleShape))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Coupon Finder", fontWeight = FontWeight.Bold)
            Icon(Icons.Outlined.Close, null, Modifier.align(Alignment.CenterStart).size(34.dp).background(Color.Black.copy(alpha = .07f), CircleShape).padding(10.dp))
        }
        Image(painterResource(R.drawable.news_coupon), null, Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)))
        Text("Code found", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("10% off your order at underwood.shop", fontSize = 14.sp, color = Color(0xFF74695C))
        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp)).padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("SORA10", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Saves €74 on your order", fontSize = 14.sp)
            }
            Text("10% off", Modifier.background(Color(0xFFC4552D), CircleShape).padding(horizontal = 10.dp, vertical = 7.dp),
                fontSize = 12.sp, lineHeight = 14.sp, color = Color.White)
        }
        Box(Modifier.fillMaxWidth().height(50.dp).background(if (applied) Color(0xFF2F6B4A) else Color(0xFF1D1A15), CircleShape), contentAlignment = Alignment.Center) {
            Text(if (applied) "Applied" else "Apply code", color = Color.White)
        }
    }
}

private enum class Kind { Wide, Small, Row }
private data class Slot(val x: Float, val y: Float, val w: Float, val h: Float, val kind: Kind) {
    fun mix(to: Slot, p: Float) = Slot(x + (to.x - x) * p, y + (to.y - y) * p,
        w + (to.w - w) * p, h + (to.h - h) * p, kind)
}

private class MenuLayout(top: List<PageMenuItem>, rows: List<PageMenuItem>, bottom: List<PageMenuItem>) {
    val slots = mutableMapOf<PageMenuItem, Slot>()
    val cards = mutableListOf<Slot>()
    var height = 20f
        private set

    fun center(item: PageMenuItem) = slots.getValue(item).let { 620 - height + it.y + it.h / 2 }

    init {
        tiles(top)
        val groups = if (rows.firstOrNull() == SPLIT_VIEW) listOf(rows) else listOf(rows.take(3), rows.drop(3).take(2), rows.drop(5))
        for (group in groups.filter { it.isNotEmpty() }) {
            cards += Slot(18f, height, 348f, group.size * 44f, Kind.Row)
            for (item in group) {
                slots[item] = Slot(18f, height, 348f, 44f, Kind.Row)
                height += 44
            }
            height += 8
        }
        tiles(bottom)
        height += 78
    }

    private fun tiles(items: List<PageMenuItem>) {
        if (items.isEmpty()) return
        val wide = items.size <= 2
        val h = if (wide) 48f else 60f
        items.chunked(if (items.size > 4) items.size / 2 else items.size).forEach { line ->
            val step = 356f / line.size
            line.forEachIndexed { index, item ->
                slots[item] = Slot(18 + index * step, height, step - 8, h, if (wide) Kind.Wide else Kind.Small)
            }
            height += h + 8
        }
    }
}

private val layouts = run {
    val top = listOf(DOWNLOADS, EXTENSIONS)
    val rows = listOf(SITE_SETTINGS, DESKTOP_SITE, PAGE_ZOOM, READER, TRANSLATE_PAGE, KEEP_OPEN, SPLIT_VIEW)
    val bottom = listOf(FIND, SHARE, SAVE, PIN)
    listOf(
        MenuLayout(top, rows, bottom),
        MenuLayout(top + listOf(READER, FIND, SEND_TO_DEVICE, HISTORY), emptyList(), listOf(SHARE, SAVE, PIN, PRINT, FORCE_DARK, TAB_GROUP, KEEP_OPEN, SPLIT_VIEW)),
        MenuLayout(top, rows + SEND_TO_DEVICE, bottom),
        MenuLayout(emptyList(), listOf(SPLIT_VIEW, TAB_GROUP, KEEP_OPEN, EXTENSIONS), emptyList()),
        MenuLayout(
            listOf(DOWNLOADS, HISTORY, FIND, EXTENSIONS),
            listOf(SITE_SETTINGS, DESKTOP_SITE, PAGE_ZOOM, KEEP_OPEN, SPLIT_VIEW),
            listOf(SHARE, SAVE, PIN),
        ),
    )
}

private val names = PageMenuNames(SaveKind.PINNED, bookmarks = true, essentials = false)

@Composable
private fun Menu(time: Float, offset: Float = 0f, domain: String = "roomnotes.com") {
    val index = (time / 1.67f).toInt() % layouts.size
    val a = layouts[index]
    val b = layouts[(index + 1) % layouts.size]
    val dt = max(0f, time % 1.67f - 1.05f)
    val p = springStep(dt, .44f, .82f)
    val height = a.height + (b.height - a.height) * p
    Box(Modifier.offset(y = (620 - height + offset).dp).requiredSize(400.dp, height.dp)
        .shadow(12.dp, panel).background(surface).padding(horizontal = 8.dp)) {
        Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(32.dp, 4.dp).background(Color.Gray, CircleShape))
        repeat(max(a.cards.size, b.cards.size)) { i ->
            val from = a.cards.getOrNull(i) ?: b.cards[i]
            val rect = from.mix(b.cards.getOrNull(i) ?: from, p)
            val alpha = when {
                i >= a.cards.size -> (p - .45f) / .45f
                i >= b.cards.size -> 1 - p / .35f
                else -> 1f
            }
            Box(Modifier.offset(rect.x.dp, rect.y.dp).size(rect.w.dp, rect.h.dp)
                .background(Color.Black.copy(alpha = .048f * alpha.coerceIn(0f, 1f)), RoundedCornerShape(26.dp)))
        }
        for (item in PageMenuItem.entries) {
            val from = a.slots[item] ?: b.slots[item] ?: continue
            val to = b.slots[item] ?: from
            val alpha = when {
                item !in a.slots -> (p - .5f) / .45f
                item !in b.slots -> 1 - p / .32f
                else -> 1f
            }
            if (alpha > 0) MenuAction(item, from, to, p, alpha.coerceAtMost(1f))
        }
        Address(domain, Modifier.offset(18.dp, (height - 68).dp))
    }
}

@Composable
private fun MenuAction(item: PageMenuItem, a: Slot, b: Slot, p: Float, alpha: Float) {
    val rect = a.mix(b, p)
    val tile = (if (a.kind == Kind.Row) 0f else 1 - p) + (if (b.kind == Kind.Row) 0f else p)
    Box(Modifier.offset(rect.x.dp, rect.y.dp).requiredSize(rect.w.dp, rect.h.dp).alpha(alpha)
        .clip(RoundedCornerShape(26.dp)).background(Color.Black.copy(alpha = .048f * tile.coerceIn(0f, 1f))),
        contentAlignment = Alignment.Center) {
        MenuFace(item, a.kind, if (a.kind == b.kind) 1f else 1 - (p - .22f) / .36f)
        if (a.kind != b.kind) MenuFace(item, b.kind, (p - .42f) / .36f)
    }
}

@Composable
private fun MenuFace(item: PageMenuItem, kind: Kind, alpha: Float) {
    if (alpha <= 0) return
    val modifier = Modifier.alpha(alpha.coerceAtMost(1f))
    if (kind == Kind.Small) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(names.icon(item), null, Modifier.size(20.dp))
            Text(names.shortName(item), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
    } else {
        Row(modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(names.icon(item), null, Modifier.size(20.dp))
            Text(names.name(item), Modifier.weight(1f), fontSize = 16.sp, maxLines = 1)
            if (item == SITE_SETTINGS) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
            if (item == PAGE_ZOOM) Text("−    100%    +")
        }
    }
}
