package ru.portfolio.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.portfolio.app.data.db.GoalEntity
import ru.portfolio.app.domain.model.PayoutEvent
import ru.portfolio.app.domain.model.PortfolioSummary
import ru.portfolio.app.ui.charts.ChartSeries
import ru.portfolio.app.ui.charts.LineChart
import ru.portfolio.app.ui.components.AppIcons
import ru.portfolio.app.ui.components.InstrumentGlyph
import ru.portfolio.app.ui.components.glyphKindOf
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.common.dateOf
import ru.portfolio.app.ui.common.remainingText
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.nav.Route
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

@Composable
fun HomeScreen(
    state: HomeUiState,
    onRangeSelected: (HistoryRange) -> Unit,
    onRetry: () -> Unit,
    onNavigate: (Route) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val summary = state.summary
    when {
        summary == null && state.error != null -> FullError(
            message = state.error,
            onRetry = onRetry,
            modifier = modifier.padding(contentPadding),
        )

        summary == null -> Box(
            modifier = modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }

        else -> HomeContent(
            state = state,
            summary = summary,
            onRangeSelected = onRangeSelected,
            onRetry = onRetry,
            onNavigate = onNavigate,
            modifier = modifier,
            contentPadding = contentPadding,
        )
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState,
    summary: PortfolioSummary,
    onRangeSelected: (HistoryRange) -> Unit,
    onRetry: () -> Unit,
    onNavigate: (Route) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
) {
    val isEmpty = summary.valueMinor == 0L &&
        summary.investedMinor == 0L &&
        summary.cashMinor == 0L

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hero") { Hero(state, summary) }

        if (state.error != null) {
            item(key = "error") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("Повторить") }
                }
            }
        }

        if (isEmpty) {
            item(key = "empty") {
                PortfolioCard {
                    EmptyBlock(
                        title = "Портфель пока пуст",
                        description = "Импортируйте отчёт брокера или добавьте первую операцию вручную.",
                        actionLabel = "Импортировать отчёт",
                        onAction = { onNavigate(Route.Import) },
                    )
                }
            }
        } else {
            item(key = "chart") { Chart(state, onRangeSelected) }
            item(key = "quotes") { Quotes(state, onNavigate) }
            item(key = "movers") { Movers(state, onNavigate) }
            item(key = "payouts") { Payouts(state, onNavigate) }
        }

        item(key = "goal") { Goal(state.goal, summary, onNavigate) }
        item(key = "actions") { Actions(onNavigate) }
    }
}

// ---------------------------------------------------------------- Шапка

@Composable
private fun Hero(state: HomeUiState, summary: PortfolioSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Стоимость портфеля",
            style = AppType.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            formatMoney(summary.valueMinor),
            style = AppType.NumberHero,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Change(
                label = "Общий доход",
                amount = summary.profit.totalMinor,
                percent = summary.profitPct,
            )
            Change(
                label = "За день",
                amount = summary.dayChangeMinor,
                percent = summary.dayChangePct,
            )
        }

        val passive = summary.passiveForwardNetMinor.takeIf { it != 0L } ?: summary.passive12mNetMinor
        if (passive != 0L) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Пассивный доход",
                    style = AppType.BodyDense,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatMoney(passive),
                    style = AppType.NumberDense,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val pct = if (summary.investedMinor > 0) passive * 100.0 / summary.investedMinor else null
                if (pct != null) {
                    Text(
                        formatPercent(pct),
                        style = AppType.Label,
                        color = MaterialTheme.portfolio.gain,
                    )
                }
            }
        }

        val asOf = summary.asOf?.let { formatDate(it) }
        if (asOf != null) {
            Text(
                "Данные на $asOf",
                style = AppType.Caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        summary.warnings.take(1).forEach { w ->
            Text(w.text, style = AppType.Caption, color = MaterialTheme.portfolio.warning)
        }
    }
}

