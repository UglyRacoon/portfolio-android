package ru.portfolio.app.ui.operations

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun AccountPicker(
    accounts: List<AccountEntity>,
    selected: AccountEntity?,
    onSelect: (AccountEntity) -> Unit,
    error: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Счёт", style = MaterialTheme.typography.labelMedium)
        if (accounts.isEmpty()) {
            Text(
                "Нет счетов. Добавьте счёт в разделе «Портфели».",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selected?.name ?: "Выберите счёт")
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    accounts.forEach { a ->
                        DropdownMenuItem(
                            text = { Text(a.name) },
                            onClick = { onSelect(a); open = false },
                        )
                    }
                }
            }
        }
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateButton(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Дата: ${formatDate(date)}")
    }
    if (open) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    open = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
        ) { DatePicker(state = st) }
    }
}

@Composable
private fun NumField(label: String, value: String, error: String?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = if (error != null) { { Text(error) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOperationScreen(
    onClose: () -> Unit,
    vm: AddOperationViewModel,
) {
    val s by vm.state.collectAsState()
    LaunchedEffect(s.saved) { if (s.saved) onClose() }
    val t = s.type

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Новая операция", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Закрыть") }
        }

        val groupIndex = operationGroups.indexOfFirst { t in it.second }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            operationGroups.forEachIndexed { i, g ->
                SegmentedButton(
                    selected = i == groupIndex,
                    onClick = { vm.setType(g.second.first()) },
                    shape = SegmentedButtonDefaults.itemShape(i, operationGroups.size),
                ) { Text(g.first, maxLines = 1) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            operationGroups.getOrNull(groupIndex)?.second.orEmpty().forEach { type ->
                FilterChip(label = operationTypeLabel(type), selected = type == t, onClick = { vm.setType(type) })
            }
        }

        AccountPicker(s.accounts, s.account, vm::setAccount, s.errors["account"])
        DateButton(s.date, vm::setDate)

        if (t.needsInstrument()) {
            OutlinedTextField(
                value = s.query,
                onValueChange = vm::onQuery,
                label = { Text("Инструмент: название, тикер или ISIN") },
                isError = s.errors["instrument"] != null,
                supportingText = s.errors["instrument"]?.let { msg -> { Text(msg) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            val picked = s.instrument
            if (picked != null) {
                Text(
                    "Выбрано: ${picked.shortName} (${picked.secid})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else if (s.searching) {
                Text("Поиск…", style = MaterialTheme.typography.bodySmall)
            } else if (s.hits.isEmpty() && s.query.trim().length >= 2) {
                Text(
                    "Ничего не найдено",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (picked == null) {
                s.hits.forEach { hit ->
                    Column(Modifier.fillMaxWidth().clickable { vm.pick(hit) }.padding(vertical = 6.dp)) {
                        Text(hit.shortName ?: hit.secid, style = MaterialTheme.typography.bodyLarge)
                        val sub = listOf(hit.secid, hit.isin.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (t.needsQty() || t.optionalQty()) {
            NumField(
                if (t.optionalQty()) "Количество (необязательно)" else "Количество, шт.",
                s.qty, s.errors["qty"],
            ) { vm.setField(OpField.QTY, it) }
        }
        if (t.isTrade()) {
            NumField("Цена, ₽", s.price, s.errors["price"]) { vm.setField(OpField.PRICE, it) }
            val total = s.tradeTotal()
            if (total != null) {
                Text("Сумма сделки: ${formatMoney(total)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (t.needsAmount()) {
            NumField("Сумма, ₽", s.amount, s.errors["amount"]) { vm.setField(OpField.AMOUNT, it) }
        }
        if (t.isTrade()) {
            NumField("НКД, ₽ (необязательно)", s.accrued, s.errors["accrued"]) { vm.setField(OpField.ACCRUED, it) }
        }
        if (t.hasFee()) {
            NumField("Комиссия, ₽ (необязательно)", s.fee, s.errors["fee"]) { vm.setField(OpField.FEE, it) }
        }
        if (t.hasTax()) {
            NumField("Налог, ₽ (необязательно)", s.tax, s.errors["tax"]) { vm.setField(OpField.TAX, it) }
        }
        OutlinedTextField(
            value = s.note,
            onValueChange = { vm.setField(OpField.NOTE, it) },
            label = { Text("Примечание") },
            modifier = Modifier.fillMaxWidth(),
        )

        val err = s.error
        if (err != null) {
            Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = vm::save, enabled = !s.saving, modifier = Modifier.fillMaxWidth()) {
            Text(if (s.saving) "Сохранение…" else "Сохранить")
        }
    }
}
