# Track-it: changelog and current state

This file is updated at the end of every round, together with `REQUIREMENTS.md`, `DESIGN.md`,
`TESTING.md` and the screens in `design/`. Anyone (person or agent) picking the work up should
start here, then read the round's section in each doc.

## Current state (updated 2026-12-27)

- **Round:** 14, built and tested on 2026-12-27 (every id passes; see round 14 below).
- **Last published build:** the stable link
  `https://github.com/ashutosh-here/Track-it/releases/download/latest-build/track-it.apk`
  is 0.1.120, the round 14 build (CI run 52032266904). Round 13 was 0.1.114, round 12 0.1.110, round 11 0.1.106, round 10 0.1.94, round 9 0.1.93, round 8 0.1.92, round 7 0.1.91, round 6 0.1.84, round 5 0.1.82, round 4 0.1.75, round 3 0.1.69, round 2 0.1.51.
- **Final results (run 52032266904):** round 14 gate passed, 13 of 13 ids with 13 phone checks and 9 core tests;
  rounds 7 to 13 gates still pass; all 53 emulator tests, the fresh-install restore and the layout check pass; core
  tests pass; installs on Android 16 (4 KB and 16 KB pages), over the previous build, pass. Database version 7.
- **Branch:** `main` only. No other branches or pull requests.
- **What to read for round 14:** this changelog section, REQUIREMENTS §26 (R14-*), DESIGN §24, TESTING §19,
  `docs/round14-ids.txt`, `tools/r7_gate.py --round 14`, screens in `design/v14/png`.
- **What to read for round 13:** this changelog section, REQUIREMENTS §25 (R13-*), DESIGN §23, TESTING §18,
  `docs/round13-ids.txt`, `tools/r7_gate.py --round 13`, screens in `design/v13/png`.
- **What to read for round 12:** this changelog section, REQUIREMENTS §24 (R12-*), DESIGN §22, TESTING §17,
  `docs/round12-ids.txt`, `tools/r7_gate.py --round 12`, screens in `design/v12/png`.
- **What to read for round 11:** REQUIREMENTS §23 (R11-*), DESIGN (ledger and colours), TESTING §16, `docs/round11-ids.txt`,
  `tools/r7_gate.py --round 11`, screens as built in `design/v11/png`.
- **What to read for round 9:** REQUIREMENTS §21 (R9-*), DESIGN §19, TESTING §14, `docs/round9-ids.txt`.
- **What to read for round 8:** REQUIREMENTS §20 (R8-*), DESIGN §18, TESTING §13, `docs/round8-ids.txt`.
- **What to read for round 7:** REQUIREMENTS §19 (R7-*), DESIGN §17, TESTING §12, `docs/round7-ids.txt`,
  `tools/r7_gate.py`, screens in `design/v7/` (as built) and canvas page "J · Round 7 · as built".
- **What to read for round 6:** REQUIREMENTS §18 (R6-*), DESIGN §16, TESTING §11, screens in `design/v6/`.
  Its ask-the-bank button was removed in round 7 (R7-11).
- **What to read for round 5:** REQUIREMENTS §17 (R5-*), DESIGN §15, TESTING §10, screens in `design/v5/`.
- **What to read for round 4:** REQUIREMENTS §16 (R4-*), DESIGN §14, TESTING §9, screens in `design/v4/`.
- **What to read for round 3:** REQUIREMENTS §15 (R3-*), DESIGN §12 (research) and §13 (build
  notes), TESTING §8, screens in `design/v3/` (411 dp wide; `README.md` maps screens to R3 ids).
- **What to read for round 2:** REQUIREMENTS §14 (R2-1 … R2-30), DESIGN §11, TESTING §7,
  screens in `design/v2/` (`README.md` maps each screen to its R2 ids).
- **Open items:** the one-time Google setup for Drive backup (`docs/DRIVE_SETUP.md`) and a private
  release key (both need the owner). Held at the owner's request: a restore check sent to his email.

## How the repo is kept in sync

Each round does all of these before it is called done:

1. Requirements for the round written as numbered items in `docs/REQUIREMENTS.md`.
2. Build approach in `docs/DESIGN.md`, matching what was actually built.
3. Tests listed in `docs/TESTING.md`, matching what CI actually runs.
4. Screens in `design/` (round 1 in `design/screens`, round 2 in `design/v2/screens`, round 3 in
   `design/v3/screens`, then `design/v4` to `design/v7`, and `design/v10` as built), with PNGs
   rendered by the `render-designs` workflow.
5. A dated entry below: what changed, what passed in CI and on the virtual phones, what is open.

## Round 14 (2026-12-26)

**Why:** the owner asked whether spending past his monthly plan comes out of his salary account. It does: every spend
leaves the account that paid for it. His screenshots showed two real problems, and he approved fixing both, with the
update correcting what is already on his phone and nothing else broken.

**Causes (traced on his imported history, locally; none of it is in the repo):**
- Cards: the round 11 rule took card spends before last month as paid but still counted the bill payments that paid
  them, so a card showed money owed to him. His import also left many bill payments twice on the card side (one row
  with the bank, one without). So counting a card made him look richer, and it was switched off.
- All-time Grew: with no balance before December, each bank was worked back over more than a year from its December balance.
  Investments, SIPs and money sent to people were never recorded as leaving the banks, and much of his spending was on
  cards, so the banks started far below zero. Grew was measured from that start.

**What changed:**
- R14-1: a card owes its spends, refunds and bills from the due typed by hand, else from the start of last month. It is
  never in credit: when bills pass what is owed, the extra is taken as paying spends the app never saw, and the ledger
  says so ("Bill paid was more than the spends recorded"). Wealth lists each card under "Credit cards · what you owe".
  Its sheet shows the due, takes the real one from the card's app, and has the count switch. Once, on update or
  after restoring an older backup, every card that isn't archived is counted in net worth. After that his switch stands.
- R14-2: banks, cash and cards are known from their first balance. Before it they stay at that balance, and activity
  before it changes nothing, so no worked-back start below zero. The period is not cut: recorded investment values
  still count. The Wealth tab says "Bank balances are known from …" when that date is inside the period.
