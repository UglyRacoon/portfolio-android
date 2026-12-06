package ru.portfolio.app.data.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.portfolio.app.domain.calc.TaxSettings
import ru.portfolio.app.domain.model.FxSource
import ru.portfolio.app.domain.model.ThemeMode
import java.math.BigDecimal

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val taxRate: Double = 0.13,
    val progressiveTax: Boolean = false,
    val fxSource: FxSource = FxSource.CBR,
    val smartLabEnabled: Boolean = true,
    val refreshIntervalHours: Int = 3,
    val includeInterest: Boolean = true,
    val dividendGrowthPct: Double = 0.0,
    val activePortfolioId: Long = SettingsStore.ALL_PORTFOLIOS
) {
    val tax: TaxSettings
        get() = TaxSettings(
            dividendRate = BigDecimal.valueOf(taxRate),
            couponRate = BigDecimal.valueOf(taxRate),
            progressive = progressiveTax
        )

    val portfolioFilter: Long?
        get() = if (activePortfolioId < 0) null else activePortfolioId
}

private inline fun <reified T : Enum<T>> SharedPreferences.readEnum(key: String, default: T): T {
    val name = getString(key, null) ?: return default
    return enumValues<T>().firstOrNull { it.name == name } ?: default
}

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("portfolio_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _spot = MutableStateFlow(loadSpot())
    val spot: StateFlow<Map<String, BigDecimal>> = _spot.asStateFlow()

    val current: AppSettings get() = _settings.value

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(_settings.value).let {
            it.copy(
                taxRate = it.taxRate.coerceIn(0.0, 0.5),
                refreshIntervalHours = it.refreshIntervalHours.coerceIn(0, 48)
            )
        }
        prefs.edit()
            .putString(K_THEME, s.theme.name)
            .putString(K_TAX, s.taxRate.toString())
            .putBoolean(K_PROG, s.progressiveTax)
            .putString(K_FX, s.fxSource.name)
            .putBoolean(K_SMART, s.smartLabEnabled)
            .putInt(K_HOURS, s.refreshIntervalHours)
            .putBoolean(K_INTEREST, s.includeInterest)
            .putString(K_DIVG, s.dividendGrowthPct.toString())
            .putLong(K_ACTIVE, s.activePortfolioId)
            .apply()
        _settings.value = s
    }

    fun setActivePortfolio(id: Long?) = update { it.copy(activePortfolioId = id ?: ALL_PORTFOLIOS) }

    @Synchronized
    fun saveSpot(rates: Map<String, BigDecimal>) {
        val merged = _spot.value + rates
        prefs.edit()
            .putString(K_SPOT, merged.entries.joinToString(";") { it.key + "=" + it.value.toPlainString() })
            .apply()
        _spot.value = merged
    }

    @Synchronized
    fun resetAll() {
        prefs.edit().clear().apply()
        _settings.value = AppSettings()
        _spot.value = emptyMap()
    }

    private fun load(): AppSettings = AppSettings(
        theme = prefs.readEnum(K_THEME, ThemeMode.SYSTEM),
        taxRate = prefs.getString(K_TAX, null)?.toDoubleOrNull() ?: 0.13,
        progressiveTax = prefs.getBoolean(K_PROG, false),
        fxSource = prefs.readEnum(K_FX, FxSource.CBR),
        smartLabEnabled = prefs.getBoolean(K_SMART, true),
        refreshIntervalHours = prefs.getInt(K_HOURS, 3),
        includeInterest = prefs.getBoolean(K_INTEREST, true),
        dividendGrowthPct = prefs.getString(K_DIVG, null)?.toDoubleOrNull() ?: 0.0,
        activePortfolioId = prefs.getLong(K_ACTIVE, ALL_PORTFOLIOS)
    )

    private fun loadSpot(): Map<String, BigDecimal> {
        val raw = prefs.getString(K_SPOT, null) ?: return emptyMap()
        val out = LinkedHashMap<String, BigDecimal>()
        for (part in raw.split(';')) {
            val kv = part.split('=')
            if (kv.size != 2) continue
            val v = try {
                BigDecimal(kv[1])
            } catch (e: NumberFormatException) {
                continue
            }
            if (v.signum() > 0) out[kv[0]] = v
        }
        return out
    }

    companion object {
        const val ALL_PORTFOLIOS = -1L
        private const val K_THEME = "theme"
        private const val K_TAX = "tax_rate"
        private const val K_PROG = "tax_progressive"
        private const val K_FX = "fx_source"
        private const val K_SMART = "smartlab"
        private const val K_HOURS = "refresh_hours"
        private const val K_INTEREST = "include_interest"
        private const val K_DIVG = "dividend_growth"
        private const val K_ACTIVE = "active_portfolio"
        private const val K_SPOT = "fx_spot"
    }
}
