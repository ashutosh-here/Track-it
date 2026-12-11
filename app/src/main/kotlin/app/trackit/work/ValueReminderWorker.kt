package app.trackit.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.trackit.container
import app.trackit.core.wealth.ValueReminder
import app.trackit.data.Settings
import app.trackit.sms.Notifier
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** WL-4: on the 1st of each month (or the first run after it), reminds the user to update what their holdings are worth. */
class ValueReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.container.repo
        val today = repo.today()
        val holdings = repo.holdings().filter { !it.archived }
        val lastSent = repo.setting(Settings.VALUE_REMINDED)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        val lastUpdate = repo.lastValueUpdate()?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val on = repo.setting(Settings.VALUE_REMINDER) != "0"
        if (ValueReminder.due(today, on, holdings.size, lastSent, lastUpdate)) {
            Notifier.valueReminder(applicationContext, holdings.size)
            repo.putSetting(Settings.VALUE_REMINDED, YearMonth.from(today).toString())
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<ValueReminderWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("value-reminder", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
