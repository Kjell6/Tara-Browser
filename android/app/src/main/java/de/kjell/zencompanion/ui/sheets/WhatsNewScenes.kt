package de.kjell.zencompanion.ui.sheets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.*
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
        WhatsNewScene.Extensions -> 9.1f to 4f
    }
    var time by remember(scene, isPlaying) { mutableFloatStateOf(still) }
    LaunchedEffect(scene, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale == 0f) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = ((it - start) / 1e9 / scale % duration).toFloat() }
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
                        Site(Page.Article)
                        Dim(0.22f)
                        Menu(time)
                    }
                    WhatsNewScene.Extensions -> Extensions(frame)
                }
            }
        }
    }
}

private class Frame(val t: Float) {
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

@Composable
private fun Pane(page: Page, h: Float, y: Float, radius: Float, opacity: Float = 1f) {
    Box(Modifier.offset(y = y.dp).requiredSize(400.dp, max(1f, h).dp).alpha(opacity).clip(RoundedCornerShape(radius.dp))) {
        Site(page, Modifier.wrapContentSize(Alignment.TopStart, unbounded = true))
    }
}

@Composable
private fun Split(frame: Frame) = with(frame) {
    val open = progress(1.36f, 1.76f)
    val pick = progress(3.34f, 3.66f)
    val drag = 116 * progress(4.18f, 4.62f) - 242 * progress(4.7f, 5.14f) + 126 * progress(5.22f, 5.66f)
    val swap = progress(6.32f, 6.78f)
    val close = progress(8f, 8.36f)
    val top = (620 - 341 * open + drag - 204 * progress(7.36f, 8f)) * (1 - close)
    val gap = 14 * open * (1 - close)
    val bottom = 620 - top - gap
    val radius = 30 * open * (1 - close)
    val menu = progress(.46f, .78f) - progress(1.32f, 1.6f)
    Dim(1f)
    Pane(Page.Article, top + (bottom - top) * swap, (top + gap) * swap, radius)
    if (pick < 1) {
        Column(
            Modifier.offset(y = (620 - bottom + 330 * pick).dp).requiredSize(400.dp, 328.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.offset(x = (-30 + 37 * progress(2f, 2.55f)).dp).requiredWidth(400.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(Page.Guide, Page.Table, Page.Collection).forEach {
                    Image(painterResource(it.image), null, Modifier.size(124.dp, 192.dp).clip(RoundedCornerShape(18.dp)))
                }
            }
            Text("Choose a tab", color = Color.White, modifier = Modifier.padding(top = 18.dp))
        }
    }
    if (pick > 0) Pane(Page.Table, bottom + (top - bottom) * swap, (top + gap) * (1 - swap) + 330 * (1 - pick), radius, 1 - close)
    Box(Modifier.offset(176.dp, (top + gap / 2 - 2.5f).dp).size(48.dp, 5.dp).alpha(open - close).background(Color.White, CircleShape))
    ChromeMock(listOf(if (swap < .5f) "roomnotes.com" else "underwood.shop"), 0f, 0f, Modifier.alpha(1 - open + pick))
    if (menu > 0) {
        Dim(.22f * menu)
        Menu(0f, 590 * (1 - menu))
    }
    finger(355f, 578f, .3f, .46f)
    finger(165f, 612 - layouts.first().slots.getValue(SPLIT_VIEW).y, 1.02f, 1.21f)
    finger(130 + 100 * progress(2f, 2.55f), 420f, 2f, 2.55f)
    finger(207f, 420f, 3.12f, 3.32f)
    finger(200f, top + 7, 4.16f, 5.7f)
    finger(200f, 286f, 6.03f, 6.07f)
    finger(200f, 286f, 6.26f, 6.3f)
    finger(200f, top + 7, 7.36f, 7.96f)
}

@Composable
private fun Tab(page: Page, x: Float, y: Float = 298f, w: Float = 275f, h: Float = 396f, angle: Float = 0f, label: Float = 1f) {
    Box(Modifier.offset((x - w / 2).dp, (y - h / 2).dp).requiredSize(w.dp, h.dp).rotate(angle)) {
        Image(
            painterResource(page.image), null, Modifier.fillMaxSize().shadow(8.dp, RoundedCornerShape((w * .09f).dp)),
            alignment = Alignment.TopCenter, contentScale = ContentScale.FillWidth,
        )
        Text(page.title, Modifier.offset(12.dp, (-26).dp).alpha(label), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

private val tabs = listOf(Page.Rumlune, Page.Table, Page.Avenhus, Page.Article)

@Composable
private fun Deck(grid: Float) {
    tabs.forEachIndexed { i, page ->
        val x = 200 - 99 * (1 - 2.39f.pow(i - 3))
        val gx = 109.5f + 181 * (i % 2)
        val gy = 178f + 244 * (i / 2)
        Tab(page, x + (gx - x) * grid, 298 + (gy - 298) * grid, 275 - 112 * grid, 396 - 192 * grid, label = if (i == 3) 1f else grid)
    }
    ChromeMock(emptyList(), 0f, 1f, Modifier)
}

@Composable
private fun Views(frame: Frame) = with(frame) {
    val grid = progress(.26f, .88f) - progress(1.58f, 2.17f)
    val spread = 75 - 41 * grid
    Deck(grid)
    for (sign in listOf(-1, 1)) {
        val x = 200 + spread * sign
        val y = 300 + .65f * spread * sign
        finger(x, y, .25f, .65f)
        finger(x, y, 1.56f, 2.09f)
    }
}

@Composable
private fun Groups(frame: Frame) = with(frame) {
    val focus = progress(.45f, 1.1f) - progress(6.32f, 6.92f)
    val open = progress(2.18f, 2.66f) - progress(4.82f, 5.5f)
    val swipe = progress(3.45f, 4.1f)
    val center = 465 - 265 * focus
    ChromeMock(emptyList(), 0f, 1f, Modifier)
    Box(Modifier.fillMaxSize().alpha(1 - open)) {
        Tab(Page.Article, 120 - 65 * focus, label = 0f)
        Tab(Page.Guide, 230 - 145 * focus, label = 1 - focus)
    }
    Text("Underwood", Modifier.offset((center - 55).dp, (57 - 25 * open).dp).alpha(focus), fontWeight = FontWeight.Bold)
    listOf(Page.Collection, Page.Shelf, Page.Table).forEachIndexed { i, page ->
        val depth = 2f - i
        val folded = center + (1 - depth) * 13
        val expanded = 200 - min(105f, max(0f, depth - swipe) * 84) + max(0f, swipe - depth) * 235
        Tab(page, folded + (expanded - folded) * open, w = 228 + 47 * open, h = 348 + 48 * open,
            angle = (1 - depth) * 3.4f * (1 - open), label = open * max(0f, 1 - abs(depth - swipe)))
    }
    finger(310 - 210 * progress(.45f, 1.1f), 300f, .4f, 1.1f)
    finger(200f, 298f, 2f, 2.2f)
    finger(100 + 200 * swipe, 300f, 3.4f, 4.1f)
    finger(16 + 220 * progress(4.82f, 5.5f), 300f, 4.82f, 5.5f)
    finger(100 + 210 * progress(6.32f, 6.92f), 300f, 6.32f, 6.92f)
}

private val panel = RoundedCornerShape(40.dp)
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
    val sheet = progress(.8f, 1.51f) - progress(5.34f, 5.68f)
    val scroll = progress(3.72f, 4.18f)
    val reach = progress(4.62f, 4.92f)
    Box(Modifier.fillMaxSize().offset(x = (400 * (1 - app)).dp).clipToBounds()) {
        Deck(0f)
        Dim(.26f * sheet)
        Box(Modifier.offset(8.dp, (48 + 580 * (1 - sheet)).dp).requiredSize(384.dp, 564.dp).shadow(12.dp, panel).background(surface)) {
            Image(painterResource(Page.Article.image), null, Modifier.offset(y = (16 - 118 * scroll).dp).requiredSize(384.dp, 595.dp))
            Box(Modifier.offset(174.dp, 7.dp).size(36.dp, 5.dp).background(Color.Gray, CircleShape))
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Address("roomnotes.com/calmer-living")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Close, null, Modifier.size(48.dp).background(Color.White, CircleShape).padding(12.dp))
                    Text("Keep tab", Modifier.background(Color.White, CircleShape).padding(horizontal = 32.dp, vertical = 12.dp))
                    Icon(Icons.Outlined.MoreVert, null, Modifier.size(48.dp).background(Color.White, CircleShape).padding(12.dp))
                }
            }
        }
        finger(210f, 348 - 118 * scroll, 3.72f, 4.18f)
        finger(224 - 174 * reach, 420 + 150 * reach, 4.75f, 5.19f)
    }
    Box(Modifier.fillMaxSize().offset(x = (-400 * app).dp).background(Color.White)) {
        RoomNotesMail(t in .5f.. .66f)
        finger(164f, 348f, .42f, .72f)
    }
}

@Composable
private fun Extensions(frame: Frame) = with(frame) {
    val menu = progress(.58f, .94f) - progress(1.66f, 1.92f)
    val list = progress(1.9f, 2.22f) - progress(2.74f, 3.02f)
    val popup = progress(2.92f, 3.3f) - progress(5.78f, 6.14f)
    val discount = progress(6.46f, 6.92f) - progress(8.7f, 9.1f)
    val flash = progress(6.46f, 6.62f) - progress(7f, 7.44f)
    Site(Page.Offer)
    Box(
        Modifier.offset(308.dp, 315.dp).size(72.dp, 32.dp).scale(1 + .15f * flash)
            .background(Color(0xFFC4552D).copy(alpha = flash), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("€${(740 - 74 * discount).roundToInt()}", color = if (flash > .4f) Color.White else Color.Black, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
    Box(Modifier.offset(22.dp, 379.dp).size(356.dp, 40.dp).alpha(discount).background(Color(0xFF245740), CircleShape), contentAlignment = Alignment.Center) {
        Text("SORA10 applied · you save €74", color = Color.White, fontWeight = FontWeight.Bold)
    }
    ChromeMock(listOf("underwood.shop"), 0f, 0f, Modifier)
    Dim(.28f * maxOf(menu, list, popup))
    if (menu > 0) Menu(0f, 590 * (1 - menu), "underwood.shop")
    if (list > 0) ExtensionList(338 + 310 * (1 - list))
    if (popup > 0) Coupon(176 + 470 * (1 - popup), t >= 5.38f)
    finger(355f, 578f, .34f, .5f)
    finger(288f, 602 - layouts.first().slots.getValue(EXTENSIONS).y, 1.45f, 1.62f)
    finger(160f, 438f, 2.46f, 2.68f)
    finger(200f, 550f, 5.28f, 5.44f, dark = true)
}

@Composable
private fun ExtensionList(y: Float) {
    Column(
        Modifier.offset(8.dp, y.dp).size(384.dp, 274.dp).background(surface, panel).padding(18.dp),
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
                    Image(painterResource(icon), null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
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
        Modifier.offset(8.dp, y.dp).size(384.dp, 436.dp).background(Color(0xFFFAF5ED), panel).padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Box(Modifier.size(36.dp, 5.dp).background(Color.LightGray, CircleShape))
        Text("Coupon Finder", fontWeight = FontWeight.Bold)
        Image(painterResource(R.drawable.news_coupon), null, Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)))
        Text("Code found", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text("10% off your order at underwood.shop", fontSize = 16.sp)
        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp)).padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("SORA10", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Saves €74 on your order", fontSize = 14.sp)
            }
            Text("10% off", color = Color(0xFFB34319))
        }
        Box(Modifier.fillMaxWidth().height(54.dp).background(Color(0xFF2E5442), CircleShape), contentAlignment = Alignment.Center) {
            Text(if (applied) "Applied" else "Apply code", color = Color.White)
        }
    }
}

// Slots are measured up from the bottom so the address bar stays anchored.
private data class Slot(val x: Float, val y: Float, val tile: Boolean)
private class MenuLayout(top: List<PageMenuItem>, rows: List<PageMenuItem>, bottom: List<PageMenuItem>) {
    val slots = mutableMapOf<PageMenuItem, Slot>()
    var height = 72f
        private set

