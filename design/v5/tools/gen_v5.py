#!/usr/bin/env python3
"""Round 5 screens for Track-it: tappable charts, month by month, the new Insights, and the new backup. Sample data only.

Builds on the round 3 and round 4 helpers: same Warm ink look, 411 dp wide.
Writes canvas files V5-*.dc.html into the folder given as the first argument (default: ./project).
"""
import os, sys
here = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(here, "..", "..", "v3", "tools"))
sys.path.insert(0, os.path.join(here, "..", "..", "v4", "tools"))
import gen_v3 as v3
from gen_v3 import (ic, tile, ctile, money, hero, iconbtn, topbar, card, caption, link, rows, amt, stats3,
                    ring, btn, page, chip, seg, switch, SURF, SURF2, LINE, TXT, MUTED, SUB, SAFF, SAGE, BLUE, RED)
from gen_v4 import bar, legend, head, FOOD, GROC, SHOP, OTHER

SCREENS = {}
def screen(path, title, h):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

def chev():
    return ic("chev", MUTED, 18)

def bars(vals, labels, picked=None, colour=SAFF, h=110, amounts=True, line=None):
    """Tappable bars with the amount over each, the picked one solid and the rest faded."""
    hi = max(vals) or 1
    cells = []
    for i, (v, l) in enumerate(zip(vals, labels)):
        on = picked is None or i == picked
        bh = max(4, int(v / hi * (h - 34)))
        amount = f'<span style="font-size: 10px; color: {TXT if i == picked else MUTED}; white-space: nowrap">{v/1000:.1f}k</span>' if amounts else ""
        cells.append(f'<button type="button" aria-label="{l} ₹{v:,}" aria-pressed="{"true" if i == picked else "false"}" style="flex: 1; min-width: 0; display: flex; flex-direction: column; align-items: center; '
                     f'justify-content: flex-end; gap: 4px; background: none; border: 0; padding: 0; color: {TXT}; height: {h}px">{amount}'
                     f'<span style="width: 70%; height: {bh}px; border-radius: 6px 6px 2px 2px; background: {colour}; opacity: {1 if on else 0.35}"></span>'
                     f'<span style="font-size: 11px; color: {TXT if i == picked else MUTED}; font-weight: {600 if i == picked else 400}">{l}</span></button>')
    guide = ""
    if line:
        y = int(line / hi * (h - 34))
        guide = f'<div style="position: absolute; left: 0; right: 0; bottom: {y + 20}px; border-top: 1px dashed {SUB}88"></div>'
    return f'<div style="position: relative; display: flex; gap: 4px; align-items: flex-end">{guide}{"".join(cells)}</div>'

def hbars(items, picked=None, colour=SAFF):
    """Rows with a bar under the name and the amount on the right; each row can be tapped."""
    hi = max(v for _, v, _ in items) or 1
    out = []
    for i, (name, v, sub) in enumerate(items):
        on = picked is None or i == picked
        out.append(f'<button type="button" style="display: flex; flex-direction: column; gap: 5px; background: none; border: 0; padding: 4px 0; color: {TXT}; text-align: left; width: 100%">'
                   f'<span style="display: flex; gap: 8px; align-items: baseline"><span style="flex: 1; min-width: 0; font-size: 14px; font-weight: {600 if i == picked else 500}">{name}</span>'
                   + (f'<span style="font-size: 12px; color: {MUTED}">{sub}</span>' if sub else "")
                   + f'{money(f"₹{v:,}", 14)}</span>'
                   f'<span style="height: 6px; border-radius: 3px; background: {LINE}; overflow: hidden"><span style="display: block; height: 100%; width: {v / hi * 100:.0f}%; background: {colour}; opacity: {1 if on else 0.4}"></span></span></button>')
    return f'<div style="display: flex; flex-direction: column; gap: 6px">{"".join(out)}</div>'

def picked_line(title, value, sub=None, clear=True):
    s = f'<div style="font-size: 12px; color: {MUTED}">{sub}</div>' if sub else ""
    c = f'<span style="font-size: 13px; font-weight: 600; color: {SAGE}; padding-left: 12px">Clear</span>' if clear else ""
    return (f'<div style="display: flex; align-items: center; padding: 10px 12px; border-radius: 12px; background: {SURF2}">'
            f'<div style="flex: 1; min-width: 0"><div style="font-size: 13px; color: {SUB}">{title}</div>{s}</div>{money(value, 15)}{c}</div>')

