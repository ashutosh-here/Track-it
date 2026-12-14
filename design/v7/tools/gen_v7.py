#!/usr/bin/env python3
"""Round 7 screens for Track-it, drawn as built: repeating money and maturity for every wealth type,
emergency money, the fuller Wealth detail, export and restoring older backups. Sample data only,
411 dp wide, Warm ink look.

Writes canvas files V7-*.dc.html into the folder given as the first argument (default: ./project).
"""
import os, sys
here = os.path.dirname(os.path.abspath(__file__))
for v in ("v3", "v4", "v5"):
    sys.path.insert(0, os.path.join(here, "..", "..", v, "tools"))
from gen_v3 import (ic, tile, money, hero, iconbtn, topbar, card, caption, rows, amt, btn, page, seg, switch,
                    SURF, SURF2, LINE, TXT, MUTED, SUB, SAFF, SAGE, BLUE)
from gen_v5 import bars, hbars, note, chev

SCREENS = {}
def screen(path, title, h):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

def inr(v):
    s = str(int(v)); head, tail = s[:-3], s[-3:]
    while len(head) > 2:
        tail = head[-2:] + "," + tail; head = head[:-2]
    return "₹" + (head + "," + tail if head else tail)

def hrows(items, colour):
    hi = max(v for _, v in items)
    return "".join(f'<div style="display: flex; flex-direction: column; gap: 6px; padding: 6px 0"><div style="display: flex; align-items: baseline"><span style="flex: 1; font-size: 14px; font-weight: 500">{n}</span>{money(inr(v), 14)}</div>'
                   f'<div style="height: 6px; border-radius: 3px; background: {LINE}"><div style="height: 6px; border-radius: 3px; width: {v / hi * 100:.0f}%; background: {colour}"></div></div></div>' for n, v in items)

def frow(icon, label, value, muted=False):
    return (f'<div style="display: flex; align-items: center; gap: 12px; min-height: 52px; border-top: 1px solid {LINE}">{ic(icon, SUB, 20)}'
            f'<span style="width: 110px; font-size: 15px; color: {SUB}">{label}</span><span style="flex: 1; font-size: 15px; color: {MUTED if muted else TXT}">{value}</span>{chev()}</div>')

def box(ph, value=""):
    return (f'<div style="height: 52px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; display: flex; align-items: center; padding: 0 16px; '
            f'font-size: 16px; color: {TXT if value else MUTED}">{value or ph}</div>')

def label(t):
    return f'<div style="font-size: 12px; font-weight: 600; letter-spacing: .06em; color: {MUTED}; padding: 4px 4px 0">{t.upper()}</div>'

@screen("V7-FD-form.dc.html", "A fixed deposit: repeating or one-time, paid from a bank or cut from salary, a tenure, and what happens at maturity (R7-1 to R7-7)", 1130)
def fd_form():
    plan = card(frow("repeat", "How often", "Monthly")[0:0] +
                f'<div style="display: flex; flex-direction: column">'
                + frow("repeat", "How often", "Monthly").replace(f"border-top: 1px solid {LINE}", "", 1)
                + frow("cal", "On day", "5th") + frow("bank", "Paid from", "Salary account") + '</div>', 0, 0, "padding: 0 16px")
    tenure = card('<div style="display: flex; flex-direction: column">'
                  + frow("clock", "Tenure", "1 year").replace(f"border-top: 1px solid {LINE}", "", 1)
                  + frow("cal", "Started", "5 Jan 2026") + frow("flag", "Matures", "5 Jan 2027")
                  + frow("refund", "At maturity", "Reinvest, same tenure") + '</div>', 0, 0, "padding: 0 16px")
    body = (topbar("Fixed deposit", None, "", back="#") + seg(["Repeating", "One-time"], "Repeating")
            + label("Name") + box("Name", "FD at Sample Bank") + label("Each time") + box("Amount in ₹", "₹5,000")
            + plan + note("Each payment comes out of the bank and off what's left of your income. Its bank SMS is matched to it, so it's counted once, as investing.")
            + label("Tenure") + tenure
            + note("Give a tenure and either date, and the other date is worked out. On the maturity date it is renewed by itself at the same rate until you change it.")
            + label("Interest rate") + box("%", "7.1%"))
    return page("Fixed deposit", body, 1130, footer=btn("Save"))

