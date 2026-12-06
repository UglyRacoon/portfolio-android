package ru.portfolio.app.domain.model

enum class XirrMode { PORTFOLIO_WITH_CASH, SECURITIES_ONLY }

data class XirrResult(
    val rate: Double?,
    val periodDays: Int,
    val mode: XirrMode
) {
    /** Аннуализация устойчива только для периода от 30 дней. */
    val isReliable: Boolean get() = rate != null && periodDays >= 30
    val isShortPeriod: Boolean get() = periodDays < 365
}

enum class WarningKind {
    INCOMPLETE_HISTORY,
    STALE_QUOTE,
    NO_QUOTE,
    NO_FX_RATE,
    UNMATCHED_PROFIT,
    ESTIMATED_DATA,
    NEGATIVE_CASH,
    SHORT_POSITION
}

data class DataWarning(
    val kind: WarningKind,
    val instrumentId: Long? = null,
    val text: String
)

data class ProfitBreakdown(
    val realizedMinor: Long,
    val unrealizedMinor: Long,
    val dividendsMinor: Long,
    val couponsMinor: Long,
    val interestMinor: Long,
    val taxesMinor: Long,
    val feesMinor: Long,
    val fxEffectMinor: Long,
    val unmatchedMinor: Long
) {
    /** Курсовая разница уже входит в реализованную и нереализованную прибыль. */
    val totalMinor: Long
        get() = realizedMinor + unrealizedMinor + dividendsMinor + couponsMinor +
            interestMinor - taxesMinor - feesMinor

    val incomeGrossMinor: Long get() = dividendsMinor + couponsMinor + interestMinor

    companion object {
        val EMPTY = ProfitBreakdown(0, 0, 0, 0, 0, 0, 0, 0, 0)
    }
}

data class PortfolioSummary(
    val valueMinor: Long,
    val cashMinor: Long,
    val accruedMinor: Long,
    val investedMinor: Long,
    val dayChangeMinor: Long,
    val dayChangePct: Double?,
    val profit: ProfitBreakdown,
    val profitPct: Double?,
    val passive12mGrossMinor: Long,
    val passive12mNetMinor: Long,
    val passiveForwardNetMinor: Long,
    val xirr: XirrResult?,
    val asOf: Long?,
    val warnings: List<DataWarning>
) {
    companion object {
        val EMPTY = PortfolioSummary(
            valueMinor = 0, cashMinor = 0, accruedMinor = 0, investedMinor = 0,
            dayChangeMinor = 0, dayChangePct = null, profit = ProfitBreakdown.EMPTY,
            profitPct = null, passive12mGrossMinor = 0, passive12mNetMinor = 0,
            passiveForwardNetMinor = 0, xirr = null, asOf = null, warnings = emptyList()
        )
    }
}

enum class PayoutKind(val label: String) {
    DIVIDEND("Дивиденд"),
    COUPON("Купон"),
    AMORTIZATION("Амортизация"),
    REDEMPTION("Погашение")
}

enum class PayoutStatus(val label: String) {
    RECEIVED("Получено"),
    EXPECTED("Ожидается"),
    ESTIMATED("Оценка")
}

data class PayoutEvent(
    val date: Int,
    val instrumentId: Long,
    val kind: PayoutKind,
    val grossMinor: Long,
    val netMinor: Long,
    val status: PayoutStatus
) {
    val isIncome: Boolean get() = kind == PayoutKind.DIVIDEND || kind == PayoutKind.COUPON
}

data class MonthlyPayout(
    val year: Int,
    val month: Int,
    val receivedMinor: Long,
    val forecastMinor: Long
) {
    val totalMinor: Long get() = receivedMinor + forecastMinor
}

data class IncomeStats(
    val ttmGrossMinor: Long,
    val ttmNetMinor: Long,
    val dividendsTtmMinor: Long,
    val couponsTtmMinor: Long,
    val forwardGrossMinor: Long,
    val forwardNetMinor: Long,
    val monthly: List<MonthlyPayout>,
    val yieldOnCostPct: Double?,
    val forwardYieldPct: Double?
) {
    companion object {
        val EMPTY = IncomeStats(0, 0, 0, 0, 0, 0, emptyList(), null, null)
    }
}

data class DayMover(
    val instrumentId: Long,
    val secid: String,
    val name: String,
    val dayPct: Double,
    val dayPnlMinor: Long
)

data class AssetRow(
    val instrumentId: Long,
    val secid: String,
    val name: String,
    val assetClass: AssetClass,
    val currency: String,
    val qty: java.math.BigDecimal,
    val price: java.math.BigDecimal?,
    val valueMinor: Long,
    val share: Double,
    val costMinor: Long,
    val pnlMinor: Long,
    val pnlPct: Double?,
    val dayPct: Double?,
    val dayPnlMinor: Long,
    val dividendYieldPct: Double?,
    val isStale: Boolean,
    val incomplete: Boolean
)

data class AllocationSlice(
    val label: String,
    val valueMinor: Long,
    val share: Double
)

/** Точка графика. Значения в рублях (Double допустим для визуализации). */
data class SeriesPoint(
    val date: Int,
    val value: Double
)

data class ValuePoint(
    val date: Int,
    val value: Double,
    val contributed: Double
)

data class ComparisonStats(
    val portfolioTwr: Double?,
    val indexReturn: Double?,
    val alphaPp: Double?,
    val portfolioXirr: Double?,
    val indexXirr: Double?
)

enum class ChartRange(val label: String, val days: Int?) {
    M1("1М", 30),
    M3("3М", 91),
    M6("6М", 182),
    Y1("1Г", 365),
    ALL("Всё", null)
}
