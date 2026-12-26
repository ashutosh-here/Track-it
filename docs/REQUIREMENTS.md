# Track-it: requirements

Track-it is one Android app for two jobs that usually need two apps: tracking what you spend,
and tracking what you own. It runs entirely on the phone, reads bank SMS to pick up
transactions, and backs itself up, encrypted, to the owner's Google Drive every night.

This document says **what** the app must do. `DESIGN.md` says how it is built and
`TESTING.md` says how each requirement is checked. Every requirement has an ID
(for example `TX-3`) that the other two documents refer to.

The approved screens are in [`design/`](../design/README.md). Where this document and a
screen disagree, this document wins and the screen is updated.

## 1. Scope and principles

| ID | Requirement |
|----|-------------|
| P-1 | Android only, installed by sideloading an APK. No Play Store listing is needed. |
| P-2 | Fully local. No account, no login, no server of ours, no analytics, no ads. The only network use is the owner's own Google Drive backup. |
| P-3 | One user per install. |
| P-4 | Dark mode only, in the Warm ink look (see `design/README.md`). |
| P-5 | Indian rupees only. Amounts shown with Indian digit grouping (₹12,34,567). Amounts are stored exactly (in paise), never as floating point. |
| P-6 | Everything the user sets can be changed later: income, spending cap, budgets, categories, tags, accounts, repeating items, asset values. |
| P-7 | The app works without SMS access; every transaction can be entered by hand. |
| P-8 | Open source. The repository holds no real personal data; tests and docs use sample data only. |

## 2. First run (screens 01–04)

| ID | Requirement |
|----|-------------|
| ON-1 | Welcome explains the app and its privacy promises, and offers **Get started** or **Restore from a backup**. |
| ON-2 | Step 1, bank SMS: asks for SMS permission, scans the inbox for known bank, card, wallet and UPI senders, shows the ones found and lets the user pick which to read. Can be skipped. |
| ON-3 | Step 2, Axio import: pick an Axio CSV export and import it (see IM-*). Shows counts before importing. Can be skipped. |
| ON-4 | Step 3, monthly plan: monthly income, spending cap, and the split between invest, spend and keep in bank. Shows that all of it can be changed later. |
| ON-5 | Finishing setup opens Home. Onboarding is shown only once. |

## 3. Transactions

| ID | Requirement |
|----|-------------|
| TX-1 | A transaction has: type (expense, income, transfer, refund), amount, date and time, payee or source, account, category, zero or more tags, note, source (manual, SMS, import, repeating), and a *count in spending cap* switch. |
| TX-2 | **Add** (screen 07): type selector, large amount entry, payee, category chips with **+ New**, multi-select tag chips with **+ New tag**, date and time picker (any date, past or future), account picker, free-text note, and *Repeat this every month*. |
| TX-3 | Amount must be greater than zero; at most two decimal places. Save is disabled until amount and category are set (category is optional for transfers). |
| TX-4 | **Edit** (screen 08): every field of any transaction can be changed, including ones from SMS or import. Delete asks for confirmation and can be undone for a few seconds. |
| TX-5 | *Count in my spending cap* defaults on for expenses and can be turned off for one-off costs. Transfers never count. Refunds reduce spending in their category. |
| TX-6 | **Spends** (screen 06): a period picker (This month, 3 months, 6 months, 1 year, Custom start and end date) with spent and came-in totals for the period, filter chips for type and for each tag, a search, and transactions grouped by day with a day total. |
| TX-9 | **Spending breakdown** (screen 22): for the chosen period, totals (spent, came in, average a month), a bar for each month, and the split by category, by tag and by account, each with amount, share and count. Tapping a row opens Spends filtered to it. Transfers and card bill payments are never in these totals. |
| TX-7 | Home shows the latest few transactions with a **See all** link to Spends. |
| TX-8 | A transfer between two of the user's own accounts is recorded once and is neither spending nor income. |
| TX-10 | Transaction types are expense, income, refund (cashback included), transfer and **card payment** (paying a credit card bill). Refunds lower spending in their category. Card payments, like transfers, are neither spending nor income, because the card purchases were already counted. |

## 4. Categories and tags (screens 10–11)

| ID | Requirement |
|----|-------------|
| CT-1 | The user can create, rename, recolour, reorder, archive and delete categories. A category has a name, a colour from the palette, an icon letter, a kind (spending or income) and a monthly budget that is an amount, *Fixed* (covered by repeating items) or *No budget*. |
| CT-2 | Sensible starter categories exist on first run (Food and dining, Groceries, Rent, Travel, Shopping, Bills, Subscriptions, Health, Salary, Other income) and are editable like any other. |
| CT-3 | Deleting a category that is in use asks which category its transactions move to. |
| CT-4 | Tags are separate from categories and cut across them: one transaction can have many tags (for example Home and Flat on one grocery bill). |
| CT-5 | The user can create, rename, recolour and delete tags. A tag has a name, a colour and optionally the categories it is suggested for. Suggested tags appear first when that category is picked, but any tag can go on anything. |
| CT-6 | New tag and new category can be created from inside Add and Edit without leaving the form. |
| CT-7 | Names are unique (case-insensitive) within categories and within tags. |

## 5. Plan and budgets (screen 12)

| ID | Requirement |
|----|-------------|
| PL-1 | Monthly income, spending cap and the invest / spend / keep split are editable at any time. A change applies from the current month; past months keep their own figures. |
| PL-2 | **Free to spend this month** = spending cap − fixed repeating bills this month − flexible spending so far this month (transactions that count in the cap and are not repeating bills). It can go negative, and is then shown in coral. |
| PL-3 | Home and Plan show free to spend, the days left in the month and a suggested daily amount (free to spend ÷ days left, today included). |
| PL-4 | Per-category budgets show spent against budget, with a bar that turns coral past 100%. |
| PL-5 | Repeating investments are not spending: they never reduce free to spend. |

## 6. Repeating items (screens 13–14)

| ID | Requirement |
|----|-------------|
| RC-1 | A repeating item has a name, type (expense, investment, transfer, income), amount, category, tags, account, schedule (monthly on a day, or yearly on a date; *every N months* allowed), start date, optional end date or count, and an optional yearly rise (percent, applied every year in a chosen month, for example rent +10% every January). |
| RC-2 | On or after its due day the app posts the transaction by itself when *Post it without asking* is on; otherwise it appears in the review queue. A missed run (phone off) posts on the next app start or background run, once per due date, never twice. |
| RC-3 | When an SMS arrives that matches a repeating item (same account, amount within 2%, within 3 days of the due date), it is linked to it instead of creating a second transaction. |
| RC-4 | Repeating bills and subscriptions are set aside from the spending cap at the start of the month (PL-2) and do not reduce it again when posted. |
| RC-5 | The repeating list groups items into bills, subscriptions and investments with monthly totals, shows the next due date and marks anything due within 7 days. |
| RC-6 | A repeating item can be paused, stopped (ended today) or edited; edits apply to future postings only. |
| RC-7 | Subscriptions detected from SMS (e-mandate, standing instruction, auto-debit) are offered as new repeating items (*Track monthly* on the review screen). |

## 7. Bank SMS detection (screens 02, 09)

