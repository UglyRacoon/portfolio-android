package ru.portfolio.app.ui.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.portfolio.app.data.importer.PreviewRow
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.operations.EmptyNote
import ru.portfolio.app.ui.operations.operationTypeLabel
import java.time.LocalDate

@Composable
fun ImportPreviewScreen(vm: ImportViewModel, onClose: () -> Unit) {
    val s by vm.state.collectAsState()
    val preview = s.preview ?: return
    val result = s.result

    if (result != null) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (s.rolledBack) "Импорт отменён" else "Импорт завершён",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                if (s.rolledBack) "Добавленные операции удалены из портфеля."
                else "Добавлено строк: ${s.committed}. Если что-то пошло не так, импорт можно откатить.",
                style = MaterialTheme.typography.bodyMedium,
            )
            val err = s.error
            if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!s.rolledBack) {
                TextButton(onClick = vm::rollback, enabled = !s.busy) { Text("Откатить импорт") }
            }
            Button(onClick = { vm.reset(); onClose() }, modifier = Modifier.fillMaxWidth()) { Text("Готово") }
        }
        return
    }

    val rows = preview.rows
    val ok = rows.count { it.isOk() }
    val dup = rows.count { it.isDuplicate() }
    val bad = rows.count { it.isError() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Предпросмотр", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::reset) { Text("Назад") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Counter("Новые", ok, Modifier.weight(1f))
            Counter("Дубликаты", dup, Modifier.weight(1f))
            Counter("Ошибки", bad, Modifier.weight(1f))
        }
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = vm::selectAll) { Text("Выбрать все новые") }
            TextButton(onClick = vm::selectNone) { Text("Снять отметки") }
        }
        Hairline()
        if (rows.isEmpty()) {
            EmptyNote("В файле нет операций", "Проверьте, что выбран отчёт брокера нужного формата.")
        } else {
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(rows) { i, row ->
                    PreviewItem(i, row, checked = i in s.selected, onToggle = { vm.toggle(i) })
                }
            }
        }
        val err = s.error
        if (err != null) {
            Text(
                err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(
            onClick = vm::commit,
            enabled = !s.busy && s.selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text("Импортировать (${s.selected.size})") }
    }
}

@Composable
private fun Counter(label: String, value: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall)
        Text(
            label, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PreviewItem(index: Int, row: PreviewRow, checked: Boolean, onToggle: () -> Unit) {
    val op = row.row
    val statusText = when {
        row.isOk() -> "Новая операция"
        row.isDuplicate() -> "Дубликат, будет пропущена"
        else -> "Ошибка разбора"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() }, enabled = row.isOk())
        Column(Modifier.weight(1f)) {
            if (op != null) {
                val date = op.date?.let { formatDate(LocalDate.ofEpochDay(it.toLong())) } ?: "—"
                Text("${op.type?.let { operationTypeLabel(it) } ?: "Операция"} · $date", style = MaterialTheme.typography.bodyLarge)
                val sub = listOfNotNull(op.ticker ?: op.isin ?: op.name, statusText).joinToString(" · ")
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Строка ${index + 1}", style = MaterialTheme.typography.bodyLarge)
                Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        if (op != null) {
            Text(formatMoney(op.amountMinor ?: 0L), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        }
    }
    Hairline()
}
