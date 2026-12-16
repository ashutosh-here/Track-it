package app.trackit.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.trackit.core.model.AccountKind
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType

@Entity(tableName = "account")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val bank: String,
    val kind: AccountKind,
    val last4: String?,
    val balancePaise: Long? = null,
    val balanceAt: Long? = null,
    val includeInNetWorth: Boolean = true,
    val archived: Boolean = false,
    /** The user's own UPI ID for this account, so payments to it are transfers (SM-8). */
    val vpa: String? = null,
    /** Counted as emergency money (R2-8). */
    @ColumnInfo(defaultValue = "0") val emergency: Boolean = false,
    /** Where [balancePaise] came from: "SMS" or "HAND" (R2-6). For Cash it is the opening balance set by hand. */
    val balanceSource: String? = null,
    /** The name as read from SMS or the import, kept when the owner gives an alias (R3-6). */
    val origName: String? = null,
    /** Keys of accounts merged into this one ("BANK|KIND|last4;…"), so their SMS still land here (R3-45). */
    @ColumnInfo(defaultValue = "") val aliasKeys: String = "",
    /** How much of the balance counts as emergency money (R7-14); null means all of it when [emergency] is on. */
    val emergencyPaise: Long? = null,
)

@Entity(tableName = "category", indices = [Index("name")])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Long,
    val kind: CategoryKind = CategoryKind.SPEND,
    val budgetMode: BudgetMode = BudgetMode.NONE,
    val budgetPaise: Long? = null,
    val sort: Int = 0,
    val archived: Boolean = false,
    /** A name from the bundled icon set (R2-20); blank means the app picks one from the name. */
    @ColumnInfo(defaultValue = "") val icon: String = "",
)

@Entity(tableName = "tag")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Long,
)

@Entity(
    tableName = "tag_suggestion",
    primaryKeys = ["tagId", "categoryId"],
    foreignKeys = [
        ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("categoryId")],
)
data class TagSuggestionEntity(val tagId: Long, val categoryId: Long)

@Entity(
    tableName = "txn",
    indices = [
        Index("atMillis"), Index("categoryId"), Index("accountId"),
        // The duplicate check looks up same account, same amount, near in time (R2-14).
        Index(value = ["accountId", "amountPaise", "atMillis"]),
        Index(value = ["importKey"], unique = true),
        Index(value = ["recurringId", "recurringDue"], unique = true),
        Index(value = ["smsId"], unique = true),
    ],
)
data class TxnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TxnType,
    val amountPaise: Long,
    val atMillis: Long,
    val payee: String,
    val accountId: Long? = null,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val note: String = "",
    val countsInCap: Boolean = true,
    val source: TxnSource = TxnSource.MANUAL,
    val recurringId: Long? = null,
    /** yyyy-MM-dd of the due date this posting is for. */
    val recurringDue: String? = null,
    val smsId: Long? = null,
    val importKey: String? = null,
    val autoCategorised: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** R13-4g: how much of this spend a used goal paid for; that much is kept out of the monthly plan. */
    val goalCoverPaise: Long? = null,
)