- Nothing stored changes but the card switches and one setting (`r14_cards_on`). Transactions, categories, tags,
  accounts, holdings, goals, repeating items and the other settings are untouched. Database stays at version 7.
- Tried and dropped: cutting the period to the first day every balance was known. It hid real market moves on
  holdings, and the first full run caught it.

**Result:** 0.1.120, CI run 52032266904, all green. Round 14 gate passed: 13 of 13 ids with 13 phone checks
and 9 core tests. Rounds 7 (34 ids, 60 checks), 8 (5, 12), 9 (6, 17), 10 (37, 48), 11 (37, 39), 12 (11, 20) and
13 (34, 35) still pass. All 53 emulator tests on Android 14, the fresh-install restore and the layout check pass.
Installs on Android 16 (4 KB and 16 KB pages), over the previous build, pass. Database version 7. It took six full
runs. The runs caught the period cut hiding investment history, restore checks that needed to allow the update's
one mark, and phone checks that depended on the time of day or a sample typed due. All are fixed above.

**Tests:** `docs/round14-ids.txt` (13 ids), `core/…/round14/Round14CoreTest.kt` (9 tests), round 11 core and phone
checks updated to the card rule, `app/src/androidTest/…/layout/Round14Test.kt`.

## Round 13 (2026-12-16)

