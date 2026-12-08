package ru.portfolio.app.ui.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.portfolio.app.ui.charts.BarChart
import ru.portfolio.app.ui.charts.ChartPoint
import ru.portfolio.app.ui.charts.ChartSeries
import ru.portfolio.app.ui.charts.DonutChart
import ru.portfolio.app.ui.charts.DonutSlice
import ru.portfolio.app.ui.charts.LineChart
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
import java.time.LocalDate

@Composable
fun AnalyticsScreen(vm: AnalyticsViewModel, modifier: Modifier = Modifier) {
    val load by vm.load.collectAsState()
    val tab by vm.tab.collectAsState()
    val dim by vm.dim.collectAsState()
    var compareMonths by remember { mutableIntStateOf(3) }

    Column(modifier.fillMaxSize()) {
        Text(
            "Аналитика",
            style = AppType.NumberL,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        )
        TabRow(tab, vm::selectTab)
        LoadBox(load, vm::refresh) { d ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (tab) {
                    AnalyticsTab.OVERVIEW -> OverviewTab(d, compareMonths) { compareMonths = it }
                    AnalyticsTab.DIVIDENDS -> DividendsTab(d)
                    AnalyticsTab.ALLOCATION -> AllocationTab(d, dim, vm::selectDim)
                    AnalyticsTab.PROFIT -> ProfitTab(d)
                }
            }
        }
    }
}

