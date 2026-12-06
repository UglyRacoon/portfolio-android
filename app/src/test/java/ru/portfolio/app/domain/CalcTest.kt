package ru.portfolio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import ru.portfolio.app.domain.calc.BondMath
import ru.portfolio.app.domain.calc.Xirr
import ru.portfolio.app.domain.calc.XirrFlow
import ru.portfolio.app.domain.model.Money
import java.math.BigDecimal
import java.time.LocalDate

class CalcTest {

    private fun day(s: String): Int = LocalDate.parse(s).toEpochDay().toInt()

    @Test
    fun xirr_simple_year() {
        val r = Xirr.solve(
            listOf(
                XirrFlow(day("2020-01-01"), -100_000.0),
                XirrFlow(day("2020-12-31"), 110_000.0),
            )
        )
        assertNotNull(r)
        assertEquals(0.10, r!!, 0.005)
    }

    @Test
    fun xirr_multiple_flows_matches_reference() {
        // Эталон посчитан независимой бисекцией по тем же потокам: 24.1626 %.
        val r = Xirr.solve(
            listOf(
                XirrFlow(day("2020-01-01"), -10_000.0),
                XirrFlow(day("2020-07-01"), -5_000.0),
                XirrFlow(day("2021-01-01"), 18_000.0),
            )
        )
        assertNotNull(r)
        assertEquals(0.241626, r!!, 0.0005)
    }

    @Test
    fun xirr_without_positive_flow_is_minus_one() {
        val r = Xirr.solve(listOf(XirrFlow(day("2020-01-01"), -100.0)))
        assertEquals(-1.0, r!!, 0.0)
    }

    @Test
    fun money_allocate_keeps_total() {
        val parts = Money.allocate(
            100L,
            listOf(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)
        )
        assertEquals(3, parts.size)
        assertEquals(100L, parts.sum())
        assertEquals(1L, parts.max() - parts.min())
    }

    @Test
    fun accrued_coupon_is_linear_inside_period() {
        val accrued = BondMath.accruedPerBond(
            coupon = BigDecimal("50"),
            periodStart = day("2026-01-01"),
            periodEnd = day("2026-07-02"),
            date = day("2026-04-02"),
        )
        // 91 день из 182 — половина купона.
        assertEquals(25.0, accrued.toDouble(), 0.01)
    }
}
