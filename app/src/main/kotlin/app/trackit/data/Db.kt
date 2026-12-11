package app.trackit.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class, CategoryEntity::class, TagEntity::class, TagSuggestionEntity::class,
        TxnEntity::class, TxnTagEntity::class, SmsRecordEntity::class, PayeeRuleEntity::class,
        PlanMonthEntity::class, RecurringEntity::class, RecurringTagEntity::class,
        AssetTypeEntity::class, HoldingEntity::class, HoldingValueEntity::class, SettingEntity::class, LinkRuleEntity::class,
    ],
    version = 2,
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
}
