# Track-it: testing

How every requirement in [`REQUIREMENTS.md`](REQUIREMENTS.md) is checked. There are four
layers; the first three run in GitHub Actions on every push to `main`.

| Layer | Where | Runs on | What it covers |
|-------|-------|---------|----------------|
| 1. Unit tests | `core/src/test` | Any JVM (`./gradlew :core:test`) | Money, formatting, Axio import, SMS parsing, plan maths, recurring engine, wealth maths, backup crypto |
| 2. App JVM tests | `app/src/test` | JVM with Robolectric (`./gradlew :app:testDebugUnitTest`) | Room DAOs and repositories, ViewModels, Compose screenshot tests (Roborazzi) |
| 3. Instrumented tests | `app/src/androidTest` | Android emulator in CI | Real database encryption, navigation, add / edit flows, Keystore |
| 4. Manual checks | This document, §5 | Ashutosh's phone | Real Drive sign-in, fingerprint, install over the previous APK, real bank wording |

All test data is synthetic. Real messages, exports or balances are never committed.

## 1. Unit tests (`core`)

### Money and formatting (P-5)
- Parse `"640"`, `"640.5"`, `"1,20,000"`, `"₹ 12,34,567.89"`, `"Rs.486"`, `"INR 2,000.00"` to paise.
- Reject empty, zero, negative, three decimals, letters.
- Format to Indian grouping: 0, 999, 1,000, 99,999, 1,00,000, 12,34,567, 1,23,45,67,890; paise shown only when non-zero; compact forms (₹14.2k, ₹1.2L, ₹3.4Cr).

### Axio import (IM-1 … IM-8)
Fixture `core/src/test/resources/axio/sample.csv` mirrors the real export's shape
(preamble, header, quoted fields, amounts with commas, `'-` placeholders, multi-tag cells,
footer) with made-up rows.
- Header found after the preamble; footer and blank rows ignored; malformed rows counted as skipped.
- Each IM-3 mapping case: DR+Yes, DR+No, DR+No in TRANSFER / BILL PAYMENT, CR+Yes, CR REFUND, CR+No.
- Tags `#Flat, #Online` → two tags; account `HDFC credit 4417` → HDFC, credit card, 4417.
- Category matching ignores case and punctuation (`FOOD & DRINKS` ↔ `Food and drinks`).
- Importing the same file twice gives the same import keys (IM-7).

### SMS (SM-2 … SM-9)
Fixture `core/src/test/resources/sms/messages.tsv`: sender, body, expected fields
(direction, amount, last4, payee, instrument, balance) or `IGNORE` with a reason. At least
3 messages per listed bank and wallet, plus OTPs, promos, declines, due reminders.
- Every fixture row parses to the expected fields or is ignored for the expected reason.
- Sender ID normalisation (`AX-HDFCBK-S` → `HDFCBK`).
- Payee key normalisation; dedupe hash stable; transfer pairing (SM-8) within one day only.
- Property test: random bytes and random words never throw.

### Income, transfers and card bills (SM-8, SM-11 … SM-13, IM-9)
- Own transfer: HDFC debit "to own a/c" and Kotak credit of the same amount 12 minutes later join as one transfer (SURE); 31 minutes apart → no join.
- **False match:** a ₹5,000 UPI payment to a stranger and an unrelated ₹5,000 credit from another person 5 minutes later → ASK, never SURE; after answering NO the same pair is not asked again; YES makes the next one SURE.
- Same account debit and credit never join; one credit never joins two debits; the closest debit in time wins.
- UPI payment to one of his own VPAs with no credit SMS → transfer to that account.
- Card bill: "Rs 24,310 debited from A/c XX3301 towards HDFC Bank Credit Card XX7788" plus "Payment of Rs 24,310 received on your card XX7788" → one card payment, neither spend nor income; card "payment received" alone → card payment, not income.
- A refund credit on a card ("refund", "reversal", "cashback") stays a refund, not a card payment.
- Salary: a credit from ACME TECH into SBI ··3301 saved as Salary → the next credit from ACME TECH into SBI ··3301 for a different amount gets Salary; the same sender into another account does not.
- Import: an Axio row "CC BILL PAYMENT" logged as an expense becomes a card payment; a DR/CR pair between two of his accounts becomes one transfer; monthly spend totals drop by those amounts; re-import stays idempotent.

### App tests on the JVM (Robolectric, `SmsLinkingTest`)
Each test feeds sample bank messages through `SmsInbox` on an in-memory database:
- card bill debit, then card credit: one card payment, no spend, no income (SM-11);
- card credit first, then the debit: still one card payment (SM-11);
- a card purchase stays a spend (SM-11, negative case);
- a debit from one own account and a credit into another within 30 minutes: one transfer (SM-12);
- a stranger's credit of the same amount: only a question, and *No* is remembered (SM-12, false match);
- *Yes* joins the pair into one transfer (SM-12);
- *Not a card bill* splits a sure join back and is remembered (SM-11);
- salary is recognised by sender and account whatever the amount, and saved without review (SM-13);
- notification wording follows the kind (SM-14).
Robolectric's Android jars come through Gradle and run offline, so tests make no downloads.

### Device tests (`androidTest`)
- `PdfExportTest`: a 60-line statement writes three or more A4 pages with a valid PDF header (EX-2). `PdfDocument` needs a real device or emulator.

### Periods and breakdown (TX-6, TX-9, WL-9)
- This month, 3 months, 6 months and 1 year resolve to the right ranges on 1 Jan, 31 Mar, 29 Feb and mid-month; Custom accepts from = to and rejects from after to.
- Breakdown totals equal the sum of rows; shares add to 100%; transfers and card payments are excluded; a refund reduces its category; per-month series has one point per month in the range.
- Wealth change over a period uses the latest value at or before each end; a holding added mid-period starts from zero.

