package ru.portfolio.app.ui.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.data.repo.MarketRepository
import ru.portfolio.app.domain.calc.AnalysisResult
import ru.portfolio.app.domain.model.SeriesPoint
import ru.portfolio.app.domain.model.ValuePoint
import ru.portfolio.app.ui.charts.BarItem
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.classLabel
import ru.portfolio.app.ui.common.dateOf
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.monthShort
import ru.portfolio.app.ui.common.numOf
import ru.portfolio.app.ui.common.numOrNull
import java.time.LocalDate
import java.time.YearMonth

enum class AnalyticsTab(val label: String) {
    OVERVIEW("Обзор"), DIVIDENDS("Дивиденды"), ALLOCATION("Диверсификация"), PROFIT("Доходность")
}

enum class AllocationDim(val label: String) {
    ASSET("Активы"), CLASS("Классы"), CURRENCY("Валюты"), SECTOR("Сектора")
}

data class DividendsUi(
    val receivedBars: List<BarItem>,
    val forecastBars: List<BarItem>,
    val received12Minor: Long,
    val forecast12Minor: Long,
    val yocPct: Double,
    val forecastYocPct: Double,
    val hasData: Boolean,
)

/** minor == null — строка-заголовок группы. */
data class ProfitLine(val label: String, val minor: Long?, val signed: Boolean = false)

data class CompareUi(
    val twrPct: Double?,
    val imoexPct: Double?,
    val alphaPp: Double?,
    val from: LocalDate?,
    val to: LocalDate?,
)

data class AnalyticsData(
    val result: AnalysisResult,
    val dividends: DividendsUi,
    val profit: List<ProfitLine>,
    val compare: CompareUi,
    val history: List<ValuePoint>,
    val index: List<SeriesPoint>,
)

class AnalyticsViewModel(
    private val portfolioId: Long?,
    private val analytics: AnalyticsRepository,
    private val market: MarketRepository,
) : ViewModel() {

    private val _load = MutableStateFlow<Load<AnalyticsData>>(Load.Loading)
    val load: StateFlow<Load<AnalyticsData>> = _load.asStateFlow()
    private val _tab = MutableStateFlow(AnalyticsTab.OVERVIEW)
    val tab: StateFlow<AnalyticsTab> = _tab.asStateFlow()
    private val _dim = MutableStateFlow(AllocationDim.ASSET)
    val dim: StateFlow<AllocationDim> = _dim.asStateFlow()

    init {
        refresh()
    }

    fun selectTab(t: AnalyticsTab) { _tab.value = t }
    fun selectDim(d: AllocationDim) { _dim.value = d }

    fun refresh() {
        viewModelScope.launch {
            if (_load.value !is Load.Data) _load.value = Load.Loading
            _load.value = loadCatching { build(analytics.analyze(portfolioId)) }
        }
    }

    private suspend fun build(r: AnalysisResult): AnalyticsData {
        val received = r.received.map { LocalDate.ofEpochDay(it.date.toLong()) to it.netMinor }
        val forecast = r.forecast.map { LocalDate.ofEpochDay(it.date.toLong()) to it.netMinor }
        val index = runCatching { market.indexSeries("IMOEX") }.getOrDefault(emptyList())
        return AnalyticsData(
            result = r,
            dividends = dividends(r, received, forecast),
            profit = profit(r, received.sumOf { it.second }),
            compare = compare(r),
            history = r.history.points(),
            index = index,
        )
    }

    private fun bars(events: List<Pair<LocalDate, Long>>, first: YearMonth): Pair<List<BarItem>, Long> {
        val sums = events.groupBy { YearMonth.from(it.first) }.mapValues { e -> e.value.sumOf { it.second } }
        val months = (0 until 12).map { first.plusMonths(it.toLong()) }
        return months.map { BarItem(monthShort(it), (sums[it] ?: 0L) / 100.0) } to months.sumOf { sums[it] ?: 0L }
    }

    private fun dividends(
        r: AnalysisResult,
        received: List<Pair<LocalDate, Long>>,
        forecast: List<Pair<LocalDate, Long>>,
    ): DividendsUi {
        val now = YearMonth.now()
        val (rb, rSum) = bars(received, now.minusMonths(11))
        val (fb, fSum) = bars(forecast, now)
        val cost = r.rows.sumOf { it.costMinor }
        fun yoc(x: Long) = if (cost > 0) x * 100.0 / cost else 0.0
        return DividendsUi(rb, fb, rSum, fSum, yoc(rSum), yoc(fSum), received.isNotEmpty() || forecast.isNotEmpty())
    }

    private fun profit(r: AnalysisResult, incomeMinor: Long): List<ProfitLine> {
        val rows = r.rows
        val pnl = rows.sumOf { it.pnlMinor }
        val out = mutableListOf<ProfitLine>()
        out += ProfitLine("Итого", null)
        out += ProfitLine("Вложено", rows.sumOf { it.costMinor })
        out += ProfitLine("Текущая стоимость", rows.sumOf { it.valueMinor })
        out += ProfitLine("Переоценка позиций", pnl, true)
        out += ProfitLine("Полученные выплаты", incomeMinor, true)
        out += ProfitLine("Общий результат", pnl + incomeMinor, true)
        out += ProfitLine("По классам активов", null)
        out += rows.groupBy { it.assetClass.toString() }
            .map { (k, v) -> ProfitLine(classLabel(k), v.sumOf { it.pnlMinor }, true) }
            .sortedByDescending { it.minor }
        val best = rows.sortedByDescending { it.pnlMinor }.take(3).filter { it.pnlMinor > 0 }
        val worst = rows.sortedBy { it.pnlMinor }.take(3).filter { it.pnlMinor < 0 }
        if (best.isNotEmpty()) {
            out += ProfitLine("Лучшие позиции", null)
            out += best.map { ProfitLine(it.secid, it.pnlMinor, true) }
        }
        if (worst.isNotEmpty()) {
            out += ProfitLine("Худшие позиции", null)
            out += worst.map { ProfitLine(it.secid, it.pnlMinor, true) }
        }
        return out
    }

    private suspend fun compare(r: AnalysisResult): CompareUi {
        val twr = r.twr.total()?.times(100)
            ?.takeIf { it.isFinite() && kotlin.math.abs(it) <= 200.0 }
            ?: r.summary.profitPct
        val from = if (r.history.size > 0) LocalDate.ofEpochDay(r.history.dates.first().toLong()) else null
        val to = if (r.history.size > 0) LocalDate.ofEpochDay(r.history.dates.last().toLong()) else null
        val imoex = if (from != null && to != null) runCatching { imoexReturn(from, to) }.getOrNull() else null
        return CompareUi(twr, imoex, if (twr != null && imoex != null) twr - imoex else null, from, to)
    }

    private suspend fun imoexReturn(from: LocalDate, to: LocalDate): Double? {
        val pts = market.indexSeries("IMOEX")
            .map { LocalDate.ofEpochDay(it.date.toLong()) to numOf(it.value) }
            .sortedBy { it.first }
        val a = pts.firstOrNull { !it.first.isBefore(from) }
        val b = pts.lastOrNull { !it.first.isAfter(to) }
        return if (a == null || b == null || a.second <= 0.0) null else (b.second / a.second - 1) * 100
    }
}
