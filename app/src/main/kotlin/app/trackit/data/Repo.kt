package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.axio.ImportPlan
import app.trackit.core.categorise.Categoriser
import app.trackit.core.categorise.MatchKind
import app.trackit.core.categorise.PayeeKey
import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.categorise.PayeeRule
import app.trackit.core.categorise.Suggestion
import app.trackit.core.model.AccountKind
import app.trackit.core.model.BudgetMode
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.Palette
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.plan.MonthPlan
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Rise
import app.trackit.core.recurring.Schedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId

/** Clock and time zone, replaceable in tests. */
class Clock(val zone: ZoneId = ZoneId.systemDefault(), val nowMillis: () -> Long = { System.currentTimeMillis() }) {
    fun today(): LocalDate = Instant.ofEpochMilli(nowMillis()).atZone(zone).toLocalDate()
    fun now(): LocalDateTime = Instant.ofEpochMilli(nowMillis()).atZone(zone).toLocalDateTime()
    fun millis(t: LocalDateTime): Long = t.atZone(zone).toInstant().toEpochMilli()
    fun dateTime(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
    fun monthStart(m: YearMonth): Long = millis(m.atDay(1).atStartOfDay())
    fun monthEnd(m: YearMonth): Long = millis(m.plusMonths(1).atDay(1).atStartOfDay())
}

class DuplicateName(what: String) : Exception("A $what with this name already exists.")

/** What a screen sends to save a transaction (TX-1). */
data class TxnDraft(
    val id: Long = 0,
    val type: TxnType,
    val amount: Money,
    val at: LocalDateTime,
    val payee: String,
    val accountId: Long?,
    val toAccountId: Long? = null,
    val categoryId: Long?,
    val tagIds: Set<Long>,
    val note: String,
    val countsInCap: Boolean,
    val source: TxnSource = TxnSource.MANUAL,
    val recurringId: Long? = null,
    val recurringDue: String? = null,
    val smsId: Long? = null,
    val smsBody: String? = null,
    val importKey: String? = null,
    val autoCategorised: Boolean = false,
)

object Settings {
    const val ONBOARDED = "onboarded"
    const val SMS_SENDERS = "sms_senders"
    const val SMS_AUTO_CONFIRM = "sms_auto_confirm"
    /** "1" (default) shows a notification for each transaction found in an SMS (SM-14). */
    const val NOTIFY_TXN = "notify_txn"
    /** ALL (default) or SPENDS (SM-15). */
    const val NOTIFY_SCOPE = "notify_scope"
    /** Comma-separated UPI IDs that are the user's own (SM-8). */
    const val OWN_VPAS = "own_vpas"
    const val SMS_ENABLED = "sms_enabled"
    const val SMS_SCAN_FROM = "sms_scan_from"
    /** R9-6: the reader version that last looked again at recently skipped messages. */
    const val SMS_REREAD = "sms_reread_version"
    /** R12-3: the last bank messages as they arrived: time, bank and what became of each. Never the words. */
    const val SMS_LOG = "sms_read_log"
    const val SMS_LAST_SCAN = "sms_last_scan"
    const val EMERGENCY_MONTHS = "emergency_months"
    const val ESSENTIAL_MONTHLY = "essential_monthly"
    const val RECURRING_SKIPPED = "recurring_skipped"
    const val LOCK_ENABLED = "lock_enabled"
    const val LOCK_AFTER_MIN = "lock_after_min"
    const val VALUE_REMINDER = "value_reminder"
    /** yyyy-MM of the last value reminder sent. */
    const val VALUE_REMINDED = "value_reminded"
    // Backup (BK-*). Every key starting "backup_" belongs to this phone and is kept as it is on restore.
    const val BACKUP_ON = "backup_on"
    const val BACKUP_TIME = "backup_time"
    const val BACKUP_WIFI = "backup_wifi"
    const val BACKUP_CHARGING = "backup_charging"
    /** Round 2-4 only: "drive" or "folder". Read once to set the two switches below. */
    const val BACKUP_DEST = "backup_dest"
    /** R5-4, R5-5: "1" to back up to the picked phone folder, to Google Drive, or both. */
    const val BACKUP_TO_FOLDER = "backup_to_folder"
    const val BACKUP_TO_DRIVE = "backup_to_drive"
    /** "1" once Google sign-in for Drive worked on this phone. */
    const val BACKUP_DRIVE_OK = "backup_drive_ok"
    const val BACKUP_DRIVE_LAST_OK = "backup_drive_last_ok"
    const val BACKUP_DRIVE_ERROR = "backup_drive_error"
    /** Where the last phone-folder backup went, inside the picked folder. */
    const val BACKUP_PATH = "backup_path"
    const val BACKUP_FOLDER = "backup_folder"
    const val BACKUP_LAST_OK = "backup_last_ok"
    const val BACKUP_LAST_SIZE = "backup_last_size"
    const val BACKUP_LAST_ERROR = "backup_last_error"
    /** Dates (yyyy-MM-dd) of nights that failed since the last good backup. */
    const val BACKUP_FAILED_NIGHTS = "backup_failed_nights"
    // Round 2.
    /** "1" while the eye is closed (R2-25). */
    const val HIDE_ON = "hide_on"
    /** What a closed eye hides: each "1" or "0" (R2-25). Wealth and spends are ticked by default. */
    const val HIDE_WEALTH = "hide_wealth"
    const val HIDE_SPENDS = "hide_spends"
    const val HIDE_TXNS = "hide_txns"
    /** The account used last on the Add screen, preselected next time (R2-9). */
    const val LAST_ACCOUNT = "last_account"
    const val R2_CLEANUP = "r2_cleanup"
    const val R3_CLEANUP = "r3_cleanup"
    const val R3_INCOME_SEEDED = "r3_income_seeded"
    // Round 4.
    /** The owner's name as banks show it, so money from their own accounts is not income (R4-1). */
    const val OWNER_NAME = "owner_name"
    const val R4_FIX = "r4_fix"
    /** The first day the app saved a net worth point itself; history before it is rebuilt (R4-3). */
    const val FIRST_DAY = "first_day"
    /** R14-1: set once the update has brought credit cards into net worth, so the owner's own switch stands after. */
    const val R14_CARDS_ON = "r14_cards_on"
    // Round 7.
    /** The emergency target in paise, when the owner set it in rupees rather than in months (R7-22). */
    const val EMERGENCY_TARGET = "emergency_target"
    /** R10-3: emergency purposes, [app.trackit.core.wealth.Purposes.encode]. When missing, the round 7 target stands. */
    const val EMERGENCY_PURPOSES = "emergency_purposes"
    /** R10-9b: "goalId=yyyy-MM" for the month each goal's reminder last went. */
    const val GOAL_REMINDED = "goal_reminded"
    /** Restore notes: what an older backup lacked, one item per line (R7-9). */
    const val RESTORE_NEEDS = "restore_needs"
    /** R11-6: the bank the salary comes into, and the repeating income item that is the salary. */
    const val SALARY_ACCOUNT = "salary_account"
    const val SALARY_ITEM = "salary_item"
}

class Repo(val db: TrackitDb, val clock: Clock = Clock()) {
    /** What the main screens were showing, so a tab switch keeps the period (round 4). */
    val memory = ScreenMemory()
    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
    private suspend fun <T> tx(block: suspend () -> T): T = io { db.withTransaction { block() } }

