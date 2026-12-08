package ru.portfolio.app.ui.instrument

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.portfolio.app.domain.model.AssetRow
import ru.portfolio.app.ui.charts.BarChart
import ru.portfolio.app.ui.charts.BarItem
import ru.portfolio.app.ui.charts.ChartRefLine
import ru.portfolio.app.ui.charts.ChartSeries
import ru.portfolio.app.ui.charts.LineChart
import ru.portfolio.app.ui.charts.TimeframeMenu
import ru.portfolio.app.ui.common.SignedText
import ru.portfolio.app.ui.common.numOf
import ru.portfolio.app.ui.common.signedMoney
import ru.portfolio.app.ui.common.signedPct
import ru.portfolio.app.ui.components.DenseRow
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.SectionHeader
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.components.formatQuantity
import java.math.BigDecimal
import java.math.RoundingMode

private val PERIODS = listOf(1 to "1М", 3 to "3М", 6 to "6М", 12 to "1Г", 0 to "Всё")

/** Средняя цена покупки (руб. за единицу) по позиции; null, если позиции нет. */
internal fun avgPriceOf(r: AssetRow): Double? =
    if (r.qty.signum() != 0) r.costMinor / 100.0 / r.qty.toDouble() else null

@Composable
internal fun PriceSection(
    series: List<ChartSeries>,
    period: Int,
    onPeriod: (Int) -> Unit,
    avgPrice: Double? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("История цены", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TimeframeMenu(period, PERIODS.map { it.first }, { m -> PERIODS.first { it.first == m }.second }, onPeriod)
        }
        if (series.isEmpty()) {
            EmptyState("Нет истории цен", description = "Данные появятся после синхронизации")
        } else {
            val ref = avgPrice?.takeIf { it.isFinite() && it > 0.0 }?.let {
                ChartRefLine(
                    value = it,
                    label = "Ср. цена " + formatMoney(BigDecimal.valueOf(it)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(Modifier.fillMaxWidth().heightIn(max = 220.dp)) { LineChart(series, refLine = ref) }
        }
    }
}

@Composable
private fun Stat(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
internal fun PositionCard(r: AssetRow) {
    val avg = if (r.qty.signum() != 0) {
        formatMoney(BigDecimal(r.costMinor).movePointLeft(2).divide(r.qty, 4, RoundingMode.HALF_UP))
    } else "—"
    val pct = numOf(r.pnlPct)
    val body = MaterialTheme.typography.titleSmall
    PortfolioCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader("Позиция")
            Row(Modifier.fillMaxWidth()) {
                Stat("Количество", Modifier.weight(1f)) { Text(formatQuantity(r.qty), style = body) }
                Stat("Средняя цена", Modifier.weight(1f)) { Text(avg, style = body) }
                Stat("Доля", Modifier.weight(1f)) { Text(formatPercent(r.share * 100), style = body) }
            }
            Row(Modifier.fillMaxWidth()) {
                Stat("Стоимость", Modifier.weight(1f)) { Text(formatMoney(r.valueMinor), style = body) }
                Stat("P&L", Modifier.weight(1f)) {
                    SignedText(signedMoney(r.pnlMinor), r.pnlMinor.toDouble(), style = body)
                }
                Stat("P&L %", Modifier.weight(1f)) { SignedText(signedPct(pct), pct, style = body) }
            }
        }
    }
}

@Composable
internal fun KeyValueSection(title: String, rows: List<Pair<String, String>>) {
    Column {
        SectionHeader(title)
        rows.forEach { (k, v) ->
            Column {
                DenseRow(title = k, trailing = { Text(v, style = MaterialTheme.typography.bodyMedium) })
                Hairline()
            }
        }
    }
}

@Composable
internal fun PaymentsSection(title: String, lines: List<PayLine>, emptyText: String) {
    Column {
        SectionHeader(title)
        if (lines.isEmpty()) {
            EmptyState(emptyText, description = "Данные появятся после синхронизации")
        } else lines.forEach { l ->
            Column {
                DenseRow(
                    title = formatDate(l.date),
                    subtitle = l.sub,
                    trailing = { Text(l.amount, style = MaterialTheme.typography.bodyMedium) },
                )
                Hairline()
            }
        }
    }
}

@Composable
internal fun CouponsSection(bars: List<BarItem>, lines: List<PayLine>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bars.isNotEmpty()) {
            SectionHeader("График выплат")
            Box(Modifier.fillMaxWidth().heightIn(max = 200.dp)) { BarChart(bars) }
        }
        PaymentsSection("Купоны и погашение", lines, "Выплат по облигации нет")
    }
}

internal fun LazyListScope.operationsSection(ops: List<OpLine>) {
    item { SectionHeader("Операции") }
    if (ops.isEmpty()) {
        item { EmptyState("Операций по инструменту нет", description = "Добавьте сделку или импортируйте отчёт") }
    } else {
        items(ops) { o ->
            Column {
                DenseRow(
                    title = o.title,
                    subtitle = (o.date?.let { formatDate(it) } ?: "—") + " · " + o.detail,
                    trailing = { Text(o.amount, style = MaterialTheme.typography.bodyMedium) },
                )
                Hairline()
            }
        }
    }
}
