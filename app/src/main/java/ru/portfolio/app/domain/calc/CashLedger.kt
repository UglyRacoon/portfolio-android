package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.CashBalance
import ru.portfolio.app.domain.model.CashFlow
import ru.portfolio.app.domain.model.Cur
import ru.portfolio.app.domain.model.FlowKind
import ru.portfolio.app.domain.model.Money
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationOrder
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.domain.model.XirrMode
import ru.portfolio.app.domain.model.mul
import ru.portfolio.app.domain.model.quot
import java.math.BigDecimal

/**
 * Денежные остатки и потоки для XIRR.
 *
 * Соглашения: amountMinor ≥ 0, направление задаёт тип. Исключение FX_EXCHANGE:
 * qty со знаком (qty > 0 нога прихода, qty < 0 нога расхода), amountMinor = |qty| в копейках валюты ноги;
 * обе ноги связаны общим transferGroup.
 * FEE: расход amountMinor + feeMinor. TAX: расход amountMinor + taxMinor.
 * Выплаты (дивиденд, купон, проценты, амортизация, погашение): приход amountMinor - taxMinor.
 */
object CashLedger {

    private const val NEGATIVE_TOLERANCE_MINOR = -100L

    data class Replay(
        val balances: List<CashBalance>,
        val everNegative: Boolean,
        val negativeAccounts: Set<Long>,
        val currencyUnrealizedMinor: Long
    ) {
        fun totalNowMinor(fx: FxConverter): Long =
            balances.sumOf { fx.toBaseNowMinor(it.amountMinor, it.currency) }
    }

    private class CurLot(var qty: BigDecimal, val rate: BigDecimal)

    private fun isCashTransfer(op: Operation): Boolean =
        (op.type == OperationType.TRANSFER_IN || op.type == OperationType.TRANSFER_OUT) &&
            op.instrumentId == null

    /** Изменение денежного остатка по операции в валюте операции (копейки, со знаком). */
    fun cashDelta(op: Operation): Long = when (op.type) {
        OperationType.DEPOSIT -> op.amountMinor
        OperationType.WITHDRAW -> -op.amountMinor
        OperationType.TRANSFER_IN -> if (op.instrumentId == null) op.amountMinor else 0L
        OperationType.TRANSFER_OUT -> if (op.instrumentId == null) -op.amountMinor else 0L
        OperationType.BUY -> -(op.amountMinor + op.accruedMinor + op.feeMinor)
        OperationType.SELL -> op.amountMinor + op.accruedMinor - op.feeMinor
        OperationType.DIVIDEND, OperationType.COUPON, OperationType.INTEREST,
        OperationType.AMORTIZATION, OperationType.REDEMPTION -> op.amountMinor - op.taxMinor
        OperationType.FEE -> -(op.amountMinor + op.feeMinor)
        OperationType.TAX -> -(op.amountMinor + op.taxMinor)
        OperationType.FX_EXCHANGE ->
            if ((op.qty?.signum() ?: 0) < 0) -op.amountMinor else op.amountMinor
        OperationType.WRITE_OFF -> 0L
    }

