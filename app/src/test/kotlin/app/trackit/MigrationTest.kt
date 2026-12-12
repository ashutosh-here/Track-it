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
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4).allowMainThreadQueries().build()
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
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4).allowMainThreadQueries().build()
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
}
