package ru.portfolio.app.ui.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.charts.BarChart
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.MetricBlock
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.SectionHeader
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent

@Composable
fun DividendsTab(d: DividendsUi) {
    if (!d.hasData) {
        EmptyState("Выплат пока нет", description = "Дивиденды и купоны появятся после сделок и синхронизации")
        return
    }
    PortfolioCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { MetricBlock("Получено за 12 мес.", formatMoney(d.received12Minor)) }
                Box(Modifier.weight(1f)) { MetricBlock("Прогноз на 12 мес.", formatMoney(d.forecast12Minor)) }
            }
            Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { MetricBlock("YoC (факт)", formatPercent(d.yocPct)) }
                Box(Modifier.weight(1f)) { MetricBlock("YoC (прогноз)", formatPercent(d.forecastYocPct)) }
            }
        }
    }
    SectionHeader("Получено по месяцам, ₽")
    Box(Modifier.fillMaxWidth().heightIn(max = 200.dp)) { BarChart(d.receivedBars) }
    SectionHeader("Прогноз по месяцам, ₽")
    Box(Modifier.fillMaxWidth().heightIn(max = 200.dp)) { BarChart(d.forecastBars) }
}
