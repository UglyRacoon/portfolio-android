package ru.portfolio.app.ui.operations

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.components.formatQuantity
import java.time.LocalDate
import kotlin.math.abs

fun operationTypeLabel(t: OperationType): String = when (t) {
    OperationType.BUY -> "Покупка"
    OperationType.SELL -> "Продажа"
    OperationType.DIVIDEND -> "Дивиденды"
    OperationType.COUPON -> "Купон"
    OperationType.AMORTIZATION -> "Амортизация"
    OperationType.REDEMPTION -> "Погашение"
    OperationType.WRITE_OFF -> "Списание бумаг"
    OperationType.DEPOSIT -> "Пополнение"
    OperationType.WITHDRAW -> "Вывод"
    OperationType.FEE -> "Комиссия"
    OperationType.TAX -> "Налог"
    OperationType.FX_EXCHANGE -> "Обмен валюты"
    OperationType.TRANSFER_IN -> "Ввод бумаг"
    OperationType.TRANSFER_OUT -> "Вывод бумаг"
    OperationType.INTEREST -> "Проценты"
    else -> t.name
}

private fun sign(t: OperationType): Int = when (t) {
    OperationType.SELL, OperationType.DIVIDEND, OperationType.COUPON, OperationType.AMORTIZATION,
    OperationType.REDEMPTION, OperationType.DEPOSIT, OperationType.INTEREST -> 1
    OperationType.BUY, OperationType.WITHDRAW, OperationType.FEE, OperationType.TAX,
    OperationType.WRITE_OFF -> -1
    else -> 0
}

@Composable
internal fun EmptyNote(title: String, hint: String) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun OperationsScreen(
    onAdd: () -> Unit,
    vm: OperationsViewModel,
) {
    val s by vm.state.collectAsState()
    var toDelete by remember { mutableStateOf<Operation?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!s.hasPortfolio) {
                EmptyNote("Портфель не выбран", "Создайте или выберите портфель на экране «Портфели».")
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(label = "Все", selected = s.filter == null, onClick = { vm.setFilter(null) })
                    }
                    items(OperationType.entries) { t ->
                        FilterChip(
                            label = operationTypeLabel(t),
                            selected = s.filter == t,
                            onClick = { vm.setFilter(if (s.filter == t) null else t) },
                        )
                    }
                }
                if (s.operations.isEmpty()) {
                    if (s.totalCount == 0) {
                        EmptyNote("Операций пока нет", "Нажмите «+», чтобы добавить первую операцию, или импортируйте отчёт брокера.")
                    } else {
                        EmptyNote("Нет операций этого типа", "Выберите другой фильтр.")
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp)) {
                        items(s.operations) { op ->
                            val account = s.accounts.firstOrNull { a -> a.id == op.accountId }?.name
                            OperationRow(op, account, onDelete = { toDelete = op })
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }

    toDelete?.let { op ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Удалить операцию?") },
            text = { Text("${operationTypeLabel(op.type)} от ${dateOf(op)} будет удалена без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(op); toDelete = null }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Отмена") } },
        )
    }
}

private fun dateOf(op: Operation): String = formatDate(LocalDate.ofEpochDay(op.tradeDate.toLong()))

@Composable
private fun OperationRow(op: Operation, account: String?, onDelete: () -> Unit) {
    val sg = sign(op.type)
    val color = when (sg) {
        1 -> Color(0xFF2E7D32)
        -1 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    val prefix = when (sg) {
        1 -> "+"
        -1 -> "−"
        else -> ""
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(operationTypeLabel(op.type), style = MaterialTheme.typography.bodyLarge)
            val sub = listOfNotNull(dateOf(op), op.instrumentId?.toString(), account).joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val qty = op.qty
            val price = op.price
            if (qty != null) {
                val line = "${formatQuantity(qty)}" + if (price != null) " × ${formatMoney(price)}" else ""
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val note = op.note
            if (!note.isNullOrBlank()) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                prefix + formatMoney(abs(op.amountMinor)),
                style = MaterialTheme.typography.bodyLarge,
                color = color,
                modifier = Modifier.padding(top = 4.dp, end = 8.dp),
            )
            TextButton(onClick = onDelete) { Text("Удалить") }
        }
    }
    Hairline()
}
