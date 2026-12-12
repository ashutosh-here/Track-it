package app.trackit.core.sms

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R2-1: only real banks, card issuers and wallets are banks. */
class BankDirectoryTest {
    private val inbox = javaClass.getResource("/messy/sms.txt")!!.readText().lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.substringBefore('\t') to it.substringAfter('\t') }

    @Test fun nonBanksAreNotBanks() {
        for (s in listOf("JD-ANGELO-S", "VK-JIOPAY-S", "AD-SWIGGY-S", "BX-DHANHQ-T", "VM-FCSLTD-S")) {
            assertNull(BankDirectory.bankFor(s), s)
            assertTrue(BankDirectory.isNonBank(s), s)
        }
        assertEquals("HDFC", BankDirectory.bankFor("AX-HDFCBK-S")?.short)
        assertEquals("SBI", BankDirectory.bankFor("VM-SBIUPI-S")?.short)
        assertFalse(BankDirectory.isNonBank("AX-HDFCBK-S"))
    }

    @Test fun unknownHeadersAreNotGuessed() {
        // The old 5-letter fallback turned HDFCBX into HDFC; a look-alike header is not a bank.
        assertNull(BankDirectory.bankFor("AX-HDFCBX-S"))
    }

    @Test fun messyInboxOnlyListsBanks() {
        val banks = inbox.mapNotNull { (s, _) -> BankDirectory.bankFor(s)?.short }.toSet()
        assertEquals(setOf("HDFC", "SBI"), banks)
    }

    @Test fun banksByName() {
        assertEquals("SBI", BankDirectory.bankNamed("State Bank of India")?.short)
        assertEquals("SBI Card", BankDirectory.bankNamed("SBI Card 4242")?.short)
        assertEquals("Union Bank", BankDirectory.bankNamed("Union Bank  3310")?.short)
        assertEquals("Central Bank", BankDirectory.bankNamed("Central Bank of India")?.short)
        assertEquals("BOI", BankDirectory.bankNamed("Bank of India")?.short)
        assertEquals("AU", BankDirectory.bankNamed("AU Small Finance Bank")?.short)
        assertNull(BankDirectory.bankNamed("Swiggy Money Unknown"))
    }
}
