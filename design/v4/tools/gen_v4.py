#!/usr/bin/env python3
"""Round 4 screens for Track-it: Home as an overview of spending and wealth. Sample data only.

Builds on the round 3 helpers (design/v3/tools/gen_v3.py): same Warm ink look, 411 dp wide.
Writes canvas files V4-*.dc.html into the folder given as the first argument (default: ./project).
"""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "v3", "tools"))
import gen_v3 as v3
from gen_v3 import (ic, tile, ctile, btile, money, hero, iconbtn, topbar, card, caption, link, row, rows, amt, stats3,
                    ring, btn, page, SURF, SURF2, LINE, TXT, MUTED, SUB, SAFF, SAGE, BLUE, RED, SERIF)

SCREENS = {}
def screen(path, title, h):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

def chev():
    return ic("chev", MUTED, 18)

def head(label, right_note=""):
    note = f'<span style="font-size: 12px; color: {MUTED}">{right_note}</span>' if right_note else ""
    return (f'<div style="display: flex; align-items: center; gap: 8px"><span style="flex: 1; font-size: 13px; font-weight: 600; color: {MUTED}">{label}</span>'
            f'{note}{chev()}</div>')

def bar(parts, h=8):
    """A thin bar split into parts: [(share %, colour)]."""
    segs = "".join(f'<span style="width: {p}%; background: {c}; height: 100%"></span>' for p, c in parts)
    return f'<div aria-hidden="true" style="display: flex; gap: 2px; height: {h}px; border-radius: {h//2}px; overflow: hidden; background: {LINE}">{segs}</div>'

def legend(items):
    cells = "".join(f'<span style="display: inline-flex; align-items: center; gap: 5px; white-space: nowrap"><span style="width: 8px; height: 8px; border-radius: 2px; background: {c}"></span>{t}</span>'
                    for t, c in items)
    return f'<div style="display: flex; flex-wrap: wrap; gap: 4px 12px; font-size: 12px; color: {SUB}">{cells}</div>'

def spark(vals, w=112, h=40, colour=SAGE):
    lo, hi = min(vals), max(vals)
    pts = " ".join(f"{'M' if i == 0 else 'L'}{i * w / (len(vals) - 1):.0f} {h - 4 - (v - lo) * (h - 8) / (hi - lo or 1):.0f}" for i, v in enumerate(vals))
    return (f'<svg aria-hidden="true" width="{w}" height="{h}" viewBox="0 0 {w} {h}" style="flex-shrink: 0">'
            f'<path d="{pts} L{w} {h} L0 {h} Z" fill="{colour}18"/><path d="{pts}" fill="none" stroke="{colour}" stroke-width="2"/></svg>')

FOOD, GROC, SHOP, OTHER = "#F7A26B", "#B9E66A", "#C59BFF", "#8A8073"

def spends_card():
    """Tap anywhere: Spends for this month."""
    top = (f'<div style="display: flex; align-items: center; gap: 16px">'
           + ring(62, 92, 9, SAFF, f'<span style="font-size: 16px; font-weight: 650">62%</span><span style="font-size: 11px; color: {MUTED}">used</span>')
           + f'<div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px">'
           + f'<div style="display: flex; align-items: baseline; gap: 6px; flex-wrap: wrap">{hero("₹21,640", 28)}<span style="font-size: 13px; color: {MUTED}">of ₹35,000</span></div>'
           + f'<div style="font-size: 13px; color: {SUB}"><span style="color: {SAGE}; font-weight: 600">₹13,360 left</span> · ₹703 a day for 19 days</div>'
           + f'<div style="font-size: 13px; color: {SUB}">Came in <span style="color: {SAGE}; font-weight: 600">₹1,20,000</span></div></div></div>')
    mix = bar([(29, FOOD), (22, GROC), (18, SHOP), (31, OTHER)]) + legend([("Food ₹6,200", FOOD), ("Groceries ₹4,800", GROC), ("Shopping ₹3,900", SHOP), ("Other ₹6,740", OTHER)])
    return card(head("Spends · December") + top + mix, 16, 12, href="V3-Spends.dc.html")

BANK, FUNDS, FD, EPF = "#7AA7FF", "#7AD3A8", "#E8C07A", "#6FC3FF"

