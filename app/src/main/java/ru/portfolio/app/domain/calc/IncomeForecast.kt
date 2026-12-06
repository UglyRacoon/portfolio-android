package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.*
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Выплаты: факт из журнала и прогноз (дивиденды, купоны, амортизации, погашения).
 * Суммы в базовой валюте. Прогноз в иностранной валюте считается по текущему курсу.
 */
class IncomeForecast(
    private val instruments: Map<Long, Instrument>,
    private val dividends: Map<Long, List<DividendEvent>>,
    private val bondPayments: Map<Long, List<BondPayment>>,
    private val actions: List<CorporateAction>,
    private val fx: FxConverter,
    private val tax: TaxSettings = TaxSettings.DEFAULT,
    private val dividendGrowth: Double = 0.0
) {

    fun received(operations: List<Operation>, asOf: Int): List<PayoutEvent> {
        val out = ArrayList<PayoutEvent>()
        for (op in operations) {
            if (op.tradeDate > asOf) continue
            val id = op.instrumentId ?: continue
            val kind = when (op.type) {
                OperationType.DIVIDEND -> PayoutKind.DIVIDEND
                OperationType.COUPON -> PayoutKind.COUPON
                OperationType.AMORTIZATION -> PayoutKind.AMORTIZATION
                OperationType.REDEMPTION -> PayoutKind.REDEMPTION
                else -> continue
            }
            val gross = fx.toBaseMinor(op.amountMinor, op.currency, op.tradeDate)
            val taxBase = fx.toBaseMinor(op.taxMinor, op.currency, op.tradeDate)
            out.add(PayoutEvent(op.tradeDate, id, kind, gross, gross - taxBase, PayoutStatus.RECEIVED))
        }
        return out.sortedBy { it.date }
    }

    fun forecast(
        operations: List<Operation>,
        holdings: Map<Long, BigDecimal>,
        today: Int
    ): List<PayoutEvent> {
        val out = ArrayList<PayoutEvent>()
        for ((id, qtyNow) in holdings) {
            if (qtyNow.signum() <= 0) continue
            val inst = instruments[id] ?: continue
            if (inst.isBond) bondEvents(inst, qtyNow, operations, today, out)
            else dividendEvents(inst, qtyNow, operations, today, out)
        }
        return out.sortedBy { it.date }
    }

    /** Проценты на остаток за период [from, to]: брутто и нетто в базовой валюте. */
    fun interest(operations: List<Operation>, from: Int, to: Int): Pair<Long, Long> {
        var gross = 0L
        var net = 0L
        for (op in operations) {
            if (op.type != OperationType.INTEREST || op.tradeDate !in from..to) continue
            val g = fx.toBaseMinor(op.amountMinor, op.currency, op.tradeDate)
            val t = fx.toBaseMinor(op.taxMinor, op.currency, op.tradeDate)
            gross += g
            net += g - t
        }
        return gross to net
    }

    fun stats(
        operations: List<Operation>,
        received: List<PayoutEvent>,
        forecast: List<PayoutEvent>,
        costBaseMinor: Long,
        valueMinor: Long,
        today: Int,
        includeInterest: Boolean
    ): IncomeStats {
        val from = today - 364
        val ttm = received.filter { it.isIncome && it.date in from..today }
        val interest = if (includeInterest) interest(operations, from, today) else 0L to 0L
        val divGross = ttm.filter { it.kind == PayoutKind.DIVIDEND }.sumOf { it.grossMinor }
        val couponGross = ttm.filter { it.kind == PayoutKind.COUPON }.sumOf { it.grossMinor }
        val ttmGross = divGross + couponGross + interest.first
        val ttmNet = ttm.sumOf { it.netMinor } + interest.second

        val fwd = forecast.filter { it.isIncome && it.date in (today + 1)..(today + 365) }
        val fwdGross = fwd.sumOf { it.grossMinor }
        val fwdNet = fwd.sumOf { it.netMinor }

        fun key(d: Int): Int = DateUtils.yearOf(d) * 12 + DateUtils.monthOf(d) - 1
        val rec = HashMap<Int, Long>()
        val fc = HashMap<Int, Long>()
        for (e in received) if (e.isIncome) rec[key(e.date)] = (rec[key(e.date)] ?: 0L) + e.grossMinor
        for (e in forecast) if (e.isIncome) fc[key(e.date)] = (fc[key(e.date)] ?: 0L) + e.grossMinor
        val all = rec.keys + fc.keys
        val monthly = if (all.isEmpty()) emptyList() else
            (all.min()..all.max()).map { MonthlyPayout(it / 12, it % 12 + 1, rec[it] ?: 0L, fc[it] ?: 0L) }

        val yoc = if (costBaseMinor > 0L) (divGross + couponGross).toDouble() / costBaseMinor * 100.0 else null
        val fy = if (valueMinor > 0L) fwdGross.toDouble() / valueMinor * 100.0 else null
        return IncomeStats(ttmGross, ttmNet, divGross, couponGross, fwdGross, fwdNet, monthly, yoc, fy)
    }

    private fun qtyForRecord(
        id: Long,
        qtyNow: BigDecimal,
        ops: List<Operation>,
        record: Int,
        today: Int
    ): BigDecimal {
        val cutoff = DateUtils.addBusinessDays(record, -1)
        return if (cutoff >= today) qtyNow else CorporateActions.quantityAt(ops, actions, id, cutoff)
    }

    private fun dividendPayout(
        id: Long,
        qty: BigDecimal,
        perShare: BigDecimal,
        currency: String,
        date: Int,
        status: PayoutStatus
    ): PayoutEvent {
        val gross = Money.toMinor(qty.mul(perShare).mul(fx.rateNowOrOne(currency)))
        return PayoutEvent(date, id, PayoutKind.DIVIDEND, gross, TaxModel.dividendNetMinor(gross, tax), status)
    }

    private fun dividendEvents(
        inst: Instrument,
        qtyNow: BigDecimal,
        ops: List<Operation>,
        today: Int,
        out: MutableList<PayoutEvent>
    ) {
        val events = dividends[inst.id].orEmpty().sortedBy { it.recordDate }
        val lag = medianLag(inst.id, events, ops)
        val knownRecords = ArrayList<Int>()
        for (e in events) {
            val pay = e.payDate ?: (e.recordDate + lag)
            if (pay <= today) continue
            val status = if (e.status == DividendStatus.ANNOUNCED || e.payDate != null)
                PayoutStatus.EXPECTED else PayoutStatus.ESTIMATED
            val qty = qtyForRecord(inst.id, qtyNow, ops, e.recordDate, today)
            out.add(dividendPayout(inst.id, qty, e.perShare, e.currency, pay, status))
            knownRecords.add(e.recordDate)
        }

        val recent = events.filter { it.recordDate > today - 1095 }
        val med = median(recent.map { it.perShare.toDouble() })
        val growth = BigDecimal.valueOf(1.0 + dividendGrowth)
        for (e in events.filter { it.recordDate in (today - 364)..today }) {
            if (recent.size >= 3 && e.perShare.toDouble() > 2.0 * med) continue
            val rec = DateUtils.addYears(e.recordDate, 1)
            val pay = DateUtils.addYears(e.payDate ?: (e.recordDate + lag), 1)
            if (pay <= today || pay > today + 365) continue
            if (knownRecords.any { abs(it - rec) <= 60 }) continue
            val qty = qtyForRecord(inst.id, qtyNow, ops, rec, today)
            out.add(
                dividendPayout(inst.id, qty, e.perShare.mul(growth), e.currency, pay, PayoutStatus.ESTIMATED)
            )
        }
    }

    private fun bondEvents(
        inst: Instrument,
        qtyNow: BigDecimal,
        ops: List<Operation>,
        today: Int,
        out: MutableList<PayoutEvent>
    ) {
        val schedule = BondMath.extendSchedule(bondPayments[inst.id].orEmpty(), inst.matDate, inst.couponPeriod)
        for (p in schedule) {
            if (p.payDate <= today) continue
            val kind = when (p.kind) {
                BondPaymentKind.COUPON -> PayoutKind.COUPON
                BondPaymentKind.AMORT -> PayoutKind.AMORTIZATION
                BondPaymentKind.MATURITY -> PayoutKind.REDEMPTION
                BondPaymentKind.OFFER -> continue
            }
            val qty = p.recordDate?.let { qtyForRecord(inst.id, qtyNow, ops, it, today) } ?: qtyNow
            val gross = Money.toMinor(qty.mul(p.perBond).mul(fx.rateNowOrOne(p.currency)))
            if (gross == 0L) continue
            val net = if (kind == PayoutKind.COUPON) TaxModel.couponNetMinor(gross, tax) else gross
            val status = if (p.isEstimated) PayoutStatus.ESTIMATED else PayoutStatus.EXPECTED
            out.add(PayoutEvent(p.payDate, inst.id, kind, gross, net, status))
        }

        val mat = inst.matDate
        val face = inst.faceValue ?: inst.initialFace
        if (mat != null && mat > today && face != null &&
            schedule.none { (it.kind == BondPaymentKind.MATURITY || it.kind == BondPaymentKind.AMORT) && it.payDate >= mat }
        ) {
            val amort = schedule
                .filter { it.kind == BondPaymentKind.AMORT && it.payDate > today }
                .fold(BigDecimal.ZERO) { acc, p -> acc + p.perBond }
            val residual = face - amort
            if (residual.signum() > 0) {
                val gross = Money.toMinor(qtyNow.mul(residual).mul(fx.rateNowOrOne(inst.currency)))
                if (gross > 0L) out.add(PayoutEvent(mat, inst.id, PayoutKind.REDEMPTION, gross, gross, PayoutStatus.ESTIMATED))
            }
        }
    }

    /** Лаг от закрытия реестра до выплаты: медиана по журналу пользователя, затем по ISS, иначе 14 дней. */
    private fun medianLag(id: Long, events: List<DividendEvent>, ops: List<Operation>): Int {
        val fromOps = ArrayList<Int>()
        for (op in ops) {
            if (op.instrumentId != id || op.type != OperationType.DIVIDEND) continue
            val rec = events.lastOrNull { it.recordDate <= op.tradeDate && op.tradeDate - it.recordDate <= 120 }
                ?: continue
            fromOps.add(op.tradeDate - rec.recordDate)
        }
        if (fromOps.isNotEmpty()) return medianInt(fromOps)
        val fromEvents = events.mapNotNull { e -> e.payDate?.let { it - e.recordDate } }.filter { it >= 0 }
        return if (fromEvents.isNotEmpty()) medianInt(fromEvents) else DEFAULT_LAG_DAYS
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2.0
    }

    private fun medianInt(values: List<Int>): Int = median(values.map { it.toDouble() }).toInt()

    companion object {
        const val DEFAULT_LAG_DAYS = 14
    }
}
