package app.trackit.core.axio

import app.trackit.core.link.Confidence
import app.trackit.core.link.LinkFlag
import app.trackit.core.link.LinkKind
import app.trackit.core.link.LinkTxn
import app.trackit.core.link.Linker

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

data class AxioFile(val rows: List<AxioRow>, val skipped: Int)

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
        return AxioFile(rows, skipped)
    }

    private fun yesNo(v: String?): Boolean? = when (v?.trim()?.trimStart('\'')?.lowercase()) {
        "yes" -> true
        "no" -> false
        else -> null
    }

    fun parseTags(v: String?): List<String> =
        v.orEmpty().split(',', ';').map { it.trim().trimStart('#').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
}

/** An account found in an export (IM-6). */
data class AccountRef(val label: String, val bank: String, val kind: AccountKind, val last4: String?)

object AccountParser {
    private val last4 = Regex("""(\d{4})\s*$""")
    fun parse(text: String): AccountRef? {
        val t = text.trim().replace(Regex("""\s+"""), " ")
        if (t.isEmpty()) return null
        val digits = last4.find(t)?.groupValues?.get(1)
        val lower = t.lowercase()
        val kind = when {
            "credit" in lower -> AccountKind.CREDIT_CARD
            "debit" in lower -> AccountKind.DEBIT_CARD
            "wallet" in lower || "paytm" in lower || "amazon pay" in lower -> AccountKind.WALLET
            "cash" in lower -> AccountKind.CASH
            else -> AccountKind.BANK
        }
        var bank = t.replace(Regex("""(?i)\b(credit|debit|card|wallet)\b"""), " ")
        if (digits != null) bank = bank.removeSuffix(digits)
        bank = bank.replace(Regex("""\s+"""), " ").trim().ifEmpty { t }
        val label = when (kind) {
            AccountKind.CREDIT_CARD -> "$bank Card"
            AccountKind.DEBIT_CARD -> "$bank Debit"
            else -> bank
        }
        return AccountRef(label, bank, kind, digits)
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
    private val transferCats = setOf("transfer", "account transfer", "bill payment", "self transfer", "credit card payment")
    private val unknownCats = setOf("", "unknown", "other", "others", "uncategorized", "uncategorised", "axio")

    /** Lower-case letters and digits only, "&" as "and": "FOOD & DRINKS" ↔ "Food and drinks" (IM-4). */
    fun matchKey(name: String): String = name.lowercase().replace("&", " and ").filter { it.isLetterOrDigit() }

    /** "FOOD & DRINKS" → "Food and drinks". */
    fun displayName(axio: String): String {
        val s = axio.trim().replace("&", " and ").replace(Regex("""\s+"""), " ").lowercase()
        return s.replaceFirstChar { it.titlecase(Locale.ENGLISH) }
    }

    /**
     * @param existingCategories names of the user's categories, used for matching.
     * @param learned looks up a learned category name for a payee; used when Axio has none (AC-4).
     */
    fun plan(file: AxioFile, existingCategories: Collection<String>, learned: (payee: String) -> String? = { null }): ImportPlan {
        val existing = existingCategories.associateBy { matchKey(it) }
        val newCats = linkedMapOf<String, String>()
        val mapped = file.rows.map { r -> mapRow(r, existing, newCats, learned) }
        val linked = linkRows(file.rows, mapped)
        val txns = linked.txns
        val accounts = file.rows.mapNotNull { AccountParser.parse(it.account) }.distinctBy { it.label.lowercase() + it.last4 }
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

    private fun mapRow(r: AxioRow, existing: Map<String, String>, newCats: MutableMap<String, String>, learned: (String) -> String?): ImportedTxn {
        val catKey = r.category.lowercase().trim()
        val type = when {
            r.isDebit && r.expense != false -> TxnType.EXPENSE
            r.isDebit && catKey in transferCats -> TxnType.TRANSFER
            r.isDebit -> TxnType.EXPENSE
            r.income == true -> TxnType.INCOME
            catKey == "refund" -> TxnType.REFUND
            else -> TxnType.TRANSFER
        }
        val counts = type == TxnType.EXPENSE && r.expense != false
        val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.SPEND
        var fromSource = false
        val category: String? = when (type) {
            TxnType.TRANSFER, TxnType.REFUND -> null
            else -> if (catKey in unknownCats) {
                learned(r.place)
            } else {
                fromSource = true
                existing[matchKey(r.category)] ?: newCats.getOrPut(matchKey(r.category)) { displayName(r.category) }
            }
        }
        val time = r.time ?: LocalTime.NOON
        return ImportedTxn(
            type = type,
            amount = r.amount,
            at = LocalDateTime.of(r.date, time),
            payee = r.place,
            account = AccountParser.parse(r.account),
            category = category,
            categoryKind = kind,
            categoryFromSource = fromSource,
            tags = r.tags,
            note = r.note,
            countsInCap = counts,
            importKey = importKey(r),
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
        return Linked(out.filterNotNull(), bills, joined, questions)
    }

    fun importKey(r: AxioRow): String {
        val raw = listOf(r.date, r.time ?: "", r.amount.paise, if (r.isDebit) "DR" else "CR", r.place.trim().lowercase(), r.account.trim().lowercase()).joinToString("|")
        val d = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return "axio:" + d.take(16).joinToString("") { "%02x".format(it) }
    }
}
