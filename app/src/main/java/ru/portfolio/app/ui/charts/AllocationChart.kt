package ru.portfolio.app.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

/** Доля портфеля. Если цвет не задан, берётся категориальный цвет по исходному индексу. */
@Immutable
data class AllocationSlice(
    val label: String,
    val value: Double,
    val color: Color = Color.Unspecified,
)

private class AllocEntry(val index: Int, val label: String, val value: Double, val color: Color)

private fun segments(shares: List<Double>, width: Float, gap: Float): List<ClosedFloatingPointRange<Float>> {
    val usable = (width - gap * (shares.size - 1)).coerceAtLeast(0f)
    var x = 0f
    return shares.map { s ->
        val w = (s * usable).toFloat()
        val r = x..(x + w)
        x += w + gap
        r
    }
}

/** Горизонтальная стековая полоса (зазор 1dp) и легенда в две колонки. */
@Composable
fun AllocationChart(
    slices: List<AllocationSlice>,
    modifier: Modifier = Modifier,
    selectedIndex: Int? = null,
    onSelect: ((Int?) -> Unit)? = null,
    barHeight: Dp = 16.dp,
    emptyText: String = "Нет данных",
) {
    val palette = MaterialTheme.portfolio
    val entries = remember(slices, palette) {
        slices.withIndex()
            .filter { it.value.value > 0.0 && it.value.value.isFinite() }
            .map { (i, s) ->
                AllocEntry(i, s.label, s.value, if (s.color == Color.Unspecified) palette.category(i) else s.color)
            }
    }
    if (entries.isEmpty()) {
        ChartEmptyBox(barHeight + 24.dp, emptyText)
        return
    }
    val total = entries.sumOf { it.value }
    val shares = entries.map { it.value / total }

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(RoundedCornerShape(4.dp))
                .pointerInput(entries, onSelect, selectedIndex) {
                    if (onSelect != null) {
                        detectTapGestures { off ->
                            val gap = 1.dp.toPx()
                            val ranges = segments(shares, size.width.toFloat(), gap)
                            val hit = ranges.indexOfFirst { off.x <= it.endInclusive + gap }
                            if (hit >= 0) {
                                val idx = entries[hit].index
                                onSelect(if (idx == selectedIndex) null else idx)
                            }
                        }
                    }
                }
        ) {
            val ranges = segments(shares, size.width, 1.dp.toPx())
            entries.forEachIndexed { i, e ->
                val dim = selectedIndex != null && selectedIndex != e.index
                drawRect(
                    color = e.color.copy(alpha = if (dim) 0.35f else 1f),
                    topLeft = Offset(ranges[i].start, 0f),
                    size = Size(ranges[i].endInclusive - ranges[i].start, size.height),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { e ->
                    LegendItem(e, e.value / total, selectedIndex, onSelect, Modifier.weight(1f))
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LegendItem(
    e: AllocEntry,
    share: Double,
    selected: Int?,
    onSelect: ((Int?) -> Unit)?,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dim = selected != null && selected != e.index
    Row(
        modifier
            .heightIn(min = 24.dp)
            .alpha(if (dim) 0.5f else 1f)
            .then(
                if (onSelect != null) Modifier.clickable(role = Role.Button) {
                    onSelect(if (selected == e.index) null else e.index)
                } else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).background(e.color, RoundedCornerShape(2.dp)))
        Text(
            text = e.label,
            style = AppType.BodyDense,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatPercent(share * 100.0, fractionDigits = 1),
            style = AppType.NumberDense,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
