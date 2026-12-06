package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.GoalTargetType
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.pow

/**
 * Параметры цели. Суммы в рублях (Double допустим для проекции). Проценты в процентах.
 * target: капитал либо желаемый пассивный доход в месяц (по типу цели). taxRate: доля, 0,13.
 */
data class GoalParams(
    val startValue: Double,
    val targetType: GoalTargetType,
    val target: Double,
    val monthlyContrib: Double,
    val contribGrowthPct: Double,
    val returnPct: Double,
    val dividendYieldPct: Double,
    val taxRate: Double,
    val inflationPct: Double,
    val realTerms: Boolean,
    val horizonMonths: Int = 600
)

enum class ProjectionKind(val label: String) {
    NO_CONTRIB("Без пополнений"),
    CONTRIB("С пополнениями"),
    CONTRIB_REINVEST("С пополнениями и реинвестом")
}

/** values[k]: капитал через k месяцев; payouts[k]: накопленные выплаты нетто (в линии с реинвестом информативно). */
class ProjectionLine(
    val kind: ProjectionKind,
    val values: DoubleArray,
    val payouts: DoubleArray,
    val reachMonth: Int?
)

class GoalResult(
    val lines: List<ProjectionLine>,
    val targetCapital: Double?,
    val achievedNow: Boolean,
    val closedFormMonths: Double?,
    val monthlyRate: Double,
    val monthlyIncomeNow: Double
) {
    fun line(kind: ProjectionKind): ProjectionLine = lines.first { it.kind == kind }
}

object GoalProjection {

    private class Derived(p: GoalParams) {
        val yNet = p.dividendYieldPct / 100.0 * (1.0 - p.taxRate)
        val gp = p.returnPct / 100.0 - p.dividendYieldPct / 100.0
        val gc = p.contribGrowthPct / 100.0
        val monthlyInfl = (1.0 + p.inflationPct / 100.0).coerceAtLeast(1e-6).pow(1.0 / 12.0)
        val rmNet = (1.0 + gp + yNet).coerceAtLeast(1e-6).pow(1.0 / 12.0) - 1.0
        val rmEff = if (p.realTerms) (1.0 + rmNet) / monthlyInfl - 1.0 else rmNet
        val targetCapital: Double? = when (p.targetType) {
            GoalTargetType.CAPITAL -> p.target
            GoalTargetType.MONTHLY_INCOME -> if (yNet > 0.0) 12.0 * p.target / yNet else null
        }
    }

    fun project(p: GoalParams): GoalResult {
        val d = Derived(p)
        val horizon = p.horizonMonths.coerceIn(1, 600)
        val lines = ProjectionKind.entries.map { simulate(p, d, it, horizon) }
        val closed = d.targetCapital?.let { closedFormMonths(p.startValue, it, p.monthlyContrib, d.rmEff) }
        val achieved = d.targetCapital?.let { p.startValue >= it } ?: false
        return GoalResult(lines, d.targetCapital, achieved, closed, d.rmEff, p.startValue * d.yNet / 12.0)
    }

    private fun simulate(p: GoalParams, d: Derived, kind: ProjectionKind, horizon: Int): ProjectionLine {
        val values = DoubleArray(horizon + 1)
        val payouts = DoubleArray(horizon + 1)
        var v = p.startValue
        var w = 0.0
        values[0] = v
        for (k in 0 until horizon) {
            val contrib = if (kind == ProjectionKind.NO_CONTRIB) 0.0 else {
                val base = p.monthlyContrib * (1.0 + d.gc).pow(k / 12)
                if (p.realTerms) base * d.monthlyInfl.pow(k + 1) else base
            }
            w += v * d.yNet / 12.0
            v = if (kind == ProjectionKind.CONTRIB_REINVEST) v * (1.0 + d.rmNet) + contrib
            else v * (1.0 + d.gp / 12.0) + contrib
            values[k + 1] = v
            payouts[k + 1] = w
        }
        if (p.realTerms) {
            for (k in 0..horizon) {
                val f = d.monthlyInfl.pow(k)
                values[k] /= f
                payouts[k] /= f
            }
        }
        val target = d.targetCapital
        val reach = if (target == null) null else values.indices.firstOrNull { values[it] >= target }
        return ProjectionLine(kind, values, payouts, reach)
    }

    /** n = ln((T + c/rm) / (V0 + c/rm)) / ln(1 + rm); при rm = 0: (T − V0) / c. Сверка с симуляцией. */
    fun closedFormMonths(v0: Double, target: Double, contrib: Double, rm: Double): Double? {
        if (v0 >= target) return 0.0
        if (abs(rm) < 1e-12) return if (contrib > 0.0) (target - v0) / contrib else null
        val ratio = (target + contrib / rm) / (v0 + contrib / rm)
        if (!ratio.isFinite() || ratio <= 0.0) return null
        val n = ln(ratio) / ln1p(rm)
        return if (n.isFinite() && n >= 0.0) n else null
    }

    /** c = (T − V0 (1+rm)^n) × rm / ((1+rm)^n − 1); при rm = 0: (T − V0) / n. */
    fun requiredContribution(v0: Double, target: Double, months: Int, rm: Double): Double? {
        if (months <= 0) return null
        val g = (1.0 + rm).pow(months)
        val need = target - v0 * g
        if (need <= 0.0) return 0.0
        return if (abs(rm) < 1e-12) need / months else need * rm / (g - 1.0)
    }

    /** Нужный ежемесячный взнос (в сегодняшних деньгах при realTerms) для достижения цели за months. */
    fun requiredContribution(p: GoalParams, months: Int): Double? {
        val d = Derived(p)
        val target = d.targetCapital ?: return null
        return requiredContribution(p.startValue, target, months, d.rmEff)
    }

    fun monthsUntil(today: Int, targetDate: Int): Int =
        ChronoUnit.MONTHS.between(today.asLocalDate, targetDate.asLocalDate).toInt()

    /** Доходность по умолчанию: XIRR за период от года, иначе 12 %. */
    fun defaultReturnPct(xirr: Double?, periodDays: Int): Double =
        if (xirr != null && periodDays >= 365 && xirr > -0.5 && xirr < 1.0) xirr * 100.0 else 12.0
}
