# Track-it: changelog and current state

This file is updated at the end of every round, together with `REQUIREMENTS.md`, `DESIGN.md`,
`TESTING.md` and the screens in `design/`. Anyone (person or agent) picking the work up should
start here, then read the round's section in each doc.

## Current state (updated 2026-12-12)

- **Round:** 3, screens redrawn on 2026-12-12 and waiting for the owner's OK; nothing rebuilt yet.
  Round 2 was built and tested on 2026-12-12.
- **Last published build:** 0.1.51 (CI run 48961614289, commit 9c3ee42), the round 2 app, at the
  stable link `https://github.com/ashutosh-here/Track-it/releases/download/latest-build/track-it.apk`.
- **Branch:** `main` only. No other branches or pull requests.
- **What to read for round 3:** REQUIREMENTS §15 (R3-*), DESIGN §12 (research), screens in
  `design/v3/` (411 dp wide; `README.md` maps screens to R3 ids and list items).
- **What to read for round 2:** REQUIREMENTS §14 (R2-1 … R2-30), DESIGN §11, TESTING §7,
  screens in `design/v2/` (`README.md` maps each screen to its R2 ids).
- **Open items:** see "Still open" under round 2 below.

## How the repo is kept in sync

Each round does all of these before it is called done:

1. Requirements for the round written as numbered items in `docs/REQUIREMENTS.md`.
2. Build approach in `docs/DESIGN.md`, matching what was actually built.
3. Tests listed in `docs/TESTING.md`, matching what CI actually runs.
4. Screens in `design/` (round 1 in `design/screens`, round 2 in `design/v2/screens`, round 3 in
   `design/v3/screens`), with PNGs
   rendered by the `render-designs` workflow.
5. A dated entry below: what changed, what passed in CI and on the virtual phones, what is open.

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

**Status:** screens drawn and sent for approval. The build starts after the owner's OK. Each item
below is marked pass or fail at the end of the round, with a screenshot from an Android 16
virtual phone at 411 dp (1170 x 2576 px class) and the R3 id it is checked against.

| # | Item | R3 ids | State |
|---|------|--------|-------|
| 1 | Button text spills out ("Yes, it's a transfer" / "No, keep separate") | R3-33 | to do |
| 2 | Date range picker header text broken | R3-15 | to do |
| 3 | Colour swatches are stretched ovals, should be circles | R3-16 | to do |
| 4 | Category tiles on Add are tall ovals, should be small squares | R3-10 | to do |
| 5 | Money received and refunds ask for a spending category | R3-2, R3-3, R3-4 | to do |
| 6 | Emergency target uses computed spending, should use the set budget | R3-21 | to do |
| 7 | "N new from SMS" counts SMS already in the Axio import | R3-14 | to do |
| 8 | Duplicate or wrong banks and cards still appear | R3-8 | to do |
| 9 | Home "20 new" vs review "19 new" | R3-14a | to do |
| 10 | Net worth breaks onto two lines; growth text squeezed on Home | R3-30 | to do |
| 11 | Income has its own categories | R3-4 | to do |
| 12 | Card credit is a bill payment or refund, never income; bank vs card type | R3-1, R3-2 | to do |
| 13 | SMS review picker uses the icon grid, plus tags | R3-11 | to do |
| 14 | Add to wealth types get icons | R3-22 | to do |
| 15 | Tap anywhere on the Home budget card opens Spends | R3-18 | to do |
| 16 | Floating + on every main screen, opening Add (tabs switch Expense, Income, Transfer) | R3-9 | to do |
| 17 | "All time" in the date filter | R3-15 | to do |
| 18 | Custom colour picker | R3-16 | to do |
| 19 | Remove "Pick any number" from tags | R3-12 | to do |
| 20 | Repeat daily, weekly, monthly, yearly or custom, with date and time, for all types | R3-13 | to do |
| 21 | Accounts in Settings: edit, delete, bank or card | R3-5, R3-6 | to do |
| 22 | Deleting an account shows its count and asks where to move them | R3-7 | to do |
| 23 | Aliases everywhere; original name only in Settings | R3-6 | to do |
| 24 | Wealth balances can be edited, deleted, marked emergency | R3-20 | to do |
| 25 | Wealth: arrow instead of "Where from"; small add icon at the top | R3-19 | to do |
| 26 | Fixed budget kept, with a one-line explanation | R3-17 | to do |
| 27 | Full clean, compact redesign (Axio as feel reference) | R3-30 … R3-36 | screens drawn |
| 28 | Research money, wealth and product apps; patterns with sources | DESIGN §12 | done |
| 29 | Add: amount, account and date at the top | R3-40 | to do |
| 30 | Recheck every round 2 item on real-sized data, pass or fail | R3-41 | to do |
| 31 | Wealth chart flat and starting Nov 2026; build history from the import | R3-42 | to do |
| 32 | Spends tabs cut off at the edge | R3-34, R3-36 | to do |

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
