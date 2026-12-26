package de.kjell.zencompanion.ui.browser

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.ui.screens.activity
import org.json.JSONObject
import kotlin.math.hypot

/**
 * A pressed link as a piece of its page: what a preview grows out of, and
 * shrinks back into. All sizes are pixels.
 */
class LinkLift internal constructor(
    /** Where the pictured link leads. */
    internal val url: String,
    /** The link's own lines on [fill], a little wider on every side. */
    val image: Bitmap,
    /** Where [image] sits in the window. */
    val frame: RectF,
    /** The page's colour around the link. */
    val fill: Int,
    /** The window's width at the time: after a rotation the link is elsewhere. */
    val windowWidth: Int,
    /** The raised plate's rows in [image]: it follows the link's text, line by line. */
    internal val rows: List<PlateRow>,
    private val view: LinkLiftView,
) {
    /** The preview's card lies over the raised link: only its empty place stays. */
    internal fun handOver() = view.postDelayed({ view.hidePlate() }, HAND_OVER_MS)

    /** The preview is gone: the page shows its link again. */
    fun release() = view.remove()

    companion object {
        /** The raised link's corner. */
        const val CORNER_DP = 8f

        /** How far the picture reaches past the text; the plate stays inside it. */
        internal const val PADDING_DP = 8f
        private const val HAND_OVER_MS = 70L

        /** How much bigger the raised link is: a few points, whatever its size. */
        fun raisedScale(width: Float, height: Float, density: Float): Float =
            1f + minOf(0.05f, 14f * density / maxOf(width, height, 1f))
    }
}

/**
 * Raises a link off its page while a finger rests on it, before the press is a
 * long one. The preview then grows out of the raised link; a finger that
 * scrolls or lifts first lays it back down. It only watches the touches.
 */
