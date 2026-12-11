# Track-it: testing

How every requirement in [`REQUIREMENTS.md`](REQUIREMENTS.md) is checked. There are four
layers; the first three run in GitHub Actions on every push to `main`.

| Layer | Where | Runs on | What it covers |
|-------|-------|---------|----------------|
| 1. Unit tests | `core/src/test` | Any JVM (`./gradlew :core:test`) | Money, formatting, Axio import, SMS parsing, plan maths, recurring engine, wealth maths, backup crypto |
| 2. App JVM tests | `app/src/test` | JVM with Robolectric (`./gradlew :app:testDebugUnitTest`) | Room DAOs and repositories, ViewModels, Compose screenshot tests (Roborazzi) |
| 3. Instrumented tests | `app/src/androidTest` | Android emulator in CI | Real database encryption, navigation, add / edit flows, Keystore |
| 4. Manual checks | This document, §5 | Ashutosh's phone | Real SMS, real Drive, fingerprint, install over the previous APK |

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
- Tags `#Flat, #Online` → two tags; account `HDFC credit 2593` → HDFC, credit card, 2593.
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
- Round trip: snapshot → encrypt → decrypt with passphrase → identical bytes; same with the recovery key.
- Wrong passphrase, wrong recovery key, flipped ciphertext bit, flipped header bit, truncated file: each fails with a typed error, never returns data.
- Passphrase change: new files open with the new passphrase; an old file still opens with the old one.
- Recovery key format: 24 characters, unambiguous alphabet, grouping and parsing ignore spaces and case.
- Retention (BK-5): from a list of 40 daily file names, keep the newest 7 and the last of each month.

## 2. App JVM tests (`app`)

- **DAOs** (Robolectric, in-memory Room): insert and query transactions with tags; month totals; unique `(recurring_id, recurring_due)`; unique `import_key`; deleting a category moves transactions (CT-3); case-insensitive unique names (CT-7).
- **ViewModels**: Add screen validation (TX-3), save creates the transaction with tags, edit updates every field (TX-4), filters on Spends (TX-6).
- **Screenshot tests** (Roborazzi): every implemented screen rendered at 390 × 844 dp with sample state, compared with the stored reference image in `app/src/test/screenshots`. A change in pixels fails the build; references are updated on purpose with `./gradlew :app:recordRoborazziDebug`. Reference images are also uploaded as a CI artifact so the look can be compared with `design/png` by eye.

## 3. Instrumented tests (`app/src/androidTest`)

Run in CI with `reactivecircus/android-emulator-runner` (API 34, x86_64).
- App starts to onboarding on a clean install; finishing onboarding lands on Home (ON-5).
- Add an expense with two tags, see it on Home and Spends, edit it, delete it and undo (TX-2, TX-4).
- Create a category and a tag from inside the Add screen (CT-6).
- Axio import of the sample file through the real file picker result (IM-7 counts).
- (Stage 5) The database file is unreadable as plain SQLite; Keystore wrap and unwrap of the database key.

## 4. CI

`.github/workflows/android.yml` on every push to `main` and on manual run:
1. `core-and-app` job: set up JDK 17 and the Android SDK, `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug`, upload `app-debug.apk` and test reports.
2. `instrumented` job: emulator, `./gradlew :app:connectedDebugAndroidTest`.

A run is green only when both pass. The APK is downloadable from the run's **Artifacts** section
(`track-it-debug-apk`).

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
- [ ] Set a nightly time 5 minutes ahead; a backup appears in Drive.
- [ ] Restore on a second phone (or after clearing data) with the passphrase, then with the recovery key.
- [ ] A wrong passphrase is refused and nothing changes.

## 6. Traceability

| Requirement group | Unit | App JVM | Instrumented | Manual |
|-------------------|------|---------|--------------|--------|
| P-5 money | ✓ | | | |
| ON-* onboarding | | ✓ | ✓ | ✓ |
| TX-* transactions | | ✓ | ✓ | ✓ |
| CT-* categories and tags | | ✓ | ✓ | ✓ |
| PL-* plan | ✓ | ✓ | | ✓ |
| RC-* repeating | ✓ | ✓ | | ✓ |
| SM-* SMS | ✓ | | | ✓ |
| IM-* import | ✓ | | ✓ | ✓ |
| AC-* smart categorisation | ✓ | ✓ | | ✓ |
| WL-* wealth, RP-* report | ✓ | ✓ | | ✓ |
| SC-*, BK-*, EX-1 | ✓ | | ✓ | ✓ |
| NF-* | | ✓ (screenshots) | ✓ | ✓ |