def wealth_card():
    """Tap anywhere: Wealth."""
    top = (f'<div style="display: flex; align-items: flex-end; gap: 12px"><div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px">'
           + hero("₹8,46,210", 28)
           + f'<div style="font-size: 13px; color: {SUB}"><span style="color: {SAGE}; font-weight: 600">+₹33,400</span> in 6 months</div></div>'
           + spark([780, 784, 792, 790, 801, 806, 812, 809, 821, 830, 838, 846]) + '</div>')
    mix = bar([(43, BANK), (38, FUNDS), (12, FD), (7, EPF)]) + legend([("Banks and cash 43%", BANK), ("Mutual funds 38%", FUNDS), ("FD 12%", FD), ("EPF 7%", EPF)])
    dues = f'<div style="font-size: 12px; color: {MUTED}">After ₹18,240 card dues</div>'
    return card(head("Net worth") + top + mix + dues, 16, 12, href="V3-Wealth.dc.html")

def wealth_card_banks():
    """Only bank balances are known: say so, and ask for the rest."""
    top = (f'<div style="display: flex; flex-direction: column; gap: 2px">' + hero("₹3,62,318", 28)
           + f'<div style="font-size: 13px; color: {SUB}">Bank accounts and cash only</div></div>')
    missing = (f'<div style="display: flex; align-items: center; gap: 12px; padding: 12px; border-radius: 14px; background: {SAFF}14; border: 1px solid {SAFF}40">'
               f'{ic("info", SAFF, 20)}<div style="flex: 1; min-width: 0"><div style="font-size: 14px; font-weight: 600">Investments not added yet</div>'
               f'<div style="font-size: 12px; color: {SUB}">Mutual funds, FDs, EPF, PPF, NPS. Add them to see your real net worth.</div></div></div>')
    return card(head("Net worth", "not complete") + top + missing, 16, 12, href="V3-Wealth.dc.html")

def sms_banner():
    return (f'<a href="V3-Review.dc.html" style="display: flex; align-items: center; gap: 12px; padding: 0 14px; height: 56px; border-radius: 16px; background: rgba(158,214,176,0.12)">'
            f'{ic("msg", SAGE, 20)}<span style="flex: 1; min-width: 0"><span style="display: block; font-weight: 600">3 new from SMS to check</span>'
            f'<span style="display: block; font-size: 12px; color: {MUTED}">41 were already in your Axio import</span></span>{ic("chev", SAGE, 18)}</a>')

def coming():
    return card(rows([
        (ctile("Rent"), "Rent", "1 Jan · Rent account", amt("₹22,000")),
        (ctile("Subscriptions"), "Netflix", "14 Dec · Everyday card", amt("₹499")),
        (tile("trend", SAGE, 36), "Index fund SIP", "5 Jan · SBI 6630", amt("₹10,000")),
    ]), 4, 0, "padding: 4px 16px")

def coming_from_fixed():
    """No repeating items yet, but Rent is a Fixed budget: offer to give it a date instead of a blank 'add' card."""
    return card(rows([
        (ctile("Rent"), "Rent", "Fixed ₹22,000 a month · add its date", f'<span style="font-size: 13px; font-weight: 600; color: {SAGE}">Set date</span>'),
        (tile("repeat", SUB, 36), "Bills and SIPs", "Add one to see its next date here", chev()),
    ]), 4, 0, "padding: 4px 16px")

def recent():
    return card(rows([
        (ctile("Food"), "Swiggy", "Today, 1:42 PM", amt("−₹450")),
        (ctile("Groceries"), "D-Mart", "Yesterday", amt("−₹1,284")),
        (ctile("Salary"), "Acme Pvt Ltd", "1 Dec · Salary", amt("+₹1,20,000", SAGE)),
    ]), 4, 0, "padding: 4px 16px")