@Composable
private fun TabRow(selected: AnalyticsTab, onSelect: (AnalyticsTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnalyticsTab.entries.forEach { tab ->
            val on = tab == selected
            Column(
                Modifier
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    tab.label,
                    style = AppType.BodyDense.copy(
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (on) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .height(2.dp)
                        .fillMaxWidth(if (on) 1f else 0f)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

// ---------------------------------------------------------------- Обзор

@Composable
private fun OverviewTab(d: AnalyticsData, compareMonths: Int, onMonths: (Int) -> Unit) {
    val summary = d.result.summary
    val c = d.compare
    val portfolioColor = MaterialTheme.colorScheme.primary
    val indexColor = MaterialTheme.portfolio.categorical[3]

    PortfolioCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Портфель против IMOEX",
                    style = AppType.Title,
                    modifier = Modifier.weight(1f),
                )
                TimeframeMenu(compareMonths, listOf(1, 3, 6, 12, 0), { m -> when (m) {
                    1 -> "1М"; 3 -> "3М"; 6 -> "6М"; 12 -> "1Г"; else -> "Всё"
                } }, onMonths)
            }

            val alpha = c.alphaPp
            if (alpha != null) {
                Text(
                    buildString {
                        append(if (alpha >= 0) "Опережает IMOEX на " else "Отстаёт от IMOEX на ")
                        append(formatPercent(kotlin.math.abs(alpha)))
                    },
                    style = AppType.BodyDense,
                    color = if (alpha >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Legend(
                    "Портфель",
                    c.twrPct?.let { formatPercent(it, signed = true) } ?: "—",
                    portfolioColor,
                )
                Legend(
                    "IMOEX",
                    c.imoexPct?.let { formatPercent(it, signed = true) } ?: "—",
                    indexColor,
                )
            }

            val series = compareSeries(d, compareMonths)
            if (series.isNotEmpty()) {
                LineChart(
                    series = series,
                    height = 180.dp,
                    fillFirst = true,
                    showLegend = false,
                )
            } else {
                Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Недостаточно истории для графика",
                        style = AppType.BodyDense,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MetricRow("Текущая стоимость", formatMoney(summary.valueMinor))
            MetricRow("Свободные средства", formatMoney(summary.cashMinor))
        }
    }

    if (c.from != null && c.to != null) {
        Text(
            "Период: ${formatDate(c.from)} — ${formatDate(c.to)}",
            style = AppType.Caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Legend(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Column {
            Text(label, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = AppType.NumberDense, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = AppType.BodyDense, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = AppType.NumberDense, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun compareSeries(d: AnalyticsData, months: Int): List<ChartSeries> {
    if (d.history.size < 2) return emptyList()
    val last = d.history.last().date
    val from = if (months == 0) Int.MIN_VALUE else last - (months * 30)
    val window = d.history.filter { it.date >= from }
    if (window.size < 2) return emptyList()
    val start = window.first().date
    val end = window.last().date
    val portfolio = window.map {
        ChartPoint(
            x = it.date.toFloat(),
            y = it.value,
            label = formatDate(LocalDate.ofEpochDay(it.date.toLong())),
        )
    }
    val indexWindow = d.index.filter { it.date in start..end }
    val indexStart = indexWindow.firstOrNull()?.value ?: 0.0
    val anchor = window.first().value.takeIf { it > 0.0 } ?: return listOf(
        ChartSeries("Портфель", portfolio, MaterialThemePrimary)
    )
    if (indexWindow.size < 2 || indexStart <= 0.0) {
        return listOf(ChartSeries("Портфель", portfolio, MaterialThemePrimary))
    }
    val scale = anchor / indexStart
    val index = indexWindow.map {
        ChartPoint(
            x = it.date.toFloat(),
            y = it.value * scale,
            label = formatDate(LocalDate.ofEpochDay(it.date.toLong())),
        )
    }
    return listOf(
        ChartSeries("Портфель", portfolio, MaterialThemePrimary),
        ChartSeries("IMOEX", index, IndexOrange),
    )
}

private val MaterialThemePrimary = androidx.compose.ui.graphics.Color(0xFF3D7EDB)
private val IndexOrange = androidx.compose.ui.graphics.Color(0xFFF2A33C)

// ---------------------------------------------------------------- Дивиденды

@Composable
private fun DividendsTab(d: AnalyticsData) {
    var monthsShown by remember { mutableIntStateOf(12) }
    val div = d.dividends
    if (!div.hasData) {
        EmptyState("Выплат пока нет", description = "Дивиденды и купоны появятся после сделок и синхронизации")
        return
    }
    PortfolioCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Получено", formatMoney(div.received12Minor), Modifier.weight(1f))
            Stat("Прогноз", formatMoney(div.forecast12Minor), Modifier.weight(1f))
            Stat("Доходность", formatPercent(div.forecastYocPct), Modifier.weight(1f))
        }
    }

    PortfolioCard {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Получено", style = AppType.Title, modifier = Modifier.weight(1f))
                TimeframeMenu(monthsShown, listOf(3, 6, 12), { "${it}М" }, onSelected = { monthsShown = it })
            }
            BarChart(div.receivedBars.takeLast(monthsShown), height = 178.dp)
        }
    }

    PortfolioCard {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Прогноз выплат", style = AppType.Title, modifier = Modifier.weight(1f))
                TimeframeMenu(monthsShown, listOf(3, 6, 12), { "${it}М" }, onSelected = { monthsShown = it })
            }
            BarChart(
                items = div.forecastBars.take(monthsShown),
                height = 178.dp,
                color = MaterialTheme.portfolio.categorical[1],
            )
        }
    }

    val yields = d.result.rows
        .filter { (it.dividendYieldPct ?: 0.0) > 0.0 }
        .sortedByDescending { it.dividendYieldPct }
        .take(8)
    if (yields.isNotEmpty()) {
        Section("Доходность по бумагам")
        PortfolioCard {
            val max = yields.first().dividendYieldPct ?: 1.0
            yields.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.secid, style = AppType.NumberDense, modifier = Modifier.weight(1f))
                        Text(
                            formatPercent(row.dividendYieldPct ?: 0.0),
                            style = AppType.NumberDense,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    LinearProgressIndicator(
                        progress = { ((row.dividendYieldPct ?: 0.0) / max).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = AppType.NumberM, maxLines = 1)
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = AppType.Title, modifier = Modifier.padding(top = 4.dp))
}

// ---------------------------------------------------------------- Диверсификация

@Composable
private fun AllocationTab(d: AnalyticsData, dim: AllocationDim, onDim: (AllocationDim) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AllocationDim.entries.forEach { option ->
            FilterChip(option.label, dim == option, onClick = { onDim(option) }, enabled = true)
        }
    }

    if (dim == AllocationDim.ASSET) {
        val rows = d.result.rows.sortedByDescending { it.valueMinor }
        val total = rows.sumOf { it.valueMinor }
        if (rows.isEmpty() || total <= 0L) {
            EmptyState("Нет данных о структуре", description = "Добавьте позиции в портфель")
            return
        }
        val shown = rows.take(7)
        val rest = rows.drop(7).sumOf { it.valueMinor }
        val slices = shown.mapIndexed { index, row ->
            DonutSlice(
                label = row.secid,
                value = row.valueMinor.toDouble(),
                color = MaterialTheme.portfolio.category(index),
            )
        } + if (rest > 0) listOf(
            DonutSlice("Прочее", rest.toDouble(), MaterialTheme.portfolio.category(shown.size))
        ) else emptyList()

        PortfolioCard {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DonutChart(
                    slices = slices,
                    centerLabel = "Стоимость",
                    centerValue = formatMoney(total),
                )
                Spacer(Modifier.height(12.dp))
                rows.take(8).forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(MaterialTheme.portfolio.category(index)),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(row.secid, style = AppType.NumberDense)
                            Text(
                                row.name,
                                style = AppType.Caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatMoney(row.valueMinor), style = AppType.NumberDense)
                            Text(
                                formatPercent(row.valueMinor * 100.0 / total),
                                style = AppType.Caption,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val allocations = when (dim) {
        AllocationDim.CLASS -> d.result.allocationByClass
        AllocationDim.CURRENCY -> d.result.allocationByCurrency
        AllocationDim.SECTOR -> d.result.allocationBySector
        AllocationDim.ASSET -> emptyList()
    }
    if (allocations.isEmpty()) {
        EmptyState("Нет данных о структуре", description = "Добавьте позиции в портфель")
        return
    }
    val total = allocations.sumOf { it.valueMinor }
    PortfolioCard {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            DonutChart(
                slices = allocations.mapIndexed { index, slice ->
                    DonutSlice(slice.label, slice.valueMinor.toDouble(), MaterialTheme.portfolio.category(index))
                },
                centerLabel = "Стоимость",
                centerValue = formatMoney(total),
            )
            Spacer(Modifier.height(12.dp))
            allocations.forEachIndexed { index, slice ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.portfolio.category(index)))
                    Spacer(Modifier.size(10.dp))
                    Text(slice.label, style = AppType.BodyDense, modifier = Modifier.weight(1f))
                    Text(formatMoney(slice.valueMinor), style = AppType.NumberDense)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        formatPercent(slice.share * 100.0),
                        style = AppType.Caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Доходность

@Composable
private fun ProfitTab(d: AnalyticsData) {
    val total = d.result.summary.profit.totalMinor
    val pct = d.result.summary.profitPct
    PortfolioCard {
        Column {
            Text("Прибыль", style = AppType.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                formatMoney(total, signed = true),
                style = AppType.NumberL,
                color = if (total >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
            )
            if (pct != null) {
                Text(
                    formatPercent(pct, signed = true),
                    style = AppType.BodyDense,
                    color = if (pct >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
                )
            }
        }
    }

    PortfolioCard {
        Column {
            d.profit.forEachIndexed { index, line ->
                if (line.minor == null) {
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    Text(
                        line.label,
                        style = AppType.Label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            line.label,
                            style = AppType.BodyDense,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatMoney(line.minor, signed = line.signed),
                            style = AppType.NumberDense,
                            color = when {
                                !line.signed -> MaterialTheme.colorScheme.onSurface
                                line.minor >= 0 -> MaterialTheme.portfolio.gain
                                else -> MaterialTheme.portfolio.loss
                            },
                        )
                    }
                }
            }
        }
    }
}
