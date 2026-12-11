package app.trackit.core.link

import app.trackit.core.model.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkerTest {
    private val min = 60_000L
    private fun rs(r: Long) = Money(r * 100)
    private fun debit(id: Long, amt: Long, at: Long, acct: String?, vararg f: LinkFlag, payee: String? = null, vpa: String? = null, other: String? = null, l4: String? = null, card: Boolean = false) =
        LinkTxn(id, false, rs(amt), at * min, acct, card, l4, payee, vpa, other, f.toSet())
    private fun credit(id: Long, amt: Long, at: Long, acct: String?, vararg f: LinkFlag, payee: String? = null, other: String? = null, l4: String? = null, card: Boolean = false) =
        LinkTxn(id, true, rs(amt), at * min, acct, card, l4, payee, null, other, f.toSet())

    @Test fun ownTransferWithin30MinutesJoinsSure() {
        val l = Linker.link(listOf(debit(1, 12_000, 0, "hdfc", LinkFlag.OWN_TRANSFER, l4 = "4410"), credit(2, 12_000, 12, "kotak", l4 = "6620")))
        assertEquals(listOf(Link(LinkKind.TRANSFER, 1, 2, Confidence.SURE, "kotak")), l)
    }

    @Test fun thirtyOneMinutesApartDoesNotJoin() {
        assertTrue(Linker.link(listOf(debit(1, 12_000, 0, "hdfc", LinkFlag.OWN_TRANSFER), credit(2, 12_000, 31, "kotak"))).isEmpty())
    }

    @Test fun strangerPaymentAndUnrelatedCreditIsOnlyAQuestion() {
        val l = Linker.link(listOf(debit(1, 5_000, 0, "hdfc", payee = "RAMESH K"), credit(2, 5_000, 5, "kotak", payee = "SITA M")))
        assertEquals(1, l.size)
        assertEquals(Confidence.ASK, l.single().confidence)
    }

    @Test fun answeredNoIsNotAskedAgainAndYesMakesItSure() {
        val txns = listOf(debit(1, 5_000, 0, "hdfc", payee = "RAMESH K"), credit(2, 5_000, 5, "kotak"))
        assertTrue(Linker.link(txns, memory = { _, from, to, _ -> if (from == "hdfc" && to == "kotak") false else null }).isEmpty())
        assertEquals(Confidence.SURE, Linker.link(txns, memory = { _, _, _, _ -> true }).single().confidence)
    }

    @Test fun sameAccountNeverJoins() {
        assertTrue(Linker.link(listOf(debit(1, 900, 0, "hdfc"), credit(2, 900, 2, "hdfc"))).isEmpty())
    }

    @Test fun oneCreditNeverJoinsTwoDebitsAndClosestWins() {
        val l = Linker.link(listOf(debit(1, 700, 0, "a", LinkFlag.OWN_TRANSFER), debit(2, 700, 20, "b", LinkFlag.OWN_TRANSFER), credit(3, 700, 22, "c")))
        assertEquals(1, l.size)
        assertEquals(2L, l.single().debitId)
    }

    @Test fun upiToOwnVpaWithoutCreditIsATransfer() {
        val own = OwnHandles(vpas = setOf("ashu@okicici"))
        val l = Linker.link(listOf(debit(1, 2_000, 0, "hdfc", vpa = "ashu@okicici")), own)
        assertEquals(listOf(Link(LinkKind.TRANSFER, 1, null, Confidence.SURE, null)), l)
    }

    @Test fun cardBillPairBecomesOneCardPayment() {
        val l = Linker.link(listOf(
            debit(1, 24_310, 0, "sbi", LinkFlag.CARD_BILL_DEBIT, other = "7788", l4 = "3301"),
            credit(2, 24_310, 60, "hdfc-card", LinkFlag.PAYMENT_RECEIVED, l4 = "7788", card = true),
        ))
        assertEquals(listOf(Link(LinkKind.CARD_BILL, 1, 2, Confidence.SURE, "hdfc-card")), l)
    }

    @Test fun cardPaymentReceivedAloneIsCardPaymentNotIncome() {
        val l = Linker.link(listOf(credit(2, 9_000, 0, "hdfc-card", LinkFlag.PAYMENT_RECEIVED, card = true)))
        assertEquals(LinkKind.CARD_BILL, l.single().kind)
        assertEquals(null, l.single().debitId)
    }

    @Test fun cardRefundStaysARefund() {
        assertTrue(Linker.link(listOf(credit(2, 499, 0, "hdfc-card", LinkFlag.REFUND, card = true), debit(1, 499, 1, "sbi"))).isEmpty())
    }

    @Test fun billPaymentAppWithoutCardSmsIsStillCardPayment() {
        val l = Linker.link(listOf(debit(1, 15_000, 0, "sbi", payee = "CRED Club")))
        assertEquals(LinkKind.CARD_BILL, l.single().kind)
    }

    @Test fun cardBillLookalikeAnsweredNoStaysASpend() {
        val rent = debit(1, 25_000, 0, "hdfc", payee = "CRED rent")
        assertEquals(LinkKind.CARD_BILL, Linker.link(listOf(rent)).single().kind)
        val no = LinkMemory { k, _, _, payee -> if (k == LinkKind.CARD_BILL && payee == "CRED rent") false else null }
        assertTrue(Linker.link(listOf(rent), memory = no).isEmpty())
        // A message that says it pays a card is still a card bill.
        assertEquals(1, Linker.link(listOf(debit(2, 25_000, 0, "hdfc", LinkFlag.CARD_BILL_DEBIT, payee = "CRED rent")), memory = no).size)
    }

    @Test fun ordinaryPurchaseIsNotLinked() {
        assertTrue(Linker.link(listOf(debit(1, 389, 0, "hdfc-card", payee = "SWIGGY", card = true), debit(2, 970, 1, "sbi", payee = "Zepto"))).isEmpty())
    }
}