| ID | Requirement |
|----|-------------|
| SM-1 | Reads only messages from senders the user has enabled. Nothing from SMS ever leaves the phone. |
| SM-2 | Understands debit and credit alerts from the major Indian banks and cards: at least SBI, HDFC, ICICI, Axis, Kotak, Union Bank, Bank of Baroda, PNB, Canara, IndusInd, Yes Bank, IDFC First, AU Small Finance, Federal, and the main wallets and UPI apps (Paytm, Amazon Pay, PhonePe), via sender-ID matching (for example `XX-HDFCBK-S`). Unknown senders that look like bank alerts are handled by a generic parser. |
| SM-3 | From each message it extracts, where present: amount, debit or credit, account or card last four digits, payee or source, UPI reference, available balance, and date. Instrument type is detected: bank account, credit card, debit card, UPI, wallet, auto-debit (e-mandate / NACH / standing instruction). |
| SM-4 | Ignores OTPs, promotional messages, declined or failed transactions, payment reminders, statements and "amount due" messages. |
| SM-5 | New SMS are handled as they arrive and also by a catch-up scan of the inbox (on first setup, and every few hours in case one was missed). The same message is never imported twice. |
| SM-6 | Detected transactions go into a **review queue** (screen 09). Each can be confirmed, re-categorised, re-tagged, marked as a transfer between own accounts, turned into a repeating item, or dismissed. **Confirm all** confirms the rest. |
| SM-7 | The app suggests the category from the payee, learning from the user's previous choices for the same payee (see AC-*). |
| SM-8 | **Own-account transfers:** a debit from one of the user's accounts and a credit of the same amount into another of their accounts within 30 minutes are joined into one transfer. A UPI or NEFT payment to a VPA or account the app knows is the user's own is a transfer even when the other side's SMS is missing. |
| SM-11 | **Card bills:** a bank debit that names a credit card ("towards your card", "CC payment", "credit card bill") and the card's "payment received" credit are joined into one card payment. A card's payment-received credit on its own is a card payment, never income. |
| SM-12 | **Sure or not:** a match is made by itself only when it is sure (exact amount, both accounts known, and the message names a transfer, the other account or the card). Any other match is shown on the review queue and on Income and transfers (screen 25) as a question; the user's answer is remembered for the same pair of accounts and sender. Wrong joins can always be undone. |
| SM-13 | **Salary and other income:** every credit that is not a refund, transfer or card payment is income. When the user marks a credit as Salary (or any income category), later credits from the same sender into the same account get that category by themselves, whatever the amount. Recognised income is listed on screen 25. |
| SM-14 | **Notifications** (screen 24): each transaction found in an SMS shows a notification with the amount, payee, account, the category and tags it was given, and, for spends, the month's spending against the cap. A transfer or card payment says so and is not shown as a spend. Actions: *Change category* opens the transaction (or its review card), *Looks right* confirms it and closes the notification. Several within a few minutes are grouped into one notification. |
| SM-15 | Notification permission (Android 13 and newer) is asked during SMS setup. Settings has a switch for these notifications and a choice of all transactions or spends only. |
| SM-9 | Accounts and cards are created automatically from SMS (bank + last four digits) and can be renamed. The last balance seen in an SMS is kept as the account's balance. |
| SM-10 | Optional: automatically confirm SMS transactions whose payee already has a learned category (off by default). |

## 8. Axio import (screen 03)

| ID | Requirement |
|----|-------------|
| IM-1 | Imports the Axio CSV export, whose data rows follow a header row `DATE, TIME, PLACE, AMOUNT, DR/CR, ACCOUNT, EXPENSE, INCOME, CATEGORY, TAGS, NOTE`. The preamble above the header and the "POWERED BY axio" footer are ignored. |
| IM-2 | Amounts may contain thousands separators and decimals. Dates are `yyyy-MM-dd`, times `hh:mm a`. |
| IM-3 | Mapping: DR with EXPENSE = Yes → expense. DR with EXPENSE = No → expense that does not count in the cap, unless the category is a transfer or bill payment, then transfer. CR with INCOME = Yes → income. CR in category REFUND → refund. Any other CR → transfer in. |
| IM-4 | Axio categories are matched to the user's categories by name, ignoring case and punctuation; unmatched ones are created as new categories and listed so the user can merge them later. |
| IM-5 | TAGS like `#Flat, #Online` become the tags Flat and Online, created if missing. |
| IM-6 | ACCOUNT like `HDFC credit 4417` becomes an account (bank, type, last four). |
| IM-7 | Shows a preview (count, date range, expenses, income, transfers, tags, unmatched categories) before importing. Re-importing an overlapping export does not create duplicates (same date, time, amount, payee and account). |
| IM-8 | Rows that cannot be read are skipped and counted, never crash the import. |
| IM-9 | After import, the same card bill and own-account transfer checks (SM-8, SM-11) run over the imported history: a card bill payment that Axio logged as a spend becomes a card payment, and a debit and credit pair between the user's accounts becomes one transfer, so past months are not counted twice. The preview says how many were found. |

## 8a. Smart categorisation

| ID | Requirement |
|----|-------------|
| AC-1 | When the user sets or changes the category (and tags) of a transaction, the app remembers that choice for that payee. The next transaction to the same payee gets the same category and tags filled in automatically, whatever the amount. |
| AC-2 | The payee is recognised by, in this order: the UPI ID (VPA, for example `name@okaxis` or `98xxxxxx10@ybl`), then the cleaned merchant or person name, then the fixed wording of the message once amounts, dates, reference numbers and balances are removed. The first one that has a remembered choice wins. |
| AC-3 | The latest choice wins: correcting the category on a later transaction updates what is remembered. The user can see and delete remembered choices (Settings → Smart categories). |
| AC-4 | It applies to SMS-detected transactions (the review queue shows the category already picked, with a small *auto* mark), to Axio imports (for rows whose Axio category is missing, UNKNOWN or OTHER) and to manual entries (typing a known payee fills the category and tags, which the user can still change). |
| AC-5 | Auto-filled choices are never forced: every one can be changed before or after saving, and changing it teaches the app (AC-3). |
| AC-6 | Learning stays on the phone and is included in the encrypted backup. |

## 9. Wealth (screens 15–18)

| ID | Requirement |
|----|-------------|
| WL-1 | Net worth = sum of all holdings' current values (plus account balances the user chooses to include), minus loans if the user adds any. |
| WL-2 | Built-in asset types, grouped: **Market** (mutual fund or SIP, stocks, ETFs, government bonds, corporate bonds, sovereign gold bonds), **Deposits and cash** (fixed deposit, recurring deposit, savings account, cash at home, post office schemes, money lent), **Retirement** (EPF and VPF, PPF, NPS), **Other** (gold or silver, property, crypto, insurance with returns, P2P lending). The user can add their own types. |
| WL-3 | A holding has a name, type, amount invested, current value, value date, optional units, optional maturity date and rate, optional linked repeating contribution (SIP, RD, PPF), notes, and whether it counts as reachable within a day (for the emergency fund). |
| WL-4 | Values are updated by hand; each update is kept as a dated snapshot so growth can be charted. Optional monthly reminder to update values. |
| WL-5 | Repeating investments (SIP, RD) add to *invested* on each posting; their SMS debits are counted as investing, not spending. |
| WL-6 | Wealth screen shows net worth, change this month and this year, an allocation bar by group, an emergency fund check (reachable money ÷ monthly essential spending, against a target in months, default 6), and every holding with value and share of total. |
| WL-7 | Growth screen charts net worth over 6M / 1Y / 3Y / All, splits the change into money put in and market growth, and shows growth by type. |
| WL-8 | Fixed and recurring deposits show maturity date and estimated maturity value. |
| WL-9 | The Wealth screen has the same period picker as Spends. It shows net worth at the start and end of the period, the change, and each holding's change over the period. |

## 10. Monthly report (screen 19)

| ID | Requirement |
|----|-------------|
| RP-1 | For any past month: income, invested, spent, left over and their shares of income; spending by week against the cap; top categories. |
| RP-2 | A short line at the top says what share of pay was kept (invested or left in the bank). |

## 11. Security and backup (screens 20–21)

