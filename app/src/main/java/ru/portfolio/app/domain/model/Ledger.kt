package ru.portfolio.app.domain.model

import java.math.BigDecimal

/** Даты везде хранятся как epochDay (Int) по Europe/Moscow. */

data class Instrument(
    val id: Long,
    val secid: String,
    val isin: String?,
    val name: String,
    val shortName: String,
    val assetClass: AssetClass,
    val board: String,
    val currency: String,
    val lotSize: Int,
    val faceValue: BigDecimal?,
    val initialFace: BigDecimal?,
    val couponPeriod: Int?,
    val matDate: Int?,
    val offerDate: Int?,
    val sector: String?,
    val hidden: Boolean
) {
    val isBond: Boolean get() = assetClass.isBond
}

data class Operation(
    val id: Long,
    val accountId: Long,
    val instrumentId: Long?,
    val type: OperationType,
    val tradeDate: Int,
    val settleDate: Int?,
    val ts: Long,
    val qty: BigDecimal?,
    val price: BigDecimal?,
    val amountMinor: Long,
    val accruedMinor: Long,
    val feeMinor: Long,
    val taxMinor: Long,
    val currency: String,
    val ratioNum: Int?,
    val ratioDen: Int?,
    val transferGroup: String?,
    val externalId: String?,
    val source: OperationSource,
    val note: String?
) {
    val effectiveSettleDate: Int get() = settleDate ?: tradeDate
}

/** Порядок внутри дня: приоритет типа, затем ts, затем id. Покупка раньше продажи. */
val OperationOrder: Comparator<Operation> =
    compareBy<Operation>({ it.tradeDate }, { it.type.dayOrder }, { it.ts }, { it.id })

data class CorporateAction(
    val id: Long,
    val instrumentId: Long,
    val exDate: Int,
    val type: CorporateActionType,
    val num: Int,
    val den: Int,
    val newInstrumentId: Long?,
    val source: String
)

data class Quote(
    val instrumentId: Long,
    val last: BigDecimal?,
    val prevClose: BigDecimal?,
    val accruedPerUnit: BigDecimal?,
    val yieldPct: Double?,
    val tradeTime: Long?,
    val updatedAt: Long,
    val source: String
) {
    val effectivePrice: BigDecimal? get() = last ?: prevClose
}

data class DividendEvent(
    val id: Long,
    val instrumentId: Long,
    val recordDate: Int,
    val payDate: Int?,
    val perShare: BigDecimal,
    val currency: String,
    val status: DividendStatus,
    val source: DividendSource
)

data class BondPayment(
    val id: Long,
    val instrumentId: Long,
    val kind: BondPaymentKind,
    val payDate: Int,
    val recordDate: Int?,
    val perBond: BigDecimal,
    val currency: String,
    val faceAfter: BigDecimal?,
    val isEstimated: Boolean
)

/** Лот FIFO. unitCost в валюте инструмента, включает комиссию покупки. */
data class Lot(
    val accountId: Long,
    val instrumentId: Long,
    val openDate: Int,
    val qtyOpen: BigDecimal,
    val unitCost: BigDecimal,
    val accruedPaidPerUnit: BigDecimal = BigDecimal.ZERO,
    val fxAtOpen: BigDecimal = BigDecimal.ONE,
    val incomplete: Boolean = false
) {
    val cost: BigDecimal get() = qtyOpen.mul(unitCost)

    fun withQty(newQty: BigDecimal): Lot = copy(qtyOpen = newQty)
}

enum class CloseKind { SELL, AMORTIZATION, REDEMPTION, WRITE_OFF }

/** Закрытая часть лота. Суммы в базовой валюте (копейки). */
data class ClosedLot(
    val accountId: Long,
    val instrumentId: Long,
    val openDate: Int,
    val closeDate: Int,
    val qty: BigDecimal,
    val costMinor: Long,
    val proceedsMinor: Long,
    val fxEffectMinor: Long,
    val kind: CloseKind,
    val incomplete: Boolean
) {
    val realizedMinor: Long get() = proceedsMinor - costMinor
    val priceEffectMinor: Long get() = realizedMinor - fxEffectMinor
    val holdingDays: Int get() = closeDate - openDate
}

/** Позиция по портфелю: суммарное количество по счетам. costMinor в базовой валюте. */
data class Position(
    val instrumentId: Long,
    val currency: String,
    val qty: BigDecimal,
    val costMinor: Long,
    val lots: List<Lot>,
    val incomplete: Boolean
) {
    val avgUnitCost: BigDecimal?
        get() = if (qty.signum() == 0) null else Money.fromMinor(costMinor).quot(qty)
}

enum class FlowKind { DEPOSIT, WITHDRAW, BUY, SELL, INCOME, TAX, FEE, TERMINAL }

/** Денежный поток для XIRR. amountMinor со знаком, в базовой валюте. */
data class CashFlow(
    val date: Int,
    val amountMinor: Long,
    val kind: FlowKind,
    val instrumentId: Long? = null
)

data class CashBalance(
    val accountId: Long,
    val currency: String,
    val amountMinor: Long
)
