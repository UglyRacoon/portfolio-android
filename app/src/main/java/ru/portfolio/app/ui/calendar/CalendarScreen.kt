package ru.portfolio.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.charts.BarChart
import ru.portfolio.app.ui.charts.BarItem
import ru.portfolio.app.ui.charts.TimeframeMenu
import ru.portfolio.app.ui.common.LoadBox
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

@Composable
fun CalendarScreen(vm: CalendarViewModel, modifier: Modifier = Modifier) {
    val load by vm.load.collectAsState()
    val period by vm.period.collectAsState()
    val months by vm.months.collectAsState()
    val value by vm.portfolioValue.collectAsState()
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }

    LoadBox(load, vm::refresh, modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Календарь",
                    style = AppType.NumberL,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            if (months.isEmpty()) {
                item {
                    EmptyState(
                        "Выплат нет",
                        description = "За выбранный период дивидендов и купонов не найдено",
                    )
                }
                return@LazyColumn
            }

            val now = java.time.YearMonth.now()
            val existing = months.associateBy { it.ym }
            // Окно центрировано вокруг текущего месяца; 1Г всегда показывает ровно 12 месяцев.
            val countMonths = period.months?.toInt()
            val first = countMonths?.let { java.time.YearMonth.from(now).minusMonths((it / 2).toLong()) }
                ?: (months.minOfOrNull { it.ym } ?: java.time.YearMonth.from(now))
            val last = countMonths?.let { first.plusMonths((it - 1).toLong()) }
                ?: (months.maxOfOrNull { it.ym } ?: java.time.YearMonth.from(now))
            val display = generateSequence(first) { it.plusMonths(1) }
                .takeWhile { !it.isAfter(last) }
                .map { ym -> existing[ym] ?: CalMonth(ym, "${monthLabel(ym)} ${ym.year}", 0L, emptyList()) }
                .toList()
            val defaultMonth = display.lastOrNull { it.events.isNotEmpty() } ?: display.last()
            val total = display.sumOf { it.totalMinor }
            val count = display.sumOf { it.events.size }
            val chartMonths = display
            val avgMonth = if (display.isNotEmpty()) total / display.size else 0L
            val days = chartMonths.sumOf { it.ym.lengthOfMonth() }.coerceAtLeast(1)
            val avgDay = total / days
            val yieldPct = if (value > 0) total * 100.0 / value else null
            val expected = display.sumOf { m -> m.events.filter { !it.received }.sumOf { it.netMinor } }

            item {
                PortfolioCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Доходы за период",
                            style = AppType.Label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(formatMoney(total), style = AppType.NumberHero, maxLines = 1)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Stat("В месяц", formatMoney(avgMonth), Modifier.weight(1f))
                            Stat("В день", formatMoney(avgDay), Modifier.weight(1f))
                            Stat("Выплат", count.toString(), Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Stat("Доходность", yieldPct?.let { formatPercent(it) } ?: "—", Modifier.weight(1f))
                            Stat("Ожидается", formatMoney(expected), Modifier.weight(2f))
                        }
                    }
                }
            }

            item {
                PortfolioCard {
                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("По месяцам", style = AppType.Title, modifier = Modifier.weight(1f))
                            TimeframeMenu(period, CalPeriod.entries, { it.label }, vm::setPeriod)
                        }
                        BarChart(
                            items = chartMonths.map { month ->
                                val received = month.events.filter { it.received }.sumOf { it.netMinor }
                                val forecast = month.events.filter { !it.received }.sumOf { it.netMinor }
                                BarItem(
                                    label = chartLabel(month.ym, now.year),
                                    value = (received + forecast) / 100.0,
                                    receivedValue = received / 100.0,
                                    forecastValue = forecast / 100.0,
                                )
                            },
                            height = 176.dp,
                            receivedColor = MaterialTheme.portfolio.gain,
                            forecastColor = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    display.forEach { m ->
                        val key = m.ym.toString()
                        FilterChip(
                            label = monthLabel(m.ym),
                            selected = (selectedKey ?: defaultMonth.ym.toString()) == key,
                            onClick = { selectedKey = key },
                        )
                    }
                }
            }

            val selected = display.firstOrNull { it.ym.toString() == selectedKey } ?: defaultMonth
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        selected.title,
                        style = AppType.Title,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        formatMoney(selected.totalMinor, signed = true),
                        style = AppType.NumberDense,
                        color = if (selected.totalMinor >= 0) MaterialTheme.portfolio.gain
                        else MaterialTheme.portfolio.loss,
                    )
                }
            }

            items(selected.events, key = {
                "${it.date}-${it.secid}-${it.kind}-${it.netMinor}-${it.received}"
            }) { event ->
                PaymentRow(event)
            }
        }
    }
}

private val MONTH_LABELS = arrayOf(
    "Янв", "Фев", "Мар", "Апр", "Май", "Июн",
    "Июл", "Авг", "Сен", "Окт", "Ноя", "Дек",
)

private fun monthLabel(ym: java.time.YearMonth): String = MONTH_LABELS[ym.monthValue - 1]

/** Подпись столбца: для текущего года — месяц, для других лет — месяц и две цифры года. */
private fun chartLabel(ym: java.time.YearMonth, currentYear: Int): String =
    if (ym.year == currentYear) monthLabel(ym) else "${monthLabel(ym)} ${ym.year % 100}"

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = AppType.NumberDense, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PaymentRow(event: CalEvent) {
    PortfolioCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .background(
                        if (event.received) MaterialTheme.portfolio.gain.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    event.date.dayOfMonth.toString(),
                    style = AppType.NumberDense.copy(fontWeight = FontWeight.SemiBold),
                    color = if (event.received) MaterialTheme.portfolio.gain
                    else MaterialTheme.colorScheme.primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    event.secid,
                    style = AppType.NumberDense,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${event.kind} · ${formatDate(event.date)}",
                    style = AppType.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(event.netMinor), style = AppType.NumberDense, maxLines = 1)
                Text(
                    if (event.received) "Получено" else "Ожидается",
                    style = AppType.Caption,
                    color = if (event.received) MaterialTheme.portfolio.gain
                    else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
