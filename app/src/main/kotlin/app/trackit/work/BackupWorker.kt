package app.trackit.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.trackit.backup.BackupManager
import app.trackit.container
import app.trackit.core.backup.BackupPlan
import app.trackit.data.Settings
import app.trackit.sms.Notifier
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * BK-1, BK-6: the nightly backup. Each run schedules the next one at the chosen time, so the time never drifts.
 * A failed run is retried a few times that night; after 3 failed nights in a row a notification says so.
 */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val m = BackupManager(applicationContext, c)
        if (!m.isSetUp || c.repo.setting(Settings.BACKUP_ON) != "1") return Result.success()
        val r = m.runNow()
        if (r.isSuccess) { schedule(applicationContext, next = true); return Result.success() }
        if (runAttemptCount < 3) return Result.retry()
        if (m.failedNight() >= 3) Notifier.backupFailed(applicationContext, BackupManager.words(r.exceptionOrNull()!!))
        schedule(applicationContext, next = true)
        return Result.success()
    }

    companion object {
        private const val NAME = "nightly-backup"

        /** At app start: plans the nightly run only if none is waiting, so restarts do not push it back. */
        suspend fun ensureScheduled(ctx: Context) {
            val pending = runCatching { WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(NAME).get() }.getOrDefault(emptyList())
            if (pending.none { !it.state.isFinished }) schedule(ctx)
        }

        /** (Re)plans the next nightly run from the settings. [next] means this run is over, so plan tomorrow's. */
        suspend fun schedule(ctx: Context, next: Boolean = false) {
            val repo = ctx.container.repo
            val s = repo.observeSettingsOnce()
            val wm = WorkManager.getInstance(ctx)
            if (s[Settings.BACKUP_ON] != "1" || !ctx.container.vault.hasBackupKey) { wm.cancelUniqueWork(NAME); return }
            val at = s[Settings.BACKUP_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(2, 0)
            val now = LocalDateTime.now()
            val delay = BackupPlan.delayUntil(if (next) now.plusMinutes(5) else now, at).plusMinutes(if (next) 5 else 0)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (s[Settings.BACKUP_WIFI] != "0") NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(s[Settings.BACKUP_CHARGING] == "1")
                .build()
            val req = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
