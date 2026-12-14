# Track-it design, round 7 (14 Dec 2026)

The owner entered his wealth in 0.1.84 and asked for round 7 (23 items, R7-* in `docs/REQUIREMENTS.md`
§19, round 7 in `docs/CHANGELOG.md`). He said not to send screens for approval, so these screens are
the record of what was built, checked on the emulator by the layout check (TESTING §12). Same Warm
ink look, **411 dp wide**, all amounts and names are **sample data**.

`screens/` holds plain HTML, `png/` comes from the `Render design screens` workflow.
`tools/gen_v7.py` makes the canvas screens (it reuses the round 3 and 5 helpers) and
`tools/export_plain.py` turns them into `screens/`.

| # | Screen | Items |
|---|--------|-------|
| 01 | A fixed deposit | R7-1 repeating for every type; R7-2 tenure or no end; R7-3 the other date worked out; R7-4 reinvest (same or a set tenure) or pay into a bank; R7-5 renewed by itself at the same rate; R7-6 paid from a bank |
| 02 | Paid from | R7-6 a bank or cut from salary; R7-7 EPF, VPF and NPS start cut from salary and can be switched |
| 03 | Wealth detail | R7-16 share by type, bars by type, trend, each type with its holdings; R7-17 how quickly it can be taken out, editable per holding; R7-21 holdings entered count from the day they were added |
| 04 | Emergency money | R7-13 what counts; R7-14 switch or set an amount, same total everywhere; R7-15 month by month with the target as a dashed line; R7-22 target in rupees |
| 05 | Export | R7-18 spends, wealth or both; R7-19 PDF statement; R7-20 CSV zip with a README |
| 06 | Needs details | R7-9 an older backup restores, and what needs details is listed |

Not drawn here, checked on the phone: R7-8 (a SIP or RD SMS matched to its instalment), R7-10 (Add to
wealth labels centred), R7-11 (refresh balance removed), R7-12 (+ only on Home and Spends) and R7-23
(income goes into a bank by default).