internal class LinkLifter(
    private val page: PageView,
    /**
     * A long press just beside a link, or between two of its lines: the reader
     * means the link, but the engine reports only what is right under the finger.
     */
    private val onPressBeside: (url: String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val density = page.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(page.context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f
    private var startedAt = 0L

    /** Counts touches, so a late answer from the page is dropped. */
    private var press = 0
    private var lift: LinkLift? = null
    private var view: LinkLiftView? = null

    private var raises = false

    /** [enabled] says whether links rise; a press beside one is found either way. */
    fun onTouch(event: MotionEvent, enabled: Boolean) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancel()
                raises = enabled
                startX = event.x
                startY = event.y
                startedAt = SystemClock.uptimeMillis()
                val current = press
                handler.postDelayed({ if (current == press) raise(current) }, REST_MS)
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - startX, event.y - startY) > slop) cancel()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancel()
        }
    }

    /**
     * The press became a long one: the raised link, for the preview of [url]
     * to take over. A picture of another link is dropped.
     */
    fun take(url: String?): LinkLift? {
        val taken = lift?.takeIf { it.url == url }
        if (taken == null) view?.layDown()
        lift = null
        view = null
        press++
        return taken
    }

    fun cancel() {
        press++
        view?.layDown()
        view = null
        lift = null
    }

    private fun raise(current: Int) {
        val script = LINES_SCRIPT
            .replace("PX", (startX / page.width).toString())
            .replace("PY", (startY / page.width).toString())
        page.evaluateJavascript(script) { answer ->
            if (current != press) return@evaluateJavascript
            val found = pressedLinkFrom(answer, page.width.toFloat()) ?: return@evaluateJavascript
            if (found.beside) {
                val left = ViewConfiguration.getLongPressTimeout() + ENGINE_PRESS_MS -
                    (SystemClock.uptimeMillis() - startedAt)
                // Nothing else answered the press by then.
                handler.postDelayed({ if (current == press) onPressBeside(found.url) }, left.coerceAtLeast(0))
            }
            if (raises) capture(current, found)
        }
    }

    private fun capture(current: Int, link: PressedLink) {
        val window = page.context.activity()?.window ?: return
        val visible = RectF(0f, 0f, page.width.toFloat(), page.height.toFloat())
        val lines = link.lines.filter { it.intersect(visible) && it.width() >= 1f && it.height() >= 1f }
        if (lines.isEmpty()) return
        val union = RectF(lines.first())
        lines.forEach { union.union(it) }
        val near = 12 * density
        if (startX < union.left - near || startX > union.right + near ||
            startY < union.top - near || startY > union.bottom + near
        ) {
            return
        }
        val pad = LinkLift.PADDING_DP * density
        union.inset(-pad, -pad)
        if (!union.intersect(visible)) return
        val local = Rect()
        union.roundOut(local)
        local.intersect(0, 0, page.width, page.height)
        val origin = IntArray(2).also(page::getLocationInWindow)
        val source = Rect(local).apply { offset(origin[0], origin[1]) }
        if (source.isEmpty) return
        val picture = Bitmap.createBitmap(source.width(), source.height(), Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(window, source, picture, { result ->
                if (result == PixelCopy.SUCCESS && current == press) {
                    show(link.url, window.decorView.width, picture, local, source, lines)
                }
            }, handler)
        }
    }

    private fun show(url: String, windowWidth: Int, picture: Bitmap, local: Rect, source: Rect, lines: List<RectF>) {
        val host = page.parent as? ViewGroup ?: return
        val edge = edgeColor(picture)
        val fill = edge ?: picture.getPixel(0, 0)
        val own = lines.map { line ->
            RectF(line).apply {
                offset(-local.left.toFloat(), -local.top.toFloat())
                inset(-density, -2 * density)
            }
        }
        if (edge != null) removeTapHighlight(picture, own, edge)
        // Only the link itself: the words before and after it in the same line
        // stay on the page. A photo behind the link stays whole.
        val image = if (edge == null) {
            picture
        } else {
            Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also { target ->
                val canvas = Canvas(target)
                canvas.drawColor(fill)
                val path = Path()
                own.forEach { path.addRect(it, Path.Direction.CW) }
                canvas.clipPath(path)
                canvas.drawBitmap(picture, 0f, 0f, null)
            }
        }
        val rows = plateRows(
            lines.map {
                PlateRow(it.left - local.left, it.top - local.top, it.right - local.left, it.bottom - local.top)
            },
            image.width.toFloat(),
            image.height.toFloat(),
            density,
        )
        val raised = LinkLiftView(page.context, host, image, fill, rows, if (edge == null) emptyList() else own)
        raised.place(page.left + local.left, page.top + local.top)
        view = raised
        lift = LinkLift(url, image, RectF(source), fill, windowWidth, rows, raised)
        val left = ViewConfiguration.getLongPressTimeout() - (SystemClock.uptimeMillis() - startedAt)
        raised.raise(left.coerceIn(100L, 400L))
    }

    private companion object {
        /** How long a finger rests before the link rises: a tap or scroll is over by then. */
        const val REST_MS = 170L

        /** How much later than the long press itself the engine tells of one. */
        const val ENGINE_PRESS_MS = 60L
    }
}

