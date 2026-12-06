package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.CashFlow
import ru.portfolio.app.domain.model.XirrMode
import ru.portfolio.app.domain.model.XirrResult
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.pow

data class XirrFlow(val date: Int, val amount: Double)

/** XIRR, ACT/365: решает Σ CF_i / (1 + r)^((t_i - t_0) / 365) = 0. */
object Xirr {

    private class Series(val tau: DoubleArray, val cf: DoubleArray) {
        fun f(r: Double): Double {
            val l = ln1p(r)
            var s = 0.0
            for (i in tau.indices) s += cf[i] * exp(-tau[i] * l)
            return s
        }

        fun df(r: Double): Double {
            val l = ln1p(r)
            var s = 0.0
            for (i in tau.indices) s -= tau[i] * cf[i] * exp(-tau[i] * l)
            return s / (1.0 + r)
        }
    }

    /** Сетка по ln(1 + r): от r = -0,99 до r = 100. */
    private val GRID: DoubleArray by lazy {
        val lo = ln(0.01)
        val hi = ln(101.0)
        val step = 0.04
        val n = ceil((hi - lo) / step).toInt()
        DoubleArray(n + 1) { i -> exp(minOf(lo + i * step, hi)) - 1.0 }
    }

    fun result(flows: List<CashFlow>, mode: XirrMode): XirrResult {
        val active = flows.filter { it.amountMinor != 0L }
        val period = if (active.isEmpty()) 0 else active.maxOf { it.date } - active.minOf { it.date }
        val rate = solve(active.map { XirrFlow(it.date, it.amountMinor / 100.0) })
        return XirrResult(rate, period, mode)
    }

    /**
     * Годовая ставка (0.12 = 12 %) либо null, если корня нет.
     * Нет ни одного оттока: null. Нет ни одного притока при наличии оттока: -1.0.
     */
    fun solve(flows: List<XirrFlow>): Double? {
        val byDay = java.util.TreeMap<Int, Double>()
        for (f in flows) {
            if (f.amount.isFinite()) byDay[f.date] = (byDay[f.date] ?: 0.0) + f.amount
        }
        val dates = byDay.entries.filter { it.value != 0.0 }.map { it.key }
        if (dates.isEmpty()) return null
        val amounts = dates.map { byDay.getValue(it) }
        if (amounts.none { it < 0.0 }) return null
        if (amounts.none { it > 0.0 }) return -1.0
        if (dates.size < 2) return null

        val scale = amounts.maxOf { abs(it) }
        val t0 = dates.first()
        val series = Series(
            DoubleArray(dates.size) { (dates[it] - t0) / 365.0 },
            DoubleArray(dates.size) { amounts[it] / scale }
        )

        val pos = series.cf.filter { it > 0.0 }.sum()
        val neg = -series.cf.filter { it < 0.0 }.sum()
        val span = (dates.last() - t0).coerceAtLeast(1)
        var guess = (pos / neg).pow(365.0 / span) - 1.0
        if (guess.isNaN()) guess = 0.1
        guess = guess.coerceIn(-0.9, 10.0)

        var best: Double? = null
        var prevR = GRID[0]
        var prevF = series.f(prevR)
        if (prevF == 0.0) best = prevR
        for (i in 1 until GRID.size) {
            val r = GRID[i]
            val fv = series.f(r)
            var cand: Double? = null
            if (fv == 0.0) {
                cand = r
            } else if (prevF != 0.0 && prevF * fv < 0.0) {
                cand = refine(series, prevR, r, prevF, guess)
            }
            if (cand != null && (best == null || abs(cand) < abs(best))) best = cand
            prevR = r
            prevF = fv
        }
        if (best != null) return best

        var lo = prevR
        var flo = prevF
        var hi = lo * 2.0
        while (hi <= 1e6) {
            val fh = series.f(hi)
            if (flo * fh < 0.0) return refine(series, lo, hi, flo, guess)
            lo = hi
            flo = fh
            hi *= 2.0
        }
        return null
    }

    /** Newton-Raphson внутри отрезка со сменой знака; шаг вне отрезка заменяется бисекцией. */
    private fun refine(s: Series, a: Double, b: Double, fa: Double, start: Double): Double {
        var lo = a
        var hi = b
        var flo = fa
        var r = if (start > lo && start < hi) start else (lo + hi) / 2.0
        for (iter in 0 until 300) {
            val fr = s.f(r)
            if (abs(fr) < 1e-12) return r
            if ((fr < 0.0) == (flo < 0.0)) {
                lo = r
                flo = fr
            } else {
                hi = r
            }
            val d = s.df(r)
            var next = if (d != 0.0 && d.isFinite()) r - fr / d else Double.NaN
            if (!(next > lo && next < hi)) next = (lo + hi) / 2.0
            if (abs(next - r) < 1e-13 * max(1.0, abs(r))) return next
            r = next
        }
        return r
    }
}