### PDF statement (EX-2)
- Statement model for a sample month: totals, category summary order, every transaction row with date, time, payee, account, category, tags and note; category and tag filters narrow both rows and totals; moves between accounts listed only when chosen and never in totals.
- App test: the written PDF opens with `PdfRenderer`, has the expected page count for 300 rows, and its text (extracted in the test) contains the period, totals and a sample note.

### Smart categorisation (AC-1 … AC-5)
- Key extraction: VPA from `to VPA swiggy.food@icici`, `UPI/P2M/123/swiggy@axl`, `trf to 98xxxxxx10@ybl`; NAME cleaning (`SWIGGY*ORDER 8842` → `swiggy`, `ZEPTO MARKETPLACE PVT LTD` → `zepto marketplace`); TEXT template identical for two messages that differ only in amount, date and reference.
- After learning Groceries + Home for `rajesh.kirana@okaxis`, a new ₹73 payment to the same VPA gets Groceries + Home; a different VPA gets nothing.
- VPA rule beats NAME rule beats TEXT rule when several exist.
- Correcting the category on a later transaction replaces the rule (latest wins); deleting the rule stops suggestions.
- Manual add: a typed payee fills category only when none was picked; never overrides a picked one.
- Import: rows with UNKNOWN / OTHER / empty category take the learned category; rows with a real Axio category keep it and teach the rule.

### Plan maths (PL-1 … PL-5)
- Free to spend with: no spending; spending under cap; over cap (negative); refunds; transfers and investments ignored; a one-off with `counts_in_cap = false`.
- Days left and per-day amount on the 1st, mid-month, last day, February in leap and normal years.
- Plan history: a cap edited in March applies from March, February unchanged.
- Category budget progress and the over-100% state.
- Report figures (RP-1): shares add to 100%; weeks split as 1–7, 8–14, 15–21, 22–28, 29–end.

### Recurring engine (RC-1 … RC-6)
- Monthly on the 31st clamps to 30 / 28 / 29.
- Every 3 months; yearly; end date; max count.
- Rent ₹11,000 with +10% each January: Dec 2026 ₹11,000, Jan 2027 ₹12,100, Jan 2028 ₹13,310.
- Due dates between last run and today, inclusive, after a gap of 10 days: all missed dates listed once.
- SMS matching window: amount within 2%, date within 3 days, same account.

### Wealth (WL-*)
- Net worth, allocation shares, emergency fund months, growth split into money put in and market growth; FD maturity value (quarterly compounding) and RD maturity value.

### Backup crypto (BK-2 … BK-7)
*Replaced in round 5 (see §10): these tests and `core/backup/Backup.kt` were removed.*
- Round trip: snapshot → encrypt → decrypt with passphrase → identical bytes; same with the recovery key.
- Wrong passphrase, wrong recovery key, flipped ciphertext bit, flipped header bit, truncated file: each fails with a typed error, never returns data.
- Passphrase change: new files open with the new passphrase; an old file still opens with the old one.
- Recovery key format: 24 characters, unambiguous alphabet, grouping and parsing ignore spaces and case.
- Retention (BK-5): from a list of 40 daily file names, keep the newest 7 and the last of each month.
- Next run time: today if the chosen time is still ahead, else tomorrow.

### Value reminder (WL-4)
- Due on the chosen day once a month, not again the same month, not when values were updated this month, not with no holdings.

## 2. App JVM tests (`app`)

- **DAOs** (Robolectric, in-memory Room): insert and query transactions with tags; month totals; unique `(recurring_id, recurring_due)`; unique `import_key`; deleting a category moves transactions (CT-3); case-insensitive unique names (CT-7).
- **ViewModels**: Add screen validation (TX-3), save creates the transaction with tags, edit updates every field (TX-4), filters and periods on Spends (TX-6, TX-9).
- **Wealth** (`WealthRepoTest`): a new holding starts with one value; a later edit adds a value with the extra money as put in; a SIP posts into its holding and counts as invested in the report; deleting a holding keeps its SIP.
- **Backup and restore** (`BackupRestoreTest`, real database, plain key sealer in place of the Keystore): every table round-trips through the snapshot; restore brings data back and keeps this phone's backup settings; a wrong or missing PIN changes nothing; a Drive zip has no PIN and a fresh phone takes the PIN that opened a folder backup; the round 2–4 "dest" setting becomes the two switches (round 5); the CSV export has a header and each holding (EX-1).
- **SMS ingest** (Robolectric, in-memory Room): an SMS for a manual transaction links instead of duplicating; a card bill pair becomes one card payment; an unsure transfer creates one question; the salary rule fills the category.
- **Notifications** (Robolectric `ShadowNotificationManager`): one notification per detected transaction with amount, payee, category and tags; transfer and card bill wording; *Looks right* confirms and cancels; *Change category* opens the right screen; three within 5 minutes are grouped; the switch off and the spends-only choice are obeyed; nothing is posted without the permission on Android 13.
- **Repeating items in Review** (`RecurringReviewTest`): an item set to wait for a look shows on each due date in the last 45 days; posting one adds it once and skipping one removes it (RC-2).
- **Cap line** (`SmsLinkingTest`): a spend notification says how much is left of the month's cap, counting the new spend; income gets no cap line (SM-14).

## 3. Instrumented tests (`app/src/androidTest`)

