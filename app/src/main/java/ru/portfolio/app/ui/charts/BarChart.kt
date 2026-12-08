package ru.portfolio.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

/** Столбец: факт рисуется заливкой, прогноз — штриховкой. */
@Immutable
data class BarItem(
    val label: String, val value: Double, val forecast: Boolean = false,
    val receivedValue: Double? = null, val forecastValue: Double? = null,
)

@Composable
fun BarChart(
    items: List<BarItem>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    emptyText: String = "Нет данных",
    yFormatter: (Double) -> String = { formatCompact(it) },
    valueFormatter: (Double) -> String = { formatMoney(it) },
    receivedColor: Color = color,
    forecastColor: Color = MaterialTheme.portfolio.categorical[1],
) {
    Column(modifier) {
        if (items.isEmpty()) {
            ChartEmptyBox(height, emptyText)
        } else {
            BarChartBody(items, height, color, yFormatter, valueFormatter, receivedColor, forecastColor)
            if (items.any { it.forecastValue != null || it.forecast }) {
                if (items.any { it.receivedValue != null || it.forecastValue != null }) SplitLegend(receivedColor, forecastColor)
                else BarLegend(color)
            }
        }
    }
}

private class BarLayout(
    val frame: ChartMapper,
    val slot: Float,
    val barWidth: Float,
    val labelStep: Int,
    val labelTop: Float,
)

@Composable
private fun BarChartBody(
    items: List<BarItem>,
    height: Dp,
    color: Color,
    yFormatter: (Double) -> String,
    valueFormatter: (Double) -> String,
    receivedColor: Color,
    forecastColor: Color,
) {
    val scheme = MaterialTheme.colorScheme
    val grid = MaterialTheme.portfolio.chartGrid
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selected by remember { mutableStateOf<Int?>(null) }

    val axis = remember(items, yFormatter) {
        val maxV = items.maxOf { maxOf(it.value, it.receivedValue ?: 0.0, it.forecastValue ?: 0.0) }.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        measurer.yAxis(niceScale(0.0, maxV, 4, includeZero = true), yFormatter)
    }
    val monthLabels = remember(items) { items.map { measurer.measureLine(it.label) } }
    val layout = remember(canvasSize, axis, monthLabels, density) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) null
        else with(density) {
            val left = axis.labelWidth + 10.dp.toPx()
            val right = canvasSize.width - 4.dp.toPx()
            val n = items.size
            val slot = (right - left) / n
            val bottom = canvasSize.height - monthLabels.maxOf { it.size.height } - 8.dp.toPx()
            val top = axis.labelHeight / 2f + 2.dp.toPx()
            val widest = monthLabels.maxOf { it.size.width }
            BarLayout(
                frame = ChartMapper(left, top, right, bottom, 0f, n.toFloat(), axis.scale.min, axis.scale.max),
                slot = slot,
                barWidth = (slot * 0.62f).coerceIn(2.dp.toPx(), 28.dp.toPx()),
                labelStep = ceil((widest + 6.dp.toPx()) / slot).toInt().coerceAtLeast(1),
                labelTop = bottom + 8.dp.toPx(),
            )
        }
    }
    val description = remember(items) { "Столбчатый график: ${items.size} периодов" }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .onSizeChanged { canvasSize = it }
            .semantics { contentDescription = description }
            .then(
                if (layout != null) Modifier.chartHover(layout) { hx ->
                    selected = hx?.let {
                        ((it - layout.frame.left) / layout.slot).toInt().coerceIn(0, items.lastIndex)
                    }
                } else Modifier
            )
    ) {
        val l = layout ?: return@Canvas
        val f = l.frame
        val muted = scheme.onSurfaceVariant
        drawYGrid(f, axis, grid, muted, 6.dp.toPx())
        drawLine(scheme.outline, Offset(f.left, f.bottom), Offset(f.right, f.bottom))

        val sel = selected
        items.forEachIndexed { i, item ->
            val v = maxOf(item.value, 0.0)
            if (v > 0.0 && v.isFinite()) {
                val cx = f.x(i + 0.5f)
                val split = item.receivedValue != null || item.forecastValue != null
                val bars = if (split) listOf(
                    item.receivedValue.orZero() to receivedColor,
                    item.forecastValue.orZero() to forecastColor,
                ) else listOf(v to color)
                val width = if (split) l.barWidth * 0.48f else l.barWidth
                bars.forEachIndexed { bi, (barValue, barColor) ->
                    if (barValue > 0.0 && barValue.isFinite()) {
                        val x0 = cx + (if (split) (bi - 0.5f) * width else 0f) - width / 2f
                        val top = f.y(barValue)
                        val rect = Size(width, maxOf(f.bottom - top, 1f))
                        val c = barColor.copy(alpha = if (sel == null || sel == i) 1f else 0.45f)
                        if (!split && item.forecast) drawHatchedRect(Offset(x0, top), rect, c) else drawRect(c, Offset(x0, top), rect)
                    }
                }
            }
            if (i % l.labelStep == 0) {
                val t = monthLabels[i]
                val x = (f.x(i + 0.5f) - t.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - t.size.width))
                drawText(t, muted, Offset(x, l.labelTop))
            }
        }

        if (sel != null) {
            val item = items[sel]
            val rows = if (item.receivedValue != null || item.forecastValue != null) listOf(
                TooltipRow(receivedColor, measurer.measureLine("Получено", ChartTipStyle), measurer.measureLine(valueFormatter(item.receivedValue.orZero()), ChartTipStyle)),
                TooltipRow(forecastColor, measurer.measureLine("Прогноз", ChartTipStyle), measurer.measureLine(valueFormatter(item.forecastValue.orZero()), ChartTipStyle)),
            ) else listOf(TooltipRow(color,
                measurer.measureLine(if (item.forecast) "Прогноз" else "Факт", ChartTipStyle),
                measurer.measureLine(valueFormatter(item.value), ChartTipStyle)))
            drawChartTooltip(
                measurer.measureLine(item.label), rows, f.x(sel + 0.5f),
                Rect(f.left, f.top, f.right, f.bottom),
                scheme.surface, scheme.outline, scheme.onSurface, muted,
            )
        }
    }
}

/** Прямоугольник со штриховкой под 45° и контуром. */
internal fun DrawScope.drawHatchedRect(topLeft: Offset, rectSize: Size, color: Color) {
    val stroke = 1.dp.toPx()
    val step = 4.dp.toPx()
    clipRect(topLeft.x, topLeft.y, topLeft.x + rectSize.width, topLeft.y + rectSize.height) {
        var o = -rectSize.height
        while (o < rectSize.width) {
            drawLine(
                color,
                Offset(topLeft.x + o, topLeft.y + rectSize.height),
                Offset(topLeft.x + o + rectSize.height, topLeft.y),
                strokeWidth = stroke,
            )
            o += step
        }
    }
    drawRect(color, topLeft, rectSize, style = Stroke(stroke))
}

@Composable
private fun BarLegend(color: Color) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("Факт" to false, "Прогноз" to true).forEach { (text, hatched) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(Modifier.size(10.dp)) {
                    if (hatched) drawHatchedRect(Offset.Zero, size, color) else drawRect(color)
                }
                Text(text, style = AppType.BodyDense, color = muted)
            }
        }
    }
}

private fun Double?.orZero(): Double = this ?: 0.0

@Composable
private fun SplitLegend(received: Color, forecast: Color) {
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("Получено" to received, "Прогноз" to forecast).forEach { (label, tint) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(10.dp)) { drawRect(tint) }
                Text(label, style = AppType.BodyDense, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
