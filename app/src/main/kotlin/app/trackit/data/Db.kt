package app.trackit.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class, CategoryEntity::class, TagEntity::class, TagSuggestionEntity::class,
        TxnEntity::class, TxnTagEntity::class, SmsRecordEntity::class, PayeeRuleEntity::class,
        PlanMonthEntity::class, RecurringEntity::class, RecurringTagEntity::class,
        AssetTypeEntity::class, HoldingEntity::class, HoldingValueEntity::class, SettingEntity::class, LinkRuleEntity::class,
        NetWorthSnapshotEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class TrackitDb : RoomDatabase() {
    abstract fun txns(): TxnDao
    abstract fun categories(): CategoryDao
    abstract fun tags(): TagDao
    abstract fun payeeRules(): PayeeRuleDao
    abstract fun plans(): PlanDao
    abstract fun settings(): SettingDao
    abstract fun accounts(): AccountDao
    abstract fun recurring(): RecurringDao
    abstract fun sms(): SmsDao
    abstract fun wealth(): WealthDao
    abstract fun links(): LinkDao
    abstract fun snapshots(): SnapshotDao

    companion object {
        /** Round 3 (R3-6, R3-13, R3-45). Only adds; nothing is dropped. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `account` ADD COLUMN `origName` TEXT")
                db.execSQL("ALTER TABLE `account` ADD COLUMN `aliasKeys` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `recurring` ADD COLUMN `unit` TEXT NOT NULL DEFAULT 'MONTH'")
                db.execSQL("ALTER TABLE `recurring` ADD COLUMN `step` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `recurring` ADD COLUMN `timeMinutes` INTEGER")
                db.execSQL("ALTER TABLE `recurring` ADD COLUMN `toAccountId` INTEGER")
            }
        }

        /** Round 2 (R2-6, R2-7, R2-8, R2-14, R2-20). Only adds; nothing is dropped. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `category` ADD COLUMN `icon` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `account` ADD COLUMN `emergency` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `account` ADD COLUMN `balanceSource` TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS `networth_snapshot` (`date` TEXT NOT NULL, `paise` INTEGER NOT NULL, PRIMARY KEY(`date`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_txn_accountId_amountPaise_atMillis` ON `txn` (`accountId`, `amountPaise`, `atMillis`)")
            }
        }
    }
}
