package ru.portfolio.app.ui.importer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.importer.ImportPreview
import ru.portfolio.app.data.importer.ImportResult
import ru.portfolio.app.data.importer.ImportService
import ru.portfolio.app.data.importer.PreviewRow
import ru.portfolio.app.data.importer.TinkoffPdfParser
import ru.portfolio.app.data.repo.PortfolioRepository
import java.security.MessageDigest

internal fun PreviewRow.kind(): String = status.toString().uppercase()
internal fun PreviewRow.isOk() = kind() == "OK"
internal fun PreviewRow.isDuplicate() = kind().startsWith("DUP")
internal fun PreviewRow.isError() = !isOk() && !isDuplicate()

data class ImportUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val account: AccountEntity? = null,
    val fileName: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val preview: ImportPreview? = null,
    val selected: Set<Int> = emptySet(),
    val result: ImportResult? = null,
    val committed: Int = 0,
    val rolledBack: Boolean = false,
)

class ImportViewModel(
    private val service: ImportService,
    private val portfolios: PortfolioRepository,
) : ViewModel() {

    private val _s = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _s.asStateFlow()
    private var bytes: ByteArray? = null

    init {
        viewModelScope.launch {
            portfolios.observeAccounts().collect { list ->
                _s.update { st ->
                    val keep = st.account?.takeIf { a -> list.any { x -> x.id == a.id } }
                    st.copy(accounts = list, account = keep ?: list.firstOrNull())
                }
            }
        }
    }

    fun setAccount(a: AccountEntity) = _s.update { it.copy(account = a, error = null) }

    fun onFilePicked(name: String, data: ByteArray) {
        bytes = data
        _s.update { it.copy(fileName = name, error = null) }
    }

    fun onFileError(message: String) = _s.update { it.copy(error = message) }

    fun parse() {
        val st = _s.value
        val acc = st.account
        val data = bytes
        val name = st.fileName
        if (acc == null) { onFileError("Выберите счёт для импорта"); return }
        if (data == null || name == null) { onFileError("Сначала выберите файл"); return }
        _s.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val p = withContext(Dispatchers.Default) {
                    val doc = service.parseAny(name, data)
                    service.preview(doc, name, sha256(data), acc.id, online = true)
                }
                val sel = p.rows.withIndex().filter { it.value.isOk() }.map { it.index }.toSet()
                _s.update { it.copy(busy = false, preview = p, selected = sel) }
            } catch (e: Exception) {
                _s.update { it.copy(busy = false, error = "Не удалось разобрать файл: ${e.message ?: "неизвестная ошибка"}") }
            }
        }
    }

    fun toggle(index: Int) = _s.update {
        it.copy(selected = if (index in it.selected) it.selected - index else it.selected + index)
    }

    fun selectAll() = _s.update { st ->
        val p = st.preview
        st.copy(selected = p?.rows?.withIndex()?.filter { it.value.isOk() }?.map { it.index }?.toSet() ?: emptySet())
    }

    fun selectNone() = _s.update { it.copy(selected = emptySet()) }

    fun commit() {
        val st = _s.value
        val p = st.preview ?: return
        if (st.selected.isEmpty()) { onFileError("Отметьте хотя бы одну строку"); return }
        _s.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val filtered = p.copy(rows = p.rows.filterIndexed { i, _ -> i in st.selected })
                val r = withContext(Dispatchers.Default) { service.commit(filtered) }
                _s.update { it.copy(busy = false, result = r, committed = st.selected.size) }
            } catch (e: Exception) {
                _s.update { it.copy(busy = false, error = "Не удалось импортировать: ${e.message ?: "неизвестная ошибка"}") }
            }
        }
    }

    fun rollback() {
        val r = _s.value.result ?: return
        _s.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                portfolios.rollbackImport(r.batchId)
                _s.update { it.copy(busy = false, rolledBack = true) }
            } catch (e: Exception) {
                _s.update { it.copy(busy = false, error = "Не удалось откатить импорт: ${e.message ?: "неизвестная ошибка"}") }
            }
        }
    }

    fun reset() {
        bytes = null
        _s.update {
            it.copy(
                fileName = null, busy = false, error = null, preview = null,
                selected = emptySet(), result = null, committed = 0, rolledBack = false,
            )
        }
    }

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
}
