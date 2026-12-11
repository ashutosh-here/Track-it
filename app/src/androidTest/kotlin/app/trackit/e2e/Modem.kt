package app.trackit.e2e

import androidx.test.platform.app.InstrumentationRegistry
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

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

    /** The console reads the rest of the line as the message, with \n for a new line and \\ for a backslash. */
    private fun escape(body: String) = body.replace("\\", "\\\\").replace("\n", "\\n")

    /**
     * Sends one message from [sender], which may be a bank's letter sender such as VM-HDFCBK. The emulator splits a
     * long message into parts itself and stamps it with the current time; [atMillis] and [ref] are kept for callers.
     */
    @Suppress("UNUSED_PARAMETER")
    fun send(sender: String, body: String, atMillis: Long, ref: Int = 1) {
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
            w.write("sms send $sender ${escape(body)}\r\n".toByteArray(Charsets.UTF_8)); w.flush()
            readToOk(r)
            w.write("quit\r\n".toByteArray()); w.flush()
        }
    }
}
