package app.trackit.core.axio

import app.trackit.core.link.Confidence
import app.trackit.core.link.LinkFlag
import app.trackit.core.link.LinkKind
import app.trackit.core.link.LinkTxn
import app.trackit.core.link.Linker

import app.trackit.core.accounts.AccountKey
import app.trackit.core.accounts.AccountNames
import app.trackit.core.categorise.CrKind
import app.trackit.core.categorise.IncomeHints
import app.trackit.core.categorise.OwnMoney
import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.csv.Csv
import app.trackit.core.model.AccountKind
import app.trackit.core.model.CategoryKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One data row of an Axio expense export (IM-1). */
data class AxioRow(
    val date: LocalDate,
    val time: LocalTime?,
    val place: String,
    val amount: Money,
    val isDebit: Boolean,
    val account: String,
    val expense: Boolean?,
    val income: Boolean?,
    val category: String,
    val tags: List<String>,
    val note: String,
)

/** [owner] is the account holder's name from the export's "Name" line, used to spot money from their own accounts (R4-1). */
data class AxioFile(val rows: List<AxioRow>, val skipped: Int, val owner: String? = null)

class NotAnAxioExport : Exception("This file does not look like an Axio export: no DATE, TIME header row found.")

object AxioReader {
    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
    private val timeFmt2 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    fun read(text: String): AxioFile {
        val all = Csv.parse(text)
        val headerAt = all.indexOfFirst { r -> r.size >= 11 && r[0].trim().equals("DATE", true) && r[1].trim().equals("TIME", true) }
        if (headerAt < 0) throw NotAnAxioExport()
        val header = all[headerAt].map { it.trim().uppercase() }
        fun col(name: String) = header.indexOf(name)
        val iDate = col("DATE"); val iTime = col("TIME"); val iPlace = col("PLACE"); val iAmt = col("AMOUNT")
        val iDrCr = col("DR/CR"); val iAcc = col("ACCOUNT"); val iExp = col("EXPENSE"); val iInc = col("INCOME")
        val iCat = col("CATEGORY"); val iTags = col("TAGS"); val iNote = col("NOTE")
        val rows = mutableListOf<AxioRow>()
        var skipped = 0
        for (r in all.drop(headerAt + 1)) {
            if (r.all { it.isBlank() }) continue
            val dateText = r.getOrNull(iDate)?.trim().orEmpty()
            if (dateText.isEmpty()) continue // footer ("POWERED BY axio") and blank lines (IM-1)
            val row = runCatching {
                val drcr = r[iDrCr].trim().uppercase()
                require(drcr == "DR" || drcr == "CR")
                AxioRow(
                    date = LocalDate.parse(dateText),
                    time = r.getOrNull(iTime)?.trim()?.takeIf { it.isNotEmpty() }?.let { t ->
                        runCatching { LocalTime.parse(t.uppercase(), timeFmt) }.getOrElse { LocalTime.parse(t.uppercase(), timeFmt2) }
                    },
                    place = r.getOrNull(iPlace)?.trim().orEmpty(),
                    amount = Money.parse(r[iAmt]) ?: error("bad amount"),
                    isDebit = drcr == "DR",
                    account = r.getOrNull(iAcc)?.trim().orEmpty(),
                    expense = yesNo(r.getOrNull(iExp)),
                    income = yesNo(r.getOrNull(iInc)),
                    category = r.getOrNull(iCat)?.trim().orEmpty(),
                    tags = parseTags(r.getOrNull(iTags)),
                    note = r.getOrNull(iNote)?.trim().orEmpty(),
                )
            }.getOrNull()
            if (row == null) skipped++ else rows += row
        }
        val owner = all.take(headerAt).firstOrNull { it.size >= 2 && it[0].trim().equals("Name", true) }?.get(1)?.trim()?.takeIf { it.isNotBlank() }
        return AxioFile(rows, skipped, owner)
    }

    private fun yesNo(v: String?): Boolean? = when (v?.trim()?.trimStart('\'')?.lowercase()) {
        "yes" -> true
        "no" -> false
        else -> null
    }

