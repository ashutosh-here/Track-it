package app.trackit.sms

import app.trackit.data.goalAlertOn
import app.trackit.data.goalToAsk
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
import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.data.NoteKind
import app.trackit.data.Settings
import app.trackit.data.SmsInbox
import app.trackit.data.TxnNote
import app.trackit.data.postDueGoals
import app.trackit.data.takeGoalReminders
import app.trackit.data.takeReachedGoals
import app.trackit.ui.screen.Routes
import kotlinx.coroutines.flow.first

object Notifier {
    private const val REVIEW = "review"
    private const val BACKUP = "backup"
    private const val TXN = "txn"
    private const val REMIND = "remind"
    private const val GOALS = "goals"
    private const val GROUP = "app.trackit.TXNS"
    private const val SUMMARY_ID = 3
    const val TAG = "txn"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(REVIEW, "New transactions from SMS", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(TXN, "Each transaction found", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(BACKUP, "Backup problems", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(REMIND, "Monthly value reminder", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(GOALS, "Goals reached and goal reminders", NotificationManager.IMPORTANCE_DEFAULT))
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
        val n = app.trackit.data.toCheckCount(inbox.observePending().first())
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

    /** R10-9a: a goal reached its target. */
    fun goalReached(ctx: Context, goalId: Long, name: String, target: Money) {
        if (!allowed(ctx)) return
        val note = NotificationCompat.Builder(ctx, GOALS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Goal reached: $name")
            .setContentText("You've set aside ${Rupees.format(target)}. You can spend it now.")
            .setContentIntent(open(ctx, Routes.goal(goalId)))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(GOAL_BASE + goalId.toInt(), note) }
    }

    /** R10-9b: a goal's monthly reminder, with what is set aside and what is left. */
    fun goalReminder(ctx: Context, goalId: Long, name: String, saved: Money, target: Money) {
        if (!allowed(ctx)) return
        val left = target - saved
        val note = NotificationCompat.Builder(ctx, GOALS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$name: ${Rupees.format(if (left.isNegative) Money.ZERO else left)} to go")
            .setContentText("${Rupees.format(saved)} of ${Rupees.format(target)} set aside. Tap to add to it or change the reminder.")
            .setContentIntent(open(ctx, Routes.goal(goalId)))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(GOAL_BASE + 50_000 + goalId.toInt(), note) }
    }

    /** R13-4c: asks whether a new spend paid for a goal whose target is close to it. Never links by itself. */
    fun goalAsk(ctx: Context, txnId: Long, goalId: Long, name: String, amount: Money, payee: String) {
        if (!allowed(ctx)) return
        fun act(what: String) = PendingIntent.getBroadcast(
            ctx, (what.hashCode() * 31 + txnId).toInt(),
            Intent(ctx, NotificationActionReceiver::class.java).setAction(what)
                .putExtra(NotificationActionReceiver.TXN_ID, txnId).putExtra(NotificationActionReceiver.GOAL_ID, goalId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(ctx, GOALS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Is this for $name?")
            .setContentText("${Rupees.format(amount)} at $payee. Yes keeps it out of your monthly plan and marks the goal as used.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${Rupees.format(amount)} at $payee. Yes keeps it out of your monthly plan and marks the goal as used."))
            .setContentIntent(open(ctx, Routes.goal(goalId)))
            .addAction(0, "Yes", act(NotificationActionReceiver.GOAL_YES))
            .addAction(0, "No", act(NotificationActionReceiver.GOAL_NO))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(goalAskId(txnId), note) }
    }

    fun goalAskId(txnId: Long): Int = GOAL_BASE + 200_000 + (txnId % 500_000).toInt()

    /** Posts due goal amounts, then tells about goals reached and reminders due. Used by the worker and at start. */
    suspend fun goals(ctx: Context, repo: app.trackit.data.Repo) {
        runCatching {
            repo.postDueGoals()
            // R11-4c: the reached alert comes only for goals that have it switched on.
            for (v in repo.takeReachedGoals()) if (repo.goalAlertOn(v.id)) goalReached(ctx, v.id, v.goal.name, Money(v.goal.targetPaise))
            for (v in repo.takeGoalReminders()) goalReminder(ctx, v.id, v.goal.name, v.saved, Money(v.goal.targetPaise))
        }
    }

    const val GOAL_BASE = 100_000

    /** WL-4: monthly nudge to update what holdings are worth. */
    fun valueReminder(ctx: Context, holdings: Int) {
        if (!allowed(ctx)) return
        val note = NotificationCompat.Builder(ctx, REMIND)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Time to update what you own")
            .setContentText(if (holdings == 1) "Add this month's value for your holding." else "Add this month's values for your $holdings holdings.")
            .setContentIntent(open(ctx, "wealth"))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(4, note) }
    }

    fun backupFailed(ctx: Context, why: String) {
        if (!allowed(ctx)) return
        val note = NotificationCompat.Builder(ctx, BACKUP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("The daily backup did not finish")
            .setContentText(why)
            .setContentIntent(open(ctx, "backup"))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(2, note) }
    }

    private fun action(ctx: Context, what: String, smsId: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, (what.hashCode() * 31 + smsId).toInt(),
        Intent(ctx, NotificationActionReceiver::class.java).setAction(what).putExtra(NotificationActionReceiver.SMS_ID, smsId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The words of one notification (SM-14). Kept apart from Android so tests can check them. */
    data class Lines(val title: String, val text: String, val actions: List<Pair<String, String>>, val route: String, val capLine: String? = null)

    /** The month against the cap, for a spend (SM-14). A spend still waiting in Review is counted as if confirmed. */
    fun capLine(free: app.trackit.core.plan.FreeToSpend?, n: TxnNote): String? {
        if (free == null || n.kind != NoteKind.SPEND) return null
        val left = if (n.confirmed) free.free else free.free - n.amount
        return if (left.paise >= 0) "${Rupees.format(left)} left to spend this month of ${Rupees.format(free.cap)}"
        else "${Rupees.format(Money(-left.paise))} over this month's ${Rupees.format(free.cap)} cap"
    }

    fun lines(n: TxnNote, free: app.trackit.core.plan.FreeToSpend? = null): Lines {
        val amt = Rupees.format(n.amount)
        val payee = n.payee.ifBlank { null }
        val title = when (n.kind) {
            NoteKind.SPEND -> amt + (payee?.let { " at $it" } ?: " spent")
            NoteKind.INCOME -> "+$amt " + (n.category ?: payee?.let { "from $it" } ?: "came in")
            NoteKind.REFUND -> "+$amt refund" + (payee?.let { " from $it" } ?: "")
            NoteKind.TRANSFER -> "$amt moved" + (n.toAccount?.let { " to $it" } ?: " between your accounts")
            NoteKind.CARD_PAYMENT -> "$amt " + (n.toAccount ?: "card") + " bill paid"
            NoteKind.QUESTION -> "$amt: a move between your accounts?"
        }
        val text = when (n.kind) {
            NoteKind.TRANSFER -> listOfNotNull(n.account?.let { "From $it" }, "not counted as spending or income").joinToString(" · ")
            NoteKind.CARD_PAYMENT -> listOfNotNull(n.account?.let { "From $it" }, "not counted as a spend").joinToString(" · ")
            NoteKind.QUESTION -> listOfNotNull(n.account, n.toAccount).joinToString(" and ").ifBlank { "Two of your accounts" } + ". Tap Yes if both are yours."
            NoteKind.INCOME -> listOfNotNull("Income", n.account, payee?.let { "from $it" }).joinToString(" · ")
            else -> (listOf(n.category ?: "No category yet") + n.tags.map { "#$it" } + listOfNotNull(n.account)).joinToString(" · ")
        }
        val route = if (n.confirmed && n.txnId != null) Routes.edit(n.txnId) else Routes.REVIEW
        val actions = when (n.kind) {
            NoteKind.TRANSFER -> listOf("Not a transfer" to NotificationActionReceiver.UNLINK, "Looks right" to NotificationActionReceiver.OK)
            NoteKind.CARD_PAYMENT -> listOf("Not a card bill" to NotificationActionReceiver.UNLINK, "Looks right" to NotificationActionReceiver.OK)
            NoteKind.QUESTION -> listOf("No" to NotificationActionReceiver.NO, "Yes, mine" to NotificationActionReceiver.YES)
            else -> listOf("Change category" to "open", "Looks right" to NotificationActionReceiver.OK)
        }
        return Lines(title, text, actions, route, capLine(free, n))
    }

    /** Whether this kind is shown with the user's settings (SM-15). */
    fun wanted(kind: NoteKind, on: Boolean, scope: String?): Boolean = on && (scope != "SPENDS" || kind == NoteKind.SPEND || kind == NoteKind.QUESTION)

    /** One notification per transaction found, grouped when several arrive together (SM-14). */
    suspend fun transactions(ctx: Context, inbox: SmsInbox, settings: Map<String, String?>, smsIds: List<Long>) {
        if (!allowed(ctx)) return
        val on = settings[Settings.NOTIFY_TXN] != "0"
        val nm = NotificationManagerCompat.from(ctx)
        val notes = smsIds.mapNotNull { inbox.describe(it) }
        val free = if (notes.any { it.kind == NoteKind.SPEND }) runCatching { inbox.repo.freeToSpendNow() }.getOrNull() else null
        for (n in notes) {
            for (old in n.replaces) runCatching { nm.cancel(TAG, old.toInt()) }
            if (!wanted(n.kind, on, settings[Settings.NOTIFY_SCOPE])) continue
            val l = lines(n, free)
            val big = listOfNotNull(l.text, l.capLine).joinToString("\n")
            val b = NotificationCompat.Builder(ctx, TXN)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(l.title)
                .setContentText(l.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(big))
                .setContentIntent(open(ctx, l.route))
                .setGroup(GROUP)
                .setAutoCancel(true)
            for ((label, what) in l.actions) {
                b.addAction(0, label, if (what == "open") open(ctx, l.route) else action(ctx, what, n.smsId))
            }
            runCatching { nm.notify(TAG, n.smsId.toInt(), b.build()) }
        }
        // R13-4c: a new spend close to a goal's target gets its own question.
        for (n in notes) if (n.kind == NoteKind.SPEND && n.txnId != null) {
            val g = runCatching { inbox.repo.goalToAsk(n.txnId) }.getOrNull() ?: continue
            goalAsk(ctx, n.txnId, g.id, g.name, n.amount, n.payee)
        }
        summary(ctx)
    }

    /** Re-shows one message after an action changed it. */
    suspend fun refresh(ctx: Context, inbox: SmsInbox, settings: Map<String, String?>, smsId: Long) {
        cancel(ctx, smsId)
        transactions(ctx, inbox, settings, listOf(smsId))
    }

    fun cancel(ctx: Context, smsId: Long) {
        runCatching { NotificationManagerCompat.from(ctx).cancel(TAG, smsId.toInt()) }
        summary(ctx)
    }

    private fun summary(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val active = runCatching { nm.activeNotifications.filter { it.tag == TAG } }.getOrDefault(emptyList())
        if (active.size < 2) { runCatching { nm.cancel(SUMMARY_ID) }; return }
        val style = NotificationCompat.InboxStyle()
        for (a in active.take(6)) a.notification.extras.getCharSequence("android.title")?.let { style.addLine(it) }
        val note = NotificationCompat.Builder(ctx, TXN)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${active.size} new transactions")
            .setStyle(style.setSummaryText("From your bank SMS"))
            .setGroup(GROUP).setGroupSummary(true)
            .setContentIntent(open(ctx, Routes.SPENDS))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(SUMMARY_ID, note) }
    }
}
