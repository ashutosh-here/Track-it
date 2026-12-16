package app.trackit.sms

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.trackit.container
import app.trackit.data.SmsInbox
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

data class InboxSms(val sender: String, val body: String, val receivedMillis: Long)

object SmsAccess {
    val permissions = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    fun granted(ctx: Context) = permissions.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    /** Reads the SMS inbox from [sinceMillis] onwards, oldest first (SM-5). */
    fun readInbox(ctx: Context, sinceMillis: Long): List<InboxSms> {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val out = mutableListOf<InboxSms>()
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.DATE_SENT),
            "${Telephony.Sms.DATE} >= ?", arrayOf(sinceMillis.toString()),
            "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            val a = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val b = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val d = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val sent = c.getColumnIndex(Telephony.Sms.DATE_SENT)
            while (c.moveToNext()) {
                val sender = c.getString(a) ?: continue
                val body = c.getString(b) ?: continue
                // The network's time stamp, the same one the live receiver sees, so a message read again is known as seen.
                val at = (if (sent >= 0) c.getLong(sent) else 0L).takeIf { it > 0 } ?: c.getLong(d)
                out += InboxSms(sender, body, at)
            }
        }
        return out
    }
}

/** Handles bank SMS as they arrive (SM-5). */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return
        // A long SMS arrives in parts from the same sender.
        val sender = parts[0].originatingAddress ?: return
        val body = parts.joinToString("") { it.messageBody ?: "" }
        val at = parts[0].timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
        val pending: PendingResult? = goAsync()
        val inbox = context.container.sms
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // R12-2: a failure here used to lose the message until the next catch-up hours later.
                // Now it is logged and a catch-up runs straight away, which reads it from the inbox.
                val read = try {
                    inbox.ingestWithReason(sender, body, at)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    SmsInbox.Read(null, SmsInbox.Outcome.FAILED)
                }
                runCatching { inbox.log(sender, at, read.outcome) }
                if (read.outcome == SmsInbox.Outcome.FAILED) {
                    SmsCatchUpWorker.runNow(context, quiet = false)
                } else read.id?.let { id ->
                    runCatching { Notifier.transactions(context, inbox, context.container.repo.observeSettings().first(), inbox.toNotify(id)) }
                }
            } finally {
                pending?.finish()
            }
        }
    }
}

/** Catches messages that arrived while the receiver could not run (SM-5). */
class SmsCatchUpWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val inbox = applicationContext.container.sms
        val enabled = inbox.enabledBanks() ?: return Result.success()
        if (!SmsAccess.granted(applicationContext)) return Result.success()
        // R9-6: once after an update with a reader that knows more wordings, look again at the last week.
        val reread = inbox.needsReread()
        val day = 24 * 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        // R12-2: look back at least 3 days every time, not only from the newest message already read,
        // so one message the live reader missed is still found even after newer ones were read.
        val from = when {
            reread || inputData.getBoolean("week", false) -> maxOf(inbox.scanFrom(), now - 7 * day)
            else -> maxOf(inbox.scanFrom(), minOf(inbox.lastReceived() - 2 * day, now - 3 * day))
        }
        val recent = mutableListOf<Long>()
        val dayAgo = now - day
        for (m in SmsAccess.readInbox(applicationContext, from)) {
            val id = (if (reread) inbox.reread(m.sender, m.body, m.receivedMillis, enabled) else null)
                ?: inbox.ingest(m.sender, m.body, m.receivedMillis, enabled) ?: continue
            if (m.receivedMillis >= dayAgo || reread) recent += inbox.toNotify(id)
        }
        if (reread) inbox.markReread()
        inbox.markScanned(now)
        // Only the last day's messages get their own notification; older ones wait in Review.
        if (recent.isNotEmpty() && !inputData.getBoolean("quiet", false)) {
            Notifier.transactions(applicationContext, inbox, applicationContext.container.repo.observeSettings().first(), recent.distinct().takeLast(10))
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            // R12-2: hourly, so a message the live reader missed waits an hour at most, not six.
            val req = PeriodicWorkRequestBuilder<SmsCatchUpWorker>(1, TimeUnit.HOURS).addTag(PERIOD_TAG).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sms-catch-up", ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        /** R9-6: after an update, the first start looks again at recently skipped messages. */
        suspend fun rereadIfNew(ctx: Context) {
            if (ctx.container.sms.needsReread()) runNow(ctx, quiet = false)
        }

        const val PERIOD_TAG = "sms-catch-up-1h"

        /** R12-2: every time the app opens, read the last few days again; anything new gets its notification. */
        fun onOpen(ctx: Context) = runNow(ctx, quiet = false)

        /** R12-3: "Check recent messages now" in Bank SMS looks at the whole last week. */
        fun checkWeek(ctx: Context) = runNow(ctx, quiet = false, week = true)

        fun runNow(ctx: Context, quiet: Boolean = true, week: Boolean = false) {
            val req = OneTimeWorkRequestBuilder<SmsCatchUpWorker>().setInputData(workDataOf("quiet" to quiet, "week" to week)).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("sms-scan-now", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
