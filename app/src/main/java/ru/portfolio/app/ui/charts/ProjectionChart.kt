package ru.portfolio.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

/**
 * Прогноз: линии сценариев (стиль задаётся в ChartSeries), горизонтальная линия цели,
 * подпись «цель» и точки достижения. По умолчанию x — номер года.
 */
@Composable
fun ProjectionChart(
    scenarios: List<ChartSeries>,
    goal: Double?,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    primaryIndex: Int = scenarios.size / 2,
    goalLabel: String = "Цель",
    emptyText: String = "Нет данных",
    xFormatter: (Float) -> String = { it.roundToInt().toString() },
    reachFormatter: (Float) -> String = xFormatter,
    yFormatter: (Double) -> String = { formatCompact(it) },
    valueFormatter: (Double) -> String = { formatMoney(it) },
) {
    val data = remember(scenarios) { scenarios.map { it.prepared() } }
    val bounds = remember(data) { data.bounds() }
    Column(modifier) {
        if (bounds == null) {
            ChartEmptyBox(height, emptyText)
        } else {
            ProjectionBody(
                data, bounds, goal?.takeIf { it.isFinite() }, height,
                primaryIndex.coerceIn(0, data.lastIndex), goalLabel,
                xFormatter, reachFormatter, yFormatter, valueFormatter,
            )
            if (data.size > 1) SeriesLegend(data)
        }
    }
}

@Composable
private fun ProjectionBody(
    data: List<ChartSeries>,
    bounds: DataBounds,
    goal: Double?,
    height: Dp,
    primary: Int,
    goalLabel: String,
    xFormatter: (Float) -> String,
    reachFormatter: (Float) -> String,
    yFormatter: (Double) -> String,
    valueFormatter: (Double) -> String,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.portfolio
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var hoverX by remember { mutableStateOf<Float?>(null) }

    val axis = remember(bounds, goal, yFormatter) {
        val lo = minOf(bounds.yMin, goal ?: bounds.yMin)
        val hi = maxOf(bounds.yMax, goal ?: bounds.yMax)
        measurer.yAxis(niceScale(lo, hi), yFormatter)
    }
    val layout = remember(canvasSize, axis, bounds, xFormatter, density) {
        density.plotLayout(measurer, canvasSize, axis, bounds.xMin, bounds.xMax, xFormatter)
    }
    val reach = remember(data, goal) { data.map { s -> goal?.let { firstReach(s.points, it) } } }
    val description = remember(data) { "Прогноз: " + data.joinToString { it.label } }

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

        if (goal != null) {
            drawLine(scheme.onSurface, Offset(f.left, f.y(goal)), Offset(f.right, f.y(goal)), strokeWidth = 1.dp.toPx(), alpha = 0.7f)
        }

        val order = data.indices.filter { it != primary } + primary
        order.forEach { i ->
            drawSeries(f, data[i], if (i == primary) 2.dp.toPx() else 1.5.dp.toPx())
        }

        if (goal != null) {
            val gy = f.y(goal)
            reach[primary]?.let { rx ->
                val cx = f.x(rx)
                drawLine(
                    data[primary].color, Offset(cx, gy), Offset(cx, f.bottom),
                    strokeWidth = 1.dp.toPx(), alpha = 0.6f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                )
            }
            reach.forEachIndexed { i, rx ->
                if (rx != null) {
                    val c = Offset(f.x(rx), gy)
                    drawCircle(scheme.surface, 5.dp.toPx(), c)
                    drawCircle(data[i].color, 3.5.dp.toPx(), c)
                }
            }
            reach[primary]?.let { rx ->
                val t = measurer.measureLine(reachFormatter(rx))
                val tx = (f.x(rx) - t.size.width / 2f).coerceIn(f.left, maxOf(f.left, f.right - t.size.width))
                var ty = gy + 8.dp.toPx()
                if (ty + t.size.height > f.bottom) ty = gy - 8.dp.toPx() - t.size.height
                drawRect(
                    scheme.surface,
                    Offset(tx - 2.dp.toPx(), ty),
                    Size(t.size.width + 4.dp.toPx(), t.size.height.toFloat()),
                )
                drawText(t, scheme.onSurface, Offset(tx, ty))
            }

            val gl = measurer.measureLine(
                goalLabel.uppercase() + "  " + formatMoney(goal, fractionDigits = 0),
                AppType.Label,
            )
            val lw = gl.size.width + 8.dp.toPx()
            val lh = gl.size.height + 2.dp.toPx()
            var ly = gy - lh - 2.dp.toPx()
            if (ly < f.top) ly = gy + 2.dp.toPx()
            drawRect(scheme.surface, Offset(f.left + 4.dp.toPx(), ly), Size(lw, lh))
            drawText(gl, scheme.onSurface, Offset(f.left + 8.dp.toPx(), ly + 1.dp.toPx()))
        }

        val hit = hoverX?.let { hitTest(data, f.xValue(it)) }
        if (hit != null) {
            drawHover(hit, data, f, measurer, hit.label ?: xFormatter(hit.x), valueFormatter, scheme)
        }
    }
}
