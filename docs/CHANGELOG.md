# Track-it: changelog and current state

This file is updated at the end of every round, together with `REQUIREMENTS.md`, `DESIGN.md`,
`TESTING.md` and the screens in `design/`. Anyone (person or agent) picking the work up should
start here, then read the round's section in each doc.

## Current state (updated 2026-12-12)

- **Round:** 2, built and tested on 2026-12-12.
- **Last published build:** 0.1.51 (CI run 48961614289, commit 9c3ee42), the round 2 app, at the
  stable link `https://github.com/ashutosh-here/Track-it/releases/download/latest-build/track-it.apk`.
- **Branch:** `main` only. No other branches or pull requests.
- **What to read for round 2:** REQUIREMENTS §14 (R2-1 … R2-30), DESIGN §11, TESTING §7,
  screens in `design/v2/` (`README.md` maps each screen to its R2 ids).
- **Open items:** see "Still open" under round 2 below.

## How the repo is kept in sync

Each round does all of these before it is called done:

1. Requirements for the round written as numbered items in `docs/REQUIREMENTS.md`.
2. Build approach in `docs/DESIGN.md`, matching what was actually built.
3. Tests listed in `docs/TESTING.md`, matching what CI actually runs.
4. Screens in `design/` (round 1 in `design/screens`, round 2 in `design/v2/screens`), with PNGs
   rendered by the `render-designs` workflow.
5. A dated entry below: what changed, what passed in CI and on the virtual phones, what is open.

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