**Why:** the owner wants one goal to draw on several holdings in his own proportions (a mutual fund can hold two or
three goals' worth of money, with part of it his emergency money), several set-aside lines per goal from different
sources, a way to mark a goal as used that takes the money out once, shares with a decimal (Cash showed 0%), an
expected return on every type, and the Add asset screen showed Term and "Take out in" twice in his EPF screenshot.

**What changed:**
- R13-1, R13-2: every account, the cash wallet and every holding splits into emergency + goal parts + free. A goal
  takes a rupee amount or a % from as many places as he likes. Saving more than a place has free is blocked with how
  much is free. If a value falls below what is set aside, Wealth and Goals say so and he picks which part to lower;
  nothing is cut by itself. Emergency "all of it" now means what no goal has set aside, so a place shared with a goal
  is no longer counted twice; places with no goal show the same emergency money as before.
- R13-3: several set-aside lines per goal, each with its own amount, day, source (salary, a bank or a holding) and skip
  dates. Setting aside moves no money. A goal's old single repeating amount became one line.
- R13-4: Used. He picks the spends that paid for the goal from the last 30 days (closest to the goal amount first), or
  marks a spend later with "Counts toward a goal", or answers "Is this for <goal>?" on a spend close to a goal's amount.
  Nothing links by itself. Holding parts move into the bank he picks; the spend is the one deduction. Linked spends stay
  out of the monthly plan up to what was set aside; spending less frees the rest, spending more counts as normal.
  Money is moved only into a bank whose balance is set (otherwise it would vanish from net worth), and never more than a
  holding holds. The ledger summary shows money taken out of a holding as "Taken out", not as a negative "Put in".
  A bank with no balance set is never listed as short of what goals set aside there.
- R13-5: shares have one decimal everywhere, and "<0.1%" for a share above zero that rounds to 0.
- R13-6: an optional expected return on every type, shown as a 5-year estimate that never changes a value or net
  worth. Bonds never had an interest rate field; the expected return covers them.
- R13-7: the code shows Term and "Take out in" once on every type (checked on the phone for all of them); his EPF
  screenshot was two screenshots joined, so the repeat was in the picture, not on the screen.
- Test fixes found while running the full suite: the round 12 check waits for the phone's messages app to store a
  message before looking for it, slow checks on a busy emulator wait longer, and the bank sheet reads its salary fields
  and its balance separately so neither waits on the other.
- Database version 7 (new tables `goal_source`, `goal_line`, `goal_spend`); the update and older backups move goals
  without changing their numbers.

**Result:** 0.1.114, CI run 49902862028, all green. Round 13 gate passed: 34 of 34 ids with 35 phone checks
and 19 core tests, none failing. Rounds 7 (34 ids, 60 checks), 8 (5, 12), 9 (6, 17), 10 (37, 48), 11 (37, 39) and 12 (11, 20)
still pass; all 52 emulator tests on Android 14, the fresh-install restore and the layout check pass; installs on
Android 16 (4 KB and 16 KB pages), over the previous build, pass. Database version 7. It took four full runs: the
first three found a net worth drop when Used moved money into a bank with no balance set, a goal in such a bank listed
as short, the ledger label check, and three checks that were slow on a busy emulator; all fixed above.

**Tests:** `docs/round13-ids.txt` (34 ids), `core/…/round13/Round13CoreTest.kt` (19 tests),
`MigrationTest.sixToSevenMovesGoalsAndKeepsNumbers`, `app/src/androidTest/…/layout/Round13Test.kt`, and
`tools/r7_gate.py --round 13` in CI.

| id | checked |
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


## Round 12 (2026-12-16)

**Why:** the owner's HDFC credit card UPI alert of 16 Dec (₹80, "Txn Rs.80.00 / On HDFC Bank Card … / At *…@ptybl /
by UPI …", one part per line) was not caught and showed no notification. The ₹45 alert of 15 Dec has the same shape.

**Cause found:** not the reader. The reader reads this exact wording, with its line breaks, Windows line breaks or on one
line, and the `-S` sender (core test `Round12SmsTest`, and the same check on the phone). So the message most likely never
reached the app as it arrived: the phone did not let it run (battery set to optimised, SMS access off or held back as a
restricted setting for an app installed from a file, HDFC not picked), and the inbox catch-up only ran every 6 hours and
only looked back 2 days from the newest message already read. A failure inside the live reader was also silent.

**What changed:**
- R12-2: the inbox is checked again every time the app is opened (at most every 15 minutes) and every hour (was 6 hours),
  looking back at least 3 days. Anything new found gets its notification. A failure in the live reader is recorded and
  starts a check straight away.
- R12-3: Bank SMS (settings) now shows whether SMS access, banks, battery and notifications allow messages to be caught,
  with a button to Track-it's phone settings when something blocks it; the last bank messages with bank, time and what
  became of each (the words are never kept); and "Check recent messages now", which looks through the last 7 days.
- The database stays at version 6; two new settings keys (`sms_read_log`, `sms_last_scan`).

**Result:** 0.1.110, CI run 49818793696, 11 of 11 ids with 20 phone checks; two earlier runs failed only on the
battery row not refreshing in the test (fixed: it now also looks again when you come back to the app).

**Tests:** `docs/round12-ids.txt` (11 ids), `core/…/Round12SmsTest.kt`, `app/src/androidTest/…/layout/Round12Test.kt`
(sends his alert with its line breaks through the emulator's modem, and messages the app misses on purpose), and
`tools/r7_gate.py --round 12` in CI.

| id | checked |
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

## Round 11 (2026-12-15)

From the owner's 15 Dec asks after testing 0.1.94 with his wealth entered: 9 of his asks, 5 problems spotted in his
screens, and the day picker's special days moved to the top. He asked for proper testing of the ledger and transaction
maths, so every item and nested part was written into the test plan and the CI gate first (37 ids in
`docs/round11-ids.txt`), then built.

| Id | What changed |
|---|---|
| R11-1 | "Where your net worth comes from" removed from the wealth detail |
| R11-2a, 2b | A bank row in the wealth detail opens that account's edit sheet; Cash opens the cash sheet; holdings still open the holding |
| R11-3a to 3e | One balance everywhere: the edit sheet and the list read the same ledger figure; a typed balance is kept as typed with later money on top; money already inside a bank message's balance is not added again; re-sent and older-day messages never set a balance |
| R11-4a to 4d | Goal: Remind me checkbox with its day, and a separate "Alert me when I reach this goal" checkbox; both editable later |
| R11-5a, 5b | Every wealth type has a colour that looks clearly different from the others shown with it, not just a different code; types he adds included |
| R11-6a to 6c | One bank is the salary account; salary is amount, day and bank; the salary message on a last-working-day salary links to it |
| R11-7a, 7b | Spends with no account come out of the salary account; an overspend month lowers it and net worth by exactly the spend |
| R11-8a to 8d | Ledger at the bottom of the Wealth tab: each plus and minus with reason and account, adding up exactly to the change in net worth; a randomised check reconciles every account to the paisa; tapping a line opens what is behind it |
| R11-9a to 9d | Skip windows (start and end on a calendar) for every repeating item and goal; skipped instalments post nothing and resume after |
| R11-10 | Entering holdings today no longer makes the chart jump, also after restoring a 0.1.94 backup |
| R11-11a to 11c | Put in = money actually paid in; Market = value updates; Grew = change in net worth = ledger total; a holding's entered value counts as neither |
| R11-12a, 12b | Unpaid card spends count as owed; paying the bill from a bank leaves net worth the same |
| R11-13 | Liquid and ultra short funds: next working day |
| R11-14 | Bank accounts have a bank icon |
| R11-15 | First day, last day, first working day and last working day at the top of every day picker |
| R11-16 | A 0.1.94 (and 0.1.93) backup restores with everything kept |

**Cause of the bank balance gap (R11-3):** the list took the last balance from a bank message and added every
transaction dated after it. Money already inside that balance was counted again when the other side of a move came
later, when a salary was posted after it, or when an older or re-sent alert replaced the balance. The edit sheet showed
only the stored balance, so the two disagreed. Each side now counts from its own message's time, re-sent and
older-day alerts never set a balance, and the sheet and the list read the same ledger figure.

**Card dues (R11-12):** with no due typed by hand, card spends from before the start of last month are taken as already
paid, so an old card history does not show as a large debt.

**Phone runs:** the first run found 12 failing checks (holdings with values typed for older days, colours for 22+
types, an older-day bank message, test timing); the second found the bank sheet opened half way, leaving Save off
screen once the salary fields showed. The sheet now opens fully and scrolls. Looking at the screens from the fourth
run, savings and fixed deposit were still two oranges, and recurring deposit and mutual funds two greens: distinct
codes, but not distinct to the eye. The palette and the assignment were redone on how colours look, with a core test
that measures it.

- Phone checks: the amount search check now searches the vet visit's current amount. It was edited from ₹1,250 to ₹1,300 earlier in the same run, so searching 1250 correctly finds nothing; the old check only passed while the payee results were still on screen. The app's search was right.

- Net worth chart: the scale always covers at least a quarter of the largest value, so a small dip (such as a 4% fall after an overspent month) no longer looks like a drop to the bottom. Seen on the phone screenshots, not in the numbers.

## Round 10 (2026-12-15)

From the owner's 15 Dec asks after entering his wealth in 0.1.93. He approved 18 items and asked for every item and
nested part to be written into the test plan and the CI gate first (37 ids in `docs/round10-ids.txt`), then built.

| Id | What changed | Phone checks |
|---|---|---|
| R10-1 | Emergency shows need vs have, the surplus or shortfall in rupees, and a target marker | 3 |
| R10-2 | Ready now / In 1 to 3 days / Locked, adding up to the total | 3 |
| R10-3 | Target split by purpose (months or rupees); an old target becomes one purpose | 2 |
| R10-4 | Purposes added, renamed, re-amounted, deleted on screen | 3 |
| R10-5 | Month bars count a holding only from when it existed | 2 |
| R10-6 | Goals set aside money already held; net worth unchanged; never more than the place holds | 3 |
| R10-7 | Name, target, date, place, repeating amount (monthly, weekly), set aside once per due date | 2 |
| R10-8 | Saved vs target, %, what is left, progress chart, when it will be reached | 2 |
| R10-9 | Reached notification once; reminder day changed and turned off | 2 |
| R10-10 | Goals section on Wealth and a Goals screen with shares | 2 |
| R10-11 | Goals fully editable, deleted with the money in place, kept in backups; a 0.1.93 backup restores | 5 |
| R10-12 | Arrow above the net worth chart opens the detail | 1 |
| R10-13 | Pie pick clears on a second tap, the middle, or off the ring | 2 |
| R10-14 | One % base (all wealth) on the list and the detail, labelled | 1 |
| R10-15 | A holding entered today changes neither Grew nor Put in; no jump at the end of the chart | 2 |
| R10-16 | Day picker 29th to 31st, first/last day, first/last working day; salary on the 30th links | 5 |
| R10-17 | HDFC to SBI transfer (sample messages) counted once, both balances move; late and missing second message | 5 |
| R10-18 | Full original message with sender and time; older entries say the text was not saved | 3 |

- Grew equal to Put in with Market at ₹0 is right when every holding still has the value it was entered with: Market
  only moves once a holding's value is updated above or below what was put in.
- Results (run 49581789462, 0.1.94): round 10 gate 37/37 ids, 48 checks; every earlier round, the round 7 to 9 gates,
  the fresh-install restore, the layout check and the Android 16 installs pass, on the first run.

## Round 9 (2026-12-15)

From the owner's test of 0.1.92: his HDFC alert "Txn Rs.45.00 On HDFC Bank Card xxxx At ...@ybl by UPI ..." (UPI paid
from a RuPay credit card) was dropped with no transaction and no notification. Cause: the reader decides debit or
credit from words like "debited" or "spent", and this message has none, so it was stored only as seen.

| Id | What changed | Phone checks |
|---|---|---|
| R9-1 | "Txn Rs", "Txn of Rs" and "Txn Amt" are spends; UPI from "Bank Card nnnn" lands on that credit card; payee is the UPI handle; "On 15-12" gets its year | 4 (+3 core) |
| R9-2 | A known bank's new wording with an amount and an account or card ending goes to Review with a notification, never posted by itself, even with auto-confirm on | 3 (+2 core) |
| R9-3 | OTP, balance, statement, decline, upcoming debit, promo, rewards and payee-added messages still add nothing | 1 (8 messages, +1 core with 10) |
| R9-4 | Sibling formats (samples): "Sent Rs From A/C", "Spent Rs On Card", "Txn of Rs", "INR spent" | 1 (5 formats, +1 core) |
| R9-5 | A re-sent copy adds nothing; the round 8 AutoPay alert reads the same | 2 (+1 core) |
| R9-6 | After the update, the app looks once at the last 7 days and reads again messages an older version skipped; they wait in Review; confirmed, dismissed and deleted ones are untouched | 6 |

- Before this round there was no way to re-read a message once it had been skipped: it was kept only as "seen"
  (no text), and the catch-up worker passes over anything already seen. R9-6 adds the one-time look on the first
  start after updating and on the next catch-up run.
- Bank sites don't publish their alert texts, so apart from his message (word for word, with sample card digits) the
  test formats are the usual shapes, written as samples.
- Results (run 49550276236, 0.1.93): round 9 gate 6/6 ids, 17 checks; every earlier round, the round 7 and 8 gates,
  the fresh-install restore, the layout check and the Android 16 installs pass.

## Round 8 (2026-12-14)

From the owner's test of 0.1.91: his HDFC credit card AutoPay alert for Netflix (₹649) was dropped with no
transaction and no notification. The reader only took a message as a payment when it had a word like "debited";
this one said "Success!" and "Txn Amt", and "CC" with the card ending wasn't read as a card.

| Id | What changed | Phone checks |
|---|---|---|
| R8-1 | AutoPay, e-mandate and standing instruction "Success / executed / processed" alerts are spends; failed, upcoming and set-up ones are skipped | 2 (+3 core) |
| R8-2 | "CC 4417", "CC XX4417", "Bank CC" read as a credit card ending; a bank payment towards a CC stays a card bill | 2 (+2 core) |
| R8-3 | The alert arriving through the real SMS receiver, in two parts, shows a notification | 2 |
| R8-4 | Re-sent old alerts add nothing (same words 6 h+ later, or a stated date matching one already read); real same-amount payments minutes apart stay | 3 (+1 core) |
| R8-5 | AutoPay links to its subscription whether the subscription or the alert comes first; a re-sent alert adds nothing | 3 |

- Bank sites don't publish their alert texts, so apart from his message (word for word, with sample card digits) the
  test formats are the usual shapes, written as samples.
- Results (run 49369251411, 0.1.92): round 8 gate 5/5 ids, 12 checks; every earlier round, the round 7 gate, the
  fresh-install restore, the layout check and the Android 16 installs pass.

## Round 7 (2026-12-14)

The owner entered his wealth in 0.1.84, backed up, and asked for round 7: repeating money and
maturity for every wealth type, investments taken out of income, restores of older backups that never
fail, a fuller Wealth screen, emergency money detail, export of spends and wealth, and fixes from his
screenshots. He approved the 23-item list and asked that every item, nested parts included, have its
own test enforced in CI, without breaking anything. He said not to send screens for approval; the
screens in `design/v7/` and canvas page "J · Round 7 · as built" are the record.

**Requirements:** R7-1 … R7-23 (REQUIREMENTS §19). **Build notes:** DESIGN §17. **Tests:** TESTING §12.

**How "nothing missed" is enforced:** `docs/round7-ids.txt` lists 34 ids (23 items, nested parts split,
e.g. R7-4a/b/c, R7-6a/b, R7-9a…i). `Round7Test` writes a PASS or FAIL line per check, and
`tools/r7_gate.py` fails the CI run when any id has no passing check or any failing one. The first
phone run passed 48 of 57 checks; the gate failed it, and the 9 were real problems (below), fixed
before the build was published.

| Items | Ids | State | Checked by (phone checks) |
|-------|-----|-------|------------|
| Repeating amount for every type, custom ones included | R7-1 | pass | Round7Test (4) |
| No end or a tenure | R7-2 | pass | Round7Test (2) |
| The other date worked out | R7-3 | pass | Round7Test (1) |
| At maturity: reinvest same tenure, a set tenure, or pay into a bank | R7-4a, 4b, 4c | pass | Round7Test (2, 1, 1) |
| Maturity by itself, once; a renewed FD keeps its rate | R7-5 | pass | Round7Test (2) |
| Paid from a bank / cut from salary | R7-6a, 6b | pass | Round7Test (3, 3): Spends and Insights |
| Per item and switchable; EPF, VPF and NPS start cut from salary | R7-7 | pass | Round7Test (4) |
| A SIP or RD SMS matched to its instalment | R7-8 | pass | Round7Test (2) |
| An older backup restores every kind of data | R7-9a … 9h | pass | Round7Test (1 or 2 each) |
| A 0.1.84 backup restores and lists what needs details; only a damaged file or wrong PIN stops it | R7-9i | pass | Round7Test (5) |
| Add to wealth labels centred under icons | R7-10 | pass | Round7Test (all 22 labels measured); layout check |
| Refresh balance removed | R7-11 | pass | Round7Test (1) |
| + only on Home and Spends | R7-12 | pass | Round7Test (1); Round3Test #16 updated |
| Emergency money: what counts, switch or amount everywhere, month by month | R7-13, 14, 15 | pass | Round7Test (1, 3, 1) |
| Wealth detail; how quickly it can be taken out | R7-16, 17 | pass | Round7Test (2, 3) |
| Export spends, wealth or both; PDF; CSV zip with README | R7-18, 19, 20 | pass | Round7Test (2, 1, 2); BackupRestoreTest |
| Holdings entered today count as the start, not growth | R7-21 | pass | Round7Test (1) |
| Emergency target in rupees | R7-22 | pass | Round7Test (1) |
| Income goes into a bank by default | R7-23 | pass | Round7Test (1) |

**Found by the gate and fixed:**
- Add to wealth: one-line labels were drawn at the left of their cell, not under the icon.
- A start date and a tenure showed "Matures No end"; the maturity date is now worked out and saved.
- Restoring a backup kept links to a category that was not in it; such links are now cleared and listed.
- Restoring a current backup rebuilt old history and doubled the month-end net worth points; history is
  now rebuilt only for backups made before this version.
- Test fixes: typing into fields inside dialogs, Insights read for this month, and older checks updated
  for the + button and the emergency card's wording.

**Also from looking at the screens:** the emergency chart said "the line is your target" but drew
none (now a dashed line), and the wealth detail rows repeated the type and cut off ("Fixed deposit ·
Same day, with a pe…"); they now show only what the group doesn't already say.

**Results (run 49340709833, before the last two screen fixes; the final run 49348407913 gave the same counts):** round 7 gate passed, 34 of 34 ids,
60 phone checks, 0 failing. End-to-end 139 of 139, Round 3 59, Round 4 19, Round 5 37, Round 6 10 (its
balance checks went with R7-11), the fresh-install restore, and the layout check of every screen,
the 5 new ones included, at 411 and 360 dp with font 1.0 and 1.3. Final numbers for the published
build are under "Current state".

## Round 6 (2026-12-13)

The owner tested 0.1.82 and sent three screenshots: tapping a month bar in Travel or Shopping showed
₹0 and "0 spends", Insights said rent was "up 138%" on its usual amount, and the last Insights line
sat behind the + button. He also asked for a button that asks the bank for a balance, as in an app he
used before. He approved the list ("Go ahead"). Screens: `design/v6/` and canvas page "I · Round 6".

**Requirements:** R6-1 … R6-5 (REQUIREMENTS §18). **Build notes:** DESIGN §16. **Tests:** TESTING §11.

**Causes found:**
- Empty month bar: a category view always shows at least six months of bars, but a tapped bar still
  kept the period's start date, so any bar before the period (his path: Month by month → November →
  Travel → January) listed nothing. Round 5's test tapped a bar inside the period and only checked
  that the total changed, so it missed this.
- Rent "up 138%": on the 13th, Insights stretched every category's spend to a full month, so rent paid
  once became 2.4 times rent. The month-end estimate had the same mistake.

| # | Item | R6 ids | State | Checked by |
|---|------|--------|-------|------------|
| 1 | A tapped month bar lists that month, also before the period; total equals the bar | R6-1 | pass | Round6Test: his path through Month by month, then all 6 bars of Food, Shopping and Travel against the database |
| 2 | Insights: rent, bills, subscriptions count once; day-to-day spends against the usual by the same day; month end not stretched | R6-2 | pass | Round6Test; AnalysisTest |
| 3 | Nothing hidden behind the + button | R6-3 | pass | Round6Test (Insights: + hides while scrolling, at the end covers no text); layout check |
| 4 | Ask the bank for the balance from Wealth; the reply updates the right account | R6-4 | pass | Round6Test; BalanceCheckTest |

**Bank numbers:** taken only from each bank's own site on 13 Dec 2026 (DESIGN §16): HDFC, SBI and
ICICI by SMS; Kotak, PNB, Bank of Baroda and Canara by missed call. Union Bank of India's and Axis
Bank's own pages gave no number that could be confirmed, so the owner types it once. HDFC and SBI ask
for a one-time SMS registration first, and the message has to go from the SIM registered with the bank.

**Also fixed in testing:** a balance reply that came in a few seconds before the phone's own clock
said it was asked for was not matched to the account asked about; up to 2 minutes either way is now
allowed.

**Results:** Round6Test 18 of 18, Round5Test 37 of 37, end-to-end 139 of 139, Round 3 and Round 4
items, device security, the fresh-install restore (2,491 transactions), and the layout check on every
screen at 411 and 360 dp with font 1.0 and 1.3 all pass.

**CI:** run 49127056298 (build 0.1.84): build, Android 14 device run, Android 16 install on normal and
16 KB page images, and install over the previous build. Core tests: 161 pass.

## Round 5 (2026-12-13)

The owner tested 0.1.75 and asked for tappable charts with amounts, a month-by-month view from the
Spends ring, a Spends header that makes sense early in a month, payee suggestions, a much deeper
Insights, and a working backup. He then settled the backup himself: no passphrase, recovery key or
emailed code; a daily zip in a folder he picks, locked with a 4-digit PIN; Google Drive with no PIN
once its one-time Google setup is done; either or both. He was told a 4-digit PIN on a copied zip can
be guessed quickly and chose it anyway. He asked for the build straight away, so the screens in
`design/v5/` were drawn as a record and not sent for approval. An emailed restore code is held until
he asks for it again.

**Requirements:** R5-1 … R5-11 (REQUIREMENTS §17). **Build notes:** DESIGN §15. **Tests:** TESTING §10.

**Cause found (December header):** a move between two of his accounts arrives as two entries, one
leaving and one arriving, and both were added to "moved". Counted once, his December moves were about
half the figure shown. "Came in" was small because salary had not arrived yet; the header now says so.

| # | Item | R5 ids | State | Checked by |
|---|------|--------|-------|------------|
| 1 | Category bars show amounts and can be tapped for one month | R5-1 | pass | Round5Test: drill bars, tap a month, Clear |
| 2 | Spends ring opens month by month; a month shows its categories, tags and transactions | R5-2 | pass | Round5Test: ring opens the view, last month's bar, its transactions |
| 3 | December header: moves counted once, Left against the budget, salary not in yet | R5-3 | pass | Round5Test; MovesTest |
| 4 | Backup to a picked folder, daily zip in Track-it/backups/YYYY/MM, kept 30 days then monthly | R5-4 | pass | Round5Test (exact path, README, locked file, keep rule); DailyBackupsTest |
| 5 | Drive shows that it needs the one-time Google setup, no PIN | R5-5 | pass | Round5Test |
| 6 | 4-digit PIN with an eye, typed twice, mismatch said in words, no recovery | R5-6 | pass | Round5Test |
| 7 | Backup at a chosen time; a missed or offline day caught up | R5-7 | pass | Round5Test (planned time, catch-up work) |
| 8 | Restore everything on a new phone from a daily zip or a zip of the whole folder | R5-8 | pass | Round5Test: 2,491 transactions backed up, folder zipped, phone wiped, restored; every table, total and setting the same, Spends and Wealth the same; then the same after uninstalling and installing the app again (freshInstallRestore). Wrong or missing PIN changes nothing. BackupRestoreTest; BackupZipTest |
| 9 | Payee suggestions while typing | R5-9 | pass | Round5Test |
| 10 | Insights: every chart tappable with numbers; weekdays and weekends, time of day, trends, together, pace, payees | R5-10 | pass | Round5Test; AnalysisTest |
| 11 | Money to a trading account offered as a transfer (his data not changed) | R5-11 | pass | Round5Test |

**Also fixed in testing:** new backup files kept an added ".bin" in some folders, so the app now sets
the exact name back; a long line under an Insights bar squeezed the amount at 360 dp and font 1.3, so
that line now sits under the label. A restore keeps the new phone's own backup settings (folder,
time, status), since a folder picked on the old phone cannot be opened on the new one; the PIN comes
with the backup.

