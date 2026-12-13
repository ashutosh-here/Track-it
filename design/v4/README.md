# Track-it design, round 4 (approved 13 Dec 2026)

The owner tested 0.1.69 and asked for Home to be an overview of both spending and wealth, not a
second copy of the Spends ring (round 4, item 9). Same Warm ink look, drawn at **411 dp wide**. All
amounts, names and account numbers are **sample data**. Links to other screens open the round 3
pages in `../v3/screens`.

`screens/` holds plain HTML, `png/` and `png/layout-report.txt` come from the `Render design
screens` workflow. `tools/gen_v4.py` makes the canvas screens (it reuses the round 3 helpers) and
`tools/export_plain.py` turns them into `screens/`.

| # | Screen | What it answers |
|---|--------|-----------------|
| 01 | Home | Two tappable cards: **Spends** (spent of budget, what is left, a small ring with % used, and a bar of the top categories with names only; the owner asked on approval to keep this card uncluttered, so per-day pace, came in and per-category amounts stay on Spends) opens Spends; **Net worth** (amount, growth on its own line, 12-month sparkline, what it is made of) opens Wealth. Then SMS to check, Coming up, Recent. |
| 02 | Home before investments are added | The wealth card says "Bank accounts and cash only" and "Investments not added yet", so a bank-only number is never shown as the full net worth. With no repeating items, a Fixed category (Rent) offers "Set date" instead of a blank "Add rent, bills and SIPs". |
| 03 | Wealth before investments are added | "Not complete" on the net worth card, history from bank SMS balances only, no Put in or Market split (it needs investments), and one card that lists what to add. |
