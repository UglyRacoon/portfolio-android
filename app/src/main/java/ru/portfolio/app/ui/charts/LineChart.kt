package ru.portfolio.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

/**
 * Линейный график с несколькими рядами. Первый ряд — основной (заливка, толстая линия).
 * x по умолчанию — epoch day. Нажатие и перетаскивание показывают перекрестие с подсказкой.
 */
@Composable
fun LineChart(
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    fillFirst: Boolean = true,
    showLegend: Boolean = true,
    emptyText: String = "Нет данных",
    xFormatter: (Float) -> String = { formatDate(LocalDate.ofEpochDay(it.toLong())) },
    yFormatter: (Double) -> String = { formatCompact(it) },
    valueFormatter: (Double) -> String = { formatMoney(it) },
    refLine: ChartRefLine? = null,
) {
    val data = remember(series) { series.map { it.prepared() } }
    // Опорная линия входит в диапазон Y, чтобы всегда была видна
    val bounds = remember(data, refLine) {
        data.bounds()?.let { b ->
            refLine?.let { r -> DataBounds(b.xMin, b.xMax, minOf(b.yMin, r.value), maxOf(b.yMax, r.value)) } ?: b
        }
    }
    Column(modifier) {
        if (bounds == null) {
            ChartEmptyBox(height, emptyText)
        } else {
            LineChartBody(data, bounds, height, fillFirst, xFormatter, yFormatter, valueFormatter, refLine)
            if (showLegend && data.size > 1) SeriesLegend(data)
        }
    }
}

@Composable
private fun LineChartBody(
    data: List<ChartSeries>,
    bounds: DataBounds,
    height: Dp,
    fillFirst: Boolean,
    xFormatter: (Float) -> String,
    yFormatter: (Double) -> String,
    valueFormatter: (Double) -> String,
    refLine: ChartRefLine?,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.portfolio
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var hoverX by remember { mutableStateOf<Float?>(null) }

    val axis = remember(bounds, yFormatter) {
        measurer.yAxis(niceScale(bounds.yMin, bounds.yMax), yFormatter)
    }
    val layout = remember(canvasSize, axis, bounds, xFormatter, density) {
        density.plotLayout(measurer, canvasSize, axis, bounds.xMin, bounds.xMax, xFormatter)
    }
    val description = remember(data) { "График: " + data.joinToString { it.label } }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .onSizeChanged { canvasSize = it }
            .semantics { contentDescription = description }
            .then(if (layout != null) Modifier.chartHover(layout) { hoverX = it } else Modifier)
    ) {
        val l = layout ?: return@Canvas
        val f = l.frame
        val muted = scheme.onSurfaceVariant
        drawYGrid(f, axis, extra.chartGrid, muted, 6.dp.toPx())
        drawLine(scheme.outline, Offset(f.left, f.bottom), Offset(f.right, f.bottom))
        drawXLabels(l.xLabels, f, size.width, l.xLabelTop, muted)

        val main = data[0]
        if (fillFirst && !main.stepped && !main.dashed && main.points.size > 1) {
            drawAreaFill(f, main.points, main.color.copy(alpha = 0.12f))
        }
        for (i in data.indices.reversed()) {
            val w = if (i == 0) 2.dp.toPx() else 1.5.dp.toPx()
            drawSeries(f, data[i], w, f.right)
        }
        refLine?.let { drawReferenceLine(f, it, measurer) }

        val hit = hoverX?.let { hitTest(data, f.xValue(it)) }
        if (hit != null) {
            drawHover(hit, data, f, measurer, hit.label ?: xFormatter(hit.x), valueFormatter, scheme)
        }
    }
}

@Composable
internal fun ChartEmptyBox(height: Dp, text: String) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        Text(text, style = AppType.BodyDense, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Легенда рядов: короткая линия (пунктирная для dashed) и подпись. */
@Composable
internal fun SeriesLegend(series: List<ChartSeries>, modifier: Modifier = Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        series.forEach { s ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(Modifier.size(width = 14.dp, height = 8.dp)) {
                    val w = 2.dp.toPx()
                    val y = size.height / 2f
                    drawLine(
                        s.color, Offset(0f, y), Offset(size.width, y), strokeWidth = w,
                        pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(w * 2.5f, w * 2f)) else null,
                    )
                }
                Text(s.label, style = AppType.BodyDense, color = muted, maxLines = 1)
            }
        }
    }
}