**Results:** Round5Test 37 of 37, end-to-end 139 of 139, Round 3 and Round 4 items, device security,
and the layout check on every screen at 411 and 360 dp with font 1.0 and 1.3 all pass.

**CI:** run 49114337782: build, Android 14 device run (Round 3, 4 and 5 tests, end-to-end, device security,
layout check at 411 and 360 dp with font 1.0 and 1.3, fresh-install restore), Android 16 install on
normal and 16 KB page images, and install over the previous build. Core tests: 153 pass.

## Round 4 (2026-12-13)

The owner tested 0.1.69 on his phone and sent eight bugs with four screenshots, then asked for Home
to show spending and wealth together (item 9). He approved the three round 4 screens the same day,
asking for a less cluttered Spends card on Home; the card now shows only spent of the budget, what
is left, the % ring and the top categories by name (`design/v4/`).

**Requirements:** R4-1 … R4-9 (REQUIREMENTS §16). **Build notes:** DESIGN §14. **Tests:** TESTING §9.

**Causes found:**
- Came in too high: deposit payouts (FD auto-redeem, "principal and interest") and money from the
  owner's own UPI ID or other own accounts were imported as income, and an SMS-made entry for a
  payment already in the Axio import was counted again. Both are fixed for new data and, once, for
  saved entries that were never edited. In the sample, a ₹1,50,000 deposit payout and ₹70,000 from
  the owner's own UPI ID no longer count; a ₹12,000 payment from a friend still does.
