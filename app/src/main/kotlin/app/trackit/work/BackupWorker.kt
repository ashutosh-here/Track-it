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
import androidx.work.workDataOf
import app.trackit.backup.BackupManager
import app.trackit.container
import app.trackit.core.backup.DailyBackups
import app.trackit.data.Settings
import app.trackit.sms.Notifier
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * R5-7: the daily backup at the chosen time. The phone-folder copy needs no internet, so it runs even offline.
 * The Google Drive copy is its own job that waits for the internet, so a backup made offline uploads once the phone
 * is back online. A day that was missed (phone off, app killed) is caught up the next time the app starts.
 */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val m = BackupManager(applicationContext, c)
        val scheduled = inputData.getBoolean(KEY_SCHEDULED, true)
        if (c.repo.setting(Settings.BACKUP_ON) != "1") return Result.success()
        val (folder, drive) = m.targets()
        if (drive) enqueueDrive(applicationContext)
        if (folder) {
            val r = m.runFolder()
            if (r.isFailure) {
                if (runAttemptCount < 3) return Result.retry()
                if (m.failedNight() >= 3) Notifier.backupFailed(applicationContext, BackupManager.words(r.exceptionOrNull()!!))
            }
        }
        if (scheduled) schedule(applicationContext, next = true)
        return Result.success()
    }

    companion object {
        const val NAME = "daily-backup"
        const val CATCH_UP = "backup-catch-up"
        private const val OLD_NAME = "nightly-backup"
        private const val KEY_SCHEDULED = "scheduled"

        private fun millisToTime(ms: Long?): LocalDateTime? = ms?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }

        /** At app start: plans the daily run if none is waiting, and catches up a missed day straight away. */
        suspend fun ensureScheduled(ctx: Context) {
            val wm = WorkManager.getInstance(ctx)
            val pending = runCatching { wm.getWorkInfosForUniqueWork(NAME).get() }.getOrDefault(emptyList())
            if (pending.none { !it.state.isFinished }) schedule(ctx)
            catchUp(ctx)
        }

        /** R5-7: runs now whatever was missed since the last chosen time. */
        suspend fun catchUp(ctx: Context) {
            val repo = ctx.container.repo
            val s = repo.observeSettingsOnce()
            if (s[Settings.BACKUP_ON] != "1") return
            val (folder, drive) = BackupManager(ctx, ctx.container).targets()
            val at = timeOf(s)
            val now = LocalDateTime.now()
            if (folder && DailyBackups.missed(millisToTime(s[Settings.BACKUP_LAST_OK]?.toLongOrNull()), at, now)) {
                val req = OneTimeWorkRequestBuilder<BackupWorker>().setInputData(workDataOf(KEY_SCHEDULED to false))
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES).build()
                WorkManager.getInstance(ctx).enqueueUniqueWork(CATCH_UP, ExistingWorkPolicy.KEEP, req)
            } else if (drive && DailyBackups.missed(millisToTime(s[Settings.BACKUP_DRIVE_LAST_OK]?.toLongOrNull()), at, now)) {
                enqueueDrive(ctx)
            }
        }

        fun timeOf(s: Map<String, String>): LocalTime = s[Settings.BACKUP_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(2, 0)

        /** How long until the next run at [at]. */
        fun delayUntil(now: LocalDateTime, at: LocalTime): Duration {
            var next = now.toLocalDate().atTime(at)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }

        /** (Re)plans the next daily run from the settings. [next] means this run is over, so plan tomorrow's. */
        suspend fun schedule(ctx: Context, next: Boolean = false) {
            val repo = ctx.container.repo
            val s = repo.observeSettingsOnce()
            val wm = WorkManager.getInstance(ctx)
            wm.cancelUniqueWork(OLD_NAME)
            val (folder, drive) = BackupManager(ctx, ctx.container).targets()
            if (s[Settings.BACKUP_ON] != "1" || (!folder && !drive)) { wm.cancelUniqueWork(NAME); return }
            val now = LocalDateTime.now()
            val delay = delayUntil(if (next) now.plusMinutes(5) else now, timeOf(s)).plusMinutes(if (next) 5 else 0)
            val req = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiresCharging(s[Settings.BACKUP_CHARGING] == "1").build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, req)
        }

        /** The Drive copy: waits for the internet (Wi-Fi only if chosen), retries with backoff. */
        suspend fun enqueueDrive(ctx: Context) {
            val s = ctx.container.repo.observeSettingsOnce()
            val req = OneTimeWorkRequestBuilder<DriveBackupWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (s[Settings.BACKUP_WIFI] != "0") NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(DriveBackupWorker.NAME, ExistingWorkPolicy.KEEP, req)
        }
    }
}

/** R5-5, R5-7: uploads today's backup to Google Drive once the phone is online. */
class DriveBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val m = BackupManager(applicationContext, applicationContext.container)
        if (!m.targets().second) return Result.success()
        return if (m.runDrive().isSuccess || runAttemptCount >= 5) Result.success() else Result.retry()
    }

    companion object { const val NAME = "drive-backup" }
}
