package app.trackit.e2e

import androidx.test.platform.app.InstrumentationRegistry
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.time.Instant
import java.time.ZoneOffset

/**
 * Builds GSM SMS-DELIVER PDUs, the bytes a phone gets from the network, including long messages split into parts
 * with a concatenation header. All messages used with it are made-up samples.
 */
object SmsPdu {
    private const val GSM = "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001bÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    private fun septets(s: String) = s.map { ch -> GSM.indexOf(ch).also { require(it >= 0) { "not in the GSM alphabet: '$ch'" } } }

    /** Packs 7-bit values, starting [skip] bits into the first byte (fill bits after a user data header). */
    private fun pack(sept: List<Int>, skip: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        var acc = 0; var bits = skip
        for (v in sept) {
            acc = acc or (v shl bits); bits += 7
            while (bits >= 8) { out.write(acc and 0xFF); acc = acc ushr 8; bits -= 8 }
        }
        if (bits > 0) out.write(acc and 0xFF)
        return out.toByteArray()
    }

    private fun bcd(n: Int) = ((n % 10) shl 4) or (n / 10)

    private fun scts(atMillis: Long): ByteArray {
        val t = Instant.ofEpochMilli(atMillis).atOffset(ZoneOffset.UTC)
        return byteArrayOf(bcd(t.year % 100), bcd(t.monthValue), bcd(t.dayOfMonth), bcd(t.hour), bcd(t.minute), bcd(t.second), 0).map { it.toByte() }.toByteArray()
    }

    private fun one(sender: String, sept: List<Int>, atMillis: Long, part: Triple<Int, Int, Int>?): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x00)                                   // no SMSC address
        out.write(if (part == null) 0x04 else 0x44)       // SMS-DELIVER, no more messages, user data header when in parts
        out.write((sender.length * 7 + 3) / 4)            // sender length in semi-octets
        out.write(0xD0)                                   // alphanumeric sender, as banks use
        out.write(pack(septets(sender)))
        out.write(0x00)                                   // protocol id
        out.write(0x00)                                   // GSM 7-bit
        out.write(scts(atMillis))
        if (part == null) {
            out.write(sept.size)
            out.write(pack(sept))
        } else {
            val (ref, total, seq) = part
            out.write(7 + sept.size)                      // 6 header bytes take 7 septets
            out.write(byteArrayOf(5, 0, 3, ref.toByte(), total.toByte(), seq.toByte()))
            out.write(pack(sept, skip = 1))
        }
        return out.toByteArray()
    }

    /** One PDU, or several for a message longer than 160 characters. */
    fun deliver(sender: String, body: String, atMillis: Long, ref: Int = 1): List<ByteArray> {
        val sept = septets(body)
        if (sept.size <= 160) return listOf(one(sender, sept, atMillis, null))
        val chunks = sept.chunked(153)
        return chunks.mapIndexed { i, c -> one(sender, c, atMillis, Triple(ref and 0xFF, chunks.size, i + 1)) }
    }

    fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
}

/**
 * Sends SMS into the emulator's own modem through its console, which the phone reaches at 10.0.2.2. The phone then
 * receives them exactly as it would from a bank: through the radio, the telephony stack and the SMS_RECEIVED broadcast.
 */
object Modem {
    private fun readToOk(r: BufferedReader): String {
        val sb = StringBuilder()
        while (true) {
            val line = r.readLine() ?: error("console closed: $sb")
            sb.appendLine(line)
            if (line.startsWith("OK")) return sb.toString()
            if (line.startsWith("KO")) error("console said: $sb")
        }
    }

    fun send(sender: String, body: String, atMillis: Long, ref: Int = 1) {
        val pdus = SmsPdu.deliver(sender, body, atMillis, ref)
        Socket().use { s ->
            s.connect(InetSocketAddress("10.0.2.2", 5554), 5_000)
            s.soTimeout = 10_000
            val r = BufferedReader(InputStreamReader(s.getInputStream()))
            val w = s.getOutputStream()
            val banner = readToOk(r)
            if (banner.contains("Authentication required")) {
                val token = InstrumentationRegistry.getArguments().getString("consoleToken").orEmpty()
                require(token.isNotBlank()) { "the emulator console wants a token and none was passed" }
                w.write("auth $token\r\n".toByteArray()); w.flush()
                readToOk(r)
            }
            for (p in pdus) {
                w.write("sms pdu ${SmsPdu.hex(p)}\r\n".toByteArray()); w.flush()
                readToOk(r)
            }
            w.write("quit\r\n".toByteArray()); w.flush()
        }
    }
}
