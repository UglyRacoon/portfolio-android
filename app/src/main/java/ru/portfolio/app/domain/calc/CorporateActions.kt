package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.CorporateAction
import ru.portfolio.app.domain.model.CorporateActionType
import ru.portfolio.app.domain.model.Lot
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationOrder
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.domain.model.mul
import ru.portfolio.app.domain.model.quot
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Сплит num:den: qty' = qty * num / den, unitCost' = unitCost * den / num.
 * Применяется к лотам, открытым до exDate. Сделки на exDate и позже уже в новых единицах.
 */
object CorporateActions {

    /** lots: новые лоты; removed: дробные остатки, удалённые при округлении вниз. */
    data class Outcome(val lots: List<Lot>, val removed: List<Lot>)

    private fun isQtyChanging(a: CorporateAction): Boolean =
        a.type == CorporateActionType.SPLIT || a.type == CorporateActionType.BONUS

    private fun valid(a: CorporateAction): Boolean = a.num > 0 && a.den > 0

    fun scaleQty(qty: BigDecimal, a: CorporateAction): BigDecimal =
        qty.mul(BigDecimal(a.num)).quot(BigDecimal(a.den))

    fun scaleCost(cost: BigDecimal, a: CorporateAction): BigDecimal =
        cost.mul(BigDecimal(a.den)).quot(BigDecimal(a.num))

    private fun scaleLot(lot: Lot, a: CorporateAction): Lot =
        if (lot.openDate >= a.exDate) lot
        else lot.copy(
            qtyOpen = scaleQty(lot.qtyOpen, a),
            unitCost = scaleCost(lot.unitCost, a),
            accruedPaidPerUnit = scaleCost(lot.accruedPaidPerUnit, a)
        )

    /** Применяет действие к лотам одного счёта и одного инструмента. */
    fun applyToLots(lots: List<Lot>, action: CorporateAction): Outcome {
        if (!valid(action) || lots.isEmpty()) return Outcome(lots, emptyList())

        if (action.type == CorporateActionType.ISIN_SWAP) {
            val newId = action.newInstrumentId ?: return Outcome(lots, emptyList())
            return Outcome(lots.map { scaleLot(it, action).copy(instrumentId = newId) }, emptyList())
        }

        val integral = lots.all { it.qtyOpen.stripTrailingZeros().scale() <= 0 }
        val scaled = lots.map { scaleLot(it, action) }
        if (!integral) return Outcome(scaled, emptyList())

        val total = scaled.fold(BigDecimal.ZERO) { acc, l -> acc + l.qtyOpen }
        var left = total - total.setScale(0, RoundingMode.DOWN)
        if (left.signum() == 0) return Outcome(scaled, emptyList())

        val kept = scaled.toMutableList()
        val removed = ArrayList<Lot>()
        var i = kept.lastIndex
        while (left.signum() > 0 && i >= 0) {
            val lot = kept[i]
            val take = lot.qtyOpen.min(left)
            removed.add(lot.withQty(take))
            left -= take
            val rest = lot.qtyOpen - take
            if (rest.signum() == 0) kept.removeAt(i) else kept[i] = lot.withQty(rest)
            i--
        }
        return Outcome(kept, removed)
    }

    /** Множитель количества для действий с exDate в (afterDate, upToDate]. */
    fun qtyFactor(
        actions: List<CorporateAction>,
        instrumentId: Long,
        afterDate: Int,
        upToDate: Int = Int.MAX_VALUE
    ): BigDecimal {
        var f = BigDecimal.ONE
        for (a in actions) {
            if (a.instrumentId != instrumentId || !isQtyChanging(a) || !valid(a)) continue
            if (a.exDate > afterDate && a.exDate <= upToDate) {
                f = f.mul(BigDecimal(a.num)).quot(BigDecimal(a.den))
            }
        }
        return f
    }

    /** Множитель для приведения сырой цены на дату к текущим единицам: Π den/num по действиям после даты. */
    fun priceAdjustFactor(actions: List<CorporateAction>, instrumentId: Long, date: Int): Double {
        var f = 1.0
        for (a in actions) {
            if (a.instrumentId != instrumentId || !isQtyChanging(a) || !valid(a)) continue
            if (a.exDate > date) f *= a.den.toDouble() / a.num.toDouble()
        }
        return f
    }

    fun adjustPrice(raw: Double, actions: List<CorporateAction>, instrumentId: Long, date: Int): Double =
        raw * priceAdjustFactor(actions, instrumentId, date)

    private fun signedQty(op: Operation): BigDecimal? {
        val q = op.qty ?: return null
        return when (op.type) {
            OperationType.BUY, OperationType.TRANSFER_IN -> q
            OperationType.SELL, OperationType.TRANSFER_OUT,
            OperationType.REDEMPTION, OperationType.WRITE_OFF -> q.negate()
            else -> null
        }
    }

    /**
     * Количество на конец дня date (в единицах этой даты). Сплиты с exDate ≤ даты операции
     * применяются до операции. ISIN_SWAP здесь не учитывается: вызывающий сам объединяет инструменты.
     * Погашение и списание без qty обнуляют позицию.
     */
    fun quantityAt(
        operations: List<Operation>,
        actions: List<CorporateAction>,
        instrumentId: Long,
        date: Int,
        accountId: Long? = null
    ): BigDecimal {
        val ops = operations
            .filter {
                it.instrumentId == instrumentId && it.tradeDate <= date &&
                    (accountId == null || it.accountId == accountId)
            }
            .sortedWith(OperationOrder)
        val acts = actions
            .filter { it.instrumentId == instrumentId && isQtyChanging(it) && valid(it) && it.exDate <= date }
            .sortedBy { it.exDate }
        var idx = 0
        var running = BigDecimal.ZERO
        for (op in ops) {
            while (idx < acts.size && acts[idx].exDate <= op.tradeDate) {
                running = scaleQty(running, acts[idx])
                idx++
            }
            val signed = signedQty(op)
            if (signed != null) {
                running += signed
            } else if (op.qty == null &&
                (op.type == OperationType.REDEMPTION || op.type == OperationType.WRITE_OFF)
            ) {
                running = BigDecimal.ZERO
            }
        }
        while (idx < acts.size) {
            running = scaleQty(running, acts[idx])
            idx++
        }
        return if (running.signum() < 0) BigDecimal.ZERO else running
    }
}
