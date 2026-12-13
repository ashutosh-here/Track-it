package app.trackit.core.moves

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import kotlin.test.assertEquals
import kotlin.test.Test
import java.time.LocalDate

class MovesTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun r(n: Long) = Money(n * 100)

    @Test fun `a transfer seen from both accounts counts once`() {
        val s = Moves.summarise(listOf(
            MoveItem(1, d("2026-12-04"), TxnType.TRANSFER, r(40_000), from = 10, to = null),
            MoveItem(2, d("2026-12-04"), TxnType.TRANSFER, r(40_000), from = null, to = 20),
        ))
        assertEquals(r(40_000), s.total); assertEquals(r(40_000), s.betweenBanks); assertEquals(1, s.pairedLegs)
    }

    @Test fun `a card bill seen from the bank and the card counts once`() {
        val s = Moves.summarise(listOf(
            MoveItem(1, d("2026-12-04"), TxnType.CARD_PAYMENT, r(12_500), from = 10, to = null),
            MoveItem(2, d("2026-12-05"), TxnType.CARD_PAYMENT, r(12_500), from = null, to = 30),
            MoveItem(3, d("2026-12-04"), TxnType.CARD_PAYMENT, r(2_000), from = null, to = 31),
        ))
        assertEquals(r(14_500), s.total); assertEquals(r(14_500), s.cardBills)
    }

    @Test fun `a deposit paying out with no matching leg is money into an account`() {
        val s = Moves.summarise(listOf(MoveItem(1, d("2026-12-02"), TxnType.TRANSFER, r(90_000), from = null, to = 10)))
        assertEquals(r(90_000), s.intoAccounts); assertEquals(r(90_000), s.total)
    }

    @Test fun `legs far apart or into the same account stay separate`() {
        val s = Moves.summarise(listOf(
            MoveItem(1, d("2026-12-01"), TxnType.TRANSFER, r(5_000), from = 10, to = null),
            MoveItem(2, d("2026-12-09"), TxnType.TRANSFER, r(5_000), from = null, to = 20),
            MoveItem(3, d("2026-12-10"), TxnType.TRANSFER, r(7_000), from = 20, to = null),
            MoveItem(4, d("2026-12-10"), TxnType.TRANSFER, r(7_000), from = null, to = 20),
        ))
        assertEquals(r(24_000), s.total); assertEquals(0, s.pairedLegs)
    }

    @Test fun `a full transfer row counts once and expenses are ignored`() {
        val s = Moves.summarise(listOf(
            MoveItem(1, d("2026-12-01"), TxnType.TRANSFER, r(6_000), from = 10, to = 20),
            MoveItem(2, d("2026-12-01"), TxnType.EXPENSE, r(6_000), from = 10, to = null),
        ))
        assertEquals(r(6_000), s.total)
    }
}
