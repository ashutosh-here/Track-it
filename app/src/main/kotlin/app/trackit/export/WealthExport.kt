package app.trackit.export

import app.trackit.core.export.WealthLine
import app.trackit.core.export.WealthStatement
import app.trackit.core.export.WealthText
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.data.Repo
import app.trackit.data.emergencySources
import app.trackit.data.wealthItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The wealth part of an export (R7-18, R7-19): every holding and bank with its value, reach and emergency share. */
object WealthExport {
    suspend fun text(repo: Repo): WealthText {
        val items = repo.wealthItems()
        val holdings = withContext(Dispatchers.IO) { repo.db.wealth().holdings().associateBy { it.id } }
        val em = repo.emergencySources()
        val holdEm = em.filter { it.holding }.associate { it.id to it.counted }
        val accEm = em.filter { !it.holding }.associate { it.id to it.counted }
        val lines = items.map { x ->
            val h = if (x.holding) holdings[x.id] else null
            WealthLine(
                x.name, x.type, x.value, h?.let { Money(it.investedPaise) }, x.days, x.penalty,
                h?.maturityDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                emergency = (if (x.holding) holdEm[x.id] else accEm[x.id]) ?: Money.ZERO,
            )
        }
        val owed = withContext(Dispatchers.IO) {
            repo.db.accounts().all().filter { !it.archived && it.includeInNetWorth && it.kind == AccountKind.CREDIT_CARD }.sumOf { it.balancePaise ?: 0L }
        }
        return WealthText.of(WealthStatement.build(repo.today(), lines, Money(owed)))
    }
}
