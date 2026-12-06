package ru.portfolio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.portfolio.app.domain.calc.CashLedger
import ru.portfolio.app.domain.calc.CorporateActions
import ru.portfolio.app.domain.calc.FifoLedger
import ru.portfolio.app.domain.calc.FxConverter
import ru.portfolio.app.domain.model.CorporateAction
import ru.portfolio.app.domain.model.CorporateActionType
import ru.portfolio.app.domain.model.FlowKind
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationSource
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal
import java.time.LocalDate

/** Регрессии по FIFO и денежному леджеру. */
class LedgerRegressionTest {

    private fun day(s: String): Int = LocalDate.parse(s).toEpochDay().toInt()

    private var seq = 0L

    private fun op(
        type: OperationType,
        date: String,
        qty: String? = null,
        amountMinor: Long = 0L,
        feeMinor: Long = 0L,
        taxMinor: Long = 0L,
        instrumentId: Long? = 1L,
        currency: String = "RUB",
        transferGroup: String? = null
    ): Operation {
        val d = day(date)
        seq++
        return Operation(
            id = seq, accountId = 1L, instrumentId = instrumentId, type = type,
            tradeDate = d, settleDate = null, ts = d * 86_400_000L + seq,
            qty = qty?.let { BigDecimal(it) }, price = null,
            amountMinor = amountMinor, accruedMinor = 0L, feeMinor = feeMinor, taxMinor = taxMinor,
            currency = currency, ratioNum = null, ratioDen = null, transferGroup = transferGroup,
            externalId = null, source = OperationSource.MANUAL, note = null
        )
    }

    @Test
    fun fifo_sells_oldest_lot_first_and_realizes_pnl() {
        val ops = listOf(
            op(OperationType.BUY, "2024-01-10", qty = "10", amountMinor = 100_000L),   // 10 × 100
            op(OperationType.BUY, "2024-02-10", qty = "10", amountMinor = 150_000L),   // 10 × 150
            op(OperationType.SELL, "2024-03-01", qty = "4", amountMinor = 48_000L)     // 4 × 120
        )
        val r = FifoLedger().replay(ops, asOf = day("2024-03-31"))
        // FIFO: 4 × (120 − 100) = 80 ₽
        assertEquals(8_000L, r.realizedMinor())
        val open = r.positions().single()
        assertEquals(0, BigDecimal("16").compareTo(open.qty))
        // открыто: 6 ед. по 100 (60 000) и 10 ед. по 150 (150 000) = 210 000 коп.
        assertEquals(210_000L, open.costMinor)
    }

    @Test
    fun split_scales_quantity_and_cost() {
        val ops = listOf(
            op(OperationType.BUY, "2024-01-10", qty = "10", amountMinor = 100_000L)
        )
        val split = CorporateAction(
            id = 1L, instrumentId = 1L, exDate = day("2024-02-01"),
            type = CorporateActionType.SPLIT, num = 2, den = 1,
            newInstrumentId = null, source = "test"
        )
        val r = FifoLedger(actions = listOf(split)).replay(ops, asOf = day("2024-03-01"))
        val lot = r.openLots.single()
        assertEquals(0, BigDecimal("20").compareTo(lot.qtyOpen))
        assertEquals(0, BigDecimal("50").compareTo(lot.unitCost))
    }

    @Test
    fun tax_reduces_cash_and_is_not_income() {
        val tax = op(OperationType.TAX, "2024-03-05", amountMinor = 130_000L, instrumentId = null)
        assertEquals(-130_000L, CashLedger.cashDelta(tax))
    }

    @Test
    fun dividend_increases_cash_minus_its_tax() {
        val div = op(OperationType.DIVIDEND, "2024-03-05", amountMinor = 100_000L, taxMinor = 13_000L, instrumentId = 1L)
        assertEquals(87_000L, CashLedger.cashDelta(div))
    }

    @Test
    fun deposit_is_external_flow_and_withdraw_is_outflow() {
        val dep = op(OperationType.DEPOSIT, "2024-01-02", amountMinor = 1_000_000L, instrumentId = null)
        val wd = op(OperationType.WITHDRAW, "2024-02-02", amountMinor = 200_000L, instrumentId = null)
        val flows = CashLedger.flowsWithCash(listOf(dep, wd), FxConverter(), day("2024-03-01"), 0L)
        assertEquals(2, flows.size)
        assertEquals(FlowKind.DEPOSIT, flows[0].kind)
        assertEquals(-1_000_000L, flows[0].amountMinor)
        assertEquals(FlowKind.WITHDRAW, flows[1].kind)
        assertEquals(200_000L, flows[1].amountMinor)
    }

    @Test
    fun write_off_does_not_change_cash() {
        val wo = op(OperationType.WRITE_OFF, "2024-03-05", qty = "1", instrumentId = 1L)
        assertTrue(CashLedger.cashDelta(wo) == 0L)
    }
}
