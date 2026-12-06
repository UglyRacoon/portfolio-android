package ru.portfolio.app.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.db.toDomain
import ru.portfolio.app.data.db.toDomainActions
import ru.portfolio.app.data.db.toDomainOperations
import ru.portfolio.app.data.db.toDomainPayments
import ru.portfolio.app.data.db.toPoint
import ru.portfolio.app.data.db.toSeriesByInstrument
import ru.portfolio.app.data.prefs.AppSettings
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.domain.calc.AnalysisResult
import ru.portfolio.app.domain.calc.FxConverter
import ru.portfolio.app.domain.calc.FxPoint
import ru.portfolio.app.domain.calc.MarketData
import ru.portfolio.app.domain.calc.PortfolioAnalyzer
import ru.portfolio.app.domain.model.FxSource
import ru.portfolio.app.domain.model.Operation
import java.math.BigDecimal

class AnalysisInput(
    val ops: List<Operation>,
    val market: MarketData,
    val analyzer: PortfolioAnalyzer,
    val today: Int,
    val now: Long
)

class AnalyticsRepository(
    private val db: AppDatabase,
    private val settings: SettingsStore
) {

    @OptIn(FlowPreview::class)
    fun invalidations(): Flow<Unit> {
        val flows: List<Flow<Any?>> = listOf(
            db.operationDao().observeAll(),
            db.quoteDao().observeAll(),
            db.dividendDao().observeAll(),
            db.bondPaymentDao().observeAll(),
            db.corporateActionDao().observeAll(),
            db.instrumentDao().observeAll(),
            db.fxRateDao().observeAll(),
            db.accountDao().observeAll(),
            db.portfolioDao().observeAll(),
            settings.spot,
            settings.settings
                .map { listOf<Any?>(it.taxRate, it.progressiveTax, it.fxSource, it.includeInterest, it.dividendGrowthPct) }
                .distinctUntilChanged()
        )
        return combine(flows) { Unit }.debounce(250)
    }

    suspend fun loadInput(portfolioId: Long?, now: Long = System.currentTimeMillis()): AnalysisInput =
        withContext(Dispatchers.IO) {
            val s = settings.current
            val base = if (portfolioId != null) {
                db.portfolioDao().getById(portfolioId)?.baseCurrency ?: "RUB"
            } else {
                "RUB"
            }
            val entities = if (portfolioId != null) {
                db.operationDao().getByPortfolio(portfolioId)
            } else {
                val archived = db.portfolioDao().getAll().filter { it.archived }.map { it.id }.toSet()
                val excluded = if (archived.isEmpty()) emptySet() else {
                    db.accountDao().getAll().filter { it.portfolioId in archived }.map { it.id }.toSet()
                }
                db.operationDao().getAll().filter { it.accountId !in excluded }
            }
            val ops = entities.toDomainOperations()
            val usedIds = ops.mapNotNull { it.instrumentId }.toSet()
            val history = if (usedIds.isEmpty()) emptyMap() else {
                db.priceHistoryDao().getForInstruments(usedIds.toList(), 0).toSeriesByInstrument()
            }
            val points = db.fxRateDao().getAll().map { it.toPoint() }
            val fx = FxConverter(baseCurrency = base, points = points, spot = buildSpot(s, points))
            val market = MarketData(
                instruments = db.instrumentDao().getAll().map { it.toDomain() }.associateBy { it.id },
                quotes = db.quoteDao().getAll().map { it.toDomain() }.associateBy { it.instrumentId },
                history = history,
                actions = db.corporateActionDao().getAll().toDomainActions(),
                bondPayments = db.bondPaymentDao().getAll().toDomainPayments().groupBy { it.instrumentId },
                dividends = db.dividendDao().getAll().map { it.toDomain() }.groupBy { it.instrumentId },
                fx = fx
            )
            val analyzer = PortfolioAnalyzer(
                market = market,
                tax = s.tax,
                includeInterest = s.includeInterest,
                dividendGrowth = s.dividendGrowthPct / 100.0
            )
            AnalysisInput(ops, market, analyzer, MarketClock.today(now), now)
        }

    suspend fun run(input: AnalysisInput) = withContext(Dispatchers.Default) {
        input.analyzer.analyze(input.ops, input.today, input.now)
    }

    suspend fun analyze(portfolioId: Long?): AnalysisResult {
        val now = System.currentTimeMillis()
        cache[portfolioId]?.let { (at, value) -> if (now - at < 120_000) return value }
        val value = run(loadInput(portfolioId))
        cache[portfolioId] = now to value
        return value
    }

    private val cache = HashMap<Long?, Pair<Long, AnalysisResult>>()

    private fun buildSpot(s: AppSettings, points: List<FxPoint>): Map<String, BigDecimal> {
        val latest = HashMap<String, FxPoint>()
        for (p in points) {
            val cur = latest[p.currency]
            if (cur == null || p.date > cur.date) latest[p.currency] = p
        }
        val out = HashMap<String, BigDecimal>()
        for ((code, p) in latest) out[code] = p.rate
        if (s.fxSource == FxSource.MOEX) out.putAll(settings.spot.value)
        return out
    }
}
