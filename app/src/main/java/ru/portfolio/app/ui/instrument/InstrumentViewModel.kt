package ru.portfolio.app.ui.instrument

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.model.AssetRow
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.ui.charts.BarItem
import ru.portfolio.app.ui.charts.ChartSeries
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.anyText
import ru.portfolio.app.ui.common.dateInt
import ru.portfolio.app.ui.common.dateOf
import ru.portfolio.app.ui.common.kindLabel
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.moneyOf
import ru.portfolio.app.ui.common.numOf
import ru.portfolio.app.ui.common.numOrNull
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatPercent
import java.time.LocalDate

data class PayLine(val date: LocalDate, val amount: String, val sub: String?)
data class OpLine(val date: LocalDate?, val title: String, val detail: String, val amount: String)

data class InstrumentUi(
    val secid: String,
    val name: String,
    val isBond: Boolean,
    val price: String?,
    val info: List<Pair<String, String>>,
    val bond: List<Pair<String, String>>,
    val dividends: List<PayLine>,
    val coupons: List<PayLine>,
    val couponBars: List<BarItem>,
)

data class InstrumentState(
    val load: Load<InstrumentUi> = Load.Loading,
    val position: AssetRow? = null,
    val ops: List<OpLine> = emptyList(),
    val period: Int = 12,
    val series: List<ChartSeries> = emptyList(),
)

class InstrumentViewModel(
    private val instrumentId: Long,
    private val portfolioId: Long,
    private val db: AppDatabase,
    private val portfolios: PortfolioRepository,
    private val analytics: AnalyticsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(InstrumentState())
    val state: StateFlow<InstrumentState> = _state.asStateFlow()
    private var history: List<Pair<Int, Double>> = emptyList()

    init {
        reload()
        viewModelScope.launch {
            portfolios.observeInstrumentOperations(instrumentId).collect { ops ->
                _state.update { it.copy(ops = ops.sortedByDescending { o -> dateOf(o.tradeDate) ?: LocalDate.MIN }.map(::opLine)) }
            }
        }
    }

    fun reload() {
        viewModelScope.launch { loadStatic() }
        viewModelScope.launch {
            val row = runCatching { analytics.analyze(portfolioId).rows.firstOrNull { it.instrumentId == instrumentId } }
                .getOrNull()
            _state.update { it.copy(position = row) }
        }
    }

    fun setPeriod(months: Int) = _state.update { it.copy(period = months, series = series(months)) }

    private fun series(months: Int): List<ChartSeries> {
        val cut = if (months <= 0) 0 else dateInt(LocalDate.now().minusMonths(months.toLong()))
        val v = history.filter { it.first >= cut }.map { it.second }
        return if (v.size < 2) emptyList() else listOf(
            ChartSeries(
                label = "Цена",
                points = history.filter { it.first >= cut }.map {
                    ru.portfolio.app.ui.charts.ChartPoint(x = it.first.toFloat(), y = it.second)
                },
                color = androidx.compose.ui.graphics.Color(0xFF2D52C4),
            )
        )
    }

    private suspend fun loadStatic() {
        val r = loadCatching {
            withContext(Dispatchers.IO) {
                val inst = db.instrumentDao().getById(instrumentId) ?: error("Инструмент не найден")
                val quote = db.quoteDao().getById(instrumentId)
                val hist = db.priceHistoryDao().getSeries(instrumentId).map { it.date to it.close }.sortedBy { it.first }
                val divs = db.dividendDao().getByInstrument(instrumentId)
                val pays = db.bondPaymentDao().getByInstrument(instrumentId)
                val today = LocalDate.now()
                val isBond = inst.assetClass.toString().contains("BOND", ignoreCase = true)

                val info = buildList {
                    add("ISIN" to anyText(inst.isin))
                    add("Борд" to anyText(inst.board))
                    add("Валюта" to anyText(inst.currency))
                    add("Лот" to anyText(inst.lotSize))
                    if (isBond) {
                        add("Номинал" to anyText(inst.faceValue))
                        add("Купон" to (inst.couponPeriod?.let { "$it дн." } ?: "—"))
                        add("Погашение" to (dateOf(inst.matDate)?.let { formatDate(it) } ?: "—"))
                    }
                }
                val bond = if (isBond) listOf(
                    "НКД" to anyText(quote?.accruedPerUnit),
                    "Доходность к погашению (YTM)" to (numOrNull(quote?.yieldPct)?.let { formatPercent(it) } ?: "—"),
                ) else emptyList()

                val dl = divs.mapNotNull { d -> dateOf(d.payDate ?: d.recordDate)?.let { it to numOf(d.perShare) } }
                    .sortedByDescending { it.first }
                    .map { (dt, a) -> PayLine(dt, moneyOf(a), if (dt.isAfter(today)) "Ожидается" else null) }

                val up = pays.mapNotNull { p -> dateOf(p.payDate)?.let { Triple(it, numOf(p.perBond), p.kind) } }
                    .filter { !it.first.isBefore(today) }
                    .sortedBy { it.first }
                    .take(20)
                val cl = up.map { (dt, a, t) -> PayLine(dt, moneyOf(a), kindLabel(t)) }
                val bars = up.take(12).map { (dt, a, _) ->
                    BarItem("%02d.%02d".format(dt.monthValue, dt.year % 100), a)
                }

                val ui = InstrumentUi(
                    secid = inst.secid, name = inst.name, isBond = isBond,
                    price = quote?.last?.let { moneyOf(it) },
                    info = info, bond = bond, dividends = dl, coupons = cl, couponBars = bars,
                )
                ui to hist
            }
        }
        when (r) {
            is Load.Data -> {
                history = r.value.second
                _state.update { it.copy(load = Load.Data(r.value.first), series = series(it.period)) }
            }
            is Load.Error -> _state.update { it.copy(load = r) }
            is Load.Loading -> Unit
        }
    }

    private fun opLine(o: Operation) = OpLine(
        date = dateOf(o.tradeDate),
        title = opTitle(o.type.toString()),
        detail = "${anyText(o.qty)} × ${anyText(o.price)}",
        amount = moneyOf(o.amountMinor),
    )

    private fun opTitle(t: String): String = when (t.uppercase()) {
        "BUY" -> "Покупка"
        "SELL" -> "Продажа"
        "DIVIDEND" -> "Дивиденд"
        "COUPON" -> "Купон"
        "REDEMPTION" -> "Погашение"
        "FEE" -> "Комиссия"
        "TAX" -> "Налог"
        else -> t
    }
}
