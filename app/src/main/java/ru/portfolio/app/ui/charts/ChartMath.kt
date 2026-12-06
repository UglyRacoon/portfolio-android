package ru.portfolio.app.ui.charts

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import ru.portfolio.app.ui.components.formatQuantity
import ru.portfolio.app.ui.theme.AppType

/** Точка графика. x — произвольная числовая ось (для дат — epoch day). */
@Immutable
data class ChartPoint(val x: Float, val y: Double, val label: String? = null)

@Immutable
/** Горизонтальная пунктирная линия (например, средняя цена позиции) с подписью справа над линией. */
data class ChartRefLine(val value: Double, val label: String, val color: Color)

data class ChartSeries(
    val label: String,
    val points: List<ChartPoint>,
    val color: Color,
    val dashed: Boolean = false,
    val stepped: Boolean = false,
)

internal val ChartAxisStyle: TextStyle =
    AppType.NumberDense.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal)
internal val ChartTipStyle: TextStyle =
    AppType.NumberDense.copy(fontSize = 12.sp, lineHeight = 16.sp)

// ------------------------------------------------------------ Оси

class NiceScale(val min: Double, val max: Double, val step: Double) {
    val ticks: List<Double> = run {
        val n = Math.round((max - min) / step).toInt().coerceIn(1, 50)
        List(n + 1) { min + it * step }
    }
}

private fun niceNum(range: Double, nearest: Boolean): Double {
    val exp = floor(log10(range))
    val f = range / 10.0.pow(exp)
    val nf = if (nearest) {
        when { f < 1.5 -> 1.0; f < 3.0 -> 2.0; f < 7.0 -> 5.0; else -> 10.0 }
    } else {
        when { f <= 1.0 -> 1.0; f <= 2.0 -> 2.0; f <= 5.0 -> 5.0; else -> 10.0 }
    }
    return nf * 10.0.pow(exp)
}

/** «Красивые» деления оси: шаг 1/2/5 × 10^n, границы кратны шагу. */
fun niceScale(
    dataMin: Double,
    dataMax: Double,
    targetTicks: Int = 5,
    includeZero: Boolean = false,
): NiceScale {
    var lo = if (dataMin.isFinite()) dataMin else 0.0
    var hi = if (dataMax.isFinite()) dataMax else 1.0
    if (lo > hi) { val t = lo; lo = hi; hi = t }
    if (includeZero) { lo = minOf(lo, 0.0); hi = maxOf(hi, 0.0) }
    if (hi - lo < 1e-12) {
        val pad = if (abs(hi) > 1e-12) abs(hi) * 0.1 else 1.0
        lo -= pad; hi += pad
    }
    val step = niceNum(niceNum(hi - lo, false) / (maxOf(targetTicks, 2) - 1), true)
    return NiceScale(floor(lo / step + 1e-9) * step, ceil(hi / step - 1e-9) * step, step)
}

// ------------------------------------------------ Даунсэмплинг (LTTB)

/** Largest-Triangle-Three-Buckets; ожидает точки, отсортированные по x. */
fun downsampleLttb(points: List<ChartPoint>, threshold: Int = 300): List<ChartPoint> {
    val n = points.size
    if (threshold < 3 || n <= threshold) return points
    val out = ArrayList<ChartPoint>(threshold)
    val every = (n - 2).toDouble() / (threshold - 2)
    var a = 0
    out.add(points[0])
    for (i in 0 until threshold - 2) {
        val avgStart = ((i + 1) * every).toInt() + 1
        val avgEnd = (((i + 2) * every).toInt() + 1).coerceAtMost(n)
        var avgX = 0.0
        var avgY = 0.0
        for (j in avgStart until avgEnd) { avgX += points[j].x; avgY += points[j].y }
        val len = (avgEnd - avgStart).coerceAtLeast(1)
        avgX /= len; avgY /= len
        val rs = (i * every).toInt() + 1
        val re = (((i + 1) * every).toInt() + 1).coerceAtMost(n)
        val ax = points[a].x.toDouble()
        val ay = points[a].y
        var best = -1.0
        var next = rs
        for (j in rs until re) {
            val area = abs((ax - avgX) * (points[j].y - ay) - (ax - points[j].x) * (avgY - ay))
            if (area > best) { best = area; next = j }
        }
        out.add(points[next])
        a = next
    }
    out.add(points[n - 1])
    return out
}