Run in CI on an Android 14 emulator (`reactivecircus/android-emulator-runner`, API 34, x86_64) in the `device` job.
- `DeviceSecurityTest`: Keystore sealing round trip; the database key is the same from two vaults; the database file is not readable as plain SQLite and reopens with its data; a plain database from an older build is copied into an encrypted one with every row; a full backup and restore with the Keystore, where a wrong or missing PIN changes nothing (SC-1, R5-6, R5-8).
- `DeviceSmsTest`: a bank SMS handed to the receiver as a real GSM PDU with a letters-only sender lands in Review and shows a notification (SM-5, SM-14).
- `AppStartTest`: the app opens its encrypted database and shows the first screen; turning on app lock sets `FLAG_SECURE`, turning it off clears it (ON-1, SC-3).
- `PdfExportTest`: a 60-line statement writes three or more A4 pages with a valid PDF header (EX-2).
- `ScreenshotTest`: renders 12 main screens with made-up sample data and saves a picture of each; CI uploads them in the `device-tests` artifact with a picture of the first screen after a clean install, to compare with `design/png` by eye.
- `EndToEndTest` (`e2e/`): one run that drives the installed app like a person would, in order:
  1. **Bank SMS through the emulator's modem.** `Modem.send` opens the emulator console (`10.0.2.2:5554`) and sends `sms send <sender> <text>`, so each message reaches the phone as a real incoming SMS with a letters-only sender (VM-HDFCBK, AD-SBIINB, JD-ICICIT, …). The console's `sms pdu` command is silently dropped on API 34 images, so plain `sms send` is used. Messages cover HDFC, Union, SBI, ICICI, AU, Axis and Yes: debit, credit, UPI, card spend, card bill payment, own-account transfer, salary, refund, OTP and offer. Each one is checked for type, account, amount and category; transfers and card bills are joined and counted as neither spend nor income; an unsure match shows as a question; OTPs and offers never appear.
  2. Smart category for a repeat UPI payee; the notification's amount, category and tags; both buttons.
  3. Custom category and tag, manual add with note and tags, edit, repeating items posted, filter totals on Spends.
  4. Wealth with every asset type, growth and emergency fund; Axio CSV import (card bill rows removed); PDF and CSV export with their contents read back; encrypted backup and restore; app lock.
  5. A screenshot of every screen.
  Each check prints `TrackitE2E PASS name` or `FAIL name` to logcat; the run fails if any check fails.
- Screenshots: `scripts/dump_shots.sh` prints every picture from the device into the job log as base64, because artifact downloads are not always reachable. They are decoded and looked at against `design/png` after each run.
- Compose test clock: the test's `mainClock` drives every Compose screen in the process, including `MainActivity` opened from a notification. The test moves the clock forward (`pump`, `uiWait`) before reading or photographing a screen, or the screen stays frozen.

## 4. CI

`.github/workflows/android.yml` on every push to `main` and on manual run:
1. `build` job: JDK 17, `./gradlew :core:test`, `:app:assembleDebug :app:assembleRelease`, `:app:testDebugUnitTest`.
   It checks the release APK with `scripts/check_apk.sh` (apksigner verify for v1/v2/v3, aapt2 badging,
   no `testOnly`, zipalign for 16 KB pages) and uploads it as `track-it-apk`.
2. `device` job: Android 14 emulator, `./gradlew :app:connectedDebugAndroidTest`, then the screenshots.
3. `install` job: on Android 16 emulators with 4 KB and 16 KB memory pages, `scripts/install_check.sh` copies
   the exact file that will be published to the phone, installs it with `pm install` (a package-installer
   session, like a file manager), starts it and takes a screenshot. The file published before the run is
   tried the same way, for comparison.
4. `publish` job: only when all of the above pass, replaces `track-it.apk` on the `latest-build` release.

Why the install job exists: a debug-type, v2-only build installed fine on stock Android 16 but a OnePlus
phone (OxygenOS 16) refused it as "package appears to be invalid". The published file is now a release-type
build signed with every scheme.

## 5. Manual checks on the phone

Run after each stage that touches the area. Install the APK from the latest green run.

**Install and first run**
- [ ] APK installs; a newer APK installs over it and keeps the data.
- [ ] Welcome → setup steps → Home. Each step can be skipped.

**Spends (stage 1)**
- [ ] Add an expense with a note, two tags and a past date; it shows under the right day.
- [ ] Edit it: change amount, category, tags, account; turn off *count in cap*; free to spend changes accordingly.
- [ ] Create a category and a tag from the Add screen; pick a colour; it appears in Categories and tags.
- [ ] Import an Axio export; the preview counts look right; importing it again adds nothing.
- [ ] Change the spending cap in Plan; Home updates.
- [ ] Type a payee you have used before; its last category and tags fill in by themselves.

**Periods, income, transfers, card bills, notifications, PDF (stage 3a)**
- [ ] Spends: switch between This month, 3 months, 6 months, 1 year and a custom range; totals and the breakdown change.
- [ ] Wealth: switch the period; net worth at the start and the change per holding look right.
- [ ] Mark one salary credit as Salary; next month's salary is tagged Salary by itself.
- [ ] Move money between two of your own accounts; it shows once, as a transfer, in neither spend nor income.
- [ ] Pay a credit card bill; it shows as a card payment, not as income or a spend.
- [ ] A spend SMS shows a notification with the amount, category and tags; *Looks right* closes it; *Change category* opens it.
- [ ] Export a PDF for 3 months with one tag; open it and check notes and tags are there.

**Repeating (stage 2)**
- [ ] Rent on the 1st with a yearly rise posts on the 1st and the January amount is higher.
- [ ] Turn the phone off over a due date; the item posts once when it is back on.

