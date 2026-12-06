package ru.portfolio.app.ui.quick

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.components.Hairline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickActionsSheet(
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onAddOperation: () -> Unit,
    onAddGoal: () -> Unit,
    onJournal: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "Быстрые действия",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            ActionItem("Импорт отчёта", "Загрузить PDF или XLSX брокера") { onDismiss(); onImport() }
            Hairline()
            ActionItem("Добавить операцию", "Сделка, выплата или движение денег") { onDismiss(); onAddOperation() }
            Hairline()
            ActionItem("Цель", "Задать или изменить цель портфеля") { onDismiss(); onAddGoal() }
            Hairline()
            ActionItem("Журнал", "Все операции портфеля") { onDismiss(); onJournal() }
        }
    }
}

@Composable
private fun ActionItem(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
