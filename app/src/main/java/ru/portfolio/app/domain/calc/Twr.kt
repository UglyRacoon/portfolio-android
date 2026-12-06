package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.SeriesPoint
import kotlin.math.pow

/**
 * TWR по дням: r_t = (V_t − F_t) / V_{t−1} − 1, поток дня считается внесённым в конце дня.
 * Если V_{t−1} < 1 ₽, r_t = 0 и цепочка продолжается со следующего дня.
 */
object Twr {

    class Chain(val dates: IntArray, val index: DoubleArray, val daily: DoubleArray) {
        val size: Int get() = dates.size

        fun isEmpty(): Boolean = dates.isEmpty()

        private fun indexOf(date: Int): Int {
            val r = java.util.Arrays.binarySearch(dates, date)
            val i = if (r >= 0) r else -r - 1
            return i.coerceIn(0, dates.lastIndex)
        }

        /** Накопленная доходность за весь период (дробь). */
        fun total(): Double? = if (isEmpty()) null else index.last() / index.first() - 1.0

        /** Накопленная доходность между датами: от конца дня from до конца дня to. */
        fun growth(from: Int, to: Int): Double? {
            if (isEmpty()) return null
            val a = indexOf(from)
            val b = indexOf(to)
            if (b < a || index[a] <= 0.0) return null
            return index[b] / index[a] - 1.0
        }

        /** Ряд, нормированный на 100 в дату from. */
        fun rebased(from: Int): List<SeriesPoint> {
            if (isEmpty()) return emptyList()
            val a = indexOf(from)
            val base = index[a]
            if (base <= 0.0) return emptyList()
            return (a until size).map { SeriesPoint(dates[it], index[it] / base * 100.0) }
        }
    }

    fun chain(h: DailyHistory): Chain {
        val n = h.size
        val index = DoubleArray(n)
        val daily = DoubleArray(n)
        var acc = 100.0
        for (i in 0 until n) {
            val r = if (i == 0) {
                0.0
            } else {
                val prev = h.value[i - 1]
                if (prev < 1_000.0) 0.0 else ((h.value[i] - h.flow[i]) / prev - 1.0).coerceIn(-0.95, 1.0)
            }
            daily[i] = r
            acc *= 1.0 + r
            index[i] = acc
        }
        return Chain(h.dates, index, daily)
    }

    /** Годовая TWR только при периоде от года, иначе null (показывается накопленная). */
    fun annualized(total: Double, days: Int): Double? {
        if (days < 365 || total <= -1.0) return null
        return (1.0 + total).pow(365.0 / days) - 1.0
    }
}
