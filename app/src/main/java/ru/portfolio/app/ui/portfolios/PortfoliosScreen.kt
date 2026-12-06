package ru.portfolio.app.ui.portfolios

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.db.PortfolioEntity
import ru.portfolio.app.domain.model.AccountKind
import ru.portfolio.app.domain.model.Broker
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.Hairline
import ru.portfolio.app.ui.operations.EmptyNote

internal fun brokerLabel(b: String): String = when (b) {
    Broker.TINKOFF.name -> "Т-Банк"
    Broker.SBER.name -> "Сбер"
    Broker.OTHER.name -> "Другой"
    else -> b
}

internal fun kindLabel(k: String): String = when (k) {
    AccountKind.BROKER.name -> "Брокерский"
    AccountKind.IIS.name -> "ИИС"
    else -> k
}

private sealed interface Dlg {
    data object Create : Dlg
    data class Rename(val p: PortfolioEntity) : Dlg
    data class Delete(val p: PortfolioEntity) : Dlg
    data class AddAcc(val p: PortfolioEntity) : Dlg
    data class DelAcc(val a: AccountEntity) : Dlg
}

@Composable
fun PortfoliosScreen(
    vm: PortfoliosViewModel,
) {
    val s by vm.state.collectAsState()
    var dlg by remember { mutableStateOf<Dlg?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Портфели", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Button(onClick = { dlg = Dlg.Create }) { Text("Создать") }
        }
        if (s.portfolios.isEmpty()) {
            EmptyNote("Портфелей пока нет", "Создайте портфель, затем добавьте в него брокерский счёт или ИИС.")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(s.portfolios.sortedBy { it.archived }) { p ->
                    PortfolioBlock(
                        p = p,
                        active = s.activeId == p.id,
                        accounts = s.accounts.filter { it.portfolioId == p.id },
                        onActive = { vm.makeActive(p) },
                        onRename = { dlg = Dlg.Rename(p) },
                        onArchive = { vm.toggleArchive(p) },
                        onDelete = { dlg = Dlg.Delete(p) },
                        onAddAccount = { dlg = Dlg.AddAcc(p) },
                        onDeleteAccount = { dlg = Dlg.DelAcc(it) },
                    )
                }
            }
        }
    }

    when (val d = dlg) {
        null -> Unit
        is Dlg.Create -> NameDialog(
            title = "Новый портфель", initial = "",
            onDismiss = { dlg = null },
            onConfirm = { vm.create(it); dlg = null },
        )
        is Dlg.Rename -> NameDialog(
            title = "Переименовать портфель", initial = d.p.name,
            onDismiss = { dlg = null },
            onConfirm = { vm.rename(d.p, it); dlg = null },
        )
        is Dlg.Delete -> ConfirmDialog(
            title = "Удалить портфель?",
            text = "Портфель «${d.p.name}» вместе со счетами и операциями будет удалён без возможности восстановления.",
            onDismiss = { dlg = null },
            onConfirm = { vm.delete(d.p); dlg = null },
        )
        is Dlg.DelAcc -> ConfirmDialog(
            title = "Удалить счёт?",
            text = "Счёт «${d.a.name}» и его операции будут удалены без возможности восстановления.",
            onDismiss = { dlg = null },
            onConfirm = { vm.deleteAccount(d.a); dlg = null },
        )
        is Dlg.AddAcc -> AccountDialog(
            onDismiss = { dlg = null },
            onConfirm = { name, broker, kind -> vm.addAccount(d.p, name, broker, kind); dlg = null },
        )
    }
}

@Composable
private fun Tag(text: String) {
    Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun PortfolioBlock(
    p: PortfolioEntity,
    active: Boolean,
    accounts: List<AccountEntity>,
    onActive: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onAddAccount: () -> Unit,
    onDeleteAccount: (AccountEntity) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium)
            if (active) Tag("Активный")
            if (p.archived) Tag("В архиве")
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            if (!active && !p.archived) TextButton(onClick = onActive) { Text("Сделать активным") }
            TextButton(onClick = onRename) { Text("Переименовать") }
            TextButton(onClick = onArchive) { Text(if (p.archived) "Вернуть из архива" else "В архив") }
            TextButton(onClick = onDelete) { Text("Удалить") }
        }
        if (accounts.isEmpty()) {
            Text(
                "Счетов нет",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        accounts.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${brokerLabel(a.broker)} · ${kindLabel(a.kind)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onDeleteAccount(a) }) { Text("Удалить") }
            }
        }
        TextButton(onClick = onAddAccount) { Text("Добавить счёт") }
    }
    Hairline()
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Название") }, singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun AccountDialog(onDismiss: () -> Unit, onConfirm: (String, Broker, AccountKind) -> Unit) {
    var name by remember { mutableStateOf("") }
    var broker by remember { mutableStateOf(Broker.TINKOFF) }
    var kind by remember { mutableStateOf(AccountKind.BROKER) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый счёт") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Название счёта") }, singleLine = true,
                )
                Text("Брокер", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Broker.entries.forEach { b ->
                        FilterChip(label = brokerLabel(b.name), selected = broker == b, onClick = { broker = b })
                    }
                }
                Text("Тип счёта", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AccountKind.entries.forEach { k ->
                        FilterChip(label = kindLabel(k.name), selected = kind == k, onClick = { kind = k })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, broker, kind) }, enabled = name.isNotBlank()) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
