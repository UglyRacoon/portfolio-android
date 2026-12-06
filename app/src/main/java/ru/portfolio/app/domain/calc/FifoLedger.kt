package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.ClosedLot
import ru.portfolio.app.domain.model.CloseKind
import ru.portfolio.app.domain.model.CorporateAction
import ru.portfolio.app.domain.model.CorporateActionType
import ru.portfolio.app.domain.model.Cur
import ru.portfolio.app.domain.model.Lot
import ru.portfolio.app.domain.model.Money
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationOrder
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.domain.model.Position
import ru.portfolio.app.domain.model.mul
import ru.portfolio.app.domain.model.quot
import java.math.BigDecimal

private data class Key(val accountId: Long, val instrumentId: Long)

private class Waiting(val accountId: Long, var qty: BigDecimal, val op: Operation)

/**
 * FIFO по счёту и инструменту (так считает налоговый агент). Журнал проигрывается детерминированно.
 * Суммы закрытых лотов в базовой валюте, unitCost лота в валюте инструмента.
 *
 * faceBefore(instrumentId, date): номинал перед амортизацией в эту дату (для доли f = A / F0).
 * fractionPrice(instrumentId, date): цена для продажи дробного остатка после консолидации.
 */
class FifoLedger(
    private val actions: List<CorporateAction> = emptyList(),
    private val fx: FxConverter = FxConverter(),
    private val faceBefore: (Long, Int) -> BigDecimal? = { _, _ -> null },
    private val fractionPrice: (Long, Int) -> BigDecimal? = { _, _ -> null }
) {

    data class Result(
        val openLots: List<Lot>,
        val closed: List<ClosedLot>,
        val currencies: Map<Long, String>,
        val accruedPaidMinor: Long,
        val accruedReceivedMinor: Long,
        val incompleteInstruments: Set<Long>,
        val missingFaceInstruments: Set<Long>
    ) {
        fun realizedMinor(): Long = closed.sumOf { it.realizedMinor }

        fun realizedMinor(instrumentId: Long): Long =
            closed.filter { it.instrumentId == instrumentId }.sumOf { it.realizedMinor }

        fun fxEffectMinor(): Long = closed.sumOf { it.fxEffectMinor }

        fun positions(): List<Position> =
            openLots.groupBy { it.instrumentId }.map { (id, lots) ->
                Position(
                    instrumentId = id,
                    currency = currencies[id] ?: Cur.RUB,
                    qty = lots.fold(BigDecimal.ZERO) { acc, l -> acc + l.qtyOpen },
                    costMinor = lots.sumOf { lotCostMinor(it) },
                    lots = lots.sortedBy { it.openDate },
                    incomplete = id in incompleteInstruments || lots.any { it.incomplete }
                )
            }
    }

    companion object {
        /** Себестоимость лота в базовой валюте (по курсу на дату открытия). */
        fun lotCostMinor(lot: Lot): Long =
            Money.toMinor(lot.qtyOpen.mul(lot.unitCost).mul(lot.fxAtOpen))
    }

    fun replay(operations: List<Operation>, asOf: Int = DateUtils.today()): Result =
        Run(asOf).execute(operations)

    private inner class Run(val asOf: Int) {
        val queues = HashMap<Key, MutableList<Lot>>()
        val closed = ArrayList<ClosedLot>()
        val currencies = HashMap<Long, String>()
        val incomplete = HashSet<Long>()
        val missingFace = HashSet<Long>()
        val pool = HashMap<String, MutableList<Lot>>()
        val waiting = HashMap<String, MutableList<Waiting>>()
        var accruedPaid = 0L
        var accruedReceived = 0L

        val pending: Map<Long, ArrayDeque<CorporateAction>> = actions
            .filter { it.exDate <= asOf }
            .groupBy { it.instrumentId }
            .mapValues { e -> ArrayDeque(e.value.sortedBy { it.exDate }) }

        fun execute(operations: List<Operation>): Result {
            val ops = operations.filter { it.tradeDate <= asOf }.sortedWith(OperationOrder)
            for (op in ops) {
                val id = op.instrumentId
                if (id != null) applyActions(id, op.tradeDate)
                when (op.type) {
                    OperationType.BUY -> buy(op)
                    OperationType.SELL -> sell(op)
                    OperationType.AMORTIZATION -> amortize(op)
                    OperationType.REDEMPTION -> redeem(op)
                    OperationType.WRITE_OFF -> writeOff(op)
                    OperationType.TRANSFER_OUT -> transferOut(op)
                    OperationType.TRANSFER_IN -> transferIn(op)
                    else -> Unit
                }
            }
            for (id in pending.keys.toList()) applyActions(id, asOf)
            flushWaiting()
            val open = queues.values.flatten().filter { it.qtyOpen.signum() > 0 }
                .sortedWith(compareBy({ it.instrumentId }, { it.openDate }, { it.accountId }))
            return Result(
                openLots = open,
                closed = closed,
                currencies = currencies,
                accruedPaidMinor = accruedPaid,
                accruedReceivedMinor = accruedReceived,
                incompleteInstruments = incomplete,
                missingFaceInstruments = missingFace
            )
        }

        fun lotAmount(minor: Long, op: Operation, cur: String): BigDecimal {
            val v = Money.fromMinor(minor)
            return if (Cur.normalize(op.currency) == cur) v else fx.convert(v, op.currency, cur, op.tradeDate)
        }

        fun pushLot(key: Key, lot: Lot) {
            val list = queues.getOrPut(key) { ArrayList() }
            var i = list.size
            while (i > 0 && list[i - 1].openDate > lot.openDate) i--
            list.add(i, lot)
        }

        fun totalQty(key: Key): BigDecimal =
            (queues[key] ?: emptyList<Lot>()).fold(BigDecimal.ZERO) { acc, l -> acc + l.qtyOpen }

        fun applyActions(instrumentId: Long, date: Int) {
            val q = pending[instrumentId] ?: return
            while (q.isNotEmpty() && q.first().exDate <= date) {
                applyOne(instrumentId, q.removeFirst())
            }
        }

        fun applyOne(instrumentId: Long, action: CorporateAction) {
            val keys = queues.keys.filter { it.instrumentId == instrumentId }
            val newId = action.newInstrumentId
            for (key in keys) {
                val lots = queues[key] ?: continue
                if (lots.isEmpty()) continue
                val out = CorporateActions.applyToLots(lots.toList(), action)
                if (action.type == CorporateActionType.ISIN_SWAP && newId != null) {
                    queues.remove(key)
                    val target = Key(key.accountId, newId)
                    out.lots.forEach { pushLot(target, it) }
                    currencies.putIfAbsent(newId, currencies[instrumentId] ?: Cur.RUB)
                } else {
                    queues[key] = out.lots.toMutableList()
                    out.removed.forEach { recordFraction(key, it, action.exDate) }
                }
            }
        }

        fun recordFraction(key: Key, piece: Lot, date: Int) {
            val cur = currencies[key.instrumentId] ?: Cur.RUB
            val fxNow = fx.rateOrOne(cur, date)
            val cost = Money.toMinor(piece.cost.mul(piece.fxAtOpen))
            val price = fractionPrice(key.instrumentId, date)
            val proceeds = if (price != null) Money.toMinor(piece.qtyOpen.mul(price).mul(fxNow)) else cost
            val fxEffect = if (price != null) {
                Money.toMinor(piece.cost.mul(fxNow - piece.fxAtOpen))
            } else 0L
            if (price == null) incomplete.add(key.instrumentId)
            closed.add(
                ClosedLot(
                    key.accountId, key.instrumentId, piece.openDate, date, piece.qtyOpen,
                    cost, proceeds, fxEffect, CloseKind.SELL, price == null
                )
            )
        }

        fun buy(op: Operation) {
            val id = op.instrumentId ?: return
            val q = op.qty ?: return
            if (q.signum() <= 0) return
            val cur = currencies.getOrPut(id) { Cur.normalize(op.currency) }
            val amount = lotAmount(op.amountMinor, op, cur)
            val fee = lotAmount(op.feeMinor, op, cur)
            val accrued = lotAmount(op.accruedMinor, op, cur)
            pushLot(
                Key(op.accountId, id),
                Lot(
                    accountId = op.accountId,
                    instrumentId = id,
                    openDate = op.tradeDate,
                    qtyOpen = q,
                    unitCost = (amount + fee).quot(q),
                    accruedPaidPerUnit = accrued.quot(q),
                    fxAtOpen = fx.rateOrOne(cur, op.tradeDate)
                )
            )
            accruedPaid += fx.toBaseMinor(op.accruedMinor, op.currency, op.tradeDate)
        }

        fun sell(op: Operation) {
            val id = op.instrumentId ?: return
            val q = op.qty ?: return
            if (q.signum() <= 0) return
            val cur = currencies.getOrPut(id) { Cur.normalize(op.currency) }
            val net = lotAmount(op.amountMinor, op, cur) - lotAmount(op.feeMinor, op, cur)
            accruedReceived += fx.toBaseMinor(op.accruedMinor, op.currency, op.tradeDate)
            close(Key(op.accountId, id), CloseKind.SELL, q, net, op.tradeDate, cur)
        }

        fun redeem(op: Operation) {
            val id = op.instrumentId ?: return
            val key = Key(op.accountId, id)
            val cur = currencies.getOrPut(id) { Cur.normalize(op.currency) }
            val qty = op.qty ?: totalQty(key)
            if (qty.signum() <= 0) return
            val net = lotAmount(op.amountMinor, op, cur) - lotAmount(op.feeMinor, op, cur)
            close(key, CloseKind.REDEMPTION, qty, net, op.tradeDate, cur)
        }

        fun writeOff(op: Operation) {
            val id = op.instrumentId ?: return
            val key = Key(op.accountId, id)
            val qty = op.qty ?: totalQty(key)
            if (qty.signum() <= 0) return
            val cur = currencies[id] ?: Cur.normalize(op.currency)
            close(key, CloseKind.WRITE_OFF, qty, BigDecimal.ZERO, op.tradeDate, cur)
        }

        /**
         * Закрывает qty по FIFO. net: чистая выручка за всё qty в валюте инструмента.
         * Выручка делится по количеству, последняя часть берёт остаток округления (Σ == net).
         * Излишек сверх лотов закрывается синтетическим лотом с P&L = 0 и флагом incomplete.
         */
        fun close(key: Key, kind: CloseKind, qty: BigDecimal, net: BigDecimal, date: Int, cur: String) {
            val queue = queues[key]
            val taken = ArrayList<Pair<Lot, BigDecimal>>()
            var rem = qty
            if (queue != null) {
                while (rem.signum() > 0 && queue.isNotEmpty()) {
                    val head = queue[0]
                    val t = head.qtyOpen.min(rem)
                    if (t.compareTo(head.qtyOpen) == 0) queue.removeAt(0)
                    else queue[0] = head.withQty(head.qtyOpen - t)
                    taken.add(head to t)
                    rem -= t
                }
            }
            val hasExcess = rem.signum() > 0
            if (hasExcess) incomplete.add(key.instrumentId)
            val includeExcess = hasExcess && kind != CloseKind.WRITE_OFF
            val weights = taken.map { it.second } + (if (includeExcess) listOf(rem) else emptyList())
            if (weights.isEmpty()) return

            val fxClose = fx.rateOrOne(cur, date)
            val alloc = Money.allocate(Money.toMinor(net.mul(fxClose)), weights)
            taken.forEachIndexed { i, (lot, t) ->
                val costCur = t.mul(lot.unitCost)
                closed.add(
                    ClosedLot(
                        accountId = key.accountId,
                        instrumentId = key.instrumentId,
                        openDate = lot.openDate,
                        closeDate = date,
                        qty = t,
                        costMinor = Money.toMinor(costCur.mul(lot.fxAtOpen)),
                        proceedsMinor = alloc[i],
                        fxEffectMinor = Money.toMinor(costCur.mul(fxClose - lot.fxAtOpen)),
                        kind = kind,
                        incomplete = lot.incomplete
                    )
                )
            }
            if (includeExcess) {
                val p = alloc.last()
                closed.add(
                    ClosedLot(key.accountId, key.instrumentId, date, date, rem, p, p, 0L, kind, true)
                )
            }
        }

        /**
         * Амортизация = продажа доли лота f = A / F0:
         * realized = qty * A - cost * f; unitCost' = unitCost * (1 - f).
         */
        fun amortize(op: Operation) {
            val id = op.instrumentId ?: return
            val key = Key(op.accountId, id)
            val lots = queues[key]?.toList().orEmpty()
            if (lots.isEmpty()) {
                incomplete.add(id)
                return
            }
            val total = lots.fold(BigDecimal.ZERO) { acc, l -> acc + l.qtyOpen }
            if (total.signum() <= 0) return
            val cur = currencies[id] ?: Cur.normalize(op.currency)
            val d = op.tradeDate
            val gross = lotAmount(op.amountMinor, op, cur)
            val fxClose = fx.rateOrOne(cur, d)
            val face0 = faceBefore(id, d)
            val f = if (face0 != null && face0.signum() > 0) {
                gross.quot(total).quot(face0).min(BigDecimal.ONE)
            } else {
                missingFace.add(id)
                BigDecimal.ZERO
            }
            val alloc = Money.allocate(Money.toMinor(gross.mul(fxClose)), lots.map { it.qtyOpen })
            val updated = lots.mapIndexed { i, lot ->
                val costCur = lot.cost.mul(f)
                closed.add(
                    ClosedLot(
                        accountId = key.accountId,
                        instrumentId = id,
                        openDate = lot.openDate,
                        closeDate = d,
                        qty = lot.qtyOpen,
                        costMinor = Money.toMinor(costCur.mul(lot.fxAtOpen)),
                        proceedsMinor = alloc[i],
                        fxEffectMinor = Money.toMinor(costCur.mul(fxClose - lot.fxAtOpen)),
                        kind = CloseKind.AMORTIZATION,
                        incomplete = lot.incomplete
                    )
                )
                lot.copy(unitCost = lot.unitCost.mul(BigDecimal.ONE - f))
            }
            queues[key] = updated.toMutableList()
        }

        /** Перевод бумаг: лоты уходят в пул по transferGroup и приходят на счёт назначения с датой и ценой. */
        fun transferOut(op: Operation) {
            val id = op.instrumentId ?: return
            val key = Key(op.accountId, id)
            val queue = queues[key]
            var rem = op.qty ?: totalQty(key)
            val pieces = ArrayList<Lot>()
            if (queue != null) {
                while (rem.signum() > 0 && queue.isNotEmpty()) {
                    val head = queue[0]
                    val t = head.qtyOpen.min(rem)
                    if (t.compareTo(head.qtyOpen) == 0) queue.removeAt(0)
                    else queue[0] = head.withQty(head.qtyOpen - t)
                    pieces.add(head.withQty(t))
                    rem -= t
                }
            }
            if (rem.signum() > 0) incomplete.add(id)
            val group = op.transferGroup ?: return
            val k = "$group|$id"
            pool.getOrPut(k) { ArrayList() }.addAll(pieces)
            drain(k, id)
        }

        fun transferIn(op: Operation) {
            val id = op.instrumentId ?: return
            val q = op.qty ?: return
            if (q.signum() <= 0) return
            val group = op.transferGroup
            if (group == null) {
                addExternalLot(op, id, q, false)
                return
            }
            val k = "$group|$id"
            waiting.getOrPut(k) { ArrayList() }.add(Waiting(op.accountId, q, op))
            drain(k, id)
        }

        fun drain(k: String, id: Long) {
            val p = pool[k] ?: return
            val w = waiting[k] ?: return
            while (p.isNotEmpty() && w.isNotEmpty()) {
                val lot = p[0]
                val wt = w[0]
                val t = lot.qtyOpen.min(wt.qty)
                pushLot(Key(wt.accountId, id), lot.copy(accountId = wt.accountId, qtyOpen = t))
                if (t.compareTo(lot.qtyOpen) == 0) p.removeAt(0) else p[0] = lot.withQty(lot.qtyOpen - t)
                wt.qty -= t
                if (wt.qty.signum() == 0) w.removeAt(0)
            }
        }

        /** Приход без пары: себестоимость по цене или сумме операции; без них нулевая и incomplete. */
        fun addExternalLot(op: Operation, id: Long, q: BigDecimal, unmatched: Boolean) {
            val cur = currencies.getOrPut(id) { Cur.normalize(op.currency) }
            val unit = op.price
                ?: if (op.amountMinor > 0L) lotAmount(op.amountMinor, op, cur).quot(q) else BigDecimal.ZERO
            val flagged = unmatched || unit.signum() == 0
            if (flagged) incomplete.add(id)
            pushLot(
                Key(op.accountId, id),
                Lot(op.accountId, id, op.tradeDate, q, unit, BigDecimal.ZERO,
                    fx.rateOrOne(cur, op.tradeDate), flagged)
            )
        }

        fun flushWaiting() {
            for ((k, list) in waiting) {
                val id = k.substringAfterLast('|').toLongOrNull() ?: continue
                for (w in list) {
                    if (w.qty.signum() > 0) addExternalLot(w.op, id, w.qty, true)
                }
            }
        }
    }
}
