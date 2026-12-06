package ru.portfolio.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.GoalEntity
import ru.portfolio.app.data.db.PortfolioEntity
import ru.portfolio.app.di.AppContainer
import ru.portfolio.app.domain.model.IncomeStats
import ru.portfolio.app.domain.model.PayoutEvent
import ru.portfolio.app.domain.model.PortfolioSummary
import ru.portfolio.app.domain.model.SeriesPoint
import ru.portfolio.app.domain.model.ValuePoint
import ru.portfolio.app.ui.charts.ChartPoint
import ru.portfolio.app.ui.components.formatDate

enum class HistoryRange(val label: String, val days: Long?) {
    W1("7Д", 7),
    M1("1М", 30),
    M3("3М", 90),
    M6("6М", 182),
    Y1("1Г", 365),
    ALL("Всё", null),
}

enum class HistoryKind { VALUE, INDEX, CONTRIBUTED }

/** Серия графика без цветов: цвета подбирает экран из темы. */
data class HistorySeries(
    val kind: HistoryKind,
    val label: String,
    val points: List<ChartPoint>,
)

data class MoverUi(
    val instrumentId: Long,
    val name: String,
    val ticker: String,
    val valueMinor: Long,
    val changeMinor: Long,
    val changePct: Double,
    val assetClass: String = "",
)

