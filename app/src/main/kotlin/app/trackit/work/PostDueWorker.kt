package app.trackit.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.trackit.container
import java.util.concurrent.TimeUnit

/** Posts repeating items that fell due while the app was closed (RC-2). */
class PostDueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        applicationContext.container.repo.postDueRecurring()
        // R10-9: goals reached and goal reminders.
        app.trackit.sms.Notifier.goals(applicationContext, applicationContext.container.repo)
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<PostDueWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("post-due", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
