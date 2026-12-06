package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.Cur
import ru.portfolio.app.domain.model.Money
import ru.portfolio.app.domain.model.mul
import ru.portfolio.app.domain.model.quot
import java.math.BigDecimal
import java.util.TreeMap

data class FxPoint(val currency: String, val date: Int, val rate: BigDecimal)

/**
 * Курсы: рубли за 1 единицу валюты. На дату берётся последний известный курс (≤ d),
 * то есть выходные и праздники переносятся вперёд. Для «сейчас» используется spot.
 */
class FxConverter(
    val baseCurrency: String = Cur.RUB,
    points: List<FxPoint> = emptyList(),
    private val spot: Map<String, BigDecimal> = emptyMap()
) {
    private val series: Map<String, TreeMap<Int, BigDecimal>> =
        points.groupBy { Cur.normalize(it.currency) }.mapValues { (_, list) ->
            TreeMap<Int, BigDecimal>().also { m -> list.forEach { p -> m[p.date] = p.rate } }
        }

    private val missing = LinkedHashSet<String>()

    /** Валюты, для которых курс не нашёлся (подставлена единица). */
    val missingCurrencies: Set<String> get() = missing

    fun rate(currency: String, date: Int): BigDecimal? {
        val c = Cur.normalize(currency)
        if (c == baseCurrency) return BigDecimal.ONE
        val m = series[c]
        if (m != null && m.isNotEmpty()) {
            val e = m.floorEntry(date) ?: m.firstEntry()
            return e.value
        }
        return spot[c]
    }

    fun rateOrOne(currency: String, date: Int): BigDecimal {
        val r = rate(currency, date)
        if (r == null) {
            missing.add(Cur.normalize(currency))
            return BigDecimal.ONE
        }
        return r
    }

    fun rateNow(currency: String): BigDecimal? {
        val c = Cur.normalize(currency)
        if (c == baseCurrency) return BigDecimal.ONE
        return spot[c] ?: series[c]?.takeIf { it.isNotEmpty() }?.lastEntry()?.value
    }

    fun rateNowOrOne(currency: String): BigDecimal {
        val r = rateNow(currency)
        if (r == null) {
            missing.add(Cur.normalize(currency))
            return BigDecimal.ONE
        }
        return r
    }

    fun toBase(amount: BigDecimal, currency: String, date: Int): BigDecimal =
        if (Cur.normalize(currency) == baseCurrency) amount else amount.mul(rateOrOne(currency, date))

    fun toBaseMinor(minor: Long, currency: String, date: Int): Long =
        if (Cur.normalize(currency) == baseCurrency) minor
        else Money.toMinor(Money.fromMinor(minor).mul(rateOrOne(currency, date)))

    fun toBaseNowMinor(minor: Long, currency: String): Long =
        if (Cur.normalize(currency) == baseCurrency) minor
        else Money.toMinor(Money.fromMinor(minor).mul(rateNowOrOne(currency)))

    fun convert(amount: BigDecimal, from: String, to: String, date: Int): BigDecimal {
        val f = Cur.normalize(from)
        val t = Cur.normalize(to)
        if (f == t) return amount
        return amount.mul(rateOrOne(f, date)).quot(rateOrOne(t, date))
    }
}