**SMS (stage 3)**
- [ ] Every bank, card and wallet you use is found in setup.
- [ ] A UPI payment, a card spend, a salary credit and a self-transfer each appear in the review queue correctly within a minute.
- [ ] OTPs and offers never appear.
- [ ] Pay the same UPI ID twice with different amounts; set the category on the first, and the second arrives with it already picked.

**Wealth (stage 4)**
- [ ] Add one holding of each group; update a value; growth chart shows the change.

**Security and backup (stage 5)**
- [ ] App lock asks for fingerprint after the idle time; recent-apps view is blank.
- [ ] Pick a folder, set a 4-digit PIN, set the time 5 minutes ahead; a zip appears in Track-it/backups/YEAR/MONTH.
- [ ] Zip the Track-it folder, restore it on a second phone (or after clearing data) with the PIN.
- [ ] A wrong PIN is refused and nothing changes.

## 6. Traceability

| Requirement group | Unit | App JVM | Instrumented | Manual |
|-------------------|------|---------|--------------|--------|
| P-5 money | ✓ | | | |
| ON-* onboarding | | ✓ | ✓ | ✓ |
| TX-* transactions | | ✓ | ✓ | ✓ |
| CT-* categories and tags | | ✓ | ✓ | ✓ |
| PL-* plan | ✓ | ✓ | | ✓ |
| RC-* repeating | ✓ | ✓ | | ✓ |
| SM-* SMS, links, notifications | ✓ | ✓ | ✓ (e2e) | ✓ |
| TX-9, WL-9 periods and breakdown | ✓ | ✓ | | ✓ |
| EX-2 PDF | ✓ | ✓ | | ✓ |
| IM-* import | ✓ | | ✓ | ✓ |
| AC-* smart categorisation | ✓ | ✓ | | ✓ |
| WL-* wealth, RP-* report | ✓ | ✓ | | ✓ |
| SC-*, BK-*, EX-1 | ✓ | ✓ | ✓ | ✓ |
| NF-* | | | ✓ (screenshots) | ✓ |

## 7. Round 2: tests from realistic messy inputs (R2-*)

These use **made-up rows shaped like a real Axio export and a real SMS inbox** (same columns, same quirks), never real data. The fixtures live in `core/src/test/resources/messy/` (`axio-sample.csv`, `sms.txt`).

| Test | Input | Must hold |
|------|-------|-----------|
| `BankDirectoryTest.nonBanksAreNotBanks`, `unknownHeadersAreNotGuessed`, `messyInboxOnlyListsBanks` | Brokers, telecoms, food apps, lenders and real bank headers; the messy SMS set | Only directory banks are banks (R2-1) |
| `AccountsTest.axioStrings`, `labels` | "HDFC credit 4417", "Union Bank  1188", "SBI credit XXXX", "SBI credit XX42", "Swiggy Money  Unknown", "CASH Spends" | Right bank, kind and last 4, or Cash / unknown (R2-2, R2-4) |
| `AccountsTest.importAndSmsShareAccounts` | Import account then an SMS from the same card | One account (R2-2) |
| `AccountsTest.maskedDigits` | "SBI credit XX42" with two SBI cards that fit | `Ask` with both (R2-2) |
| `AccountsTest.sameAccountAmountWithinTwoDays`, `notADuplicate` | Same account and amount a day apart; other account or 3 days apart | Duplicate only in the first case (R2-14) |
| `AccountsTest.balanceFollowsEveryChange` | Cash set to an amount, spends, withdrawal, edit | Balance follows each change (R2-5) |
| `AxioImporterTest.incomeByCategory` | CR rows: salary, refund, investment returns, account transfer, bill payment, bare CREDIT | Income, refund, income, transfer, card bill, Miscellaneous (R2-10, R2-12) |
| `AxioImporterTest.placeholderPlace`, `cashSpendsGoToCash`, `unknownAccountsAreNotBanks`, `categoryPlan` | Placeholder places, "CASH Spends", wallet names, unknown categories | No placeholder payees; Cash rows on Cash; wallets not banks; categories in the plan (R2-4, R2-5, R2-11, R2-13) |
| `InsightsTest.totalIsTheSumOfItsParts`, `unknownBalanceAddsNothingAndGoesLast` | Accounts with and without balances, cash, a holding | Parts with sources; unknown adds nothing (R2-6) |
| `InsightsTest.noHistory`, `withHistory` | 5 days, then 6 months of snapshots | "Not enough history" first, growth after (R2-7) |
| `InsightsTest.repeatsPlusFixedCategories`, `finderSuggestsMonthlyRepeats`, `insightsShowWhatWentUp` | Rent and a subscription monthly, one-off buys | Fixed costs and suggested repeats (R2-15, R2-29) |
| `MigrationTest` (Robolectric) | A version 2 database | Opens as version 3 with data kept |
| `Round2RepoTest` (Robolectric) | Real Room database | Miscellaneous fill, Paid from preselected, Cash wallet and emergency money, no ₹0 for unknown balances, sure merges and merge, non-bank SMS makes no account, manual entry plus its SMS counted once, search of 5,000 rows under 200 ms (R2-5, R2-6, R2-8, R2-9, R2-12, R2-14, R2-16) |
| `SmsLinkingTest` (Robolectric) | Transfers, card bills, salary, notifications | Unchanged from round 1, with round 2 account names |
| `EndToEndTest` (API 34 emulator) | Bank SMS through the emulator modem, an Axio file, holdings | Adds with Paid from and the category picker, Spends ring per period, Wealth all time and per period, net worth equals its parts, emergency money from marked money only, net worth sources screen, screenshots of every round 2 screen |
| `EndToEndTest.a16_hideAmounts` (API 34 emulator) | Eye closed, then the three checkboxes in each mix | Net worth, spend amounts and transaction amounts hidden only when ticked; nothing ticked hides nothing (R2-25) |
| Install job (API 36, 4 KB and 16 KB pages), `scripts/install_check.sh` | The file that gets published, and the file published before it | Installs and opens; installs over the earlier file keeping its data and opens with no crash |

