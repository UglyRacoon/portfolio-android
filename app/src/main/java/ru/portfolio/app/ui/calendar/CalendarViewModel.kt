package ru.portfolio.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.dateOf
import ru.portfolio.app.ui.common.kindLabel
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.monthTitle
import java.time.LocalDate
import java.time.YearMonth

enum class CalPeriod(val label: String, val months: Long?) {
    M6("6М", 6), Y1("1Г", 12), Y2("2Г", 24), ALL("Всё", null)
}

data class CalEvent(val date: LocalDate, val secid: String, val kind: String, val netMinor: Long, val received: Boolean)
data class CalMonth(val ym: YearMonth, val title: String, val totalMinor: Long, val events: List<CalEvent>)

class CalendarViewModel(
    private val portfolioId: Long?,
    private val analytics: AnalyticsRepository,
) : ViewModel() {

    private val _load = MutableStateFlow<Load<List<CalEvent>>>(Load.Loading)
    val load: StateFlow<Load<List<CalEvent>>> = _load.asStateFlow()
    private val _period = MutableStateFlow(CalPeriod.Y1)
    val period: StateFlow<CalPeriod> = _period.asStateFlow()
    private val _portfolioValue = MutableStateFlow(0L)
    val portfolioValue: StateFlow<Long> = _portfolioValue.asStateFlow()

    val months: StateFlow<List<CalMonth>> = combine(_load, _period) { l, p ->
        if (l is Load.Data) group(l.value, p) else emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        refresh()
    }

    fun setPeriod(p: CalPeriod) { _period.value = p }

    fun refresh() {
        viewModelScope.launch {
            if (_load.value !is Load.Data) _load.value = Load.Loading
            _load.value = loadCatching {
                val r = analytics.analyze(portfolioId)
                _portfolioValue.value = r.summary.valueMinor
                val tickers = r.rows.associate { it.instrumentId to it.secid }
                val got = r.received.mapNotNull { e ->
                    LocalDate.ofEpochDay(e.date.toLong()).let {
                        CalEvent(it, tickers[e.instrumentId] ?: "Инструмент", kindLabel(e.kind.name), e.netMinor, true)
                    }
                }
                val plan = r.forecast.mapNotNull { e ->
                    LocalDate.ofEpochDay(e.date.toLong()).let {
                        CalEvent(it, tickers[e.instrumentId] ?: "Инструмент", kindLabel(e.kind.name), e.netMinor, false)
                    }
                }
                got + plan
            }
        }
    }

    private fun group(all: List<CalEvent>, p: CalPeriod): List<CalMonth> {
        val today = LocalDate.now()
        val from = p.months?.let { YearMonth.from(today).minusMonths(it / 2) }
        val to = p.months?.let { from!!.plusMonths(it - 1) }
        val list = all.filter { event ->
            (from == null || YearMonth.from(event.date) >= from) &&
                (to == null || YearMonth.from(event.date) <= to)
        }
        val months = list.groupBy { YearMonth.from(it.date) }.map { (ym, ev) ->
            CalMonth(ym, monthTitle(ym), ev.sumOf { it.netMinor }, ev.sortedBy { it.date })
        }
        return months.sortedBy { it.ym }
    }
}
