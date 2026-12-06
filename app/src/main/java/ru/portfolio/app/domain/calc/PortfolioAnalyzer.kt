package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import java.util.Locale

class AnalysisResult(
    val summary: PortfolioSummary,
    val rows: List<AssetRow>,
    val movers: List<DayMover>,
    val allocationByClass: List<AllocationSlice>,
    val allocationByCurrency: List<AllocationSlice>,
    val allocationBySector: List<AllocationSlice>,
    val history: DailyHistory,
    val twr: Twr.Chain,
    val flowMode: XirrMode,
    val income: IncomeStats,
    val received: List<PayoutEvent>,
    val forecast: List<PayoutEvent>,
    val ledger: FifoLedger.Result,
    val cash: CashLedger.Replay
) {
    private fun DayMover.key(byPct: Boolean): Double = if (byPct) dayPct else dayPnlMinor.toDouble()

    fun gainers(n: Int = 3, byPct: Boolean = true): List<DayMover> =
        movers.filter { it.key(byPct) > 0.0 }.sortedByDescending { it.key(byPct) }.take(n)

    fun losers(n: Int = 3, byPct: Boolean = true): List<DayMover> =
        movers.filter { it.key(byPct) < 0.0 }.sortedBy { it.key(byPct) }.take(n)
}

/**
 * Сводка по портфелю. Соглашения: поля *Pct хранят проценты (3,42 = 3,42 %), share, XIRR, TWR
 * и доходности индекса хранят доли (0,0342), alphaPp в процентных пунктах.
 */