    fun replay(operations: List<Operation>, fx: FxConverter, asOf: Int = DateUtils.today()): Replay {
        val ops = operations.filter { it.tradeDate <= asOf }.sortedWith(OperationOrder)
        val implied = impliedFxRates(ops, fx.baseCurrency)
        val balances = LinkedHashMap<Pair<Long, String>, Long>()
        val curLots = HashMap<Pair<Long, String>, MutableList<CurLot>>()
        val negativeAccounts = HashSet<Long>()
        var everNegative = false

        for ((i, op) in ops.withIndex()) {
            val delta = cashDelta(op)
            val cur = Cur.normalize(op.currency)
            if (delta != 0L) {
                val key = op.accountId to cur
                balances[key] = (balances[key] ?: 0L) + delta
                if (cur != fx.baseCurrency) trackCurrencyLot(curLots.getOrPut(key) { ArrayList() }, op, cur, delta, implied, fx)
            }
            val endOfDay = i == ops.lastIndex || ops[i + 1].tradeDate != op.tradeDate
            if (endOfDay) {
                for ((key, value) in balances) {
                    if (value < NEGATIVE_TOLERANCE_MINOR) {
                        everNegative = true
                        negativeAccounts.add(key.first)
                    }
                }
            }
        }

        var unrealized = BigDecimal.ZERO
        for ((key, lots) in curLots) {
            val now = fx.rateNowOrOne(key.second)
            for (l in lots) unrealized += l.qty.mul(now - l.rate)
        }

        return Replay(
            balances = balances.entries
                .filter { it.value != 0L }
                .map { CashBalance(it.key.first, it.key.second, it.value) },
            everNegative = everNegative,
            negativeAccounts = negativeAccounts,
            currencyUnrealizedMinor = Money.toMinor(unrealized)
        )
    }

    private fun trackCurrencyLot(
        lots: MutableList<CurLot>,
        op: Operation,
        cur: String,
        delta: Long,
        implied: Map<Long, BigDecimal>,
        fx: FxConverter
    ) {
        val units = Money.fromMinor(kotlin.math.abs(delta))
        if (delta > 0L) {
            val rate = implied[op.id] ?: fx.rateOrOne(cur, op.tradeDate)
            lots.add(CurLot(units, rate))
        } else {
            var rem = units
            while (rem.signum() > 0 && lots.isNotEmpty()) {
                val head = lots[0]
                val t = head.qty.min(rem)
                head.qty = head.qty - t
                rem -= t
                if (head.qty.signum() == 0) lots.removeAt(0)
            }
        }
    }

    /** Подразумеваемый курс обмена: рубли ноги / валюта ноги, когда одна нога в базовой валюте. */
    private fun impliedFxRates(ops: List<Operation>, base: String): Map<Long, BigDecimal> {
        val result = HashMap<Long, BigDecimal>()
        val groups = ops.filter { it.type == OperationType.FX_EXCHANGE && it.transferGroup != null }
            .groupBy { it.transferGroup }
        for ((_, legs) in groups) {
            val baseLeg = legs.singleOrNull { Cur.normalize(it.currency) == base } ?: continue
            val foreign = legs.filter { Cur.normalize(it.currency) != base }
            if (foreign.size == 1 && foreign[0].amountMinor > 0L) {
                result[foreign[0].id] =
                    Money.fromMinor(baseLeg.amountMinor).quot(Money.fromMinor(foreign[0].amountMinor))
            }
        }
        return result
    }

    /** Группы денежных переводов, у которых есть обе стороны: внутренние, не пополнение и не вывод. */
    private fun internalTransferGroups(ops: List<Operation>): Set<String> {
        val byGroup = HashMap<String, MutableList<Operation>>()
        for (op in ops) {
            val g = op.transferGroup
            if (g != null && isCashTransfer(op)) byGroup.getOrPut(g) { ArrayList() }.add(op)
        }
        return byGroup.filterValues { list ->
            list.any { it.type == OperationType.TRANSFER_IN } &&
                list.any { it.type == OperationType.TRANSFER_OUT }
        }.keys
    }

    fun hasExternalFlows(ops: List<Operation>, asOf: Int): Boolean {
        val internal = internalTransferGroups(ops)
        return ops.any { op ->
            op.tradeDate <= asOf && (
                op.type == OperationType.DEPOSIT ||
                    (op.type == OperationType.TRANSFER_IN && isCashTransfer(op) &&
                        op.transferGroup?.let { it in internal } != true)
                )
        }
    }

