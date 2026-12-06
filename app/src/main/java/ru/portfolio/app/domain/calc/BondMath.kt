package ru.portfolio.app.domain.calc

import ru.portfolio.app.domain.model.BondPayment
import ru.portfolio.app.domain.model.BondPaymentKind
import ru.portfolio.app.domain.model.Money
import ru.portfolio.app.domain.model.mul
import ru.portfolio.app.domain.model.quot
import java.math.BigDecimal
import java.math.RoundingMode

object BondMath {

    data class Ytm(val rate: Double?, val estimated: Boolean)

    /** НКД на одну облигацию: C * (d - S) / (E - S), округление до копеек как на бирже. */
    fun accruedPerBond(coupon: BigDecimal, periodStart: Int, periodEnd: Int, date: Int): BigDecimal {
        val len = periodEnd - periodStart
        if (len <= 0) return BigDecimal.ZERO
        val d = date.coerceIn(periodStart, periodEnd)
        return coupon.mul(BigDecimal(d - periodStart)).quot(BigDecimal(len))
            .setScale(2, RoundingMode.HALF_UP)
    }

    /**
     * НКД по графику купонов. Дата выплаты купона относится к новому периоду (S = дата выплаты).
     * Если предыдущего купона нет, начало периода: E - couponPeriodDays.
     */
    fun accruedAt(payments: List<BondPayment>, couponPeriodDays: Int?, date: Int): BigDecimal? {
        val coupons = payments.filter { it.kind == BondPaymentKind.COUPON }.sortedBy { it.payDate }
        return accruedAtSorted(coupons, couponPeriodDays, date)
    }