    // ---------- settings ----------
    fun observeSettings(): Flow<Map<String, String>> = db.settings().observeAll().map { l -> l.associate { it.key to it.value } }
    suspend fun setting(key: String): String? = io { db.settings().get(key) }
    suspend fun observeSettingsOnce(): Map<String, String> = io { db.settings().all().associate { it.key to it.value } }
    suspend fun putSetting(key: String, value: String?) = io {
        if (value == null) db.settings().remove(key) else db.settings().put(SettingEntity(key, value))
    }

    // ---------- seed (CT-2, WL-2) ----------
    suspend fun seedIfEmpty() = tx {
        if (db.categories().all().isEmpty()) {
            val p = Palette.choices
            val spend = listOf(
                Triple("Food and dining", p[0], BudgetMode.AMOUNT),
                Triple("Groceries", p[2], BudgetMode.AMOUNT),
                Triple("Rent", p[6], BudgetMode.FIXED),
                Triple("Travel", p[4], BudgetMode.AMOUNT),
                Triple("Shopping", p[7], BudgetMode.AMOUNT),
                Triple("Bills", p[1], BudgetMode.AMOUNT),
                Triple("Subscriptions", p[5], BudgetMode.FIXED),
                Triple("Health", p[3], BudgetMode.NONE),
            )
            spend.forEachIndexed { i, (n, _, m) ->
                val look = app.trackit.core.categorise.CategoryLooks.guess(n)
                db.categories().insert(CategoryEntity(name = n, color = look.color, icon = look.icon, kind = CategoryKind.SPEND, budgetMode = m, sort = i))
            }
            db.categories().insert(CategoryEntity(name = "Salary", color = 0xFF9ED6B0, icon = "brief", kind = CategoryKind.INCOME, sort = 100))
            db.categories().insert(CategoryEntity(name = "Other income", color = 0xFF9ED6B0, icon = "trend", kind = CategoryKind.INCOME, sort = 101))
        }
        if (db.wealth().types().isEmpty()) {
            listOf(
                Triple("Mutual fund or SIP", AssetGroup.MARKET, "units"),
                Triple("Stocks", AssetGroup.MARKET, "units"),
                Triple("ETFs", AssetGroup.MARKET, "units"),
                Triple("Government bonds", AssetGroup.MARKET, "units,maturity,rate"),
                Triple("Corporate bonds", AssetGroup.MARKET, "units,maturity,rate"),
                Triple("Sovereign gold bonds", AssetGroup.MARKET, "units,maturity,rate"),
                Triple("Fixed deposit", AssetGroup.DEPOSITS, "maturity,rate"),
                Triple("Recurring deposit", AssetGroup.DEPOSITS, "maturity,rate"),
                Triple("Savings account", AssetGroup.DEPOSITS, ""),
                Triple("Cash at home", AssetGroup.DEPOSITS, ""),
                Triple("Post office schemes", AssetGroup.DEPOSITS, "maturity,rate"),
                Triple("Money lent", AssetGroup.DEPOSITS, ""),
                Triple("EPF and VPF", AssetGroup.RETIREMENT, ""),
                Triple("PPF", AssetGroup.RETIREMENT, "maturity,rate"),
                Triple("NPS", AssetGroup.RETIREMENT, "units"),
                Triple("Gold or silver", AssetGroup.OTHER, "units"),
                Triple("Property", AssetGroup.OTHER, ""),
                Triple("Crypto", AssetGroup.OTHER, "units"),
                Triple("Insurance with returns", AssetGroup.OTHER, "maturity"),
                Triple("P2P lending", AssetGroup.OTHER, "rate"),
            ).forEach { (n, grp, f) -> db.wealth().insertType(AssetTypeEntity(name = n, group = grp, builtin = true, fields = f)) }
        }
        ensureRound2()
        ensureRound3()
        ensureRound4()
    }

