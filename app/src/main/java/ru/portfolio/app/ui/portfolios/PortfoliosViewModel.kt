package ru.portfolio.app.ui.portfolios

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.portfolio.app.data.db.AccountEntity
import ru.portfolio.app.data.db.PortfolioEntity
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.domain.model.AccountKind
import ru.portfolio.app.domain.model.Broker

data class PortfoliosUiState(
    val portfolios: List<PortfolioEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val activeId: Long? = null,
)

class PortfoliosViewModel(
    private val repo: PortfolioRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    val state: StateFlow<PortfoliosUiState> = combine(
        repo.observePortfolios(),
        repo.observeAccounts(),
        settings.settings.map { it.activePortfolioId },
    ) { p, a, active -> PortfoliosUiState(p, a, active) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PortfoliosUiState())

    init {
        // Активный портфель всегда должен существовать, если есть хотя бы один портфель.
        viewModelScope.launch {
            state.collect { st ->
                val active = st.activeId
                if (st.portfolios.isEmpty()) {
                    if (active != null) settings.setActivePortfolio(null)
                } else if (active == null || st.portfolios.none { it.id == active }) {
                    val next = st.portfolios.firstOrNull { !it.archived } ?: st.portfolios.first()
                    settings.setActivePortfolio(next.id)
                }
            }
        }
    }

    fun create(name: String) {
        viewModelScope.launch { repo.createPortfolio(name.trim()) }
    }

    fun rename(p: PortfolioEntity, name: String) {
        viewModelScope.launch { repo.renamePortfolio(p.id, name.trim()) }
    }

    fun toggleArchive(p: PortfolioEntity) {
        viewModelScope.launch { repo.setArchived(p.id, !p.archived) }
    }

    fun delete(p: PortfolioEntity) {
        viewModelScope.launch { repo.deletePortfolio(p.id) }
    }

    fun makeActive(p: PortfolioEntity) {
        viewModelScope.launch { settings.setActivePortfolio(p.id) }
    }

    fun addAccount(p: PortfolioEntity, name: String, broker: Broker, kind: AccountKind) {
        viewModelScope.launch { repo.addAccount(p.id, name.trim(), broker, kind) }
    }

    fun deleteAccount(a: AccountEntity) {
        viewModelScope.launch { repo.deleteAccount(a.id) }
    }
}