class PortfolioAnalyzer(
    private val market: MarketData,
    private val tax: TaxSettings = TaxSettings.DEFAULT,
    private val includeInterest: Boolean = true,
    private val dividendGrowth: Double = 0.0
) {
    private val fx: FxConverter get() = market.fx

    fun analyze(
        operations: List<Operation>,
        today: Int = DateUtils.today(),
        now: Long = System.currentTimeMillis()
    ): AnalysisResult {
        val ops = operations.filter { it.tradeDate <= today }.sortedWith(OperationOrder)
        val ledger = FifoLedger(
            market.actions,
            fx,
            { id, date -> market.instruments[id]?.takeIf { it.isBond }?.let { market.faceAt(it, date - 1) } },
            { id, date -> market.prices.priceAt(id, date)?.let { BigDecimal.valueOf(it) } }
        ).replay(ops, today)
        val cash = CashLedger.replay(ops, fx, today)
        val warnings = ArrayList<DataWarning>()

        val drafts = ArrayList<AssetRow>()
        val movers = ArrayList<DayMover>()
        val sectorParts = ArrayList<Pair<String, Long>>()
        var securitiesMinor = 0L
        var accruedNowMinor = 0L
        var unrealizedSec = 0L
        var fxUnrealMinor = 0L
        var costTotal = 0L
        var dayPnlTotal = 0L
        var dayBase = 0L
        var staleCount = 0
        var latestUpdate: Long? = null

        for (pos in ledger.positions()) {
            if (pos.qty.signum() <= 0) continue
            val inst = market.instruments[pos.instrumentId]
            if (inst == null) {
                warnings.add(
                    DataWarning(WarningKind.NO_QUOTE, pos.instrumentId, "Инструмент ${pos.instrumentId} не найден в справочнике")
                )
                continue
            }
            val name = inst.shortName.ifBlank { inst.name }
            val cur = Cur.normalize(inst.currency)
            val rate = market.fxAt(cur, today, today)
            val quote = market.quotes[inst.id]
            val price = market.priceAt(inst.id, today, today)
            val stale = quote == null || DateUtils.isStale(quote.updatedAt, now)
            if (price == null) {
                warnings.add(DataWarning(WarningKind.NO_QUOTE, inst.id, "Нет котировки: $name"))
            } else if (stale) {
                staleCount++
            }
            if (quote != null && (latestUpdate == null || quote.updatedAt > latestUpdate)) {
                latestUpdate = quote.updatedAt
            }

            val cleanUnit = price?.let { market.cleanUnit(inst, it, today, today) }
            val accruedUnit = if (price != null) market.accruedUnit(inst, today, today) else BigDecimal.ZERO
            val cleanMinor = if (cleanUnit != null) Money.toMinor(pos.qty.mul(cleanUnit).mul(rate)) else pos.costMinor
            val accruedMinor = Money.toMinor(pos.qty.mul(accruedUnit).mul(rate))
            val valueMinor = cleanMinor + accruedMinor
            val pnl = cleanMinor - pos.costMinor
            if (cur != fx.baseCurrency && price != null) {
                for (lot in pos.lots) fxUnrealMinor += Money.toMinor(lot.cost.mul(rate - lot.fxAtOpen))
            }

            var dayPct: Double? = null
            var dayPnl = 0L
            val last = quote?.last
            val prev = quote?.prevClose
            if (!stale && last != null && prev != null && prev.signum() > 0) {
                dayPct = (last.toDouble() / prev.toDouble() - 1.0) * 100.0
                dayPnl = dayPnlMinor(inst, pos.qty, last, prev, ops, today, rate)
                dayPnlTotal += dayPnl
                dayBase += valueMinor - dayPnl
                movers.add(DayMover(inst.id, inst.secid, name, dayPct, dayPnl))
            }

            val yieldPct = if (price != null && price.signum() > 0) yieldPct(inst, price, today) else null
            securitiesMinor += valueMinor
            accruedNowMinor += accruedMinor
            unrealizedSec += pnl
            costTotal += pos.costMinor
            sectorParts.add((inst.sector ?: inst.assetClass.label) to valueMinor)
            drafts.add(
                AssetRow(
                    instrumentId = inst.id,
                    secid = inst.secid,
                    name = name,
                    assetClass = inst.assetClass,
                    currency = cur,
                    qty = pos.qty,
                    price = price,
                    valueMinor = valueMinor,
                    share = 0.0,
                    costMinor = pos.costMinor,
                    pnlMinor = pnl,
                    pnlPct = if (pos.costMinor > 0L) pnl.toDouble() / pos.costMinor * 100.0 else null,
                    dayPct = dayPct,
                    dayPnlMinor = dayPnl,
                    dividendYieldPct = yieldPct,
                    isStale = stale,
                    incomplete = pos.incomplete
                )
            )
        }

        val cashMinor = cash.totalNowMinor(fx)
        val valueMinor = securitiesMinor + cashMinor
        val rows = drafts
            .map { it.copy(share = if (valueMinor > 0L) it.valueMinor.toDouble() / valueMinor else 0.0) }
            .sortedByDescending { it.valueMinor }

        var div = 0L
        var coupon = 0L
        var interest = 0L
        var taxes = 0L
        var fees = 0L
        for (op in ops) {
            when (op.type) {
                OperationType.DIVIDEND -> { div += base(op.amountMinor, op); taxes += base(op.taxMinor, op) }
                OperationType.COUPON -> { coupon += base(op.amountMinor, op); taxes += base(op.taxMinor, op) }
                OperationType.INTEREST -> { interest += base(op.amountMinor, op); taxes += base(op.taxMinor, op) }
                OperationType.AMORTIZATION, OperationType.REDEMPTION -> taxes += base(op.taxMinor, op)
                OperationType.TAX -> taxes += base(op.amountMinor + op.taxMinor, op)
                OperationType.FEE -> fees += base(op.amountMinor + op.feeMinor, op)
                else -> Unit
            }
        }
        val couponsNet = coupon + ledger.accruedReceivedMinor - ledger.accruedPaidMinor + accruedNowMinor
        val unrealized = unrealizedSec + cash.currencyUnrealizedMinor
        val fxEffect = ledger.fxEffectMinor() + fxUnrealMinor + cash.currencyUnrealizedMinor

        val (flows, mode) = CashLedger.chooseFlows(ops, fx, today, valueMinor, securitiesMinor, cash)
        val xirr = if (ops.isEmpty()) null else Xirr.result(flows, mode)

        var profit = ProfitBreakdown(
            realizedMinor = ledger.realizedMinor(),
            unrealizedMinor = unrealized,
            dividendsMinor = div,
            couponsMinor = couponsNet,
            interestMinor = interest,
            taxesMinor = taxes,
            feesMinor = fees,
            fxEffectMinor = fxEffect,
            unmatchedMinor = 0L
        )
        if (mode == XirrMode.PORTFOLIO_WITH_CASH) {
            val flowSum = flows.filter { it.kind != FlowKind.TERMINAL }.sumOf { it.amountMinor }
            val unmatched = valueMinor + flowSum - profit.totalMinor
            if (kotlin.math.abs(unmatched) > UNMATCHED_TOLERANCE_MINOR) {
                profit = profit.copy(unmatchedMinor = unmatched)
                warnings.add(
                    DataWarning(
                        WarningKind.UNMATCHED_PROFIT, null,
                        "Не сопоставлено: " + String.format(Locale.ROOT, "%.2f", unmatched / 100.0) +
                            " ₽ (неполная история или неучтённые потоки)"
                    )
                )
            }
        }
        val invested = if (mode == XirrMode.PORTFOLIO_WITH_CASH) {
            -flows.filter { it.kind == FlowKind.DEPOSIT }.sumOf { it.amountMinor }
        } else {
            -flows.filter { it.kind == FlowKind.BUY }.sumOf { it.amountMinor }
        }
        val profitPct = if (invested > 0L) profit.totalMinor.toDouble() / invested * 100.0 else null

        val history = PortfolioHistory.compute(ops, market, flows, mode == XirrMode.PORTFOLIO_WITH_CASH, today)
        val chain = Twr.chain(history)

        val holdings = ledger.positions().associate { it.instrumentId to it.qty }
        val forecaster = IncomeForecast(
            market.instruments, market.dividends, market.bondPayments, market.actions, fx, tax, dividendGrowth
        )
        val received = forecaster.received(ops, today)
        val forecast = forecaster.forecast(ops, holdings, today)
        val income = forecaster.stats(ops, received, forecast, costTotal, securitiesMinor, today, includeInterest)

        for (id in ledger.incompleteInstruments) {
            val n = market.instruments[id]?.let { it.shortName.ifBlank { it.name } } ?: "id $id"
            warnings.add(DataWarning(WarningKind.INCOMPLETE_HISTORY, id, "Неполная история по $n: проданное количество превышает купленное"))
        }
        for (id in ledger.missingFaceInstruments) {
            val n = market.instruments[id]?.let { it.shortName.ifBlank { it.name } } ?: "id $id"
            warnings.add(DataWarning(WarningKind.ESTIMATED_DATA, id, "Нет номинала для амортизации: $n"))
        }
        if (cash.everNegative) {
            warnings.add(DataWarning(WarningKind.NEGATIVE_CASH, null, "Остаток денег уходил в минус: загружены не все пополнения"))
        }
        if (staleCount > 0) {
            warnings.add(DataWarning(WarningKind.STALE_QUOTE, null, "Котировки устарели: $staleCount поз."))
        }
        for (c in fx.missingCurrencies) {
            warnings.add(DataWarning(WarningKind.NO_FX_RATE, null, "Нет курса $c, использован 1"))
        }

        val summary = PortfolioSummary(
            valueMinor = valueMinor,
            cashMinor = cashMinor,
            accruedMinor = accruedNowMinor,
            investedMinor = invested,
            dayChangeMinor = dayPnlTotal,
            dayChangePct = if (dayBase > 0L) dayPnlTotal.toDouble() / dayBase * 100.0 else null,
            profit = profit,
            profitPct = profitPct,
            passive12mGrossMinor = income.ttmGrossMinor,
            passive12mNetMinor = income.ttmNetMinor,
            passiveForwardNetMinor = income.forwardNetMinor,
            xirr = xirr,
            asOf = latestUpdate,
            warnings = warnings
        )

        val classParts = rows.map { it.assetClass.label to it.valueMinor } +
            listOf("Деньги" to cashMinor)
        val currencyParts = rows.map { it.currency to it.valueMinor } +
            cash.balances.map { it.currency to fx.toBaseNowMinor(it.amountMinor, it.currency) }

        return AnalysisResult(
            summary = summary,
            rows = rows,
            movers = movers,
            allocationByClass = slices(classParts),
            allocationByCurrency = slices(currencyParts),
            allocationBySector = slices(sectorParts),
            history = history,
            twr = chain,
            flowMode = mode,
            income = income,
            received = received,
            forecast = forecast,
            ledger = ledger,
            cash = cash
        )
    }

    /** XIRR по инструменту: режим B, конец периода равен рыночной стоимости позиции. */
    fun instrumentXirr(
        operations: List<Operation>,
        result: AnalysisResult,
        instrumentId: Long,
        today: Int = DateUtils.today()
    ): XirrResult {
        val terminal = result.rows.firstOrNull { it.instrumentId == instrumentId }?.valueMinor ?: 0L
        val flows = CashLedger.flowsSecurities(operations, fx, today, terminal, instrumentId)
        return Xirr.result(flows, XirrMode.SECURITIES_ONLY)
    }

    private fun base(minor: Long, op: Operation): Long = fx.toBaseMinor(minor, op.currency, op.tradeDate)

    private fun slices(parts: List<Pair<String, Long>>): List<AllocationSlice> {
        val grouped = parts.groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.sum() }
            .filterValues { it > 0L }
        val total = grouped.values.sum()
        if (total <= 0L) return emptyList()
        return grouped.map { (label, v) -> AllocationSlice(label, v, v.toDouble() / total) }
            .sortedByDescending { it.valueMinor }
    }

    /**
     * Изменение за день: (qty − купленное сегодня) × (last − prev) + Σ купленных × (last − цена покупки)
     * + Σ проданных × (цена продажи − prev). Для облигаций цены в % номинала.
     */
    private fun dayPnlMinor(
        inst: Instrument,
        qtyNow: BigDecimal,
        last: BigDecimal,
        prev: BigDecimal,
        ops: List<Operation>,
        today: Int,
        rate: BigDecimal
    ): Long {
        var bought = BigDecimal.ZERO
        var buyDelta = BigDecimal.ZERO
        var sellDelta = BigDecimal.ZERO
        for (op in ops) {
            if (op.tradeDate != today || op.instrumentId != inst.id) continue
            val q = op.qty ?: continue
            val p = op.price ?: continue
            when (op.type) {
                OperationType.BUY -> { bought += q; buyDelta += q.mul(last - p) }
                OperationType.SELL -> sellDelta += q.mul(p - prev)
                else -> Unit
            }
        }
        val kept = (qtyNow - bought).max(BigDecimal.ZERO)
        val unitFactor = if (inst.isBond) market.faceNow(inst, today).quot(Money.HUNDRED) else BigDecimal.ONE
        val total = (kept.mul(last - prev) + buyDelta + sellDelta).mul(unitFactor).mul(rate)
        return Money.toMinor(total)
    }

    private fun yieldPct(inst: Instrument, price: BigDecimal, today: Int): Double? {
        if (inst.isBond) {
            return BondMath.currentYield(market.payments(inst.id), price, market.faceNow(inst, today), today)
                ?.times(100.0)
        }
        if (price.signum() <= 0) return null
        val sum = market.dividends[inst.id].orEmpty()
            .filter { (it.payDate ?: it.recordDate) in (today - 364)..today }
            .fold(BigDecimal.ZERO) { acc, e -> acc + e.perShare }
        if (sum.signum() == 0) return null
        return sum.quot(price).toDouble() * 100.0
    }

    companion object {
        const val UNMATCHED_TOLERANCE_MINOR = 100L
    }
}
