package ru.portfolio.app.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.portfolio.app.domain.model.ThemeMode
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.Hairline
import java.math.BigDecimal

private fun themeLabel(m: ThemeMode): String = when (m) {
    ThemeMode.SYSTEM -> "Системная"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
    else -> m.name
}

private fun parseNum(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
) {
    val s by vm.settings.collectAsState()
    var taxText by remember { mutableStateOf(BigDecimal.valueOf(s.taxRate).movePointRight(2).stripTrailingZeros().toPlainString()) }
    var growthText by remember { mutableStateOf(BigDecimal.valueOf(s.dividendGrowthPct).stripTrailingZeros().toPlainString()) }
    var confirmReset by remember { mutableStateOf(false) }
    var resetDone by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)

        Section("Оформление")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { m ->
                FilterChip(label = themeLabel(m), selected = s.theme == m, onClick = { vm.setTheme(m) })
            }
        }
        Hairline()

        Section("Налоги")
        SwitchRow(
            "Прогрессивная шкала НДФЛ", "Ставка 13% и 15% и выше в зависимости от дохода за год",
            s.progressiveTax, vm::setProgressive,
        )
        OutlinedTextField(
            value = taxText,
            onValueChange = { v ->
                taxText = v
                val d = parseNum(v)
                if (d != null && d >= 0.0 && d <= 100.0) vm.setTaxRate(Math.round(d * 100) / 10000.0)
            },
            label = { Text("Ставка НДФЛ") },
            suffix = { Text("%") },
            enabled = !s.progressiveTax,
            supportingText = { Text(if (s.progressiveTax) "Используется прогрессивная шкала" else "От 0 до 100") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Hairline()

        Section("Данные и расчёты")
        SwitchRow(
            "Данные SmartLab", "Использовать SmartLab как дополнительный источник данных",
            s.smartLabEnabled, vm::setSmartLab,
        )
        SwitchRow(
            "Учитывать проценты", "Включать проценты на остаток в доходность и аналитику",
            s.includeInterest, vm::setIncludeInterest,
        )
        OutlinedTextField(
            value = growthText,
            onValueChange = { v ->
                growthText = v
                val d = parseNum(v)
                if (d != null && d >= -100.0 && d <= 1000.0) vm.setDividendGrowth(d)
            },
            label = { Text("Рост дивидендов в прогнозе") },
            suffix = { Text("% в год") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Интервал обновления котировок", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 3, 6, 12, 24).forEach { h ->
                FilterChip(label = "$h ч", selected = s.refreshIntervalHours == h, onClick = { vm.setInterval(h) })
            }
        }
        Hairline()

        Section("Сброс данных")
        Text(
            "Резервное копирование не поддерживается: данные хранятся только на этом устройстве. " +
                "После сброса восстановить их будет невозможно.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { confirmReset = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Сбросить все данные") }
        if (resetDone) {
            Text("Данные сброшены.", style = MaterialTheme.typography.bodyMedium)
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить все данные?") },
            text = {
                Text(
                    "Будут удалены все портфели, счета и операции, а настройки вернутся к значениям по умолчанию. " +
                        "Резервная копия не создаётся, действие необратимо.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.resetAll {
                        taxText = "13"
                        growthText = "0"
                        resetDone = true
                    }
                }) { Text("Сбросить") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } },
        )
    }
}