/** One line of a raised link's plate. */
internal data class PlateRow(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** One row per line of text, top to bottom, a little wider than it, inside the picture. */
internal fun plateRows(lines: List<PlateRow>, width: Float, height: Float, density: Float): List<PlateRow> {
    val rows = mutableListOf<PlateRow>()
    for (line in lines.sortedBy { it.top }) {
        val last = rows.lastOrNull()
        if (last != null &&
            minOf(last.bottom, line.bottom) - maxOf(last.top, line.top) > minOf(last.height, line.height) / 2
        ) {
            rows[rows.lastIndex] = PlateRow(
                minOf(last.left, line.left),
                minOf(last.top, line.top),
                maxOf(last.right, line.right),
                maxOf(last.bottom, line.bottom),
            )
        } else {
            rows += line
        }
    }
    return rows.map {
        PlateRow(
            (it.left - 6 * density).coerceAtLeast(0f),
            (it.top - 4 * density).coerceAtLeast(0f),
            (it.right + 6 * density).coerceAtMost(width),
            (it.bottom + 4 * density).coerceAtMost(height),
        )
    }.filter { it.width > 0f && it.height > 0f }
}

/**
 * The rows on their way from the link to the whole card, at [spread] 0 to 1.
 * Each widens to the full width, the first up and the last down.
 */
internal fun spreadRows(rows: List<PlateRow>, width: Float, height: Float, spread: Float): List<PlateRow> =
    rows.mapIndexed { index, row ->
        val top = if (index == 0) 0f else (rows[index - 1].bottom + row.top) / 2
        val bottom = if (index == rows.lastIndex) height else (row.bottom + rows[index + 1].top) / 2
        PlateRow(
            row.left * (1f - spread),
            row.top + (top - row.top) * spread,
            row.right + (width - row.right) * spread,
            row.bottom + (bottom - row.bottom) * spread,
        )
    }

/**
 * The corners of the plate, clockwise: rows that lie under each other are one
 * shape, the others stay apart.
 */
internal fun plateCorners(rows: List<PlateRow>, corner: Float): List<List<Pair<Float, Float>>> {
    val groups = mutableListOf<MutableList<PlateRow>>()
    for (row in rows) {
        val last = groups.lastOrNull()?.last()
        if (last == null || minOf(last.right, row.right) - maxOf(last.left, row.left) <= corner) {
            groups += mutableListOf(row)
        } else {
            groups.last() += row
        }
    }
    return groups.map { group ->
        val right = mutableListOf(group.first().right to group.first().top)
        val left = mutableListOf(group.first().left to group.first().top)
        group.zipWithNext { upper, lower ->
            val seam = (upper.bottom + lower.top) / 2
            right += listOf(upper.right to seam, lower.right to seam)
            left += listOf(upper.left to seam, lower.left to seam)
        }
        right += group.last().right to group.last().bottom
        left += group.last().left to group.last().bottom
        val corners = mutableListOf<Pair<Float, Float>>()
        for (point in right + left.reversed()) {
            val last = corners.lastOrNull()
            if (last == null || hypot(last.first - point.first, last.second - point.second) > 0.5f) corners += point
        }
        corners
    }
}

/** The plate around [rows], with its inner corners round too. */
internal fun platePath(rows: List<PlateRow>, corner: Float): Path {
    val path = Path()
    for (corners in plateCorners(rows, corner)) {
        if (corners.size < 3) continue
        corners.forEachIndexed { index, (x, y) ->
            val before = corners[(index + corners.size - 1) % corners.size]
            val after = corners[(index + 1) % corners.size]
            val toBefore = hypot(before.first - x, before.second - y)
            val toAfter = hypot(after.first - x, after.second - y)
            if (toBefore <= 0f || toAfter <= 0f) return@forEachIndexed
            val radius = minOf(corner, toBefore / 2, toAfter / 2)
            val bx = (before.first - x) / toBefore * radius
            val by = (before.second - y) / toBefore * radius
            val ax = (after.first - x) / toAfter * radius
            val ay = (after.second - y) / toAfter * radius
            if (index == 0) path.moveTo(x + bx, y + by) else path.lineTo(x + bx, y + by)
            // A quarter circle as a curve.
            path.cubicTo(
                x + bx * 0.448f, y + by * 0.448f, x + ax * 0.448f, y + ay * 0.448f, x + ax, y + ay,
            )
        }
        path.close()
    }
    return path
}

/** A link as the page reported it, its lines in the page view's own pixels. */
internal class PressedLink(val url: String, val lines: List<RectF>, val beside: Boolean)

internal fun pressedLinkFrom(answer: String?, pageWidth: Float): PressedLink? = runCatching {
    val found = JSONObject(answer ?: return null)
    val lines = found.getJSONArray("lines")
    PressedLink(found.getString("url"), beside = found.optBoolean("beside"), lines = List(lines.length()) { index ->
        val line = lines.getJSONArray(index)
        val left = line.getDouble(0).toFloat() * pageWidth
        val top = line.getDouble(1).toFloat() * pageWidth
        RectF(
            left,
            top,
            left + line.getDouble(2).toFloat() * pageWidth,
            top + line.getDouble(3).toFloat() * pageWidth,
        )
    })
}.getOrNull()

/**
 * The one colour along a picture's edge, or null when there is none: a photo or
 * a gradient behind the link. Neighbouring words may cross it.
 */
internal fun edgeColor(picture: Bitmap): Int? {
    val counts = HashMap<Int, Int>()
    var total = 0
    fun count(x: Int, y: Int) {
        counts.merge(picture.getPixel(x, y), 1, Int::plus)
        total++
    }
    val right = picture.width - 1
    val bottom = picture.height - 1
    for (x in 0..right step 4) {
        count(x, 0)
        count(x, bottom)
    }
    for (y in 0..bottom step 4) {
        count(0, y)
        count(right, y)
    }
    val most = counts.maxByOrNull { it.value } ?: return null
    return most.key.takeIf { most.value * 2 > total }
}

/**
 * Takes the engine's tap highlight off a picture of a link on the plain colour
 * [fill]. The highlight is one translucent colour over the link's lines, so the
 * colour most of their pixels have says how strong it is.
 */
private fun removeTapHighlight(picture: Bitmap, lines: List<RectF>, fill: Int) {
    val areas = lines.map { line -> Rect().also(line::roundOut) }
        .filter { it.intersect(0, 0, picture.width, picture.height) }
    val counts = HashMap<Int, Int>()
    for (area in areas) {
        for (y in area.top until area.bottom step 3) {
            for (x in area.left until area.right step 3) counts.merge(picture.getPixel(x, y), 1, Int::plus)
        }
    }
    val seen = counts.maxByOrNull { it.value }?.key ?: return
    val strength = tapHighlightStrength(seen, fill) ?: return
    val pixels = IntArray(picture.width * picture.height)
    picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
    val done = BooleanArray(pixels.size)
    for (area in areas) {
        for (y in area.top until area.bottom) {
            for (x in area.left until area.right) {
                val index = y * picture.width + x
                if (done[index]) continue
                done[index] = true
                // The strip around the lines never had the highlight.
                if (pixels[index] != fill) pixels[index] = withoutHighlight(pixels[index], strength)
            }
        }
    }
    picture.setPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
}

/** The engine's own highlight colour; a page can set another, which stays. */
private const val TAP_HIGHLIGHT = 0x33B5E5

private fun channel(color: Int, shift: Int): Float = (color shr shift and 0xFF).toFloat()

/** How much of [TAP_HIGHLIGHT] lies over [fill] to look like [seen]; null when it is something else. */
internal fun tapHighlightStrength(seen: Int, fill: Int): Float? {
    var along = 0f
    var length = 0f
    for (shift in intArrayOf(16, 8, 0)) {
        val span = channel(TAP_HIGHLIGHT, shift) - channel(fill, shift)
        along += (channel(seen, shift) - channel(fill, shift)) * span
        length += span * span
    }
    if (length < 1f) return null
    val strength = along / length
    if (strength < 0.02f || strength > 0.6f) return null
    val matches = intArrayOf(16, 8, 0).all { shift ->
        val expected = channel(fill, shift) + (channel(TAP_HIGHLIGHT, shift) - channel(fill, shift)) * strength
        kotlin.math.abs(expected - channel(seen, shift)) <= 6f
    }
    return strength.takeIf { matches }
}

internal fun withoutHighlight(color: Int, strength: Float): Int {
    var result = 0xFF
    for (shift in intArrayOf(16, 8, 0)) {
        val plain = (channel(color, shift) - channel(TAP_HIGHLIGHT, shift) * strength) / (1f - strength)
        result = (result shl 8) or plain.coerceIn(0f, 255f).toInt()
    }
    return result
}

/**
 * The lifted link over the page: the empty place it left, and the link on a
 * raised plate above it. It lives in the overlay of the page's parent, so it
 * never takes part in layout or touches.
 */
@SuppressLint("ViewConstructor")
internal class LinkLiftView(
    context: Context,
    private val host: ViewGroup,
    private val image: Bitmap,
    fill: Int,
    rows: List<PlateRow>,
    private val gaps: List<RectF>,
) : View(context) {
    private val density = resources.displayMetrics.density
    /** Room around the link for the raised plate and its shadow. */
    private val room = 32 * density
    private val gapPaint = Paint().apply { color = fill }
    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val plate = RectF(0f, 0f, image.width.toFloat(), image.height.toFloat())
    private val plateShape = platePath(rows, LinkLift.CORNER_DP * density)
    private var raised = 0f
    private var showsPlate = true
    private var animator: ValueAnimator? = null

    fun place(x: Int, y: Int) {
        val side = room.toInt()
        layout(x - side, y - side, x + image.width + side, y + image.height + side)
        host.overlay.add(this)
    }

    fun raise(duration: Long) = animateTo(1f, duration) { }

    fun layDown() = animateTo(0f, 180) { remove() }

    fun hidePlate() {
        showsPlate = false
        invalidate()
    }

    fun remove() {
        animator?.cancel()
        host.overlay.remove(this)
    }

    private fun animateTo(target: Float, time: Long, done: () -> Unit) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(raised, target).apply {
            duration = time
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                raised = it.animatedValue as Float
                invalidate()
                if (it.animatedFraction >= 1f) done()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.translate(room.toInt().toFloat(), room.toInt().toFloat())
        gaps.forEach { canvas.drawRect(it, gapPaint) }
        if (!showsPlate) return
        val scale = 1f + (LinkLift.raisedScale(plate.width(), plate.height(), density) - 1f) * raised
        canvas.scale(scale, scale, plate.centerX(), plate.centerY())
        if (raised > 0f) {
            platePaint.setShadowLayer(10 * density, 0f, 5 * density, ((0.3f * raised * 255).toInt() shl 24))
        } else {
            platePaint.clearShadowLayer()
        }
        canvas.drawPath(plateShape, platePaint)
        canvas.clipPath(plateShape)
        canvas.drawBitmap(image, 0f, 0f, imagePaint)
    }
}

/**
 * The lines of the link under a point. The point and the lines are fractions of
 * the visible width, so neither density nor page zoom matters. A link around
 * blocks (a card with a picture) has no useful lines of its own, so the box
 * around its contents counts there. When the point is not on a link, the nearest
 * one within a fingertip's slack counts; never from a word of other text, whose
 * press selects it, nor from a picture or a field, which has a press of its own.
 */
private const val LINES_SCRIPT = """
(function() {
  var v = window.visualViewport;
  var w = v ? v.width : window.innerWidth, ox = v ? v.offsetLeft : 0, oy = v ? v.offsetTop : 0;
  var px = PX * w + ox, py = PY * w + oy;
  var linkAt = function(x, y) {
    var hit = document.elementFromPoint(x, y);
    return hit && hit.closest('a[href]');
  };
  var link = linkAt(px, py), beside = false;
  if (!link) {
    var under = document.elementFromPoint(px, py);
    if (!under || under.isContentEditable ||
        /^(IMG|INPUT|TEXTAREA|SELECT|BUTTON|VIDEO|AUDIO|CANVAS|IFRAME|OBJECT|EMBED)$/.test(under.tagName)) return null;
    beside = true;
    var caret = document.caretPositionFromPoint(px, py);
    var text = caret && caret.offsetNode;
    if (text && text.nodeType === 3) {
      var at = caret.offset, word = document.createRange();
      for (var i = Math.max(0, at - 1); i <= at && i < text.length; i++) {
        word.setStart(text, i);
        word.setEnd(text, i + 1);
        var c = word.getBoundingClientRect();
        if (/\S/.test(text.data[i]) && px >= c.left && px <= c.right && py >= c.top && py <= c.bottom) return null;
      }
    }
    var steps = [[0, -5], [0, 5], [-5, 0], [5, 0], [0, -10], [0, 10], [-10, 0], [10, 0]];
    for (var s = 0; s < steps.length && !link; s++) {
      link = linkAt(px + steps[s][0], py + steps[s][1]);
      if (link) { px += steps[s][0]; py += steps[s][1]; }
    }
  }
  if (!link) return null;
  var box = function(r) { return [r.left, r.top, r.width, r.height]; };
  var seen = function(r) { return r[2] > 0 && r[3] > 0; };
  var holds = function(r) {
    return px >= r[0] - 4 && px <= r[0] + r[2] + 4 && py >= r[1] - 4 && py <= r[1] + r[3] + 4;
  };
  var lines = Array.from(link.getClientRects()).map(box).filter(seen);
  var inner = Array.from(link.querySelectorAll('*')).slice(0, 60)
    .map(function(e) { return box(e.getBoundingClientRect()); }).filter(seen);
  var line = Math.max.apply(null, [0].concat(lines.map(function(r) { return r[3]; })));
  if (inner.length && (!lines.some(holds) || inner.some(function(r) { return r[3] > 2 * line; }))) {
    var l = Infinity, t = Infinity, r = -Infinity, b = -Infinity;
    lines.concat(inner).forEach(function(e) {
      l = Math.min(l, e[0]); t = Math.min(t, e[1]); r = Math.max(r, e[0] + e[2]); b = Math.max(b, e[1] + e[3]);
    });
    lines = [[l, t, r - l, b - t]];
  }
  return { url: link.href, beside: beside, lines: lines.slice(0, 80).map(function(r) {
    return [(r[0] - ox) / w, (r[1] - oy) / w, r[2] / w, r[3] / w];
  }) };
})()
"""