- Wealth Grew equal to Put in: past points were rebuilt from today's balance minus every credit
  since, so imported income on accounts with no balance reading became "put in". Past points now
  come only from each bank's own balance readings and its own moves.
- Home stuck after Spends and the chart: the bottom bar saved and restored each tab's back stack,
  and a link from Home's card into Spends left Home's entry unreachable. Tabs and links to tabs now
  use one plain navigation.

| # | Item | R4 ids | State | Checked by |
|---|------|--------|-------|------------|
| 1 | Wealth Grew and Put in wrong (₹15L from nowhere) | R4-3 | pass | Round4Test: a big income on an account with no balance leaves past points unchanged; Grew, Put in and Market shown only with investments; WorthHistoryTest |
| 2 | Came in far too high for This year and All time | R4-1, R4-2 | pass | Round4Test: payout and own UPI are transfers in, friend's money stays income, SMS copy joined, Spends Came in equals real income; OwnMoneyTest |
| 3 | Home stuck after Spends several times and the chart | R4-4 | pass | Round4Test: Spends ×5, the card, Spends ×3, Wealth, Home opens each time |
| 4 | Ring figure spills over the ring | R4-5 | pass | Round4Test (no paise), layout check at 411/360 dp, font 1.0/1.3 |
| 5 | Plan can't be edited after setup | R4-7 | pass | Round4Test: Settings → Monthly plan opens the plan to edit |
| 6 | Settings icon looks like a sun | R4-6 | pass | gear drawn; Round4Test screenshot |
| 7 | All time date line cut off | R4-8 | pass | Round4Test: "Since d MMM yyyy" in full |
| 8 | Date filter lost when switching tabs | R4-8 | pass | Round4Test: Spends keeps All time, Wealth keeps This year across tabs |
| 9 | Home shows spending and wealth | R4-9 | pass | Round4Test: two cards, Net worth opens Wealth, banks-only "not complete", Rent "Set date" |