    // ---------- categories and tags (CT-*) ----------
    fun observeCategories(): Flow<List<CategoryEntity>> = db.categories().observeAll()
    fun observeTags(): Flow<List<TagEntity>> = db.tags().observeAll()
    fun observeTagSuggestions(): Flow<List<TagSuggestionEntity>> = db.tags().observeSuggestions()
    fun observeAccounts(): Flow<List<AccountEntity>> = db.accounts().observeAll()

    suspend fun categories(): List<CategoryEntity> = io { db.categories().all() }
    suspend fun tags(): List<TagEntity> = io { db.tags().all() }
    suspend fun category(id: Long) = io { db.categories().get(id) }
    suspend fun tag(id: Long) = io { db.tags().get(id) }
    suspend fun tagSuggestions(): List<TagSuggestionEntity> = io { db.tags().suggestions() }

    suspend fun saveCategory(c: CategoryEntity): Long = tx {
        val clash = db.categories().all().any { it.id != c.id && it.name.trim().equals(c.name.trim(), ignoreCase = true) }
        if (clash) throw DuplicateName("category")
        if (c.id == 0L) db.categories().insert(c.copy(name = c.name.trim(), sort = db.categories().maxSort() + 1))
        else { db.categories().update(c.copy(name = c.name.trim())); c.id }
    }

    suspend fun categoryInUse(id: Long): Int = io { db.txns().all().count { it.categoryId == id } }

    /** Deletes a category, moving its transactions to [moveTo] (CT-3). */
    suspend fun deleteCategory(id: Long, moveTo: Long?) = tx {
        val misc = miscId()
        require(id != misc) { "Miscellaneous can't be deleted" }
        val txns = db.txns().all().filter { it.categoryId == id }
        for (t in txns) db.txns().update(t.copy(categoryId = moveTo ?: if (t.type.isMove) null else misc, updatedAt = clock.nowMillis()))
        db.payeeRules().deleteForCategory(id)
        db.categories().delete(id)
    }

    suspend fun saveTag(t: TagEntity, suggestFor: Collection<Long>): Long = tx {
        val clash = db.tags().all().any { it.id != t.id && it.name.trim().equals(t.name.trim(), ignoreCase = true) }
        if (clash) throw DuplicateName("tag")
        val id = if (t.id == 0L) db.tags().insert(t.copy(name = t.name.trim())) else { db.tags().update(t.copy(name = t.name.trim())); t.id }
        db.tags().setSuggestions(id, suggestFor)
        id
    }

    suspend fun deleteTag(id: Long) = io { db.tags().delete(id) }

    // ---------- accounts ----------
    suspend fun accounts(): List<AccountEntity> = io { db.accounts().all() }
    suspend fun saveAccount(a: AccountEntity): Long = io { if (a.id == 0L) db.accounts().insert(a) else { db.accounts().update(a); a.id } }

    /** Finds or creates an account by bank and last four (SM-9, IM-6). */
    suspend fun accountFor(bank: String, kind: AccountKind, last4: String?, name: String): Long = io {
        val all = db.accounts().all()
        val found = all.firstOrNull { it.last4 != null && it.last4 == last4 && it.bank.equals(bank, true) && it.kind == kind }
            ?: all.firstOrNull { last4 != null && it.last4 == last4 && it.kind == kind }
            ?: all.firstOrNull { last4 == null && it.last4 == null && it.name.equals(name, true) }
        found?.id ?: db.accounts().insert(AccountEntity(name = name, bank = bank, kind = kind, last4 = last4))
    }

    // ---------- transactions (TX-*) ----------
    fun observeRange(from: java.time.LocalDate, to: java.time.LocalDate): Flow<List<TxnWithTags>> =
        db.txns().observeRange(clock.millis(from.atStartOfDay()), clock.millis(to.plusDays(1).atStartOfDay()))
    fun observeMonth(m: YearMonth): Flow<List<TxnWithTags>> = db.txns().observeRange(clock.monthStart(m), clock.monthEnd(m))
    fun observeRecent(limit: Int = 5): Flow<List<TxnWithTags>> = db.txns().observeRecent(limit)
    fun observeTxnCount(): Flow<Int> = db.txns().observeCount()
    suspend fun txn(id: Long): TxnWithTags? = io { db.txns().getWithTags(id) }
    suspend fun monthTxns(m: YearMonth): List<TxnEntity> = io { db.txns().range(clock.monthStart(m), clock.monthEnd(m)) }

