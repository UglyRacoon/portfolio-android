package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import java.util.TreeMap

class PriceBook(history: Map<Long, List<SeriesPoint>>) {
    private val maps: Map<Long, TreeMap<Int, Double>> = history.mapValues { (_, list) ->
        TreeMap<Int, Double>().also { m -> list.forEach { m[it.date] = it.value } }
    }

    fun priceAt(id: Long, date: Int): Double? = maps[id]?.floorEntry(date)?.value

    fun lastDate(id: Long): Int? = maps[id]?.takeIf { it.isNotEmpty() }?.lastKey()
}

/** Рыночные данные из кэша Room. Исторические цены MOEX сырые, без поправки на сплиты. */
class MarketData(
    val instruments: Map<Long, Instrument>,
    val quotes: Map<Long, Quote>,
    history: Map<Long, List<SeriesPoint>>,
    val actions: List<CorporateAction>,
    val bondPayments: Map<Long, List<BondPayment>>,
    val dividends: Map<Long, List<DividendEvent>>,
    val fx: FxConverter
) {
    val prices = PriceBook(history)
    private val couponsBy = bondPayments.mapValues { (_, list) ->
        list.filter { it.kind == BondPaymentKind.COUPON }.sortedBy { it.payDate }
    }
    private val amortBy = bondPayments.mapValues { (_, list) ->
        list.filter { it.kind == BondPaymentKind.AMORT }.sortedBy { it.payDate }
    }

    fun payments(id: Long): List<BondPayment> = bondPayments[id].orEmpty()

    fun faceAt(inst: Instrument, date: Int): BigDecimal {
        val initial = inst.initialFace ?: inst.faceValue ?: DEFAULT_FACE
        return BondMath.faceAtSorted(initial, amortBy[inst.id].orEmpty(), date)
    }

    fun faceNow(inst: Instrument, date: Int): BigDecimal = inst.faceValue ?: faceAt(inst, date)

    fun fxAt(currency: String, date: Int, today: Int): BigDecimal =
        if (date >= today) fx.rateNowOrOne(currency) else fx.rateOrOne(currency, date)

    /** На сегодня берётся котировка (last, затем prevClose), иначе последняя цена истории. */
    fun priceAt(id: Long, date: Int, today: Int): BigDecimal? {
        if (date >= today) quotes[id]?.effectivePrice?.let { return it }
        return prices.priceAt(id, date)?.let { BigDecimal.valueOf(it) }
    }

    fun accruedUnit(inst: Instrument, date: Int, today: Int): BigDecimal {
        if (!inst.isBond) return BigDecimal.ZERO
        if (date >= today) quotes[inst.id]?.accruedPerUnit?.let { return it }
        return BondMath.accruedAtSorted(couponsBy[inst.id].orEmpty(), inst.couponPeriod, date) ?: BigDecimal.ZERO
    }

    fun cleanUnit(inst: Instrument, price: BigDecimal, date: Int, today: Int): BigDecimal =
        if (!inst.isBond) price
        else BondMath.cleanPerBond(price, if (date >= today) faceNow(inst, date) else faceAt(inst, date))

    fun dirtyUnit(inst: Instrument, price: BigDecimal, date: Int, today: Int): BigDecimal =
        cleanUnit(inst, price, date, today) + accruedUnit(inst, date, today)

    /** Быстрый путь для дневного ряда: без BigDecimal-делений на каждый день. */
    fun dirtyUnitValue(inst: Instrument, price: BigDecimal, date: Int, today: Int): Double {
        if (!inst.isBond) return price.toDouble()
        val face = if (date >= today) faceNow(inst, date) else faceAt(inst, date)
        return price.toDouble() * face.toDouble() / 100.0 + accruedUnitValue(inst, date, today)
    }

    fun accruedUnitValue(inst: Instrument, date: Int, today: Int): Double {
        if (!inst.isBond) return 0.0
        if (date >= today) quotes[inst.id]?.accruedPerUnit?.let { return it.toDouble() }
        val coupons = couponsBy[inst.id].orEmpty()
        if (coupons.isEmpty()) return 0.0
        var lo = 0
        var hi = coupons.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (coupons[mid].payDate <= date) lo = mid + 1 else hi = mid
        }
        val next = coupons.getOrNull(lo) ?: return 0.0
        val start = coupons.getOrNull(lo - 1)?.payDate
            ?: inst.couponPeriod?.let { next.payDate - it }
            ?: return 0.0
        val len = next.payDate - start
        if (len <= 0) return 0.0
        val d = date.coerceIn(start, next.payDate)
        return next.perBond.toDouble() * (d - start) / len
    }

    companion object {
        val DEFAULT_FACE: BigDecimal = BigDecimal(1000)
    }
}

/** Дневной ряд: стоимость на конец дня и внешний поток дня (пополнение +, вывод −). Календарные дни. */
class DailyHistory(val dates: IntArray, val value: DoubleArray, val flow: DoubleArray) {
    val size: Int get() = dates.size

    fun isEmpty(): Boolean = dates.isEmpty()

    fun indexOfDate(date: Int): Int {
        if (dates.isEmpty()) return 0
        val r = java.util.Arrays.binarySearch(dates, date)
        val i = if (r >= 0) r else -r - 1
        return i.coerceAtMost(dates.lastIndex)
    }

