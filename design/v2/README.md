# Track-it design, round 2 (waiting for approval)

Corrected screens after the owner tested 0.1.39 on a real phone with real data. The fixes they
answer are `R2-*` in [`docs/REQUIREMENTS.md`](../../docs/REQUIREMENTS.md) §14. Same Warm ink look;
all amounts, names and account numbers are **sample data**.

`screens/` holds the plain HTML of each screen (open `04-Home.html` and follow the links);
`png/` is rendered by the `Render design screens` workflow. `tools/gen_v2.py` generates the
screens for the design canvas.

| # | Screen | Answers |
|---|--------|---------|
| 01 | Bank SMS: known banks only | R2-1 |
| 02 | Axio import: match categories and accounts | R2-2, R2-4, R2-10, R2-11 |
| 03 | Accounts: merged, no duplicates | R2-2, R2-3 |
| 04 | Home | R2-25, R2-28 |
| 05 | Home with amounts hidden | R2-25 |
| 06 | Hide amounts: what to hide | R2-25 |
| 07 | Add an expense | R2-9, R2-20, R2-21 |
| 08 | Pick a category | R2-20 |
| 09 | Check new SMS: full message | R2-22 |
| 10 | Is this a transfer? | R2-23, R2-24 |
| 11 | Spends | R2-24, R2-26 |
| 12 | Category drill-down, month by month | R2-26 |
| 13 | Search | R2-16 |
| 14 | Wealth: all time | R2-5, R2-27 |
| 15 | Net worth: where the number comes from | R2-6, R2-7 |
| 16 | Insights (was Plan) | R2-15, R2-29 |


Built in 0.1.51 (2026-12-12). The app matches these screens; the phone-test screenshots of each are in the CI run's `device-screenshots`.