**Status (13 Dec):** built and tested; published as **0.1.75** (CI run 49087394737, all jobs
green). On the API 34 virtual phone: Round4Test 19 of 19, Round3Test 59 of 59, EndToEndTest 140 of
140, and the layout check at 411 and 360 dp, font 1.0 and 1.3. The file installs on Android 16
(normal and 16 KB pages) and over 0.1.69.

**Owner's step for old data:** money from his own accounts that the bank SMS or the import shows
only by name is recognised once his name is saved in Settings → Income and transfers, or when the
Axio file is imported again (its Name row fills it in).

## Round 3 (started 2026-12-12)

Feedback on 0.1.51: the app still looks cluttered and too large, plus bugs and missing features.
The owner shared 15 screenshots of 0.1.51 and 4 of Axio as a reference for a clean feel.

**Requirements:** R3-1 … R3-44 (REQUIREMENTS §15). **Research:** DESIGN §12.
**Screens:** `design/v3/` (26 screens, 411 dp), on the design canvas page "F · Round 3".
Owner's note on the screens (12 Dec): Income showed "Count in my budget"; removed from Income
and Transfer, since the budget counts spending only (R3-40). The menu after + was dropped: + opens
Add directly and its tabs switch type (R3-9).
Owner's second note (12 Dec, 20:03): settings icon, deleting and merging accounts, and a full
recheck of his list. Added a gear on Home, Spends, Wealth and Insights, a Settings screen, "Merge
into another account" on any account, balance history moving on delete and merge, and the screens
the recheck found missing: Add a transfer, Search, the Hide amounts sheet and Net worth sources.
Requirements R3-45 to R3-50.

