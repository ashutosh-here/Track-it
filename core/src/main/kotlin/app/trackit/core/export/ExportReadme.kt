package app.trackit.core.export

/** What an export holds (R7-18). */
enum class ExportScope(val label: String) {
    SPENDS("Spends"), WEALTH("Wealth"), BOTH("Spends and wealth");

    val spends: Boolean get() = this != WEALTH
    val wealth: Boolean get() = this != SPENDS
}

/** One CSV column, as the README describes it (R7-20). */
data class ColumnDoc(val name: String, val meaning: String)

/** One CSV file in the zip. */
data class FileDoc(val file: String, val about: String, val columns: List<ColumnDoc>)

/**
 * R7-20: the README that goes in the CSV zip. It says what each file holds and what every column means, in plain
 * words, so a person or another program (an AI included) reads the data correctly.
 */
object ExportReadme {
    val transactions = FileDoc(
        "transactions", "Every spend, income, refund and move of money in the chosen period, newest first. One row each.",
        listOf(
            ColumnDoc("date", "Day it happened, as YYYY-MM-DD."),
            ColumnDoc("time", "Time of day, 24-hour HH:MM."),
            ColumnDoc("type", "expense = money spent; income = money received; refund = money back on a spend, which lowers spending; transfer = money moved between the owner's own accounts or into an investment, neither spent nor earned; card_payment = paying a credit card bill, neither spent nor earned."),
            ColumnDoc("amount", "Amount in Indian rupees (INR), always positive, two decimals. The type says which way it went."),
            ColumnDoc("payee", "Who was paid, or who paid. May be empty."),
            ColumnDoc("account", "The account the money left (or, for income, arrived in): its name and the last 4 digits where known."),
            ColumnDoc("to_account", "For transfers only: the account the money went to. Empty otherwise."),
            ColumnDoc("category", "The owner's category, such as Groceries or Rent. Empty for transfers."),
            ColumnDoc("tags", "The owner's tags, separated by a semicolon (;). May be empty."),
            ColumnDoc("note", "The owner's free-text note. May be empty."),
            ColumnDoc("counts_as_spending", "yes when this row adds to spending (expense) or takes from it (refund); no for income and moves."),
            ColumnDoc("investment", "bank = money put into an investment from a bank account; salary = cut from salary before take-home; empty otherwise."),
            ColumnDoc("source", "How it was recorded: manual, sms, import or recurring."),
        ),
    )
    val holdings = FileDoc(
        "holdings", "Everything the owner holds as wealth, one row per holding, as it stands on the export date.",
        listOf(
            ColumnDoc("name", "The holding's name."),
            ColumnDoc("type", "Kind of holding, such as Fixed deposit, Mutual fund or SIP, EPF and VPF, or one the owner made."),
            ColumnDoc("group", "Broad group: deposit, market, retirement, physical, other."),
            ColumnDoc("invested", "Money put in so far, in INR."),
            ColumnDoc("worth", "Latest known value, in INR."),
            ColumnDoc("worth_on", "Date the latest value was recorded, YYYY-MM-DD."),
            ColumnDoc("share_of_wealth_pct", "This holding's share of total wealth, in percent."),
            ColumnDoc("repeating_amount", "Amount put in each time it repeats, in INR. Empty when it does not repeat."),
            ColumnDoc("repeats", "How often: weekly, monthly, yearly, or every N days, weeks, months or years. Empty when it does not repeat."),
            ColumnDoc("paid_from", "Where repeating money comes from: the bank account's name, or 'salary' when it is cut from pay before take-home."),
            ColumnDoc("start", "Start date, YYYY-MM-DD. May be empty."),
            ColumnDoc("tenure", "Length of each term, such as '1 year'; 'No end' when it has none."),
            ColumnDoc("matures", "Maturity date, YYYY-MM-DD. Empty when it has no end."),
            ColumnDoc("at_maturity", "What happens at maturity: reinvest, to_account (paid into a bank) or nothing."),
            ColumnDoc("rate_pct", "Yearly interest rate in percent, where known."),
            ColumnDoc("units", "Units held, where known."),
            ColumnDoc("reach", "How quickly the money can be taken out: Same day, Next day, N days or Locked."),
            ColumnDoc("emergency", "Amount of this holding counted as emergency money, in INR. 0 when none."),
            ColumnDoc("notes", "The owner's notes."),
        ),
    )
    val accounts = FileDoc(
        "accounts", "Bank accounts, cards, wallets and cash.",
        listOf(
            ColumnDoc("name", "The account's name."),
            ColumnDoc("bank", "Bank or issuer."),
            ColumnDoc("kind", "bank, credit_card, debit_card, wallet, cash or upi."),
            ColumnDoc("last4", "Last 4 digits, where known."),
            ColumnDoc("balance", "Last known balance in INR; for a credit card, the amount owed. May be empty."),
            ColumnDoc("balance_on", "Date of that balance, YYYY-MM-DD."),
            ColumnDoc("emergency", "Amount of this account counted as emergency money, in INR."),
        ),
    )
    val repeating = FileDoc(
        "repeating", "Bills, subscriptions, income and investments that repeat.",
        listOf(
            ColumnDoc("name", "The item's name."),
            ColumnDoc("kind", "bill, subscription, investment, income or transfer."),
            ColumnDoc("amount", "Amount each time, in INR."),
            ColumnDoc("repeats", "How often, as for holdings."),
            ColumnDoc("day", "Day of the month (or of the week for weekly items) it falls on."),
            ColumnDoc("starts", "First date, YYYY-MM-DD."),
            ColumnDoc("ends", "Last date, YYYY-MM-DD; empty for no end."),
            ColumnDoc("account", "Account it is paid from or into."),
            ColumnDoc("paid_from", "For investments: bank or salary."),
            ColumnDoc("category", "Category, for spends."),
            ColumnDoc("adds_to", "For investments: the holding it adds to."),
            ColumnDoc("tags", "Tags separated by a semicolon (;)."),
            ColumnDoc("paused", "yes when paused."),
        ),
    )

    fun files(scope: ExportScope): List<FileDoc> = buildList {
        if (scope.spends) add(transactions)
        if (scope.wealth) { add(holdings); add(accounts) }
        add(repeating)
    }

    fun text(scope: ExportScope, period: String, made: String, names: Map<String, String> = emptyMap()): String = buildString {
        appendLine("# Track-it export")
        appendLine()
        appendLine("What it holds: ${scope.label.lowercase()}. Period: $period. Made on $made.")
        appendLine()
        appendLine("All files are CSV in UTF-8, comma separated, with a header row. Amounts are Indian rupees (INR) with two")
        appendLine("decimals and no currency sign or thousands separator. Dates are YYYY-MM-DD. Empty means not known or not set.")
        appendLine()
        appendLine("How to read the numbers: spending = expenses minus refunds. Transfers and card payments are money moving")
        appendLine("between the owner's own accounts, so they are neither spending nor income. Money left = income minus")
        appendLine("spending minus investments paid from a bank. Investments cut from salary were never part of the income here.")
        for (f in files(scope)) {
            appendLine()
            appendLine("## ${names[f.file] ?: "${f.file}.csv"}")
            appendLine()
            appendLine(f.about)
            appendLine()
            appendLine("| Column | Meaning |")
            appendLine("| --- | --- |")
            for (c in f.columns) appendLine("| ${c.name} | ${c.meaning.replace("|", "/")} |")
        }
    }
}
