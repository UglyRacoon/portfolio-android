package ru.portfolio.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.theme.AppType

@Immutable
data class DonutSlice(val label: String, val value: Double, val color: Color)

/**
 * Кольцевая диаграмма: дуги с небольшим зазором, по центру — подпись и сумма.
 * Сумма считается по положительным значениям; нулевые срезы не рисуются.
 */
@Composable
fun DonutChart(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    diameter: Dp = 210.dp,
    stroke: Dp = 26.dp,
    centerLabel: String? = null,
    centerValue: String? = null,
) {
    val entries = slices.filter { it.value > 0.0 && it.value.isFinite() }
    val total = entries.sumOf { it.value }
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (entries.isEmpty() || total <= 0.0) {
                drawCircle(
                    color = Color(0xFFF0F1F5),
                    radius = (size.minDimension - stroke.toPx()) / 2f,
                    style = Stroke(width = stroke.toPx()),
                )
                return@Canvas
            }
            val ring = size.minDimension - stroke.toPx()
            val radius = ring / 2f
            val gap = 3.2f
            var sweepStart = -90f
            entries.forEach { slice ->
                val sweep = (slice.value / total * 360.0).toFloat()
                drawArc(
                    color = slice.color,
                    startAngle = sweepStart + gap / 2f,
                    sweepAngle = (sweep - gap).coerceAtLeast(0.6f),
                    useCenter = false,
                    topLeft = Offset(
                        (size.width - ring) / 2f,
                        (size.height - ring) / 2f,
                    ),
                    size = Size(ring, ring),
                    style = Stroke(width = stroke.toPx(), cap = StrokeCap.Butt),
                )
                sweepStart += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (centerLabel != null) {
                Text(
                    centerLabel,
                    style = AppType.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (centerValue != null) {
                Text(
                    centerValue,
                    style = AppType.NumberM,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
