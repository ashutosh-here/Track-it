package app.trackit

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.core.model.Money
import app.trackit.core.plan.MonthPlan
import app.trackit.data.AccountEntity
import app.trackit.core.model.AccountKind
import app.trackit.data.HoldingEntity
import app.trackit.data.RecurringEntity
import app.trackit.data.RecurringKind
import app.trackit.data.Settings
import app.trackit.data.TxnEntity
import app.trackit.core.model.TxnType
import app.trackit.ui.nav.TrackitNav
import app.trackit.ui.screen.Routes
import app.trackit.ui.theme.TrackitTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.YearMonth

/**
 * Renders the main screens on a real phone with made-up sample data and saves a picture of each, so the look can be
 * compared with the designs. Pictures go to /sdcard/Download/trackit-shots, which CI collects.
 */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<TrackitApp>()
    private val c get() = app.container

    @Before fun seed() = runBlocking {
        c.repo.seedIfEmpty()
        if (c.repo.setting("shots_seeded") == "1") return@runBlocking
        val clock = c.clock
        val today = clock.today()
        val cats = c.db.categories().all().associateBy { it.name }
        fun cat(vararg names: String) = names.firstNotNullOfOrNull { cats[it]?.id }
        val bank = c.db.accounts().insert(AccountEntity(name = "Sample Bank", bank = "HDFC", kind = AccountKind.BANK, last4 = "4410", balancePaise = 1_85_000_00, balanceAt = clock.nowMillis()))
        val spends = listOf(
            Triple("Swiggy", 640_00L, cat("Food", "Eating out")), Triple("Big Basket", 2_310_00L, cat("Groceries")),
            Triple("Uber", 380_00L, cat("Travel", "Transport")), Triple("Croma", 2_150_00L, cat("Shopping")),
            Triple("Netflix", 649_00L, cat("Subscriptions", "Entertainment")), Triple("Chai Point", 120_00L, cat("Food", "Eating out")),
        )
        spends.forEachIndexed { i, (payee, amt, catId) ->
            val day = today.minusDays(i.toLong())
            c.db.txns().insert(TxnEntity(type = TxnType.EXPENSE, amountPaise = amt, atMillis = clock.millis(day.atTime(13, 10 + i)), payee = payee, accountId = bank, categoryId = catId, createdAt = clock.nowMillis(), updatedAt = clock.nowMillis()))
        }
        c.db.txns().insert(TxnEntity(type = TxnType.INCOME, amountPaise = 1_20_000_00, atMillis = clock.millis(today.withDayOfMonth(1).atTime(10, 0)), payee = "Sample Employer", accountId = bank, categoryId = cat("Salary"), createdAt = clock.nowMillis(), updatedAt = clock.nowMillis()))
        c.repo.savePlan(MonthPlan(YearMonth.from(today), Money(1_20_000_00), Money(35_000_00), 30, 50, 20))
        c.repo.saveRecurring(RecurringEntity(name = "Rent", kind = RecurringKind.BILL, amountPaise = 22_000_00, dayOfMonth = 1, startDate = today.minusMonths(3).withDayOfMonth(1).toString(), categoryId = cat("Rent", "Home")), emptyList())
        val types = c.db.wealth().types().associateBy { it.name }
        suspend fun holding(type: String, name: String, put: Long, worthNow: Long) {
            val t = types[type] ?: types.values.first()
            val id = c.repo.saveHolding(HoldingEntity(assetTypeId = t.id, name = name, investedPaise = put * 100), Money(put * 100))
            c.repo.updateWorth(id, Money(worthNow * 100), today)
        }
        holding("Mutual fund or SIP", "Sample index fund", 3_00_000, 3_42_000)
        holding("Fixed deposit", "Sample FD", 2_00_000, 2_08_500)
        holding("Gold or silver", "Sample gold", 80_000, 91_000)
        c.repo.putSetting(Settings.ONBOARDED, "1")
        c.repo.putSetting("shots_seeded", "1")
    }

    private fun shot(name: String, route: String) {
        rule.setContent { TrackitTheme { TrackitNav(c, route) } }
        rule.waitForIdle()
        Thread.sleep(2_500)
        rule.waitForIdle()
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("mkdir -p /sdcard/Download/trackit-shots").close()
        Thread.sleep(300)
        ui.executeShellCommand("screencap -p /sdcard/Download/trackit-shots/$name.png").close()
        Thread.sleep(1_500)
    }

    @Test fun home() = shot("01-home", Routes.HOME)
    @Test fun spends() = shot("02-spends", Routes.SPENDS)
    @Test fun wealth() = shot("03-wealth", Routes.WEALTH)
    @Test fun plan() = shot("04-plan", Routes.PLAN)
    @Test fun growth() = shot("05-growth", Routes.GROWTH)
    @Test fun report() = shot("06-report", Routes.report(YearMonth.from(c.clock.today()).toString()))
    @Test fun settings() = shot("07-settings", Routes.SETTINGS)
    @Test fun backup() = shot("08-backup", Routes.BACKUP)
    @Test fun restore() = shot("09-restore", Routes.RESTORE)
    @Test fun export() = shot("10-export", Routes.EXPORT_PDF)
    @Test fun review() = shot("11-review", Routes.REVIEW)
    @Test fun recurring() = shot("12-repeating", Routes.RECURRING)
}