## 8. Round 3: layout and per-item checks (R3-*)

Round 3 adds two device tests and a script. All use sample data only (`SampleData.seed`: eight
sample accounts such as "Everyday card" ··4417 and "Salary account" ··2207, eight months of
imported spends, a sample rent of ₹22,000, a ₹35,000 monthly budget and six sample bank SMS).

| Test | What it does | Checks |
|---|---|---|
| `LayoutAuditTest` (run by `scripts/layout_check.sh`) | Opens every round 3 screen and sheet: Home, Add (expense, income, transfer, category sheet, repeat), Review, Spends with the period sheet and its tabs, category detail, new category with the colour picker, Insights, Wealth with the bank sheet, Add to wealth, Accounts, Edit account, Merge, Delete, Settings, Hide, Search, Net worth, Repeating, Categories | A button label never wraps or spills out of its button; the big numbers stay on one line; text never runs outside the thing you tap or off the screen; tabs are not cut off; no word is split across two lines ("Subscriptio / ns"); tiles and swatches tagged as squares or circles are as wide as they are tall (2 px allowed). Sizes are each element's own size and place, not the part a scrolling list happens to show, and text is compared by the width of its lines, since the overflow flags Compose reports are not reliable. Each screen waits until its figures have loaded. One report and one screenshot per screen. |
| `scripts/layout_check.sh` | Runs `LayoutAuditTest` four times on the API 34 phone: 411 dp and 360 dp wide (density 420 and 480 on the 1080 px Pixel 6), each at font scale 1.0 and 1.3 | Fails the device job if any of the four runs reports a problem |
| `Round3Test` (in the normal device run) | One step per item of the owner's round 3 list (#1 … #32) and R3-45 … R3-50 | Each step writes pass or fail with a screenshot `r3-<item>.png` and a line in `r3-report.txt`; the test fails at the end if any step failed |
| `EndToEndTest` (updated) | The round 2 run on the round 3 screens: the period sheet with Apply, the note dialog on Add, the Hide sheet, Review header "N to check" | Every round 2 item again (R3-41) |

The screenshots and reports are in the `device-screens` artifact of the Android workflow run.

**Installing over the published build.** The two Android 16 install jobs (normal and 16 KB pages)
install the new file on its own, then install the build published before it (0.1.51 for round 3)
and the new one over it, start it and look for crashes (`scripts/install_check.sh`). That the data
itself is kept is checked by `MigrationTest.threeToFourKeepsData` in the unit tests: a version 3
database with a transaction and an emergency account is moved to version 4 and read back unchanged.
The database only adds columns in round 3; nothing is dropped.

**Core check added in round 3:** `NormalizeTest`: a holding saved today with older values recorded
afterwards counts its invested amount from its first value, so Market over 3 months, 6 months and
all time is the real gain (+₹20,000, +₹30,000, +₹40,000 in the sample), not minus the invested sum.

## 9. Round 4: per-item checks (R4-*)

| Test | What it does | Checks |
|---|---|---|
| `Round4Test` (device run, log tag `TrackitR4`, `r4-report.txt`) | Sample data plus a made-up owner "Riya Verma": a deposit payout, a UPI from the owner's own ID and a friend's payment imported; a spend imported and also made from an SMS; a new SMS from the owner's UPI ID | R4-1 (payout and own UPI are transfers in, the friend's payment stays income, Spends "Came in" equals real income), R4-2 (one row left), R4-8 (All time line, period kept across tabs on Spends and Wealth), R4-4 (Home opens every time after Spends ×5, the card and the chart), R4-5 (ring figure without paise), R4-6 (gear), R4-7 (Settings → Monthly plan), R4-3 (a big income on an account with no balance leaves past points unchanged), R4-9 (Home cards, Net worth opens Wealth, banks-only "not complete" on Home and Wealth, Rent "Set date") |
| `OwnMoneyTest`, `WorthHistoryTest` (core unit tests) | Text rules for own money; history per bank from readings and moves | Payout patterns, owner name and UPI IDs, a stranger's name; readings before and after a month end, walking back before the first reading, holdings and card dues |

Round 3's `Round3Test`, `LayoutAuditTest` and `EndToEndTest` run again unchanged except for the
Home card's header text.

## 10. Round 5: per-item checks (R5-*)

