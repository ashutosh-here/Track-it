#!/usr/bin/env python3
"""Round 6 screens for Track-it: month bars that list their month, Insights against the usual without
stretching rent, and asking the bank for a balance. Sample data only, 411 dp wide, Warm ink look.

Writes canvas files V6-*.dc.html into the folder given as the first argument (default: ./project).
"""
import os, sys
here = os.path.dirname(os.path.abspath(__file__))
for v in ("v3", "v4", "v5"):
    sys.path.insert(0, os.path.join(here, "..", "..", v, "tools"))
import gen_v3 as v3
from gen_v3 import (ic, tile, ctile, money, hero, iconbtn, topbar, card, caption, rows, amt, btn, page, seg,
                    SURF, SURF2, LINE, TXT, MUTED, SUB, SAFF, SAGE, BLUE)
from gen_v4 import head
from gen_v5 import bars, hbars, picked_line, note

v3.P.setdefault("refresh", '<path d="M20 11a8 8 0 1 0-2.4 5.7"/><path d="M20 4v7h-7"/>')

SCREENS = {}
def screen(path, title, h):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

TRAVEL = "#7FA7F5"

@screen("V6-Category-month.dc.html", "Travel opened from November in Month by month; tapping July lists July's spends and its total matches the bar", 1100)
def category_month():
    vals = [2140, 13620, 1880, 3410, 0, 2760]
    months = ["Jun", "Jul", "Aug", "Sep", "Oct", "Nov"]
    c = card(f'<div style="display: flex; align-items: center; gap: 12px">{ctile("Travel", 40)}<div style="flex: 1"><div style="font-size: 13px; color: {SUB}">July 2026</div>{hero("₹13,620", 28)}</div>'
             f'<div style="text-align: right"><div style="font-size: 12px; color: {MUTED}">Average</div>{money("₹3,968", 14)}</div></div>'
             + bars(vals, months, picked=1, colour=TRAVEL)
             + picked_line("Showing July 2026 only", "₹13,620"), 16, 12)
    tabs = seg(["Spends", "Payees", "Tags"], "Spends", small=True)
    count = f'<div style="display: flex"><span style="flex: 1; font-size: 13px; color: {SUB}">3 spends</span><span style="font-size: 12px; color: {MUTED}">newest first</span></div>'
    tx = card(rows([
        (ctile("Travel"), "IRCTC", "26 Jul · ICICI Card 9021", amt("−₹4,380")),
        (ctile("Travel"), "Sample Airline", "18 Jul · Everyday card", amt("−₹8,640")),
        (ctile("Travel"), "Uber", "4 Jul · Everyday card", amt("−₹600")),
    ]), 4, 0, "padding: 2px 16px")
    body = topbar("Travel", None, iconbtn("pencil", "Edit category", "#"), back="#") + c + tabs + count + tx
    return page("Travel", body, 1100, navtab="Spends", fab_on=True)

@screen("V6-Insights-usual.dc.html", "Insights on the 13th: day-to-day spends held against the usual by the 13th; rent and subscriptions count once", 1240)
def insights_usual():
    right = iconbtn("cal", "Change period", "#") + iconbtn("eye", "Hide amounts", "#")
    pace_bar = (f'<div style="position: relative; height: 12px; border-radius: 6px; background: {LINE}">'
                f'<div style="position: absolute; left: 0; top: 0; bottom: 0; width: 86%; border-radius: 6px; background: {SAFF}"></div>'
                f'<div style="position: absolute; left: 76%; top: -4px; bottom: -4px; width: 2px; background: {TXT}"></div></div>')
    pace = card(head("This month's budget") + pace_bar
                + f'<div style="font-size: 14px">₹30,140 spent by the 13th. With rent paid, ₹26,580 would be on pace.</div>'
                + note("Day 13 of 31. Going by your usual months, it ends near ₹38,900."), 16, 12)
    trends = card(head("December against the usual month")
                  + hbars([("Rent", 22000, "About the usual ₹22,000"),
                           ("Food", 4820, "Up 24% on the usual ₹3,890 by the 13th"),
                           ("Groceries", 1960, "About the usual ₹2,010 by the 13th"),
                           ("Gym", 0, "Not paid yet · usually ₹1,500")], colour=SAFF)
                  + note("Usual is the average of the 3 months before, up to the same day for day-to-day spends. Rent, bills and subscriptions count once. Tap a category to see its spends."), 16, 12)
    body = topbar("Insights", "This month", right) + pace + trends
    return page("Insights", body, 1240, navtab="Insights", fab_on=False)

