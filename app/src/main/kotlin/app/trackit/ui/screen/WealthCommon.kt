package app.trackit.ui.screen

import app.trackit.core.model.Money
import app.trackit.core.wealth.ValuePoint
import app.trackit.data.AccountEntity
import app.trackit.data.HoldingValueEntity
import java.time.LocalDate

object WealthScreenMath {
    fun points(values: List<HoldingValueEntity>): List<ValuePoint> =
        values.map { ValuePoint(it.holdingId, LocalDate.parse(it.date), Money(it.valuePaise), Money(it.addedPaise)) }

    /** Account balances the user chose to count in net worth (WL-1). Credit card balances count as owed. */
    fun balances(accounts: List<AccountEntity>): Money = accounts.filter { it.includeInNetWorth && !it.archived && it.balancePaise != null }
        .fold(Money.ZERO) { a, acc ->
            val b = Money(acc.balancePaise!!)
            if (acc.kind == app.trackit.core.model.AccountKind.CREDIT_CARD) a - b else a + b
        }
}