| Test | What it does | Checks |
|---|---|---|
| `Round5Test.round5Items` (device run, log tag `TrackitR5`, `r5-report.txt`) | Sample data, a move seen from both accounts, this month's salary removed; then about 2,400 more spends over 16 months at all times of day for scale | R5-3 (moved total counts the pair once, "Salary not in yet", left "of ₹35,000", the moved line opens the split), R5-2 (ring opens month by month, last month's bar shows last month, its transactions), R5-1 (category bar picks a month, Clear), R5-9 (typing "Swi" suggests Swiggy, one tap fills it), R5-11 (payee "Trading" offers Make it a transfer), R5-10 (every Insights section; tapping a month, a weekday, a time of day and a payee), R5-6 (the PIN eye, two different PINs refused in words, the same PIN saved), R5-5 (Drive says it needs the one-time Google setup), R5-7 (daily work planned at the chosen time, a missed day caught up), R5-4 (the file lands at `Track-it/backups/YYYY/MM/track-it-YYYY-MM-DD.zip` with README, is locked, the keep rule), R5-8 (wipe the phone and its PIN, then restore from a zip of the whole folder: a wrong or missing PIN changes nothing; every table's rows, money totals and every setting match; Spends and Wealth show the same figures) |
| `Round5Test.freshInstallRestore` (device run after `adb uninstall`, `r5-fresh-report.txt`) | The workflow uninstalls the app, installs it again and runs only this test with `freshRestore=1`, using the folder zip and the expected figures that `round5Items` left in Downloads | R5-8 on a truly fresh install: no data and no PIN before; a wrong PIN refused; every table, total and setting the same as the old phone; Spends and Wealth the same; the PIN came with the restore |
| `MovesTest`, `AnalysisTest`, `DailyBackupsTest`, `BackupZipTest` (core unit tests) | Pairing moves; weekday, time of day, trends, together and pace; names, paths, keep rule, catch-up; zip with and without PIN | A pair within 3 days counts once, not across 4 days or on the same account; weekend share, midnight left out; trend at the same day of month; 32 kept for 1 Sep–13 Dec; AES-256 read by plain zip4j, a folder zip picks the newest, wrong PIN, cut-off file, newer schema |
| `BackupRestoreTest` (Robolectric) | Real database through the new manager | Restore round trip, wrong or missing PIN changes nothing, Drive zip without PIN, old "dest" setting migrated |

Round 4's `Round4Test`, `Round3Test`, `LayoutAuditTest`, `EndToEndTest` and `DeviceSecurityTest`
run again; the end-to-end moved totals now count a move once, and the backup checks use the PIN.

## 11. Round 6: per-item checks (R6-*)

| Test | What it does | Checks |
|---|---|---|
| `Round6Test.round6Items` (device run, log tag `TrackitR6`, `r6-report.txt`) | Sample data over eight months, plus a gym subscription paid in the 3 months before and not yet this month | R6-1 (his path: month by month → last month → Travel → a bar five months back lists that month; then all 6 bars of Food, Shopping and Travel from a one-month period, each total and count equal to the database), R6-2 (rent paid on the 1st is not "up", the unpaid subscription says "Not paid yet", the month end is below this month stretched), R6-3 (Insights: + at the top, hidden while scrolling down, back at the end and over no text), R6-4 (SBI opens Messages with BAL to its number, Kotak opens the dialer, savings accounts have the button and cards don't, the SBI sheet, Union Bank asks for its number and keeps it, a reply with last digits and one without update the right accounts, a card is untouched, Wealth shows the new balance) |
| `AnalysisTest`, `BalanceCheckTest` (core unit tests) | Trends and pace; bank directory and replies | Rent on day 1 not up, an unpaid subscription has no change, a fixed item never stretched, month end counts rent once; numbers per bank, encode and decode, balance-only replies read, a spend or a card limit is not a reply |

The earlier rounds' device tests, `LayoutAuditTest` and the fresh-install restore run again.

## 12. Round 7: every id enforced in CI (R7-*)

The owner asked that none of the 23 items, nested parts included, can be skipped. So each id and
sub-id is listed in `docs/round7-ids.txt`, and CI fails when any of them has no passing check on the
phone.

| Test | What it does | Checks |
|---|---|---|
| `Round7Test.round7Items` (device run, log tag `TrackitR7`, `r7-report.txt`) | Sample data over eight months, then an RD paid from a bank, EPF (default), NPS (default), VPF switched to a bank, weekly gold, a yearly item of his own type, three FDs at maturity (reinvest same tenure, reinvest for 6 months, pay into a bank), a mutual fund with no end and an FD with only a tenure | R7-1 (instalments posted for every schedule, the repeat options on his own type's form), R7-2 and R7-3 (the form's term line: no end; start, tenure and maturity worked out), R7-4a/b/c and R7-5 (each FD's new term, amount, rate and the bank transfer; a second run does nothing), R7-6a/b (bank balance, wealth postings, the Spends money line and Insights "Invested"), R7-7 (defaults, the switch on the form), R7-8 (a SIP debit SMS becomes the instalment, an EPF-sized debit does not), R7-10 (each label's centre within 2 px of its icon, one line), R7-11 (no refresh text anywhere in Wealth), R7-12 (+ on Home and Spends only), R7-13/14/15/22 (Emergency list, toggle and amount change the total on Home and Wealth, the 12-month chart, the target in rupees), R7-16/17 (Wealth detail pie, bars, trend, types; reach groups add up; changing a holding's days moves it), R7-21 (Grew is not the holdings entered today), R7-23 (income defaults to the bank after a card spend), R7-18/19/20 (the three choices, files per choice, every CSV header equals the README's columns, README first in the zip, every transaction in the period, wealth PDF pages and rows) |
| `Round7Test.restoreOldBackup` (inside the run above) | Makes a backup exactly as 0.1.84 would: schema 4, no round 7 columns or table, an EPF item paid from a bank, a spend whose category is missing and one whose payee is missing, zipped with a PIN | R7-9a–9i: a wrong PIN and a cut-off file stop it; otherwise every table's count, every type's sum, balances, tags and categories come back; EPF becomes cut from salary; the dangling links are repaired; "Needs details" lists the EPF item and the fixes; the Wealth card and the list show, and Done clears it |
| `Round7CoreTest` (core unit tests) | The rules behind each item | Due dates for each schedule, tenure maths, reinvest and pay out, maturities once with the old rate, money left after bank and salary investing, payroll defaults, SIP link window, row fitting, reach groups, export scopes, README and CSV headers, wealth PDF text, openings, rupee target |
| `MigrationTest.fourToFiveKeepsDataAndSetsPayrollToSalary` | A v4 database migrated to v5 | Rows kept, new columns present, EPF items set to salary |
| `tools/r7_gate.py` (device job step "Round 7 gate") | Reads `docs/round7-ids.txt` and `r7-report.txt` | Fails CI if any id or sub-id has no PASS line, if any line says FAIL, or if a line names an id not in the list. The build job runs it on the core test results too, for information only. |

The earlier rounds' device tests, `LayoutAuditTest` (with the Wealth detail, Emergency, Needs
details and Export screens and the asset form added), the fresh-install restore and the Android 16
installs run again.

## 13. Round 8: every id enforced in CI (R8-*)

- `docs/round8-ids.txt` lists R8-1 to R8-5. `tools/r7_gate.py --round 8` fails the device job when an id has no PASS
  line in `r8-report.txt` or any FAIL line. The build job prints core coverage for the same ids.
- Core: `Round8SmsTest` (6 tests, names start with their id): his HDFC alert word for word with sample card digits,
  other AutoPay, e-mandate and SI successes, failed, upcoming, set-up and cancelled messages, CC endings, a bank
  payment towards a CC, and labelled old dates. Bank sites don't publish their alert texts, so the other formats are
  the usual shapes, written as samples. Every older fixture in `sms/messages.tsv` still passes.
- Phone: `Round8Test` sends the alert through the real SMS receiver in two parts and waits for the notification
  (R8-3); ingests his alert and checks the record, card and confirmed spend (R8-1, R8-2); checks failed, upcoming and
  set-up messages add nothing; re-sends the same alert a day later and an old alert in other words 20 days later
  (R8-4), and keeps two real same-amount payments minutes apart; and links AutoPay alerts to a subscription posted
  first and to one posted after (R8-5).

## 14. Round 9: every id enforced in CI (R9-*)

- Ids: `docs/round9-ids.txt` (R9-1 … R9-6).
- Core: `core/src/test/kotlin/app/trackit/core/sms/Round9SmsTest.kt`. The owner's HDFC alert word for word with sample card digits 4417, five sibling formats (samples), the fallback, ten messages that must stay out, and earlier rounds' messages.
- Phone: `app/src/androidTest/kotlin/app/trackit/layout/Round9Test.kt`, log tag `TrackitR9`, report `r9-report.txt`. His alert arrives through `SmsReceiver` as a real PDU and is checked for the spend, the card account, the payee and the notification; siblings; a new wording landing in Review with auto-confirm on and still not posted; eight messages that add nothing; a re-sent copy; the round 8 AutoPay alert; and the one-time re-read (skipped message read again into Review, a second read adds nothing, a dismissed message stays dismissed, a re-sent copy stays a copy, it runs only once).
- Gate: `tools/r7_gate.py --round 9` fails the build if any R9 id has no passing phone check. Every earlier round's gate, the fresh-install restore, the layout check and the Android 16 installs still run.

## 15. Round 10: every id written into the gate before the code (R10-*)

The owner asked for this order: every item and nested part first goes into the test plan and the CI
gate, then the code. `docs/round10-ids.txt` lists 37 ids (R10-1a … R10-18b). The device job fails
when any of them has no PASS line in `r10-report.txt` or any line says FAIL.

| Test | What it covers |
| --- | --- |
| `Round10CoreTest` (core, names start with their id) | Emergency maths: need vs have, surplus and shortfall, the marker position, the three reach groups adding up, purposes summing to the target, a pre-round-10 target becoming one purpose, history counting a holding only from its first month (R10-1 … R10-5). Goals: set-aside never above what the holding has, net worth unchanged, progress, what's left, expected finish from a repeating amount, reached once (R10-6 … R10-9). The day rules: 29th to 31st with clamping in Feb (leap and not) and Apr, first/last day, first/last working day when the month starts or ends on a weekend, a salary on the 30th matching the last working day (R10-16). Starting value vs growth for holdings entered on 14 and 15 Dec in an Aug 2025 to Dec 2026 history (R10-15). |
| `Round10Test.round10Items` (phone, tag `TrackitR10`, `r10-report.txt`) | Sample data over many months, then: Emergency screen numbers, marker, groups and purposes (add, rename, re-amount, delete) on screen; month bars with a holding added mid-history; goals made, edited, reminders off, reached notification once, deleted with the money still in place, Goals section shares and gaps; arrow opens the detail; pie re-tap and tap-outside clear; one percentage base on both screens with its label; Grew and the chart's last step; the day picker's new choices and their posted dates; HDFC to SBI transfer samples in order, late and missing; the full SMS view and the older-version note. |
| `Round10Test.round10Items`, last step | A backup with goals and purposes round-trips, and a backup made as 0.1.93 would (schema 5, no goal tables) restores everything else with no goals (R10-11c). |
| `MigrationTest.fiveToSixKeepsDataAndAddsGoals` | A v5 database migrated to v6 keeps its rows and gains the goal tables. |

Every earlier round's gate, the fresh-install restore, install over 0.1.93 on Android 16, and the
layout check at 411/360 dp × font 1.0/1.3 (with the new Goals and Emergency screens added) run again.

Results (run 49581789462, 0.1.94): round 10 gate 37 of 37 ids with 48 phone checks and none failing; the round 7
(34 ids, 60 checks), round 8 (5 ids, 12 checks) and round 9 (6 ids, 17 checks) gates still pass; every earlier
round's tests, the fresh-install restore, the layout check at 411/360 dp × font 1.0/1.3 (now with the Emergency
purpose dialog, Goals, one goal and the goal form) and installs on Android 16 (4 KB and 16 KB pages) pass; core tests 218 pass.

