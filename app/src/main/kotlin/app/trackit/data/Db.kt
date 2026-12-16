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
        NetWorthSnapshotEntity::class, WealthPostingEntity::class, GoalEntity::class, GoalStepEntity::class,
        GoalSourceEntity::class, GoalLineEntity::class, GoalSpendEntity::class,
    ],
    version = 7,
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
    abstract fun goals(): GoalDao

    companion object {
        /**
         * Round 13 (R13-1, R13-3, R13-4, R13-6): goals take parts of several places, set aside on several lines, and
         * can be used. Only adds; nothing is dropped. [MIGRATION_6_7_DATA] moves each goal's single place and
         * repeating amount into the new tables; it also runs after restoring an older backup (R13-8a).
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `txn` ADD COLUMN `goalCoverPaise` INTEGER")
                db.execSQL("ALTER TABLE `holding` ADD COLUMN `expectBp` INTEGER")
                db.execSQL("ALTER TABLE `goal` ADD COLUMN `usedAt` INTEGER")
                db.execSQL("ALTER TABLE `goal` ADD COLUMN `usedSavedPaise` INTEGER")
                db.execSQL("ALTER TABLE `goal_step` ADD COLUMN `holding` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `goal_step` ADD COLUMN `sourceId` INTEGER")
                db.execSQL("ALTER TABLE `goal_step` ADD COLUMN `lineId` INTEGER")
                db.execSQL("DROP INDEX IF EXISTS `index_goal_step_goalId_due`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_goal_step_goalId_lineId_due` ON `goal_step` (`goalId`, `lineId`, `due`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_source` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `holding` INTEGER NOT NULL, `sourceId` INTEGER NOT NULL, `percentBp` INTEGER, FOREIGN KEY(`goalId`) REFERENCES `goal`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_source_goalId` ON `goal_source` (`goalId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_line` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `amountPaise` INTEGER NOT NULL, `unit` TEXT NOT NULL, `step` INTEGER NOT NULL, `dayOfMonth` INTEGER NOT NULL, `startDate` TEXT, `fromSalary` INTEGER NOT NULL, `holding` INTEGER NOT NULL, `sourceId` INTEGER, FOREIGN KEY(`goalId`) REFERENCES `goal`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_line_goalId` ON `goal_line` (`goalId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_spend` (`goalId` INTEGER NOT NULL, `txnId` INTEGER NOT NULL, PRIMARY KEY(`goalId`, `txnId`), FOREIGN KEY(`goalId`) REFERENCES `goal`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`txnId`) REFERENCES `txn`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_spend_txnId` ON `goal_spend` (`txnId`)")
                MIGRATION_6_7_DATA.forEach(db::execSQL)
            }
        }

        /** Moves round 10 goals into the round 13 tables. Safe to run twice: it only fills what is missing. */
        val MIGRATION_6_7_DATA = listOf(
            // The one place a goal sat in becomes its first source.
            "INSERT INTO `goal_source` (`goalId`, `holding`, `sourceId`, `percentBp`) SELECT g.`id`, g.`holding`, g.`sourceId`, NULL FROM `goal` g " +
                "WHERE g.`sourceId` IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `goal_source` s WHERE s.`goalId` = g.`id`)",
            // What it set aside sat in that place.
            "UPDATE `goal_step` SET `holding` = (SELECT g.`holding` FROM `goal` g WHERE g.`id` = `goal_step`.`goalId`), " +
                "`sourceId` = (SELECT g.`sourceId` FROM `goal` g WHERE g.`id` = `goal_step`.`goalId`) WHERE `sourceId` IS NULL AND `lineId` IS NULL",
            // Its repeating amount becomes its first set-aside line, from the same place.
            "INSERT INTO `goal_line` (`goalId`, `amountPaise`, `unit`, `step`, `dayOfMonth`, `startDate`, `fromSalary`, `holding`, `sourceId`) " +
                "SELECT g.`id`, g.`repeatPaise`, g.`unit`, g.`step`, g.`dayOfMonth`, g.`startDate`, 0, g.`holding`, g.`sourceId` FROM `goal` g " +
                "WHERE g.`repeatPaise` > 0 AND NOT EXISTS (SELECT 1 FROM `goal_line` l WHERE l.`goalId` = g.`id`)",
            // Steps that line already posted keep counting, once.
            "UPDATE `goal_step` SET `lineId` = (SELECT MIN(l.`id`) FROM `goal_line` l WHERE l.`goalId` = `goal_step`.`goalId`) WHERE `kind` = 'REPEAT' AND `lineId` IS NULL",
        )

        /** Round 10 (R10-6..R10-11): goals. Only adds; nothing is dropped. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `targetPaise` INTEGER NOT NULL, `targetDate` TEXT, `holding` INTEGER NOT NULL, `sourceId` INTEGER, `repeatPaise` INTEGER, `unit` TEXT NOT NULL, `step` INTEGER NOT NULL, `dayOfMonth` INTEGER NOT NULL, `startDate` TEXT, `remind` INTEGER NOT NULL, `remindDay` INTEGER, `reachedTold` INTEGER NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `goal_step` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER NOT NULL, `date` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, `kind` TEXT NOT NULL, `due` TEXT, FOREIGN KEY(`goalId`) REFERENCES `goal`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_goal_step_goalId_due` ON `goal_step` (`goalId`, `due`)")
            }
        }

        /** Round 7 (R7-2..R7-7, R7-14, R7-17). Only adds; nothing is dropped. */
        /** Payroll items (EPF, VPF, NPS) start as cut from salary (R7-7). Used on update and on restoring an older backup. */
        const val MIGRATION_4_5_PAYROLL = "UPDATE `recurring` SET `paidFrom` = 'SALARY' WHERE `kind` = 'INVESTMENT' AND `holdingId` IN (SELECT h.`id` FROM `holding` h JOIN `asset_type` t ON t.`id` = h.`assetTypeId` WHERE lower(t.`name`) LIKE '%epf%' OR lower(t.`name`) LIKE '%vpf%' OR lower(t.`name`) LIKE '%nps%' OR lower(t.`name`) LIKE '%provident%')"

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `account` ADD COLUMN `emergencyPaise` INTEGER")
                db.execSQL("ALTER TABLE `recurring` ADD COLUMN `paidFrom` TEXT NOT NULL DEFAULT 'BANK'")
                for (c in listOf("`startDate` TEXT", "`tenureMonths` INTEGER", "`atMaturity` TEXT NOT NULL DEFAULT 'NONE'", "`reinvestMonths` INTEGER",
                    "`maturityAccountId` INTEGER", "`liquidityDays` INTEGER", "`emergencyPaise` INTEGER", "`maturedThrough` TEXT")) {
                    db.execSQL("ALTER TABLE `holding` ADD COLUMN $c")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS `wealth_posting` (`recurringId` INTEGER NOT NULL, `due` TEXT NOT NULL, `holdingId` INTEGER, `amountPaise` INTEGER NOT NULL, `fromSalary` INTEGER NOT NULL, PRIMARY KEY(`recurringId`, `due`))")
                // Payroll items already saved start as cut from salary (R7-7); the owner can switch any of them.
                db.execSQL(MIGRATION_4_5_PAYROLL)
            }
        }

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