| ID | Requirement |
|----|-------------|
| SC-1 | The database on the phone is encrypted. Its key lives only in the Android Keystore. |
| SC-2 | Optional app lock with fingerprint or the phone's screen lock, after a chosen idle time (immediately, 1, 5 or 15 minutes). |
| SC-3 | Screens are hidden in the recent-apps view when app lock is on. |
| BK-1 | Backup to the user's own Google Drive, in a Track-it folder, every night at a time the user sets (default 2:00 AM). Options: only on Wi-Fi, only while charging. **Back up now** runs one immediately. |
| BK-2 | *Replaced in round 5 by R5-4 … R5-8.* Was: Every backup is encrypted on the phone with AES-256-GCM before it is uploaded. |
| BK-3 | *Replaced in round 5 by R5-4 … R5-8.* Was: The backup key is protected by a passphrase the user sets once (minimum 10 characters) and by a recovery key shown once at setup. The phone keeps the key in the Android Keystore, so nightly backups need nothing from the user. |
| BK-4 | *Replaced in round 5 by R5-4 … R5-8.* Was: Restore (on a new phone or from Welcome) asks for the passphrase or the recovery key. A wrong passphrase gives a clear error and changes nothing. |
| BK-5 | *Replaced in round 5 by R5-4 … R5-8.* Was: The last 7 nightly backups and the last of each month are kept on Drive; older ones are deleted. |
| BK-6 | Backup status (last success, size, next run, last error) is shown on the Backup screen and in Settings. A failed nightly backup is retried, and after 3 nights of failure a notification says so. |
| BK-7 | *Replaced in round 5 by R5-4 … R5-8.* Was: Changing the passphrase re-protects the key; old backups stay readable with the old passphrase or the recovery key. |
| EX-1 | **Export everything as CSV** writes transactions, holdings and repeating items to files the user picks. |
| EX-2 | **Export as PDF** (screen 23): the user picks a date range (quick choices or From and To), optionally narrows to some categories or tags, and chooses whether income and moves between accounts are included. The PDF opens with the period, totals and a category summary, then lists every transaction with date and time, payee, account, category, tags, note and amount, with page numbers. It can be saved through the system file picker or shared. Nothing is uploaded. |

## 12. Non-functional

| ID | Requirement |
|----|-------------|
| NF-1 | Android 8.0 (API 26) and newer. |
| NF-2 | Opens to Home in under 1.5 seconds on a mid-range phone with 10,000 transactions. Lists scroll smoothly. |
| NF-3 | Touch targets at least 44 points; text meets WCAG AA contrast on the dark background; screens read correctly with TalkBack. |
| NF-4 | No crash on malformed SMS, CSV or backup files. |
| NF-5 | Every push to `main` builds a debug APK and runs the tests in GitHub Actions; the APK can be downloaded from the run. |

## 13. Build stages

1. Transactions, manual add and edit, categories and tags, Axio import, plan and budgets, Home and Spends, smart categorisation for manual entries and imports.
2. Repeating items.
3. Bank SMS detection and the review queue, with smart categorisation of SMS transactions.
3a. Period filters and breakdown, salary and income recognition, own-account transfers and card bills (SMS and import), transaction notifications, PDF export.
4. Wealth, growth charts and the monthly report.
5. App lock, encrypted database, nightly encrypted Google Drive backup and restore, CSV export.

## 14. Round 2: fixes from testing 0.1.39 on a real phone

These come from the owner's first test of 0.1.39 with a real Axio history and a real SMS inbox.
Where they disagree with an earlier section, this section wins. The corrected screens are on the
"E · Round 2" page of the design canvas and in [`design/v2/`](../design/v2/README.md).

### 14.1 Data correctness

| ID | Requirement |
|----|-------------|
| R2-1 | **Banks are a known list.** SMS setup lists only senders in a curated directory of Indian banks, card issuers and wallets (sender header → bank). Brokers, telecoms, food apps, lenders and shops (for example Angel One, Dhan, Jio, Swiggy) are never shown as banks. Unknown senders that look like money messages go under "Other senders", off by default, labelled by their header only. |
| R2-2 | **One account per real account.** An account is identified by bank + kind (savings, credit card, wallet, cash) + last 4 digits. Axio account strings ("HDFC credit 4417", "Union Bank  1188", "SBI credit XX42") are normalised to that key before matching, so the import and SMS share accounts. Masked numbers ("XXXX", "XX42") match an account of the same bank and kind whose last digits fit; if more than one fits, the import asks. |
| R2-3 | **Merge accounts.** Accounts can be merged from the account list: pick two or more, choose which name stays; all transactions, balances and repeating items move to it. The app offers merges it is sure of (same bank, kind and last 4) after import and after SMS setup. |
| R2-4 | **No fake accounts.** A merchant or wallet name taken from an Axio account column (for example "Swiggy Money Unknown") becomes a wallet only if the user keeps it at import; a "Spends" bucket like "CASH Spends" maps to the Cash wallet (R2-5). |
| R2-5 | **Cash wallet.** Wealth has one Cash wallet with a balance the user sets. A cash expense lowers it, cash income or an ATM withdrawal raises it, and an edit or delete puts it back. Its balance counts in net worth. |
| R2-6 | **Net worth shows its sources.** Net worth = account balances counted in net worth + cash + holdings − card dues (when entered). Tapping it lists every part with where the number came from (last SMS balance and its date, entered by hand, or holding value). An account with no known balance shows "No balance yet" and adds nothing. |
| R2-7 | **Growth needs history.** The app records a net-worth snapshot each day it opens. "Up in 1 year" and the growth chart use these snapshots plus holding history; until there is history the screen says "Growth shows after a few weeks", not "₹0 up". |
| R2-8 | **Emergency fund is checked against real numbers.** The emergency check uses only savings accounts, cash and liquid holdings the user marks as emergency money, against 6 × fixed monthly costs. It never says "covered" when that total is unknown. |
| R2-9 | **"Paid from" is required** for expense, income and transfer (both sides for a transfer). Save stays disabled until it is set, and the last used account is preselected. |
| R2-10 | **Income from Axio.** Axio's INCOME column is not trusted (it is "No" on every row in real exports). A CR row is income when its category is an income category (Salary, Investment returns, Interest, Cashback), a refund when its category is Refund, a transfer when its category is a transfer (Account transfer, Self transfer), and a card bill payment when its category is Bill payment or its account is a card. A bare "CREDIT" category goes to Miscellaneous as income. |
| R2-11 | **Map categories at import.** Before an Axio import is saved, every Axio category not already known is listed with the suggested match: "Merge into" an existing category (with its icon and colour) or "Create new" (pick icon and colour). Nothing is created as "merge later". |
| R2-12 | **No "No category".** Every transaction has a category; anything without one goes to **Miscellaneous**, which cannot be deleted. |
| R2-13 | **No placeholder payees.** An Axio PLACE that is a placeholder ("CASH SPENT", "UPI", "NEFT", blank) is not used as a payee name or a learning key. The payee falls back to the note, then the category name. |
| R2-14 | **No double rows.** An SMS transaction that matches an imported or auto-posted transaction (same account, same amount, within 2 days) is linked to it, never added again. A repeating item auto-posts only when no matching transaction exists for that due date. |
| R2-15 | **Fixed costs come from history.** Plan/Insights fixed monthly costs = repeating items + categories marked Fixed (Rent, bills, subscriptions). After import the app suggests repeating items for payments that recur monthly with a similar amount (for example rent), and asks before creating them. |
| R2-16 | **Search is instant.** Search over 10,000 transactions answers in under 200 ms, using an index over payee, note, category, tag and amount; typing is debounced and runs off the main thread. |

### 14.2 Screens and wording

