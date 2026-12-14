package app.trackit.export

import app.trackit.core.export.CsvAccount
import app.trackit.core.export.CsvHolding
import app.trackit.core.export.CsvRepeat
import app.trackit.core.export.CsvTables
import app.trackit.core.export.CsvTxn
import app.trackit.core.export.ExportScope
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.period.DateRange
import app.trackit.core.wealth.Liquidity
import app.trackit.data.RecurringKind
import app.trackit.data.Repo
import app.trackit.data.cashBalanceNow
import app.trackit.data.cashId
import app.trackit.data.emergencySourcesNow
import app.trackit.data.reachDays
import app.trackit.ui.screen.Lookups
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * EX-1, R7-18, R7-20: spends, wealth or both as CSV files with a README that explains every column, in one zip.
 * Call off the main thread.
 */
object CsvExport {
    fun build(repo: Repo, scope: ExportScope, range: DateRange, periodLabel: String): Map<String, String> {
        val db = repo.db
        val clock = repo.clock
        val accounts = db.accounts().all().associateBy { it.id }
        val cats = db.categories().all().associateBy { it.id }
        val holdings = db.wealth().holdings().filter { !it.archived }
        val types = db.wealth().types().associateBy { it.id }
        val rules = db.recurring().all()
        val invest = rules.filter { it.rule.kind == RecurringKind.INVESTMENT }.associateBy { it.rule.id }
        fun acc(id: Long?) = id?.let(accounts::get)?.let { a -> if (a.last4 != null) "${Lookups.accountName(a)} ${a.last4}" else Lookups.accountName(a) } ?: ""

        val txns = if (!scope.spends) emptyList() else db.txns().allWithTags().mapNotNull { t ->
            val at = clock.dateTime(t.txn.atMillis)
            if (at.toLocalDate() !in range) return@mapNotNull null
            CsvTxn(
                at, t.txn.type, Money(t.txn.amountPaise), t.txn.payee, acc(t.txn.accountId), acc(t.txn.toAccountId),
                t.txn.categoryId?.let(cats::get)?.name, t.tags.map { it.name }, t.txn.note,
                if (t.txn.recurringId != null && t.txn.recurringId in invest) PaidFrom.BANK else null, t.txn.source.name,
            )
        }

        val emergency = repo.emergencySourcesNow()
        val holdEm = emergency.filter { it.holding }.associate { it.id to it.counted }
        val accEm = emergency.filter { !it.holding }.associate { it.id to it.counted }
        val values = db.wealth().values().groupBy { it.holdingId }
        val hold = if (!scope.wealth) emptyList() else holdings.map { h ->
            val last = values[h.id]?.maxByOrNull { it.date }
            val type = types[h.assetTypeId]
            val typeName = type?.name ?: "Other"
            val r = invest.values.firstOrNull { it.rule.holdingId == h.id && !it.rule.paused }?.rule
            CsvHolding(
                h.name, typeName, type?.group?.name?.lowercase() ?: "other", Money(h.investedPaise), last?.let { Money(it.valuePaise) },
                last?.date?.let(LocalDate::parse), r?.let { Money(it.amountPaise) },
                r?.let { CsvTables.repeatsLabel(it.unit, if (it.unit == "MONTH") it.everyMonths else it.step) },
                r?.let { if (it.paidFrom == PaidFrom.SALARY.name) "salary" else acc(it.accountId).ifBlank { "bank" } },
                h.startDate?.let(LocalDate::parse), h.tenureMonths, h.maturityDate?.let(LocalDate::parse),
                h.atMaturity.takeIf { it != "NONE" }?.lowercase(), h.rateBp?.let { java.math.BigDecimal(it).movePointLeft(2).toPlainString() },
                h.units, Liquidity.label(h.reachDays(typeName), Liquidity.penalty(typeName)), holdEm[h.id] ?: Money.ZERO, h.notes,
            )
        }
        val cash = repo.cashId()
        val accs = if (!scope.wealth) emptyList() else accounts.values.filter { !it.archived }.map { a ->
            val bal = if (a.id == cash) (if (a.balanceAt != null) repo.cashBalanceNow() else null) else a.balancePaise?.let(::Money)
            CsvAccount(Lookups.accountName(a), a.bank, a.kind.name, a.last4, bal, a.balanceAt?.let { clock.dateTime(it).toLocalDate() }, accEm[a.id] ?: Money.ZERO)
        }
        val hById = holdings.associateBy { it.id }
        val rec = rules.map { r ->
            val e = r.rule
            CsvRepeat(
                e.name, e.kind.name, Money(e.amountPaise), CsvTables.repeatsLabel(e.unit, if (e.unit == "MONTH") e.everyMonths else e.step), e.dayOfMonth,
                e.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, e.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                acc(e.accountId), if (e.kind == RecurringKind.INVESTMENT) e.paidFrom.lowercase() else null,
                e.categoryId?.let(cats::get)?.name, e.holdingId?.let(hById::get)?.name, r.tags.map { it.name }, e.paused,
            )
        }
        return CsvTables.files(scope, periodLabel, clock.today().toString(), txns, hold, accs, rec)
    }

    /** The files as one zip. */
    fun zip(files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, text) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