    init {
        tiles(bottom)
        for (item in rows.reversed()) {
            slots[item] = Slot(34f, height + 21, false)
            height += 42
        }
        tiles(top)
        height += 16
    }

    private fun tiles(items: List<PageMenuItem>) {
        items.chunked(4).forEach { line ->
            line.forEachIndexed { index, item -> slots[item] = Slot(16 + (index + .5f) * 352 / line.size, height + 36, true) }
            height += 72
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
        MenuLayout(top, rows.take(5) + listOf(SEND_TO_DEVICE, HISTORY), bottom),
    )
}

private val names = PageMenuNames(SaveKind.PINNED, bookmarks = true, essentials = false)

@Composable
private fun Menu(time: Float, offset: Float = 0f, domain: String = "roomnotes.com") {
    val index = (time / 1.67f).toInt() % layouts.size
    val a = layouts[index]
    val b = layouts[(index + 1) % layouts.size]
    val dt = max(0f, time % 1.67f - 1.05f)
    val p = 1 - exp(-10 * dt) * (cos(13 * dt) + 10f / 13 * sin(13 * dt))
    val height = a.height + (b.height - a.height) * p
    Box(Modifier.offset(8.dp, (612 - height + offset).dp).requiredSize(384.dp, height.dp).shadow(12.dp, panel).background(surface)) {
        for (item in PageMenuItem.entries) {
            val from = a.slots[item] ?: b.slots[item] ?: continue
            val to = b.slots[item] ?: from
            val alpha = when {
                item !in a.slots -> 2 * p - 1
                item !in b.slots -> 1 - 3 * p
                else -> 1f
            }
            if (alpha > 0) MenuAction(item, from, to, p, height, alpha.coerceAtMost(1f))
        }
        Address(domain, Modifier.offset(18.dp, (height - 61).dp))
    }
}

@Composable
private fun MenuAction(item: PageMenuItem, a: Slot, b: Slot, p: Float, height: Float, alpha: Float) {
    val tile = (if (a.tile) 1 - p else 0f) + (if (b.tile) p else 0f)
    val x = a.x + (b.x - a.x) * p
    val y = height - a.y - (b.y - a.y) * p
    val w = 350 - 268 * tile
    val h = 41 + 24 * tile
    Box(Modifier.offset((192 + (x - 192) * tile - w / 2).dp, (y - h / 2).dp).requiredSize(w.dp, h.dp)
        .background(Color.White.copy(alpha = alpha), RoundedCornerShape(16.dp)))
    Icon(names.icon(item), null, Modifier.offset((x - 10).dp, (y - 10 * tile - 10).dp).size(20.dp).alpha(alpha))
    if (tile < 1) Text(names.name(item), Modifier.offset(58.dp, (y - 12).dp).alpha((alpha * (1 - tile)).coerceIn(0f, 1f)), fontSize = 16.sp, maxLines = 1)
    if (tile > 0) Box(Modifier.offset((x - 41).dp, (y + 3).dp).size(82.dp, 24.dp).alpha((alpha * tile).coerceIn(0f, 1f)), contentAlignment = Alignment.Center) {
        Text(names.shortName(item), fontSize = 12.sp, maxLines = 1)
    }
}