/** Чистит NaN/Inf, сортирует по x, прореживает (ступенчатые ряды не трогаем). */
internal fun ChartSeries.prepared(maxPoints: Int = 300): ChartSeries {
    val clean = points.filter { it.x.isFinite() && it.y.isFinite() }.sortedBy { it.x }
    return copy(points = if (stepped) clean else downsampleLttb(clean, maxPoints))
}

internal class DataBounds(val xMin: Float, val xMax: Float, val yMin: Double, val yMax: Double)

internal fun List<ChartSeries>.bounds(): DataBounds? {
    var xMin = Float.POSITIVE_INFINITY
    var xMax = Float.NEGATIVE_INFINITY
    var yMin = Double.POSITIVE_INFINITY
    var yMax = Double.NEGATIVE_INFINITY
    for (s in this) for (p in s.points) {
        if (p.x < xMin) xMin = p.x
        if (p.x > xMax) xMax = p.x
        if (p.y < yMin) yMin = p.y
        if (p.y > yMax) yMax = p.y
    }
    return if (xMin > xMax) null else DataBounds(xMin, xMax, yMin, yMax)
}

// ----------------------------------------------------- Маппинг в пиксели

class ChartMapper(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val xMin: Float, val xMax: Float, val yMin: Double, val yMax: Double,
) {
    val width: Float get() = right - left

    fun x(v: Float): Float =
        if (xMax - xMin <= 0f) (left + right) / 2f
        else left + (v - xMin) / (xMax - xMin) * (right - left)

    fun y(v: Double): Float =
        if (yMax - yMin <= 0.0) (top + bottom) / 2f
        else (bottom - (v - yMin) / (yMax - yMin) * (bottom - top)).toFloat()

    fun xValue(px: Float): Float =
        if (right <= left) xMin
        else xMin + ((px - left) / (right - left)).coerceIn(0f, 1f) * (xMax - xMin)
}

// ------------------------------------------------------ Формат чисел

/** Компактные числа для осей: 1 250 000 -> «1,3 млн», 12 500 -> «12,5 тыс». */
fun formatCompact(value: Double): String {
    if (!value.isFinite()) return "—"
    val a = abs(value)
    return when {
        a >= 1e12 -> formatQuantity(value / 1e12, 1) + "\u00A0трлн"
        a >= 1e9 -> formatQuantity(value / 1e9, 1) + "\u00A0млрд"
        a >= 1e6 -> formatQuantity(value / 1e6, 1) + "\u00A0млн"
        a >= 1e3 -> formatQuantity(value / 1e3, 1) + "\u00A0тыс"
        a >= 100 -> formatQuantity(value, 0)
        a >= 10 -> formatQuantity(value, 1)
        else -> formatQuantity(value, 2)
    }
}

// ------------------------------------------------------ Поиск по x

internal fun List<ChartPoint>.indexOfNearestX(x: Float): Int {
    if (isEmpty()) return -1
    var lo = 0
    var hi = lastIndex
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (this[mid].x < x) lo = mid + 1 else hi = mid
    }
    return if (lo > 0 && abs(this[lo - 1].x - x) <= abs(this[lo].x - x)) lo - 1 else lo
}

internal fun List<ChartPoint>.indexOfLastAtOrBefore(x: Float): Int {
    var lo = 0
    var hi = lastIndex
    var res = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (this[mid].x <= x) { res = mid; lo = mid + 1 } else hi = mid - 1
    }
    return res
}

