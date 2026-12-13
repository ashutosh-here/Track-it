# Track-it design, round 5 (13 Dec 2026)

The owner tested 0.1.75 and asked for tappable charts, a month-by-month view, payee suggestions, a
deeper Insights and a simpler backup (round 5 in `docs/CHANGELOG.md`, R5-* in `docs/REQUIREMENTS.md`
§17). He asked for the build straight away, so these screens are the record of what was built and
were not sent for approval first. Same Warm ink look, **411 dp wide**, all amounts, names and
account numbers are **sample data**.

`screens/` holds plain HTML, `png/` comes from the `Render design screens` workflow.
`tools/gen_v5.py` makes the canvas screens (it reuses the round 3 and 4 helpers) and
`tools/export_plain.py` turns them into `screens/`.

| # | Screen | Items |
|---|--------|-------|
| 01 | Spends early in a month | R5-3: "Salary not in yet" under Came in, Left "of ₹35,000", the moved line counted once and what it is made of |
| 02 | Month by month | R5-2: opened by tapping the Spends ring; a bar per month with the budget line, the picked month's total, came in and how it did against the budget, its categories, tags and transactions |
| 03 | A category over time | R5-1: each bar shows its amount; tap one to see that month only, Clear to go back |
| 04 | Adding a spend | R5-9: payees used before, as you type; R5-11: money to trading offers "Make it a transfer" |
| 05 | Insights | R5-10: spent each month (tap a month), budget pace, compared with your usual, weekdays and weekends (tap a day), time of day (tap for top payees), often on the same day, top payees |
| 06 | Backup | R5-4 … R5-7: folder on this phone (zip locked with a 4-digit PIN), Google Drive (no PIN, needs the one-time Google setup), daily time, Wi-Fi and charging, the PIN, what is kept |
| 07 | Setting the PIN | R5-6: number keypad, eye, typed twice, says when the two differ, no recovery |
| 08 | Restore | R5-8: from a file or a zip of the whole Track-it folder, or Drive; the PIN; what restoring replaces |