@Composable
private fun Change(label: String, amount: Long, percent: Double?) {
    val tone = when {
        amount > 0 || (percent ?: 0.0) > 0 -> MaterialTheme.portfolio.gain
        amount < 0 || (percent ?: 0.0) < 0 -> MaterialTheme.portfolio.loss
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column {
        Text(label, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                formatMoney(amount, signed = true),
                style = AppType.NumberDense,
                color = tone,
                maxLines = 1,
            )
            if (percent != null) {
                Text(
                    formatPercent(percent, signed = true),
                    style = AppType.NumberDense,
                    color = tone,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- График

@Composable
private fun Chart(state: HomeUiState, onRangeSelected: (HistoryRange) -> Unit) {
    val value = state.historySeries.firstOrNull { it.kind == HistoryKind.VALUE }
    Column {
        PeriodRow(state.range, onRangeSelected)
        Spacer(Modifier.height(6.dp))
        if (value == null) {
            Box(
                Modifier.fillMaxWidth().height(180.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "График появится, когда накопится история",
                    style = AppType.BodyDense,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LineChart(
                series = listOf(
                    ChartSeries(
                        label = "Стоимость",
                        points = value.points,
                        color = MaterialTheme.colorScheme.primary,
                    ),
                ),
                height = 178.dp,
                fillFirst = true,
                showLegend = false,
            )
        }
    }
}

@Composable
private fun PeriodRow(selected: HistoryRange, onSelected: (HistoryRange) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HistoryRange.entries.forEach { range ->
            val on = range == selected
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelected(range) }
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    range.label,
                    style = AppType.Label,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                // Индикатор всегда одинакового размера и толщины; выделение только цветом
                Box(
                    Modifier
                        .height(2.dp)
                        .fillMaxWidth(0.7f)
                        .background(
                            if (on) MaterialTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape(2.dp),
                        ),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Котировки

@Composable
private fun Quotes(state: HomeUiState, onNavigate: (Route) -> Unit) {
    PortfolioCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onNavigate(Route.Analytics) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Мои котировки",
                    style = AppType.Title,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            QuoteRow(
                name = "IMOEX",
                subtitle = "Индекс Мосбиржи",
                value = state.indexValue,
                pct = state.indexPct,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            QuoteRow(
                name = "USD/RUB",
                subtitle = "Доллар США",
                value = state.usdRub,
                pct = null,
            )
        }
    }
}

@Composable
private fun QuoteRow(name: String, subtitle: String, value: Double?, pct: Double?) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.take(1),
                style = AppType.NumberDense,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = AppType.NumberDense)
            Text(subtitle, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                value?.let { formatMoney(it) } ?: "—",
                style = AppType.NumberDense,
            )
            if (pct != null) {
                Text(
                    formatPercent(pct, signed = true),
                    style = AppType.Label,
                    color = if (pct >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Движение

@Composable
private fun Movers(state: HomeUiState, onNavigate: (Route) -> Unit) {
    val rows = state.gainers.take(3) + state.losers.take(2)
    if (rows.isEmpty()) return
    Column {
        Text("Рынок сегодня", style = AppType.Title, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        PortfolioCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            rows.forEachIndexed { index, mover ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onNavigate(Route.Instrument(mover.instrumentId)) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    InstrumentGlyph(glyphKindOf(mover.assetClass))
                    Column(Modifier.weight(1f)) {
                        Text(
                            mover.ticker,
                            style = AppType.NumberDense,
                            maxLines = 1,
                        )
                        Text(
                            mover.name,
                            style = AppType.Caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            formatMoney(mover.changeMinor, signed = true),
                            style = AppType.NumberDense,
                            color = if (mover.changeMinor >= 0) MaterialTheme.portfolio.gain
                            else MaterialTheme.portfolio.loss,
                        )
                        Text(
                            formatPercent(mover.changePct, signed = true),
                            style = AppType.Label,
                            color = if (mover.changePct >= 0) MaterialTheme.portfolio.gain
                            else MaterialTheme.portfolio.loss,
                        )
                    }
                }
            }
        }
    }
}


// ---------------------------------------------------------------- Выплаты

@Composable
private fun Payouts(state: HomeUiState, onNavigate: (Route) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ближайшие выплаты", style = AppType.Title, modifier = Modifier.weight(1f))
            Text(
                "Все",
                style = AppType.Label,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { onNavigate(Route.Calendar) },
            )
        }
        Spacer(Modifier.height(8.dp))
        PortfolioCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            if (state.upcoming.isEmpty()) {
                Text(
                    "Выплат пока нет",
                    style = AppType.BodyDense,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                state.upcoming.take(3).forEachIndexed { index, event ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PayoutLine(event, state.instrumentNames, onNavigate)
                }
            }
        }
    }
}

@Composable
private fun PayoutLine(
    event: PayoutEvent,
    names: Map<Long, String>,
    onNavigate: (Route) -> Unit,
) {
    val name = names[event.instrumentId] ?: "Инструмент"
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onNavigate(Route.Instrument(event.instrumentId)) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                AppIcons.Calendar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = AppType.BodyDense, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatDate(java.time.LocalDate.ofEpochDay(event.date.toLong()))} · ${kind(event)}",
                style = AppType.Caption,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            formatMoney(event.netMinor),
            style = AppType.NumberDense,
            maxLines = 1,
        )
    }
}

private fun kind(event: PayoutEvent): String = when (event.kind) {
    ru.portfolio.app.domain.model.PayoutKind.DIVIDEND -> "дивиденд"
    ru.portfolio.app.domain.model.PayoutKind.COUPON -> "купон"
    ru.portfolio.app.domain.model.PayoutKind.AMORTIZATION -> "амортизация"
    ru.portfolio.app.domain.model.PayoutKind.REDEMPTION -> "погашение"
}

// ---------------------------------------------------------------- Цель

@Composable
private fun Goal(goal: GoalEntity?, summary: PortfolioSummary, onNavigate: (Route) -> Unit) {
    PortfolioCard {
        Column(
            Modifier.fillMaxWidth().clickable { onNavigate(Route.Goal) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Моя цель", style = AppType.Title, modifier = Modifier.weight(1f))
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (goal == null) {
                Text(
                    "Задайте цель по капиталу или пассивному доходу — покажем прогноз.",
                    style = AppType.BodyDense,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val isIncome = "INCOME" in goal.targetType.toString().uppercase() ||
                    "PASSIVE" in goal.targetType.toString().uppercase()
                val current = if (isIncome) summary.passiveForwardNetMinor / 12 else summary.valueMinor
                val fraction = if (goal.targetMinor > 0) {
                    (current.toDouble() / goal.targetMinor).coerceIn(0.0, 1.0).toFloat()
                } else 0f
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        formatMoney(current),
                        style = AppType.NumberL,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "из ${formatMoney(goal.targetMinor)}",
                        style = AppType.Caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Text(
                    formatPercent(fraction * 100.0) + " пути",
                    style = AppType.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Оставшееся время до цели; если срок не задан, строки нет
                goal.targetDate?.let { dateOf(it) }?.let { target ->
                    val left = remainingText(LocalDate.now(), target)
                    Text(
                        if (left != null) "Осталось $left · до ${formatDate(target)}"
                        else "Срок ${formatDate(target)} уже наступил",
                        style = AppType.Caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Действия

@Composable
private fun Actions(onNavigate: (Route) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { onNavigate(Route.Import) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
        ) { Text("Импорт отчёта") }
        OutlinedButton(
            onClick = { onNavigate(Route.AddOperation) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
        ) { Text("Операция") }
    }
}

@Composable
private fun EmptyBlock(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = AppType.Title, textAlign = TextAlign.Center)
        Text(
            description,
            style = AppType.BodyDense,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun FullError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Не удалось загрузить данные", style = AppType.Title)
            Text(
                message,
                style = AppType.BodyDense,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onRetry) { Text("Повторить") }
        }
    }
}