    fun parseTags(v: String?): List<String> =
        v.orEmpty().split(',', ';').map { it.trim().trimStart('#').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
}

/**
 * An account found in an export (IM-6, R2-2). [key] is the normalised bank + kind + digits; it is null when the text
 * names no known bank, and such an account is only kept if the user says so at import (R2-4).
 */
data class AccountRef(val label: String, val bank: String, val kind: AccountKind, val last4: String?, val key: AccountKey? = null) {
    val known: Boolean get() = key != null
}

object AccountParser {
    fun parse(text: String): AccountRef? {
        val t = text.trim().replace(Regex("""\s+"""), " ")
        if (t.isEmpty()) return null
        val k = AccountNames.parse(t)
        if (k != null) return AccountRef(AccountNames.label(k), k.bank, k.kind, k.last4, k)
        // Unknown: keep the words as written, minus a trailing "Unknown", as a possible wallet.
        val label = t.replace(Regex("""(?i)\s*unknown\s*$"""), "").ifBlank { t }
        return AccountRef(label, label, AccountKind.WALLET, null, null)
    }
}

data class ImportedTxn(
    val type: TxnType,
    val amount: Money,
    val at: LocalDateTime,
    val payee: String,
    val account: AccountRef?,
    /** Category name as it should appear in the app, or null (transfers, refunds, unknown). */
    val category: String?,
    val categoryKind: CategoryKind,
    /** True when the category came from Axio itself, so the app may learn from it (AC-*). */
    val categoryFromSource: Boolean,
    val tags: List<String>,
    val note: String,
    val countsInCap: Boolean,
    val importKey: String,
    /** For a transfer or card payment, the account the money went to (IM-9). */
    val toAccount: AccountRef? = null,
    /** The export's place was a placeholder, so [payee] must not be learned from (R2-13). */
    val payeeIsPlaceholder: Boolean = false,
)

/** Two imported rows the app is not sure belong together (SM-12), by import key. */
data class ImportQuestion(val debitKey: String, val creditKey: String)

data class ImportPreview(
    val total: Int,
    val expenses: Int,
    val income: Int,
    val transfers: Int,
    val refunds: Int,
    val first: LocalDate?,
    val last: LocalDate?,
    val tags: List<String>,
    val newCategories: List<String>,
    val skipped: Int,
    /** Card bill payments found and taken out of spending (IM-9). */
    val cardBills: Int = 0,
    /** Debit and credit pairs between own accounts joined into one transfer (IM-9). */
    val joinedTransfers: Int = 0,
)

data class ImportPlan(val txns: List<ImportedTxn>, val preview: ImportPreview, val accounts: List<AccountRef>, val questions: List<ImportQuestion> = emptyList())

object AxioMapper {
    private val transferCats = setOf("transfer", "account transfer", "bill payment", "self transfer", "credit card payment", "atm", "atm withdrawal", "cash withdrawal")
    /** Axio's "CREDIT" says only that money came in; it gets no category of its own (R2-12 puts it in Miscellaneous). */
    private val genericIncome = setOf("credit", "income")
    private val unknownCats = setOf("", "unknown", "other", "others", "uncategorized", "uncategorised", "axio")

    /** Lower-case letters and digits only, "&" as "and": "FOOD & DRINKS" ↔ "Food and drinks" (IM-4). */
    fun matchKey(name: String): String = name.lowercase().replace("&", " and ").filter { it.isLetterOrDigit() }

    /** "FOOD & DRINKS" → "Food and drinks". */
    fun displayName(axio: String): String {
        val raw = axio.trim().replace("&", " and ").replace(Regex("""\s+"""), " ")
        // A two-letter name like "AI" stays as written.
        if (raw.length <= 2) return raw.uppercase()
        return raw.lowercase().replaceFirstChar { it.titlecase(Locale.ENGLISH) }
    }