/** Первое пересечение целевого уровня (линейная интерполяция). */
internal fun firstReach(points: List<ChartPoint>, target: Double): Float? {
    for (i in points.indices) {
        val p = points[i]
        if (p.y >= target) {
            if (i == 0) return p.x
            val q = points[i - 1]
            val t = ((target - q.y) / (p.y - q.y)).toFloat()
            return q.x + (p.x - q.x) * t
        }
    }
    return null
}

internal class HoverEntry(val seriesIndex: Int, val point: ChartPoint)
internal class HoverHit(val x: Float, val label: String?, val entries: List<HoverEntry>)

/** Привязка к ближайшей точке самого длинного ряда и значения остальных рядов в этом x. */
internal fun hitTest(series: List<ChartSeries>, x: Float): HoverHit? {
    val primary = series.filter { it.points.isNotEmpty() }.maxByOrNull { it.points.size } ?: return null
    val anchor = primary.points[primary.points.indexOfNearestX(x)]
    val entries = ArrayList<HoverEntry>()
    series.forEachIndexed { i, s ->
        val pts = s.points
        if (pts.isEmpty()) return@forEachIndexed
        val idx = when {
            s.stepped -> pts.indexOfLastAtOrBefore(anchor.x)
            anchor.x < pts.first().x || anchor.x > pts.last().x -> -1
            else -> pts.indexOfNearestX(anchor.x)
        }
        if (idx >= 0) entries.add(HoverEntry(i, pts[idx]))
    }
    return HoverHit(anchor.x, anchor.label, entries)
}

// -------------------------------------------------------------- Жесты

/** Нажатие/перетаскивание: сообщает x в пикселях, null — отпускание. Вертикальный скролл не блокируется. */
internal fun Modifier.chartHover(key: Any?, onHover: (Float?) -> Unit): Modifier =
    pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            onHover(down.position.x)
            var dx = 0f
            var dy = 0f
            while (true) {
                val event = awaitPointerEvent()
                val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                val d = ch.positionChange()
                dx += d.x
                dy += d.y
                if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) break
                onHover(ch.position.x)
                if (abs(d.x) > abs(d.y)) ch.consume()
            }
            onHover(null)
        }
    }

// ----------------------------------------------------------- Раскладка

internal class AxisLayout(val scale: NiceScale, val labels: List<TextLayoutResult>) {
    val labelWidth: Int = labels.maxOfOrNull { it.size.width } ?: 0
    val labelHeight: Int = labels.maxOfOrNull { it.size.height } ?: 0
}

internal fun TextMeasurer.measureLine(text: String, style: TextStyle = ChartAxisStyle): TextLayoutResult =
    measure(text = text, style = style, softWrap = false, maxLines = 1)

internal fun TextMeasurer.yAxis(scale: NiceScale, format: (Double) -> String): AxisLayout =
    AxisLayout(scale, scale.ticks.map { measureLine(format(it)) })

internal class XLabel(val x: Float, val layout: TextLayoutResult)

internal fun buildXLabels(
    measurer: TextMeasurer,
    xMin: Float,
    xMax: Float,
    plotWidth: Float,
    minGap: Float,
    format: (Float) -> String,
): List<XLabel> {
    if (xMax <= xMin) return listOf(XLabel(xMin, measurer.measureLine(format(xMin))))
    val widest = maxOf(
        measurer.measureLine(format(xMin)).size.width,
        measurer.measureLine(format(xMax)).size.width,
    )
    val n = ((plotWidth + minGap) / (widest + minGap)).toInt().coerceIn(2, 5)
    return List(n) { i ->
        val v = xMin + (xMax - xMin) * i / (n - 1)
        XLabel(v, measurer.measureLine(format(v)))
    }
}

internal class PlotLayout(val frame: ChartMapper, val xLabels: List<XLabel>, val xLabelTop: Float)

