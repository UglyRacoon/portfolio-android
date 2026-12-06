package ru.portfolio.app.data.net

import ru.portfolio.app.domain.model.AssetClass
import ru.portfolio.app.domain.model.BondPaymentKind
import java.math.BigDecimal

data class BoardSpec(
    val engine: String,
    val market: String,
    val board: String,
    val isBond: Boolean,
    val assetClass: AssetClass
)

object IssBoards {
    val TQBR = BoardSpec("stock", "shares", "TQBR", false, AssetClass.STOCK)
    val TQTF = BoardSpec("stock", "shares", "TQTF", false, AssetClass.FUND)
    val TQIF = BoardSpec("stock", "shares", "TQIF", false, AssetClass.FUND)
    val TQOB = BoardSpec("stock", "bonds", "TQOB", true, AssetClass.BOND_OFZ)
    val TQCB = BoardSpec("stock", "bonds", "TQCB", true, AssetClass.BOND_CORP)

    val ALL: List<BoardSpec> = listOf(TQBR, TQTF, TQIF, TQOB, TQCB)

    fun byBoard(id: String?): BoardSpec? =
        if (id == null) null else ALL.firstOrNull { it.board.equals(id, ignoreCase = true) }
}

data class IssSecurity(
    val secid: String,
    val board: String,
    val isin: String?,
    val name: String,
    val shortName: String,
    val assetClass: AssetClass,
    val currency: String,
    val lotSize: Int,
    val faceValue: BigDecimal?,
    val initialFace: BigDecimal? = null,
    val couponPeriod: Int?,
    val matDate: Int?,
    val offerDate: Int?,
    val secType: String?,
    val traded: Boolean = true
)

/** Для облигаций last и prevClose в процентах от номинала, accruedPerUnit в валюте номинала. */
data class MarketQuote(
    val secid: String,
    val board: String,
    val last: BigDecimal?,
    val prevClose: BigDecimal?,
    val accruedPerUnit: BigDecimal?,
    val yieldPct: Double?,
    val tradeTime: Long?,
    val isPercentOfFace: Boolean
)

data class IssBoardRow(
    val security: IssSecurity,
    val quote: MarketQuote?
)

data class HistoryPoint(
    val date: Int,
    val close: Double
)

data class IssDividend(
    val secid: String,
    val recordDate: Int,
    val perShare: BigDecimal,
    val currency: String
)

data class IssBondPayment(
    val kind: BondPaymentKind,
    val payDate: Int,
    val recordDate: Int?,
    val perBond: BigDecimal,
    val currency: String,
    val faceAfter: BigDecimal?
)

data class IssBondization(
    val secid: String,
    val initialFace: BigDecimal?,
    val payments: List<IssBondPayment>,
    val offerDates: List<Int>
)

data class IssSearchHit(
    val secid: String,
    val shortName: String?,
    val name: String?,
    val isin: String?,
    val isTraded: Boolean,
    val type: String?,
    val group: String?,
    val primaryBoard: String?
)

data class CbrRate(
    val currency: String,
    val date: Int,
    val rate: BigDecimal
)

data class CbrDaily(
    val effectiveDate: Int,
    val rates: Map<String, BigDecimal>
)

data class SmartLabDividend(
    val secid: String,
    val recordDate: Int,
    val perShare: BigDecimal,
    val currency: String
)
