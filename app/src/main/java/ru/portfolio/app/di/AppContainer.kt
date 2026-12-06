package ru.portfolio.app.di

import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.portfolio.app.data.importer.ImportService
import ru.portfolio.app.data.db.AppDatabase
import ru.portfolio.app.data.net.CbrClient
import ru.portfolio.app.data.net.Http
import ru.portfolio.app.data.net.IssClient
import ru.portfolio.app.data.net.SmartLabClient
import ru.portfolio.app.data.repo.AnalyticsRepository
import ru.portfolio.app.data.repo.MarketRepository
import ru.portfolio.app.data.repo.PortfolioRepository
import ru.portfolio.app.data.prefs.SettingsStore
import ru.portfolio.app.data.repo.SyncCoordinator

/**
 * Ручной DI-контейнер. Живёт столько же, сколько процесс приложения.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val db: AppDatabase = Room
        .databaseBuilder(appContext, AppDatabase::class.java, "portfolio.db")
        .build()

    private val http = Http()
    private val iss = IssClient(http)
    private val cbr = CbrClient(http)
    private val smartLab = SmartLabClient(http)

    val settings: SettingsStore = SettingsStore(appContext)

    val portfolios: PortfolioRepository = PortfolioRepository(db)

    val market: MarketRepository = MarketRepository(db, iss, cbr, smartLab, settings)

    val analytics: AnalyticsRepository = AnalyticsRepository(db, settings)

    val sync: SyncCoordinator = SyncCoordinator(db, market, settings)

    val importer: ImportService = ImportService(
        db,
        portfolios,
        remoteResolver = { secid -> market.ensureInstrument(secid)?.id },
    )

    fun init() {
        scope.launch { portfolios.ensureDefaults() }
    }
}