internal fun Density.plotLayout(
    measurer: TextMeasurer,
    size: IntSize,
    axis: AxisLayout,
    xMin: Float,
    xMax: Float,
    format: (Float) -> String,
): PlotLayout? {
    if (size.width <= 0 || size.height <= 0) return null
    val left = axis.labelWidth + 10.dp.toPx()
    val right = size.width - 6.dp.toPx()
    val labels = buildXLabels(measurer, xMin, xMax, right - left, 12.dp.toPx(), format)
    val xh = labels.maxOf { it.layout.size.height }
    val top = axis.labelHeight / 2f + 2.dp.toPx()
    val bottom = size.height - xh - 8.dp.toPx()
    val frame = ChartMapper(left, top, right, bottom, xMin, xMax, axis.scale.min, axis.scale.max)
    return PlotLayout(frame, labels, bottom + 8.dp.toPx())
}

// ------------------------------------------------------------ Рисование

internal fun DrawScope.drawYGrid(
    f: ChartMapper,
    axis: AxisLayout,
    grid: Color,
    label: Color,
    gap: Float,
) {
    axis.scale.ticks.forEachIndexed { i, t ->
        val y = f.y(t)
        drawLine(grid, Offset(f.left, y), Offset(f.right, y))
        val l = axis.labels[i]
        drawText(l, label, Offset(f.left - gap - l.size.width, y - l.size.height / 2f))
    }
}

internal fun DrawScope.drawXLabels(
    labels: List<XLabel>,
    f: ChartMapper,
    canvasWidth: Float,
    top: Float,
    color: Color,
) {
    labels.forEach { l ->
        val w = l.layout.size.width
        val x = (f.x(l.x) - w / 2f).coerceIn(0f, maxOf(0f, canvasWidth - w))
        drawText(l.layout, color, Offset(x, top))
    }
}

private fun buildPath(f: ChartMapper, pts: List<ChartPoint>, stepped: Boolean, extendTo: Float?): Path {
    val path = Path()
    pts.forEachIndexed { i, p ->
        val px = f.x(p.x)
        val py = f.y(p.y)
        when {
            i == 0 -> path.moveTo(px, py)
            stepped -> { path.lineTo(px, f.y(pts[i - 1].y)); path.lineTo(px, py) }
            else -> path.lineTo(px, py)
        }
    }
    if (stepped && extendTo != null && pts.isNotEmpty()) path.lineTo(extendTo, f.y(pts.last().y))
    return path
}

internal fun DrawScope.drawSeries(f: ChartMapper, s: ChartSeries, strokeWidth: Float, extendTo: Float? = null) {
    val pts = s.points
    if (pts.isEmpty()) return
    if (pts.size == 1) {
        drawCircle(s.color, strokeWidth * 1.6f, Offset(f.x(pts[0].x), f.y(pts[0].y)))
        return
    }
    drawPath(
        path = buildPath(f, pts, s.stepped, extendTo),
        color = s.color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(strokeWidth * 4f, strokeWidth * 3f)) else null,
        ),
    )
}

/** Плоская заливка под линией (без градиента). */
internal fun DrawScope.drawAreaFill(f: ChartMapper, pts: List<ChartPoint>, color: Color) {
    if (pts.size < 2) return
    val path = buildPath(f, pts, false, null)
    path.lineTo(f.x(pts.last().x), f.bottom)
    path.lineTo(f.x(pts.first().x), f.bottom)
    path.close()
    drawPath(path, color)
}

internal class TooltipRow(val color: Color, val label: TextLayoutResult, val value: TextLayoutResult)