    suspend fun saveTxn(d: TxnDraft): Long = tx {
        require(d.amount.paise > 0) { "Amount must be more than zero" }
        val now = clock.nowMillis()
        val e = TxnEntity(
            id = d.id, type = d.type, amountPaise = d.amount.paise, atMillis = clock.millis(d.at), payee = d.payee.trim(),
            accountId = d.accountId, toAccountId = d.toAccountId,
            categoryId = if (d.type.isMove) null else (d.categoryId ?: miscId()),
            note = d.note.trim(),
            countsInCap = d.type == TxnType.EXPENSE && d.countsInCap,
            source = d.source, recurringId = d.recurringId, recurringDue = d.recurringDue, smsId = d.smsId,
            importKey = d.importKey, autoCategorised = d.autoCategorised,
            createdAt = if (d.id == 0L) now else (db.txns().get(d.id)?.createdAt ?: now), updatedAt = now,
            goalCoverPaise = if (d.id == 0L) null else db.txns().get(d.id)?.goalCoverPaise,
        )
        val id = if (d.id == 0L) db.txns().insert(e) else { db.txns().update(e); d.id }
        // R13-4: a spend linked to a used goal keeps its link; a changed amount changes what the goal covers.
        if (d.id != 0L) db.goals().spendOfTxn(id).forEach { recomputeCoversNow(it.goalId) }
        db.txns().setTags(id, d.tagIds)
        if (d.source == TxnSource.MANUAL && d.accountId != null) db.settings().put(SettingEntity(Settings.LAST_ACCOUNT, d.accountId.toString()))
        if (e.categoryId != null && e.categoryId != miscId() && !PayeeKeys.isPlaceholder(d.payee) && (d.type == TxnType.EXPENSE || d.type == TxnType.INCOME || d.type == TxnType.REFUND)) {
            // Income is recognised by sender and account together, so salary into one account never tags another (SM-13).
            val keys = if (d.type == TxnType.INCOME) listOfNotNull(PayeeKeys.sourceKey(d.payee, d.accountId)).ifEmpty { PayeeKeys.keysFor(d.payee, d.note, d.smsBody) }
            else PayeeKeys.keysFor(d.payee, d.note, d.smsBody)
            learnNow(keys, e.categoryId, d.tagIds, now)
        }
        id
    }

    /** Deletes and returns what was deleted, for undo (TX-4). */
    suspend fun deleteTxn(id: Long): TxnWithTags? = tx {
        val t = db.txns().getWithTags(id) ?: return@tx null
        db.txns().delete(id)
        t
    }

    suspend fun restoreTxn(t: TxnWithTags) = tx {
        val id = db.txns().insert(t.txn)
        db.txns().setTags(id, t.tags.map { it.id })
    }

    // ---------- smart categorisation (AC-*) ----------
    private fun ruleOf(e: PayeeRuleEntity) = PayeeRule(
        MatchKind.valueOf(e.matchKind), e.matchKey, e.categoryId,
        e.tagIds.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet(), e.uses, e.updatedAt,
    )

    internal fun lookup(k: PayeeKey): PayeeRule? = db.payeeRules().get(k.kind.name, k.key)?.let(::ruleOf)

    private fun learnNow(keys: List<PayeeKey>, categoryId: Long, tagIds: Set<Long>, now: Long) {
        if (keys.isEmpty()) return
        val rules = Categoriser.learn(keys, categoryId, tagIds, now) { lookup(it) }
        db.payeeRules().upsert(rules.map { PayeeRuleEntity(it.kind.name, it.key, it.categoryId, it.tagIds.joinToString(","), it.uses, it.updatedAt) })
    }

    /** The remembered category and tags for a payee, if any (AC-1, AC-2). Deleted categories and tags are dropped. */
    suspend fun suggest(payee: String?, note: String? = null, smsBody: String? = null): Suggestion? = io {
        val s = Categoriser.suggest(PayeeKeys.keysFor(payee, note, smsBody)) { lookup(it) } ?: return@io null
        if (db.categories().get(s.categoryId) == null) return@io null
        val tags = db.tags().all().map { it.id }.toSet()
        s.copy(tagIds = s.tagIds.filter { it in tags }.toSet())
    }

    suspend fun learnedRules(): List<PayeeRuleEntity> = io { db.payeeRules().all() }
    fun observeRules(): Flow<List<PayeeRuleEntity>> = db.payeeRules().observeAll()
    fun observeLinkRules(): Flow<List<LinkRuleEntity>> = db.links().observeAll()
    suspend fun forgetLinkRule(r: LinkRuleEntity) = io { db.links().delete(r.kind, r.fromKey, r.toKey) }
    suspend fun forgetRule(kind: String, key: String) = io {
        db.openHelper.writableDatabase.execSQL("DELETE FROM payee_rule WHERE matchKind = ? AND matchKey = ?", arrayOf(kind, key))
    }

    // ---------- Axio import (IM-*) ----------
    suspend fun existingCategoryNames(): List<String> = io { db.categories().all().map { it.name } }

    /** Learned category name for a payee, for Axio rows with no category (AC-4). */
    suspend fun learnedCategoryName(payee: String): String? = io {
        val s = Categoriser.suggest(PayeeKeys.keysFor(payee)) { lookup(it) } ?: return@io null
        db.categories().get(s.categoryId)?.name
    }

    data class ImportResult(val added: Int, val duplicates: Int, val newCategories: Int, val newTags: Int, val newAccounts: Int, val linkedToExisting: Int = 0)

    /** What the user chose for one Axio category at import (R2-11): merge into [mergeInto], or create it with this look. */
    data class CategoryChoice(val mergeInto: Long?, val icon: String, val color: Long)

    /**
     * The user's choices on the import screen. [categories] is keyed by the category name in the plan; a missing entry
     * creates the category with a guessed look. [keepAccounts] are labels of unknown accounts kept as wallets (R2-4);
     * other unknown accounts are dropped from their rows. [accountFor] answers "which account?" for masked digits.
     */
    data class ImportOptions(
        val categories: Map<String, CategoryChoice> = emptyMap(),
        val keepAccounts: Set<String> = emptySet(),
        val accountFor: Map<String, Long> = emptyMap(),
    )

    /** How each account in a plan matches the user's accounts, keyed by the plan's label (R2-2). */
    suspend fun accountMatches(plan: ImportPlan): Map<String, app.trackit.core.accounts.AccountMatch> = io {
        val known = knownAccounts()
        plan.accounts.associate { a ->
            a.label to (a.key?.let { app.trackit.core.accounts.AccountMatcher.match(it, known) } ?: app.trackit.core.accounts.AccountMatch.New)
        }
    }

