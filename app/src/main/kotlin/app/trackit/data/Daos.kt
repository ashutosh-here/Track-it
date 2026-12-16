package app.trackit.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Junction
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class TxnWithTags(
    @Embedded val txn: TxnEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(TxnTagEntity::class, parentColumn = "txnId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
)

@Dao
interface TxnDao {
    @Insert fun insert(t: TxnEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertIgnore(t: TxnEntity): Long
    @Update fun update(t: TxnEntity)
    @Query("DELETE FROM txn WHERE id = :id") fun delete(id: Long)
    @Query("SELECT * FROM txn WHERE id = :id") fun get(id: Long): TxnEntity?
    /** R5-8: every payee typed or read so far, most used first, for suggestions while typing. */
    @Query("SELECT payee AS name, COUNT(*) AS n FROM txn WHERE payee != '' GROUP BY payee ORDER BY n DESC LIMIT 3000") fun payeeCounts(): List<PayeeCount>

    @Transaction
    @Query("SELECT * FROM txn WHERE id = :id")
    fun getWithTags(id: Long): TxnWithTags?

    @Transaction
    @Query("SELECT * FROM txn WHERE atMillis >= :from AND atMillis < :to ORDER BY atMillis DESC, id DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TxnWithTags>>

    @Query("SELECT * FROM txn WHERE atMillis >= :from AND atMillis < :to")
    fun range(from: Long, to: Long): List<TxnEntity>

    @Transaction
    @Query("SELECT * FROM txn ORDER BY atMillis DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TxnWithTags>>

    @Transaction
    @Query("SELECT * FROM txn ORDER BY atMillis DESC, id DESC")
    fun allWithTags(): List<TxnWithTags>

    @Query("SELECT importKey FROM txn WHERE importKey IS NOT NULL")
    fun importKeys(): List<String>

    @Query("SELECT * FROM txn WHERE amountPaise = :amount AND atMillis BETWEEN :from AND :to")
    fun withAmount(amount: Long, from: Long, to: Long): List<TxnEntity>

    /** Search over payee, note, category and tag names, or an amount in rupees (R2-16). */
    @Query(
        """SELECT DISTINCT t.* FROM txn t
        LEFT JOIN category c ON c.id = t.categoryId
        LEFT JOIN txn_tag tt ON tt.txnId = t.id
        LEFT JOIN tag g ON g.id = tt.tagId
        WHERE t.payee LIKE :like OR t.note LIKE :like OR c.name LIKE :like OR g.name LIKE :like
           OR (:paise > 0 AND t.amountPaise >= :paise AND t.amountPaise < :paise + 100)
        ORDER BY t.atMillis DESC LIMIT :limit"""
    )
    fun search(like: String, paise: Long, limit: Int): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE accountId = :accountId AND atMillis > :after")
    fun forAccountAfter(accountId: Long, after: Long): List<TxnEntity>

    @Query("SELECT * FROM txn WHERE toAccountId = :accountId AND atMillis > :after")
    fun toAccountAfter(accountId: Long, after: Long): List<TxnEntity>

    @Query("UPDATE txn SET accountId = :to WHERE accountId = :from") fun moveAccount(from: Long, to: Long)
    @Query("UPDATE txn SET toAccountId = :to WHERE toAccountId = :from") fun moveToAccount(from: Long, to: Long)
    @Query("UPDATE txn SET categoryId = :misc WHERE categoryId IS NULL AND type IN ('EXPENSE', 'INCOME', 'REFUND')") fun fillCategory(misc: Long)

    @Query("SELECT * FROM txn WHERE recurringId = :rid AND recurringDue = :due LIMIT 1")
    fun forDue(rid: Long, due: String): TxnEntity?

    @Query("SELECT COUNT(*) FROM txn") fun count(): Int
    @Query("SELECT COUNT(*) FROM txn") fun observeCount(): Flow<Int>

    @Query("SELECT MIN(atMillis) FROM txn") fun firstAt(): Long?

    @Query("SELECT * FROM txn WHERE recurringId = :rid ORDER BY atMillis DESC")
    fun forRecurring(rid: Long): List<TxnEntity>

    @Query("SELECT recurringDue FROM txn WHERE recurringId = :rid AND recurringDue IS NOT NULL")
    fun postedDues(rid: Long): List<String>

    @Query("UPDATE txn SET categoryId = NULL WHERE categoryId = :categoryId")
    fun clearCategory(categoryId: Long)

    @Query("DELETE FROM txn_tag WHERE txnId = :txnId") fun clearTags(txnId: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertTags(tags: List<TxnTagEntity>)

    @Transaction
    fun setTags(txnId: Long, tagIds: Collection<Long>) {
        clearTags(txnId)
        insertTags(tagIds.map { TxnTagEntity(txnId, it) })
    }

    @Query("SELECT * FROM txn_tag") fun allTxnTags(): List<TxnTagEntity>
    @Query("SELECT * FROM txn") fun all(): List<TxnEntity>
    @Query("SELECT accountId FROM txn WHERE accountId IS NOT NULL AND type = 'EXPENSE' ORDER BY atMillis DESC LIMIT 1") fun lastSpendAccount(): Long?
    @Query("SELECT accountId FROM txn WHERE accountId IS NOT NULL AND type = 'INCOME' ORDER BY atMillis DESC") fun incomeAccounts(): List<Long>
    @Query("SELECT accountId FROM txn WHERE accountId IS NOT NULL GROUP BY accountId ORDER BY COUNT(*) DESC") fun accountsByUse(): List<Long>
    @Query("SELECT categoryId FROM txn WHERE categoryId IS NOT NULL AND atMillis >= :since GROUP BY categoryId ORDER BY COUNT(*) DESC") fun categoriesByUse(since: Long): List<Long>
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM category WHERE archived = 0 ORDER BY sort, name") fun observeAll(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM category ORDER BY sort, name") fun all(): List<CategoryEntity>
    @Query("SELECT * FROM category WHERE id = :id") fun get(id: Long): CategoryEntity?
    @Insert fun insert(c: CategoryEntity): Long
    @Update fun update(c: CategoryEntity)
    @Query("DELETE FROM category WHERE id = :id") fun delete(id: Long)
    @Query("SELECT COALESCE(MAX(sort), 0) FROM category") fun maxSort(): Int
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tag ORDER BY name COLLATE NOCASE") fun observeAll(): Flow<List<TagEntity>>
    @Query("SELECT * FROM tag ORDER BY name COLLATE NOCASE") fun all(): List<TagEntity>
    @Query("SELECT * FROM tag WHERE id = :id") fun get(id: Long): TagEntity?
    @Insert fun insert(t: TagEntity): Long
    @Update fun update(t: TagEntity)
    @Query("DELETE FROM tag WHERE id = :id") fun delete(id: Long)

    @Query("SELECT * FROM tag_suggestion") fun observeSuggestions(): Flow<List<TagSuggestionEntity>>
    @Query("SELECT * FROM tag_suggestion") fun suggestions(): List<TagSuggestionEntity>
    @Query("DELETE FROM tag_suggestion WHERE tagId = :tagId") fun clearSuggestions(tagId: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertSuggestions(s: List<TagSuggestionEntity>)
    @Query("SELECT * FROM txn_tag") fun observeTxnTags(): Flow<List<TxnTagEntity>>

    @Transaction
    fun setSuggestions(tagId: Long, categoryIds: Collection<Long>) {
        clearSuggestions(tagId)
        insertSuggestions(categoryIds.map { TagSuggestionEntity(tagId, it) })
    }
}

@Dao
interface PayeeRuleDao {
    @Query("SELECT * FROM payee_rule WHERE matchKind = :kind AND matchKey = :key") fun get(kind: String, key: String): PayeeRuleEntity?
    @Upsert fun upsert(rules: List<PayeeRuleEntity>)
    @Query("SELECT * FROM payee_rule") fun all(): List<PayeeRuleEntity>
    @Query("SELECT * FROM payee_rule ORDER BY updatedAt DESC") fun observeAll(): Flow<List<PayeeRuleEntity>>
    @Query("SELECT COUNT(*) FROM payee_rule") fun count(): Int
    @Query("DELETE FROM payee_rule WHERE categoryId = :categoryId") fun deleteForCategory(categoryId: Long)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM plan_month ORDER BY month") fun observeAll(): Flow<List<PlanMonthEntity>>
    @Query("SELECT * FROM plan_month ORDER BY month") fun all(): List<PlanMonthEntity>
    @Upsert fun upsert(p: PlanMonthEntity)
}

@Dao
interface SettingDao {
    @Query("SELECT value FROM setting WHERE `key` = :key") fun get(key: String): String?
    @Query("SELECT * FROM setting") fun observeAll(): Flow<List<SettingEntity>>
    @Query("SELECT * FROM setting") fun all(): List<SettingEntity>
    @Upsert fun put(s: SettingEntity)
    @Query("DELETE FROM setting WHERE `key` = :key") fun remove(key: String)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM account WHERE archived = 0 ORDER BY name") fun observeAll(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM account ORDER BY name") fun all(): List<AccountEntity>
    @Query("SELECT * FROM account WHERE id = :id") fun get(id: Long): AccountEntity?
    @Insert fun insert(a: AccountEntity): Long
    @Update fun update(a: AccountEntity)
    @Query("DELETE FROM account WHERE id = :id") fun delete(id: Long)
}

data class RecurringWithTags(
    @Embedded val rule: RecurringEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(RecurringTagEntity::class, parentColumn = "recurringId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
)

@Dao
interface RecurringDao {
    @Transaction @Query("SELECT * FROM recurring ORDER BY dayOfMonth, name") fun observeAll(): Flow<List<RecurringWithTags>>
    @Transaction @Query("SELECT * FROM recurring ORDER BY dayOfMonth, name") fun all(): List<RecurringWithTags>
    @Transaction @Query("SELECT * FROM recurring WHERE id = :id") fun get(id: Long): RecurringWithTags?
    @Insert fun insert(r: RecurringEntity): Long
    @Update fun update(r: RecurringEntity)
    @Query("DELETE FROM recurring WHERE id = :id") fun delete(id: Long)
    @Query("UPDATE recurring SET accountId = :to WHERE accountId = :from") fun moveAccount(from: Long, to: Long)
    @Query("DELETE FROM recurring_tag WHERE recurringId = :id") fun clearTags(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertTags(t: List<RecurringTagEntity>)

    @Transaction
    fun setTags(id: Long, tagIds: Collection<Long>) {
        clearTags(id)
        insertTags(tagIds.map { RecurringTagEntity(id, it) })
    }

    @Query("SELECT * FROM recurring_tag") fun allTags(): List<RecurringTagEntity>
}

@Dao
interface SmsDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insert(r: SmsRecordEntity): Long
    @Update fun update(r: SmsRecordEntity)
    @Query("SELECT * FROM sms_record WHERE id = :id") fun get(id: Long): SmsRecordEntity?
    @Query("SELECT * FROM sms_record WHERE status = 'PENDING' ORDER BY receivedAt DESC") fun observePending(): Flow<List<SmsRecordEntity>>
    @Query("SELECT * FROM sms_record WHERE status = 'PENDING' ORDER BY receivedAt DESC") fun pending(): List<SmsRecordEntity>
    @Query("SELECT COUNT(*) FROM sms_record WHERE bodyHash = :hash") fun exists(hash: String): Int
    @Query("SELECT * FROM sms_record WHERE bodyHash = :hash") fun byHash(hash: String): SmsRecordEntity?
    @Query("DELETE FROM sms_record WHERE id = :id") fun deleteRecord(id: Long)
    @Query("SELECT MAX(receivedAt) FROM sms_record") fun lastReceived(): Long?
    @Query("SELECT * FROM sms_record") fun all(): List<SmsRecordEntity>
    @Query("SELECT COUNT(*) FROM sms_record WHERE status = 'PENDING'") fun observePendingCount(): Flow<Int>
    @Query("SELECT * FROM sms_record WHERE status = 'PENDING' AND amountPaise = :amount AND receivedAt BETWEEN :from AND :to")
    fun pendingWithAmount(amount: Long, from: Long, to: Long): List<SmsRecordEntity>
    @Query("SELECT * FROM sms_record WHERE txnId = :txnId") fun forTxn(txnId: Long): List<SmsRecordEntity>
    /** R8-4: when messages with these exact words were read before. */
    @Query("SELECT receivedAt FROM sms_record WHERE sender = :sender AND body = :body AND status != 'IGNORED'") fun sameBody(sender: String, body: String): List<Long>
    /** R8-4: messages read for this amount in a time window, whatever became of them. */
    @Query("SELECT * FROM sms_record WHERE amountPaise = :amount AND receivedAt BETWEEN :from AND :to AND status != 'IGNORED'")
    fun withAmount(amount: Long, from: Long, to: Long): List<SmsRecordEntity>
    @Query("UPDATE sms_record SET suggestedTransferAccountId = :to WHERE suggestedTransferAccountId = :from") fun moveAccount(from: Long, to: Long)
    @Query("UPDATE sms_record SET suggestedTransferAccountId = NULL WHERE suggestedTransferAccountId = :id") fun clearAccount(id: Long)
    @Query("SELECT COUNT(*) FROM sms_record s JOIN txn t ON s.txnId = t.id WHERE t.source = 'IMPORT'") fun observeImportedCount(): Flow<Int>
    @Query("SELECT * FROM sms_record WHERE status = 'PENDING' AND linkType IS NOT NULL AND linkSure = 0 ORDER BY receivedAt DESC")
    fun observeQuestions(): Flow<List<SmsRecordEntity>>
}

@Dao
interface LinkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun put(r: LinkRuleEntity)
    @Query("SELECT * FROM link_rule WHERE kind = :kind AND fromKey = :from AND toKey = :to") fun get(kind: String, from: String, to: String): LinkRuleEntity?
    @Query("SELECT * FROM link_rule ORDER BY updatedAt DESC") fun observeAll(): Flow<List<LinkRuleEntity>>
    @Query("DELETE FROM link_rule WHERE kind = :kind AND fromKey = :from AND toKey = :to") fun delete(kind: String, from: String, to: String)
}

@Dao
interface WealthDao {
    @Query("SELECT * FROM asset_type ORDER BY `group`, name") fun observeTypes(): Flow<List<AssetTypeEntity>>
    @Query("SELECT * FROM asset_type ORDER BY `group`, name") fun types(): List<AssetTypeEntity>
    @Query("SELECT * FROM asset_type WHERE id = :id") fun type(id: Long): AssetTypeEntity?
    @Insert fun insertType(t: AssetTypeEntity): Long
    @Update fun updateType(t: AssetTypeEntity)
    @Query("DELETE FROM asset_type WHERE id = :id AND builtin = 0") fun deleteType(id: Long)

    @Query("SELECT * FROM holding WHERE archived = 0 ORDER BY name") fun observeHoldings(): Flow<List<HoldingEntity>>
    @Query("SELECT * FROM holding ORDER BY name") fun holdings(): List<HoldingEntity>
    @Query("SELECT * FROM holding WHERE id = :id") fun holding(id: Long): HoldingEntity?
    @Insert fun insertHolding(h: HoldingEntity): Long
    @Update fun updateHolding(h: HoldingEntity)
    @Query("DELETE FROM holding WHERE id = :id") fun deleteHolding(id: Long)
    @Query("SELECT COUNT(*) FROM holding WHERE assetTypeId = :typeId") fun holdingsOfType(typeId: Long): Int

    @Query("SELECT * FROM holding_value ORDER BY date") fun observeValues(): Flow<List<HoldingValueEntity>>
    @Query("SELECT * FROM holding_value ORDER BY date") fun values(): List<HoldingValueEntity>
    @Query("SELECT * FROM holding_value WHERE holdingId = :id ORDER BY date") fun valuesFor(id: Long): List<HoldingValueEntity>
    @Upsert fun putValue(v: HoldingValueEntity)

    @Query("SELECT * FROM wealth_posting ORDER BY due") fun postings(): List<WealthPostingEntity>
    @Query("SELECT * FROM wealth_posting ORDER BY due") fun observePostings(): Flow<List<WealthPostingEntity>>
    @Query("SELECT due FROM wealth_posting WHERE recurringId = :id") fun postingDues(id: Long): List<String>
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE) fun insertPosting(p: WealthPostingEntity): Long
}

@Dao
interface SnapshotDao {
    @Upsert fun put(s: NetWorthSnapshotEntity)
    @Query("SELECT * FROM networth_snapshot ORDER BY date") fun all(): List<NetWorthSnapshotEntity>
    @Query("SELECT * FROM networth_snapshot ORDER BY date") fun observeAll(): Flow<List<NetWorthSnapshotEntity>>
    @Query("DELETE FROM networth_snapshot WHERE date < :date") fun deleteBefore(date: String)
}

/** R5-8: a payee and how often it was used. */
data class PayeeCount(val name: String, val n: Int)

/** R10-6..R10-11: goals and what each has set aside. */
@Dao
interface GoalDao {
    @Query("SELECT * FROM goal ORDER BY createdAt, id") fun all(): List<GoalEntity>
    @Query("SELECT * FROM goal ORDER BY createdAt, id") fun observeAll(): Flow<List<GoalEntity>>
    @Query("SELECT * FROM goal WHERE id = :id") fun get(id: Long): GoalEntity?
    @Insert fun insert(g: GoalEntity): Long
    @Update fun update(g: GoalEntity)
    @Query("DELETE FROM goal WHERE id = :id") fun delete(id: Long)
    @Query("SELECT * FROM goal_step ORDER BY date, id") fun steps(): List<GoalStepEntity>
    @Query("SELECT * FROM goal_step ORDER BY date, id") fun observeSteps(): Flow<List<GoalStepEntity>>
    @Query("SELECT * FROM goal_step WHERE goalId = :goalId ORDER BY date, id") fun stepsOf(goalId: Long): List<GoalStepEntity>
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE) fun addStep(s: GoalStepEntity): Long
    @Query("DELETE FROM goal_step WHERE goalId = :goalId") fun deleteSteps(goalId: Long)

    // R13-1, R13-3, R13-4
    @Query("SELECT * FROM goal_source ORDER BY goalId, id") fun sources(): List<GoalSourceEntity>
    @Query("SELECT * FROM goal_source ORDER BY goalId, id") fun observeSources(): Flow<List<GoalSourceEntity>>
    @Query("SELECT * FROM goal_source WHERE goalId = :goalId ORDER BY id") fun sourcesOf(goalId: Long): List<GoalSourceEntity>
    @Insert fun addSource(s: GoalSourceEntity): Long
    @Update fun updateSource(s: GoalSourceEntity)
    @Query("DELETE FROM goal_source WHERE id = :id") fun deleteSource(id: Long)
    @Query("SELECT * FROM goal_line ORDER BY goalId, id") fun lines(): List<GoalLineEntity>
    @Query("SELECT * FROM goal_line ORDER BY goalId, id") fun observeLines(): Flow<List<GoalLineEntity>>
    @Query("SELECT * FROM goal_line WHERE goalId = :goalId ORDER BY id") fun linesOf(goalId: Long): List<GoalLineEntity>
    @Insert fun addLine(l: GoalLineEntity): Long
    @Update fun updateLine(l: GoalLineEntity)
    @Query("DELETE FROM goal_line WHERE id = :id") fun deleteLine(id: Long)
    @Query("SELECT * FROM goal_spend") fun spends(): List<GoalSpendEntity>
    @Query("SELECT * FROM goal_spend") fun observeSpends(): Flow<List<GoalSpendEntity>>
    @Query("SELECT * FROM goal_spend WHERE goalId = :goalId") fun spendsOf(goalId: Long): List<GoalSpendEntity>
    @Query("SELECT * FROM goal_spend WHERE txnId = :txnId") fun spendOfTxn(txnId: Long): List<GoalSpendEntity>
    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE) fun link(s: GoalSpendEntity)
    @Query("DELETE FROM goal_spend WHERE txnId = :txnId") fun unlinkTxn(txnId: Long)
    @Query("DELETE FROM goal_spend WHERE goalId = :goalId AND txnId = :txnId") fun unlink(goalId: Long, txnId: Long)
    @Query("DELETE FROM goal_source WHERE goalId = :goalId") fun deleteSourcesOf(goalId: Long)
    @Query("DELETE FROM goal_line WHERE goalId = :goalId") fun deleteLinesOf(goalId: Long)
    @Query("DELETE FROM goal_spend WHERE goalId = :goalId") fun deleteSpendsOf(goalId: Long)
    /** A deleted set-aside line's steps stay, but no longer count as posted for a later line with the same id. */
    @Query("UPDATE goal_step SET lineId = NULL WHERE lineId = :lineId") fun clearLine(lineId: Long)
    @Query("UPDATE goal_step SET holding = :nh, sourceId = :ns WHERE goalId = :goalId AND holding = :oh AND sourceId = :os")
    fun moveSteps(goalId: Long, oh: Boolean, os: Long, nh: Boolean, ns: Long?)
    @Query("UPDATE goal_step SET holding = :nh, sourceId = :ns WHERE goalId = :goalId AND sourceId IS NULL")
    fun placeUnplaced(goalId: Long, nh: Boolean, ns: Long)
}
