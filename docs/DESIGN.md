# Track-it: implementation design

How Track-it is built. Requirement IDs (`TX-3`, `SM-5`, …) refer to
[`REQUIREMENTS.md`](REQUIREMENTS.md); test plans are in [`TESTING.md`](TESTING.md).

## 1. Stack

| Concern | Choice | Why |
|---------|--------|-----|
| Language | Kotlin 2.1 | Standard for Android |
| UI | Jetpack Compose, Material 3, themed to Warm ink | Declarative, easy to match the designs, screenshot-testable |
| Navigation | Navigation Compose | One activity, type-safe routes |
| Database | Room 2.6 on SQLCipher (`net.zetetic:sqlcipher-android`) | Relational data with migrations; encrypted at rest (SC-1) |
| Background work | WorkManager | Survives reboots and Doze; supports constraints (Wi-Fi, charging) |
| DI | Manual (one `AppContainer`) | Small app; avoids Hilt build cost |
| Crypto | JCA (AES-256-GCM, PBKDF2-HMAC-SHA256) + Android Keystore | No third-party crypto |
| Auth to Drive | Google Identity `AuthorizationClient`, scope `drive.file` | Only sees files the app made |
| Drive transfer | Drive REST v3 over `HttpURLConnection` | No heavy client library |
| Charts | Hand-drawn on Compose `Canvas` | Matches the design exactly, no chart library |
| Fonts | Fraunces and Instrument Sans (OFL), bundled | Design uses them; no network fonts |
| Min / target SDK | 26 / 35 | NF-1 |

## 2. Modules

```
Track-it/
├── core/            Pure Kotlin (JVM) library. No Android imports. Unit-tested on any machine.
│   ├── model/       Money, Txn, Category, Tag, Account, RecurringRule, Holding, AssetType…
│   ├── format/      Indian rupee formatting and amount parsing
│   ├── axio/        Axio CSV reader and mapper (IM-*)
│   ├── sms/         SMS classifier, bank sender table, parsers (SM-*)
│   ├── categorise/  Payee keys and learned category rules (AC-*)
│   ├── plan/        Free-to-spend, budgets, month summaries, report maths (PL-*, RP-*)
│   ├── recurring/   Due-date engine, yearly rise, matching SMS to rules (RC-*)
│   ├── wealth/      Net worth, allocation, emergency fund, growth split (WL-*)
│   └── backup/      Backup file format, key wrapping, encryption (BK-*)
└── app/             Android application
    ├── data/        Room entities, DAOs, database, repositories (map entities ↔ core models)
    ├── ui/theme/    Warm ink colours, type, shapes
    ├── ui/component/ Cards, chips, amount text, gauge, bars, bottom bar, sheets
    ├── ui/screen/   One package per screen: State + ViewModel + Composable
    ├── sms/         SMS receiver, inbox scanner
    ├── work/        Workers: recurring poster, SMS catch-up, backup
    ├── backup/      Keystore wrapper, Drive client, backup/restore orchestration
    └── security/    App lock (BiometricPrompt), FLAG_SECURE
```

Keeping all rules in `core` means the logic that matters most (money maths, parsing,
crypto) runs in plain JVM tests in seconds, without an emulator or the Android SDK.

## 3. Data model

All amounts are `Long` paise (`Money` value class). Times are stored as epoch milliseconds
plus the zone they were entered in; months are computed in `Asia/Kolkata` by default (device zone).

```
account(id, name, bank, kind[BANK|CREDIT_CARD|DEBIT_CARD|WALLET|CASH|UPI], last4, vpa?,
        balance_paise?, balance_at?, include_in_net_worth, archived)   -- vpa: own UPI ID
category(id, name, color, kind[SPEND|INCOME], budget_mode[AMOUNT|FIXED|NONE],
         budget_paise?, sort, archived)
tag(id, name, color)
tag_suggestion(tag_id, category_id)
txn(id, type[EXPENSE|INCOME|TRANSFER|REFUND|CARD_PAYMENT], amount_paise, at_millis, payee,
    account_id?, to_account_id?, category_id?, note, counts_in_cap,
    source[MANUAL|SMS|IMPORT|RECURRING], recurring_id?, recurring_due?,
    sms_id?, import_key?, created_at, updated_at)
txn_tag(txn_id, tag_id)
sms_record(id, sender, body_hash, received_at,
           status[PENDING|CONFIRMED|DISMISSED|IGNORED|PAIRED], parsed_json, txn_id?,
           link_type[TRANSFER|CARD_PAYMENT]?, link_sure, pair_sms_id?, pair_txn_id?,
           pair_prev?)   -- PAIRED: the other half of a joined move. pair_prev restores a
                         -- converted transaction when the user says it was not a move.
payee_rule(match_kind[VPA|NAME|TEXT|SOURCE], match_key, category_id, tag_ids, uses,
           updated_at)                                         -- AC-* learning, unique(kind,key)
plan_month(month[yyyy-MM], income_paise, cap_paise, invest_pct, spend_pct, keep_pct)
recurring(id, name, type, amount_paise, category_id?, account_id?, to_holding_id?,
          every_months, day_of_month, start_date, end_date?, max_count?,
          rise_pct?, rise_month?, auto_post, paused, kind[BILL|SUBSCRIPTION|INVESTMENT|INCOME])
recurring_tag(recurring_id, tag_id)
asset_type(id, name, group[MARKET|DEPOSITS|RETIREMENT|OTHER], builtin)
holding(id, asset_type_id, name, invested_paise, units?, maturity_date?, rate_bp?,
        reachable, notes, recurring_id?, archived)
holding_value(holding_id, date, value_paise)                      -- WL-4 snapshots
link_rule(kind[TRANSFER|CARD_BILL], from_key, to_key, yes, updated_at)
          -- SM-12 answers. TRANSFER: from/to account ids. CARD_BILL: debit account + payee key.
setting(key, value)
```

Indexes on `txn(at_millis)`, `txn(category_id)`, `txn(import_key)` (unique where not null),
`sms_record(body_hash)` (unique).

`plan_month` rows are copied forward: the plan for a month is the newest row at or before
that month (PL-1), so editing the plan changes this month onward and leaves history alone.

## 4. Key rules (in `core`)

### Free to spend (PL-2, PL-3, RC-4, PL-5)

```
fixed      = Σ amount of active BILL and SUBSCRIPTION rules due this month (with rise applied)
flexible   = Σ expense amounts this month where counts_in_cap and recurring_id is null
           − Σ refund amounts this month
free       = cap − fixed − flexible
perDay     = free / daysLeft   (daysLeft counts today; perDay is 0 when free ≤ 0)
```

Investments and transfers never enter the formula.

### Recurring engine (RC-1, RC-2)

`dueDates(rule, from, to)` lists due dates: start at `start_date`, step `every_months`,
clamp `day_of_month` to the month's last day (31 → 28/29/30), stop at `end_date` or
`max_count`. `amountOn(rule, date)` applies the yearly rise: the number of rise months
passed since start, compounding, rounded to the rupee. The poster worker runs daily and
on app start; it posts every due date up to today that has no txn with
`(recurring_id, recurring_due)`; that pair is unique, so a date can never post twice.

### SMS (SM-2 … SM-9)

Pipeline: `sender filter → classifier → parser → normaliser → dedupe → review queue`.

1. **Sender filter.** Indian commercial sender IDs look like `AX-HDFCBK`, `VM-SBIINB-S`.
   Strip the 2-letter operator prefix and the `-S/-T/-P` suffix; look up the 6-letter header in
   `BankDirectory` (bank, short name, kind). Unknown headers pass only if the user enabled them.
2. **Classifier.** Rejects OTP / verification, promotions and offers, declined / failed /
   reversed, "due" / "statement" / reminders, and balance-only messages.
3. **Parser.** Ordered regex rules: amount (`Rs`, `INR`, `₹`, with or without `.`),
   direction words (debited / spent / paid / sent / withdrawn vs credited / received / deposited
   / refunded), last four (`A/c XX1234`, `Card ending 1234`, `xx1234`, `**1234`), payee
   (`at …`, `to …`, `VPA …`, `Info: …`, `by …`), UPI ref, available balance (`Avl Bal`, `Bal`),
   date (`dd-MM-yy`, `dd/MM/yyyy`, `dd-MMM-yy`). Instrument from keywords: *credit card*,
   *debit card*, *UPI*, *NACH / e-mandate / SI / auto debit*, wallet senders.