@screen("V7-Paid-from.dc.html", "Paid from: a bank (comes off what's left) or cut from salary before take-home (EPF, VPF and NPS start here; switch any time) (R7-6, R7-7)", 915)
def paid_from():
    def opt(title, sub, on):
        r = f'<span style="width: 22px; height: 22px; border-radius: 11px; border: 2px solid {SAGE if on else LINE}; display: flex; align-items: center; justify-content: center">' + (f'<span style="width: 10px; height: 10px; border-radius: 5px; background: {SAGE}"></span>' if on else "") + '</span>'
        return (f'<div style="display: flex; gap: 12px; align-items: flex-start; padding: 12px 0; border-top: 1px solid {LINE}">{r}<div style="flex: 1">'
                f'<div style="font-size: 15px; font-weight: 600">{title}</div><div style="font-size: 13px; color: {MUTED}">{sub}</div></div></div>')
    inner = (f'<div style="font-size: 18px; font-weight: 600">Paid from</div>'
             + opt("Cut from salary before take-home", "Grows your wealth and takes nothing from any bank, because your take-home already has it removed.", True)
             + opt("Salary account", "Each payment comes out of this bank and off what's left.", False)
             + opt("Savings account", "Each payment comes out of this bank and off what's left.", False)
             + note("EPF, VPF and NPS start as cut from salary. If you start paying one yourself, pick the bank and it comes out of it from then on."))
    from gen_v3 import sheet
    body = topbar("EPF and VPF", None, "", back="#") + label("Each time") + box("Amount", "₹3,600")
    return page("EPF and VPF", body, 915, overlay=sheet(inner, 330))

@screen("V7-Wealth-detail.dc.html", "Wealth detail (tap the net worth chart): share by type, bars by type, the trend, how quickly each amount can be taken out, and each type with its holdings (R7-16, R7-17, R7-21)", 1480)
def wealth_detail():
    types = [("Fixed deposits", 220000, SAFF), ("Mutual funds", 160000, SAGE), ("Banks and cash", 90000, BLUE), ("PPF", 60000, "#C98BF2"), ("EPF and VPF", 45000, "#E58C7A")]
    tot = sum(v for _, v, _ in types)
    acc, segs = 0, []
    for _, v, c in types:
        segs.append(f"{c} {acc/tot*360:.1f}deg {(acc+v)/tot*360:.1f}deg"); acc += v
    pie = (f'<div style="display: flex; gap: 16px; align-items: center"><div style="width: 132px; height: 132px; border-radius: 50%; background: conic-gradient({", ".join(segs)}); position: relative; flex-shrink: 0">'
           f'<div style="position: absolute; inset: 26px; border-radius: 50%; background: {SURF}"></div></div><div style="flex: 1; display: flex; flex-direction: column; gap: 6px">'
           + "".join(f'<div style="display: flex; gap: 8px; align-items: center; font-size: 13px"><span style="width: 10px; height: 10px; border-radius: 3px; background: {c}"></span><span style="flex: 1">{n}</span><span style="color: {SUB}">{v*100//tot}%</span></div>' for n, v, c in types)
           + '</div></div>')
    trend = bars([510000, 528000, 541000, 552000, 566000, 575000], ["Jul", "Aug", "Sep", "Oct", "Nov", "Dec"], picked=5, colour=SAGE, h=120)
    reach = [("Same day", 90000, "Banks and cash"), ("Same day, with a penalty", 220000, "Fixed deposits"), ("2 to 3 days", 160000, "Mutual funds"), ("Locked", 105000, "PPF, EPF and VPF")]
    reach_rows = "".join(f'<div style="display: flex; align-items: center; gap: 10px; min-height: 52px; {"border-top: 1px solid " + LINE if i else ""}"><div style="flex: 1"><div style="font-size: 15px; font-weight: 500">{n}</div><div style="font-size: 12px; color: {MUTED}">{s}</div></div>{money(inr(v), 15)}{chev()}</div>' for i, (n, v, s) in enumerate(reach))
    holdings = "".join(f'<div style="display: flex; align-items: center; gap: 10px; min-height: 52px; border-top: 1px solid {LINE}"><div style="flex: 1"><div style="font-size: 15px; font-weight: 500">{n}</div><div style="font-size: 12px; color: {MUTED}">{s}</div></div>{money(v, 15)}{chev()}</div>'
                       for n, s, v in [("FD at Sample Bank", "Same day, with a penalty", "₹1,20,000"), ("FD out", "Same day, with a penalty", "₹1,00,000")])
    body = (topbar("Wealth detail", "All time", "", back="#")
            + card(f'<div style="font-size: 13px; color: {SUB}">Net worth</div>{hero("₹5,75,000", 32)}<div style="font-size: 13px; color: {SAGE}">+₹28,400 grew since you started · entered holdings count from the day you added them</div>', 16, 6)
            + caption("Share by type") + card(pie)
            + caption("By type") + card(hrows([(n, v) for n, v, _ in types], SAFF), 16, 4)
            + caption("Trend") + card(trend + note("Month-end net worth. Tap a month for its number."), 16, 8)
            + caption("How quickly you can take it out") + card(reach_rows, 4, 0, "padding: 2px 16px")
            + caption("Fixed deposits", money("₹2,20,000", 13)) + card(holdings[len(f"border-top: 1px solid {LINE}")*0:].replace(f"border-top: 1px solid {LINE}", "", 1), 4, 0, "padding: 2px 16px")
            + note("Tap a holding to change how quickly it can be taken out."))
    return page("Wealth detail", body, 1480)