    /** То же по уже отфильтрованному и отсортированному графику купонов (без аллокаций на каждый день). */
    fun accruedAtSorted(coupons: List<BondPayment>, couponPeriodDays: Int?, date: Int): BigDecimal? {
        if (coupons.isEmpty()) return null
        var lo = 0
        var hi = coupons.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (coupons[mid].payDate <= date) lo = mid + 1 else hi = mid
        }
        val next = coupons.getOrNull(lo) ?: return null
        val prev = coupons.getOrNull(lo - 1)
        val start = prev?.payDate
            ?: couponPeriodDays?.let { next.payDate - it }
            ?: return null
        return accruedPerBond(next.perBond, start, next.payDate, date)
    }

    /** Номинал на конец даты с учётом амортизаций. */
    fun faceAt(initialFace: BigDecimal, payments: List<BondPayment>, date: Int): BigDecimal {
        val done = payments.filter { it.kind == BondPaymentKind.AMORT && it.payDate <= date }
        return faceAtSorted(initialFace, done, date)
    }

    /** Номинал по уже отфильтрованным амортизациям (отсортированы по payDate). */
    fun faceAtSorted(initialFace: BigDecimal, amort: List<BondPayment>, date: Int): BigDecimal {
        var last: BondPayment? = null
        for (p in amort) {
            if (p.payDate > date) break
            last = p
        }
        val after = last?.faceAfter ?: run {
            if (last == null) return initialFace
            var sum = BigDecimal.ZERO
            for (p in amort) {
                if (p.payDate > date) break
                sum += p.perBond
            }
            return (initialFace - sum).max(BigDecimal.ZERO)
        }
        return after
    }

    /** Номинал непосредственно перед датой (до амортизации в эту дату). */
    fun faceBefore(initialFace: BigDecimal, payments: List<BondPayment>, date: Int): BigDecimal =
        faceAt(initialFace, payments, date - 1)

    fun cleanPerBond(pricePct: BigDecimal, face: BigDecimal): BigDecimal =
        pricePct.mul(face).quot(Money.HUNDRED)

    fun dirtyPerBond(pricePct: BigDecimal, face: BigDecimal, accrued: BigDecimal): BigDecimal =
        cleanPerBond(pricePct, face) + accrued

    /** Доля погашенного номинала f = A / F0, не более 1. */
    fun amortFraction(perBond: BigDecimal, faceBefore: BigDecimal): BigDecimal =
        if (faceBefore.signum() <= 0) BigDecimal.ZERO
        else perBond.quot(faceBefore).min(BigDecimal.ONE)

    /** Купоны на одну облигацию с payDate в (fromExclusive, toInclusive]. */
    fun couponsInRange(payments: List<BondPayment>, fromExclusive: Int, toInclusive: Int): BigDecimal =
        payments
            .filter {
                it.kind == BondPaymentKind.COUPON && it.payDate > fromExclusive && it.payDate <= toInclusive
            }
            .fold(BigDecimal.ZERO) { acc, p -> acc + p.perBond }

    /** Текущая доходность: купоны за 12 мес вперёд / чистая цена. */
    fun currentYield(payments: List<BondPayment>, pricePct: BigDecimal, face: BigDecimal, today: Int): Double? {
        val price = cleanPerBond(pricePct, face)
        if (price.signum() <= 0) return null
        val coupons = couponsInRange(payments, today - 1, today + 364)
        if (coupons.signum() == 0) return null
        return coupons.quot(price).toDouble()
    }

    /**
     * Достраивает график, если он кончается раньше погашения (плавающий купон):
     * последний известный купон и тот же период до matDate, isEstimated = true.
     */
    fun extendSchedule(
        payments: List<BondPayment>,
        matDate: Int?,
        couponPeriodDays: Int?
    ): List<BondPayment> {
        val coupons = payments.filter { it.kind == BondPaymentKind.COUPON }.sortedBy { it.payDate }
        if (coupons.isEmpty() || matDate == null) return payments
        val last = coupons.last()
        if (last.payDate >= matDate) return payments
        val step = if (coupons.size >= 2) last.payDate - coupons[coupons.size - 2].payDate
        else couponPeriodDays ?: return payments
        if (step <= 0) return payments

        val extra = ArrayList<BondPayment>()
        var d = last.payDate + step
        while (d <= matDate) {
            extra.add(last.copy(id = 0L, payDate = d, recordDate = null, isEstimated = true))
            d += step
        }
        val lastDate = extra.lastOrNull()?.payDate ?: last.payDate
        if (matDate - lastDate > 7) {
            extra.add(last.copy(id = 0L, payDate = matDate, recordDate = null, isEstimated = true))
        }
        return (payments + extra).sortedBy { it.payDate }
    }

    /**
     * Доходность к погашению, эффективная годовая ACT/365:
     * -(clean + НКД) + Σ CF_k / (1 + y)^((t_k - t_0) / 365) = 0. Оферты не учитываются.
     * Если график не содержит возврата номинала, остаток номинала ставится на matDate.
     */
    fun ytm(
        pricePct: BigDecimal,
        face: BigDecimal,
        accrued: BigDecimal,
        payments: List<BondPayment>,
        settle: Int,
        matDate: Int?
    ): Ytm {
        val dirty = dirtyPerBond(pricePct, face, accrued)
        if (dirty.signum() <= 0) return Ytm(null, false)
        val future = payments.filter { it.payDate > settle && it.kind != BondPaymentKind.OFFER }
        val maturityDates = future.filter { it.kind == BondPaymentKind.MATURITY }.map { it.payDate }.toSet()

        val flows = ArrayList<XirrFlow>()
        flows.add(XirrFlow(settle, -dirty.toDouble()))
        var estimated = false
        var returned = BigDecimal.ZERO
        for (p in future) {
            when (p.kind) {
                BondPaymentKind.COUPON -> flows.add(XirrFlow(p.payDate, p.perBond.toDouble()))
                BondPaymentKind.AMORT -> {
                    if (p.payDate in maturityDates) continue
                    flows.add(XirrFlow(p.payDate, p.perBond.toDouble()))
                    returned += p.perBond
                }
                BondPaymentKind.MATURITY -> {
                    flows.add(XirrFlow(p.payDate, p.perBond.toDouble()))
                    returned += p.perBond
                }
                BondPaymentKind.OFFER -> Unit
            }
            if (p.isEstimated) estimated = true
        }
        if (maturityDates.isEmpty() && matDate != null && matDate > settle) {
            val residual = face - returned
            if (residual.compareTo(BigDecimal("0.005")) > 0) {
                flows.add(XirrFlow(matDate, residual.toDouble()))
            }
        }
        return Ytm(Xirr.solve(flows), estimated)
    }
}
