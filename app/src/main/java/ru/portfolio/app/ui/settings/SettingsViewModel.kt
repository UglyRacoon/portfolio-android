package ru.portfolio.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.domain.model.ThemeMode
import ru.portfolio.app.data.repo.PortfolioRepository

class SettingsViewModel(
    private val store: SettingsStore,
    private val portfolios: PortfolioRepository,
) : ViewModel() {

    val settings = store.settings

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { store.update { it.copy(theme = mode) } }
    }

    /** Ставка в долях единицы: 0.13 = 13%. */
    fun setTaxRate(rate: Double) {
        viewModelScope.launch { store.update { it.copy(taxRate = rate) } }
    }

    fun setProgressive(v: Boolean) {
        viewModelScope.launch { store.update { it.copy(progressiveTax = v) } }
    }

    fun setSmartLab(v: Boolean) {
        viewModelScope.launch { store.update { it.copy(smartLabEnabled = v) } }
    }

    fun setInterval(hours: Int) {
        viewModelScope.launch { store.update { it.copy(refreshIntervalHours = hours) } }
    }

    fun setIncludeInterest(v: Boolean) {
        viewModelScope.launch { store.update { it.copy(includeInterest = v) } }
    }

    fun setDividendGrowth(pct: Double) {
        viewModelScope.launch { store.update { it.copy(dividendGrowthPct = pct) } }
    }

    /** Удаляет все портфели (со счетами и операциями) и возвращает настройки по умолчанию. */
    fun resetAll(onDone: () -> Unit) {
        viewModelScope.launch {
            portfolios.observePortfolios().first().forEach { portfolios.deletePortfolio(it.id) }
            store.setActivePortfolio(null)
            store.resetAll()
            onDone()
        }
    }
}
