package ru.portfolio.app.ui.goal

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.portfolio.app.data.db.GoalEntity
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.calc.GoalParams
import ru.portfolio.app.domain.calc.GoalProjection
import ru.portfolio.app.domain.calc.ProjectionKind
import ru.portfolio.app.ui.charts.ProjectionChart
import ru.portfolio.app.ui.common.dateInt
import ru.portfolio.app.ui.common.dateOf
import ru.portfolio.app.ui.common.numOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

data class GoalForm(
    val type: String = "CAPITAL",
    val target: String = "",
    val date: String = "",
    val contrib: String = "",
    val contribGrowth: String = "0",
    val returnPct: String = "10",
    val inflation: String = "7",
    val reinvest: Boolean = true,
)

/** Данные для графика; сам график рисует экран. */
data class GoalResultUi(
    val yearsToTarget: Double?,
    val requiredContribMinor: Long?,
    val hasDate: Boolean,
    val scenarios: List<ru.portfolio.app.ui.charts.ChartSeries>,
    val goal: Double?,
)

data class GoalUi(
    val form: GoalForm = GoalForm(),
    val hasGoal: Boolean = false,
    val dateError: Boolean = false,
    val result: GoalResultUi? = null,
    val message: String? = null,
)

class GoalViewModel(
    private val portfolioId: Long,
    private val portfolios: PortfolioRepository,
    private val analytics: AnalyticsRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(GoalUi())
    val ui: StateFlow<GoalUi> = _ui.asStateFlow()
    private var startMinor = 0L

    init {
        viewModelScope.launch {
            startMinor = runCatching { analytics.analyze(portfolioId).rows.sumOf { it.valueMinor } }.getOrDefault(0L)
            recompute()
        }
        viewModelScope.launch {
            val g = portfolios.observeGoal(portfolioId).first()
            if (g != null) _ui.update { it.copy(form = toForm(g), hasGoal = true) }
            recompute()
        }
    }

    fun edit(transform: (GoalForm) -> GoalForm) {
        _ui.update { it.copy(form = transform(it.form), message = null) }
        recompute()
    }

    fun save() {
        val f = _ui.value.form
        val target = rub(f.target)
        val date = parseDate(f.date)
        when {
            target == null || target <= 0 -> return msg("Укажите целевую сумму")
            f.date.isNotBlank() && date == null -> return msg("Дата должна быть в формате дд.мм.гггг")
        }
        viewModelScope.launch {
            portfolios.saveGoal(
                GoalEntity(
                    portfolioId = portfolioId,
                    targetType = f.type,
                    targetMinor = target ?: 0L,
                    targetDate = date?.let { dateInt(it) },
                    monthlyContribMinor = rub(f.contrib) ?: 0L,
                    contribGrowthPct = dbl(f.contribGrowth),
                    returnPct = dbl(f.returnPct),
                    inflationPct = dbl(f.inflation),
                    reinvest = f.reinvest,
                ),
            )
            _ui.update { it.copy(hasGoal = true, message = "Цель сохранена") }
        }
    }

    fun delete() {
        viewModelScope.launch {
            portfolios.deleteGoal(portfolioId)
            _ui.update { GoalUi(message = "Цель удалена") }
            recompute()
        }
    }

    private fun msg(text: String) = _ui.update { it.copy(message = text) }

    private fun recompute() {
        val f = _ui.value.form
        val dateBad = f.date.isNotBlank() && parseDate(f.date) == null
        val res = if (dateBad) null else runCatching { project(f) }.getOrNull()
        _ui.update { it.copy(result = res, dateError = dateBad) }
    }

    private fun project(f: GoalForm): GoalResultUi? {
        val target = rub(f.target)?.takeIf { it > 0 } ?: return null
        val date = parseDate(f.date)
        // monthsUntil принимает epoch day, а не yyyyMMdd
        val months = if (date != null) {
            GoalProjection.monthsUntil(LocalDate.now().toEpochDay().toInt(), date.toEpochDay().toInt())
        } else 600
        val targetType = runCatching { ru.portfolio.app.domain.model.GoalTargetType.valueOf(f.type) }
            .getOrDefault(ru.portfolio.app.domain.model.GoalTargetType.CAPITAL)
        val params = GoalParams(
            startValue = startMinor / 100.0,
            targetType = targetType,
            target = target / 100.0,
            monthlyContrib = (rub(f.contrib) ?: 0L) / 100.0,
            contribGrowthPct = dbl(f.contribGrowth),
            returnPct = dbl(f.returnPct),
            dividendYieldPct = 0.0,
            taxRate = 0.13,
            inflationPct = dbl(f.inflation),
            realTerms = false,
            horizonMonths = months.coerceIn(1, 600),
        )
        val res = GoalProjection.project(params)
        val palette = listOf(0xFF2D52C4, 0xFF6D86D8, 0xFFA9B8E8).map { androidx.compose.ui.graphics.Color(it) }
        val scenarios = res.lines.mapIndexed { i, line ->
            ru.portfolio.app.ui.charts.ChartSeries(
                label = line.kind.label,
                points = line.values.mapIndexed { k, v ->
                    ru.portfolio.app.ui.charts.ChartPoint(k.toFloat(), v)
                },
                color = palette[i % palette.size],
            )
        }
        return GoalResultUi(
            yearsToTarget = res.line(ProjectionKind.CONTRIB).reachMonth?.div(12.0),
            requiredContribMinor = if (date != null) {
                GoalProjection.requiredContribution(params, months)?.let { (it * 100).toLong() }
            } else null,
            hasDate = date != null,
            scenarios = scenarios,
            goal = res.targetCapital,
        )
    }

    private fun toForm(g: GoalEntity) = GoalForm(
        type = g.targetType,
        target = rubText(g.targetMinor),
        date = dateOf(g.targetDate)?.format(DATE_FMT) ?: "",
        contrib = rubText(g.monthlyContribMinor),
        contribGrowth = numText(g.contribGrowthPct),
        returnPct = numText(g.returnPct),
        inflation = numText(g.inflationPct),
        reinvest = g.reinvest,
    )

    private fun parseDate(s: String): LocalDate? =
        if (s.isBlank()) null else runCatching { LocalDate.parse(s.trim(), DATE_FMT) }.getOrNull()

    private fun clean(s: String) = s.replace(" ", "").replace(',', '.')
    private fun dbl(s: String): Double = clean(s).toDoubleOrNull() ?: 0.0
    private fun rub(s: String): Long? =
        clean(s).toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

    private fun rubText(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).stripTrailingZeros().toPlainString()

    private fun numText(d: Double): String =
        BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
}
