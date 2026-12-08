package ru.portfolio.app.ui.goal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.portfolio.app.ui.components.EmptyState
import ru.portfolio.app.ui.components.FilterChip
import ru.portfolio.app.ui.components.PortfolioCard
import ru.portfolio.app.ui.components.SectionHeader
import ru.portfolio.app.ui.components.formatMoney
import ru.portfolio.app.ui.charts.ProjectionChart
import ru.portfolio.app.ui.charts.TimeframeMenu
import kotlin.math.roundToInt

@Composable
fun GoalScreen(vm: GoalViewModel, modifier: Modifier = Modifier) {
    val ui by vm.ui.collectAsState()
    val f = ui.form
    var projectionYears by remember { mutableIntStateOf(0) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader("Финансовая цель")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(label = "Капитал", selected = f.type == "CAPITAL", onClick = { vm.edit { it.copy(type = "CAPITAL") } })
            FilterChip(label = "Доход в месяц", selected = f.type == "MONTHLY_INCOME", onClick = { vm.edit { it.copy(type = "MONTHLY_INCOME") } })
        }
        NumField(if (f.type == "CAPITAL") "Целевой капитал, ₽" else "Желаемый доход в месяц, ₽", f.target) { v ->
            vm.edit { it.copy(target = v) }
        }
        NumField("Дата цели (дд.мм.гггг), необязательно", f.date, isError = ui.dateError) { v ->
            vm.edit { it.copy(date = v) }
        }
        NumField("Ежемесячный взнос, ₽", f.contrib) { v -> vm.edit { it.copy(contrib = v) } }
        NumField("Рост взноса в год, %", f.contribGrowth) { v -> vm.edit { it.copy(contribGrowth = v) } }
        NumField("Ожидаемая доходность, % годовых", f.returnPct) { v -> vm.edit { it.copy(returnPct = v) } }
        NumField("Инфляция, % годовых", f.inflation) { v -> vm.edit { it.copy(inflation = v) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Реинвестировать доход", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = f.reinvest, onCheckedChange = { c -> vm.edit { it.copy(reinvest = c) } })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::save) { Text("Сохранить") }
            if (ui.hasGoal) OutlinedButton(onClick = vm::delete) { Text("Удалить цель") }
        }
        ui.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionHeader("Прогноз")
        val r = ui.result
        if (r == null) {
            EmptyState("Прогноза пока нет", description = "Укажите целевую сумму и корректную дату, чтобы увидеть расчёт")
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Сценарии", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TimeframeMenu(projectionYears, listOf(1, 3, 5, 0), { y -> if (y == 0) "До цели" else "$y г" }, onSelected = {
                        projectionYears = it
                    })
                }
                val visibleScenarios = r.scenarios.map { line ->
                    line.copy(points = if (projectionYears == 0) line.points else line.points.filter { it.x <= projectionYears.toFloat() })
                }.filter { it.points.isNotEmpty() }
                ProjectionChart(
                    scenarios = visibleScenarios, goal = r.goal,
                    xFormatter = { x -> "${x.toInt()} г${((x - x.toInt()) * 12).toInt().takeIf { it > 0 }?.let { " $it мес." } ?: ""}" },
                    reachFormatter = { x -> "${x.toInt()} г${((x - x.toInt()) * 12).toInt().takeIf { it > 0 }?.let { " $it мес." } ?: ""}" },
                )
            }
            PortfolioCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val y = r.yearsToTarget
                    Text(
                        when {
                            y == null -> "При текущих параметрах цель не достигается в горизонте расчёта"
                            y <= 0.0 -> "Цель уже достигнута"
                            else -> "Достижение цели через ${yearsText(y)}"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val need = r.requiredContribMinor
                    Text(
                        when {
                            need != null -> "Нужный взнос: ${formatMoney(need)} в месяц"
                            !r.hasDate -> "Укажите дату цели, чтобы рассчитать нужный взнос"
                            else -> "Нужный взнос рассчитать не удалось"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun NumField(label: String, value: String, isError: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun plural(n: Int, one: String, few: String, many: String): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> many
        m10 == 1 -> one
        m10 in 2..4 -> few
        else -> many
    }
}

private fun yearsText(y: Double): String {
    val months = (y * 12).roundToInt()
    val yy = months / 12
    val mm = months % 12
    val parts = buildList {
        if (yy > 0) add("$yy ${plural(yy, "год", "года", "лет")}")
        if (mm > 0) add("$mm мес.")
    }
    return parts.joinToString(" ").ifEmpty { "менее месяца" }
}