@Entity(
    tableName = "txn_tag",
    primaryKeys = ["txnId", "tagId"],
    foreignKeys = [
        ForeignKey(TxnEntity::class, ["id"], ["txnId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class TxnTagEntity(val txnId: Long, val tagId: Long)

enum class SmsStatus {
    PENDING, CONFIRMED, DISMISSED, IGNORED,

    /** The other half of a pending transfer or card bill; it is confirmed with its pair. */
    PAIRED,
}

@Entity(tableName = "sms_record", indices = [Index(value = ["bodyHash"], unique = true), Index("status")])
data class SmsRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val bodyHash: String,
    val receivedAt: Long,
    val status: SmsStatus,
    val bank: String?,
    val type: TxnType?,
    val amountPaise: Long?,
    val last4: String?,
    val instrument: String?,
    val payee: String?,
    val ref: String?,
    val balancePaise: Long?,
    val suggestedCategoryId: Long? = null,
    val suggestedTagIds: String = "",
    val suggestedRecurringId: Long? = null,
    val suggestedTransferAccountId: Long? = null,
    val txnId: Long? = null,
    /** TRANSFER or CARD_PAYMENT when this message was joined with another (SM-8, SM-11). */
    val linkType: TxnType? = null,
    /** False when the join is only a question for the user (SM-12). */
    val linkSure: Boolean = false,
    /** The other side, when it is another message. */
    val pairSmsId: Long? = null,
    /** The other side, when it is a transaction already saved. */
    val pairTxnId: Long? = null,
    /** "TYPE|categoryId" of that saved transaction before the join, so the join can be undone. */
    val pairPrev: String? = null,
)

/** The user's answer to "is this a move between your accounts?" (SM-12). */
@Entity(tableName = "link_rule", primaryKeys = ["kind", "fromKey", "toKey"])
data class LinkRuleEntity(
    val kind: String,
    val fromKey: String,
    val toKey: String,
    val yes: Boolean,
    val updatedAt: Long,
)

@Entity(tableName = "payee_rule", primaryKeys = ["matchKind", "matchKey"], indices = [Index("categoryId")])
data class PayeeRuleEntity(
    val matchKind: String,
    val matchKey: String,
    val categoryId: Long,
    /** Comma-separated tag ids. */
    val tagIds: String,
    val uses: Int,
    val updatedAt: Long,
)

@Entity(tableName = "plan_month")
data class PlanMonthEntity(
    /** yyyy-MM */
    @PrimaryKey val month: String,
    val incomePaise: Long,
    val capPaise: Long,
    val investPct: Int,
    val spendPct: Int,
    val keepPct: Int,
)

enum class RecurringKind { BILL, SUBSCRIPTION, INVESTMENT, INCOME, TRANSFER }

@Entity(tableName = "recurring")
data class RecurringEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: RecurringKind,
    val amountPaise: Long,
    val categoryId: Long? = null,
    val accountId: Long? = null,
    val holdingId: Long? = null,
    val everyMonths: Int = 1,
    val dayOfMonth: Int,
    /** yyyy-MM-dd */
    val startDate: String,
    val endDate: String? = null,
    val maxCount: Int? = null,
    val riseBp: Int? = null,
    /** 1..12 */
    val riseMonth: Int? = null,
    val autoPost: Boolean = true,
    val paused: Boolean = false,
    val note: String = "",
    /** Lower-case words that identify this item in an SMS (RC-3), e.g. "netflix". */
    val matchText: String = "",
    /** How often (R3-13): DAY, WEEK, MONTH or YEAR, every [step]. MONTH uses [everyMonths]. */
    @ColumnInfo(defaultValue = "MONTH") val unit: String = "MONTH",
    @ColumnInfo(defaultValue = "1") val step: Int = 1,
    /** Minutes after midnight that it is posted at, or null for the start of the day. */
    val timeMinutes: Int? = null,
    /** A repeating transfer's destination (R3-13: repeat works for transfers too). */
    val toAccountId: Long? = null,
    /** For investments (R7-6): BANK takes each payment from [accountId]; SALARY is cut from pay before take-home. */
    @ColumnInfo(defaultValue = "BANK") val paidFrom: String = "BANK",
)

@Entity(
    tableName = "recurring_tag",
    primaryKeys = ["recurringId", "tagId"],
    foreignKeys = [
        ForeignKey(RecurringEntity::class, ["id"], ["recurringId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TagEntity::class, ["id"], ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class RecurringTagEntity(val recurringId: Long, val tagId: Long)

enum class AssetGroup { MARKET, DEPOSITS, RETIREMENT, OTHER }

@Entity(tableName = "asset_type")
data class AssetTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val group: AssetGroup,
    val builtin: Boolean = false,
    /** Which fields the add-asset form shows: "units", "maturity", "rate" (comma-separated). */
    val fields: String = "",
)

@Entity(
    tableName = "holding",
    foreignKeys = [ForeignKey(AssetTypeEntity::class, ["id"], ["assetTypeId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("assetTypeId")],
)
data class HoldingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val assetTypeId: Long,
    val name: String,
    val investedPaise: Long,
    val units: String? = null,
    val maturityDate: String? = null,
    val rateBp: Int? = null,
    val reachable: Boolean = false,
    val notes: String = "",
    val archived: Boolean = false,
    val createdAt: Long = 0,
    /** yyyy-MM-dd the current term started (R7-3). */
    val startDate: String? = null,
    /** Length of each term in months; null with no [maturityDate] means "No end" (R7-2). */
    val tenureMonths: Int? = null,
    /** NONE, REINVEST or TO_ACCOUNT (R7-4). */
    @ColumnInfo(defaultValue = "NONE") val atMaturity: String = "NONE",
    /** Months for each renewal; null means the same tenure again (R7-4a, R7-4b). */
    val reinvestMonths: Int? = null,
    /** The bank a matured amount goes into (R7-4c). */
    val maturityAccountId: Long? = null,
    /** Days to get the money out; null means the type's usual days; -1 is locked (R7-17). */
    val liquidityDays: Int? = null,
    /** How much counts as emergency money (R7-14); null means all of it when [reachable] is on. */
    val emergencyPaise: Long? = null,
    /** The last maturity already handled, yyyy-MM-dd, so it is never done twice (R7-5). */
    val maturedThrough: String? = null,
    /** R13-6: the owner's own expected return a year, in basis points (1000 = 10%). Only for projections. */
    val expectBp: Int? = null,
)

/** One instalment of a repeating investment (R7-6). Instalments cut from salary have no transaction, only this row. */
@Entity(tableName = "wealth_posting", primaryKeys = ["recurringId", "due"])
data class WealthPostingEntity(
    val recurringId: Long,
    /** yyyy-MM-dd */
    val due: String,
    val holdingId: Long?,
    val amountPaise: Long,
    val fromSalary: Boolean,
)

@Entity(
    tableName = "holding_value",
    primaryKeys = ["holdingId", "date"],
    foreignKeys = [ForeignKey(HoldingEntity::class, ["id"], ["holdingId"], onDelete = ForeignKey.CASCADE)],
)
data class HoldingValueEntity(
    val holdingId: Long,
    /** yyyy-MM-dd */
    val date: String,
    val valuePaise: Long,
    /** Money put in on this date (a contribution), so growth can be split from market change (WL-6). */
    val addedPaise: Long = 0,
)

@Entity(tableName = "setting")
data class SettingEntity(@PrimaryKey val key: String, val value: String)

/** Net worth as it stood on a day, recorded each day the app opens (R2-7). */
@Entity(tableName = "networth_snapshot")
data class NetWorthSnapshotEntity(
    /** yyyy-MM-dd */
    @PrimaryKey val date: String,
    val paise: Long,
)


/**
 * R10-6..R10-11: a goal sets aside part of money already held in a bank account, the cash wallet ([holding] false,
 * [sourceId] the account) or a holding ([holding] true). It is an earmark, never a separate pot, so net worth is
 * unchanged. What is set aside is the sum of its [GoalStepEntity] rows. An optional repeating amount follows the same
 * schedule fields as repeating items ([unit], [step], [dayOfMonth], [startDate]).
 */
@Entity(tableName = "goal")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetPaise: Long,
    val targetDate: String? = null,
    val holding: Boolean = false,
    val sourceId: Long? = null,
    val repeatPaise: Long? = null,
    val unit: String = "MONTH",
    val step: Int = 1,
    val dayOfMonth: Int = 1,
    val startDate: String? = null,
    /** Reminders for this goal (R10-9b): on or off, and the day of the month they come. Null day: the repeat day. */
    val remind: Boolean = true,
    val remindDay: Int? = null,
    /** The reached notification was sent; cleared when the goal drops below its target again. */
    val reachedTold: Boolean = false,
    val note: String = "",
    val createdAt: Long = 0,
    /** R13-4: when the goal was marked Used, and what it had set aside then. */
    val usedAt: Long? = null,
    val usedSavedPaise: Long? = null,
)

/** One change to what a goal has set aside: the opening amount, a repeating step on [due], or one by hand. */
@Entity(
    tableName = "goal_step",
    foreignKeys = [ForeignKey(GoalEntity::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["goalId", "lineId", "due"], unique = true)],
)
data class GoalStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val date: String,
    val amountPaise: Long,
    /** START, REPEAT or HAND. */
    val kind: String,
    val due: String? = null,
    /** R13-1: the place this amount is set aside in: a holding ([holding] true) or an account. Null: not tied to one. */
    @ColumnInfo(defaultValue = "0") val holding: Boolean = false,
    val sourceId: Long? = null,
    /** R13-3: the set-aside line that posted it. */
    val lineId: Long? = null,
)

/** R13-1: a place a goal takes money from. [percentBp] makes its part a share of the value; amounts come from steps. */
@Entity(
    tableName = "goal_source",
    foreignKeys = [ForeignKey(GoalEntity::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goalId")],
)
data class GoalSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val holding: Boolean,
    val sourceId: Long,
    val percentBp: Int? = null,
)

/**
 * R13-3: one regular set-aside for a goal: an amount on a schedule, from salary (lands in the salary account) or from a
 * bank or holding. A marker only: no money moves.
 */
@Entity(
    tableName = "goal_line",
    foreignKeys = [ForeignKey(GoalEntity::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goalId")],
)
data class GoalLineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goalId: Long,
    val amountPaise: Long,
    val unit: String = "MONTH",
    val step: Int = 1,
    val dayOfMonth: Int = 1,
    val startDate: String? = null,
    val fromSalary: Boolean = false,
    val holding: Boolean = false,
    val sourceId: Long? = null,
)

/** R13-4: a spend that paid for a used goal. */
@Entity(
    tableName = "goal_spend",
    primaryKeys = ["goalId", "txnId"],
    foreignKeys = [
        ForeignKey(GoalEntity::class, ["id"], ["goalId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TxnEntity::class, ["id"], ["txnId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("txnId")],
)
data class GoalSpendEntity(val goalId: Long, val txnId: Long)