    /**
     * @param existingCategories names of the user's categories, used for matching.
     * @param learned looks up a learned category name for a payee; used when Axio has none (AC-4).
     */
    fun plan(file: AxioFile, existingCategories: Collection<String>, owner: String? = file.owner, ownVpas: Set<String> = emptySet(), learned: (payee: String) -> String? = { null }): ImportPlan {
        val existing = existingCategories.associateBy { matchKey(it) }
        val newCats = linkedMapOf<String, String>()
        val mapped = file.rows.map { r -> mapRow(r, existing, newCats, owner, ownVpas, learned) }
        val linked = linkRows(file.rows, mapped)
        val txns = linked.txns
        val accounts = file.rows.mapNotNull { AccountParser.parse(it.account) }.distinctBy { it.label.lowercase() + "|" + it.kind + "|" + it.last4 }
        val preview = ImportPreview(
            total = txns.size,
            expenses = txns.count { it.type == TxnType.EXPENSE },
            income = txns.count { it.type == TxnType.INCOME },
            transfers = txns.count { it.type == TxnType.TRANSFER },
            refunds = txns.count { it.type == TxnType.REFUND },
            first = file.rows.minOfOrNull { it.date },
            last = file.rows.maxOfOrNull { it.date },
            tags = txns.flatMap { it.tags }.distinctBy { it.lowercase() },
            newCategories = newCats.values.toList(),
            skipped = file.skipped,
            cardBills = linked.cardBills,
            joinedTransfers = linked.joined,
        )
        return ImportPlan(txns, preview, accounts, linked.questions)
    }

    private fun mapRow(r: AxioRow, existing: Map<String, String>, newCats: MutableMap<String, String>, owner: String?, ownVpas: Set<String>, learned: (String) -> String?): ImportedTxn {
        val catKey = r.category.lowercase().trim()
        val account = AccountParser.parse(r.account)
        val isCash = account?.kind == AccountKind.CASH
        val isCard = account?.kind == AccountKind.CREDIT_CARD
        val type = if (r.isDebit) {
            when {
                // Axio marks cash spends EXPENSE=No; they are still spending, from the Cash wallet (R2-4, R2-5).
                isCash -> TxnType.EXPENSE
                r.expense != false -> TxnType.EXPENSE
                catKey in transferCats -> TxnType.TRANSFER
                else -> TxnType.EXPENSE
            }
        } else if (!isCard && OwnMoney.isOwnMoney(r.place + " " + r.note, owner, ownVpas)) {
            // A deposit paying out or money from the owner's own account is their money moving, not income (R4-1).
            TxnType.TRANSFER
        } else {
            // Axio's INCOME column is "No" on every real row, so credits are classified by category (R2-10).
            when (IncomeHints.axioCategory(r.category)) {
                CrKind.INCOME -> TxnType.INCOME
                CrKind.REFUND -> TxnType.REFUND
                CrKind.TRANSFER -> TxnType.TRANSFER
                CrKind.CARD_BILL -> if (isCard) TxnType.CARD_PAYMENT else TxnType.TRANSFER
                CrKind.UNKNOWN -> when {
                    isCard && catKey in unknownCats -> TxnType.CARD_PAYMENT
                    r.income == true || IncomeHints.looksLikeSalary(r.place + " " + r.note) -> TxnType.INCOME
                    catKey in unknownCats -> TxnType.INCOME
                    // A credit in a spending category ("FOOD & DRINKS") is money back.
                    else -> TxnType.REFUND
                }
            }
        }
        // EXPENSE=No on a non-cash row means the user kept it out of their spending (IM-3).
        val counts = type == TxnType.EXPENSE && (r.expense != false || isCash)
        val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        val placeholder = PayeeKeys.isPlaceholder(r.place)
        var fromSource = false
        val category: String? = when (type) {
            TxnType.TRANSFER, TxnType.CARD_PAYMENT -> null
            TxnType.REFUND -> if (catKey in unknownCats || catKey == "refund") null else existing[matchKey(r.category)] ?: newCats.getOrPut(matchKey(r.category)) { displayName(r.category) }
            else -> if (catKey in unknownCats || (type == TxnType.INCOME && catKey in genericIncome)) {
                if (placeholder) null else learned(r.place)
            } else {
                fromSource = true
                existing[matchKey(r.category)] ?: newCats.getOrPut(matchKey(r.category)) { displayName(r.category) }
            }
        }
        // A placeholder place ("CASH SPENT", "UPI") is not a payee: fall back to the note, then the category (R2-13).
        val payee = when {
            !placeholder -> r.place
            r.note.isNotBlank() -> r.note
            category != null -> category
            else -> r.category.takeIf { it.isNotBlank() }?.let(::displayName) ?: "Cash"
        }
        val time = r.time ?: LocalTime.NOON
        return ImportedTxn(
            type = type,
            amount = r.amount,
            at = LocalDateTime.of(r.date, time),
            payee = payee,
            account = account,
            category = category,
            categoryKind = kind,
            categoryFromSource = fromSource,
            tags = r.tags,
            note = if (placeholder && payee == r.note) "" else r.note,
            countsInCap = counts,
            importKey = importKey(r),
            payeeIsPlaceholder = placeholder,
        )
    }