data class HomeUiState(
    val loading: Boolean = true,
    val summary: PortfolioSummary? = null,
    val historySeries: List<HistorySeries> = emptyList(),
    val range: HistoryRange = HistoryRange.Y1,
    val income: IncomeStats? = null,
    val gainers: List<MoverUi> = emptyList(),
    val losers: List<MoverUi> = emptyList(),
    val upcoming: List<PayoutEvent> = emptyList(),
    val instrumentNames: Map<Long, String> = emptyMap(),
    val goal: GoalEntity? = null,
    val portfolios: List<PortfolioEntity> = emptyList(),
    val activePortfolioId: Long? = null,
    val indexValue: Double? = null,
    val indexPct: Double? = null,
    val usdRub: Double? = null,
    val syncing: Boolean = false,
    val lastSync: Long? = null,
    val error: String? = null,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var historyPoints: List<ValuePoint> = emptyList()
    private var indexPoints: List<SeriesPoint> = emptyList()
    private var recalcJob: Job? = null
    private var wasSyncing = false

    init {
        observePortfolios()
        observeActivePortfolio()
        observeGoal()
        observeSync()
        observeSpot()
        loadIndex()
    }

    fun refresh() {
        recalc()
    }

    fun setRange(range: HistoryRange) {
        _state.update {
            it.copy(
                range = range,
                historySeries = buildSeries(range, historyPoints, indexPoints),
            )
        }
    }

    fun selectPortfolio(id: Long?) {
        viewModelScope.launch {
            container.settings.setActivePortfolio(id)
        }
    }

    private fun observePortfolios() {
        viewModelScope.launch {
            container.portfolios.observePortfolios().collect { list ->
                _state.update { it.copy(portfolios = list) }
            }
        }
    }

    private fun observeActivePortfolio() {
        viewModelScope.launch {
            container.settings.settings
                .map { it.activePortfolioId }
                .distinctUntilChanged()
                .collect { id ->
                    _state.update { it.copy(activePortfolioId = id) }
                    recalc()
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeGoal() {
        viewModelScope.launch {
            _state
                .map { it.activePortfolioId to it.portfolios.firstOrNull()?.id }
                .distinctUntilChanged()
                .flatMapLatest { (active, first) ->
                    val id = active ?: first
                    val flow: Flow<GoalEntity?> =
                        if (id == null) flowOf(null) else container.portfolios.observeGoal(id)
                    flow
                }
                .collect { goal -> _state.update { it.copy(goal = goal) } }
        }
    }

    private fun observeSpot() {
        viewModelScope.launch {
            container.settings.spot.collect { rates ->
                _state.update { it.copy(usdRub = rates["USD"]?.toDouble()) }
            }
        }
    }

    private fun observeSync() {
        viewModelScope.launch {
            container.sync.state.collect { s ->
                val running = s.running
                _state.update { it.copy(syncing = running, lastSync = s.lastReport?.finishedAt) }
                if (wasSyncing && !running) {
                    loadIndex()
                    recalc()
                }
                wasSyncing = running
            }
        }
    }

    private fun loadIndex() {
        viewModelScope.launch {
            try {
                val series = container.market.indexSeries("IMOEX")
                indexPoints = series
                val last = series.lastOrNull()?.value
                val prev = series.dropLast(1).lastOrNull()?.value
                val pct = if (last != null && prev != null && prev != 0.0) (last / prev - 1) * 100 else null
                _state.update {
                    it.copy(
                        indexValue = last,
                        indexPct = pct,
                        historySeries = buildSeries(it.range, historyPoints, indexPoints),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Индекс — вспомогательный: без сети график строится без него.
            }
        }
    }

    private fun recalc() {
        recalcJob?.cancel()
        recalcJob = viewModelScope.launch {
            val portfolioId = container.settings.settings.value.portfolioFilter
            _state.update { it.copy(loading = it.summary == null, error = null) }
            try {
                val result = withContext(Dispatchers.Default) {
                    container.analytics.analyze(portfolioId)
                }
                val names: Map<Long, String> = result.rows.associate { r -> r.instrumentId to r.name }
                val classes: Map<Long, String> = result.rows.associate { r -> r.instrumentId to r.assetClass.name }
                val gainers = result.gainers(3)
                    .map { r ->
                        MoverUi(
                            instrumentId = r.instrumentId,
                            name = r.name,
                            ticker = r.secid,
                            valueMinor = 0L,
                            changeMinor = r.dayPnlMinor,
                            changePct = r.dayPct,
                            assetClass = classes[r.instrumentId].orEmpty(),
                        )
                    }
                    .filter { it.changeMinor > 0 }
                val losers = result.losers(3)
                    .map { r ->
                        MoverUi(
                            instrumentId = r.instrumentId,
                            name = r.name,
                            ticker = r.secid,
                            valueMinor = 0L,
                            changeMinor = r.dayPnlMinor,
                            changePct = r.dayPct,
                            assetClass = classes[r.instrumentId].orEmpty(),
                        )
                    }
                    .filter { it.changeMinor < 0 }

                historyPoints = result.history.points()

                _state.update {
                    it.copy(
                        loading = false,
                        summary = result.summary,
                        income = result.income,
                        gainers = gainers,
                        losers = losers,
                        upcoming = result.forecast.take(5),
                        instrumentNames = names,
                        historySeries = buildSeries(it.range, historyPoints, indexPoints),
                        error = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "Не удалось рассчитать портфель",
                    )
                }
            }
        }
    }

    private fun buildSeries(
        range: HistoryRange,
        points: List<ValuePoint>,
        index: List<SeriesPoint>,
    ): List<HistorySeries> {
        if (points.size < 2) return emptyList()

        val lastDate = points.last().date
        val from = range.days?.let { lastDate - it.toInt() }
        val window = if (from == null) points else points.filter { it.date >= from }
        val cut = if (window.size >= 2) window else points

        val result = ArrayList<HistorySeries>(3)

        result += HistorySeries(
            kind = HistoryKind.VALUE,
            label = "Стоимость",
            points = cut.map {
                ChartPoint(
                    x = it.date.toFloat(),
                    y = it.value.toDouble(),
                    label = formatDate(java.time.LocalDate.ofEpochDay(it.date.toLong())),
                )
            },
        )

        // Индекс приводится к масштабу портфеля на начало окна.
        val start = cut.first().date
        val end = cut.last().date
        val indexWindow = index.filter { it.date >= start && it.date <= end }
        val base = indexWindow.firstOrNull()?.value?.toDouble() ?: 0.0
        val anchor = cut.first().value.toDouble().takeIf { it > 0.0 }
            ?: cut.first().contributed.toDouble()
        if (indexWindow.size >= 2 && base > 0.0 && anchor > 0.0) {
            val scale = anchor / base
            result += HistorySeries(
                kind = HistoryKind.INDEX,
                label = "IMOEX",
                points = indexWindow.map {
                    ChartPoint(
                        x = it.date.toFloat(),
                        y = it.value.toDouble() * scale,
                        label = formatDate(java.time.LocalDate.ofEpochDay(it.date.toLong())),
                    )
                },
            )
        }

        result += HistorySeries(
            kind = HistoryKind.CONTRIBUTED,
            label = "Вложено",
            points = cut.map {
                ChartPoint(
                    x = it.date.toFloat(),
                    y = it.contributed.toDouble(),
                    label = formatDate(java.time.LocalDate.ofEpochDay(it.date.toLong())),
                )
            },
        )
        return result
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { HomeViewModel(container) }
        }
    }
}
