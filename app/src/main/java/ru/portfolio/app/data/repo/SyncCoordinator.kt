package ru.portfolio.app.data.repo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.prefs.SettingsStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class SyncMode { MANUAL, STARTUP, BACKGROUND }

data class SyncReport(
    val mode: SyncMode,
    val startedAt: Long,
    val finishedAt: Long,
    val skipped: Boolean,
    val quotesRefreshed: Boolean,
    val errors: List<String>
) {
    val ok: Boolean get() = errors.isEmpty()
}

data class SyncUiState(val running: Boolean = false, val lastReport: SyncReport? = null)

interface BackgroundDeps {
    val syncCoordinator: SyncCoordinator
    val settingsStore: SettingsStore
}

object MarketClock {
    val MSK: ZoneId = ZoneId.of("Europe/Moscow")
    private const val OPEN_MIN = 9 * 60 + 50
    private const val CLOSE_MIN = 18 * 60 + 50

    fun today(now: Long): Int = Instant.ofEpochMilli(now).atZone(MSK).toLocalDate().toEpochDay().toInt()

    private fun isBusiness(d: LocalDate): Boolean = d.dayOfWeek.value < 6

    private fun closeAt(d: LocalDate): Long = d.atTime(18, 50).atZone(MSK).toInstant().toEpochMilli()

    fun isSessionOpen(now: Long): Boolean {
        val z = Instant.ofEpochMilli(now).atZone(MSK)
        if (!isBusiness(z.toLocalDate())) return false
        return (z.hour * 60 + z.minute) in OPEN_MIN until CLOSE_MIN
    }

    fun lastSessionClose(now: Long): Long {
        var day = Instant.ofEpochMilli(now).atZone(MSK).toLocalDate()
        if (isBusiness(day) && closeAt(day) <= now) return closeAt(day)
        do {
            day = day.minusDays(1)
        } while (!isBusiness(day))
        return closeAt(day)
    }
}

class SyncCoordinator(
    private val db: AppDatabase,
    private val market: MarketRepository,
    private val settings: SettingsStore
) {
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(SyncUiState())

    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    val lastSuccessAt: Flow<Long?> = db.syncStateDao().observeAll()
        .map { list -> list.firstOrNull { it.key == KEY_SYNC }?.lastOkAt }

    fun requestRefresh(mode: SyncMode = SyncMode.MANUAL) {
        scope.launch { refresh(mode) }
    }

    suspend fun refresh(mode: SyncMode, now: Long = System.currentTimeMillis()): SyncReport {
        if (!mutex.tryLock()) return SyncReport(mode, now, now, true, false, emptyList())
        _state.value = _state.value.copy(running = true)
        var report: SyncReport? = null
        try {
            report = execute(mode, now)
            return report
        } finally {
            _state.value = SyncUiState(false, report ?: _state.value.lastReport)
            mutex.unlock()
        }
    }

    private fun quotesDue(lastAt: Long?, now: Long): Boolean {
        if (lastAt == null) return true
        return if (MarketClock.isSessionOpen(now)) now - lastAt > QUOTE_FRESH_MS
        else lastAt < MarketClock.lastSessionClose(now)
    }

    private suspend fun execute(mode: SyncMode, now: Long): SyncReport {
        if (db.operationDao().firstTradeDate() == null) {
            return SyncReport(mode, now, System.currentTimeMillis(), true, false, emptyList())
        }
        val force = mode == SyncMode.MANUAL
        val errors = ArrayList<String>()
        var attempted = 0
        var succeeded = 0

        suspend fun step(key: String, label: String, block: suspend () -> StepOutcome) {
            attempted++
            try {
                val o = block()
                if (o.failed == 0) {
                    succeeded++
                    market.markOk(key, now)
                } else {
                    if (o.done > 0) succeeded++
                    market.markError(key, o.error, now)
                    errors += label + ": " + (o.error ?: "ошибка")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = e.message ?: e.javaClass.simpleName
                market.markError(key, m, now)
                errors += "$label: $m"
            }
        }

        val doQuotes = force || quotesDue(db.quoteDao().lastUpdatedAt(), now)
        if (doQuotes) step("quotes", "Котировки") { market.refreshQuotes(now) }
        if (force || market.due("history", HISTORY_TTL_MS, now)) {
            step("history", "История цен") { market.refreshHistory(now) }
        }
        if (force || market.due("fx", FX_TTL_MS, now)) {
            step("fx", "Курсы валют") { market.refreshFx(now) }
        }
        step("bonds", "Облигации") { market.refreshBonds(now, force) }
        step("dividends", "Дивиденды") { market.refreshDividends(now, force) }

        val finished = System.currentTimeMillis()
        if (succeeded > 0) market.markOk(KEY_SYNC, finished)
        else market.markError(KEY_SYNC, errors.firstOrNull(), finished)
        return SyncReport(mode, now, finished, false, doQuotes, errors)
    }

    private companion object {
        const val KEY_SYNC = "sync"
        const val QUOTE_FRESH_MS = 5L * 60_000L
        const val HISTORY_TTL_MS = 2L * 3_600_000L
        const val FX_TTL_MS = 6L * 3_600_000L
    }
}