    /** Every key an account answers to: its own and those of accounts merged into it (R3-45). */
    internal fun knownAccounts(): List<app.trackit.core.accounts.KnownAccount> = knownOf(db.accounts().all())

    /**
     * Finds the account for a normalised key, or makes it (R2-2). Masked digits that fit several accounts return the
     * first that fits unless [choice] says which. The Cash wallet is always the one Cash account.
     */
    internal fun accountForKey(k: app.trackit.core.accounts.AccountKey, choice: Long? = null): Long {
        if (k.kind == AccountKind.CASH) return cashId()
        return when (val m = app.trackit.core.accounts.AccountMatcher.match(k, knownAccounts())) {
            is app.trackit.core.accounts.AccountMatch.Exact -> m.id
            is app.trackit.core.accounts.AccountMatch.Fits -> m.id
            is app.trackit.core.accounts.AccountMatch.Ask -> choice?.takeIf { it in m.ids } ?: m.ids.first()
            app.trackit.core.accounts.AccountMatch.New ->
                db.accounts().insert(AccountEntity(name = app.trackit.core.accounts.AccountNames.label(k), bank = k.bank, kind = k.kind, last4 = k.last4))
        }
    }

    suspend fun importAxio(plan: ImportPlan, options: ImportOptions = ImportOptions()): ImportResult = tx {
        val now = clock.nowMillis()
        val cats = db.categories().all().toMutableList()
        val tags = db.tags().all().toMutableList()
        val accountsBefore = db.accounts().all().size
        var newCats = 0; var newTags = 0
        val known = db.txns().importKeys().toHashSet()
        val misc = miscId()
        fun catId(name: String, kind: CategoryKind): Long {
            val key = app.trackit.core.axio.AxioMapper.matchKey(name)
            cats.firstOrNull { app.trackit.core.axio.AxioMapper.matchKey(it.name) == key }?.let { return it.id }
            val choice = options.categories[name]
            if (choice?.mergeInto != null && cats.any { it.id == choice.mergeInto }) return choice.mergeInto
            val look = app.trackit.core.categorise.CategoryLooks.guess(name)
            val c = CategoryEntity(name = name, color = choice?.color ?: look.color, icon = choice?.icon ?: look.icon, kind = kind, sort = 50 + cats.size)
            val id = db.categories().insert(c); cats += c.copy(id = id); newCats++
            return id
        }
        fun tagId(name: String): Long {
            tags.firstOrNull { it.name.equals(name, true) }?.let { return it.id }
            val t = TagEntity(name = name, color = Palette.choices[(tags.size + 3) % Palette.choices.size])
            val id = db.tags().insert(t); tags += t.copy(id = id); newTags++
            return id
        }
        val accountIds = HashMap<String, Long?>()
        fun accountId(a: app.trackit.core.axio.AccountRef): Long? = accountIds.getOrPut(a.label.lowercase() + "|" + a.kind + "|" + a.last4) {
            when {
                a.key != null -> accountForKey(a.key!!, options.accountFor[a.label])
                a.label in options.keepAccounts -> db.accounts().all().firstOrNull { it.kind == AccountKind.WALLET && it.name.equals(a.label, true) }?.id
                    ?: db.accounts().insert(AccountEntity(name = a.label, bank = a.label, kind = AccountKind.WALLET, last4 = null))
                else -> null
            }
        }
        var added = 0; var dup = 0; var linked = 0
        val matched = HashSet<Long>()
        for (t in plan.txns) {
            if (t.importKey in known) { dup++; continue }
            val acc = t.account?.let(::accountId)
            val toAcc = t.toAccount?.let(::accountId)
            val at = clock.millis(t.at)
            // The same money already saved from an SMS or a repeating item is not added again (R2-14).
            if (!t.type.isMove) {
                val w = app.trackit.core.insights.DuplicateGuard.window(at)
                val cands = db.txns().withAmount(t.amount.paise, w.first, w.last)
                    .filter { it.source == TxnSource.SMS || it.source == TxnSource.RECURRING }
                    .map { app.trackit.core.insights.DupCandidate(it.id, it.accountId, Money(it.amountPaise), it.atMillis, it.type == TxnType.EXPENSE) }
                val hit = app.trackit.core.insights.DuplicateGuard.find(acc, t.amount, at, t.type == TxnType.EXPENSE, cands, matched)
                if (hit != null) { matched += hit.id; linked++; continue }
            }
            val catId = t.category?.let { catId(it, t.categoryKind) } ?: if (t.type.isMove) null else misc
            val tagIds = t.tags.map { tagId(it) }.toSet()
            val e = TxnEntity(
                type = t.type, amountPaise = t.amount.paise, atMillis = at, payee = t.payee,
                accountId = acc, toAccountId = toAcc, categoryId = catId, note = t.note, countsInCap = t.countsInCap,
                source = TxnSource.IMPORT, importKey = t.importKey, autoCategorised = t.category != null && !t.categoryFromSource,
                createdAt = now, updatedAt = now,
            )
            val id = db.txns().insertIgnore(e)
            if (id <= 0) { dup++; continue }
            known += t.importKey
            db.txns().insertTags(tagIds.map { TxnTagEntity(id, it) })
            // A placeholder place is never learned from (R2-13).
            if (catId != null && catId != misc && t.categoryFromSource && !t.payeeIsPlaceholder) learnNow(PayeeKeys.keysFor(t.payee), catId, tagIds, now)
            added++
        }
        // SMS saved before the import on an account the export names differently, and own money typed as income (R4).
        val merged = mergeSmsCopiesNow()
        repairOwnMoneyNow()
        ImportResult(added, dup, newCats, newTags, db.accounts().all().size - accountsBefore, linked + merged)
    }

