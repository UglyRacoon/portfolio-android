package ru.portfolio.app.ui.assets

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListScope
import ru.portfolio.app.ui.components.DenseRow
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.components.InstrumentGlyph
import ru.portfolio.app.ui.components.SectionHeader
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.glyphKindOf
import ru.portfolio.app.domain.model.AssetRow
import ru.portfolio.app.ui.common.LoadBox
import ru.portfolio.app.ui.common.classLabel
import ru.portfolio.app.ui.components.AppIcons
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatPercent
import ru.portfolio.app.ui.components.formatQuantity
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.portfolio

@Composable
fun AssetsScreen(
    vm: AssetsViewModel,
    onOpenInstrument: (Long) -> Unit,
    onOpenJournal: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val load by vm.load.collectAsState()
    val filter by vm.filter.collectAsState()
    val visible by vm.visible.collectAsState()
    val ops by vm.ops.collectAsState()
    val actions by vm.actions.collectAsState()
    var tab by rememberSaveable { mutableStateOf(PortfolioTab.ASSETS) }

    LoadBox(load, vm::refresh, modifier.fillMaxSize()) { rows ->
        val classes = remember(rows) { rows.map { it.assetClass.toString() }.distinct() }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Title() }
            item { PortfolioTabs(tab) { tab = it } }
            if (tab != PortfolioTab.ASSETS) {
                portfolioTabItems(tab, ops, actions, onOpenJournal)
                return@LazyColumn
            }
            if (rows.isEmpty()) {
                item { EmptyState("Активов пока нет", description = "Добавьте операции, и здесь появятся позиции") }
                return@LazyColumn
            }
            item { Summary(rows) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(
                        value = filter.query,
                        onValueChange = vm::setQuery,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = {
                            Text(
                                "Поиск по тикеру и названию",
                                style = AppType.BodyDense,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                AppIcons.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        textStyle = AppType.BodyDense,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip("Все", filter.assetClass == null, onClick = { vm.setClass(null) })
                        classes.forEach { c ->
                            FilterChip(
                                label = classLabel(c),
                                selected = filter.assetClass == c,
                                onClick = { vm.setClass(c) },
                            )
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssetSort.entries.forEach { s ->
                            val sel = filter.sort == s
                            val label = if (sel) s.label + if (filter.desc) " ↓" else " ↑" else s.label
                            FilterChip(label, sel, onClick = { vm.setSort(s) })
                        }
                    }
                }
            }
            if (visible.isEmpty()) {
                item { EmptyState("Ничего не найдено", description = "Измените фильтр или поисковый запрос") }
            } else {
                items(visible, key = { it.instrumentId }) { row ->
                    AssetCard(row) { onOpenInstrument(row.instrumentId) }
                }
            }
        }
    }
}

enum class PortfolioTab(val label: String) {
    ASSETS("Активы"), OPERATIONS("Операции"), ACTIONS("Корпоративные действия")
}

@Composable
private fun PortfolioTabs(selected: PortfolioTab, onSelect: (PortfolioTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        PortfolioTab.entries.forEach { tab ->
            val on = tab == selected
            Column {
                Text(
                    tab.label,
                    style = AppType.BodyDense.copy(
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (on) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .clickable { onSelect(tab) }
                        .padding(bottom = 6.dp),
                )
                Box(
                    Modifier
                        .height(2.dp)
                        .fillMaxWidth(if (on) 1f else 0f)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

/** Содержимое вкладок «Операции» и «Корпоративные действия». */
private fun LazyListScope.portfolioTabItems(
    tab: PortfolioTab,
    ops: List<PortfolioOpLine>,
    actions: List<CorpLine>,
    onOpenJournal: () -> Unit,
) {
    when (tab) {
        PortfolioTab.OPERATIONS -> {
            item { SectionHeader("Текущие операции") }
            if (ops.isEmpty()) {
                item { EmptyState("Операций пока нет", description = "Добавьте сделку или импортируйте отчёт") }
            } else {
                items(ops) { o ->
                    Column {
                        DenseRow(
                            title = o.title,
                            subtitle = (o.date?.let { formatDate(it) } ?: "—") + " · " + o.subtitle,
                            trailing = { Text(o.amount, style = MaterialTheme.typography.bodyMedium) },
                        )
                        Hairline()
                    }
                }
            }
            item {
                Button(onClick = onOpenJournal) { Text("Открыть журнал") }
            }
        }
        PortfolioTab.ACTIONS -> {
            item { SectionHeader("Корпоративные действия") }
            if (actions.isEmpty()) {
                item {
                    EmptyState(
                        "Корпоративных действий нет",
                        description = "Сплиты и смена ISIN появляются, только если записаны в базу: автоматической загрузки " +
                            "этих событий пока нет. Амортизации и погашения облигаций показываются по данным о выплатах.",
                    )
                }
            } else {
                items(actions) { a ->
                    Column {
                        DenseRow(
                            title = a.title,
                            subtitle = (formatDate(a.date) + (a.subtitle?.let { " · $it" } ?: "")),
                        )
                        Hairline()
                    }
                }
            }
        }
        PortfolioTab.ASSETS -> Unit
    }
}

@Composable
private fun Title() {
    Text(
        "Портфель",
        style = AppType.NumberL,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
    )
}

@Composable
private fun Summary(rows: List<AssetRow>) {
    val value = rows.sumOf { it.valueMinor }
    val cost = rows.sumOf { it.costMinor }
    val pnl = rows.sumOf { it.pnlMinor }
    val day = rows.sumOf { it.dayPnlMinor }
    val pnlPct = if (cost > 0) pnl * 100.0 / cost else 0.0
    val dayPct = if (value - day > 0) day * 100.0 / (value - day) else 0.0

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Стоимость активов", style = AppType.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatMoney(value), style = AppType.NumberHero, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Change("Прибыль", pnl, pnlPct)
            Change("За день", day, dayPct)
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Change(label: String, amount: Long, pct: Double) {
    val tone = if (amount >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss
    Column {
        Text(label, style = AppType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(formatMoney(amount, signed = true), style = AppType.NumberDense, color = tone)
            Text(formatPercent(pct, signed = true), style = AppType.NumberDense, color = tone)
        }
    }
}

@Composable
private fun AssetCard(row: AssetRow, onClick: () -> Unit) {
    val day = row.dayPct ?: 0.0
    val pnl = row.pnlPct ?: 0.0
    PortfolioCard(
        modifier = Modifier.clickable(onClick = onClick),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InstrumentGlyph(glyphKindOf(row.assetClass.toString()))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.secid, style = AppType.NumberDense, maxLines = 1)
                    Spacer(Modifier.size(6.dp))
                    Text(
                        classLabel(row.assetClass.toString()),
                        style = AppType.Caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    row.name,
                    style = AppType.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatQuantity(row.qty)} × ${row.price?.let { formatMoney(it) } ?: "—"}",
                    style = AppType.Caption,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(row.valueMinor), style = AppType.NumberDense)
                Text(
                    formatPercent(day, signed = true),
                    style = AppType.Label,
                    color = if (day >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
                )
                Text(
                    "${formatMoney(row.pnlMinor, signed = true)} · ${formatPercent(pnl, signed = true)}",
                    style = AppType.Caption,
                    color = if (row.pnlMinor >= 0) MaterialTheme.portfolio.gain else MaterialTheme.portfolio.loss,
                    maxLines = 1,
                )
            }
        }
    }
}
