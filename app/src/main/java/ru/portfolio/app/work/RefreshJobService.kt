package ru.portfolio.app.work

import android.app.job.JobParameters
import android.app.job.JobService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.portfolio.app.data.repo.BackgroundDeps
import ru.portfolio.app.data.repo.SyncMode
import java.util.concurrent.ConcurrentHashMap

class RefreshJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val deps = applicationContext as? BackgroundDeps ?: return false
        val job = scope.launch {
            try {
                deps.syncCoordinator.refresh(SyncMode.BACKGROUND)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                if (running.remove(params.jobId) != null) jobFinished(params, false)
            }
        }
        running[params.jobId] = job
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