internal fun DrawScope.drawChartTooltip(
    title: TextLayoutResult?,
    rows: List<TooltipRow>,
    anchorX: Float,
    bounds: Rect,
    background: Color,
    border: Color,
    textColor: Color,
    mutedColor: Color,
) {
    val pad = 8.dp.toPx()
    val gap = 12.dp.toPx()
    val sw = 8.dp.toPx()
    val swGap = 6.dp.toPx()
    val rowGap = 2.dp.toPx()
    var cw = title?.size?.width?.toFloat() ?: 0f
    var ch = title?.size?.height?.toFloat() ?: 0f
    rows.forEachIndexed { i, r ->
        cw = maxOf(cw, sw + swGap + r.label.size.width + gap + r.value.size.width)
        ch += maxOf(r.label.size.height, r.value.size.height) + if (i > 0 || title != null) rowGap else 0f
    }
    val w = cw + pad * 2
    val h = ch + pad * 2
    var left = anchorX + 12.dp.toPx()
    if (left + w > bounds.right) left = anchorX - 12.dp.toPx() - w
    left = left.coerceIn(bounds.left, maxOf(bounds.left, bounds.right - w))
    val top = bounds.top + 4.dp.toPx()
    val radius = CornerRadius(6.dp.toPx())
    drawRoundRect(background, Offset(left, top), Size(w, h), radius)
    drawRoundRect(border, Offset(left, top), Size(w, h), radius, style = Stroke(Stroke.HairlineWidth))
    var y = top + pad
    if (title != null) {
        drawText(title, mutedColor, Offset(left + pad, y))
        y += title.size.height + rowGap
    }
    rows.forEach { r ->
        val rh = maxOf(r.label.size.height, r.value.size.height).toFloat()
        val cy = y + rh / 2f
        drawLine(r.color, Offset(left + pad, cy), Offset(left + pad + sw, cy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawText(r.label, mutedColor, Offset(left + pad + sw + swGap, y + (rh - r.label.size.height) / 2f))
        drawText(r.value, textColor, Offset(left + w - pad - r.value.size.width, y + (rh - r.value.size.height) / 2f))
        y += rh + rowGap
    }
}

/** Перекрестие, точки на рядах и подсказка. */
internal fun DrawScope.drawHover(
    hit: HoverHit,
    data: List<ChartSeries>,
    f: ChartMapper,
    measurer: TextMeasurer,
    title: String,
    valueFormatter: (Double) -> String,
    scheme: ColorScheme,
) {
    val cx = f.x(hit.x)
    drawLine(scheme.onSurfaceVariant, Offset(cx, f.top), Offset(cx, f.bottom), strokeWidth = 1.dp.toPx(), alpha = 0.6f)
    hit.entries.forEach { e ->
        val c = Offset(cx, f.y(e.point.y))
        drawCircle(scheme.surface, 5.dp.toPx(), c)
        drawCircle(data[e.seriesIndex].color, 3.5.dp.toPx(), c)
    }
    val rows = hit.entries.map { e ->
        val s = data[e.seriesIndex]
        TooltipRow(
            s.color,
            measurer.measureLine(s.label, ChartTipStyle),
            measurer.measureLine(valueFormatter(e.point.y), ChartTipStyle),
        )
    }
    drawChartTooltip(
        measurer.measureLine(title), rows, cx,
        Rect(f.left, f.top, f.right, f.bottom),
        scheme.surface, scheme.outline, scheme.onSurface, scheme.onSurfaceVariant,
    )
}

/** Пунктирная горизонтальная линия по значению оси Y; подпись выровнена по правому краю над линией. */
internal fun DrawScope.drawReferenceLine(f: ChartMapper, line: ChartRefLine, measurer: TextMeasurer) {
    val y = f.y(line.value)
    if (!y.isFinite() || y < f.top || y > f.bottom) return
    val w = 1.dp.toPx()
    drawLine(
        line.color,
        Offset(f.left, y),
        Offset(f.right, y),
        strokeWidth = w,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 6f, w * 4f)),
    )
    val t = measurer.measureLine(line.label)
    drawText(t, line.color, Offset(f.right - t.size.width, y - t.size.height - 2.dp.toPx()))
}