| ID | Requirement |
|----|-------------|
| R2-20 | **Categories have an icon and a colour everywhere** (lists, pickers, Spends, Insights). The category picker is a grid of icon tiles, most used first, with search. |
| R2-21 | **Add screen order:** type, amount, payee, **Paid from**, category (6 most used tiles plus "More"), then a collapsed "More details" row for tags, time, note and repeat. |
| R2-22 | **SMS review shows the whole message**: two lines by default, tap to expand to the full text with sender and time. |
| R2-23 | **Transfer question** shows both messages side by side (bank, account, amount, time, full text) and asks "Is this a transfer between your accounts?" with **Yes, it's a transfer** and **No, keep separate**. |
| R2-24 | "Moves" is renamed **Transfers** everywhere. |
| R2-25 | **Hide amounts.** An eye button on Home, Spends and Wealth hides amounts. Settings has three checkboxes for what it hides: wealth amounts, spend amounts and transaction amounts, in any mix; with none ticked the eye hides nothing. Hidden spends show percentages of the budget (for example 62% spent, 38% left); hidden wealth shows only growth in percent; hidden transactions show dots. The choice stays until changed. |
| R2-26 | **Spends** opens on this month. The period picker is a small calendar icon in the header. A budget ring shows spent, left and per day left, like Axio. Category, tag and account chips open a drill-down with that item's transactions for the period, grouped by month with a month total. |
| R2-27 | **Wealth** opens on all time; its period picker is a small icon. It shows a growth chart, then breakdowns by bank (each account with bank colour and icon) and by type (savings, cash, mutual funds, stocks, FD, PF and others), each with icon, colour and share. |
| R2-28 | **Home** shows the month's budget ring, the SMS prompt, and three short lists: subscriptions, monthly investments and other repeating spends, each with next date and amount. |
| R2-29 | **Plan becomes Insights.** It does not repeat Spends. It shows: spend per category per month over the last 6 months with change versus the previous month; fixed monthly cost per category; biggest increases; and plain-language ideas built from these numbers (for example "AI tools cost ₹3,400 a month now, up from ₹1,700 in July"). An on-device assistant is a later stage. |
| R2-30 | First run may ask for the monthly investment amount (unchanged). |

## 15. Round 3: fixes from testing 0.1.51, and a cleaner look

These come from the owner's test of 0.1.51 on a OnePlus Nord 5 (Android 16) with his real SMS and
Axio history, plus four screenshots of Axio he likes for how clean it reads. The coordinator's 28-point
checklist (bugs 1–10, features 11–26, design 27–28) is in [`CHANGELOG.md`](CHANGELOG.md) round 3, with
each point mapped to the IDs below. Where they disagree
with an earlier section, this section wins. The screens are on the "F · Round 3" page of the
design canvas and in [`design/v3/`](../design/v3/README.md). What we took from other money apps
and design guidance is in [`DESIGN.md` §12](DESIGN.md).

### 15.1 Money in, refunds and card payments

| ID | Requirement |
|----|-------------|
| R3-1 | **Every account has a kind**: bank account, credit card, wallet or cash. SMS sets it from the bank's wording ("Card", "Credit Card", "A/c"); the owner can change it in Settings → Accounts. |
| R3-2 | **A credit to a credit card is never income.** If the SMS says refund or reversal it is a **Refund**; otherwise it is a **Card bill payment**. A bill payment pairs with the matching debit from a bank account (same amount, within 3 days) as a transfer; without one it is recorded as "Card bill paid" and counted nowhere. Neither asks for a category. |
| R3-3 | **Refunds don't ask for a category.** A refund takes the category of the latest spend at the same merchant on that account (else Miscellaneous) and lowers that category's spending for its month. It is shown with a "Refund" label. |
| R3-4 | **Income has its own categories**, separate from spending: Salary, Investment income, Interest, Cashback and rewards, Rental income, Gifts received, Other income. Money received into a bank account, in Add → Income and in SMS review, picks only from these. The owner can add more (New category → Kind: Income). |

### 15.2 Accounts

| ID | Requirement |
|----|-------------|
| R3-5 | **Settings → Accounts** lists accounts in two groups, Bank accounts and Credit cards (then wallets and cash), each with its bank icon, name, last 4 digits, number of transactions and the date last seen. |
| R3-6 | **Edit an account**: alias, kind (R3-1), last 4 digits, counts in net worth, counts as emergency money. The **alias is shown everywhere** in the app; the original name (as read from SMS or the import) is shown only on this edit screen. |
| R3-7 | **Delete an account**: the app says how many transactions, repeating items and balances it holds and asks which account to move them to (the balance history moves with them; or delete them too, with a second confirmation). Nothing is deleted silently. |
| R3-8 | **Likely duplicates are flagged**: an account of the same bank and kind as another with very few transactions, or one seen only in the import and never in SMS, shows "Maybe the same as …" with Merge. Merge works as R2-3. |

### 15.3 Adding and reviewing

| ID | Requirement |
|----|-------------|
| R3-9 | **Floating + button** at the bottom right of Home, Spends, Wealth and Insights. It opens the Add screen straight away on Expense; the Expense / Income / Transfer tabs on that screen do the switching, with no menu in between. The + in the Home header is removed. |
| R3-10 | **Category tiles are small squares**: a 44 dp square icon tile with the name under it in one or two lines of 12 sp, five to a row; no tall outlined boxes and no "…" cut-off names for names of up to 14 letters. |
| R3-11 | **SMS review uses the same picker as Add**: the category icon grid (spending or income, by type) and tag chips with + New tag. |
| R3-12 | **Tags**: the "Pick any number" note is removed. |
| R3-13 | **Repeat**: a Repeat row opens a sheet with how often (Daily, Weekly, Monthly, Yearly, Custom: every N days, weeks or months), the first date and time, and when it ends (never, on a date, after N times). It works for expense, income and transfer. |
| R3-14 | **SMS count after import**: an SMS transaction that matches an imported transaction (same amount, same bank, within 2 days) is linked to it and not counted in "N new from SMS to check". The review screen says how many were skipped as already imported. |
| R3-14a | **One count everywhere**: Home's "N new from SMS to check" and the review screen's title come from the same query, so they always show the same number (0.1.51 showed 20 on Home and 19 on review). |

### 15.4 Filters, colours and categories

| ID | Requirement |
|----|-------------|
| R3-15 | **Period filter** is a sheet with: This month, Last month, Last 3 months, Last 6 months, This year, **All time** (first record to today), and Custom with Start date and End date rows, each opening a one-date calendar. The broken range-calendar header is gone. |
| R3-16 | **Colour swatches are circles** (32 dp, equal width and height), eight preset pastels and a ninth "custom" circle that opens a colour picker (hue and shade, with a hex field). |
| R3-17 | **"Fixed" budget** stays, with a plain line: "Same amount every month, like rent. Enter that amount." Fixed categories count in fixed monthly costs. |

### 15.5 Home and Wealth

| ID | Requirement |
|----|-------------|
| R3-18 | **Home budget card**: tapping anywhere on it (ring included) opens Spends for this month. |
| R3-19 | **Wealth header**: "Where from" is replaced by a small arrow on the net worth card; the add-to-wealth action is a small + icon in the top bar, not a row at the bottom. |
| R3-20 | **Bank balances are editable**: tapping a bank row opens a sheet to set the balance by hand, mark it as emergency money, rename (alias) or remove it from wealth. |
| R3-21 | **Emergency target uses the set budget**: 6 × the monthly budget the owner set (for example 6 × ₹35,000 = ₹2,10,000). Only when no budget is set does it fall back to average monthly spending, and it says so. |
| R3-22 | **Add to wealth** type tiles each have an icon and colour, like categories. |

### 15.6 Look and layout (applies to every screen)