4. **Normaliser.** Payee cleaned to a key (`SWIGGY*ORDER 123` → `swiggy`) for category learning.
5. **Dedupe.** `body_hash` = SHA-256 of sender + body + received minute.
6. **Matching.** Recurring match (RC-3), own-account transfer pairing (SM-8), then smart
   categorisation (AC-*) for category and tags.

The bank table and the rules are data in `core/sms`, covered by a fixture file of sample
messages per bank (see TESTING.md). Adding a bank is a table row plus fixtures.

Android side: `SmsReceiver` (`SMS_RECEIVED`, needs `RECEIVE_SMS`) handles live messages; an
inbox scan via `Telephony.Sms.Inbox` (needs `READ_SMS`) runs on setup and in a periodic
`SmsCatchUpWorker` every 6 hours. Both feed the same pipeline. Sideloading means Play's SMS
policy does not apply.

### Smart categorisation (AC-*)

`core/categorise` holds `PayeeKeys` and `Categoriser`.

- **Keys.** From a transaction we derive up to three keys:
  `VPA` = UPI ID lower-cased (`swiggy.food@icici`); `NAME` = payee lower-cased with
  punctuation, order numbers, `*`, trailing city names and legal suffixes (`pvt ltd`,
  `limited`) removed (`SWIGGY*ORDER 8842` → `swiggy`); `TEXT` = the SMS body with every
  number, amount, date, time, reference and balance replaced by a placeholder and spaces
  collapsed (only for SMS, as a last resort).
- **Lookup order.** VPA → NAME → TEXT; the first key with a rule wins. Ties do not happen
  because each `(kind, key)` is unique.
- **Learning.** When a transaction is saved with a category, every key it has is upserted
  with that category and tag set, `uses + 1`, `updated_at = now`, so the latest choice wins
  (AC-3). Import learns only from rows whose Axio category was mapped, so a bulk import
  teaches the app his history in one go.
- **Applying.** Manual add looks up the NAME key as the payee is typed (debounced) and fills
  category and tags only if the user has not picked them yet. SMS and import set the
  category, tags and an `auto_categorised` flag the review screen shows as *auto*.

### Axio import (IM-*)

`AxioReader` scans for the header row starting with `DATE,TIME`, reads RFC 4180 CSV
(quoted fields, embedded commas), stops at the footer (empty DATE), and returns typed rows
plus skipped-row count. `AxioMapper` applies IM-3 … IM-6 and produces an `ImportPlan`
(preview counts, new categories, new tags, new accounts, transactions). `import_key` =
hash of date, time, amount, place and account makes re-imports idempotent (IM-7).

### Period filters (TX-6, TX-9, WL-9)

`core/period/Period` is `ThisMonth | LastMonths(n) | Custom(from, to)` and resolves to an
inclusive `LocalDate` range for a given today (3 months = the first day of the month two
months back to today). Spends, the breakdown and Wealth hold the chosen period in their
ViewModel and query `txn.at_millis` between the range's start of day and end of day.
`core/period/Breakdown` folds transactions into totals, a per-month series and rows by
category, tag and account (amount, share, count). Transfers and card payments are excluded;
refunds subtract from their category. Wealth uses the newest `holding_value` at or before
each end of the range for start, end and per-holding change.

### Income, transfers and card bills (SM-8, SM-11 … SM-13, IM-9)

`core/link/Linker` takes candidate debits and credits (amount, time, account, payee, VPA,
instrument and the message flags `namesCard`, `namesOwnTransfer`, `paymentReceived`) and
returns matches with a confidence of `SURE` or `ASK`:

1. **Card bill.** A credit-card `paymentReceived` credit is a card payment. If a bank debit
   of the same amount within 3 days names a card (`towards card`, `CC payment`, `credit card`,
   the card's last four), the two join; both known and the card's four named → `SURE`.
2. **Own transfer.** A debit from account A and a credit into account B ≠ A, same amount,
   within 30 minutes. `SURE` when the debit's payee or VPA is one of the user's own handles or
   names B, or the credit names A or says "own account"; otherwise `ASK`. A remembered `NO`
   for the pair of accounts (and payee) suppresses the question; a `YES` makes it `SURE`.
3. **Single-sided.** A debit to an own VPA or account number with no matching credit yet is a
   transfer to that account.
4. Nothing joins twice: each transaction is used by at most one match; the closest in time wins.

`SmsInbox.linkStep` runs the `Linker` for each new SMS against pending SMS records and saved
expense and income transactions from the last 3 days. A `SURE` match saves one
`TRANSFER`/`CARD_PAYMENT` transaction (or converts the saved half, keeping its old type,
category and accounts in `pair_prev`) and marks the other SMS `PAIRED`. Sure joins are
confirmed straight away, so they do not wait in Review; their notification offers *Not a
transfer* or *Not a card bill*, which splits them back and stores a `NO` rule. An `ASK` match
is kept on the SMS record itself (`link_type`, `link_sure = false`, `pair_*`): Review shows it
as a question with the other half hidden behind it, and screen 25 lists open questions. The
answer is stored as a `link_rule` and applied. Own handles are the accounts' `vpa` and
`last4` plus the `own_vpas` setting.

**Income.** A credit that is not a refund, transfer or card payment is `INCOME`. Its key is
`sender name + account` (from the SMS payee or NEFT/IMPS remitter). Saving it with an income
category writes an `INCOME` link rule; later credits with the same key get that category
(SM-13), whatever the amount. This reuses the `payee_rule` lookup with a `SOURCE` kind.

**Import (IM-9).** After `AxioMapper`, the same `Linker` runs over the imported rows. Axio
debits in a bill-payment category or whose place names a card become `CARD_PAYMENT`; DR/CR
pairs between his accounts become one transfer. The preview reports both counts. Unsure
pairs in old history are counted in the preview but not stored as questions, so importing a
year does not flood Review; they stay as separate rows.

### Notifications (SM-14, SM-15)

`Notifier.transaction(txn or pending sms)` builds a notification on the `transactions`
channel: title `₹389 at Swiggy` (or `₹24,310 HDFC Card bill paid`, `+₹96,000 Salary`), text
`category · #tags · account` (a move reads `From X · not counted as a spend`). Actions are
`PendingIntent`s to `NotificationActionReceiver`: *Looks right* confirms (or marks seen) and
cancels; *Change category* opens `MainActivity` with `route = add?id=` (confirmed) or
`review`. A move offers *Not a transfer* or *Not a card bill*; a question offers *Yes, mine*
or *No*. All transaction notifications share one group key, and an `InboxStyle` summary
appears once two or more are showing. Settings keys `notify_txn` (on/off) and `notify_scope` (ALL/SPENDS).

### PDF export (EX-2)

`core/export/Statement` builds the statement model (period, totals, category summary,
rows). `app/export/PdfWriter` draws it with Android's `PdfDocument` on A4 pages (595 × 842
pt): a header, the summary table, then rows of date and time, payee, account, category,
tags, note and amount with wrapped text and page numbers. The file is written to a
`CreateDocument` URI the user picks, or to the cache and shared through a `FileProvider`
`ACTION_SEND`. No network.

### Wealth (WL-*)

Net worth = Σ latest `holding_value` + included account balances. Growth split for a
period: `market = (end − start) − (invested_end − invested_start)`. Emergency fund months =
reachable ÷ average essential monthly spend (last 3 full months of rent, bills, groceries,
food, health, subscriptions; user can override the monthly figure).

## 5. UI

- One `MainActivity`, `NavHost` with routes: `onboarding/*`, `home`, `spends`, `wealth`,
  `plan`, `add?type&id`, `review`, `categories`, `tag/new`, `category/new`, `recurring`,
  `recurring/{id}`, `asset/types`, `asset/{id}`, `growth`, `report/{month}`, `settings`,
  `backup`, `spends/breakdown`, `export/pdf`, `links` (screen 25).
- Bottom bar on Home, Spends, Wealth, Plan (as in the designs).
- Each screen: an immutable `UiState`, a `ViewModel` exposing `StateFlow<UiState>` built
  from Room `Flow`s, and a stateless `Screen(state, onEvent)` composable. Stateless screens
  are what the screenshot tests render with sample state.