    /**
     * Режим A: портфель с деньгами. Пополнение: -сумма, вывод: +сумма, в конце + полная стоимость.
     * Остальные операции уже внутри стоимости и в потоки не входят.
     */
    fun flowsWithCash(
        operations: List<Operation>,
        fx: FxConverter,
        asOf: Int,
        terminalMinor: Long
    ): List<CashFlow> {
        val internal = internalTransferGroups(operations)
        val out = ArrayList<CashFlow>()
        for (op in operations) {
            if (op.tradeDate > asOf) continue
            val sign: Long
            val kind: FlowKind
            when {
                op.type == OperationType.DEPOSIT || (op.type == OperationType.TRANSFER_IN && isCashTransfer(op)) -> {
                    sign = -1L
                    kind = FlowKind.DEPOSIT
                }
                op.type == OperationType.WITHDRAW || (op.type == OperationType.TRANSFER_OUT && isCashTransfer(op)) -> {
                    sign = 1L
                    kind = FlowKind.WITHDRAW
                }
                else -> continue
            }
            if (op.transferGroup?.let { it in internal } == true) continue
            val base = fx.toBaseMinor(op.amountMinor, op.currency, op.tradeDate)
            if (base != 0L) out.add(CashFlow(op.tradeDate, sign * base, kind))
        }
        if (terminalMinor != 0L) out.add(CashFlow(asOf, terminalMinor, FlowKind.TERMINAL))
        return out
    }

    /**
     * Режим B: только бумаги. BUY: -(amount + НКД + комиссия), SELL: +(amount + НКД - комиссия),
     * выплаты: +(gross - налог), TAX и FEE: расход. instrumentId = null: весь портфель.
     */
    fun flowsSecurities(
        operations: List<Operation>,
        fx: FxConverter,
        asOf: Int,
        terminalMinor: Long,
        instrumentId: Long? = null
    ): List<CashFlow> {
        val out = ArrayList<CashFlow>()
        for (op in operations) {
            if (op.tradeDate > asOf) continue
            if (instrumentId != null && op.instrumentId != instrumentId) continue
            val amount: Long
            val kind: FlowKind
            when (op.type) {
                OperationType.BUY -> {
                    amount = -(op.amountMinor + op.accruedMinor + op.feeMinor)
                    kind = FlowKind.BUY
                }
                OperationType.SELL -> {
                    amount = op.amountMinor + op.accruedMinor - op.feeMinor
                    kind = FlowKind.SELL
                }
                OperationType.DIVIDEND, OperationType.COUPON,
                OperationType.AMORTIZATION, OperationType.REDEMPTION -> {
                    amount = op.amountMinor - op.taxMinor
                    kind = FlowKind.INCOME
                }
                OperationType.TAX -> {
                    amount = -(op.amountMinor + op.taxMinor)
                    kind = FlowKind.TAX
                }
                OperationType.FEE -> {
                    amount = -(op.amountMinor + op.feeMinor)
                    kind = FlowKind.FEE
                }
                else -> continue
            }
            val base = fx.toBaseMinor(amount, op.currency, op.tradeDate)
            if (base != 0L) out.add(CashFlow(op.tradeDate, base, kind, op.instrumentId))
        }
        if (terminalMinor != 0L) out.add(CashFlow(asOf, terminalMinor, FlowKind.TERMINAL, instrumentId))
        return out
    }

    /**
     * Выбор режима для портфеля: A, если пополнения загружены и кэш нигде не уходил в минус,
     * иначе B (UI показывает пояснение).
     */
    fun chooseFlows(
        operations: List<Operation>,
        fx: FxConverter,
        asOf: Int,
        totalValueMinor: Long,
        securitiesValueMinor: Long,
        replay: Replay
    ): Pair<List<CashFlow>, XirrMode> =
        if (!replay.everNegative && hasExternalFlows(operations, asOf)) {
            flowsWithCash(operations, fx, asOf, totalValueMinor) to XirrMode.PORTFOLIO_WITH_CASH
        } else {
            flowsSecurities(operations, fx, asOf, securitiesValueMinor) to XirrMode.SECURITIES_ONLY
        }
}