## 16. Round 11: ledger maths first (R11-*)

`docs/round11-ids.txt` lists 37 ids (R11-1 … R11-16). The device job fails when any has no PASS line in
`r11-report.txt` or any line says FAIL.

| Test | What it covers |
| --- | --- |
| `Round11CoreTest` (core) | Anchors and entries, double counting when the other side of a move arrives later, a salary posted after its message, typed balances, re-sent and older-day alerts (R11-3); salary account and overspend to the paisa (R11-7); ledger lines summing to the change in net worth and a randomised reconciliation over salary, bank and card spends, bill payments, own moves, instalments from bank and from salary, goal set-asides, skips, value updates and hand edits (R11-8); Put in, Market, Grew (R11-11); chart with holdings entered today (R11-10); card dues (R11-12); colours, liquidity, bank icon colour, day picker order, skips (R11-5, 9, 13, 14, 15). |
| `Round11Test.round11Items` (phone, tag `TrackitR11`, `r11-report.txt`) | Sample data only. Wealth detail rows open the right sheet; the sheet equals the list; a typed balance then a later spend; HDFC to SBI sample move with the SBI message first; re-sent and older-day alerts; the goal form's reminder and reached-alert boxes and the notifier; salary switch, a last-working-day salary and its message linking; no-account spends and an overspend; card dues and a bill payment; skips made on the calendar, posting nothing inside and resuming after; Put in, Market, Grew equal to the ledger on screen; every day picker starting with the four specials; the ledger section, its sums and tapping a line; 40 seeded random operations reconciled per book and in total. |
| `Round11Test`, last step | A backup with the round 11 settings round-trips; a 0.1.94-shaped backup restores with matching counts, and a holding entered today after it doesn't jump the chart (R11-16, R11-10). |