**Status (13 Dec):** built and tested; published as **0.1.69** (CI run 49048623952, all jobs green). The owner approved the 26 screens on 12 Dec at 20:14 and
asked for one final file after everything was tested. Each item below was checked on the API 34
virtual phone with sample data, by `Round3Test` (one pass or fail line and one screenshot per item,
`r3-report.txt`) and by the layout check at 411 dp and 360 dp, font 1.0 and 1.3 (`layout-report.txt`).
The file installs on Android 16 (normal and 16 KB pages) and over 0.1.51.

| # | Item | R3 ids | State | Checked by |
|---|------|--------|-------|------------|
| 1 | Button text spills out ("Yes, it's a transfer" / "No, keep separate") | R3-33 | pass | layout check: no button label wraps or spills, 4 sizes |
| 2 | Date range picker header text broken | R3-15 | pass | Round3Test #02 (header whole, start and end dates) |
| 3 | Colour swatches are stretched ovals, should be circles | R3-16 | pass | layout check: swatches as wide as tall |
| 4 | Category tiles on Add are tall ovals, should be small squares | R3-10 | pass | layout check: tiles square; Round3Test #04 |
| 5 | Money received and refunds ask for a spending category | R3-2, R3-3, R3-4 | pass | Round3Test #05 (Review and Add) |
| 6 | Emergency target uses computed spending, should use the set budget | R3-21 | pass | Round3Test #06 ("6 × your ₹35,000 monthly budget") |
| 7 | "N new from SMS" counts SMS already in the Axio import | R3-14 | pass | Round3Test #07 (matched SMS linked, not pending) |
| 8 | Duplicate or wrong banks and cards still appear | R3-8 | pass | Round3Test #08 (likely duplicate card flagged), R3-45 merge |
| 9 | Home "20 new" vs review "19 new" | R3-14a | pass | Round3Test #09 (Home and Review show the same number) |
| 10 | Net worth breaks onto two lines; growth text squeezed on Home | R3-30 | pass | layout check: big numbers on one line, 4 sizes |
| 11 | Income has its own categories | R3-4 | pass | Round3Test #11 |
| 12 | Card credit is a bill payment or refund, never income; bank vs card type | R3-1, R3-2 | pass | Round3Test #12 (refund badge, bill posted as card payment, no income on a card; accounts grouped bank or card) |
| 13 | SMS review picker uses the icon grid, plus tags | R3-11 | pass | Round3Test #13 |
| 14 | Add to wealth types get icons | R3-22 | pass | Round3Test #14 |
| 15 | Tap anywhere on the Home budget card opens Spends | R3-18 | pass | Round3Test #15 (a real touch on the card) |
| 16 | Floating + on every main screen, opening Add (tabs switch Expense, Income, Transfer) | R3-9 | pass | Round3Test #16 on Home, Spends, Wealth, Insights |
| 17 | "All time" in the date filter | R3-15 | pass | Round3Test #17; end-to-end period checks |
| 18 | Custom colour picker | R3-16 | pass | Round3Test #18 |
| 19 | Remove "Pick any number" from tags | R3-12 | pass | Round3Test #19 (Add, Repeat, everywhere checked) |
| 20 | Repeat daily, weekly, monthly, yearly or custom, with date and time, for all types | R3-13 | pass | Round3Test #20 (expense, income, transfer) |
| 21 | Accounts in Settings: edit, delete, bank or card | R3-5, R3-6 | pass | Round3Test #21 (edit, rename saves, reached from Settings) |
| 22 | Deleting an account shows its count and asks where to move them | R3-7 | pass | Round3Test #22 (count shown, transactions moved) |
| 23 | Aliases everywhere; original name only in Settings | R3-6 | pass | Round3Test #23 (list and Home rows) |
| 24 | Wealth balances can be edited, deleted, marked emergency | R3-20 | pass | Round3Test #24 (sheet, emergency saves) |
| 25 | Wealth: arrow instead of "Where from"; small add icon at the top | R3-19 | pass | Round3Test #25 |
| 26 | Fixed budget kept, with a one-line explanation | R3-17 | pass | Round3Test #26 |
| 27 | Full clean, compact redesign (Axio as feel reference) | R3-30 … R3-36 | pass | all 26 screens built; layout check at 4 sizes; Round3Test design steps |
| 28 | Research money, wealth and product apps; patterns with sources | DESIGN §12 | done | DESIGN §12 |
| 29 | Add: amount, account and date at the top | R3-40 | pass | Round3Test #29 |
| 30 | Recheck every round 2 item on real-sized data, pass or fail | R3-41 | pass | EndToEndTest (every round 2 check) |
| 31 | Wealth chart flat and starting Nov 2026; build history from the import | R3-42 | pass | Round3Test #31 (history points from the import) |
| 32 | Spends tabs cut off at the edge | R3-34, R3-36 | pass | layout check: tabs whole at 4 sizes; Round3Test #32 |
| R3-45 | Merge an account into another | R3-45 | pass | Round3Test R3-45 (sheet says what moves; transactions moved) |
| R3-46 | Add a transfer | R3-46 | pass | Round3Test R3-46 (from and to, no category, no budget switch) |
| R3-47 | Settings gear on the main screens | R3-47 | pass | Round3Test R3-47 on Home, Spends, Wealth, Insights |
| R3-48 | Hide amounts sheet with three choices | R3-48 | pass | Round3Test R3-48 |
| R3-49 | Search every transaction in all time | R3-49 | pass | Round3Test R3-49 |
| R3-50 | Net worth sources add up | R3-50 | pass | Round3Test R3-50 |
| R3-40 | No "Count in my budget" on Income or Transfer | R3-40 | pass | Round3Test "No budget switch", R3-46 |