@screen("V7-Emergency.dc.html", "Emergency money: every account and holding counted, each switched on or off or a set amount, month-end growth against the target in rupees (R7-13 to R7-15, R7-22)", 1240)
def emergency():
    items = [("Salary account", "Bank · all of it", "₹62,000", True), ("Savings account", "Bank · ₹40,000 of ₹55,000", "₹40,000", True),
             ("FD at Sample Bank", "Fixed deposit · same day, with a penalty", "₹1,20,000", True), ("Mutual fund SIP", "Mutual fund · 2 to 3 days", "₹0", False)]
    rws = "".join(f'<div style="display: flex; align-items: center; gap: 12px; min-height: 60px; {"border-top: 1px solid " + LINE if i else ""}"><div style="flex: 1; min-width: 0"><div style="font-size: 15px; font-weight: 500">{n}</div>'
                  f'<div style="font-size: 12px; color: {MUTED}; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{s}</div></div>{money(v, 15)}{switch(on, n)}</div>' for i, (n, s, v, on) in enumerate(items))
    chart = bars([168000, 181000, 190000, 204000, 213000, 222000], ["Jul", "Aug", "Sep", "Oct", "Nov", "Dec"], picked=5, colour=SAGE, h=130, line=210000)
    body = (topbar("Emergency money", None, "", back="#")
            + card(f'<div style="font-size: 13px; color: {SUB}">Counted now</div>{hero("₹2,22,000", 30)}<div style="font-size: 13px; color: {SUB}">Target ₹2,10,000 · about 6 months of spending</div>', 16, 6)
            + caption("Month by month") + card(chart + note("What the money counted below was worth at each month end. The dashed line is your target."), 16, 8)
            + caption("What counts", f'<span style="font-size: 13px; font-weight: 600; color: {SAGE}">Set target</span>') + card(rws, 4, 0, "padding: 2px 16px")
            + note("Switch one off to leave it out, or tap it to count only part. Home, Wealth and Plan show the same total."))
    return page("Emergency money", body, 1240)

@screen("V7-Export.dc.html", "Export: spends, wealth or both, as a PDF statement or a CSV zip with a README that explains every column (R7-18 to R7-20)", 1100)
def export():
    files = "".join(f'<div style="display: flex; gap: 10px; align-items: center; min-height: 44px; {"border-top: 1px solid " + LINE if i else ""}">{ic("note", SUB, 18)}<span style="flex: 1; font-size: 14px">{f}</span><span style="font-size: 12px; color: {MUTED}">{d}</span></div>'
                    for i, (f, d) in enumerate([("README.md", "what each column means"), ("transactions.csv", "spends, income, transfers"), ("holdings.csv", "every holding"), ("accounts.csv", "banks and cards"), ("repeating.csv", "repeating items")]))
    body = (topbar("Export", None, "", back="#") + label("What") + seg(["Spends", "Wealth", "Both"], "Both")
            + label("Period") + box("", "1 Jan 2026 to 14 Dec 2026") + label("As") + seg(["PDF", "CSV zip"], "CSV zip")
            + caption("In the zip") + card(files, 4, 0, "padding: 2px 16px")
            + note("The README lists every file and column (date, type, amount, category, tags, account, notes and so on), so another app or an AI can read the files correctly.")
            + note("The PDF is a statement with a spends section, wealth by type with a chart, and every holding."))
    return page("Export", body, 1100, footer=btn("Export"))

@screen("V7-Restore-needs.dc.html", "After restoring an older backup: everything is restored, and what needs more details is listed (R7-9)", 915)
def restore_needs():
    items = [("FD at Sample Bank", "Has a maturity date but no start or tenure"), ("Mutual fund SIP", "Check Paid from: set to Salary account"), ("2 spends", "Their category was missing, so it was cleared")]
    rws = "".join(f'<div style="display: flex; align-items: center; gap: 12px; min-height: 60px; {"border-top: 1px solid " + LINE if i else ""}"><div style="flex: 1"><div style="font-size: 15px; font-weight: 500">{n}</div><div style="font-size: 12px; color: {MUTED}">{s}</div></div>{chev()}</div>' for i, (n, s) in enumerate(items))
    body = (topbar("Needs details", None, "", back="#")
            + card(f'<div style="font-size: 15px">Your backup from 0.1.84 is restored: 2,400 transactions, 14 holdings, 6 repeating items, every category and tag.</div>', 16)
            + caption("Fill these in when you can") + card(rws, 4, 0, "padding: 2px 16px")
            + note("Only a damaged file or a wrong PIN stops a restore. Anything else is restored and listed here."))
    return page("Needs details", body, 915, footer=btn("Done"))

ORDER = ["V7-FD-form", "V7-Paid-from", "V7-Wealth-detail", "V7-Emergency", "V7-Export", "V7-Restore-needs"]

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "project")
    os.makedirs(out, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        open(os.path.join(out, path), "w").write(fn())
    print(len(SCREENS), "screens")

if __name__ == "__main__":
    main()
