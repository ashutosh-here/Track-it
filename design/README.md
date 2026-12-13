# Track-it design: Warm ink

These are the approved screens for Track-it, in the **Warm ink** look (dark mode only).
Each screen is a self-contained HTML file in `screens/`, drawn at phone size (390 × 844 points).
Open `index.html` in a browser to see all of them side by side, or open any screen on its own;
the buttons and tabs link to the next screen in the flow.

PNG renders of every screen are in `png/`. They are made by the `Render design screens`
GitHub Actions workflow whenever a screen changes.

All amounts, names and account numbers in the screens are **sample data**.

## Later rounds

Each later round has its own folder with a `README.md` that maps screens to requirement ids:
`v2/` (round 2), `v3/` (round 3, 411 dp wide), `v4/` (round 4, the new Home) and `v5/` (round 5:
month by month, tappable charts, the new Insights, and the backup to a phone folder or Drive).

## Screens and flow

| # | Screen | What it is for |
|---|--------|----------------|
| 01 | Welcome | First launch: what the app does, privacy promises, start or restore |
| 02 | Setup: bank SMS | Step 1 of 3: pick which bank, card and wallet senders to read |
| 03 | Setup: Axio import | Step 2 of 3: bring history in from an Axio CSV export |
| 04 | Setup: monthly plan | Step 3 of 3: income, spending cap, invest / spend / keep split |
| 05 | Home | Net worth, free-to-spend gauge, SMS review prompt, recent spends |
| 06 | Spends | Month view: spent vs came in, filter chips (type and tags), list by day |
| 07 | Add an expense | Manual entry: type, amount, payee, category, tags, time, account, note, repeat |
| 08 | Edit a transaction | Bottom sheet over Spends: change anything, count-in-cap switch, delete |
| 09 | Check new SMS | Review queue for SMS-detected transactions: confirm, re-categorise, track as subscription, mark as transfer |
| 10 | Categories and tags | User categories with monthly budgets (or Fixed / No budget), user tags |
| 11 | New tag or category | Name, colour, suggested categories, live preview |
| 12 | Plan | Free to spend this month, repeating summary, per-category budgets, income split |
| 13 | Repeats monthly | All recurring bills, subscriptions and investments, grouped |
| 14 | Edit a repeating payment | Amount, category, tags, account, schedule, end, yearly rise, auto-post |
| 15 | Wealth | Net worth, allocation bar, emergency-fund check, every holding |
| 16 | Add to wealth | Pick an asset type (market, deposits, retirement, other, your own type) |
| 17 | Add a SIP | Example asset form: fund, amount, day, account, invested vs worth, value reminder |
| 18 | Growth | Net worth over time, money put in vs market growth, growth by type |
| 19 | Monthly report | Kept / invested / spent split, spend by week vs cap, top categories |
| 20 | Backup | Nightly encrypted Google Drive backup: time, Wi-Fi / charging, passphrase, recovery key |
| 21 | Settings | App lock, backup, banks and cards, categories, repeating, import, export |

Flow: Welcome → SMS setup → Axio import → Monthly plan → Home.
Home's bottom bar switches between Home, Spends, Wealth and Plan. The `+` button on Home opens Add an expense,
and the gear opens Settings.

## Palette

| Token | Hex | Used for |
|-------|-----|----------|
| `bg` | `#12100E` | App background (warm charcoal) |
| `bgNav` | `#151310` | Bottom navigation bar |
| `surface` | `#1C1916` | Cards |
| `surfaceRaised` | `#25211D` | Segmented controls, inputs, sheets |
| `surfaceSelected` | `#3A332C` | Selected segment |
| `outline` | `#342E28` | Dividers, gauge track, borders |
| `outlineStrong` | `#4A4239` | Sheet handles, stronger lines |
| `text` | `#F3EDE3` | Primary text (warm off-white) |
| `textSecondary` | `#BDB3A5` | Secondary text |
| `textMuted` | `#998F82` | Labels, hints, placeholders |
| `spend` | `#F2A93B` | Saffron: spending, the free-to-spend gauge |
| `wealth` | `#9ED6B0` | Sage green: wealth, gains, primary buttons |
| `onWealth` | `#10291A` | Text and icons on sage buttons |
| `wealthTint` | `rgba(158,214,176,0.13)` | Sage-tinted banners (SMS review prompt) |
| `warning` | `#FF8A65` | Coral: warnings, Stop, destructive actions |
| `cashBar` | `#C9BBA6` | Cash and deposits in the allocation bar |

Tag and category colours (user picks one of these):
`#FF9F6B` orange, `#F5C04A` yellow, `#B9E66A` lime, `#5FD4C8` teal, `#6FD3F7` cyan,
`#7AA7FF` blue, `#B49CFF` violet, `#F08BC0` pink.

## Type

- **Numbers and screen titles:** Fraunces (serif), weight 500–600, tabular lining figures,
  letter-spacing −0.01em. Hero numbers 36 px, card totals 26 px, list amounts 15 px.
- **Everything else:** Instrument Sans, weights 400 / 500 / 600. Body 14–15 px, labels 13 px,
  captions 11–12 px.
- Both fonts are open source (SIL OFL) and are bundled in the app.

## Shape and spacing

- Card radius 18 px, inputs and chips 10–14 px, pill buttons 22 px.
- Screen padding 20 px, gap between cards 12 px, minimum touch target 44 px.
- Indian digit grouping for rupees (₹12,34,567).
