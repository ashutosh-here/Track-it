# Track-it design, round 3 (waiting for approval)

Redrawn after the owner tested 0.1.51 and found it cluttered and too large. Clean and compact,
same Warm ink colours, drawn at **411 dp wide** (the owner's phone, OnePlus Nord 5). The fixes are
`R3-*` in [`docs/REQUIREMENTS.md`](../../docs/REQUIREMENTS.md) §15; the research behind the look is
[`docs/DESIGN.md`](../../docs/DESIGN.md) §12. Numbers in the last column are the 32-point list in
[`docs/CHANGELOG.md`](../../docs/CHANGELOG.md) round 3. All amounts, names and account numbers are
**sample data**.

`screens/` holds plain HTML (open `01-Home.html` and follow the links). `png/` and
`png/layout-report.txt` come from the `Render design screens` workflow, which also lists any
text that is cut off or sticks out of the frame. `tools/gen_v3.py` makes the canvas screens and
`tools/export_plain.py` turns them into `screens/`.

| # | Screen | Answers | List items |
|---|--------|---------|-----------|
| 01 | Home: tap the budget card for Spends | R3-18, R3-30, R3-14a, R3-43 | 9, 10, 15, 16, 27 |
| 02 | Add an expense: date at the top, square icons | R3-9, R3-10, R3-40 | 4, 16, 29 |
| 03 | Add income: income categories | R3-4, R3-40 | 11, 29 |
| 04 | Repeat: daily to yearly or custom, with date and time | R3-13 | 20 |
| 05 | Check new SMS: icon grid and tags, card bill, refund | R3-2, R3-3, R3-11 | 5, 12, 13 |
| 06 | Money received: transfer question and income grid | R3-1, R3-33 | 1, 5, 11 |
| 07 | Pick a category (all) | R3-10 | 4 |
| 08 | Spends: underline tabs that fit | R3-34, R3-36 | 32 |
| 09 | Period: All time and a clean custom range | R3-15 | 2, 17 |
| 10 | Pick a date | R3-15 | 2 |
| 11 | New category: round swatches, Fixed explained | R3-16, R3-17 | 3, 26 |
| 12 | Custom colour picker | R3-16 | 18 |
| 13 | Category detail, month by month | R3-44, R3-41 | 30 |
| 14 | Insights: fixed costs match Spends | R3-41 | 30 |
| 15 | Wealth: arrow, small add icon, history from the import | R3-19, R3-21, R3-30, R3-42 | 6, 10, 25, 31 |
| 16 | A bank balance: edit, emergency, remove | R3-20 | 24 |
| 17 | Add to wealth: an icon for every type | R3-22 | 14 |
| 18 | Settings → Accounts: grouped, duplicates flagged | R3-5, R3-8 | 8, 21, 23 |
| 19 | Edit an account: alias, bank or card | R3-1, R3-6 | 12, 21, 23 |
| 20 | Merge into another account (any two you pick) | R3-45 | 22, 23 |
| 21 | Delete an account: move its transactions and balance history | R3-7 | 22 |
| 22 | Add a transfer: from, to, when; no category | R3-46, R3-9 | 12, 16, 20, 29 |
| 23 | Settings: gear on every main screen | R3-47 | 21 |
| 24 | Hide amounts: 3 checkboxes behind the eye | R3-48 | 30 |
| 25 | Search: payee, note, category, tag or amount | R3-49 | 30 |
| 26 | Net worth: where each number comes from | R3-50 | 25 |

Not drawn because they are behaviour, not layout: item 7 (SMS already in the import are not
counted as new; Home shows "41 were already in your Axio import"), item 19 (tags note removed,
seen on screens 03 and 06), item 28 (research, DESIGN §12).
