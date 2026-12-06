package ru.portfolio.app.work

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import ru.portfolio.app.data.repo.BackgroundDeps

object RefreshScheduler {
    private const val JOB_ID = 4101

    fun apply(context: Context, intervalHours: Int) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (intervalHours <= 0) {
            scheduler.cancel(JOB_ID)
            return
        }
        val interval = intervalHours * 3_600_000L
        if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == interval) return
        val info = JobInfo.Builder(JOB_ID, ComponentName(context, RefreshJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setRequiresBatteryNotLow(true)
            .setPeriodic(interval, interval / 4)
            .setPersisted(true)
            .build()
        try {
            scheduler.schedule(info)
        } catch (e: SecurityException) {
            scheduler.cancel(JOB_ID)
        } catch (e: IllegalArgumentException) {
            scheduler.cancel(JOB_ID)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val deps = context.applicationContext as? BackgroundDeps ?: return
        RefreshScheduler.apply(context, deps.settingsStore.current.refreshIntervalHours)
    }
}
