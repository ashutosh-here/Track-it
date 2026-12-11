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
| IM-6 | ACCOUNT like `HDFC credit 2593` becomes an account (bank, type, last four). |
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
| BK-2 | Every backup is encrypted on the phone with AES-256-GCM before it is uploaded. |
| BK-3 | The backup key is protected by a passphrase the user sets once (minimum 10 characters) and by a recovery key shown once at setup. The phone keeps the key in the Android Keystore, so nightly backups need nothing from the user. |
| BK-4 | Restore (on a new phone or from Welcome) asks for the passphrase or the recovery key. A wrong passphrase gives a clear error and changes nothing. |
| BK-5 | The last 7 nightly backups and the last of each month are kept on Drive; older ones are deleted. |
| BK-6 | Backup status (last success, size, next run, last error) is shown on the Backup screen and in Settings. A failed nightly backup is retried, and after 3 nights of failure a notification says so. |
| BK-7 | Changing the passphrase re-protects the key; old backups stay readable with the old passphrase or the recovery key. |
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
