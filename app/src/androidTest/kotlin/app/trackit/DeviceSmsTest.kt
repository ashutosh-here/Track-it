package app.trackit

import android.app.NotificationManager
import android.content.Intent
import android.provider.Telephony
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.data.Settings
import app.trackit.sms.SmsReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/**
 * SM-5 and SM-14 on a real phone: a bank SMS handed to the app's receiver the way Android hands it over (a GSM PDU
 * with a letters-only sender) lands in Review and shows a notification. The message is a made-up sample.
 */
@RunWith(AndroidJUnit4::class)
class DeviceSmsTest {
    private val app = ApplicationProvider.getApplicationContext<TrackitApp>()

    @Test fun bankSmsLandsInReviewWithANotification() = runBlocking {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS").close()
        val c = app.container
        c.repo.seedIfEmpty()
        c.repo.putSetting(Settings.SMS_ENABLED, "1")
        c.repo.putSetting(Settings.SMS_SENDERS, c.sms.senderKey("VM-HDFCBK"))

        val body = "Spent Rs.2,150 On HDFC Bank Card 7788 At CROMA On 2026-12-06:18:02:11.Not You? Call 18002323232"
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
            .putExtra("pdus", arrayOf<Any>(Pdu.deliver("VM-HDFCBK", body)))
            .putExtra("format", "3gpp")
        SmsReceiver().onReceive(app, intent)

        // A card spend waits in Review until it is confirmed (SM-5).
        var rec: app.trackit.data.SmsRecordEntity? = null
        for (i in 0 until 50) {
            rec = c.db.sms().all().firstOrNull { it.payee?.contains("CROMA", ignoreCase = true) == true }
            if (rec != null) break
            Thread.sleep(200)
        }
        assertNotNull("review item from the SMS", rec)
        assertTrue(rec!!.amountPaise == 215_000L)

        val nm = app.getSystemService(NotificationManager::class.java)
        var shown = false
        // A busy emulator can take several seconds to post it.
        for (i in 0 until 100) {
            shown = nm.activeNotifications.any { n -> n.notification.extras.getCharSequence("android.title")?.contains("2,150") == true || n.notification.extras.getCharSequence("android.text")?.contains("CROMA", true) == true || n.notification.extras.getCharSequence("android.title")?.contains("CROMA", true) == true }
            if (shown) break
            Thread.sleep(200)
        }
        assertTrue("notification for the spend: " + nm.activeNotifications.joinToString { it.notification.extras.toString() }, shown)
    }
}

/** Builds a GSM SMS-DELIVER PDU, which is what the phone receives from the network. */
object Pdu {
    private const val GSM = "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001bÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    private fun septets(s: String) = s.map { ch -> GSM.indexOf(ch).also { require(it >= 0) { "not GSM: $ch" } } }

    private fun pack(sept: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        var acc = 0; var bits = 0
        for (v in sept) {
            acc = acc or (v shl bits); bits += 7
            while (bits >= 8) { out.write(acc and 0xFF); acc = acc ushr 8; bits -= 8 }
        }
        if (bits > 0) out.write(acc and 0xFF)
        return out.toByteArray()
    }

    fun deliver(sender: String, body: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x00)                       // no SMSC address
        out.write(0x04)                       // SMS-DELIVER, no more messages
        val addr = pack(septets(sender))
        out.write((sender.length * 7 + 3) / 4) // address length in semi-octets
        out.write(0xD0)                       // alphanumeric sender
        out.write(addr)
        out.write(0x00)                       // protocol id
        out.write(0x00)                       // GSM 7-bit
        out.write(byteArrayOf(0x62, 0x21, 0x11, 0x21, 0x00, 0x00, 0x22)) // 2026-12-11 12:00:00 +05:30
        val sept = septets(body)
        require(sept.size <= 160)
        out.write(sept.size)
        out.write(pack(sept))
        return out.toByteArray()
    }
}