| ID | Requirement |
|----|-------------|
| R3-30 | **One main number per screen**, in the serif face, shown in whole rupees; paise only on a single transaction's detail. A main number always fits on one line: it shrinks (down to 70%) before it would wrap, and switches to lakh/crore short form (₹24.2 L) only if it still does not fit. |
| R3-31 | **Compact rows**: lists are rows of 56 dp (icon 36 dp square, name, one sub-line, amount right) separated by hairline dividers inside one card, not a card per item. Touch targets stay at least 48 dp. |
| R3-32 | **Short top bar**: title on the left (22 sp), up to three 40 dp icon buttons on the right; it sits below the status bar, never under it. |
| R3-33 | **Buttons never wrap or overflow**: button labels are one line; two buttons side by side use short labels ("Transfer" / "Keep separate") or stack full width when they would not fit. |
| R3-34 | **Underline tabs** replace chip rows for Spends' Categories, Tags, Accounts and Transfers, and they fit the width (see R3-36). |
| R3-35 | **Layout is tested at the owner's screen size** (411 dp wide) and at 360 dp, with font scale 1.0 and 1.3: no text is cut off or overflows its box, no button label wraps, and swatches and icon tiles stay square or round (width equals height). See TESTING.md §8. |
| R3-36 | **Spends tabs never cut off**: the four tabs fit at 411 dp and 360 dp with font 1.0; at larger font sizes the row scrolls sideways and the selected tab is scrolled into view. No tab label is clipped mid-word. |

### 15.7 Round 3 additions (from the owner's follow-up)

| ID | Requirement |
|---|---|
| R3-40 | **Date at the top of Add**: amount, then Payee, then "Paid from" and "When" side by side, before the category grid. Tapping When opens the date and time picker. Note and Repeat stay below. "Count in my budget" is shown for expenses only: the budget tracks spending, so Income and Transfer never show it. Same layout otherwise for Income and Transfer. |
| R3-41 | **Round 2 recheck on real-sized data**: every R2 item is checked again on the device with a sample import of 16 months (Aug 2025 to Dec 2026) and marked pass or fail in the CHANGELOG with a screenshot: merge-or-new per category on import, fast search, month-by-month drill-down for a category, tag and account, Wealth by asset type, Home lists of subscriptions / investments / other repeating items, Insights fixed costs equal to the Fixed budget shown in Spends (Rent), "CASH SPENT" rows going to Cash and not to a card, and the eye menu's three checkboxes. |
| R3-42 | **Wealth history from the import**: the net worth chart starts at the first month of imported or SMS history, not at the first app open. Each past month's point is rebuilt from balances known at that month end (SMS balance lines, balances set by hand, holdings' recorded values) plus that account's own moves since the reading (round 4, R4-3: never income on an account with no known balance). Before the first reading of an account its earliest reading is walked back by its own moves. With fewer than 2 points the chart is hidden and the card says "Your chart starts once 2 months of balances are known". "Grew" and "Put in" are never shown as ₹0 when there is no data; they show "–". |
| R3-43 | **Home shows what repeats**: below the budget card, one list "Repeating, subscriptions and SIPs" with the next 3 due items (any kind: spend, income, transfer, investment) and an "All" link; it is hidden when there are none, never shown as an empty card. |
| R3-44 | **Category, tag and account detail**: tapping a row in Spends opens a detail page with this month's total, a 6-month bar chart (tap a bar to switch month), the average, and the transactions newest first. |
| R3-45 | **Merge any two accounts**: Edit account has "Merge into another account". The sheet shows the account picker, how many transactions and repeating items move, and that the balance history moves too. The merged account's original SMS names stay as aliases, so new SMS go to the account it was merged into. |
| R3-46 | **Add a transfer**: amount, From and To (swap button), When at the top, note, repeat. No category and no budget switch. Paying a credit card from a bank is a bill payment, not spending or income. |
| R3-47 | **Settings entry point**: a gear on the top bar of Home, Spends, Wealth and Insights opens Settings: Accounts, Categories and tags, Budget, Repeating items, Bank SMS, Import from Axio, Backup to Google Drive, Hide amounts, About. |
| R3-48 | **Hide amounts sheet**: the eye hides what is ticked (wealth, spends, transactions); the choice is also in Settings. |
| R3-49 | **Search**: one field across payee, note, category, tag and amount, with type chips and a total of the results. |
| R3-50 | **Net worth sources**: the arrow on Wealth opens a page listing each part, where its number came from (SMS, set by you, values you added), card dues taken off, and accounts not counted yet. |

## 16. Round 4: fixes from testing 0.1.69, and Home as an overview

The owner tested 0.1.69 on 13 Dec 2026 and sent eight bugs, then asked for Home to show spending
and wealth together (item 9). He approved the new Home screens the same day with one change: keep
the Spends card on Home uncluttered.