**Found and fixed while testing (13 Dec):** text that shrinks to fit had frozen the test phone (a
resize loop) and crashed inside rows that ask for heights; it is now measured once per layout. Long
figures fall back to the amount without paise, then the short form (₹2.1L). The Spends tab
"Categories" was cut to "Categorie"; tabs now share the width by label length. Grid labels split
"Subscriptions" mid-word; they now wrap only between words and shrink a little before a long name is cut. Market on Wealth went negative when
older values were added to a holding saved today. Going back after saving an account could run off
the main thread. Home's strip now reads "6 to check", the same as Review's title.

**Still open, needs the owner:** Google Drive backup needs his own sign-in setup
(`docs/DRIVE_SETUP.md`), and a private release key needs his approval; the file is signed with the
shared debug key, so it installs over 0.1.51.

## Round 2 (started 2026-12-12)

Feedback on 0.1.39 from using it with real bank messages and an Axio import.

**Requirements:** R2-1 … R2-30 (REQUIREMENTS §14).

- Data: only real banks are shown as banks; accounts keyed by bank + kind + last 4 and can be
  merged; no made-up accounts; a Cash wallet; net worth split into parts with where each number
  comes from; daily net-worth history; "Paid from" required; Axio credits classified by
  category; category mapping at import; Miscellaneous instead of "No category"; placeholder
  places (CASH SPENT, UPI, NEFT) ignored as payees; duplicate guard; fixed costs and repeating
  spends found; fast search.
- Screens: icons and colours for every category, reordered Add screen, full SMS text in review,
  clearer transfer question, Moves renamed Transfers, hide-amounts menu with three independent
  checkboxes (wealth, spends, transactions), Spends budget ring and drill-down, Wealth all-time
  with by-bank and by-type, fuller Home, Plan renamed Insights.

**Design:** 16 screens on the canvas page "E · Round 2", exported to `design/v2/screens` and
`design/v2/png`. Approved 2026-12-12 with one change (eye menu as three checkboxes), now in the
screens and docs.

**Built (code, 2026-12-12):**

- Data layer: bank directory with no guessing, account keys and matcher shared by SMS and import,
  account merge, Cash wallet worked out from the balance set by hand, net worth parts with
  sources, daily net-worth snapshots, emergency money from marked accounts and holdings,
  duplicate guard, Miscellaneous, refunds as their own type, Axio mapping with a review step,
  fixed costs and repeat finder, `LIKE` search. Database version 3 with a migration from 2.
- Screens: Home, Add, Spends (ring, chips, drill-down, search), Wealth (all time, by bank, by
  type), Net worth sources, Insights, SMS review with the full message and the transfer question,
  "Other senders" list, accounts merge and emergency toggle, category icon picker, hide choices
  in Settings and on a long press of the eye.
- Fixes found by the round 2 phone test: the import and search read the database on the main
  thread (the import failed with an error, search would have crashed); Wealth "all time" counted
  the first value as a starting balance, which put the "Put in" line above "Worth"; "Paid from"
  was empty until something had been added by hand, which kept Save disabled (now it falls back
  to the account of the latest spend, or the only account).

**Passed (CI run 48961614289, 0.1.51):**

- Core unit tests, and app JVM tests (Robolectric) including `Round2RepoTest` and `MigrationTest`.
- End-to-end device test on the API 34 emulator: 140 checks, 0 failures. New in round 2: Add with
  Paid from and the category picker, Spends ring for each period, search by payee and amount,
  drill-down, Wealth all time and per period, net worth equal to its parts on Home and Wealth,
  emergency money, the import review, and the eye with its three checkboxes (any mix hides the
  right amounts; nothing ticked hides nothing). Every round 2 screen captured and looked at.
- Android 16 (API 36), 4 KB and 16 KB pages: the exact file that was published installs, opens,
  and also installs over the previously published file (0.1.40) keeping its data, then opens with
  no crash. Signed v2 + v3, zip-aligned for 16 KB pages.

**Still open:**

- On-device language model for Insights (later round).
- Google Drive sign-in needs the one-time setup in `DRIVE_SETUP.md`; until then backups go to a
  picked folder.
- The release file is signed with the shared debug key in the repo. A private release key needs
  the owner's own setup step.
- Search uses a plain `LIKE` query; full-text search was not needed at 5,000 rows.

## Round 1 (2026-12-11 → 2026-12-12)

**Built:** manual add with notes and coloured tags, own categories, everything editable,
repeating items auto-posted, any asset type, SMS reading for banks, cards and wallets with a
review list and notifications, salary and own-transfer detection, card bills not counted twice,
Axio import, filters, PDF and CSV export, monthly plan, encrypted database (SQLCipher), app lock,
nightly encrypted backup (Drive or a picked folder) and restore.

**Design:** 21 screens in the "Warm ink" look (`design/screens`, `design/png`).

**Passed:**

- Core unit tests and app JVM tests (Robolectric).
- End-to-end device test on the API 34 emulator: 121 checks, 0 failures, with real SMS sent
  through the emulator console and every screen captured and looked at.
- Install and open on stock Android 16, 4 KB and 16 KB page sizes.
- 0.1.39: release build signed v1 + v2 + v3, after an OxygenOS 16 phone refused the earlier
  debug build. It installed on that phone.

**Found in use (fed into round 2):** non-bank senders shown as banks, made-up accounts from
shop senders, duplicate rows, imported credits all counted as transfers, net worth with no
sources, "No category" everywhere, and the screens needing icons and a clearer layout.
