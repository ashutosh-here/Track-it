package app.trackit.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.trackit.container
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The buttons on a transaction notification (SM-14). Only this app can send these, so nothing outside can trigger them. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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

    companion object {
        const val SMS_ID = "smsId"
        const val OK = "app.trackit.action.LOOKS_RIGHT"
        const val UNLINK = "app.trackit.action.UNLINK"
        const val YES = "app.trackit.action.YES_TRANSFER"
        const val NO = "app.trackit.action.NO_TRANSFER"
    }
}