| ID | Requirement |
|----|-------------|
| R4-1 | **Came in counts real income only.** A credit that is the owner's own money is a transfer in, never income: a fixed or recurring deposit paying out (redeem, maturity, principal and interest, closure), money from the owner's own UPI ID or from an account in the owner's name. The owner's name comes from the Axio export ("Name" row) or Settings → Income and transfers → "Your name, as your bank shows it". Applies to the Axio import, to new bank SMS, and once to entries already saved that were never edited. Money from other people stays income. |
| R4-2 | **One entry per payment.** An SMS-made entry that is the same payment as an imported one (same amount and side, within 2 days, same account or the same bank) is joined into the imported entry, keeping the SMS link, any category the owner set and the repeating link. Runs after each import and once on existing data. |
| R4-3 | **Wealth history only from known balances.** Each past month's net worth is each bank's nearest balance reading (SMS balance lines, the current balance) plus that bank's own moves since, plus cash and card dues set by hand, plus holdings' recorded values. Income on an account with no balance reading never changes past points. Points before the first app open are rebuilt; points the app recorded itself are kept. |
| R4-4 | **Tabs never get stuck.** Tapping a tab, or a card that opens a tab (Home's Spends card), always opens it, however often Spends and its chart were opened before. |
| R4-5 | **The ring's figure stays inside the ring**, in whole rupees, shrinking to fit. |
| R4-6 | **Settings has a gear icon**, not a sun. |
| R4-7 | **Monthly plan can be changed later**: Settings → "Monthly plan" opens take-home pay, spending cap and saving split to edit. |
| R4-8 | **All time shows its start date in full** ("Since 3 Aug 2025"), and the period each screen shows (Spends, Wealth, Insights) is kept when switching tabs and coming back. |
| R4-9 | **Home is an overview.** Two cards, each opening its tab: **Spends** (spent of the budget, what is left, a small ring with % used, a bar of the top categories with names only; no per-day pace, came in or per-category amounts, which stay on Spends) and **Net worth** (amount, growth on its own line and never cut, a small line of the last 12 month ends, what it is made of, card dues). Before any investment is added the card says "not complete", "Bank accounts and cash only" and "Investments not added yet", and Wealth says the same with a card listing what to add. A Fixed budget category (Rent) with no repeating item offers "Set date" instead of a blank "Add rent, bills and SIPs". Screens: `design/v4/`. |

## 17. Round 5: fixes from testing 0.1.75, a new backup, and a deeper Insights

The owner tested 0.1.75 on 13 Dec 2026 and sent a list with five screenshots. He then changed the
backup plan twice the same day (no passphrase or recovery key; a phone folder with a 4-digit PIN;
Drive with no PIN, set up later) and said "build everything, test everything properly". Screens:
`design/v5/` (drawn for the record; he judges them on the phone).

| ID | Requirement |
|----|-------------|
| R5-1 | **Category bars can be tapped.** In a category, tag or account view, each month's bar shows its amount and can be tapped to show that month only (total, transactions), with **Clear** to go back. |
| R5-2 | **The Spends ring opens month by month.** A bar per month (with the budget line), the picked month's total, what came in and how it did against the budget, and its **Categories**, **Tags** and **Transactions**. |
| R5-3 | **The Spends header adds up.** Money moved between the owner's own accounts is counted once when both sides are seen (a debit on one account and a credit of the same amount on another within 3 days, or one row with both accounts). Tapping the moved line shows what it is made of (deposits paid out, between banks, card bills). Early in the month, if less than a quarter of the planned take-home has come in, it says "Salary not in yet". "Left" says "of ₹35,000" (the month's budget). |
| R5-4 | **Phone-folder backup.** The owner picks a folder once (Android's folder picker; the permission is kept across updates). Each day the app writes `Track-it/backups/YYYY/MM/track-it-YYYY-MM-DD.zip`, a zip locked with a 4-digit PIN using AES-256 (opens in 7-Zip or WinRAR), holding `track-it-data.json` and `manifest.json` (app version, schema, time, rows per table), plus a `README.txt`. Keeps every day for 30 days, then the last backup of each month. |
| R5-5 | **Google Drive backup**, with no PIN and no passphrase: Google sign-in, then daily zips in a `Track-it backups` folder. Until the Google Cloud setup in `docs/DRIVE_SETUP.md` is done, the Drive option says "Needs a one-time Google setup" and stays off; it never sits on "Choose". Folder, Drive, or both. |
| R5-6 | **Backup PIN.** Set once, 4 digits, number keypad, autocorrect off, an eye to show it, typed twice and must match, saying so in words if not. Said once when set: a lost PIN means the backups cannot be opened. "Back up now" never asks for it again; the phone keeps it sealed by the Android Keystore. No recovery key, passphrase or emailed code (dropped at the owner's request). |
| R5-7 | **Daily at a chosen time** (default 2:00 AM). A day missed because the phone was off or offline is backed up when the app or phone is next running; Drive waits for a network (Wi-Fi only if chosen). After 3 failed days a notification says so. |
| R5-8 | **Restore anywhere.** On a new phone: pick a daily zip, or a zip of the whole Track-it folder (the newest day inside is used), or a backup on Drive; type the PIN for a folder backup. Everything comes back as it was: transactions, accounts, categories, tags and colours, repeating items, holdings and wealth history, the monthly plan, settings, SMS rules and links, hide choices. A wrong or missing PIN, a damaged file or a newer app's file changes nothing and says why. This phone's own backup settings are kept; a phone with no PIN takes the PIN that opened the backup. |
| R5-9 | **Payee suggestions.** Typing a payee on Add or Edit lists payees used before that match, most used first, with how often; one tap fills it. |
| R5-10 | **Insights you can tap.** Spent each month (tap a month: its total against the budget, its categories, a link to it in full); this month's budget pace (spent so far vs. where an even pace would be, where the month is heading, per day left); category trends against the usual for the same point in the month; weekdays and weekends (per day, by weekday, tap a day); time of day (share and top payees; spends with no time are left out and counted); categories often spent on the same day; top payees (tap to see their spends). Every bar shows or reveals its amount. |
| R5-11 | **Money to trading is not spending.** On Add or Edit, a spend whose payee or category looks like a trading or investment account (trading, demat, broker, mutual fund, SIP and similar) offers **Make it a transfer**. Nothing is changed without the tap. |

## 18. Round 6: fixes from testing 0.1.82, and asking the bank for a balance

The owner tested 0.1.82 on 13 Dec 2026 and sent three screenshots: a month bar that listed nothing,
Insights calling rent "up 138%", and the last Insights line hidden behind the + button. He also asked
for a refresh-balance button on bank accounts, as in an app he used before. He approved the list
("Go ahead"). Screens: `design/v6/`.

| ID | Requirement |
|----|-------------|
| R6-1 | **A tapped month bar lists that month.** In a category, tag or account view, tapping any bar shows that whole month's total and spends, also for a bar before the period's start (the bars always reach back at least six months). The total equals the bar, and the count says how many spends. |
| R6-2 | **Insights stretches nothing.** A category's month is compared with the average of the 3 months before. In the month under way, a day-to-day category is compared with what it usually costs by the same day; rent, bills, subscriptions, repeating items and any category paid once a month in each of the last 3 months count once, compared only once paid ("Not paid yet · usually ₹X" before). The month-end estimate adds what is spent so far, the usual rest of the month for day-to-day spends, and each fixed cost once. |
| R6-3 | **Nothing hides behind the + button.** On every main screen the + steps aside while scrolling down and comes back when scrolling up or at the end; the end of every screen has room below its last line. |
| R6-4 | **Ask the bank for the balance.** Each savings or current account in Wealth (not cards, wallets or cash) has a round button. It opens Messages with the bank's balance text and number filled in, or the phone app with the bank's missed-call number; Track-it never sends an SMS itself. The bank's reply SMS updates that account's balance: the account with the same last digits, else the one just asked about (within an hour), else the bank's only account. Numbers come only from each bank's own website (DESIGN §16); a bank whose site gives none (Union Bank of India, Axis Bank) is not guessed: the owner types its number and text once, kept for that account. The sheet says to use the SIM registered with the bank. |
| R6-5 | **Tests that would have caught it.** Each item has its own device check on data spread over eight months; R6-1 taps every bar of three categories and compares the total and count with the database. |

## 19. Round 7: repeating money for every wealth type, a fuller Wealth, and restore that never fails

The owner entered his wealth in 0.1.84, backed up, and on 14 Dec 2026 asked for the items below in
one list, with two changes (payroll items switchable; restore never fails for any kind of data). He
approved the final list and asked that every item, nested parts included, be enforced by tests in CI.
He asked not to be sent screens for approval. Ids and sub-ids are in `docs/round7-ids.txt`, which the
CI gate reads (TESTING §12).

| ID | Requirement |
|----|-------------|
| R7-1 | **Repeating money for every wealth type,** built-in and his own types: weekly, monthly, yearly or every N months, on a day he picks. |
| R7-2 | **No end or a tenure.** Each holding is "No end" or runs for a tenure in months or years. |
| R7-3 | **Start and maturity work each other out.** Tenure plus maturity date gives the start date; start date plus tenure gives the maturity date. |
| R7-4 | **At maturity:** (a) reinvest for the same tenure, (b) reinvest for a tenure he sets, or (c) pay the matured amount into a bank account he picks. On reinvest the matured value becomes the new amount invested. |
| R7-5 | **Maturity happens by itself** on the maturity date (checked daily and on opening the app), once per term. A renewed deposit keeps its rate until he edits it. |
| R7-6 | **Investments come out of income.** Each repeating amount is either (a) paid from a bank account, so it leaves that bank and shows as invested in Spends and Insights (income − spent − invested = left), or (b) cut from salary before take-home, so it grows the holding and takes nothing from any bank. |
| R7-7 | **Set per item, switchable any time.** EPF, VPF and NPS start as "Cut from salary"; every other type starts as a bank payment. Switching changes only later instalments. |
| R7-8 | **A SIP or RD bank SMS links to its instalment** (same amount within 1%, within 3 days, from its bank) instead of being counted again. |
| R7-9 | **Restoring an older backup never fails** over missing new details, for every kind of data: (a) wealth, (b) spends, (c) income, (d) transfers, (e) repeating items, (f) accounts, (g) categories, (h) tags, and (i) a backup made by 0.1.84 (schema 4). Everything that can be restored is restored; links to missing rows are repaired; what needs more details is listed on a "Needs details" screen reached from Wealth. Restore stops only for a damaged file or a wrong PIN. |
| R7-10 | **Add to wealth grid:** each label is centred directly under its icon, and every row lines up. |
| R7-11 | **Refresh balance is removed** completely: button, sheet, saved numbers and the reply reader. |
| R7-12 | **The + button** shows only on Home and Spends. |
| R7-13 | **Emergency money detail:** tapping the card lists every account and holding counted, with amount and type. |
| R7-14 | **Toggle or edit each one** as emergency money, with an amount to count; the change shows everywhere (Home, Wealth, Plan). |
| R7-15 | **Month-by-month growth** of the emergency total, as a small chart. |
| R7-16 | **Wealth detail screen** from the net worth chart: a pie of each type's share, bars by type, the trend over time, and each type with its holdings. |
| R7-17 | **How quickly each amount can be taken out,** in groups (same day, next day, 2 to 3 days, a week or more, locked), with the amount and share in each; changeable per holding. Defaults: bank and cash same day; liquid funds, stocks and ETFs next day; other mutual funds 3 days; FD and RD same day with a penalty; PPF, EPF, VPF and NPS locked. |
| R7-18 | **Export spends, wealth or both.** |
| R7-19 | **PDF:** a designed statement; with wealth, a section per type, the reach groups and every holding. |
| R7-20 | **CSV:** a zip of CSV files with a README that explains every column of every file, so another AI can read it correctly. |
| R7-21 | **"Grew" is right.** Holdings entered today count as their starting value, not as growth, and the net worth line does not jump at the end. |
| R7-22 | **Emergency target in rupees,** as well as in months of spending. |
| R7-23 | **Income "Into" defaults to a bank account,** never a card. |

## 20. Round 8: card AutoPay and e-mandate alerts (from the owner's 0.1.91 test, 14 Dec)

His HDFC credit card AutoPay alert for Netflix was dropped with no transaction and no notification. Its words were
"AutoPay (E-mandate) Success! For NETFLIX Txn Amt:INR649.00 Dt:15/12/2026 Via:HDFC Bank CC xxxx ...": nothing like
"debited", and "CC" with a card ending. The HDFC message before it said older alerts had been sent again in error.

| Id | Requirement |
|---|---|
| R8-1 | AutoPay, e-mandate and standing instruction alerts that say the payment ran ("Success", "executed", "processed") are spends, with the payee, amount and stated date. Failed, upcoming (pre-debit) and set-up, changed or cancelled mandate messages move no money and are skipped. |
| R8-2 | "CC 4417", "CC XX4417" and "Bank CC" name a credit card and its ending, so the spend lands on that card. A bank debit "towards ... CC XX4417" is still a card bill paid from the bank. |
| R8-3 | Such a spend shows a notification like any other. |
| R8-4 | An old alert sent again adds nothing: the same words arriving 6 hours or more after a first copy, or a message dated a day or more before it arrived that matches one already read on that date (amount, card or account, payee, and reference when both have one). Two real payments of the same amount minutes apart both stay. |
| R8-5 | An AutoPay spend links to its repeating subscription whether the subscription posted first or the alert came first, and a re-sent alert adds no second spend. |

Full testing as every round, every earlier round still passing.

## 21. Round 9: card spends with no debit word, and no more silent skips (from the owner's 0.1.92 test, 15 Dec)

His HDFC alert "Txn Rs.45.00 On HDFC Bank Card xxxx At *1289@ybl by UPI ... On 15-12 Not You? ... SMS BLOCK CC xxxx ..."
was dropped with no transaction and no notification: it has no word like "debited" or "spent". This is UPI paid from a
RuPay credit card. It is the second wording in two days to slip through, so a fallback now catches new wordings.

| Id | Requirement |
|---|---|
| R9-1 | "Txn Rs.X", "Txn of Rs.X" and "Txn Amt" alerts are spends. UPI paid from "Bank Card nnnn" with no account named lands on that credit card. The payee is the UPI handle; "BLOCK CC nnnn", phone numbers and the UPI reference are never the payee or the amount. A date with only day and month ("On 15-12") takes the year that puts it just before the message. A notification shows. |
| R9-2 | A known bank's message with a currency amount and an account or card ending, but no word that says debit or credit, is read as a likely spend. It waits in Review with a notification and is never posted by itself, even with auto-confirm on, and is never matched to a repeating item or a transfer by itself. |
| R9-3 | OTPs, balance alerts, bills and statements, reward points, limits, promos, declines, upcoming debits and account notices (payee added, card blocked, and the like) still add nothing. |
| R9-4 | Common sibling formats are read: "Sent Rs.X From ... A/C", "Spent Rs.X On ... Card", "Txn of Rs.X on ... Credit Card", "INR X spent on ... Card". These are typical shapes written as samples; banks don't publish their alert texts. |
| R9-5 | A re-sent copy adds nothing, and every earlier round reads the same. |
| R9-6 | After this update, the app looks once at the last 7 days of bank messages and reads again any that an older version skipped. They wait in Review and are never posted by themselves. Anything the user confirmed, dismissed or deleted is left as it is. |

Full testing as every round, every earlier round still passing.

## 22. Round 10: emergency need vs have, goals, wealth fixes, day picker, bank messages (owner's 15 Dec asks)

The owner approved 18 items on 15 Dec and asked for every item and nested part to go into the test plan and the CI gate
before the code. `docs/round10-ids.txt` has the 37 ids.

| Id | Requirement |
|---|---|
| R10-1a/b | Emergency money shows what is needed against what is counted, the surplus or shortfall in rupees, and a marker at the target on the bar. |
| R10-2a/b | What is counted is split into Ready now (bank, cash), In 1 to 3 days (liquid funds, FDs, other funds) and Locked (EPF, PPF, NPS, anything slower); the three add up to the total. |
| R10-3a/b | The target is split by purpose (job loss, medical, anything else), each as months of spending or rupees; the target is their sum. A target set before round 10 becomes one purpose with the same amount. |
| R10-4a/b/c | Purposes can be added, renamed, re-amounted and deleted on the Emergency screen. |
| R10-5 | The month-by-month bars count a holding only from when it existed, never today's value copied back. |
| R10-6a/b | A goal sets aside part of money already held in a bank, cash or a holding. Net worth never changes, and goals in one place never set aside more than it holds. |
| R10-7a/b | A goal has a name, target, optional date, where it sits, and an optional repeating amount on the usual schedules, set aside once per due date. |
| R10-8a/b | A goal shows saved vs target, the percentage, what is left, a progress chart and when it should be reached at the current pace. |
| R10-9a/b | Reaching a goal shows one notification. Each goal's monthly reminder day can be changed and the reminder turned off. |
| R10-10 | Wealth has a Goals section, and a Goals screen shows all goals with their shares and gaps. |
| R10-11a/b/c | Everything in a goal can be edited; deleting a goal leaves the money where it is. Goals and purposes travel in backups; a 0.1.93 backup without them restores. |
| R10-12 | The arrow above the net worth chart opens the Wealth detail screen. |
| R10-13a/b | On the Wealth pie, tapping the picked slice again, the middle, or anywhere off the ring clears the pick. |
| R10-14 | The Wealth list and the detail screen use one base for percentages (all wealth) and say so. |
| R10-15a/b | Holdings entered by hand count as their starting value: entering one changes neither Grew nor Put in, and the chart's last step doesn't jump. |
| R10-16a/b/c/d | The day picker offers the 29th to 31st (31st is the last day of shorter months), the first and last day, and the first and last working day (Monday to Friday). A salary message on the 30th links to a salary set to the last working day. |
| R10-17a/b/c | A transfer between own accounts read from both banks' messages counts once, moves both balances and is not a spend or income, also when the second message is late or missing (sample messages). |
| R10-18a/b | "From a bank SMS" opens the full original message with sender and time, for spends, income and transfers. An entry an older version made without the text says "Message text not saved (added by an older version)." |

## 23. Round 11: wealth ledger, bank balances, salary account, skips (owner's 15 Dec asks)

The owner approved 15 items on 15 Dec (9 of his asks, 5 problems found in his screenshots, and the day picker order) and
asked for proper testing of the money maths. `docs/round11-ids.txt` has the 37 ids; the device gate fails on any id
without a PASS line.

| Id | Requirement |
|---|---|
| R11-1 | The wealth detail drops the "Where your net worth comes from" block. |
| R11-2a/b | In the wealth detail, a bank row opens that account's edit sheet, Cash opens the cash sheet, a holding opens the holding. |
| R11-3a/b/c/d/e | The edit sheet and the list show the same balance. A typed balance is what shows from then on, with later money on top. Money already inside a bank message's balance is never added again; a re-sent alert or a message about an older day never replaces a newer balance. |
| R11-4a/b/c/d | A goal has a Remind me checkbox with its day and a separate "Alert me when I reach this goal" checkbox; both can be changed later. |
| R11-5a/b | Every wealth type, including ones the owner adds, has its own colour in the pie, legend and bars. |
| R11-6a/b/c | One bank is the salary account. Salary is amount, day (any day rule) and bank; it posts there, and its bank message links to it instead of adding a second income. |
| R11-7a/b | A spend with no account comes out of the salary account, so an overspend lowers that account and net worth by exactly what was spent. |
| R11-8a/b/c/d | The Wealth tab ends with a ledger: every plus and minus with its reason and account, adding up exactly to the change in net worth; each account's balance equals its opening balance plus its lines, to the paisa; tapping a line opens what is behind it. |
| R11-9a/b/c/d | Every repeating item and goal can be skipped for a date range picked on a calendar; skipped instalments post nothing and start again after; the skip shows and can be removed. |
| R11-10 | Holdings entered today don't make the net worth chart jump, also after restoring a 0.1.94 backup. |
| R11-11a/b/c | Put in is money actually paid in during the period; Market is value updates only; a starting value is neither; Grew is the change in net worth and equals the ledger total. |
| R11-12a/b | Unpaid credit card spends count as owed; paying the bill from a bank doesn't change net worth. |
| R11-13 | Liquid and ultra short funds are taken out the next working day. |
| R11-14 | Bank accounts use a bank icon in the wealth detail. |
| R11-15 | First day, last day, first working day and last working day are at the top of every day picker. |
| R11-16 | A 0.1.94 backup restores into this build with everything kept. |

## 24. Round 12: a bank message is never lost because the app was not reading (owner's 16 Dec report)

The owner's HDFC card UPI alert (₹80, 16 Dec, one part per line) was not caught. The reader reads it; the app most
likely never got the message as it arrived. Every id below has a phone check in `Round12Test` and the CI gate.

| id | requirement |
|---|---|
| R12-1a | His HDFC card UPI alert, word for word with its line breaks (sample card digits), is a ₹80 spend on the HDFC credit card to the UPI handle, dated the day it names |
| R12-1b | The same alert with Windows line breaks or on one line, and the ₹45 one of the same shape, read the same way |
| R12-1c | Sent through the phone's modem with its line breaks, it is caught as it arrives, lands on the HDFC card and shows a notification |
| R12-2a | A bank message the app did not read when it arrived is found when the app is opened, with a notification |
| R12-2b | The regular check looks back at least 3 days, even after newer messages were read |
| R12-2c | The regular check runs every hour, not every 6 hours |
| R12-2d | A message found again by a later check adds nothing |
| R12-3a | Bank SMS shows whether SMS access, banks, battery and notifications allow messages to be caught |
| R12-3b | When the battery setting can stop reading, Bank SMS says so and offers the phone's settings for Track-it |
| R12-3c | Bank SMS lists the last bank messages with bank, time and what became of each, and never keeps their words |
| R12-3d | "Check recent messages now" looks through the last 7 days and shows when messages were last checked |


## 25. Round 13: goals across several holdings, Used goals, one-decimal shares (owner's 16 Dec asks)

The owner wants one goal to take money from several places in his own proportions (for example ₹1,00,000 of a
₹1,50,000 liquid fund, with the other ₹50,000 his emergency money), several set-aside lines per goal from different
sources, and a way to mark a goal as used that takes the money out once, through the spend that paid for it. Every id
below has a phone check in `Round13Test` and the CI gate.

| id | requirement |
|---|---|
| R13-1a | A goal can take money from several holdings and accounts at once |
| R13-1b | A goal's part in a holding can be a rupee amount |
| R13-1c | A goal's part can be a % of a holding, and it follows the holding's value |
| R13-1d | Every holding and account splits into emergency + goal parts + free, and the parts always add up to its value |
| R13-1e | Saving a part that would take a holding past its value is blocked, with what is still free |
| R13-1f | When a holding's value falls below what is set aside, the app warns and asks which part to reduce; nothing is cut by itself |
| R13-1g | One holding holds emergency money and two goals together (₹1,50,000 liquid fund: ₹50,000 emergency, ₹1,00,000 for a goal) |
| R13-2a | Emergency money uses the same split: "all of it" means what no goal has set aside, so no rupee counts twice |
| R13-2b | Emergency numbers stay the same after the update when no goal shares a place with emergency money |
| R13-2c | An emergency amount plus goals can never be more than the holding's value |
| R13-3a | A goal can have several set-aside lines |
| R13-3b | Each line has its own amount, day (the same day picker) and source: salary, a bank or a holding |
| R13-3c | Each line has its own skip dates |
| R13-3d | Setting aside moves no money and leaves net worth the same; each instalment grows that source's part |
| R13-3e | A goal's old single repeating amount becomes one line after the update, and what it set aside still counts |
| R13-4a | Used opens spends from the last 30 days, closest to the goal amount first, and several can be picked |
| R13-4b | Every spend has "Counts toward a goal" |
| R13-4c | A new spend within about 20% of an open goal's amount sends "Is this for <goal>?" with Yes and No; nothing links by itself |
| R13-4d | A goal marked Used with no spend yet shows "Used, waiting for the spend" |
| R13-4e | Bank and cash parts: nothing is taken off at Used; the linked spend is the one deduction |
| R13-4f | Holding parts: Used moves that part into the bank picked (holding down, bank up, net worth the same) |
| R13-4g | Spends linked to a goal do not count against the monthly plan or overspending |
| R13-4h | Spending less than was set aside: the rest is free again |
| R13-4i | Spending more than was set aside: the difference counts as normal spending |
| R13-4j | The wealth ledger shows each step of using a goal |
| R13-4k | Using a goal lowers net worth by exactly the linked spends, once, even with the bank SMS |
| R13-5a | Shares show one decimal everywhere (55.2%) |
| R13-5b | A share above zero that would round to 0 shows "<0.1%" |
| R13-6a | Every asset type has an optional "Expected return % a year", marked as his estimate |
| R13-6b | The expected return only changes projections, never the value or net worth |
| R13-6c | The interest rate field stays where it already was: PPF, FD, RD, post office and P2P |
| R13-7 | The Add asset screen shows Term and "Take out in" once, for EPF, VPF and every other type |
| R13-8a | A backup from 0.1.110 (or 0.1.106) restores, with its goals moved to the new split |
| R13-8b | Updating over 0.1.110 keeps every goal, emergency number and net worth as they were |

## 26. Round 14: card dues in net worth, and where net worth history starts (owner's 26 Dec asks)

The owner asked whether spending past the monthly plan comes out of the salary account (it does: every spend leaves
the account that paid for it), and approved two fixes found in his screenshots. The update has to correct what is
already on his phone, with no re-entry, and break nothing else.

| id | requirement |
|---|---|
| R14-1a | A card owes its spends since it was last settled; paying the bill leaves net worth the same |
| R14-1b | A bill counted twice, or one paying for spends the app never saw, never puts a card in credit or raises net worth |
| R14-1c | Spends taken as paid before last month don't leave a later bill as a credit |
| R14-1d | A due typed by hand stands, with later spends and bill payments on top |
| R14-1e | Wealth lists each card with what is owed, the same figure taken off net worth |
| R14-1f | The card's sheet shows the due, lets the owner type the real one, and switch counting off and on |
| R14-1g | After the update, switched-off cards are counted, once; the owner's switch stands afterwards |
| R14-2a | An account's history before its first known balance changes nothing; net worth never starts from a worked-back figure |
| R14-2b | Wealth says from when every bank balance is known; before it each account shows its first known balance |
| R14-2c | Grew is today's net worth less the start, and the ledger lines add up to it exactly |
| R14-2d | A holding entered later still counts from the value it was entered with |
| R14-3a | Updating changes no transaction, category, tag, account, holding, goal, repeating item or setting except the card switches |
| R14-3b | A 0.1.114 backup restores with everything, and its cards are brought into net worth as on update |
