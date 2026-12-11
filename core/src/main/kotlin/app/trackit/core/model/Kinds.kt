package app.trackit.core.model

enum class TxnType {
    EXPENSE, INCOME, TRANSFER, REFUND,

    /** Paying a credit card bill: neither spend nor income (TX-10). */
    CARD_PAYMENT;

    /** Counts as neither spending nor income. */
    val isMove: Boolean get() = this == TRANSFER || this == CARD_PAYMENT
}

enum class TxnSource { MANUAL, SMS, IMPORT, RECURRING }

enum class AccountKind { BANK, CREDIT_CARD, DEBIT_CARD, WALLET, CASH, UPI }

enum class CategoryKind { SPEND, INCOME }

enum class BudgetMode { AMOUNT, FIXED, NONE }

/** The fixed palette that categories and tags pick from (design/README.md). */
object Palette {
    val choices: List<Long> = listOf(
        0xFFFF9F6B, 0xFFF5C04A, 0xFFB9E66A, 0xFF5FD4C8,
        0xFF6FD3F7, 0xFF7AA7FF, 0xFFB49CFF, 0xFFF08BC0,
    )
}
