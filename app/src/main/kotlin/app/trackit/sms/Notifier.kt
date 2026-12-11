package app.trackit.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.trackit.MainActivity
import app.trackit.R
import app.trackit.data.SmsInbox
import kotlinx.coroutines.flow.first

object Notifier {
    private const val REVIEW = "review"
    private const val BACKUP = "backup"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(REVIEW, "New transactions from SMS", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(BACKUP, "Backup problems", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(ctx: Context, route: String): PendingIntent = PendingIntent.getActivity(
        ctx, route.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    suspend fun newReview(ctx: Context, inbox: SmsInbox) {
        if (!allowed(ctx)) return
        val n = inbox.observePendingCount().first()
        if (n == 0) return
        val note = NotificationCompat.Builder(ctx, REVIEW)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (n == 1) "1 new transaction to check" else "$n new transactions to check")
            .setContentText("From your bank SMS. Tap to confirm.")
            .setContentIntent(open(ctx, "review"))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(1, note) }
    }

    fun backupFailed(ctx: Context, why: String) {
        if (!allowed(ctx)) return
        val note = NotificationCompat.Builder(ctx, BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Last night's backup did not finish")
            .setContentText(why)
            .setContentIntent(open(ctx, "backup"))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(2, note) }
    }
}
