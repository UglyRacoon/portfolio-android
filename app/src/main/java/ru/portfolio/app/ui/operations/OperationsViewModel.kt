package ru.portfolio.app.ui.operations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.model.Operation
import ru.portfolio.app.domain.model.OperationType

data class OperationsUiState(
    val operations: List<Operation> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val filter: OperationType? = null,
    val hasPortfolio: Boolean = true,
    val totalCount: Int = 0,
)

class OperationsViewModel(
    private val repo: PortfolioRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    private val filter = MutableStateFlow<OperationType?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ops: Flow<List<Operation>> = settings.settings
        .map { it.activePortfolioId }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList<Operation>()) else repo.observeOperations(id)
        }

    val state: StateFlow<OperationsUiState> =
        combine(ops, filter, repo.observeAccounts(), settings.settings) { list, f, accounts, st ->
            val sorted = list.sortedByDescending { it.tradeDate }
            OperationsUiState(
                operations = if (f == null) sorted else sorted.filter { it.type == f },
                accounts = accounts,
                filter = f,
                hasPortfolio = st.activePortfolioId != null,
                totalCount = list.size,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OperationsUiState())

    fun setFilter(type: OperationType?) {
        filter.value = type
    }

    fun delete(op: Operation) {
        viewModelScope.launch { repo.deleteOperation(op.id) }
    }
}