    // ---------- plan (PL-*) ----------
    fun observePlans(): Flow<List<MonthPlan>> = db.plans().observeAll().map { l -> l.map(::planOf) }
    suspend fun plans(): List<MonthPlan> = io { db.plans().all().map(::planOf) }

    private fun planOf(p: PlanMonthEntity) = MonthPlan(YearMonth.parse(p.month), Money(p.incomePaise), Money(p.capPaise), p.investPct, p.spendPct, p.keepPct)

    /** Saves the plan from [from] onward; earlier months keep theirs (PL-1). */
    suspend fun savePlan(p: MonthPlan) = io {
        db.plans().upsert(PlanMonthEntity(p.month.toString(), p.income.paise, p.cap.paise, p.investPct, p.spendPct, p.keepPct))
    }

    /** This month's free-to-spend, the same figure Home shows (PL-2), or null with no plan. Used by notifications (SM-14). */
    suspend fun freeToSpendNow(): app.trackit.core.plan.FreeToSpend? = io {
        val today = clock.today()
        val month = YearMonth.from(today)
        val plan = app.trackit.core.plan.PlanMath.planFor(month, db.plans().all().map(::planOf)) ?: return@io null
        val fixed = fixedBills(db.recurring().all().map { it.rule }, month)
        val txns = db.txns().allWithTags().map { it.txn }.filter { YearMonth.from(clock.dateTime(it.atMillis)) == month }
        val flex = app.trackit.core.plan.PlanMath.flexibleSpent(app.trackit.ui.screen.MonthMath.spendItems(txns, clock), month)
        app.trackit.core.plan.PlanMath.freeToSpend(plan.cap, fixed, flex, today)
    }

    // ---------- repeating items (RC-*) ----------
    fun observeRecurring(): Flow<List<RecurringWithTags>> = db.recurring().observeAll()
    suspend fun recurring(): List<RecurringWithTags> = io { db.recurring().all() }
    suspend fun recurring(id: Long): RecurringWithTags? = io { db.recurring().get(id) }

    suspend fun saveRecurring(r: RecurringEntity, tagIds: Collection<Long>): Long = tx {
        val id = if (r.id == 0L) db.recurring().insert(r) else { db.recurring().update(r); r.id }
        db.recurring().setTags(id, tagIds)
        id
    }

    suspend fun deleteRecurring(id: Long) = io { db.recurring().delete(id) }
    /** Marks [txnId] as the posting of [rid] for [due], so the poster never posts that date again. */
    suspend fun linkToRecurring(txnId: Long, rid: Long, due: LocalDate) = io {
        db.txns().get(txnId)?.let { db.txns().update(it.copy(recurringId = rid, recurringDue = due.toString())) }
    }
    suspend fun postedCount(id: Long, since: String = ""): Int = io { db.txns().postedDues(id).count { it >= since } }
    suspend fun holdings(): List<HoldingEntity> = io { db.wealth().holdings() }
    fun dateTime(ms: Long) = clock.dateTime(ms)

    /** Posts every due date up to today that has not been posted (RC-2). Returns the number posted. */
    suspend fun postDueRecurring(): Int = tx {
        val today = clock.today()
        var posted = 0
        for (rw in db.recurring().all()) {
            val r = rw.rule
            if (r.paused || !r.autoPost) continue
            val done = db.txns().postedDues(r.id).toHashSet() + db.wealth().postingDues(r.id)
            // R11-9b: dates inside a skip window post nothing; the dates after it post as usual.
            val skips = skipsNow(app.trackit.core.recurring.SkipWindows.keyFor(r.id))
            for (due in Recurrence.dueDates(scheduleOf(r), LocalDate.parse(r.startDate), today)) {
                if (due.toString() in done) continue
                if (app.trackit.core.recurring.SkipWindows.skipped(skips, due)) continue
                if (postOne(rw, due)) posted++
            }
        }
        // R7-5: deposits that reached their maturity date are reinvested or paid out, once.
        // R10-7b: goals set aside their repeating amounts.
        posted + processMaturitiesNow() + postDueGoalsNow()
    }

