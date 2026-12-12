package app.trackit.ui.screen

import androidx.compose.ui.graphics.Color
import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.data.AccountEntity
import app.trackit.data.CategoryEntity
import app.trackit.data.Clock
import app.trackit.data.TagEntity
import app.trackit.data.TxnWithTags
import app.trackit.core.model.AccountKind
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.TxnRowData
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.colorOf

/** Names and colours of categories, tags and accounts, for building list rows. */
data class Lookups(
    val categories: Map<Long, CategoryEntity> = emptyMap(),
    val tags: Map<Long, TagEntity> = emptyMap(),
    val accounts: Map<Long, AccountEntity> = emptyMap(),
) {
    fun accountLabel(id: Long?): String? = id?.let { accounts[it] }?.let(::accountName)

    fun row(t: TxnWithTags, clock: Clock, showTime: Boolean): TxnRowData {
        val e = t.txn
        val cat = e.categoryId?.let { categories[it] }
        val at = clock.dateTime(e.atMillis)
        val parts = buildList {
            when (e.type) {
                TxnType.TRANSFER -> add("Transfer")
                TxnType.CARD_PAYMENT -> add("Card payment")
                TxnType.REFUND -> add("Refund")
                else -> Unit
            }
            when (e.type) {
                // A move names both ends, so it doesn't read like a spend from one account.
                TxnType.TRANSFER, TxnType.CARD_PAYMENT -> accountLabel(e.accountId)?.let { add("from $it") }
                else -> accountLabel(e.accountId)?.let { add(it) }
            }
            // Today's items show the time; older ones, as on Home's Recent list, show the day instead.
            if (showTime) clock.today().let { today -> add(if (at.toLocalDate() == today) Fmt.time(at) else Fmt.date(at.toLocalDate(), today)) }
        }
        return TxnRowData(
            id = e.id,
            title = when {
                e.type == TxnType.TRANSFER && (e.payee.isBlank() || e.payee == "Transfer") ->
                    accountLabel(e.toAccountId)?.let { "To $it" } ?: "Transfer"
                e.type == TxnType.CARD_PAYMENT && (e.payee.isBlank() || e.payee == "Credit card bill") ->
                    accountLabel(e.toAccountId)?.let { "$it bill" } ?: "Credit card bill"
                else -> e.payee.ifBlank { cat?.name ?: "Transaction" }
            },
            subtitle = parts.joinToString(" · "),
            amount = Money(e.amountPaise),
            type = e.type,
            color = if (e.type.isMove) Ink.textSecondary else cat?.let { colorOf(it.color) } ?: Ink.textSecondary,
            icon = if (e.type.isMove) "swap" else cat?.icon?.ifBlank { null } ?: "dots",
            tags = t.tags.map { it.name to colorOf(it.color) },
        )
    }

    companion object {
        fun of(c: List<CategoryEntity>, t: List<TagEntity>, a: List<AccountEntity>) =
            Lookups(c.associateBy { it.id }, t.associateBy { it.id }, a.associateBy { it.id })

        fun accountName(a: AccountEntity): String = when (a.kind) {
            AccountKind.CASH -> a.name
            // A name the owner gave is shown as it is (R3-6); a name read from SMS gets its digits.
            else -> if (a.origName == null && a.last4 != null && !a.name.contains(a.last4)) "${a.name} ${a.last4}" else a.name
        }
    }
}

fun Color.Companion.of(argb: Long) = colorOf(argb)
