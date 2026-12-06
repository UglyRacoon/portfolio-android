package ru.portfolio.app.ui.operations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.net.IssSearchHit
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.data.repo.MarketRepository
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

val operationGroups: List<Pair<String, List<OperationType>>> = listOf(
    "Сделки" to listOf(OperationType.BUY, OperationType.SELL),
    "Выплаты" to listOf(
        OperationType.DIVIDEND, OperationType.COUPON, OperationType.AMORTIZATION,
        OperationType.REDEMPTION, OperationType.INTEREST,
    ),
    "Деньги" to listOf(
        OperationType.DEPOSIT, OperationType.WITHDRAW, OperationType.FEE,
        OperationType.TAX, OperationType.FX_EXCHANGE,
    ),
    "Прочее" to listOf(OperationType.WRITE_OFF, OperationType.TRANSFER_IN, OperationType.TRANSFER_OUT),
)

internal fun OperationType.isTrade() = this == OperationType.BUY || this == OperationType.SELL

internal fun OperationType.isMovement() =
    this == OperationType.WRITE_OFF || this == OperationType.TRANSFER_IN || this == OperationType.TRANSFER_OUT

internal fun OperationType.needsInstrument() = when (this) {
    OperationType.BUY, OperationType.SELL, OperationType.DIVIDEND, OperationType.COUPON,
    OperationType.AMORTIZATION, OperationType.REDEMPTION, OperationType.WRITE_OFF,
    OperationType.TRANSFER_IN, OperationType.TRANSFER_OUT -> true
    else -> false
}

internal fun OperationType.needsQty() = isTrade() || isMovement()
internal fun OperationType.optionalQty() = this == OperationType.AMORTIZATION || this == OperationType.REDEMPTION
internal fun OperationType.needsAmount() = !isTrade() && !isMovement()
internal fun OperationType.hasFee() = isTrade() || this == OperationType.FX_EXCHANGE
internal fun OperationType.hasTax() =
    this == OperationType.SELL || this == OperationType.DIVIDEND ||
        this == OperationType.COUPON || this == OperationType.INTEREST

enum class OpField(val key: String) { QTY("qty"), PRICE("price"), AMOUNT("amount"), ACCRUED("accrued"), FEE("fee"), TAX("tax"), NOTE("note") }

data class AddOperationState(
    val type: OperationType = OperationType.BUY,
    val accounts: List<AccountEntity> = emptyList(),
    val account: AccountEntity? = null,
    val date: LocalDate = LocalDate.now(),
    val query: String = "",
    val hits: List<IssSearchHit> = emptyList(),
    val instrument: IssSearchHit? = null,
    val searching: Boolean = false,
    val qty: String = "",
    val price: String = "",
    val amount: String = "",
    val accrued: String = "",
    val fee: String = "",
    val tax: String = "",
    val note: String = "",
    val errors: Map<String, String> = emptyMap(),
    val saving: Boolean = false,
    val saved: Boolean = false,
    val error: String? = null,
)

private fun dec(text: String): BigDecimal? =
    text.trim().replace(',', '.').replace(" ", "").toBigDecimalOrNull()

private fun minor(d: BigDecimal): Long = d.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()

fun AddOperationState.tradeTotal(): BigDecimal? {
    val q = dec(qty) ?: return null
    val p = dec(price) ?: return null
    return q.multiply(p)
}

