# Track-it design, round 11 (15 to 16 Dec 2026)

The owner approved 15 items (R11-* in `docs/REQUIREMENTS.md` §23, round 11 in `docs/CHANGELOG.md`) and asked for the
build without a screen review. These are the screens **as built**, taken on the Android 14 emulator by
`Round11Test` in CI run 49676516966 (0.1.106). Same Warm ink look; every name and amount is **sample data**.

| # | Screen | Items |
|---|--------|-------|
| 01 | Wealth | R11-11 Grew is the change in net worth, Put in is money paid in, Market is value changes; R11-10 no jump from holdings entered today; the chart scale covers at least a quarter of the top value, so a small dip no longer looks like a crash |
| 03 | A ledger line | R11-8 tapping a line of the ledger opens what is behind it |
| 04 | Wealth detail | R11-1 no "Where your net worth comes from"; R11-5 each type has a clearly different colour; R11-14 bank icon |
| 05 | Bank sheet | R11-2 the row arrow opens this sheet; R11-3 its balance is the figure the list shows |
| 06 | Salary account | R11-6 the salary account mark and the salary item (amount and day) |
| 07 | Day picker | R11-15 first day, last day, first working day and last working day at the top |
| 08 | Goal reminders | R11-4 Remind me with its day, and a separate alert when the goal is reached |
| 09 | Skip | R11-9 a skip window with start and end, shown on the item and removable |
| 10 | Overspend | R11-7 spending over the plan comes out of the salary account and lowers net worth |

The ledger itself sits at the bottom of the Wealth tab (R11-8a); its lines add up exactly to the change in net worth
(R11-8b, checked in CI by the reconciliation property test).