    private class Linked(val txns: List<ImportedTxn>, val cardBills: Int, val joined: Int, val questions: List<ImportQuestion>)

    private fun key(a: AccountRef?): String? = a?.let { it.label.lowercase() + "|" + (it.last4 ?: "") }

    /** Runs the card bill and own-transfer checks over imported history (IM-9). */
    private fun linkRows(rows: List<AxioRow>, txns: List<ImportedTxn>): Linked {
        val cands = txns.mapIndexedNotNull { i, t ->
            val r = rows[i]
            if (t.type == TxnType.REFUND || t.type == TxnType.INCOME) return@mapIndexedNotNull null
            val text = listOf(r.place, r.category, r.note).joinToString(" ")
            val isCard = t.account?.kind == AccountKind.CREDIT_CARD
            val flags = buildSet {
                if (r.isDebit && !isCard && Linker.looksLikeCardBill(text)) add(LinkFlag.CARD_BILL_DEBIT)
                if (!r.isDebit && isCard) add(LinkFlag.PAYMENT_RECEIVED)
                if (Regex("""(?i)self|own a/?c|own account""").containsMatchIn(text)) add(LinkFlag.OWN_TRANSFER)
            }
            LinkTxn(
                id = i.toLong(), credit = !r.isDebit, amount = t.amount,
                atMillis = t.at.atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
                account = key(t.account), accountIsCard = isCard, accountLast4 = t.account?.last4,
                payee = r.place, flags = flags,
            )
        }
        val links = Linker.link(cands)
        val out = txns.toMutableList<ImportedTxn?>()
        var bills = 0; var joined = 0
        val questions = ArrayList<ImportQuestion>()
        for (l in links) {
            if (l.confidence == Confidence.ASK) {
                questions += ImportQuestion(txns[l.debitId!!.toInt()].importKey, txns[l.creditId!!.toInt()].importKey)
                continue
            }
            val type = if (l.kind == LinkKind.CARD_BILL) TxnType.CARD_PAYMENT else TxnType.TRANSFER
            val credit = l.creditId?.let { txns[it.toInt()] }
            if (l.debitId != null) {
                val d = txns[l.debitId.toInt()]
                out[l.debitId.toInt()] = d.copy(type = type, category = null, countsInCap = false, toAccount = credit?.account ?: d.toAccount)
                if (l.creditId != null) out[l.creditId.toInt()] = null
            } else if (credit != null) {
                out[l.creditId!!.toInt()] = credit.copy(type = type, category = null, countsInCap = false, account = null, toAccount = credit.account)
            }
            if (l.kind == LinkKind.CARD_BILL) bills++ else if (l.debitId != null && l.creditId != null) joined++
        }
        // A credit that stays a move on its own is money coming into its account (R4-2): it is stored as "to" that
        // account, the same way a joined pair stores it, so balances worked back from it go the right way.
        for (i in out.indices) {
            val t = out[i] ?: continue
            if (!rows[i].isDebit && t.type.isMove && t.toAccount == null && t.account != null) out[i] = t.copy(account = null, toAccount = t.account)
        }
        return Linked(out.filterNotNull(), bills, joined, questions)
    }

    fun importKey(r: AxioRow): String {
        val raw = listOf(r.date, r.time ?: "", r.amount.paise, if (r.isDebit) "DR" else "CR", r.place.trim().lowercase(), r.account.trim().lowercase()).joinToString("|")
        val d = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return "axio:" + d.take(16).joinToString("") { "%02x".format(it) }
    }
}
