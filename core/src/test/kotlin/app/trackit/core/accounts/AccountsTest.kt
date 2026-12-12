package app.trackit.core.accounts

import app.trackit.core.model.AccountKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R2-2, R2-4: account strings from exports and messages normalise to one key. */
class AccountNamesTest {
    @Test fun axioStrings() {
        assertEquals(AccountKey("HDFC", AccountKind.CREDIT_CARD, "4417"), AccountNames.parse("HDFC credit 4417"))
        assertEquals(AccountKey("SBI", AccountKind.BANK, "6630"), AccountNames.parse("SBI  6630"))
        assertEquals(AccountKey("Kotak", AccountKind.BANK, "1188"), AccountNames.parse("Kotak Bank  1188"))
        assertEquals(AccountKey("AU", AccountKind.CREDIT_CARD, "5562"), AccountNames.parse("AU Bank Credit Card 5562"))
        assertEquals(AccountKey("SBI", AccountKind.CREDIT_CARD, null), AccountNames.parse("SBI credit XXXX"))
        assertEquals(AccountKey("SBI", AccountKind.CREDIT_CARD, null), AccountNames.parse("SBI credit XX42"))
        assertEquals(AccountKey("Cash", AccountKind.CASH, null), AccountNames.parse("CASH Spends"))
        assertNull(AccountNames.parse("Swiggy Money Unknown"))
        assertNull(AccountNames.parse("   "))
    }

    @Test fun labels() {
        assertEquals("HDFC Card 4417", AccountNames.label(AccountKey("HDFC", AccountKind.CREDIT_CARD, "4417")))
        assertEquals("SBI 6630", AccountNames.label(AccountKey("SBI", AccountKind.BANK, "6630")))
        assertEquals("Cash", AccountNames.label(AccountKey("Cash", AccountKind.CASH, null)))
    }
}

class AccountMatcherTest {
    private val known = listOf(
        KnownAccount(1, AccountKey("HDFC", AccountKind.CREDIT_CARD, "4417")),
        KnownAccount(2, AccountKey("SBI", AccountKind.BANK, "6630")),
        KnownAccount(3, AccountKey("ICICI", AccountKind.CREDIT_CARD, "9021")),
        KnownAccount(4, AccountKey("ICICI", AccountKind.CREDIT_CARD, "1021")),
        KnownAccount(5, AccountKey("Cash", AccountKind.CASH, null)),
    )

    @Test fun importAndSmsShareAccounts() {
        // The import says "HDFC credit 4417", the bank's message says "Card x4417": one account.
        assertEquals(AccountMatch.Exact(1), AccountMatcher.match(AccountNames.parse("HDFC credit 4417")!!, known))
        assertEquals(AccountMatch.Exact(1), AccountMatcher.match(AccountKey("HDFC", AccountKind.CREDIT_CARD, "4417"), known))
        // A debit card message spends from the bank account side.
        assertEquals(AccountMatch.Exact(2), AccountMatcher.match(AccountKey("SBI", AccountKind.DEBIT_CARD, "6630"), known))
        assertEquals(AccountMatch.Exact(5), AccountMatcher.match(AccountNames.parse("CASH Spends")!!, known))
        assertEquals(AccountMatch.New, AccountMatcher.match(AccountKey("Axis", AccountKind.BANK, "3310"), known))
    }

    @Test fun maskedDigits() {
        assertEquals(AccountMatch.Fits(2), AccountMatcher.match(AccountKey("SBI", AccountKind.BANK, "630"), known))
        assertEquals(AccountMatch.Fits(2), AccountMatcher.match(AccountKey("SBI", AccountKind.BANK, null), known))
        // "XX021" fits two ICICI cards: the user is asked.
        assertEquals(AccountMatch.Ask(listOf(3L, 4L)), AccountMatcher.match(AccountKey("ICICI", AccountKind.CREDIT_CARD, "021"), known))
        assertEquals(AccountMatch.Ask(listOf(3L, 4L)), AccountMatcher.match(AccountKey("ICICI", AccountKind.CREDIT_CARD, null), known))
    }
}
