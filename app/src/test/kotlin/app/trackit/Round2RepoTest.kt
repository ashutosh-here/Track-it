package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.core.insights.PartKind
import app.trackit.core.insights.PartSource
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.data.AccountEntity
import app.trackit.data.Clock
import app.trackit.data.Settings
import app.trackit.data.TxnDraft
import app.trackit.data.TxnEntity
import app.trackit.data.cashBalanceNow
import app.trackit.data.cashId
import app.trackit.data.emergencyMoney
import app.trackit.data.lastAccount
import app.trackit.data.mergeAccounts
import app.trackit.data.miscId
import app.trackit.data.netWorthParts
import app.trackit.data.search
import app.trackit.data.setBalance
import app.trackit.data.sureMerges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** Round 2 data rules (R2-2..R2-16) on a real Room database. Sample accounts and amounts only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Round2RepoTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private lateinit var c: AppContainer
    private val noon = LocalDateTime.parse("2026-12-10T12:00")

    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun r(n: Long) = Money(n * 100)

    @Before fun setUp() = runBlocking {
        c = AppContainer(ApplicationProvider.getApplicationContext(), null, Clock(zone) { at("2026-12-11T12:00") })
        c.repo.seedIfEmpty()
        c.repo.putSetting(Settings.SMS_ENABLED, "1")
        c.repo.putSetting(Settings.SMS_SENDERS, listOf("AD-HDFCBK", "VM-SBIINB").joinToString(",") { c.sms.senderKey(it) })
    }

    private fun spend(amount: Long, payee: String, account: Long?, category: Long? = null, type: TxnType = TxnType.EXPENSE, at: LocalDateTime = noon) = runBlocking {
        c.repo.saveTxn(TxnDraft(type = type, amount = r(amount), at = at, payee = payee, accountId = account, categoryId = category, tagIds = emptySet(), note = "", countsInCap = true))
    }

    private fun account(name: String, bank: String, kind: AccountKind, last4: String?) = runBlocking {
        c.db.accounts().insert(AccountEntity(name = name, bank = bank, kind = kind, last4 = last4))
    }

    @Test fun noCategoryGoesToMiscellaneous() = runBlocking {
        val sbi = account("SBI 6630", "SBI", AccountKind.BANK, "6630")
        val id = spend(400, "Corner shop", sbi)
        val misc = c.repo.miscId()
        assertEquals(misc, c.db.txns().get(id)!!.categoryId)
        assertEquals("Miscellaneous", c.db.categories().all().first { it.id == misc }.name)
    }

    @Test fun paidFromIsPreselectedFromTheLastEntry() = runBlocking {
        val sbi = account("SBI 6630", "SBI", AccountKind.BANK, "6630")
        val card = account("HDFC Card 4417", "HDFC", AccountKind.CREDIT_CARD, "4417")
        spend(100, "Tea", sbi, at = noon.minusHours(3))
        spend(250, "Lunch", card, at = noon)
        assertEquals(card, c.repo.lastAccount())
    }

    @Test fun paidFromFallsBackToTheLatestSpendWhenNothingWasAddedByHand() = runBlocking {
        val sbi = account("SBI 6630", "SBI", AccountKind.BANK, "6630")
        val axis = account("Axis 3310", "Axis", AccountKind.BANK, "3310")
        for ((acc, at) in listOf(sbi to noon.minusDays(2), axis to noon.minusDays(1))) {
            c.repo.saveTxn(TxnDraft(type = TxnType.EXPENSE, amount = r(300), at = at, payee = "Sample shop", accountId = acc, categoryId = null, tagIds = emptySet(), note = "", countsInCap = true, source = TxnSource.SMS))
        }
        assertEquals(axis, c.repo.lastAccount())
    }

    @Test fun paidFromIsTheOnlyAccountWhenThereIsOne() = runBlocking {
        c.db.accounts().all().forEach { c.db.accounts().update(it.copy(archived = true)) }
        val only = account("Kotak 1188", "Kotak", AccountKind.BANK, "1188")
        assertEquals(only, c.repo.lastAccount())
    }

    @Test fun cashWalletIsSetByHandLessCashSpends() = runBlocking {
        val cash = c.repo.cashId()
        assertEquals(cash, c.repo.cashId())
        assertEquals(1, c.db.accounts().all().count { it.kind == AccountKind.CASH })
        c.repo.setBalance(cash, r(10_000))
        spend(1_500, "Vegetables", cash, at = LocalDateTime.parse("2026-12-11T12:30"))
        spend(700, "Before the balance was set", cash, at = noon)
        assertEquals(r(8_500), c.repo.cashBalanceNow())
        val part = c.repo.netWorthParts().first { it.kind == PartKind.CASH }
        assertEquals(PartSource.COMPUTED, part.source)
        assertEquals(r(8_500), part.amount)
        assertEquals(r(8_500), c.repo.emergencyMoney())
    }

    @Test fun accountsWithoutABalanceAreNotCountedAsZero() = runBlocking {
        account("Kotak 1188", "Kotak", AccountKind.BANK, "1188")
        val p = c.repo.netWorthParts().first { it.name.startsWith("Kotak") }
        assertNull(p.amount)
        assertEquals(PartSource.NONE, p.source)
        assertNull(c.repo.emergencyMoney())
    }

    @Test fun sameBankKindAndDigitsAreOfferedForMergeAndMerged() = runBlocking {
        val a = account("Axis 3310", "Axis", AccountKind.BANK, "3310")
        val b = account("Axis Bank 3310", "Axis", AccountKind.BANK, "3310")
        account("Axis Card 3310", "Axis", AccountKind.CREDIT_CARD, "3310")
        spend(700, "Books", b)
        val groups = c.repo.sureMerges()
        assertEquals(1, groups.size)
        assertEquals(setOf(a, b), groups.single().map { it.id }.toSet())
        c.repo.mergeAccounts(a, listOf(b))
        assertNull(c.db.accounts().get(b))
        assertTrue(c.db.txns().all().filter { it.payee == "Books" }.all { it.accountId == a })
    }

    @Test fun smsFromANonBankMakesNoAccount() = runBlocking {
        val before = c.db.accounts().all().size
        c.sms.ingest("VM-SWIGGY", "Rs.349 paid to Swiggy from wallet on 10-12-26. Order 55120.", at("2026-12-10T20:00"), enabled = setOf(c.sms.senderKey("VM-SWIGGY")))
        assertEquals(before, c.db.accounts().all().size)
    }

    @Test fun manualEntryAndItsSmsAreNotCountedTwice() = runBlocking {
        val card = account("HDFC Card 4417", "HDFC", AccountKind.CREDIT_CARD, "4417")
        spend(2_150, "Croma", card, at = LocalDateTime.parse("2026-12-06T17:30"))
        c.sms.ingest("VM-HDFCBK", "Spent Rs.2,150 On HDFC Bank Card 4417 At CROMA On 2026-12-06:18:02:11.Not You? Call 18002323232", at("2026-12-06T18:02"))
        c.sms.confirmAll()
        assertEquals(1, c.db.txns().all().count { it.amountPaise == r(2_150).paise })
    }

    @Test fun searchFindsByPayeeNoteAndAmountQuickly() = runBlocking {
        val sbi = account("SBI 6630", "SBI", AccountKind.BANK, "6630")
        val payees = listOf("Swiggy", "Zomato", "Uber", "Big Basket", "Amazon", "Croma", "Apollo Pharmacy", "Shell Petrol")
        val base = LocalDateTime.parse("2025-01-01T09:00")
        // Straight into the table, in one transaction on one background thread (saveTxn would wait on the transaction).
        withContext(Dispatchers.IO) {
            c.db.runInTransaction {
                for (i in 0 until 5_000) {
                    val at = base.plusHours(i.toLong() * 3).atZone(zone).toInstant().toEpochMilli()
                    c.db.txns().insert(TxnEntity(type = TxnType.EXPENSE, amountPaise = (100L + i % 900) * 100, atMillis = at, payee = payees[i % payees.size], accountId = sbi, note = if (i % 50 == 0) "warm-up" else ""))
                }
            }
        }
        c.repo.search("warm")
        val t0 = System.nanoTime()
        val found = c.repo.search("swig")
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("found ${found.size}", found.isNotEmpty() && found.all { it.payee == "Swiggy" })
        assertTrue("search took $ms ms", ms < 200)
        assertTrue("by amount", c.repo.search("999").any { it.amountPaise == 999_00L })
    }
}