    private fun postOne(rw: RecurringWithTags, due: LocalDate): Boolean {
        val r = rw.rule
        val sched = scheduleOf(r)
        val amount = Recurrence.amountOn(Money(r.amountPaise), sched.start, riseOf(r), due)
        val type = when (r.kind) {
            RecurringKind.INCOME -> TxnType.INCOME
            RecurringKind.INVESTMENT, RecurringKind.TRANSFER -> TxnType.TRANSFER
            else -> TxnType.EXPENSE
        }
        val at = clock.millis(due.atTime(r.timeMinutes?.let { java.time.LocalTime.of(it / 60, it % 60) } ?: java.time.LocalTime.of(9, 0)))
        // A due date later today waits for its time (R3-13).
        if (r.timeMinutes != null && at > clock.nowMillis()) return false
        // R7-6b: cut from salary before take-home. It grows the holding but no money leaves any bank.
        if (r.kind == RecurringKind.INVESTMENT && r.fromSalary) return recordInvestmentNow(r, due, amount, fromSalary = true)
        // R7-8: a bank SMS or an import row for this instalment, saved as a spend, is this instalment: it becomes the
        // investment's transfer, so the money is counted once and as invested.
        if (r.kind == RecurringKind.INVESTMENT) {
            val win = app.trackit.core.insights.DuplicateGuard.window(at)
            val spends = db.txns().withAmount(amount.paise, win.first - 86_400_000L, win.last + 86_400_000L)
                .filter { it.recurringId == null && it.type == TxnType.EXPENSE && (r.accountId == null || it.accountId == null || it.accountId == r.accountId) }
            val dues = listOf(app.trackit.core.recurring.InvestDue(r.id, r.accountId, amount, due, r.matchText))
            spends.firstOrNull { t ->
                app.trackit.core.recurring.InvestmentLink.find(t.accountId, Money(t.amountPaise), clock.dateTime(t.atMillis).toLocalDate(), t.payee + " " + t.note, dues) != null
            }?.let { t ->
                db.txns().update(t.copy(type = TxnType.TRANSFER, categoryId = null, countsInCap = false, recurringId = r.id, recurringDue = due.toString(), accountId = t.accountId ?: r.accountId, updatedAt = clock.nowMillis()))
                recordInvestmentNow(r, due, amount, fromSalary = false)
                return false
            }
        }
        // A payment already saved from an SMS or an import is this due date's posting, not a second one (R2-14).
        val w = app.trackit.core.insights.DuplicateGuard.window(at)
        val cands = db.txns().withAmount(amount.paise, w.first, w.last).filter { it.recurringId == null && it.type == type }
            .map { app.trackit.core.insights.DupCandidate(it.id, it.accountId, Money(it.amountPaise), it.atMillis, it.type == TxnType.EXPENSE) }
        val hit = app.trackit.core.insights.DuplicateGuard.find(r.accountId, amount, at, type == TxnType.EXPENSE, cands)
        if (hit != null) {
            db.txns().get(hit.id)?.let { db.txns().update(it.copy(recurringId = r.id, recurringDue = due.toString())) }
            if (r.kind == RecurringKind.INVESTMENT) recordInvestmentNow(r, due, amount, fromSalary = false)
            return false
        }
        val e = TxnEntity(
            type = type, amountPaise = amount.paise, atMillis = at, payee = r.name,
            accountId = r.accountId, toAccountId = r.toAccountId, categoryId = if (type == TxnType.TRANSFER) null else (r.categoryId ?: miscId()),
            note = r.note, countsInCap = type == TxnType.EXPENSE,
            source = TxnSource.RECURRING, recurringId = r.id, recurringDue = due.toString(),
            createdAt = clock.nowMillis(), updatedAt = clock.nowMillis(),
        )
        val id = db.txns().insertIgnore(e)
        if (id <= 0) return false
        db.txns().insertTags(rw.tags.map { TxnTagEntity(id, it.id) })
        if (r.kind == RecurringKind.INVESTMENT) {
            // Older instalments were added to the holding without a posting row; new ones go through the row, so once.
            if (!recordInvestmentNow(r, due, amount, fromSalary = false)) Unit
        }
        return true
    }

    /** Due dates of items set to wait for a look, from the last [days] days, not yet posted or skipped (RC-2). */
    fun observeDueToReview(days: Long = 45): Flow<List<DueItem>> {
        val today = clock.today()
        val from = today.minusDays(days)
        return combine(db.recurring().observeAll(), db.txns().observeRange(clock.millis(from.atStartOfDay()), clock.millis(today.plusDays(1).atStartOfDay())), observeSettings()) { rec, _, s ->
            val skipped = s[Settings.RECURRING_SKIPPED]?.split(',')?.toSet() ?: emptySet()
            withContext(Dispatchers.IO) {
                rec.filter { !it.rule.paused && !it.rule.autoPost }.flatMap { rw ->
                    val r = rw.rule
                    val done = db.txns().postedDues(r.id).toHashSet()
                    val sched = scheduleOf(r)
                    Recurrence.dueDates(sched, maxOf(LocalDate.parse(r.startDate), from), today)
                        .filter { it.toString() !in done && "${r.id}:$it" !in skipped }
                        .filter { d -> !app.trackit.core.recurring.SkipWindows.skipped(app.trackit.core.recurring.SkipWindows.parse(s[app.trackit.core.recurring.SkipWindows.keyFor(r.id)]), d) }
                        .map { due -> DueItem(r.id, r.name, r.kind, due, Recurrence.amountOn(Money(r.amountPaise), sched.start, riseOf(r), due)) }
                }.sortedBy { it.due }
            }
        }
    }

    suspend fun postDue(recurringId: Long, due: LocalDate): Boolean = tx {
        val rw = db.recurring().get(recurringId) ?: return@tx false
        if (due.toString() in db.txns().postedDues(recurringId)) return@tx false
        postOne(rw, due)
    }

    suspend fun skipDue(recurringId: Long, due: LocalDate) = io {
        val old = db.settings().get(Settings.RECURRING_SKIPPED)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
        db.settings().put(SettingEntity(Settings.RECURRING_SKIPPED, (old + "$recurringId:$due").takeLast(200).joinToString(",")))
    }

    // ---------- wealth (WL-*) ----------
    fun observeAssetTypes(): Flow<List<AssetTypeEntity>> = db.wealth().observeTypes()
    fun observeHoldings(): Flow<List<HoldingEntity>> = db.wealth().observeHoldings()
    fun observeHoldingValues(): Flow<List<HoldingValueEntity>> = db.wealth().observeValues()
    suspend fun assetType(id: Long): AssetTypeEntity? = io { db.wealth().type(id) }
    suspend fun holding(id: Long): HoldingEntity? = io { db.wealth().holding(id) }
    suspend fun holdingValues(id: Long): List<HoldingValueEntity> = io { db.wealth().valuesFor(id) }