def note(text):
    return f'<div style="font-size: 12px; color: {MUTED}">{text}</div>'

MONTHS = ["Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

# ---------------------------------------------------------------- Spends

@screen("V5-Spends-December.dc.html", "Spends header early in a month: salary not in yet, left of the budget, moves counted once", 980)
def spends_december():
    right = iconbtn("cal", "Change period", "#") + iconbtn("eye", "Hide amounts", "#") + iconbtn("search", "Search", "#")
    centre = (f'<span style="font-size: 12px; color: {MUTED}">Spent</span>{hero("₹23,666", 26)}'
              f'<span style="font-size: 12px; color: {MUTED}">68% of ₹35,000</span>')
    top = (f'<div style="display: flex; align-items: center; gap: 16px">{ring(68, 150, 12, SAFF, centre)}'
           f'<div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 10px">'
           f'<div><div style="font-size: 12px; color: {MUTED}">Came in</div>{money("₹10", 18)}<div style="font-size: 12px; color: {MUTED}">Salary not in yet</div></div>'
           f'<div><div style="font-size: 12px; color: {MUTED}">Left</div>{money("₹11,334", 18, color=SAGE)}<div style="font-size: 12px; color: {MUTED}">of ₹35,000</div></div></div></div>')
    moved = f'<div style="font-size: 12px; color: {MUTED}; text-align: center">₹2,15,980 moved between your own accounts. Not spending or income.</div>'
    head_card = card(top + stats3([("Per day left", "₹630", TXT), ("Days left", "18", TXT), ("Per day", "₹1,821", TXT)]) + moved, 16, 14)
    tabs = seg(["Categories", "Tags", "Transfers"], "Transfers", small=True)
    split = card(rows([
        (tile("piggy", "#E8C07A"), "Deposits paid out", "Into Salary account, counted once", amt("₹1,24,000")),
        (tile("swap", BLUE), "Between your banks", "Both sides seen, counted once", amt("₹51,500")),
        (tile("card", SAFF), "Card bills paid", "3 cards", amt("₹40,480")),
    ]), 4, 0, "padding: 2px 16px")
    body = topbar("Spends", "December 2026", right) + head_card + tabs + caption("What the moved total is made of") + split
    return page("Spends", body, 980, navtab="Spends", fab_on=True)

@screen("V5-Months.dc.html", "Month by month (tap the Spends ring): tap a month for its categories, tags and transactions", 1180)
def months():
    vals = [31240, 28410, 34980, 30120, 36450, 23666]
    total = card(f'<div style="display: flex; align-items: flex-end"><div style="flex: 1"><div style="font-size: 13px; color: {SUB}">November 2026</div>{hero("₹36,450", 30)}</div>'
                 f'<div style="text-align: right"><div style="font-size: 12px; color: {MUTED}">Monthly average</div>{money("₹30,811", 15)}</div></div>'
                 + bars(vals, MONTHS, picked=4, line=35000)
                 + note("Came in ₹1,20,000 · ₹1,450 over the ₹35,000 budget"), 16, 12)
    tabs = seg(["Categories", "Tags", "Transactions"], "Categories", small=True)
    cats = card(rows([
        (ctile("Rent"), "Rent", "1 spend", amt("₹22,000", sub="60%")),
        (ctile("Food"), "Food", "18 spends", amt("₹6,240", sub="17%")),
        (ctile("Groceries"), "Groceries", "7 spends", amt("₹4,180", sub="11%")),
        (ctile("Shopping"), "Shopping", "3 spends", amt("₹2,610", sub="7%")),
        (ctile("Transport"), "Transport", "11 spends", amt("₹1,420", sub="4%")),
    ]), 4, 0, "padding: 2px 16px")
    body = topbar("Month by month", None, "", back="#") + total + tabs + cats
    return page("Month by month", body, 1180, navtab="Spends", fab_on=True)

@screen("V5-Category.dc.html", "A category over time: each bar shows its amount and can be tapped to see that month only", 1080)
def category():
    vals = [5120, 4380, 6020, 5540, 4180, 3260]
    c = card(f'<div style="display: flex; align-items: center; gap: 12px">{ctile("Groceries", 40)}<div style="flex: 1"><div style="font-size: 13px; color: {SUB}">Groceries · last 6 months</div>{hero("₹4,180", 28)}</div></div>'
             + bars(vals, MONTHS, picked=4, colour=GROC)
             + picked_line("Showing November 2026 only", "₹4,180", "Average ₹4,750 a month"), 16, 12)
    tx = card(rows([
        (ctile("Groceries"), "D-Mart", "28 Nov · Everyday card", amt("−₹1,284")),
        (ctile("Groceries"), "Fresh Mart", "21 Nov · ICICI Card 9021", amt("−₹860")),
        (ctile("Groceries"), "D-Mart", "14 Nov · Everyday card", amt("−₹1,102")),
        (ctile("Groceries"), "Sample Grocer", "6 Nov · UPI", amt("−₹934")),
    ]), 4, 0, "padding: 2px 16px")
    body = topbar("Groceries", None, iconbtn("pencil", "Edit category", "#"), back="#") + c + caption("November transactions") + tx
    return page("Groceries", body, 1080, navtab="Spends", fab_on=True)

@screen("V5-Add-payee.dc.html", "Adding a spend: payees used before are suggested as you type, and money to trading is offered as a transfer", 1040)
def add_payee():
    amount = card(f'<div style="text-align: center; font-size: 13px; color: {MUTED}">Amount</div><div style="text-align: center">{hero("₹11,894", 40)}</div>', 16, 6)
    field = (f'<div style="font-size: 14px; color: {SUB}">Payee</div>'
             f'<div style="height: 52px; border-radius: 16px; background: {SURF}; border: 1px solid {SAGE}; display: flex; align-items: center; padding: 0 16px; font-size: 17px">Tra<span style="width: 1px; height: 20px; background: {SAGE}"></span></div>')
    sugg = card(rows([
        (tile("trend", SAGE), "Trading", "", f'<span style="font-size: 12px; color: {MUTED}">used 6 times</span>'),
        (tile("bag", SUB), "Trader's Corner", "", f'<span style="font-size: 12px; color: {MUTED}">used once</span>'),
    ]), 4, 0, "padding: 0 16px")
    hint = card(f'<div style="font-size: 13px; color: {SUB}">Money moved into your trading or investment account isn\'t spending, so it shouldn\'t count against your budget.</div>'
                f'<div style="display: flex">{btn("Make it a transfer", flex="0 0 auto")}</div>', 14, 10)
    body = (topbar("Add spend", None, "", back="#") + seg(["Spend", "Income", "Transfer"], "Spend", small=True) + amount + field + sugg + hint
            + f'<div style="font-size: 14px; color: {SUB}">Category</div>' + f'<div style="display: flex; gap: 8px; flex-wrap: wrap">{chip("Trading", on=True)}{chip("Shopping")}{chip("Food")}</div>')
    return page("Add spend", body, 1040, footer=btn("Save"))

# ---------------------------------------------------------------- Insights

@screen("V5-Insights.dc.html", "Insights: every chart can be tapped; months, budget pace, category trends, weekdays, time of day, together, payees", 2860)
def insights():
    right = iconbtn("cal", "Change period", "#") + iconbtn("eye", "Hide amounts", "#")
    vals = [31240, 28410, 34980, 30120, 36450, 23666]
    months_c = card(head("Spent each month", "tap a month")
                    + bars(vals, MONTHS, picked=4, line=35000)
                    + picked_line("November 2026", "₹36,450", "₹1,450 over the budget")
                    + hbars([("Rent", 22000, ""), ("Food", 6240, ""), ("Groceries", 4180, ""), ("Shopping", 2610, "")], colour=SAFF)
                    + f'<div>{link("Open November in full")}</div>', 16, 12)
    pace_bar = (f'<div style="position: relative; height: 12px; border-radius: 6px; background: {LINE}">'
                f'<div style="position: absolute; left: 0; top: 0; bottom: 0; width: 68%; border-radius: 6px; background: {SAFF}"></div>'
                f'<div style="position: absolute; left: 42%; top: -4px; bottom: -4px; width: 2px; background: {TXT}"></div></div>')
    pace = card(head("This month's budget") + pace_bar
                + f'<div style="font-size: 14px">₹23,666 spent by the 13th. By now ₹14,677 would be on pace, so you are <b style="color: {SAFF}">₹8,989 ahead</b>.</div>'
                + note("At this rate December ends near ₹56,400. ₹630 a day keeps it to ₹35,000."), 16, 12)
    trends = card(head("Compared with your usual", "December so far vs last 3 months")
                  + hbars([("Shopping", 7820, "+64%"), ("Food", 5140, "+12%"), ("Transport", 1360, "−18%"), ("Groceries", 2980, "−9%")], colour=SAFF)
                  + note("Shown at the same point in the month, so a half month is compared fairly. Tap one to see its spends."), 16, 12)
    week = card(head("Weekdays and weekends")
                + stats3([("Weekday a day", "₹840", TXT), ("Weekend a day", "₹1,560", SAFF), ("Weekends", "+86%", SAFF)])
                + bars([620, 700, 810, 690, 1120, 1710, 1410], ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"], picked=5, h=100)
                + picked_line("Saturdays: 48 spends on 26 days", "₹44,460", "Most on Food and Shopping"), 16, 12)
    parts = card(head("Time of day", "from the times in SMS and the app")
                 + hbars([("Morning, 5 to 11", 18400, "22%"), ("Afternoon, 12 to 4", 26900, "32%"), ("Evening, 5 to 9", 31200, "37%"), ("Night", 7300, "9%")], picked=2, colour=BLUE)
                 + picked_line("Evening: top payees", "₹31,200", "Swiggy ₹9,820 · Zomato ₹6,410 · Uber ₹3,150", clear=False)
                 + note("41 imported spends have no time and are left out."), 16, 12)
    together = card(head("Often on the same day")
                    + rows([
                        (tile("food", FOOD), "Food and Transport", "on 21 of 60 days", ""),
                        (tile("film", "#C59BFF"), "Entertainment and Food", "on 9 of 14 days", ""),
                    ]), 16, 6)
    payees = card(head("Top payees", "tap for their spends")
                  + hbars([("Swiggy", 18420, "41"), ("D-Mart", 15230, "12"), ("Amazon", 11960, "9"), ("Uber", 7480, "33")], colour=SAGE), 16, 12)
    body = topbar("Insights", "Last 6 months", right) + months_c + pace + trends + week + parts + together + payees
    return page("Insights", body, 2860, navtab="Insights", fab_on=True)

# ---------------------------------------------------------------- Backup

def toggle_row(title, sub, on):
    return (f'<div style="display: flex; align-items: center; gap: 12px; min-height: 64px"><div style="flex: 1; min-width: 0">'
            f'<div style="font-size: 15px; font-weight: 500">{title}</div><div style="font-size: 12px; color: {MUTED}">{sub}</div></div>{switch(on)}</div>')

def field_row(icon, label, value):
    return (f'<div style="display: flex; align-items: center; gap: 12px; min-height: 56px; border-top: 1px solid {LINE}">{ic(icon, SUB, 20)}'
            f'<span style="flex: 1; font-size: 15px">{label}</span><span style="font-size: 14px; color: {SUB}">{value}</span>{chev()}</div>')

def backup_body(pin_set=True):
    status = card(f'<div style="display: flex; align-items: center; gap: 12px">{tile("check", SAGE, 40)}<div style="flex: 1; min-width: 0">'
                  f'<div style="font-size: 15px; font-weight: 600">Last backup today, 2:00 AM</div>'
                  f'<div style="font-size: 12px; color: {MUTED}">Saved as Track-it/backups/2026/12/track-it-2026-12-13.zip · 1.4 MB</div></div></div>'
                  f'<div style="display: flex; gap: 10px">{btn("Back up now", icon="upload")}{btn("Restore", kind="ghost")}</div>', 16, 14)
    where = card(toggle_row("Folder on this phone", "Documents/Track-it · locked with your PIN", True) + field_row("note", "Folder", "Documents")
                 + f'<div style="border-top: 1px solid {LINE}"></div>' + toggle_row("Google Drive", "Needs a one-time Google setup. Tap to try.", False), 4, 0, "padding: 4px 16px")
    when = card(toggle_row("Back up every day", "", True) + field_row("clock", "At", "2:00 AM")
                + f'<div style="border-top: 1px solid {LINE}"></div>' + toggle_row("Drive only on Wi-Fi", "A missed backup runs when the phone is next online", True)
                + f'<div style="border-top: 1px solid {LINE}"></div>' + toggle_row("Only while charging", "", False), 4, 0, "padding: 4px 16px")
    pin = card(f'<div style="display: flex; align-items: center; gap: 10px">{ic("lock", SAGE, 20)}<span style="flex: 1; font-size: 15px; font-weight: 500">{"PIN set" if pin_set else "No PIN yet"}</span>'
               f'{btn("Change PIN" if pin_set else "Set PIN", kind="ghost", flex="0 0 auto")}</div>'
               + note("Each daily file is a zip locked with this 4-digit PIN (AES-256), so 7-Zip or WinRAR opens it too. The PIN cannot be recovered."), 16, 10)
    keep = note("Keeps every day for 30 days, then the last backup of each month. A day the phone was off is backed up when it is next on.")
    return topbar("Backup", None, "", back="#") + status + caption("Where") + where + caption("When") + when + caption("Backup PIN") + pin + keep

@screen("V5-Backup.dc.html", "Backup: a folder on this phone (zip with a 4-digit PIN), Google Drive (no PIN), or both; daily at a chosen time", 1420)
def backup():
    return page("Backup", backup_body(), 1420)

@screen("V5-Backup-PIN.dc.html", "Setting the backup PIN: number keypad, an eye to see it, both must match, no recovery", 1420)
def backup_pin():
    def pinbox(label, digits, shown):
        val = digits if shown else "•" * len(digits)
        return (f'<div style="font-size: 13px; color: {SUB}">{label}</div>'
                f'<div style="height: 52px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; display: flex; align-items: center; padding: 0 4px 0 16px">'
                f'<span style="flex: 1; font-size: 22px; letter-spacing: 6px">{val}</span>'
                f'<span aria-label="{"Hide PIN" if shown else "Show PIN"}" style="width: 44px; height: 44px; display: flex; align-items: center; justify-content: center">{ic("eyeoff" if shown else "eye", SUB, 20)}</span></div>')
    dialog = (f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.6)"></div>'
              f'<div style="position: absolute; left: 24px; right: 24px; top: 300px; background: {SURF2}; border-radius: 20px; padding: 20px; display: flex; flex-direction: column; gap: 10px">'
              f'<div style="font-size: 18px; font-weight: 600">Set a backup PIN</div>'
              + note("4 digits. Every backup in your folder is locked with it.")
              + pinbox("PIN", "2580", True) + pinbox("Type it again", "2581", False)
              + f'<div style="font-size: 13px; color: {RED}">The two PINs are not the same.</div>'
              + f'<div style="font-size: 12px; color: {SAFF}">If you forget this PIN, these backups cannot be opened. There is no way to recover it.</div>'
              + f'<div style="display: flex; justify-content: flex-end; gap: 16px; font-size: 14px; font-weight: 600"><span style="color: {SUB}">Cancel</span><span style="color: {SAGE}">Save PIN</span></div></div>')
    return page("Backup", backup_body(pin_set=False), 1420, overlay=dialog)

@screen("V5-Restore.dc.html", "Restore on a new phone: from a file or folder (zip of the Track-it folder works), or Drive; asks for the PIN", 1060)
def restore():
    pick = card(rows([
        (tile("note", SAGE), "From a file or folder", "A daily zip, or a zip of the whole Track-it folder", chev()),
        (tile("cloud", BLUE), "From Google Drive", "Needs the one-time Google setup", chev()),
    ]), 4, 0, "padding: 2px 16px")
    found = card(f'<div style="font-size: 13px; color: {SUB}">Found in Track-it.zip</div>'
                 + rows([
                     (tile("check", SAGE), "13 Dec 2026", "Newest · 2,418 transactions, 9 accounts, 14 holdings", ""),
                     (tile("clock", SUB), "12 Dec 2026", "", ""),
                     (tile("clock", SUB), "30 Nov 2026", "Last of November", ""),
                 ]), 16, 6)
    pinf = (f'<div style="font-size: 13px; color: {SUB}">Backup PIN</div>'
            f'<div style="height: 52px; border-radius: 14px; background: {SURF}; border: 1px solid {SAGE}; display: flex; align-items: center; padding: 0 4px 0 16px">'
            f'<span style="flex: 1; font-size: 22px; letter-spacing: 6px">••••</span><span style="width: 44px; height: 44px; display: flex; align-items: center; justify-content: center">{ic("eye", SUB, 20)}</span></div>')
    warn = note("Restoring replaces everything on this phone: transactions, accounts, categories, tags, repeating items, wealth, the monthly plan and settings.")
    body = topbar("Restore a backup", None, "", back="#") + pick + found + pinf + warn
    return page("Restore", body, 1060, footer=btn("Restore 13 Dec 2026"))

ORDER = ["V5-Spends-December", "V5-Months", "V5-Category", "V5-Add-payee", "V5-Insights", "V5-Backup", "V5-Backup-PIN", "V5-Restore"]

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "project")
    os.makedirs(out, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        open(os.path.join(out, path), "w").write(fn())
    print(len(SCREENS), "screens")

if __name__ == "__main__":
    main()
