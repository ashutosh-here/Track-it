# Track-it design, round 6 (13 Dec 2026)

The owner tested 0.1.82: a month bar listed nothing, Insights called rent "up 138%", the last
Insights line sat behind the + button, and he asked for a button that asks the bank for a balance
(round 6 in `docs/CHANGELOG.md`, R6-* in `docs/REQUIREMENTS.md` §18). He approved the list, so these
screens are the record of what was built. Same Warm ink look, **411 dp wide**, all amounts, names
and account numbers are **sample data**.

`screens/` holds plain HTML, `png/` comes from the `Render design screens` workflow.
`tools/gen_v6.py` makes the canvas screens (it reuses the round 3 to 5 helpers) and
`tools/export_plain.py` turns them into `screens/`.

| # | Screen | Items |
|---|--------|-------|
| 01 | A category from Month by month | R6-1: Travel opened from November; tapping July (before the period) lists July's 3 spends and the total equals the bar |
| 02 | Insights on the 13th | R6-2: rent "About the usual", food against the usual by the 13th, a subscription "Not paid yet"; the month end counts rent once. R6-3: the + steps aside so the last line shows |
| 03 | Wealth | R6-4: a round button on each savings account asks the bank for the balance; cards have none |
| 04 | Ask SBI | R6-4: Messages opens with BAL to SBI's number; use the SIM registered with SBI; the reply updates the balance |
| 05 | Ask Union Bank | R6-4: no number on Union's own site, so none is made up; type it once and it is kept |
