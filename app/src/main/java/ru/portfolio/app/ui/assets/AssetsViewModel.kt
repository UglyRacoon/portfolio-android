package ru.portfolio.app.ui.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.domain.model.AssetRow
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.numOf

enum class AssetSort(val label: String) {
    VALUE("Стоимость"), PNL("P&L"), PNL_PCT("P&L %"), DAY("День"), YIELD("Див. доходность"), NAME("А–Я")
}

data class AssetsFilter(
    val assetClass: String? = null,
    val query: String = "",
    val sort: AssetSort = AssetSort.VALUE,
    val desc: Boolean = true,
)

class AssetsViewModel(
    private val portfolioId: Long?,
    private val analytics: AnalyticsRepository,
) : ViewModel() {

    private val _load = MutableStateFlow<Load<List<AssetRow>>>(Load.Loading)
    val load: StateFlow<Load<List<AssetRow>>> = _load.asStateFlow()

    private val _filter = MutableStateFlow(AssetsFilter())
    val filter: StateFlow<AssetsFilter> = _filter.asStateFlow()

    val visible: StateFlow<List<AssetRow>> = combine(_load, _filter) { l, f ->
        if (l is Load.Data) apply(l.value, f) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        refresh()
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