- Theme: `TrackitColors` holds the tokens in `design/README.md`; Material 3 `darkColorScheme`
  is mapped from them (primary = sage, secondary = saffron, error = coral). Typography uses
  Fraunces for numbers and titles (`AmountText` composable applies tabular figures) and
  Instrument Sans elsewhere.
- Amount entry uses a custom keypad-friendly field that keeps a `String` and converts to
  paise with `Money.parse` (TX-3).

## 6. Security (SC-*)

- **Database key.** On first run a random 32-byte key is generated, encrypted with an
  AES-256-GCM key in the Android Keystore (`trackit_db_kek`, no user authentication required
  so background work can open the database), and the wrapped key is stored in app-private
  storage. SQLCipher opens the database with the unwrapped key.
- **App lock.** `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`, shown on
  resume when the idle time is past. `FLAG_SECURE` on the window while the lock is on (SC-3).

## 7. Backup (BK-*)

> **Round 5 replaced this section** (owner's request, 13 Dec 2026): no passphrase, recovery key or
> `.tib` files any more. See §15 for the phone-folder zip with a 4-digit PIN and Drive with no PIN.
> The text below is kept as the record of rounds 1 to 4.

### Keys

```
DK            random 256-bit data key; encrypts every backup
KEK_pass      PBKDF2-HMAC-SHA256(passphrase, salt_p, 600,000 iterations) → 256 bits
KEK_recovery  PBKDF2-HMAC-SHA256(recovery key, salt_r, 100,000 iterations) → 256 bits
recovery key  24 random characters from a 32-letter alphabet (120 bits), shown in groups of 4
On phone      DK wrapped by a Keystore AES-GCM key → nightly runs need no input (BK-3)
In each file  DK wrapped by KEK_pass and by KEK_recovery (AES-GCM, each with its own IV)
```

Changing the passphrase re-wraps the same DK for future files (BK-7); old files still open
with the old passphrase or the recovery key.

### File format (`trackit-YYYYMMDD-HHmm.tib`)

```
magic "TRKB" | version u8 | header length u32 | header JSON | ciphertext
header: { created, appVersion, schema, keys, iv }   (flat JSON)
  keys = "v1." + base64 parts: pass iterations, salt_p, iv_p, wrapped DK,
         recovery iterations, salt_r, iv_r, wrapped DK
ciphertext = AES-256-GCM(DK, iv, gzip(snapshot), aad = header bytes)
snapshot   = JSON of every table read straight from SQLite (DbSnapshot), so new
             columns need no backup code; restore skips columns it does not know
```

Using the header as associated data means any change to it is detected on restore.

### Schedule and transport

`BackupWorker` is a one-time WorkManager job (`nightly-backup`) delayed to the chosen time,
with constraints from settings (unmetered network, charging) and exponential back-off from
30 minutes. Each run schedules the next night, so the time never drifts. It retries up to
3 times; after 3 failed nights in a row it posts a notification. It uploads with Drive REST
v3 multipart upload into a `Track-it backups` folder made by the app (`drive.file` scope),
or writes into a folder picked with the system file picker, then prunes old files (BK-5).

Restore keeps this phone's own `backup_*` settings (time, destination, status), loads the
snapshot inside one transaction, and stores the backup's DK and key envelope, so the next
nightly backup carries on with the same passphrase and recovery key.

Google sign-in for Drive needs an OAuth client of type *Android* in a Google Cloud project,
registered with the app's package name and signing certificate SHA-1. Because of that the
APK is always signed with the same key (see §9). Setting up that OAuth client is a one-time
step for the owner, described in `docs/DRIVE_SETUP.md`.

If Drive sign-in is not set up, the same encrypted file can be saved through Android's
file picker to any folder (including Google Drive via the Files app) as a fallback.

## 8. Background jobs

| Worker | When | Does |
|--------|------|------|
| `RecurringPosterWorker` | Daily at 6:00 AM and on app start | Posts due repeating items or queues them for review |
| `SmsCatchUpWorker` | Every 6 hours | Scans the SMS inbox since the last scan |
| `NotificationActionReceiver` | On a notification button | Confirms a transaction or opens it |
| `BackupWorker` | Nightly at the chosen time | Encrypts and uploads a backup, prunes old ones |
| `ValueReminderWorker` | Monthly on the chosen day | Reminds to update holding values |

## 9. Build and release

- Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`), Gradle wrapper.
- `:core` is a `kotlin("jvm")` module; `:app` depends on it.
- **Signing.** The debug APK built in CI is signed with a fixed Track-it key kept in GitHub
  Actions secrets, so each new APK installs over the last one and keeps the data. Without
  the secrets (for example a fork) the build falls back to the normal debug key.
- **CI** (`.github/workflows/android.yml`): on every push to `main`, runs `:core:test`,
  `:app:testDebugUnitTest` (includes screenshot tests), `:app:assembleDebug`, uploads the
  APK as a run artifact, and on a separate job runs instrumented tests on an emulator.
- **Versioning.** `versionCode` = CI run number; `versionName` = `0.<stage>.<run>`.

## 10. Build stages

| Stage | Delivers | Requirements |
|-------|----------|--------------|
| 1 | Project skeleton, theme, Room, onboarding plan step, Home, Spends, Add / Edit, categories and tags, Plan and budgets, Axio import, CI with APK | P-*, ON-1/3/4/5, TX-*, CT-*, PL-*, IM-*, AC-* (manual and import) |
| 2 | Repeating items and the poster worker | RC-1 … RC-6 |
| 3 | SMS detection, review queue, accounts from SMS | SM-*, ON-2, RC-3, RC-7, AC-* (SMS) |
| 4 | Wealth, asset types, growth, monthly report | WL-*, RP-* |
| 5 | SQLCipher, app lock, backup and restore, CSV export | SC-*, BK-*, EX-1 |

## 11. Round 2 changes (R2-*)

How the fixes in `REQUIREMENTS.md` §14 are built, as coded in round 2.

- **Bank directory (R2-1).** `core/sms/BankDirectory` is the only source of banks: sender headers → bank short name, full name, colour. There is no prefix guessing. `SmsInbox.banksIn` lists only directory banks; `SmsInbox.othersIn` lists other senders whose messages parse as money, shown under "Other senders", off by default. A one-time clean-up (`Repo.ensureRound2`, setting `r2_cleanup`) drops non-bank senders and unused accounts with no bank from older installs.
- **Account key (R2-2 … R2-4).** `core/accounts`: `AccountKey(bank, kind, last4?)`, `AccountNames.parse` (Axio strings with double spaces, "credit", "XXXX", "XX42", "Unknown", "CASH Spends") and `AccountMatcher.match` → `Exact`, `Fits`, `Ask(ids)` or `New`. SMS (`SmsInbox.accountFor`) and import (`Repo.accountForKey`) both go through it. A message from a sender with no known bank gets no account. `Repo.mergeAccounts` moves transactions, transfers, repeating items and SMS suggestions in one Room transaction; `Repo.sureMerges` offers groups with the same bank, side and last 4 on the Accounts screen.
- **Cash (R2-5).** One account of kind `CASH` named Cash (`Repo.cashId`), marked as emergency money. Its balance is the amount the user set (`balanceSource = HAND`, `balanceAt`) plus or minus every transaction on Cash after that moment (`CashWallet.balance`). Until the user sets it, Cash shows under "Not counted yet", never as ₹0.
- **Net worth (R2-6 … R2-8).** `Repo.netWorthParts` returns `NetWorthPart(name, kind, amount?, source, asOf, group, ref, bank)` for every account, the Cash wallet, card dues set by hand, and each holding's latest value. Source is SMS, HAND, HOLDING, COMPUTED or NONE; a part with no amount adds nothing and is listed last. A `networth_snapshot(date, paise)` row is written on each app open (`Repo.recordSnapshot`). `SnapshotGrowth` needs 14 days of history before it reports growth; with less it says so. Emergency money (`Repo.emergencyMoney`) is accounts flagged `emergency` plus holdings marked reachable, or null when none has a number.
- **Database.** Version 3 with `MIGRATION_2_3` (category `icon`, account `emergency` and `balanceSource`, `networth_snapshot`). `MigrationTest` opens a version 2 database and migrates it.
- **Paid from (R2-9).** `AddVm` refuses to save without an account (and a "to" account for transfers); the last account used by hand (`Settings.LAST_ACCOUNT`) is preselected.
- **Axio import (R2-10 … R2-13).** `AxioMapper` classifies CR rows by category, sends Axio's bare "CREDIT" to Miscellaneous, maps "CASH Spends" to Cash and ignores placeholder places (`PayeeKeys.isPlaceholder`). The import screen shows the plan before anything is saved: each new category can be merged into an existing one or kept (`ImportOptions.categories`), unknown non-bank accounts are dropped unless kept as a wallet (`keepAccounts`), and masked digits that fit more than one account are asked (`accountFor`).
- **Miscellaneous (R2-12).** Any spend, income or refund saved without a category gets Miscellaneous (`Repo.miscId`); it can't be deleted, and deleting another category moves its transactions to a chosen category.
- **Duplicates (R2-14).** `DuplicateGuard` looks for a transaction on the same account, same amount and direction within ±2 days; an SMS links to it instead of adding a row, and a repeating item auto-posts only when there is no match.
- **Fixed costs (R2-15).** `Insights.fixedCosts` = repeating items + categories with a Fixed budget. `RecurringFinder` scans history for payees seen in at least 3 of the last 4 months within ±10 % and offers them.
- **Search (R2-16).** A Room `LIKE` query over payee, note, category name, tag names and the amount, newest first, limited to 200 rows, run on `Dispatchers.IO` with a 150 ms debounce. FTS was not needed: `Round2RepoTest.searchFindsByPayeeNoteAndAmountQuickly` keeps 5,000 rows under 200 ms.
- **UI (R2-20 … R2-29).** Categories have an `icon` from the bundled set (`AppIcons`, `CategoryLooks.guess` for defaults) picked in a grid. Shared composables in `ui/component/R2.kt`: `CategoryIcon`, `BankBadge`, `BudgetRing`, `EyeButton`, `HeaderButton`, `HideChoices`, `HideSheet`, `moneyText`. The hide state (`HideState`: eye on/off plus three independent flags) is stored in settings and provided app-wide as `LocalHide`; `TxnRow` hides transaction amounts, Spends shows percent, Wealth shows growth %. Screens: Home (net worth, budget ring, SMS prompt, subscriptions / investments / other repeating), Add (type, amount, payee, Paid from, 6 tiles + More, More details), Spends (calendar period sheet, ring, Categories / Tags / Accounts / Transfers chips, drill-down by month, search), Wealth (all time, grew / put in / market, worth vs put in chart, by bank, by type, emergency check), Net worth sources, Insights (ideas, fixed every month, per category each month, going up), Budget (the old Plan page). Moves are called Transfers everywhere.

## 12. Round 3 research: what good money apps do, and what Track-it takes

The owner found the round 2 build "cluttered", "very large" and hard to use, and pointed to Axio as an app that feels clean. Round 3 looked at money, wealth and well-known product apps for patterns, compared them against his 32-point list (CHANGELOG round 3), and kept only what answers one of his points. Axio is a reference for feel, not a look to copy.

### 12.1 Sources and the pattern taken from each

| Pattern | Seen in (source) | What Track-it does with it |
|---|---|---|
| One centred number with a ring, then a row of 3 small stats split by thin lines (Income · Budget · Safe to spend) | Axio app (owner's screenshots, Dec 2026) | Home and Spends open with one ring and one serif number, then `stats3` (Left · Per day · Days left). R3-30. |
| Compact transaction rows with hairline dividers inside one card, small round icons | Axio app; Copilot Money review, moneywithkatie.com/blog/copilot-money-review | Every list is 56 dp rows in one card, 36 dp icon, one sub-line, amount right. R3-31. |
| Underline tabs (Transactions · Categories · Merchants) instead of chip rows | Axio app | Spends uses underline tabs that share the width. R3-34, R3-36. |
| Filter as a bottom sheet with radio choices and a custom start/end row | Axio app | Period sheet: This month, Last month, Last 3, Last 6, This year, All time, Custom (Start and End rows). R3-15. |
| Show the period and what is left first; label the period; every chart segment opens its transactions | screensdesign.com, "Budget app dashboard" showcase | The budget card says "Spent in December … of ₹35,000"; tapping the card opens Spends; tapping a category or bar opens its detail. R3-18, R3-44. |
| One screen answers one question; progressive disclosure; let people name accounts; keep savings and cards apart | theuxda.com, "Top 20 financial UX dos and don'ts" | Aliases everywhere, original name only in Settings; accounts grouped Bank / Credit card / Wallet; extra fields behind rows, not on the first view. R3-5 … R3-8. |
| Headline takeaways only, plain language, no clutter | eleken.co, "Budget app design" | Captions are short plain sentences ("Same amount every month, like rent"); no jargon such as "Fixed spend". R3-17. |
| Calm, minimal screen; fewer flashing colours and boxes so people stay composed | Zerodha Kite, Nithin Kamath on tradingqna.com, "Why is Kite built with such a minimal interface" | Dark warm background, colour only for meaning (saffron spending, sage wealth, red only for delete). No coloured box per item. |
| Order complexity rather than hide features; keep everyday tasks one tap away; let people choose what Home shows | Monzo, monzo.com/blog/how-we-built-the-new-home-screen | Home keeps budget, SMS to check, net worth, repeating items, recent; the eye menu chooses what is hidden. |
| Number hierarchy, high contrast, speed and feedback on press | cred.club/design | Serif for the one main number, sans for the rest; 4.5:1 contrast for text; buttons show pressed and done states. |
| One set of design tokens and a small set of components used everywhere | Urban Company design system (obviousinhindsight.substack.com); Uber Base Web (baseweb.design) | `ui/theme` holds spacing 4/8/12/16/20, radii 13/14/20/24, type sizes 11/12/13/15/22/28+; one button, one row, one tile, one sheet component. |
| Touch targets of 48 dp, spacing on an 8 dp grid | Android accessibility guide, developer.android.com/guide/topics/ui/accessibility | Rows 56 dp, icon buttons 40 dp inside 48 dp touch areas, tiles 44 dp with 76 dp touch height. |
| One floating action button for the main action, 3 to 5 bottom destinations, secondary actions in the top bar | Material 3 guidance, m3.material.io and developer.android.com layout guides | A + button at the bottom right of Home, Spends, Wealth, Insights and detail pages opens Add on Expense, where tabs switch to Income or Transfer. The + is gone from top bars. R3-9. |
| Quick review with a clear "mark as reviewed", easy category and colour edits | Copilot Money review (moneywithkatie.com) | SMS review cards: icon grid + tags + Confirm / Not a transaction, one card per message. R3-11. |
| Upcoming recurring payments and subscriptions on the dashboard | Rocket Money review, robberger.com/rocket-money-review; Copilot Money | Home list "Repeating, subscriptions and SIPs" with the next 3 due. R3-43. |
| Match imported and entered transactions so nothing counts twice | YNAB vs Monarch, ynab.com | SMS already covered by the Axio import are matched and shown as "41 were already in your Axio import", not as new. R3-14, R3-14a. |
| Net worth = assets by type minus card and loan dues, with history from the start | INDmoney net worth page | Wealth chart starts at the first imported month; by-type list with icons. R3-42, R3-22. |
| Search that answers spending questions; categories you make yourself | Fi Money review, yourstory.com App Friday; Revolut analytics blog | Fast search stays (R2-16); income and spending categories are your own, each with an icon and colour. |
| Too many options on one Home page feels daunting | Fi Money review (criticism) | Home has five blocks at most; everything else is one tap away. |

Groww (figma.com customer story, kaarwan.com) and Mobbin's finance gallery were looked at for density and empty states; the articles gave no detail beyond "simple onboarding" and "clean cards", so nothing specific is taken from them.

### 12.2 Rules that follow from the research (round 3 tokens)

- **One hero number per screen**, serif, whole rupees; it shrinks to 70% before it wraps, then switches to lakh short form. Never two lines.
- **Rows, not cards per item.** One card holds a list; rows are 56 dp with hairlines.
- **Square or round shapes keep their shape.** Icon tiles are 36 or 44 dp squares with a 28% corner; swatches are 32 dp circles; a shape never stretches with its text.
- **Labels never wrap inside buttons.** Two buttons side by side use short labels, or stack.
- **Top bar is short**: 52 dp, below the status bar, title left, at most three 40 dp icon buttons right.
- **Colour has meaning only**: saffron for spending, sage for money in and wealth, blue for transfers and cards, red for delete. Everything else is warm grey.
- **Plain words**: "Moved between your accounts, not counted", "Same amount every month, like rent".

### 12.3 What was looked at and not taken

- Bright gradient cards and per-item coloured boxes (seen in several Indian neo-bank apps): they are the clutter the owner complained about.
- Gamified rewards (Fi coins, Cred coins): not a goal for a personal tracker.
- Bank-feed style infinite scroll on Home: Home shows the 3 latest and links to Spends instead.

## 13. Round 3 build notes

How the round 3 screens in `design/v3/` were built. Shared parts are in `ui/component/R3.kt`.

- **One frame for the four main screens** (`MainFrame`): short top bar with the gear (R3-47), the
  bottom bar, and the floating + that opens Add on the Expense tab (R3-9). Add's tabs switch to
  Income or Transfer; Income and Transfer have no "Count in my budget" (R3-40, R3-46).
- **Rows, not cards** (R3-31): `RowsCard` holds `Row3` rows split by hairlines; `Caption` labels a
  group. Tiles (`Tile`) are 36 dp squares, swatches are circles; both are tagged so the layout test
  can check their shape (R3-10, R3-16).
- **Text that must stay on one line** (`FitText`, R3-30, R3-33): big numbers and button labels are
  measured while laying out and step down to 70% of their size before they would wrap; a shorter
  form ("₹2.4L") is used if they still do not fit. It is a plain `Layout` with no state, because
  it sits in rows that ask for intrinsic heights, and an earlier version that resized through
  state could loop and freeze the screen.
- **Two buttons side by side** (`ButtonPair`) stack full width when either label would not fit its
  half.
- **Period sheet** (`PeriodSheet`, R3-15, R3-17): This month, Last month, Last 3 and 6 months, This
  year, All time and Custom with Start and End date rows; nothing changes until Apply.
- **Accounts** (R3-5 … R3-8, R3-45): Edit account sets the name shown in the app (alias), bank or
  card, and whether it counts in net worth; "Merge into another account" and Delete both say how
  many transactions move and move balance history with them. The original name shows only in
  Settings.
- **Detail pages** (R3-44): category, tag and account share one screen with the period total, a 6
  month bar chart, and Spends, Payees and Tags tabs; a payee opens Search for that name.
- **Search** (R3-49): one field over payee, note, category, tag and amount, with chips for period,
  Spends, Income and Transfers, and "N results · ₹X in all".
- **Net worth sources** (R3-50): each part with where its number came from, card dues last, and a
  "Not counted yet" list for accounts with no known balance.
- **Settings** (R3-47): grouped rows (Your money, Bank SMS, Data, Security, App) with one-line
  facts such as the monthly budget and the last backup.

Additions found while testing round 3 on the virtual phones (13 Dec):

- **Tabs share the width by label length**, not equally, so "Categories" is never cut to
  "Categorie" beside "Tags". When the labels do not fit at all (360 dp at large font) the row scrolls.
- **GridLabel** for the names under icon squares (Add, Review, Add to wealth): up to two centred
  lines, never split inside a word; the font steps down to 80% for one long word or a name that needs
  three lines (Food and dining at large font), then ends in "…".
- **Three figures in a row** (Grew, Put in, Market; Came in, Left, Per day) keep 4 dp on each side
  so a long figure never touches the dividers.
- **Navigation runs on the main thread** even when a screen goes back after a save finishes.
- **Market on Wealth**: money cannot grow before it is put in. A holding's invested amount is counted
  from its first recorded value, also when older values were added after the holding was saved.
- **Home's review strip** reads "6 to check", the same number and words as the review screen's
  title (repeating items that are due are counted on both), with "1 message was already in your
  Axio import" under it.


## 14. Round 4 build notes (R4-*)

- **Own money (R4-1).** `core/categorise/OwnMoney` decides from the text of a credit (payee, note,
  SMS body): a money-back pattern (redeem, maturity, "prin and int", closure), the owner's name (all
  words, or a UPI ID that starts with the first name) or one of the owner's UPI IDs (accounts' VPA
  plus the saved list). `AxioMapper.plan` turns such credits into transfers in (no "from" account);
  `SmsInbox.place` does the same for new SMS, first joining an existing transfer of the same amount.
  `Repo.repairOwnMoneyNow` fixes saved entries once (`r4_fix` flag), only ones never edited
  (`updatedAt == createdAt`), not repeating, not on a card. Saving the owner's name runs it again.
- **SMS copies (R4-2).** `Repo.mergeSmsCopiesNow` matches each SMS-made entry with the nearest
  imported entry without an SMS link: same amount, same side, within 2 days, same account, an
  account-less import, or the same bank with the same card-ness. The import is kept and takes the
  SMS link, account, edited category, note, repeating link and tags.
- **Wealth history (R4-3).** `core/wealth/WorthHistory` works per bank: the last reading before a
  month end plus the bank's own moves after it, or the first reading walked back by its moves.
  `Repo.backfillHistory` replaces points before the first app open (`first_day` setting) and keeps
  the app's own daily points.
- **Tabs (R4-4).** One plain tab navigation for the bottom bar and for links to a tab:
  `popUpTo(HOME)` with `launchSingleTop`, no saved or restored state. Saved and restored state was
  what left Home unable to open after Spends and its chart. Each screen's period lives in
  `Repo.memory` (`ScreenMemory`), not in the back stack (R4-8).
- **Home (R4-9).** `HomeR4.kt`: `SpendsCard4` and `WorthCard4`, both tapping to their tab. The
  category bar uses the month's budget spends less refunds by category (top three and Other); the
  worth bar groups banks and cash, then holdings by type. The small line uses the last snapshot of
  each of the last 12 months. "Set date" opens a new repeating bill with the category, name and
  amount filled (`recurringEdit(fromCat = …)`).

## 15. Round 5 build notes (R5-*)

- **Moves once (R5-3).** `core/moves/Moves.summarise` takes the period's transfers and card bills
  and pairs a debit-only leg (from an account, no "to") with a credit-only leg (to an account, no
  "from") of the same amount within 3 days on different accounts; a pair, or one row with both
  accounts, counts once. It splits the total into deposits paid out, between banks and card bills
  (`MoveSummary`). `Breakdown` and Spends both use it. "Salary not in yet" shows on the current
  month when less than a quarter of the plan's take-home has come in.
- **Tappable bars (R5-1, R5-2, R5-10).** `ui/component/R5Charts.kt`: `TapBars` (vertical, amount on
  each bar, picked bar solid, others faded, optional budget line; each bar is a button tagged
  `bar_<key>`), `HBars` (rows with a bar, tagged `hbar_<key>`) and `PickedLine` (what is picked, its
  amount, Clear). The category drill (`drill_bars`) narrows its total and rows to the picked month.
  `Months.kt` (`spends/months?m=`) is opened by the Spends ring: a bar for each month (up to the last 24, at least 6), the
  picked month's total, came in, against the budget, and its categories, tags and transactions.
- **Insights (R5-10).** `core/insights/Analysis`: `byWeekday` (per-day average over the days of
  that weekday in the period), `weekSplit`, `byDayPart` (morning 5–11, afternoon 12–16, evening
  17–21, night; a time of exactly midnight means "no time" and is counted apart), `trends` (this
  month so far against the average of the last 3 months at the same day of the month), `together`
  (category pairs often on the same day), `pace` (spent so far, even pace by today, projected month
  end, per day left) and `payees`. The Insights view model reads from 3 months before the period so
  trends have their history, and filters back to the period for the rest.
- **Payees (R5-9).** `TxnDao.payeeCounts` (payee and count, most used first); `PayeeMatch.find`
  matches what is typed at the start of the payee or of any word, up to 5.
- **Trading hint (R5-11).** `InvestHint.looksLikeInvesting` checks payee and category words;
  **Make it a transfer** only changes the type on screen, saved when the owner saves.
- **Backup files (R5-4).** `core/backup/BackupZip` writes a zip with zip4j: `track-it-data.json`
  (the `DbSnapshot` of every table) and `manifest.json` (app, version, schema, time, rows per
  table), AES-256 when a PIN is given. `open` takes a daily zip or a zip of the whole folder (it
  picks the newest `track-it-YYYY-MM-DD.zip` inside) and throws `BackupException` with a reason
  (not a backup, newer version, needs PIN, wrong PIN, damaged). `DailyBackups` holds names, paths,
  the keep rule (every day for 30 days, then the newest of each month) and catch-up.
- **Where (R5-4, R5-5).** `BackupFolder` works on the picked tree (`DocumentFile`, persisted
  permission), makes `Track-it/backups/YYYY/MM`, writes with "wt", adds `README.txt`, lists
  recursively and prunes, removing empty month folders. Files are made as
  `application/octet-stream` so the name stays exactly as given. `DriveStore` keeps the Drive REST
  calls; `DriveAuth.words` turns Google's errors into plain words ("Needs a one-time Google setup"
  when the app is not registered, which is the state until `docs/DRIVE_SETUP.md` is done).
- **PIN (R5-6).** `KeyVault.storeBackupPin` seals the PIN with its own Keystore key and removes the
  round 2–4 passphrase keys. The PIN field is `NumberPassword`, autocorrect off, digits only, max 4,
  with an eye.
- **Schedule (R5-7).** `BackupWorker` (`daily-backup`) is a one-time job delayed to the chosen
  time that plans the next day each run; it writes the folder backup and starts
  `DriveBackupWorker` (`drive-backup`, network: unmetered or connected, 5 retries). On app start
  and at each run `catchUp` starts `backup-catch-up` at once when the last success is older than
  today's planned time. 3 failed days post a notification.
- **Restore (R5-8).** `BackupManager.restore` opens the file before touching anything, refuses a
  newer schema, loads the snapshot, puts this phone's `backup_*` settings back, and keeps the PIN
  that opened the backup on a phone that had none.

## 16. Round 6 build notes (R6-*)

- **Month bars (R6-1).** `DrillVm.build` kept the period's start date when a bar was picked, so a
  bar before the start (the bars reach back at least six months) listed nothing and showed ₹0. A
  picked month now filters by that month alone; the bars and the list use the same rows.
- **Insights against the usual (R6-2).** `core/insights/Analysis`: `SpendItem.fixed` marks rent,
  bills and subscriptions (a repeating item, a category with the budget mode Fixed, or a category of
  an active bill or subscription). `fixedCategories` adds categories with exactly one spend in each
  of the 3 months before. `trends` stretches nothing: a finished month against the usual; in the
  month under way a fixed category against its usual once paid (else "Not paid yet"), a day-to-day
  category against the average of the 3 months before up to the same day (`Trend.compareTo`,
  `byDay`). `pace` projects fixed categories at max(now, usual) and day-to-day ones at now plus
  their usual rest of the month (no history: a straight line); "on pace by now" is the fixed costs
  paid plus an even share of the rest.
- **The + button (R6-3).** `MainFrame` passes its scroll state to `ScreenFrame` and hides the + (fade
  and scale) while scrolling down, showing it at the top, at the end and when scrolling up. The end
  spacer is 96 dp.
- **Ask for the balance (R6-4).** `core/balance/BalanceChecks.forBank` holds what each bank's own site
  says, checked on 13 Dec 2026:

  | Bank | How | Number | Text | Source |
  |---|---|---|---|---|
  | HDFC | SMS | 7308080808 | I want to know my Balance | HDFC's account balance page (register first with Customer ID and account digits to the same number) |
  | SBI | SMS | +919223766666 | BAL | SBI's quick missed call banking page (register with REG and account number to 07208933148) |
  | ICICI | SMS | 9215676766 | IBAL | ICICI's balance enquiry page (add the last 6 digits for a second account) |
  | Kotak | Missed call | 18002707300 | | Kotak's Insta Balance page |
  | PNB | Missed call | 18001802223 | | PNB's missed call banking page |
  | Bank of Baroda | Missed call | 8468001155 | | Bank of Baroda's missed call banking page |
  | Canara | Missed call | 8886610360 | | Canara Bank's missed call banking page |

  Union Bank of India's and Axis Bank's own pages gave no balance number that could be confirmed, so
  none is built in; the sheet asks for it once and keeps it (`balance_check_<id>` setting).
  `BalanceIntents` builds `ACTION_SENDTO smsto:` with `sms_body`, or `ACTION_DIAL tel:`; no SMS
  permission is used. `BalanceReplies.read` accepts an SMS from a known bank sender that states a
  balance and has no moved-money or card-limit words; `Repo.accountForBalanceReply` picks the account
  (last digits, else the one asked about within an hour, else the bank's only account; never a card).
  `SmsInbox` updates that account's balance when the reply is newer than the balance held.

## 17. Round 7 build notes (R7-*)

- **Database v5 (`MIGRATION_4_5`).** `holding` gains `startDate`, `tenureMonths`, `atMaturity`
  (NONE, REINVEST, TO_ACCOUNT), `reinvestMonths`, `maturityAccountId`, `liquidityDays`,
  `emergencyPaise` and `maturedThrough`; `recurring` gains `paidFrom` (BANK or SALARY); `account`
  gains `emergencyPaise`; a new `wealth_posting` table holds salary-cut instalments, which move no
  money between accounts. `MIGRATION_4_5_PAYROLL` sets existing EPF, VPF, NPS and provident fund
  items to SALARY, and the same SQL runs after restoring an older backup.
- **Repeating money and tenure (R7-1 to R7-3).** The asset form (`AssetEdit`) has the repeat
  picker for every type, built-in or his own, and a "No end / Tenure" choice. `core/wealth/Tenure`
  keeps start, tenure and maturity in step: `TenurePlan.withStart`, `withMonths` and
  `withMaturity` work out the third from the other two.
- **Maturity (R7-4, R7-5).** `Repo.processMaturitiesNow` runs at the end of every
  `postDueRecurring` (opening the app and the daily worker). `Tenure.due` lists every maturity
  since `maturedThrough`, so a missed day catches up and a term is never handled twice. Reinvest
  writes the matured value, makes it the new amount invested, starts the next term (same tenure or
  `reinvestMonths`) and keeps `rateBp`; a recurring deposit's instalments run on to the new
  maturity. Pay out adds a transfer into the chosen bank, sets the holding's value to 0, archives
  it and pauses its instalments. The matured value is the compound value at the holding's rate, or
  the last recorded value when there is no rate or it has instalments.
- **Paid from (R7-6, R7-7).** A BANK instalment is a transfer from the bank into the holding
  (`recurringId` in `investmentIds()`), so the bank balance drops and Spends and Insights show
  "Invested" as its own line: income − spent − invested = left. A SALARY instalment is only a
  `wealth_posting` row and a value step on the holding. `PaidFrom.defaultFor` gives SALARY for
  EPF, VPF, NPS and provident fund types; the form's "Cut from salary" switch and `Repo.setPaidFrom` change it, from the
  next instalment on.
- **SIP and RD SMS (R7-8).** Both ways in reach the same instalment. An SMS that arrives first
  is matched by `SmsInbox` to the investment item (`RecurringMatch.dueFor`), saved as its transfer
  and added to the holding once (`recordInvestmentNow`). A debit already saved as a spend (from an
  SMS or an import) when the instalment falls due is found by `InvestmentLink.find` (same amount
  within 2%, within 3 days, same bank, preferring one whose name is in the text) and turned into
  that instalment's transfer, so it is not posted a second time. Salary-cut items never match a
  bank SMS.
- **Restore that never fails (R7-9).** `DbSnapshot.load` restores table by table and row by row.
  `core/restore/RestoreFix.fit` makes each row fit the current table: unknown columns dropped,
  missing required columns take the table default or an empty value, unknown enum values take the
  first choice. `repairLinks` clears links to rows that are not there (a category, an account, a
  holding, a tag) instead of failing on the foreign key. Every fix is a `RestoreIssue`;
  `saveRestoreNeeds` keeps the list, adds holdings with a maturity date but no start or tenure,
  and, from a backup made before round 7, each repeating investment with the "Paid from" it was
  given, so he can check it. Wealth shows a "Needs details" card that opens
  `R7Restore` (each item opens its form; "Done" clears the list). Only a damaged zip, a wrong PIN or
  a file that is not a backup stops a restore.
- **Grid (R7-10).** Each cell of "Add to wealth" is a fixed-width column; the label is
  `GridLabel`, a `Text` that fills the cell's width with centred text (one or two lines, the font
  steps down before it cuts), so even a one-line label sits under its icon.
- **Dates from a tenure (R7-3).** `HoldingEntity.plan()` works out the missing date (start from
  maturity minus tenure, maturity from start plus tenure), and `saveHolding` stores both through
  `withPlanDates()`, so a start and a tenure always show a maturity date.
- **Links after a restore (R7-9).** Besides `repairLinks`, `DbSnapshot.repairSoftLinks` clears
  links that the database does not enforce (a transaction's category, account or repeating item;
  a repeating item's category, account or holding; a holding's maturity account) when the row they
  point to is missing, and lists each one. Old history is rebuilt (`backfillHistory`) only for a
  backup made before schema 5, so a current backup comes back exactly as it was.
- **Refresh balance removed (R7-11).** `BalanceAsk`, `RepoR6` and `core/balance` are deleted,
  with their settings and the SMS reply reader.
- **The + button (R7-12).** The main frame draws it only on the Home and Spends tabs.
- **Emergency money (R7-13 to R7-15, R7-22).** `Repo.emergencySourcesNow` lists every bank
  account and every holding that could count, with what counts (all of it, an amount, or none:
  `emergencyPaise` null, a value, or 0). The Emergency screen (`R7Wealth`) toggles and edits each
  one, and its month bars draw the target as a dashed line (`TapBars` with `line`); Home, Wealth and Plan read the same total. `emergencyHistory` gives month-end totals for 12
  months. The target is months of spending or a rupee amount (`setEmergencyTarget`).
- **Wealth detail (R7-16, R7-17).** Tapping the net worth chart opens `WealthDetail`: a pie of each
  type's share, bars by type, the net worth trend with openings (R7-21) and each type with its
  holdings. `core/wealth/Liquidity` groups everything by how quickly it can be taken out (defaults
  in REQUIREMENTS R7-17); a holding's `liquidityDays` overrides its type's default.
- **Export (R7-18 to R7-20).** The export screen has a Spends / Wealth / Both choice.
  `CsvExport.build` makes `README.md` first, then `transactions.csv`, `holdings.csv`,
  `accounts.csv` and `repeating.csv` as the choice needs; `core/export/ExportReadme` is the single
  list of files and columns, so the README and the CSV headers cannot disagree. `PdfWriter` draws
  the spends statement and, with wealth, `WealthExport.text`: totals, a section per type, the
  reach groups and every holding and bank.
- **"Grew" (R7-21).** `WealthMath.opening` treats a holding's first recorded value as its opening
  value on the day it was entered, not as growth since the period's start, and `withOpenings` adds
  each opening to the net worth line from that day, so the line does not jump at the end.
- **Income into a bank (R7-23).** `Repo.incomeAccount` picks the account salary went into last,
  else the first bank account; the Add screen uses it for income and never a card.

## 18. Round 8 build notes (R8-*)

- **SmsReader (core):** `mandateDone` finds a mandate word (AutoPay, e-mandate, mandate, standing instruction, SI,
  recurring payment) near a done word (success, executed, processed); its position counts as a debit word. `mandateSetup`
  (registered, created, set up, cancelled, modified and the like, near a mandate word, but not "registered mobile")
  makes the message nothing unless it has "Txn Amt" or a debit word. Pre-debit wording ("upcoming", "pre-debit",
  "will be charged / processed / deducted / paid") joined the `due` words. The payee of a mandate alert comes from
  "For NETFLIX Txn Amt" style text (`mandatePayee`) first; a plain auto-debit message tries the usual payee patterns first.
- **Cards:** `cc` is an account keyword for the card ending; `ccRx` ("CC 4417", "CC XX4417") makes the instrument a
  credit card when no account is named; a mandate on a "Card" with no account named is a credit card too. `cardBillRx`
  also reads "towards ... CC XX4417", and the card-bill other ending is looked for after the last "card" or "CC".
- **Dates:** a date the message labels as its own ("Dt:", "Date", "dated") is believed up to 400 days back; unlabelled
  dates keep the 10-day window, so old test fixtures and ordinary alerts behave as before.
- **Re-sent alerts (SmsInbox.resentCopy):** before anything is placed, a message is a copy when the same sender and
  words were read 6 hours or more earlier, or when it dates itself before the day it arrived and a message for the same
  bank, amount, ending, payee and reference was read around that date. A copy is remembered as seen (no body kept) and
  adds nothing. New queries `sameBody` and `withAmount` on `SmsDao`; no schema change (database stays at version 5).
- **Subscriptions:** no new code was needed once the alert parses: the existing step 2 of `SmsInbox.place` links it to
  the posted instalment or posts it once from the SMS; R8-5 checks both orders.

## 19. Round 9 build notes (R9-*)

- **Cause (R9-1):** `SmsReader.read` decides debit or credit from words like "debited", "spent", "paid". "Txn Rs.45.00 On HDFC Bank Card ..." has none, so it returned `Ignored(NO_TXN)` and the message was stored only as seen.
- **Reader:** a new `txnSpend` pattern ("Txn Rs", "Txn of Rs", "Txn Amt Rs") counts as a debit word. A UPI message that names "Card nnnn" and no account is `CREDIT_CARD`. `date()` also reads "On dd-mm" with the year taken from when the message arrived. Payee-added notices are skipped before direction is decided.
- **Fallback (R9-2):** when no debit or credit word matches, `guess()` returns a debit with `ParsedSms.guessed = true` only if the sender is a known bank, a currency amount and an account or card ending are present, and none of the `notSpend` words (balance, statement, due, limit, reward, points, beneficiary, KYC, PIN, login, request, blocked, registered, loan and similar) appear. Promos are still skipped first.
- **Inbox:** `SmsInbox.place` skips the repeating-item match, the transfer and card-bill links, and auto-confirm for a guessed spend, so it always lands in Review as PENDING, and the receiver's usual notification fires.
- **Re-read once (R9-6):** skipped messages are stored with no text, status IGNORED, and their hash, so the catch-up worker never looked at them again. `READER_VERSION = 9` and the setting `sms_reread_version` mark when a look again is due. On the first start after the update, and on the next catch-up run, the worker reads the last 7 days and calls `SmsInbox.reread` for each message. That replaces only a machine-skipped record (IGNORED, empty text, no amount, bank or transaction) and places the message with `review = true`, so it never auto-confirms. Records with text (a transaction the user deleted) and DISMISSED records are never touched. A re-sent copy is still found to be a copy and stays seen.

## 20. Round 10 build notes (R10-*)

- **Database v6:** tables `goal` and `goal_step` (MIGRATION_5_6). A goal's saved amount is the sum of its steps (START, REPEAT, HAND). No money moves; `roomFor` caps steps at what is still free in the place the goal sits.
- **Purposes:** stored as the setting `emergency_purposes` (encoded list of name + amount or months). `purposesOf` falls back to the old target or months as one purpose, so older data needs no migration. Settings rows are in every backup.
- **EmergencyPlan (core):** have, target, purposes and the three reach groups (`Reach.of(days, penalty)`), with the marker and fill on one scale.
- **Goals:** `postDueGoals` sets aside each due repeating amount once (keyed by due date); `takeReachedGoals` tells a goal once and again only after it drops below; `takeGoalReminders` sends each goal's reminder once a month, not for reached goals or when turned off. Both run from the existing daily worker and at start.
- **Day rules (core `DayRule`):** 1 to 31 with clamping, LAST_DAY 40, FIRST_WORKING 41, LAST_WORKING 42, used by repeating items, goals and goal reminders, and by SMS matching through the same schedule.
- **History (R10-15):** `backfillHistory` rebuilds every point up to yesterday with holdings at their opening value, so a holding entered today is a starting value, not growth, and the last step has no jump. `bankBalanceNow` rolls a bank balance forward by movements after its last reading, so a one-sided own transfer still moves both balances (R10-17).
- **Bank messages (R10-18):** the edit screen's "From a bank SMS" row opens every message tied to the entry (`sms_record.txnId`), with sender and time; an SMS entry with none, or with an empty text from an older version, shows the older-version note.
- **Screens:** `design/v10/png` holds the emulator screens as built (sample data).

## 21. Round 11 build notes (R11-*)

- **One ledger for every figure (core `Ledger`, `LedgerBuild`):** each account, card and holding is a book with anchors
  (a balance typed by hand, a bank message's balance, or an assumed opening) and entries (spends, income, moves,
  instalments, value updates). A book's value at a time is its last anchor plus entries after it; entries at or before
  an anchor are already inside it. The Wealth list, the bank edit sheet, net worth, the chart, Grew/Put in/Market and
  the ledger list all read this one model (`RepoR11.ledger`, `ledgerBalance`, `ledgerView`), read at the end of today.
- **The HDFC gap (R11-3):** the list used to take the last bank-message balance and add every transaction dated after
  it, while the edit sheet showed only the stored balance. A move whose second message came later, a salary posted after
  its own message, or an older or re-sent alert replacing the balance made the list count the same money twice. Now each
  message's balance is an anchor at its own time, re-sent copies (same text 6 h or more later) and messages about an
  older day (by the date the message states) never set a balance, and the sheet and list read the same ledger figure.
- **Card dues (R11-12):** card spends are entries on the card's book (owed, negative); a bill payment from a bank is a
  move between two own books, so net worth doesn't change. With no due typed by hand, card spends before the start of
  last month are taken as paid (`settledBefore`) so years of imported history don't show as owed.
- **Salary account (R11-6, R11-7):** settings `salary_account` and `salary_item` (no database change). Spends with no
  account land in the salary account's book.
- **Skips (R11-9):** settings `skip.r.<id>` and `skip.g.<id>` hold date windows (`SkipWindows`); posting checks them.
- **Goal alert (R11-4):** setting `goal.alert.<id>`, on by default; the notifier only tells a reached goal when it is on.
- **Holdings in the ledger (R11-11):** a holding's book is anchored at the value it was entered with. Values typed
  for older days are market moves leading up to it; instalments that fell due before it was entered are put in, and
  the value entered already holds them, so entering a holding is never growth or put in.
- **Colours (R11-5):** different codes are not enough (round 10's mutual funds and bank greens were different codes that
  looked the same), so `TypeColours.assign` works on how colours look: a palette of 24 ordered so each colour is the
  furthest in CIE Lab from those before it, and for the types on screen each built-in kind keeps its own colour only if
  it stands clearly apart (distance 28 or more) from those already used, otherwise every type takes the free colour that
  looks most different from all used so far. Past 24 types, `TypeColours.colour` spreads more around the wheel.
- **Day picker (R11-15):** `DayRule.choices` lists first day, last day, first working day, last working day, then 2nd to 31st.
- **Database:** still version 6; round 11 settings travel in backups as settings rows.

## 22. Round 12 build notes (R12-*)

- `SmsInbox.ingestWithReason` returns what became of a message (reading off, bank not picked, no transaction, already
  read, added, failed). `ingest` wraps it, so every older caller is unchanged.
- The live reader (`SmsReceiver`) records each bank message's outcome in a log of the last 20 (`sms_read_log`:
  time|bank|outcome, never the words). An exception no longer loses the message: it is logged and a catch-up runs.
- `SmsCatchUpWorker`: hourly (unique work `sms-catch-up`, policy UPDATE so the old 6-hour work is replaced), window
  `max(scan start, min(newest read − 2 days, now − 3 days))`, or the last 7 days for "Check recent messages now" and after
  a reader update. `MainActivity.onStart` starts one on every open, at most every 15 minutes (`sms_last_scan`).
- Bank SMS shows `SmsHealthSection`: four checks with a dot (sage when fine, warning colour when not), the first
  problem in words with "Open Track-it's phone settings", when messages were last checked, the check-now button, and
  the last six log lines. It refreshes every few seconds, so it updates on return from the phone's settings.


## 23. Round 13 build notes (R13-*)

- One split per place (`core/wealth/Parts.kt`): every bank account, the cash wallet and every holding splits into
  emergency + goal parts + free. A goal's part in a place is a % of its value (`goal_source.percentBp`, follows the
  value) plus the rupee steps set aside there (`goal_step.holding/sourceId`). Emergency "all of it" is the value minus
  the goal parts; a fixed emergency amount is kept as typed. Free can go below zero only when the value falls; the app
  then lists the place on Wealth and Goals ("More set aside than it holds") and the owner picks which part to lower.
  Saving never makes free negative (`Repo.saveGoalFull` checks room per place and says how much is free).
- Set-aside lines (`goal_line`): amount, schedule and day rule, source (salary, which sets aside in the salary account,
  a bank or a holding) and skip dates (`skip.gl.<id>`). Each due instalment is one REPEAT step with its line id, so a
  re-run never posts twice. Marker only: no transaction, no change in net worth.
- Used (`Repo.markGoalUsed`): bank and cash parts take nothing off; holding parts become a value point of −part on the
  holding and a transfer of the same amount into the bank picked (net worth the same). The goal keeps what it had set
  aside (`usedSavedPaise`) and its parts drop to zero. Linked spends (`goal_spend`) get `goalCoverPaise`, shared out
  from what was set aside in order; `planPaise = amount − cover` is what counts against the monthly plan. Unlinking a
  spend or linking another recomputes the covers, so spending less frees the rest and spending more counts the
  difference as normal spending.
- Nudge: `Notifier.transactions` asks "Is this for <goal>?" with Yes and No when a new spend is within 20% of an open
  goal's amount (or of what is left to save). Yes links it through `NotificationActionReceiver`; No only dismisses.
- Shares: `core/format/Share.kt` formats one decimal and "<0.1%" for a share above zero that rounds to 0, used on Home,
  Wealth, the wealth detail, Spends, breakdowns and the PDF statement.
- Expected return: `holding.expectBp`, optional on every type, shown with a 5-year projection labelled as the owner's
  estimate; it never changes a value or net worth. The interest rate field stays on the types that had it.
- Database version 7 (`MIGRATION_6_7`): new tables `goal_source`, `goal_line`, `goal_spend`; new columns
  `goal.usedAt/usedSavedPaise`, `goal_step.holding/sourceId/lineId`, `txn.goalCoverPaise`, `holding.expectBp`. The data
  step gives each goal its old place as a source, its old repeating amount as one line, and its steps their place and
  line. A backup from schema 1 to 6 goes through the same step on restore.

## 24. Round 14 build notes (R14-*)

- **Cards (R14-1):** `LedgerBuild.cardAnchors` gives each card a start (the due typed by hand, else owing nothing at the
  start of last month, else just before its first entry) and then walks its entries. Whenever bill payments and refunds
  pass what is owed, it adds a `CARD_PAID` point at zero, which shows in the ledger as "Bill paid was more than the
  spends recorded". The round 11 rule dropped spends before last month but kept the bills that paid them, so a card
  could show money owed to the owner. Imports can also leave a bill twice on the card side.
- **Where history starts (R14-2):** account books (banks, cash, cards) are `flatBefore`: before their first known
  balance they stay at it, and entries before it are left out of the ledger. Working back from a later balance only
  works when every outflow was recorded. Investments, SIPs and money sent to people usually aren't, so a year worked
  back could start far below zero. `Ledger.knownFrom()` is the latest first balance among accounts with activity
  before it. The period is not cut there, because recorded investment values before it are real history; the Wealth
  tab says "Bank balances are known from …" under the chart instead. Cutting the period was tried first and dropped:
  it hid real market moves. Holdings keep the round 11 rule: entered at a value, that value is where they start.
- **Wealth (R14-1e, 1f):** a "Credit cards · what you owe" section lists each card. Its sheet shows "What you owe on
  this card now" (`Repo.cardDueNow`, worked out even when the card is not counted), takes a typed due, and has the
  count switch. It has no emergency or salary switch.
- **Update and restore (R14-1g, R14-3):** `Repo.round14Once` brings every card that isn't archived into net worth and
  sets `r14_cards_on`. It runs at app start and after a restore. A backup made before round 14 has no mark, so it runs
  there too. No schema change: the database stays at version 7.
