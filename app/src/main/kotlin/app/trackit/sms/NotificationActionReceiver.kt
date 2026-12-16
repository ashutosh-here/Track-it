package app.trackit.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.trackit.container
import app.trackit.data.linkSpend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The buttons on a transaction notification (SM-14). Only this app can send these, so nothing outside can trigger them. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == GOAL_YES || intent.action == GOAL_NO) { goalAnswer(context, intent); return }
        val smsId = intent.getLongExtra(SMS_ID, 0L).takeIf { it > 0 } ?: return
        val what = intent.action ?: return
        val pending: PendingResult? = goAsync()
        val c = context.container
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = c.repo.observeSettings().first()
                when (what) {
                    OK -> { c.sms.confirmSuggested(smsId); Notifier.cancel(context, smsId) }
                    UNLINK -> {
                        val both = c.sms.joinedWith(smsId)
                        if (c.sms.unlink(smsId)) both.forEach { Notifier.refresh(context, c.sms, settings, it) } else Notifier.cancel(context, smsId)
                    }
                    YES -> { c.sms.answer(smsId, true); Notifier.cancel(context, smsId) }
                    NO -> { c.sms.answer(smsId, false); Notifier.refresh(context, c.sms, settings, smsId) }
                }
            } finally {
                pending?.finish()
            }
        }
    }

    /** R13-4c: Yes links the spend to the goal (and marks it used); No only closes the question. */
    private fun goalAnswer(context: Context, intent: Intent) {
        val txnId = intent.getLongExtra(TXN_ID, 0L).takeIf { it > 0 } ?: return
        val goalId = intent.getLongExtra(GOAL_ID, 0L).takeIf { it > 0 } ?: return
        val yes = intent.action == GOAL_YES
        val pending: PendingResult? = goAsync()
        val c = context.container
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (yes) runCatching { c.repo.linkSpend(txnId, goalId) }
                androidx.core.app.NotificationManagerCompat.from(context).cancel(Notifier.goalAskId(txnId))
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        const val TXN_ID = "txnId"
        const val GOAL_ID = "goalId"
        const val GOAL_YES = "app.trackit.action.GOAL_YES"
        const val GOAL_NO = "app.trackit.action.GOAL_NO"
        const val SMS_ID = "smsId"
        const val OK = "app.trackit.action.LOOKS_RIGHT"
        const val UNLINK = "app.trackit.action.UNLINK"
        const val YES = "app.trackit.action.YES_TRANSFER"
        const val NO = "app.trackit.action.NO_TRANSFER"
    }
}
