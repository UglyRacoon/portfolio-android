package ru.portfolio.app.ui.instrument

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.LoadBox
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.InstrumentGlyph
import ru.portfolio.app.ui.components.glyphKindOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentScreen(vm: InstrumentViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsState()

    LoadBox(s.load, vm::reload, Modifier.fillMaxSize()) { ui ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InstrumentGlyph(glyphKindOf(ui.assetClass), tile = 44.dp)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(ui.name, style = MaterialTheme.typography.titleMedium)
                        Text(ui.price ?: "—", style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            item {
                PriceSection(s.series, s.period, vm::setPeriod, avgPrice = s.position?.let(::avgPriceOf))
            }
            item {
                val p = s.position
                if (p != null) PositionCard(p)
                else EmptyState("Позиции в портфеле нет", description = "Инструмент есть в справочнике, но сделок по нему нет")
            }
            if (ui.bond.isNotEmpty()) item { KeyValueSection("Облигация", ui.bond) }
            item { KeyValueSection("Сведения", ui.info) }
            if (ui.isBond) {
                item { CouponsSection(ui.couponBars, ui.coupons) }
            } else {
                // Прошедшие выплаты из базы и оценочные будущие из аналитики; новые сверху
                val dividends = (ui.dividends + s.estimatedDividends + s.pastDividends)
                    .distinctBy { it.date to it.amount }
                    .sortedByDescending { it.date }
                item { PaymentsSection("Дивиденды", dividends, "Дивидендов нет") }
            }
            operationsSection(s.ops)
        }
    }
}
