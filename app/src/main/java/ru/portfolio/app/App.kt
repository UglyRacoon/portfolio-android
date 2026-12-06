package ru.portfolio.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ru.portfolio.app.work.RefreshScheduler
import ru.portfolio.app.di.AppContainer

class App : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        PDFBoxResourceLoader.init(this)
        container.init()

        RefreshScheduler.apply(this, container.settings.settings.value.refreshIntervalHours)

        // Перепланируем фоновое обновление при изменении интервала в настройках.
        container.scope.launch {
            container.settings.settings
                .map { it.refreshIntervalHours }
                .distinctUntilChanged()
                .drop(1)
                .collect { hours -> RefreshScheduler.apply(this@App, hours) }
        }
    }
}