def top():
    right = iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("search", "Search", "V3-Search.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    return topbar("Good evening", "Sunday, 13 Dec", right)

@screen("V4-Home.dc.html", "Home: spending and wealth side by side; tap either for its tab", 1210)
def home():
    body = (top() + spends_card() + wealth_card() + sms_banner()
            + caption("Coming up", link("All")) + coming() + caption("Recent", link("All", "V3-Spends.dc.html")) + recent())
    return page("Home", body, 1210, navtab="Home", fab_on=True)

@screen("V4-Home-banks-only.dc.html", "Home before investments are added: the number says what it counts", 1130)
def home_banks():
    body = (top() + spends_card() + wealth_card_banks()
            + caption("Coming up", link("All")) + coming_from_fixed() + caption("Recent", link("All", "V3-Spends.dc.html")) + recent())
    return page("Home", body, 1130, navtab="Home", fab_on=True)

@screen("V4-Wealth-banks-only.dc.html", "Wealth before investments are added: no Put in or Market, and what is missing", 1060)
def wealth_banks():
    right = iconbtn("cal", "Change period", "V3-Period.dc.html") + iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("plus", "Add to wealth", "V3-Add-wealth.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    pts = [41, 40, 44, 43, 47, 46, 50, 52]
    def path(v):
        return " ".join(f"{'M' if i == 0 else 'L'}{i * 343 / (len(v) - 1):.0f} {80 - (x - 38) * 4.6:.0f}" for i, x in enumerate(v))
    chart = (f'<svg role="img" aria-label="Bank and cash balances over 8 months" width="100%" height="84" viewBox="0 0 343 84" preserveAspectRatio="none">'
             f'<path d="{path(pts)} L343 84 L0 84 Z" fill="{SAGE}18"/><path d="{path(pts)}" fill="none" stroke="{SAGE}" stroke-width="2.2"/></svg>')
    nw = card(f'<div style="display: flex; justify-content: space-between; align-items: center"><span style="font-size: 13px; color: {MUTED}">Net worth · all time · not complete</span>'
              f'<span aria-label="Where the number comes from" style="width: 32px; height: 32px; border-radius: 16px; background: {SURF2}; display: flex; align-items: center; justify-content: center">{ic("arrow", TXT, 16)}</span></div>'
              + hero("₹3,62,318", 36)
              + f'<div style="font-size: 13px; color: {SUB}">Bank accounts and cash only. <span style="color: {SAGE}; font-weight: 600">+₹58,900</span> since April, from the balances in your bank SMS.</div>'
              + chart + f'<div style="font-size: 12px; color: {MUTED}">Months with no known balance are left out.</div>', 16, 10)
    add = card(f'<div style="display: flex; align-items: center; gap: 10px">{ic("info", SAFF, 20)}<span style="flex: 1; font-weight: 600">Add what you hold elsewhere</span></div>'
               + f'<div style="font-size: 13px; color: {SUB}">Until they are added, this is not your full net worth, and the split between money you put in and market gains is not shown.</div>'
               + f'<div style="display: flex; flex-wrap: wrap; gap: 8px">{v3.chip("Mutual funds", icon="trend")}{v3.chip("FD", icon="lock")}{v3.chip("EPF", icon="shield")}{v3.chip("PPF", icon="piggy")}{v3.chip("NPS", icon="umbrella")}</div>'
               + f'<div style="display: flex">{btn("Add to wealth", href="V3-Add-wealth.dc.html", icon="plus")}</div>', 16, 12)
    banks = card(rows([
        (btile("H", BLUE), "Salary account", "from SMS, 12 Dec", f'{amt("₹2,31,500")}{chev()}'),
        (btile("K", RED), "Rent account", "by hand", f'{amt("₹1,20,000")}{chev()}'),
        (btile("", "#E0A060", 36, "cash"), "Cash", "by hand", f'{amt("₹10,818")}{chev()}'),
    ]), 4, 0, "padding: 2px 16px")
    body = topbar("Wealth", "All time", right) + nw + add + caption("Bank accounts and cash", f'<span style="font-size: 12px; color: {MUTED}">tap to edit</span>') + banks
    return page("Wealth", body, 1060, navtab="Wealth", fab_on=True)

ORDER = ["V4-Home", "V4-Home-banks-only", "V4-Wealth-banks-only"]

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "project")
    os.makedirs(out, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        open(os.path.join(out, path), "w").write(fn())
    print(len(SCREENS), "screens")

if __name__ == "__main__":
    main()