    fun contributed(): DoubleArray {
        val out = DoubleArray(size)
        var acc = 0.0
        for (i in 0 until size) {
            acc += flow[i]
            out[i] = acc
        }
        return out
    }

    fun points(): List<ValuePoint> {
        val c = contributed()
        return List(size) { ValuePoint(dates[it], value[it], c[it]) }
    }
}

object PortfolioHistory {

    private data class QKey(val accountId: Long, val instrumentId: Long)

    /**
     * flows: потоки выбранного режима (A или B), TERMINAL игнорируется; F_t = −Σ amount за день.
     * withCash: в стоимость входят денежные остатки (режим A), иначе только бумаги (режим B).
     */
    fun compute(
        operations: List<Operation>,
        market: MarketData,
        flows: List<CashFlow>,
        withCash: Boolean,
        today: Int
    ): DailyHistory {
        val ops = operations.filter { it.tradeDate <= today }.sortedWith(OperationOrder)
        if (ops.isEmpty()) return DailyHistory(IntArray(0), DoubleArray(0), DoubleArray(0))
        val start = ops.first().tradeDate
        val n = today - start + 1

        val flowByDay = DoubleArray(n)
        for (f in flows) {
            if (f.kind == FlowKind.TERMINAL || f.date < start || f.date > today) continue
            flowByDay[f.date - start] -= f.amountMinor / 100.0
        }

        val acts = market.actions
            .filter { it.exDate in start..today && it.num > 0 && it.den > 0 }
            .sortedBy { it.exDate }
        var ai = 0
        var oi = 0
        val qty = HashMap<QKey, Double>()
        val cash = HashMap<String, Double>()
        val lastOpPrice = HashMap<Long, BigDecimal>()
        val dates = IntArray(n)
        val values = DoubleArray(n)

        for (k in 0 until n) {
            val d = start + k
            while (ai < acts.size && acts[ai].exDate <= d) {
                applyAction(qty, acts[ai])
                ai++
            }
            while (oi < ops.size && ops[oi].tradeDate <= d) {
                applyOp(ops[oi], qty, cash, lastOpPrice)
                oi++
            }
            dates[k] = d
            values[k] = valueAt(d, today, market, qty, cash, lastOpPrice, withCash)
        }
        return DailyHistory(dates, values, flowByDay)
    }

    private fun applyAction(qty: MutableMap<QKey, Double>, a: CorporateAction) {
        val keys = qty.keys.filter { it.instrumentId == a.instrumentId }
        for (key in keys) {
            val q = qty.getValue(key)
            if (a.type == CorporateActionType.ISIN_SWAP) {
                val newId = a.newInstrumentId ?: continue
                qty.remove(key)
                val nk = QKey(key.accountId, newId)
                qty[nk] = (qty[nk] ?: 0.0) + q
            } else {
                qty[key] = q * a.num / a.den
            }
        }
    }

    private fun applyOp(
        op: Operation,
        qty: MutableMap<QKey, Double>,
        cash: MutableMap<String, Double>,
        lastOpPrice: MutableMap<Long, BigDecimal>
    ) {
        val delta = CashLedger.cashDelta(op)
        if (delta != 0L) {
            val cur = Cur.normalize(op.currency)
            cash[cur] = (cash[cur] ?: 0.0) + delta / 100.0
        }
        val id = op.instrumentId ?: return
        val key = QKey(op.accountId, id)
        val q = op.qty?.toDouble()
        when (op.type) {
            OperationType.BUY -> {
                if (q != null) qty[key] = (qty[key] ?: 0.0) + q
                op.price?.let { lastOpPrice[id] = it }
            }
            OperationType.TRANSFER_IN -> if (q != null) qty[key] = (qty[key] ?: 0.0) + q
            OperationType.SELL -> {
                if (q != null) qty[key] = (qty[key] ?: 0.0) - q
                op.price?.let { lastOpPrice[id] = it }
            }
            OperationType.TRANSFER_OUT -> if (q != null) qty[key] = (qty[key] ?: 0.0) - q
            OperationType.REDEMPTION, OperationType.WRITE_OFF ->
                qty[key] = if (q == null) 0.0 else (qty[key] ?: 0.0) - q
            else -> Unit
        }
    }

    private fun valueAt(
        d: Int,
        today: Int,
        market: MarketData,
        qty: Map<QKey, Double>,
        cash: Map<String, Double>,
        lastOpPrice: Map<Long, BigDecimal>,
        withCash: Boolean
    ): Double {
        val perInstrument = HashMap<Long, Double>()
        for ((k, q) in qty) {
            if (q > 1e-9) perInstrument[k.instrumentId] = (perInstrument[k.instrumentId] ?: 0.0) + q
        }
        var total = 0.0
        for ((id, q) in perInstrument) {
            val inst = market.instruments[id] ?: continue
            val price = market.priceAt(id, d, today) ?: lastOpPrice[id] ?: continue
            val unit = market.dirtyUnitValue(inst, price, d, today)
            total += q * unit * market.fxAt(Cur.normalize(inst.currency), d, today).toDouble()
        }
        if (withCash) {
            for ((cur, amount) in cash) total += amount * market.fxAt(cur, d, today).toDouble()
        }
        return total
    }
}