Every earlier round's gate (7 to 10), the fresh-install restore, install over 0.1.94 on Android 16 (4 KB and 16 KB
pages) and the layout check at 411/360 dp × font 1.0/1.3 run again.

**Results (CI run 49676516966, 0.1.106):** round 11 gate 37/37 ids, 39 phone checks, none failing; rounds 7 to 10 gates, restores of 0.1.93 and 0.1.94 backups, installs over the previous build on Android 16 (4 KB and 16 KB) and the layout check all pass. Fixes found on the way: the amount search check searched an amount the visit no longer had (test fixed, app was right); the balance sheet check now waits for its figure; the install check counts only Track-it crashes, not the emulator keyboard's.

## 17. Round 12: the owner's alert as it arrives, and messages missed on purpose (R12-*)

- Core: `Round12SmsTest` reads his alert word for word with line breaks (sample card digits, handle and reference), with
  Windows line breaks and on one line, and the ₹45 alert of the same shape.
- Phone: `Round12Test` sends the alert through the emulator's modem (the real Android path, with line breaks) and checks
  the record, the HDFC card account and the notification. It then sends messages while reading is off, so the live reader
  misses them, and checks that each is found: by the hourly check even when a newer message was already read, by
  "Check recent messages now", and by opening the app (MainActivity), with a notification; and that a second check adds
  nothing. It checks the health section in Bank SMS, with the battery optimised and then unrestricted, and that the
  reading log keeps no words.
- Gate: `tools/r7_gate.py --round 12 --ids docs/round12-ids.txt --need device`; every earlier round's gate still runs.


## 18. Round 13: the split always adds up (R13-*)

- Core: `Round13CoreTest` (19 tests): the split for % and rupee parts, room per place, a value fall, emergency with and
  without a fixed amount, Used with bank and holding parts, less and more spent than set aside, one-decimal shares and
  "<0.1%", and the expected-return projection.
- App unit: `MigrationTest.sixToSevenMovesGoalsAndKeepsNumbers` moves round 12 goals to sources, lines and placed steps.
- Phone: `Round13Test` builds a goal across a liquid fund, a PPF share and the salary account through the screen; checks
  the split, the block on saving too much, the warning when the fund's value falls, several lines with their own source
  and skip dates, Used through the screen with two spends and a holding moved into the bank, the plan, the ledger,
  linking and unlinking, a goal waiting for its spend, the nudge from an SMS with Yes from the notification, and the SMS
  coming again. A property check runs 40 random value changes, set-asides, emergency changes, skips, lowers and a Used,
  and after each one checks that every place's parts add up to its value, nothing counts twice and net worth moves only
  with values. Then a round 12 shaped backup is restored and compared goal by goal.
- Gate: `tools/r7_gate.py --round 13 --ids docs/round13-ids.txt --need device`; every earlier round's gate still runs.

## 19. Round 14: card dues and the history start (R14-*)

- Core (`round14/Round14CoreTest.kt`, 9 tests): spends and bills, a bill counted twice, spends taken as paid then billed,
  typed dues, 200 random card histories with copies against a model that never goes into credit, a year of history
  before a December balance (start equals that balance, Grew only after it), `knownFrom`, 100 random Grew = lines
  checks, holdings entered later.
- Round 11 core tests changed where they checked a balance worked back before the first one (R11-3c, R11-3e) and the
  random check now models the card rule. The round 11 phone check models it too.
- Phone (`Round14Test`, 13 ids): every id above on the emulator, the card sheet driven on screen, the update step run on
  a database with all cards switched off (every table and transaction compared), and a schema 7 backup without the
  round 14 mark restored.
- Gate: `tools/r7_gate.py --round 14 --ids docs/round14-ids.txt --need device`, with rounds 7 to 13 still gated.