class AddOperationViewModel(
    private val repo: PortfolioRepository,
    private val market: MarketRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    private val _s = MutableStateFlow(AddOperationState())
    val state: StateFlow<AddOperationState> = _s.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                repo.observeAccounts(),
                settings.settings.map { it.activePortfolioId }.distinctUntilChanged(),
            ) { accounts, active ->
                if (active == null) accounts else accounts.filter { a -> a.portfolioId == active }
            }.collect { list ->
                _s.update { st ->
                    val keep = st.account?.takeIf { a -> list.any { x -> x.id == a.id } }
                    st.copy(accounts = list, account = keep ?: list.firstOrNull())
                }
            }
        }
    }

    fun setType(t: OperationType) = _s.update { it.copy(type = t, errors = emptyMap(), error = null) }
    fun setAccount(a: AccountEntity) = _s.update { it.copy(account = a, errors = it.errors - "account") }
    fun setDate(d: LocalDate) = _s.update { it.copy(date = d) }

    fun setField(f: OpField, v: String) {
        val clean = if (f == OpField.NOTE) v else v.filter { it.isDigit() || it == '.' || it == ',' }
        _s.update { st ->
            val e = st.errors - f.key
            when (f) {
                OpField.QTY -> st.copy(qty = clean, errors = e)
                OpField.PRICE -> st.copy(price = clean, errors = e)
                OpField.AMOUNT -> st.copy(amount = clean, errors = e)
                OpField.ACCRUED -> st.copy(accrued = clean, errors = e)
                OpField.FEE -> st.copy(fee = clean, errors = e)
                OpField.TAX -> st.copy(tax = clean, errors = e)
                OpField.NOTE -> st.copy(note = clean)
            }
        }
    }

    fun onQuery(q: String) {
        _s.update { it.copy(query = q, instrument = null, errors = it.errors - "instrument") }
        searchJob?.cancel()
        val text = q.trim()
        if (text.length < 2) {
            _s.update { it.copy(hits = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _s.update { it.copy(searching = true) }
            val hits = try {
                market.search(text)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            _s.update { it.copy(hits = hits.take(8), searching = false) }
        }
    }

    fun pick(hit: IssSearchHit) {
        searchJob?.cancel()
        _s.update {
            it.copy(
                instrument = hit, query = hit.shortName ?: hit.secid, hits = emptyList(),
                searching = false, errors = it.errors - "instrument",
            )
        }
    }

    fun save() {
        val s = _s.value
        if (s.saving) return
        val t = s.type
        val errs = mutableMapOf<String, String>()
        val acc = s.account
        if (acc == null) errs["account"] = "Выберите счёт"
        if (t.needsInstrument() && s.instrument == null) errs["instrument"] = "Выберите инструмент из списка"

        val qtyV = dec(s.qty)
        val priceV = dec(s.price)
        val amountV = dec(s.amount)
        if (t.needsQty()) {
            if (qtyV == null || qtyV <= BigDecimal.ZERO) errs["qty"] = "Укажите количество больше нуля"
        } else if (t.optionalQty() && s.qty.isNotBlank() && (qtyV == null || qtyV <= BigDecimal.ZERO)) {
            errs["qty"] = "Некорректное количество"
        }
        if (t.isTrade() && (priceV == null || priceV <= BigDecimal.ZERO)) errs["price"] = "Укажите цену больше нуля"
        if (t.needsAmount() && (amountV == null || amountV <= BigDecimal.ZERO)) errs["amount"] = "Укажите сумму больше нуля"

        fun optional(text: String, key: String, visible: Boolean): Long {
            if (!visible || text.isBlank()) return 0L
            val d = dec(text)
            if (d == null || d < BigDecimal.ZERO) {
                errs[key] = "Некорректное значение"
                return 0L
            }
            return minor(d)
        }

        val accrued = optional(s.accrued, "accrued", t.isTrade())
        val fee = optional(s.fee, "fee", t.hasFee())
        val tax = optional(s.tax, "tax", t.hasTax())

        if (errs.isNotEmpty() || acc == null) {
            _s.update { it.copy(errors = errs, error = null) }
            return
        }

        _s.update { it.copy(saving = true, errors = emptyMap(), error = null) }
        viewModelScope.launch {
            try {
                val inst = if (t.needsInstrument()) {
                    market.ensureInstrument(s.instrument!!.secid)
                        ?: throw IllegalStateException("Не удалось загрузить данные инструмента")
                } else null
                val total = when {
                    t.isTrade() -> minor(qtyV!!.multiply(priceV!!))
                    t.needsAmount() -> minor(amountV!!)
                    else -> 0L
                }
                val op = Operation(
                    id = 0,
                    accountId = acc.id,
                    instrumentId = inst?.id,
                    type = t,
                    tradeDate = s.date.toEpochDay().toInt(),
                    settleDate = null,
                    qty = if (t.needsQty() || t.optionalQty()) qtyV else null,
                    price = if (t.isTrade()) priceV else null,
                    amountMinor = total,
                    accruedMinor = accrued,
                    feeMinor = fee,
                    taxMinor = tax,
                    currency = "RUB",
                    note = s.note.trim().ifBlank { null },
                    ts = System.currentTimeMillis(),
                    ratioNum = null,
                    ratioDen = null,
                    transferGroup = null,
                    externalId = null,
                    source = ru.portfolio.app.domain.model.OperationSource.MANUAL,
                )
                repo.insertOperation(op)
                _s.update { it.copy(saving = false, saved = true) }
            } catch (e: Exception) {
                _s.update { it.copy(saving = false, error = e.message ?: "Не удалось сохранить операцию") }
            }
        }
    }
}
