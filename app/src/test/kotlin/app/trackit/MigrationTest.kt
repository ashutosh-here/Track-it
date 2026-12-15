package app.trackit

import android.app.Application
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.trackit.data.TrackitDb
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The round 2 upgrade keeps every row of a version 2 database (the one on phones running 0.1.39). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MigrationTest {
    private val name = "migration-test"

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TrackitDb::class.java)

    @Test fun twoToThreeKeepsData() {
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO account (id, name, bank, kind, last4, includeInNetWorth, archived) VALUES (1, 'SBI 6630', 'SBI', 'BANK', '6630', 1, 0)")
            execSQL("INSERT INTO category (id, name, color, kind, budgetMode, sort, archived) VALUES (1, 'Rent', 0, 'SPEND', 'FIXED', 0, 0)")
            execSQL(
                "INSERT INTO txn (id, type, amountPaise, atMillis, payee, accountId, categoryId, note, countsInCap, source, autoCategorised, createdAt, updatedAt) " +
                    "VALUES (1, 'EXPENSE', 2200000, 1, 'Green Leaf', 1, 1, '', 1, 'MANUAL', 0, 0, 0)",
            )
            close()
        }
        // Room checks the upgraded tables against version 3 exactly.
        helper.runMigrationsAndValidate(name, 3, true, TrackitDb.MIGRATION_2_3).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(), TrackitDb::class.java, name)
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6).allowMainThreadQueries().build()
        try {
            assertEquals("Green Leaf", db.txns().all().single().payee)
            assertEquals("", db.categories().all().single().icon)
            assertEquals(false, db.accounts().all().single().emergency)
            assertEquals(0, db.snapshots().all().size)
        } finally {
            db.close()
        }
    }

    /** Round 3 adds account aliases and repeat units; every row of a version 3 database (0.1.51) stays. */
    @Test fun threeToFourKeepsData() {
        val n = "migration-test-34"
        helper.createDatabase(n, 3).apply {
            execSQL("INSERT INTO account (id, name, bank, kind, last4, includeInNetWorth, archived, emergency) VALUES (1, 'Rent account', 'Kotak', 'BANK', '1188', 1, 0, 1)")
            execSQL(
                "INSERT INTO txn (id, type, amountPaise, atMillis, payee, accountId, note, countsInCap, source, autoCategorised, createdAt, updatedAt) " +
                    "VALUES (1, 'EXPENSE', 2200000, 1, 'Green Leaf', 1, '', 1, 'MANUAL', 0, 0, 0)",
            )
            close()
        }
        helper.runMigrationsAndValidate(n, 4, true, TrackitDb.MIGRATION_3_4).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(), TrackitDb::class.java, n)
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6).allowMainThreadQueries().build()
        try {
            assertEquals("Green Leaf", db.txns().all().single().payee)
            val a = db.accounts().all().single()
            assertEquals("Rent account", a.name)
            assertEquals(true, a.emergency)
            assertEquals("", a.aliasKeys)
            assertEquals(null, a.origName)
        } finally {
            db.close()
        }
    }

    /** R7-9i: round 7 adds tenure, maturity, paid from and emergency amounts; every row of a version 4 database (0.1.84) stays. */
    @Test fun fourToFiveKeepsDataAndSetsPayrollToSalary() {
        val n = "migration-test-45"
        helper.createDatabase(n, 4).apply {
            execSQL("INSERT INTO account (id, name, bank, kind, last4, includeInNetWorth, archived, emergency, aliasKeys) VALUES (1, 'Salary account', 'Sample Bank', 'BANK', '1111', 1, 0, 1, '')")
            execSQL("INSERT INTO asset_type (id, name, `group`, builtin, fields) VALUES (1, 'EPF and VPF', 'RETIREMENT', 1, ''), (2, 'Mutual fund or SIP', 'MARKET', 1, 'units')")
            execSQL("INSERT INTO holding (id, assetTypeId, name, investedPaise, reachable, notes, archived, createdAt) VALUES (1, 1, 'Sample EPF', 10000000, 0, '', 0, 0), (2, 2, 'Sample index fund', 5000000, 0, '', 0, 0)")
            execSQL("INSERT INTO recurring (id, name, kind, amountPaise, accountId, holdingId, everyMonths, dayOfMonth, startDate, autoPost, paused, note, matchText, unit, step) VALUES (1, 'EPF', 'INVESTMENT', 360000, 1, 1, 1, 1, '2026-01-01', 1, 0, '', '', 'MONTH', 1), (2, 'SIP', 'INVESTMENT', 500000, 1, 2, 1, 5, '2026-01-05', 1, 0, '', '', 'MONTH', 1)")
            close()
        }
        helper.runMigrationsAndValidate(n, 5, true, TrackitDb.MIGRATION_4_5).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(), TrackitDb::class.java, n)
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6).allowMainThreadQueries().build()
        try {
            assertEquals(2, db.wealth().holdings().size)
            val h = db.wealth().holding(1)!!
            assertEquals("NONE", h.atMaturity)
            assertEquals(null, h.tenureMonths)
            val rec = db.recurring().all().map { it.rule }.associateBy { it.id }
            assertEquals("SALARY", rec[1]!!.paidFrom)
            assertEquals("BANK", rec[2]!!.paidFrom)
            assertEquals(null, db.accounts().all().single().emergencyPaise)
            assertEquals(0, db.wealth().postings().size)
        } finally {
            db.close()
        }
    }

    /** R10-11c: round 10 adds goals; every row of a version 5 database (0.1.93) stays and there are no goals yet. */
    @Test fun fiveToSixKeepsDataAndAddsGoals() {
        val n = "migration-test-56"
        helper.createDatabase(n, 5).apply {
            execSQL("INSERT INTO account (id, name, bank, kind, last4, includeInNetWorth, archived, emergency, aliasKeys) VALUES (1, 'Salary account', 'Sample Bank', 'BANK', '6630', 1, 0, 1, '')")
            execSQL("INSERT INTO setting (`key`, value) VALUES ('emergency_months', '6')")
            close()
        }
        helper.runMigrationsAndValidate(n, 6, true, TrackitDb.MIGRATION_5_6).close()
        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext<Application>(), TrackitDb::class.java, n)
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6).allowMainThreadQueries().build()
        try {
            assertEquals("Salary account", db.accounts().all().single().name)
            assertEquals(0, db.goals().all().size)
            val id = db.goals().insert(app.trackit.data.GoalEntity(name = "Sample goal", targetPaise = 5_000_000, sourceId = 1))
            db.goals().addStep(app.trackit.data.GoalStepEntity(goalId = id, date = "2026-12-15", amountPaise = 1_000_000, kind = "START"))
            assertEquals(1, db.goals().steps().size)
            db.goals().delete(id)
            assertEquals(0, db.goals().steps().size)
        } finally {
            db.close()
        }
    }
}
