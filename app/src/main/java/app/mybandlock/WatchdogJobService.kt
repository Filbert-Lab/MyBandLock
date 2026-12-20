package app.mybandlock

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.Executors

/**
 * Zero-dependency periodic watchdog using JobScheduler (every 15 min) to recover
 * LockService if aggressive OEM battery management kills it.
 */
class WatchdogJobService : JobService() {
    private val worker = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        worker.execute {
            try {
                val config = runCatching { ProfileStore(this).load() }.getOrDefault(StoredConfig())
                val needsWatcher = config.lockEnabled && config.profiles.any { it.remembered }
                if (!needsWatcher) {
                    cancel(this)
                    return@execute
                }
                if (!LockEngine.runtime.value.serviceRunning) {
                    val started = LockService.start(this)
                    if (!started) {
                        // Run one safe evaluation in-place so safe fallback still works if FGS was refused.
                        LockEngine.tick(this)
                    }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 4201
        private const val PERIOD_MS = 15 * 60 * 1000L

        fun schedule(ctx: Context) {
            val scheduler = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, WatchdogJobService::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            runCatching { scheduler.schedule(info) }
        }

        fun cancel(ctx: Context) {
            runCatching { ctx.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID) }
        }
    }
}