def bank_row(name, sub, bal, colour, ask=True):
    b = (f'<span aria-label="Ask for the balance" style="width: 40px; height: 40px; border-radius: 20px; background: {SURF2}; display: flex; align-items: center; justify-content: center">{ic("refresh", SUB, 18)}</span>'
         if ask else "")
    return (tile("bank", colour), name, sub, f'<span style="display: flex; align-items: center; gap: 10px">{money(bal, 15)}{b}</span>')

def wealth_body():
    nw = card(f'<div style="font-size: 13px; color: {SUB}">Net worth</div>{hero("₹4,86,240", 32)}', 16, 6)
    banks = card(rows([
        bank_row("Salary account", "HDFC 2207 · from SMS today", "₹2,31,500", "#5B8DEF"),
        bank_row("Rent account", "Kotak 1188 · 2 days ago", "₹1,20,000", "#E2574C"),
        bank_row("SBI 6630", "No balance yet", "—", "#2C6BED"),
        bank_row("Union 5120", "No balance yet", "—", "#E0A030"),
        (tile("card", SAFF), "Everyday card", "HDFC 4417 · card", money("₹18,240", 15)),
    ]), 4, 0, "padding: 2px 16px")
    return topbar("Wealth", None, iconbtn("eye", "Hide amounts", "#")) + nw + caption("Bank accounts and cards") + banks + note("The round button asks the bank for the balance. Cards don't have one.")

@screen("V6-Wealth-ask.dc.html", "Wealth: each savings account has a button that asks the bank for the balance; cards don't", 980)
def wealth_ask():
    return page("Wealth", wealth_body(), 980, navtab="Wealth", fab_on=True)

def sheet(inner, top):
    return (f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.6)"></div>'
            f'<div style="position: absolute; left: 0; right: 0; bottom: 0; top: {top}px; background: {SURF2}; border-radius: 24px 24px 0 0; padding: 12px 20px 24px; display: flex; flex-direction: column; gap: 12px">'
            f'<div style="align-self: center; width: 36px; height: 4px; border-radius: 2px; background: {LINE}"></div>{inner}</div>')

@screen("V6-Ask-SBI.dc.html", "Ask SBI for the balance: Messages opens with BAL to SBI's number; tap Send there and the reply updates the balance", 980)
def ask_sbi():
    inner = (f'<div style="display: flex; align-items: center; gap: 12px">{tile("bank", "#2C6BED", 40)}<div style="font-size: 18px; font-weight: 600">Ask SBI for the balance</div></div>'
             f'<div style="font-size: 15px">Opens Messages with "BAL" to +919223766666. Tap Send there.</div>'
             + note("Register once by sending REG and your account number to 07208933148.")
             + f'<div style="font-size: 13px; color: {SUB}">Use the SIM that is registered with SBI. When the reply comes, this balance updates by itself. Number from sbi.bank.in.</div>'
             + f'<div style="display: flex; gap: 10px">{btn("Use another number", kind="ghost")}{btn("Open Messages")}</div>')
    return page("Wealth", wealth_body(), 980, navtab="Wealth", overlay=sheet(inner, 520))

@screen("V6-Ask-setup.dc.html", "Union Bank: its own site gives no balance number, so nothing is made up; type it once and it is kept for this account", 980)
def ask_setup():
    def field(label, value):
        return (f'<div style="height: 52px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; display: flex; align-items: center; padding: 0 16px; font-size: 16px; color: {TXT if value else MUTED}">{value or label}</div>')
    inner = (f'<div style="display: flex; align-items: center; gap: 12px">{tile("bank", "#E0A030", 40)}<div style="font-size: 18px; font-weight: 600">Ask Union for the balance</div></div>'
             + f'<div style="font-size: 13px; color: {SUB}">I couldn\'t find Union\'s balance number on its own website, so it isn\'t filled in. Type it once from Union\'s site or its welcome SMS, and it\'s kept for this account.</div>'
             + seg(["Send an SMS", "Call"], "Send an SMS", small=True) + field("Number", "") + field("Message, e.g. BAL", "")
             + f'<div style="display: flex">{btn("Save")}</div>')
    return page("Wealth", wealth_body(), 980, navtab="Wealth", overlay=sheet(inner, 470))

ORDER = ["V6-Category-month", "V6-Insights-usual", "V6-Wealth-ask", "V6-Ask-SBI", "V6-Ask-setup"]

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "project")
    os.makedirs(out, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        open(os.path.join(out, path), "w").write(fn())
    print(len(SCREENS), "screens")

if __name__ == "__main__":
    main()
