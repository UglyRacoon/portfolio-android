package ru.portfolio.app.ui.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.db.toDomainActions
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.model.AssetRow
import ru.portfolio.app.domain.model.BondPaymentKind
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.epochDate
import ru.portfolio.app.ui.common.kindLabel
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.moneyOf
import ru.portfolio.app.ui.common.numOf
import java.time.LocalDate

enum class AssetSort(val label: String) {
    VALUE("Стоимость"), PNL("P&L"), PNL_PCT("P&L %"), DAY("День"), YIELD("Див. доходность"), NAME("А–Я")
}

data class AssetsFilter(
    val assetClass: String? = null,
    val query: String = "",
    val sort: AssetSort = AssetSort.VALUE,
    val desc: Boolean = true,
)

/** Строка вкладки «Операции»: текущие операции портфеля, новые сверху. */
data class PortfolioOpLine(val date: LocalDate?, val title: String, val subtitle: String, val amount: String)

/** Строка вкладки «Корпоративные действия»: сплиты, смена ISIN, амортизации и погашения облигаций. */
data class CorpLine(val date: LocalDate, val title: String, val subtitle: String?)

class AssetsViewModel(
    private val portfolioId: Long?,
    private val analytics: AnalyticsRepository,
    private val portfolios: PortfolioRepository,
    private val db: AppDatabase,
) : ViewModel() {

    private val _ops = MutableStateFlow<List<PortfolioOpLine>>(emptyList())
    val ops: StateFlow<List<PortfolioOpLine>> = _ops.asStateFlow()
    private val _actions = MutableStateFlow<List<CorpLine>>(emptyList())
    val actions: StateFlow<List<CorpLine>> = _actions.asStateFlow()

    private val _load = MutableStateFlow<Load<List<AssetRow>>>(Load.Loading)
    val load: StateFlow<Load<List<AssetRow>>> = _load.asStateFlow()

    private val _filter = MutableStateFlow(AssetsFilter())
    val filter: StateFlow<AssetsFilter> = _filter.asStateFlow()

    val visible: StateFlow<List<AssetRow>> = combine(_load, _filter) { l, f ->
        if (l is Load.Data) apply(l.value, f) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        refresh()
        viewModelScope.launch {
            portfolios.observeOperations(portfolioId).collect { list -> loadTabs(list) }
        }
    }

    private suspend fun loadTabs(list: List<Operation>) {
        val (ops, actions) = withContext(Dispatchers.IO) {
            val secids = db.instrumentDao().getAll().associate { it.id to it.secid }
            val ids = list.mapNotNull { it.instrumentId }.toSet()

            val ops = list
                .sortedWith(compareByDescending<Operation> { it.tradeDate }.thenByDescending { it.ts })
                .take(MAX_OPS)
                .map { o ->
                    PortfolioOpLine(
                        date = epochDate(o.tradeDate),
                        title = o.type.label,
                        subtitle = o.instrumentId?.let { secids[it] } ?: "Денежная операция",
                        amount = moneyOf(o.amountMinor),
                    )
                }

            val splitsAndSwaps = db.corporateActionDao().getAll()
                .filter { it.instrumentId in ids }
                .toDomainActions()
                .mapNotNull { a ->
                    epochDate(a.exDate)?.let { d ->
                        CorpLine(d, "${secids[a.instrumentId] ?: "Инструмент"} · ${a.type.label}", "Соотношение ${a.num}:${a.den}")
                    }
                }
            // Амортизации и погашения облигаций берутся из графика выплат облигаций
            val bondEvents = db.bondPaymentDao().getAll()
                .filter { it.instrumentId in ids && (it.kind == BondPaymentKind.AMORT.name || it.kind == BondPaymentKind.MATURITY.name) }
                .mapNotNull { p ->
                    epochDate(p.payDate)?.let { d ->
                        CorpLine(d, "${secids[p.instrumentId] ?: "Облигация"} · ${kindLabel(p.kind)}", null)
                    }
                }
            ops to (splitsAndSwaps + bondEvents).sortedByDescending { it.date }
        }
        _ops.value = ops
        _actions.value = actions
    }

    fun refresh() {
        viewModelScope.launch {
            if (_load.value !is Load.Data) _load.value = Load.Loading
            _load.value = loadCatching { analytics.analyze(portfolioId).rows }
        }
    }

    fun setQuery(q: String) = _filter.update { it.copy(query = q) }
    fun setClass(c: String?) = _filter.update { it.copy(assetClass = c) }
    fun setSort(s: AssetSort) = _filter.update {
        if (it.sort == s) it.copy(desc = !it.desc) else it.copy(sort = s, desc = s != AssetSort.NAME)
    }

    private fun apply(rows: List<AssetRow>, f: AssetsFilter): List<AssetRow> {
        val q = f.query.trim()
        val filtered = rows.filter { r ->
            (f.assetClass == null || r.assetClass.toString() == f.assetClass) &&
                (q.isEmpty() || r.secid.contains(q, true) || r.name.contains(q, true))
        }
        val cmp: Comparator<AssetRow> = when (f.sort) {
            AssetSort.VALUE -> compareBy<AssetRow> { it.valueMinor }
            AssetSort.PNL -> compareBy<AssetRow> { it.pnlMinor }
            AssetSort.PNL_PCT -> compareBy<AssetRow> { numOf(it.pnlPct) }
            AssetSort.DAY -> compareBy<AssetRow> { numOf(it.dayPct) }
            AssetSort.YIELD -> compareBy<AssetRow> { numOf(it.dividendYieldPct) }
            AssetSort.NAME -> compareBy<AssetRow, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        return filtered.sortedWith(if (f.desc) cmp.reversed() else cmp)
    }
}

private const val MAX_OPS = 200
