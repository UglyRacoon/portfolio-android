package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.ComparisonStats
import ru.portfolio.app.domain.model.SeriesPoint
import java.util.TreeMap

/** Ряд индекса (IMOEX или MCFTR). Выходные и пропуски: последнее известное значение. */
class IndexLookup(series: List<SeriesPoint>) {
    private val map = TreeMap<Int, Double>().also { m -> series.forEach { m[it.date] = it.value } }

    val isEmpty: Boolean get() = map.isEmpty()

    fun at(date: Int): Double? {
        if (map.isEmpty()) return null
        return (map.floorEntry(date) ?: map.firstEntry()).value
    }
}

object Benchmark {

    /** «Если бы вносили в индекс»: units += F / index, значение = units × index, units ≥ 0. */
    class Replica(val dates: IntArray, val values: DoubleArray, val xirr: Double?)

    fun normalized(index: IndexLookup, dates: IntArray, from: Int): List<SeriesPoint> {
        val base = index.at(from) ?: return emptyList()
        if (base <= 0.0) return emptyList()
        val out = ArrayList<SeriesPoint>()
        for (d in dates) {
            if (d < from) continue
            val v = index.at(d) ?: continue
            out.add(SeriesPoint(d, v / base * 100.0))
        }
        return out
    }

    fun replica(h: DailyHistory, index: IndexLookup, from: Int): Replica? {
        if (h.isEmpty() || index.isEmpty) return null
        val i0 = h.indexOfDate(from)
        val p0 = index.at(h.dates[i0]) ?: return null
        if (p0 <= 0.0) return null
        val count = h.size - i0
        val dates = IntArray(count)
        val values = DoubleArray(count)
        var units = h.value[i0].coerceAtLeast(0.0) / p0
        dates[0] = h.dates[i0]
        values[0] = units * p0
        val flows = ArrayList<XirrFlow>()
        flows.add(XirrFlow(h.dates[i0], -h.value[i0]))
        for (i in i0 + 1 until h.size) {
            val j = i - i0
            dates[j] = h.dates[i]
            val p = index.at(h.dates[i])
            if (p == null || p <= 0.0) {
                values[j] = values[j - 1]
                continue
            }
            val f = h.flow[i]
            if (f != 0.0) {
                units = (units + f / p).coerceAtLeast(0.0)
                flows.add(XirrFlow(h.dates[i], -f))
            }
            values[j] = units * p
        }
        flows.add(XirrFlow(dates.last(), values.last()))
        return Replica(dates, values, Xirr.solve(flows))
    }

    fun compare(
        h: DailyHistory,
        chain: Twr.Chain,
        index: IndexLookup,
        from: Int,
        portfolioXirr: Double?
    ): ComparisonStats {
        if (h.isEmpty()) return ComparisonStats(null, null, null, portfolioXirr, null)
        val last = h.dates.last()
        val twr = chain.growth(from, last)
        val p0 = index.at(from)
        val p1 = index.at(last)
        val idxReturn = if (p0 != null && p1 != null && p0 > 0.0) p1 / p0 - 1.0 else null
        val alpha = if (twr != null && idxReturn != null) (twr - idxReturn) * 100.0 else null
        return ComparisonStats(twr, idxReturn, alpha, portfolioXirr, replica(h, index, from)?.xirr)
    }
}
