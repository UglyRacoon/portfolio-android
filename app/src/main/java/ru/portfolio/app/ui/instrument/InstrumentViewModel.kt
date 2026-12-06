package ru.portfolio.app.ui.instrument

import androidx.compose.ui.graphics.Color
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
import ru.portfolio.app.domain.model.OperationType
import ru.portfolio.app.domain.model.PayoutKind
import ru.portfolio.app.domain.model.PayoutStatus
import ru.portfolio.app.ui.charts.BarItem
import ru.portfolio.app.ui.charts.ChartPoint
import ru.portfolio.app.ui.charts.ChartSeries
import ru.portfolio.app.ui.common.Load
import ru.portfolio.app.ui.common.anyText
import ru.portfolio.app.ui.common.epochDate
import ru.portfolio.app.ui.common.kindLabel
import ru.portfolio.app.ui.common.loadCatching
import ru.portfolio.app.ui.common.moneyOf
import ru.portfolio.app.ui.common.numOf
import ru.portfolio.app.ui.common.numOrNull
import ru.portfolio.app.ui.common.periodStartEpochDay
import ru.portfolio.app.ui.components.formatDate
import ru.portfolio.app.ui.components.formatPercent
import java.time.LocalDate

data class PayLine(val date: LocalDate, val amount: String, val sub: String?)
data class OpLine(val date: LocalDate?, val title: String, val detail: String, val amount: String)

data class InstrumentUi(
    val secid: String,
    val name: String,
    val assetClass: String,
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
    /** Оценочные будущие дивиденды из аналитики (статус ESTIMATED); объявленные уже есть в dividends. */
    val estimatedDividends: List<PayLine> = emptyList(),
    /** Прошедшие дивиденды из журнала операций; dividend_event может быть пустым. */
    val pastDividends: List<PayLine> = emptyList(),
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
                val past = ops.filter { it.type == OperationType.DIVIDEND }.mapNotNull { o ->
                    epochDate(o.tradeDate)?.let { PayLine(it, moneyOf(o.amountMinor), "Получено") }
                }.sortedByDescending { it.date }
                _state.update {
                    it.copy(
                        ops = ops.sortedByDescending { o -> epochDate(o.tradeDate) ?: LocalDate.MIN }.map(::opLine),
                        pastDividends = past,
                    )
                }
            }
        }
    }

    fun reload() {
        viewModelScope.launch { loadStatic() }
        viewModelScope.launch {
            val result = runCatching { analytics.analyze(portfolioId) }.getOrNull()
            val row = result?.rows?.firstOrNull { it.instrumentId == instrumentId }
            val estimated = result?.forecast.orEmpty()
                .filter {
                    it.instrumentId == instrumentId && it.kind == PayoutKind.DIVIDEND &&
                        it.status == PayoutStatus.ESTIMATED
                }
                .map { PayLine(LocalDate.ofEpochDay(it.date.toLong()), moneyOf(it.netMinor), "Прогноз") }
            _state.update { it.copy(position = row, estimatedDividends = estimated) }
        }
    }

    fun setPeriod(months: Int) = _state.update { it.copy(period = months, series = series(months)) }

    /** Серия цен за выбранный период. Даты истории — epoch day, отсечка считается в том же формате. */
    private fun series(months: Int): List<ChartSeries> {
        val cut = periodStartEpochDay(months, LocalDate.now())
        val points = history.filter { it.first >= cut }.map { ChartPoint(x = it.first.toFloat(), y = it.second) }
        return if (points.size < 2) emptyList() else listOf(
            ChartSeries(label = "Цена", points = points, color = Color(0xFF2D52C4)),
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
                        add("Погашение" to (epochDate(inst.matDate)?.let { formatDate(it) } ?: "—"))
                    }
                }
                val bond = if (isBond) listOf(
                    "НКД" to anyText(quote?.accruedPerUnit),
                    "Доходность к погашению (YTM)" to (numOrNull(quote?.yieldPct)?.let { formatPercent(it) } ?: "—"),
                ) else emptyList()

                // Дивиденды: прошедшие и объявленные будущие, новые сверху
                val dl = divs.mapNotNull { d -> epochDate(d.payDate ?: d.recordDate)?.let { it to numOf(d.perShare) } }
                    .sortedByDescending { it.first }
                    .map { (dt, a) -> PayLine(dt, moneyOf(a), if (dt.isAfter(today)) "Ожидается" else null) }

                // Купоны и погашения: все события, прошедшие и будущие
                val payments = pays.mapNotNull { p ->
                    epochDate(p.payDate)?.let { Payment(it, numOf(p.perBond), p.kind, p.isEstimated) }
                }.sortedBy { it.date }
                val cl = payments.sortedByDescending { it.date }.map { p ->
                    val sub = listOfNotNull(kindLabel(p.kind), if (p.date.isAfter(today)) "Ожидается" else null)
                        .joinToString(" · ")
                    PayLine(p.date, moneyOf(p.perBond), sub)
                }
                // График: последние 6 выплат и ближайшие 12; оценочные помечаются как прогноз
                val past = payments.filter { !it.date.isAfter(today) }.takeLast(6)
                val future = payments.filter { it.date.isAfter(today) }.take(12)
                val bars = (past + future).map { p ->
                    BarItem("%02d.%02d".format(p.date.monthValue, p.date.year % 100), p.perBond, forecast = p.estimated)
                }

                val ui = InstrumentUi(
                    secid = inst.secid, name = inst.name, assetClass = inst.assetClass.toString(), isBond = isBond,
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

    private class Payment(val date: LocalDate, val perBond: Double, val kind: String, val estimated: Boolean)

    private fun opLine(o: Operation) = OpLine(
        date = epochDate(o.tradeDate),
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