    /** Adds the user's own asset type (WL-2). Returns its id, or the id of an existing type of that name. */
    suspend fun addAssetType(name: String, group: AssetGroup, fields: String = ""): Long = tx {
        val n = name.trim()
        db.wealth().types().firstOrNull { it.name.equals(n, ignoreCase = true) }?.id
            ?: db.wealth().insertType(AssetTypeEntity(name = n, group = group, builtin = false, fields = fields))
    }

    /**
     * Saves a holding (WL-3, WL-4). A new holding gets its first snapshot today: [worth] (or the amount invested),
     * with the amount invested as money put in. Editing keeps every older snapshot; a new worth or a change to
     * the amount invested writes today's snapshot, with the extra money counted as put in. [sip], if given, is
     * saved as a repeating investment that adds to this holding (WL-5).
     */
    suspend fun saveHolding(given: HoldingEntity, worth: Money?, sip: RecurringEntity? = null): Long = tx {
        val h = given.withPlanDates()
        val today = clock.today().toString()
        val id: Long
        if (h.id == 0L) {
            id = db.wealth().insertHolding(h.copy(createdAt = clock.nowMillis()))
            db.wealth().putValue(HoldingValueEntity(id, today, (worth ?: Money(h.investedPaise)).paise, h.investedPaise))
        } else {
            id = h.id
            val old = db.wealth().holding(id)
            db.wealth().updateHolding(h)
            val extra = h.investedPaise - (old?.investedPaise ?: h.investedPaise)
            val values = db.wealth().valuesFor(id)
            val last = values.lastOrNull()
            val todays = values.firstOrNull { it.date == today }
            val newValue = worth?.paise ?: ((last?.valuePaise ?: 0) + extra)
            if (newValue != last?.valuePaise || extra != 0L) {
                db.wealth().putValue(HoldingValueEntity(id, today, newValue, (todays?.addedPaise ?: 0) + extra))
            }
        }
        if (sip != null) {
            val r = sip.copy(holdingId = id)
            if (r.id == 0L) db.recurring().insert(r) else db.recurring().update(r)
        }
        id
    }

    /** Records today's (or [date]'s) worth of a holding without changing anything else (WL-4). */
    suspend fun updateWorth(holdingId: Long, worth: Money, date: LocalDate = clock.today()) = io {
        val d = date.toString()
        val existing = db.wealth().valuesFor(holdingId).firstOrNull { it.date == d }
        db.wealth().putValue(HoldingValueEntity(holdingId, d, worth.paise, existing?.addedPaise ?: 0))
    }

    /** Deletes a holding and its snapshots; a repeating investment that fed it stays, with no holding. */
    suspend fun deleteHolding(id: Long) = tx {
        db.recurring().all().filter { it.rule.holdingId == id }.forEach { db.recurring().update(it.rule.copy(holdingId = null)) }
        db.wealth().deleteHolding(id)
    }

    /** The date of the newest value snapshot of any holding, yyyy-MM-dd. */
    suspend fun lastValueUpdate(): String? = io { db.wealth().values().maxOfOrNull { it.date } }

    /** The repeating investment that adds to [holdingId], if any. */
    suspend fun sipFor(holdingId: Long): RecurringEntity? = io { db.recurring().all().map { it.rule }.firstOrNull { it.holdingId == holdingId && it.kind == RecurringKind.INVESTMENT } }

    // ---------- SMS, wealth and the rest live in their own files ----------
    fun now() = clock.now()
    fun today() = clock.today()

    companion object {
        fun scheduleOf(r: RecurringEntity) = Schedule(
            start = LocalDate.parse(r.startDate), dayOfMonth = r.dayOfMonth, everyMonths = maxOf(1, r.everyMonths),
            end = r.endDate?.let(LocalDate::parse), maxCount = r.maxCount,
            unit = runCatching { app.trackit.core.recurring.Every.valueOf(r.unit) }.getOrDefault(app.trackit.core.recurring.Every.MONTH),
            step = maxOf(1, r.step),
        )

        fun riseOf(r: RecurringEntity): Rise? = if (r.riseBp != null && r.riseBp > 0 && r.riseMonth != null) Rise(r.riseBp, Month.of(r.riseMonth)) else null

        /** Fixed bills and subscriptions due in [m] (PL-2, RC-4). */
        fun fixedBills(rules: List<RecurringEntity>, m: YearMonth): Money {
            var total = Money.ZERO
            for (r in rules) {
                if (r.paused || (r.kind != RecurringKind.BILL && r.kind != RecurringKind.SUBSCRIPTION)) continue
                val s = scheduleOf(r)
                for (d in Recurrence.dueInMonth(s, m)) total += Recurrence.amountOn(Money(r.amountPaise), s.start, riseOf(r), d)
            }
            return total
        }

        fun investments(rules: List<RecurringEntity>, m: YearMonth): Money {
            var total = Money.ZERO
            for (r in rules) {
                if (r.paused || r.kind != RecurringKind.INVESTMENT) continue
                val s = scheduleOf(r)
                for (d in Recurrence.dueInMonth(s, m)) total += Recurrence.amountOn(Money(r.amountPaise), s.start, riseOf(r), d)
            }
            return total
        }
    }
}

/** One date of a repeating item that waits in Review before it is posted (RC-2). */
data class DueItem(val recurringId: Long, val name: String, val kind: RecurringKind, val due: LocalDate, val amount: Money)
