#!/usr/bin/env python3
"""Round 2 screens for Track-it, Warm ink look. Sample data only."""
import os, json

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "project")
BG, SURF, SURF2, LINE = "#12100E", "#1C1916", "#24201C", "#342E28"
TXT, MUTED, SUB = "#F3EDE3", "#998F82", "#BDB3A5"
SAFF, SAGE = "#F2A93B", "#9ED6B0"
SERIF = "font-family: Fraunces, Georgia, serif; font-variant-numeric: tabular-nums lining-nums; letter-spacing: -0.01em"

P = {  # stroke icon paths, 24x24
 "food": '<path d="M7 3v8a2 2 0 0 0 2 2v8M11 3v6a2 2 0 0 1-2 2M7 3v6"/><path d="M17 3c-1.7 0-3 2-3 5s1.3 4 3 4v9"/>',
 "cart": '<circle cx="9" cy="20" r="1.4"/><circle cx="18" cy="20" r="1.4"/><path d="M3 4h2l2.4 11h11l2-8H6.2"/>',
 "home": '<path d="M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
 "bolt": '<path d="M13 2 4 14h7l-1 8 9-12h-7z"/>',
 "repeat": '<path d="M17 2l4 4-4 4"/><path d="M3 11v-1a4 4 0 0 1 4-4h14M7 22l-4-4 4-4"/><path d="M21 13v1a4 4 0 0 1-4 4H3"/>',
 "spark": '<path d="M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z"/><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"/>',
 "car": '<path d="M5 17h14M5 17v2M19 17v2M4 13l2-6h12l2 6v4H4z"/><circle cx="8" cy="14.5" r=".8"/><circle cx="16" cy="14.5" r=".8"/>',
 "bag": '<path d="M5 8h14l-1 13H6z"/><path d="M9 8V6a3 3 0 0 1 6 0v2"/>',
 "heart": '<path d="M20.8 6.6a5 5 0 0 0-8.8-2.4 5 5 0 0 0-8.8 2.4C2.6 11.4 12 20 12 20s9.4-8.6 8.8-13.4z"/>',
 "film": '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"/>',
 "dots": '<circle cx="5" cy="12" r="1.3"/><circle cx="12" cy="12" r="1.3"/><circle cx="19" cy="12" r="1.3"/>',
 "brief": '<rect x="3" y="7" width="18" height="13" rx="2"/><path d="M9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2M3 13h18"/>',
 "plane": '<path d="M10.5 13.5 3 11l1.5-1.5 7 1L16 6c1-1 3-1.5 3.5-1s0 2.5-1 3.5l-4.5 4.5 1 7L13.5 21 11 13.5"/>',
 "trend": '<path d="M3 17l6-6 4 4 8-8"/><path d="M15 7h6v6"/>',
 "bank": '<path d="M3 10h18L12 4z"/><path d="M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18"/>',
 "card": '<rect x="2.5" y="5" width="19" height="14" rx="2"/><path d="M2.5 10h19M6 15h4"/>',
 "wallet": '<path d="M4 7h15a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h12"/><circle cx="16.5" cy="13.5" r="1.2"/>',
 "cash": '<rect x="2.5" y="6" width="19" height="12" rx="2"/><circle cx="12" cy="12" r="2.6"/><path d="M6 9.5v5M18 9.5v5"/>',
 "cal": '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
 "eye": '<path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
 "eyeoff": '<path d="M3 3l18 18"/><path d="M10.6 5.1A10 10 0 0 1 12 5c6.4 0 10 7 10 7a17 17 0 0 1-3.2 4M6.6 6.6C3.8 8.4 2 12 2 12s3.6 7 10 7a9.6 9.6 0 0 0 5.4-1.6"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
 "search": '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
 "plus": '<path d="M12 5v14M5 12h14"/>',
 "chev": '<path d="m9 6 6 6-6 6"/>',
 "chevd": '<path d="m6 9 6 6 6-6"/>',
 "back": '<path d="m15 6-6 6 6 6"/>',
 "check": '<path d="M5 12l5 5 9-10"/>',
 "x": '<path d="M6 6l12 12M18 6 6 18"/>',
 "swap": '<path d="M7 4 3 8l4 4M3 8h14M17 20l4-4-4-4M21 16H7"/>',
 "msg": '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>',
 "merge": '<path d="M6 3v6a6 6 0 0 0 6 6h6M15 12l3 3-3 3M6 21v-4"/>',
 "bulb": '<path d="M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.8.8 1 1.5 1 2.5h6c0-1 .2-1.7 1-2.5A6 6 0 0 0 12 3z"/>',
 "pie": '<path d="M21 12A9 9 0 1 1 12 3v9z"/><path d="M15 3.5A9 9 0 0 1 20.5 9H15z"/>',
 "shield": '<path d="M12 3 4 6v6c0 5 3.5 8 8 9 4.5-1 8-4 8-9V6z"/>',
 "fuel": '<path d="M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h12M4 10h10M14 8l3 3v6a1.5 1.5 0 0 0 3 0V9l-3-3"/>',
 "gift": '<rect x="3" y="8" width="18" height="5"/><path d="M5 13v8h14v-8M12 8v13M12 8C10 4 7 4 7 6s3 2 5 2c2 0 5 0 5-2s-3-2-5 2"/>',
 "book": '<path d="M4 4h6a2 2 0 0 1 2 2v14a2 2 0 0 0-2-2H4zM20 4h-6a2 2 0 0 0-2 2v14a2 2 0 0 1 2-2h6z"/>',
 "gold": '<path d="M3 18h8l-1.5-5h-5zM13 18h8l-1.5-5h-5zM8 11h8l-1.5-5h-5z"/>',
 "lock": '<rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>',
 "info": '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5v.5"/>',
 "tag": '<path d="M3 12V4a1 1 0 0 1 1-1h8l9 9-9 9z"/><circle cx="8" cy="8" r="1.4"/>',
 "settings": '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M4.9 19.1 7 17M17 7l2.1-2.1"/>',
}

def ic(name, color="currentColor", size=20, sw=1.8):
    return (f'<svg aria-hidden="true" width="{size}" height="{size}" viewBox="0 0 24 24" fill="none" stroke="{color}" '
            f'stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round" style="flex-shrink: 0">{P[name]}</svg>')

# Categories: name -> (icon, colour)
CAT = {
 "Food": ("food", "#FF9F6B"), "Groceries": ("cart", "#B9E66A"), "Rent": ("home", "#E8C07A"),
 "Bills": ("bolt", "#FFD166"), "Subscriptions": ("repeat", "#7AA7FF"), "AI tools": ("spark", "#B49CFF"),
 "Transport": ("car", "#5FD4C8"), "Shopping": ("bag", "#F08BC0"), "Health": ("heart", "#FF8A8A"),
 "Entertainment": ("film", "#C59BFF"), "Travel": ("plane", "#6FC3FF"), "Fuel": ("fuel", "#E0A060"),
 "Gifts": ("gift", "#F7A1C4"), "Education": ("book", "#8FD1A6"), "Miscellaneous": ("dots", "#A89F92"),
 "Salary": ("brief", "#9ED6B0"),
}

def cat_tile(name, size=40, radius=12):
    i, c = CAT[name]
    return (f'<span aria-hidden="true" style="width: {size}px; height: {size}px; border-radius: {radius}px; background: {c}22; '
            f'display: flex; align-items: center; justify-content: center; flex-shrink: 0">{ic(i, c, int(size*0.5))}</span>')

def bank_tile(letter, colour, size=40, icon=None):
    inner = ic(icon, colour, int(size*0.5)) if icon else f'<span style="color: {colour}; font-weight: 700; font-size: {int(size*0.38)}px">{letter}</span>'
    return (f'<span aria-hidden="true" style="width: {size}px; height: {size}px; border-radius: {size//2}px; background: {colour}22; '
            f'display: flex; align-items: center; justify-content: center; flex-shrink: 0">{inner}</span>')

def money(s, size=15, weight=500, color=TXT):
    return f'<span style="{SERIF}; font-size: {size}px; font-weight: {weight}; color: {color}; white-space: nowrap">{s}</span>'

def iconbtn(name, label, href=None, color=TXT, bg=SURF):
    st = (f'width: 44px; height: 44px; box-sizing: border-box; border-radius: 22px; background: {bg}; border: none; '
          f'display: flex; align-items: center; justify-content: center; color: {color}; padding: 0')
    if href:
        return f'<a href="{href}" aria-label="{label}" style="{st}">{ic(name, color)}</a>'
    return f'<button type="button" aria-label="{label}" style="{st}">{ic(name, color)}</button>'

def header(title, sub=None, right="", back=None):
    b = iconbtn("back", "Back", back) if back else ""
    s = f'<div style="font-size: 13px; color: {MUTED}">{sub}</div>' if sub else ""
    return (f'<div style="display: flex; align-items: center; gap: 8px; min-height: 44px">{b}<div style="flex: 1; min-width: 0">{s}'
            f'<h1 style="margin: 0; {SERIF}; font-size: 22px; font-weight: 600">{title}</h1></div>'
            f'<div style="display: flex; gap: 8px">{right}</div></div>')

def card(inner, pad=16, gap=10, extra=""):
    return f'<div style="background: {SURF}; border-radius: 18px; padding: {pad}px; display: flex; flex-direction: column; gap: {gap}px; {extra}">{inner}</div>'

def label(t, right=""):
    return (f'<div style="display: flex; justify-content: space-between; align-items: center; min-height: 24px">'
            f'<span style="font-size: 13px; color: {MUTED}; font-weight: 500">{t}</span>{right}</div>')

def section_title(t, right=""):
    return (f'<div style="display: flex; justify-content: space-between; align-items: center; min-height: 28px">'
            f'<h2 style="margin: 0; font-size: 16px; font-weight: 600">{t}</h2>{right}</div>')

def chip(t, on=False, colour=None, href=None, icon=None):
    if on:
        st = f'background: {TXT}; color: {BG}; border: 1px solid {TXT}'
    else:
        st = f'background: transparent; color: {TXT}; border: 1px solid {LINE}'
    dot = f'<span style="width: 8px; height: 8px; border-radius: 4px; background: {colour}"></span>' if colour else ""
    i = ic(icon, BG if on else MUTED, 16) if icon else ""
    base = f'display: inline-flex; align-items: center; gap: 6px; height: 36px; padding: 0 12px; border-radius: 18px; font-size: 13px; font-weight: 500; white-space: nowrap; flex-shrink: 0; {st}'
    if href:
        return f'<a href="{href}" style="{base}">{i}{dot}{t}</a>'
    return f'<button type="button" aria-pressed="{"true" if on else "false"}" style="{base}">{i}{dot}{t}</button>'

def ring(pct, size=132, stroke=12, colour=SAFF, centre="", track=LINE):
    r = (size - stroke) / 2
    c = 2 * 3.14159 * r
    on = c * pct / 100
    return (f'<div style="position: relative; width: {size}px; height: {size}px; flex-shrink: 0">'
            f'<svg role="img" aria-label="{pct}% of budget spent" width="{size}" height="{size}" viewBox="0 0 {size} {size}">'
            f'<circle cx="{size/2}" cy="{size/2}" r="{r:.1f}" fill="none" stroke="{track}" stroke-width="{stroke}"/>'
            f'<circle cx="{size/2}" cy="{size/2}" r="{r:.1f}" fill="none" stroke="{colour}" stroke-width="{stroke}" stroke-linecap="round" '
            f'stroke-dasharray="{on:.1f} {c:.1f}" transform="rotate(-90 {size/2} {size/2})"/></svg>'
            f'<div style="position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center">{centre}</div></div>')

def stat(lbl, val, colour=TXT, size=18):
    return (f'<div style="display: flex; flex-direction: column; gap: 2px"><span style="font-size: 12px; color: {MUTED}">{lbl}</span>'
            f'{money(val, size, 600, colour)}</div>')

def bar(pct, colour, h=6):
    return (f'<div style="height: {h}px; border-radius: {h/2}px; background: {LINE}; overflow: hidden">'
            f'<div style="width: {pct}%; height: 100%; border-radius: {h/2}px; background: {colour}"></div></div>')

def row(left, title, sub, right, href=None, minh=56):
    inner = (f'{left}<div style="flex: 1; min-width: 0"><div style="font-weight: 500; font-size: 15px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{title}</div>'
             f'<div style="font-size: 12px; color: {MUTED}; margin-top: 1px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{sub}</div></div>{right}')
    st = f'display: flex; align-items: center; gap: 12px; min-height: {minh}px'
    return f'<a href="{href}" style="{st}">{inner}</a>' if href else f'<div style="{st}">{inner}</div>'

def btn(t, primary=True, href=None, icon=None, flex="1"):
    if primary:
        st = f'background: {SAGE}; color: #10201A; border: 0'
    else:
        st = f'background: transparent; color: {TXT}; border: 1px solid {LINE}'
    i = ic(icon, "#10201A" if primary else TXT, 18, 2.2) if icon else ""
    base = f'flex: {flex}; min-height: 48px; border-radius: 14px; font-size: 15px; font-weight: 600; display: flex; align-items: center; justify-content: center; gap: 8px; padding: 0 16px; box-sizing: border-box; {st}'
    if href:
        return f'<a href="{href}" style="{base}">{i}{t}</a>'
    return f'<button type="button" style="{base}">{i}{t}</button>'

NAV = [("Home", "home", "V2-Home.dc.html"), ("Spends", "repeat", "V2-Spends.dc.html"),
       ("Wealth", "trend", "V2-Wealth.dc.html"), ("Insights", "pie", "V2-Insights.dc.html")]
NAVICON = {"Home": "home", "Spends": None, "Wealth": "trend", "Insights": "pie"}
SPENDS_ICON = '<path d="M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2z"/><path d="M9 8h6M9 12h6"/>'

def nav(active):
    items = []
    for name, _, href in NAV:
        on = name == active
        col = SAGE if on else MUTED
        if name == "Spends":
            svg = f'<svg aria-hidden="true" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="{col}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">{SPENDS_ICON}</svg>'
        else:
            svg = ic(NAVICON[name], col, 22)
        cur = ' aria-current="page"' if on else ""
        items.append(f'<a href="{href}"{cur} style="flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 3px; min-height: 56px; color: {col}; font-size: 11px; font-weight: {600 if on else 500}">{svg}<span>{name}</span></a>')
    return (f'<nav aria-label="Main" style="position: absolute; left: 0; right: 0; bottom: 0; height: 78px; box-sizing: border-box; padding: 4px 8px 12px; '
            f'display: flex; background: #151310; border-top: 1px solid {LINE}">{"".join(items)}</nav>')

def page(title, body, h=844, navtab=None, footer="", gap=12, scroll=False):
    padb = 92 if navtab else (96 if footer else 24)
    n = nav(navtab) if navtab else ""
    f = (f'<div style="position: absolute; left: 0; right: 0; bottom: 0; box-sizing: border-box; padding: 12px 20px 20px; background: {BG}; '
         f'border-top: 1px solid {LINE}; display: flex; gap: 10px">{footer}</div>') if footer else ""
    return f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{title}</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Instrument+Sans:wght@400;500;600;700&amp;family=Fraunces:opsz,wght@9..144,500;9..144,600&amp;display=swap" rel="stylesheet">
<style>
body{{margin:0;background:{BG}}}
a{{color:inherit;text-decoration:none}}a:hover{{color:inherit}}
button,input{{font-family:inherit}}
input::placeholder{{color:{MUTED}}}
</style>
</helmet>
<div style="width: 390px; height: {h}px; position: relative; overflow: hidden; background: {BG}; color: {TXT}; font-family: 'Instrument Sans', system-ui, sans-serif; font-size: 14px; line-height: 1.4; box-sizing: border-box">
<div style="height: 100%; box-sizing: border-box; padding: 16px 20px {padb}px; display: flex; flex-direction: column; gap: {gap}px">{body}</div>{f}{n}
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":390,"height":{h}}}}}'>
class Component extends DCLogic {{
  renderVals() {{
    return {{}};
  }}
}}
</script>
</body>
</html>
'''

SCREENS = {}
def screen(path, title, h=844):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

# ---------------------------------------------------------------- 1 Setup banks
@screen("V2-Setup-banks.dc.html", "Bank SMS: known banks only", 900)
def setup_banks():
    banks = [("HDFC Bank", "HDFCBK", "H", "#7AA7FF", "Savings, card"), ("ICICI Bank", "ICICIT", "I", "#FF9F6B", "Card"),
             ("State Bank of India", "SBIUPI · SBIINB", "S", "#6FC3FF", "Savings, card"), ("Kotak Bank", "KOTAKB", "K", "#FF8A8A", "Savings"),
             ("Paytm Payments Bank", "PAYTMB", "P", "#5FD4C8", "Wallet")]
    rows = ""
    for name, hdr, l, c, kinds in banks:
        sw = (f'<span role="switch" aria-checked="true" aria-label="Read {name}" style="width: 46px; height: 28px; border-radius: 14px; background: {SAGE}; position: relative; flex-shrink: 0">'
              f'<span style="position: absolute; right: 3px; top: 3px; width: 22px; height: 22px; border-radius: 11px; background: #10201A"></span></span>')
        rows += row(bank_tile(l, c), name, f"{kinds} · {hdr}", sw)
    other = ""
    for hdr in ["AD-XYZBRK", "JM-TELCOX", "VM-FOODAP"]:
        sw = (f'<span role="switch" aria-checked="false" aria-label="Read {hdr}" style="width: 46px; height: 28px; border-radius: 14px; background: {LINE}; position: relative; flex-shrink: 0">'
              f'<span style="position: absolute; left: 3px; top: 3px; width: 22px; height: 22px; border-radius: 11px; background: {MUTED}"></span></span>')
        other += row(bank_tile("?", MUTED, 36), hdr, "Not a bank · 12 messages", sw, minh=48)
    body = (f'<div style="font-size: 13px; color: {MUTED}">Step 1 of 3</div>'
            f'<h1 style="margin: 0; {SERIF}; font-size: 26px; font-weight: 600">Which banks should I read?</h1>'
            f'<p style="margin: 0; color: {SUB}">I found these banks in your SMS. Only real banks, cards and wallets are listed.</p>'
            + card(rows, 12, 2) +
            card(f'<div style="display: flex; align-items: center; gap: 8px">{ic("info", MUTED, 18)}<span style="flex: 1; font-weight: 500">Other senders</span><span style="font-size: 12px; color: {MUTED}">Off</span>{ic("chevd", MUTED, 18)}</div>'
                 f'<div style="font-size: 12px; color: {MUTED}">Brokers, telecoms and apps that mention money. They stay off unless you turn one on.</div>' + other, 12, 4))
    return page("Bank SMS", body, 900, footer=btn("Continue", href="V2-Import-map.dc.html"))

# ---------------------------------------------------------------- 2 Import mapping
@screen("V2-Import-map.dc.html", "Axio import: match categories and accounts", 1060)
def import_map():
    cats = [("FOOD &amp; DRINKS", "Food", True, "312 rows"), ("SUBSCRIPTION", "Subscriptions", True, "48 rows"),
            ("CHATGPT", "AI tools", False, "9 rows"), ("HOUSE RENT", "Rent", True, "14 rows"), ("OTHERS", "Miscellaneous", True, "21 rows")]
    rows = ""
    for axio, ours, merge, n in cats:
        seg_m = f'background: {TXT}; color: {BG}' if merge else f'color: {MUTED}'
        seg_n = f'background: {TXT}; color: {BG}' if not merge else f'color: {MUTED}'
        rows += (f'<div style="display: flex; flex-direction: column; gap: 8px; padding: 10px 0; border-bottom: 1px solid {LINE}">'
                 f'<div style="display: flex; justify-content: space-between; font-size: 12px; color: {MUTED}"><span style="font-family: ui-monospace, Menlo, monospace">{axio}</span><span>{n}</span></div>'
                 f'<div style="display: flex; align-items: center; gap: 10px">{cat_tile(ours, 36, 10)}'
                 f'<div style="flex: 1; min-width: 0"><div style="font-weight: 500">{ours}</div><div style="font-size: 12px; color: {MUTED}">{"Merge into existing" if merge else "Create new category"}</div></div>'
                 f'<div role="group" aria-label="Merge or create" style="display: flex; border: 1px solid {LINE}; border-radius: 10px; overflow: hidden; font-size: 12px; font-weight: 600">'
                 f'<button type="button" style="border: 0; padding: 8px 10px; min-height: 36px; {seg_m}">Merge</button><button type="button" style="border: 0; padding: 8px 10px; min-height: 36px; {seg_n}">New</button></div></div></div>')
    accts = [("HDFC credit 4417", "HDFC Card 4417", "Same card from SMS", SAGE), ("SBI credit XX30", "SBI Card 6630?", "2 cards fit, tap to pick", SAFF),
             ("CASH Spends", "Cash wallet", "Cash spends go here", SAGE)]
    arows = ""
    for a, b, note, col in accts:
        arows += (f'<div style="display: flex; align-items: center; gap: 10px; min-height: 52px"><div style="flex: 1; min-width: 0">'
                  f'<div style="font-size: 12px; color: {MUTED}; font-family: ui-monospace, Menlo, monospace">{a}</div>'
                  f'<div style="display: flex; align-items: center; gap: 6px; font-weight: 500">{ic("chev", MUTED, 14)}{b}</div></div>'
                  f'<span style="font-size: 12px; color: {col}; text-align: right; max-width: 120px">{note}</span></div>')
    body = (f'<div style="font-size: 13px; color: {MUTED}">Step 2 of 3 · Axio import</div>'
            f'<h1 style="margin: 0; {SERIF}; font-size: 24px; font-weight: 600">Match before saving</h1>'
            f'<p style="margin: 0; color: {SUB}">1,185 rows. Nothing is saved until you tap Import.</p>'
            + card(section_title("Categories", f'<span style="font-size: 12px; color: {MUTED}">5 to check</span>') + rows, 14, 0)
            + card(section_title("Accounts", f'<span style="font-size: 12px; color: {MUTED}">matched to your SMS</span>') + arows, 14, 2)
            + card(f'<div style="display: flex; gap: 8px; align-items: center">{ic("trend", SAGE, 18)}<span style="font-weight: 500">Income found by category</span></div>'
                   f'<div style="font-size: 12px; color: {MUTED}">Salary, refunds and returns count as money in, even though the file marks them "No".</div>', 14, 6))
    return page("Axio import", body, 1060, footer=btn("Back", False, flex="0 0 96px") + btn("Import 1,185 rows", href="V2-Home.dc.html"))

# ---------------------------------------------------------------- 3 Home
def eye_btn(hidden, href):
    return iconbtn("eyeoff" if hidden else "eye", "Show amounts" if hidden else "Hide amounts", href)

def budget_card(hidden=False):
    if hidden:
        centre = f'{money("62%", 26, 600)}<span style="font-size: 12px; color: {MUTED}">spent</span>'
        stats = stat("Left", "38%", SAGE) + stat("Per day", "1.9%") + stat("Days left", "19")
    else:
        centre = f'{money("₹21,640", 22, 600)}<span style="font-size: 12px; color: {MUTED}">of ₹35,000</span>'
        stats = stat("Left", "₹13,360", SAGE) + stat("Per day", "₹703") + stat("Days left", "19")
    return card(label("December budget", f'<a href="V2-Spends.dc.html" style="font-size: 13px; color: {SAGE}; font-weight: 500; padding: 8px 0">Details</a>')
                + f'<div style="display: flex; align-items: center; gap: 18px">{ring(62, 128, 12, SAFF, centre)}'
                f'<div style="display: flex; flex-direction: column; gap: 10px">{stats}</div></div>', 16, 8)

def mini_list(title, items, hidden, href="#"):
    rows = ""
    for name, sub, amt in items:
        rows += row(cat_tile(name[0], 36, 10) if False else cat_tile(name[1], 36, 10), name[0], sub,
                    money("••••" if hidden else amt, 14, 500), minh=48)
    tot = sum(int(a.replace("₹", "").replace(",", "")) for _, _, a in items)
    return card(label(title, f'<span style="{SERIF}; font-size: 13px; color: {SUB}">{"••••" if hidden else "₹{:,}".format(tot)} / month</span>') + rows, 14, 2)

@screen("V2-Home.dc.html", "Home", 1180)
def home(hidden=False):
    right = eye_btn(hidden, "V2-Home-hidden.dc.html" if not hidden else "V2-Home.dc.html") + iconbtn("plus", "Add an expense", "V2-Add.dc.html")
    nw = card(f'<div style="display: flex; justify-content: space-between; align-items: center"><span style="font-size: 13px; color: {MUTED}">Net worth</span>{ic("chev", MUTED, 18)}</div>'
              + (f'<div style="display: flex; align-items: baseline; gap: 8px">{money("+4.1%", 28, 600, SAGE)}<span style="font-size: 13px; color: {MUTED}">in 6 months</span></div>' if hidden else
                 f'<div style="display: flex; align-items: baseline; gap: 10px">{money("₹8,46,210", 28, 600)}<span style="font-size: 13px; color: {SAGE}">+₹33,400 in 6 months</span></div>')
              + f'<div style="font-size: 12px; color: {MUTED}">4 accounts, cash and 3 investments</div>', 16, 6, "")
    nw = nw.replace('<div style="background', '<a href="V2-Networth.dc.html" style="display: block; text-decoration: none"><div style="background', 1) + "</a>"
    sms = (f'<a href="V2-Review.dc.html" style="display: flex; align-items: center; gap: 12px; padding: 12px 14px; border-radius: 18px; background: rgba(158,214,176,0.13); min-height: 48px; box-sizing: border-box">'
           f'{ic("msg", SAGE)}<span style="flex: 1; font-weight: 500">3 new from SMS to check</span>{ic("chev", SAGE, 18)}</a>')
    subs = [(("Netflix", "Subscriptions"), "Next 14 Dec · HDFC Card", "₹499"), (("ChatGPT", "AI tools"), "Next 20 Dec · ICICI Card", "₹1,999"),
            (("Spotify", "Subscriptions"), "Next 2 Jan · HDFC Card", "₹119")]
    inv = [(("Index fund SIP", "Salary"), "Next 5 Jan · SBI 6630", "₹10,000"), (("Gold SIP", "Gifts"), "Next 10 Jan · SBI 6630", "₹2,000")]
    rep = [(("Rent", "Rent"), "Next 1 Jan · Kotak 1188", "₹22,000"), (("Electricity", "Bills"), "Around 18 Dec · HDFC Card", "₹1,400")]
    inv_l = mini_list("Monthly investments", inv, hidden).replace(cat_tile("Salary", 36, 10), bank_tile("", SAGE, 36, "trend")).replace(cat_tile("Gifts", 36, 10), bank_tile("", "#E8C07A", 36, "gold"))
    body = (header("Good evening", "Friday, 12 Dec", right) + nw + budget_card(hidden) + sms
            + mini_list("Subscriptions", subs, hidden) + inv_l + mini_list("Other repeating spends", rep, hidden))
    return page("Home", body, 1180, navtab="Home")

@screen("V2-Home-hidden.dc.html", "Home with amounts hidden", 1180)
def home_hidden():
    return home(True)

# ---------------------------------------------------------------- Hide sheet
@screen("V2-Hide-amounts.dc.html", "Hide amounts: what to hide")
def hide_sheet():
    opts = [("Wealth amounts", "Net worth and balances show only growth, like +4.1%", True),
            ("Spend amounts", "Budget and categories show percent, like 62% spent", True),
            ("Transaction amounts", "Each transaction's amount shows as dots", False)]
    rows = ""
    for t, d, on in opts:
        box = (f'<span style="width: 22px; height: 22px; border-radius: 6px; border: 2px solid {SAGE if on else LINE}; background: {SAGE if on else "transparent"}; display: flex; align-items: center; justify-content: center; flex-shrink: 0">'
               + (ic("check", "#10201A", 16, 3) if on else "") + '</span>')
        rows += (f'<label style="display: flex; align-items: center; gap: 12px; min-height: 60px; cursor: pointer">'
                 f'<input type="checkbox" {"checked" if on else ""} style="position: absolute; opacity: 0; width: 1px; height: 1px">{box}<span style="flex: 1"><span style="display: block; font-weight: 500; font-size: 15px">{t}</span><span style="display: block; font-size: 12px; color: {MUTED}">{d}</span></span></label>')
    dim = f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.55)"></div>'
    sheet = (f'<div style="position: absolute; left: 0; right: 0; bottom: 0; background: {SURF}; border-radius: 24px 24px 0 0; padding: 12px 20px 28px; display: flex; flex-direction: column; gap: 10px">'
             f'<div style="width: 40px; height: 4px; border-radius: 2px; background: {LINE}; align-self: center"></div>'
             f'<h1 style="margin: 0; {SERIF}; font-size: 22px; font-weight: 600">When the eye is closed, hide</h1>'
             f'<fieldset style="border: 0; margin: 0; padding: 0; display: flex; flex-direction: column"><legend style="position: absolute; left: -9999px">What to hide</legend>{rows}</fieldset>'
             f'<div style="font-size: 12px; color: {MUTED}">Tick any mix. With nothing ticked, closing the eye hides nothing. Tap the eye on Home, Spends or Wealth to switch.</div>'
             + f'<div style="display: flex">{btn("Done", href="V2-Home-hidden.dc.html")}</div></div>')
    bg = home(True)
    # take Home-hidden body and overlay
    return bg.replace("</div>\n</x-dc>", dim + sheet + "</div>\n</x-dc>", 1).replace("<title>Home</title>", "<title>Hide amounts</title>").replace('"height":1180', '"height":844').replace("height: 1180px", "height: 844px")

# ---------------------------------------------------------------- Add
@screen("V2-Add.dc.html", "Add an expense: decluttered")
def add():
    seg = "".join(
        f'<button type="button" aria-pressed="{"true" if t=="Expense" else "false"}" style="flex: 1; min-height: 40px; border: 0; border-radius: 10px; font-size: 14px; font-weight: 600; '
        f'{"background: " + TXT + "; color: " + BG if t=="Expense" else "background: transparent; color: " + MUTED}">{t}</button>'
        for t in ["Expense", "Income", "Transfer"])
    tiles = ""
    for n in ["Food", "Groceries", "Transport", "Shopping", "Bills", "AI tools"]:
        on = n == "Food"
        tiles += (f'<button type="button" aria-pressed="{"true" if on else "false"}" style="display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 10px 4px; border-radius: 14px; '
                  f'background: {"rgba(255,159,107,0.14)" if on else "transparent"}; border: 1px solid {CAT[n][1] if on else LINE}; color: {TXT}; font-size: 12px; font-weight: 500; min-height: 76px">'
                  f'{cat_tile(n, 34, 10)}{n}</button>')
    tiles += (f'<a href="V2-Category-picker.dc.html" style="display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 10px 4px; border-radius: 14px; border: 1px dashed {LINE}; font-size: 12px; font-weight: 500; color: {SUB}; min-height: 76px; box-sizing: border-box">'
              f'<span style="width: 34px; height: 34px; border-radius: 10px; background: {SURF2}; display: flex; align-items: center; justify-content: center">{ic("dots", SUB, 18)}</span>More</a>')
    field = lambda lbl, val, icon, req=False, colour=TXT: (
        f'<button type="button" style="display: flex; align-items: center; gap: 12px; min-height: 56px; padding: 0 14px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; color: {TXT}; text-align: left">'
        f'{icon}<span style="flex: 1; min-width: 0"><span style="display: block; font-size: 12px; color: {MUTED}">{lbl}{(' <span style="color: ' + SAFF + '">required</span>') if req else ""}</span>'
        f'<span style="display: block; font-size: 15px; font-weight: 500; color: {colour}">{val}</span></span>{ic("chevd", MUTED, 18)}</button>')
    paid = field("Paid from", "HDFC Card 4417", bank_tile("H", "#7AA7FF", 32), True)
    body = (header("Add", None, "", "V2-Home.dc.html")
            + f'<div role="group" aria-label="Type" style="display: flex; gap: 4px; padding: 4px; background: {SURF}; border-radius: 14px">{seg}</div>'
            + f'<label style="display: flex; align-items: baseline; justify-content: center; gap: 4px; padding: 6px 0"><span style="{SERIF}; font-size: 30px; color: {MUTED}">₹</span><span style="{SERIF}; font-size: 48px; font-weight: 600">450</span><span style="position: absolute; left: -9999px">Amount</span></label>'
            + f'<label style="display: flex; flex-direction: column; gap: 4px"><span style="font-size: 12px; color: {MUTED}">Payee</span><input value="Swiggy" style="min-height: 48px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; color: {TXT}; font-size: 15px; padding: 0 14px"></label>'
            + paid
            + label("Category", f'<span style="font-size: 12px; color: {MUTED}">most used</span>')
            + f'<div style="display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px">{tiles}</div>'
            + f'<button type="button" style="display: flex; align-items: center; gap: 10px; min-height: 48px; background: transparent; border: 0; color: {SUB}; padding: 0">{ic("plus", SUB, 18)}<span style="flex: 1; text-align: left; font-size: 14px">More details</span><span style="font-size: 12px; color: {MUTED}">tags, time, note, repeat</span></button>')
    return page("Add an expense", body, footer=btn("Save expense", href="V2-Spends.dc.html", icon="check"))

# ---------------------------------------------------------------- Category picker
@screen("V2-Category-picker.dc.html", "Pick a category")
def picker():
    names = [n for n in CAT if n != "Salary"]
    tiles = ""
    for n in names:
        on = n == "AI tools"
        tiles += (f'<button type="button" aria-pressed="{"true" if on else "false"}" style="display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 10px 2px; border-radius: 14px; '
                  f'background: {"rgba(180,156,255,0.14)" if on else "transparent"}; border: 1px solid {CAT[n][1] if on else "transparent"}; color: {TXT}; font-size: 12px; font-weight: 500; min-height: 80px">'
                  f'{cat_tile(n, 42, 13)}<span style="text-align: center; line-height: 1.2">{n}</span></button>')
    tiles += (f'<button type="button" style="display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 10px 2px; border-radius: 14px; background: transparent; border: 1px dashed {LINE}; color: {SUB}; font-size: 12px; font-weight: 500; min-height: 80px">'
              f'<span style="width: 42px; height: 42px; border-radius: 13px; background: {SURF2}; display: flex; align-items: center; justify-content: center">{ic("plus", SUB, 20)}</span>New</button>')
    sheet = (f'<div style="position: absolute; left: 0; right: 0; bottom: 0; top: 120px; background: {SURF}; border-radius: 24px 24px 0 0; padding: 12px 16px 24px; display: flex; flex-direction: column; gap: 12px">'
             f'<div style="width: 40px; height: 4px; border-radius: 2px; background: {LINE}; align-self: center"></div>'
             f'<div style="display: flex; align-items: center; justify-content: space-between"><h1 style="margin: 0; {SERIF}; font-size: 22px; font-weight: 600">Category</h1>{iconbtn("x", "Close", "V2-Add.dc.html", TXT, SURF2)}</div>'
             f'<label style="display: flex; align-items: center; gap: 10px; min-height: 44px; padding: 0 14px; border-radius: 12px; background: {BG}">{ic("search", MUTED, 18)}<input placeholder="Search categories" aria-label="Search categories" style="flex: 1; background: transparent; border: 0; color: {TXT}; font-size: 15px"></label>'
             f'<div style="display: grid; grid-template-columns: repeat(4, 1fr); gap: 6px">{tiles}</div></div>')
    body = f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.55)"></div>{sheet}'
    return page("Pick a category", body)

# ---------------------------------------------------------------- Review
@screen("V2-Review.dc.html", "Check new SMS: full message", 820)
def review():
    full = ("Rs.450.00 spent on HDFC Bank Card x4417 at SWIGGY BANGALORE on 12-12-26 at 13:42. Avl limit: Rs.1,12,300. "
            "Not you? Call 1800-XXX-XXXX to block the card.")
    tiles = ""
    for n in ["Food", "Groceries", "Shopping", "Transport"]:
        on = n == "Food"
        tiles += (f'<button type="button" aria-pressed="{"true" if on else "false"}" style="display: flex; align-items: center; gap: 6px; height: 40px; padding: 0 10px 0 4px; border-radius: 12px; '
                  f'border: 1px solid {CAT[n][1] if on else LINE}; background: {"rgba(255,159,107,0.14)" if on else "transparent"}; color: {TXT}; font-size: 13px; font-weight: 500; flex-shrink: 0">{cat_tile(n, 30, 9)}{n}</button>')
    tiles += f'<a href="V2-Category-picker.dc.html" style="display: flex; align-items: center; height: 40px; padding: 0 12px; border-radius: 12px; border: 1px dashed {LINE}; color: {SUB}; font-size: 13px; flex-shrink: 0">More</a>'
    c1 = card(row(cat_tile("Food"), "Swiggy", "HDFC Card 4417 · Today 1:42 PM", money("₹450", 17, 600))
              + f'<div style="background: {BG}; border-radius: 12px; padding: 10px 12px; display: flex; flex-direction: column; gap: 6px">'
                f'<div style="display: flex; justify-content: space-between; font-size: 11px; color: {MUTED}"><span>From HDFCBK · 1:42 PM</span><button type="button" style="background: transparent; border: 0; color: {SAGE}; font-size: 12px; font-weight: 600; padding: 4px 0; min-height: 28px">Show less</button></div>'
                f'<div style="font-family: ui-monospace, Menlo, monospace; font-size: 12px; line-height: 1.5; color: {SUB}">{full}</div></div>'
              + f'<div style="display: flex; flex-wrap: wrap; gap: 6px">{tiles}</div>'
              + f'<div style="display: flex; gap: 8px">{btn("Not a spend", False)}{btn("Confirm", icon="check")}</div>', 14, 10)
    c2 = card(row(cat_tile("Subscriptions"), "Netflix", "HDFC Card 4417 · Yesterday", money("₹499", 17, 600))
              + f'<div style="background: {BG}; border-radius: 12px; padding: 10px 12px; display: flex; gap: 8px; align-items: flex-start"><div style="flex: 1; font-family: ui-monospace, Menlo, monospace; font-size: 12px; line-height: 1.5; color: {SUB}; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden">Rs.499 debited from HDFC Bank Card x4417 for NETFLIX via e-mandate on 11-12-26. Ref 4417XXXX</div>'
                f'<button type="button" aria-label="Show full message" style="background: transparent; border: 0; color: {SAGE}; font-size: 12px; font-weight: 600; min-height: 32px; padding: 0">More</button></div>'
              + f'<div style="display: flex; gap: 8px">{btn("Repeats", False, icon="repeat")}{btn("Confirm", icon="check")}</div>', 14, 10)
    transfer = (f'<a href="V2-Transfer.dc.html" style="display: flex; align-items: center; gap: 12px; padding: 14px; border-radius: 18px; border: 1px solid {LINE}; min-height: 56px; box-sizing: border-box">'
                f'{bank_tile("", "#7AA7FF", 40, "swap")}<span style="flex: 1"><span style="display: block; font-weight: 500">Looks like a transfer</span><span style="display: block; font-size: 12px; color: {MUTED}">₹15,000 out of SBI 6630, into Kotak 1188</span></span>{ic("chev", MUTED, 18)}</a>')
    body = header("Check new SMS", "3 to go", "", "V2-Home.dc.html") + c1 + c2 + transfer
    return page("Check new SMS", body, 820)

# ---------------------------------------------------------------- Transfer
@screen("V2-Transfer.dc.html", "Is this a transfer?")
def transfer():
    def msg(bank, col, letter, acct, kind, amt, when, text, colour):
        return card(f'<div style="display: flex; align-items: center; gap: 10px">{bank_tile(letter, col, 36)}<div style="flex: 1"><div style="font-weight: 600">{bank} · {acct}</div><div style="font-size: 12px; color: {MUTED}">{when}</div></div>'
                    f'<div style="text-align: right">{money(amt, 17, 600, colour)}<div style="font-size: 11px; color: {MUTED}">{kind}</div></div></div>'
                    f'<div style="font-family: ui-monospace, Menlo, monospace; font-size: 12px; line-height: 1.5; color: {SUB}; background: {BG}; border-radius: 12px; padding: 10px 12px">{text}</div>', 14, 10)
    m1 = msg("SBI", "#6FC3FF", "S", "Savings 6630", "money out", "−₹15,000", "Today 9:14 AM · from SBIUPI",
             "Dear Customer, your A/c X6630 is debited by Rs.15,000.00 on 12Dec26 transfer to KOTAK X1188 Ref No 612345678901. -SBI", SAFF)
    m2 = msg("Kotak", "#FF8A8A", "K", "Savings 1188", "money in", "+₹15,000", "Today 9:15 AM · from KOTAKB",
             "Rs.15000.00 credited to your Kotak A/c X1188 on 12-12-26 from A/c XX6630 by UPI. UPI Ref 612345678901.", SAGE)
    link = (f'<div style="display: flex; align-items: center; justify-content: center; gap: 8px; font-size: 12px; color: {MUTED}">'
            f'{ic("swap", MUTED, 16)}Same amount, 1 minute apart, same reference number</div>')
    body = (header("Is this a transfer?", None, "", "V2-Review.dc.html")
            + f'<p style="margin: 0; color: {SUB}">These two messages look like money moving between your own accounts. A transfer is not counted as spending or income.</p>'
            + m1 + link + m2)
    return page("Transfer", body, footer=btn("No, keep separate", False) + btn("Yes, it's a transfer", href="V2-Spends.dc.html"))

# ---------------------------------------------------------------- Spends
def txn_row(cat, payee, sub, amt, hidden=False, href="V2-Drilldown.dc.html", colour=TXT):
    return row(cat_tile(cat), payee, sub, money("••" if hidden else amt, 15, 500, colour), href)

@screen("V2-Spends.dc.html", "Spends", 1000)
def spends():
    right = iconbtn("search", "Search", "V2-Search.dc.html") + iconbtn("cal", "Change period") + eye_btn(False, "V2-Home-hidden.dc.html")
    ringc = f'{money("₹21,640", 22, 600)}<span style="font-size: 12px; color: {MUTED}">spent</span>'
    top = card(f'<div style="display: flex; align-items: center; gap: 18px">{ring(62, 136, 13, SAFF, ringc)}'
               f'<div style="display: flex; flex-direction: column; gap: 10px">{stat("Left of ₹35,000", "₹13,360", SAGE)}{stat("Per day left", "₹703")}{stat("Came in", "₹1,12,000")}</div></div>', 16)
    chips = (chip("Categories", True) + chip("Tags") + chip("Accounts") + chip("Transfers"))
    cats = [("Rent", "₹22,000", 100, "Fixed"), ("Food", "₹6,420", 64, "of ₹10,000"), ("AI tools", "₹3,400", 85, "of ₹4,000"),
            ("Groceries", "₹4,100", 51, "of ₹8,000"), ("Transport", "₹1,880", 47, "of ₹4,000")]
    crow = ""
    for n, a, pct, of in cats:
        crow += (f'<a href="V2-Drilldown.dc.html" style="display: flex; align-items: center; gap: 12px; min-height: 56px">{cat_tile(n)}'
                 f'<div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 6px"><div style="display: flex; justify-content: space-between"><span style="font-weight: 500">{n}</span>{money(a, 15, 500)}</div>'
                 f'{bar(pct, CAT[n][1])}<span style="font-size: 11px; color: {MUTED}">{of}</span></div>{ic("chev", MUTED, 16)}</a>')
    recent = (txn_row("Food", "Swiggy", "HDFC Card 4417 · 1:42 PM", "₹450") + txn_row("Subscriptions", "Netflix", "HDFC Card 4417 · Yesterday", "₹499")
              + txn_row("Groceries", "Blinkit", "ICICI Card 9021 · Yesterday", "₹1,206"))
    body = (header("Spends", "December 2026", right) + top
            + f'<div style="display: flex; gap: 8px; overflow: hidden">{chips}</div>'
            + card(crow, 12, 2) + section_title("Today and yesterday", f'<a href="#" style="font-size: 13px; color: {SAGE}; font-weight: 500; padding: 8px 0">All 84</a>') + recent)
    return page("Spends", body, 1000, navtab="Spends")

# ---------------------------------------------------------------- Drilldown
@screen("V2-Drilldown.dc.html", "Food: month by month", 860)
def drill():
    months = [("December", "₹6,420", [("Swiggy", "12 Dec · HDFC Card 4417", "₹450"), ("Zomato", "9 Dec · ICICI Card 9021", "₹612"), ("Third Wave Coffee", "6 Dec · Cash", "₹280")], 4),
              ("November", "₹9,880", [("Swiggy", "28 Nov · HDFC Card 4417", "₹530"), ("Dinner, friends", "22 Nov · Kotak 1188", "₹2,400")], 29)]
    blocks = ""
    for m, tot, rows, more in months:
        rs = "".join(row(cat_tile("Food", 36, 10), p, s, money(a, 14, 500), minh=50) for p, s, a in rows)
        blocks += card(f'<div style="display: flex; justify-content: space-between; align-items: baseline"><h2 style="margin: 0; font-size: 15px; font-weight: 600">{m}</h2>{money(tot, 16, 600)}</div>'
                       + rs + f'<a href="#" style="font-size: 13px; color: {SAGE}; font-weight: 500; padding: 8px 0">{more} more in {m}</a>', 14, 2)
    bars = ""
    vals = [("Jul", 7.2), ("Aug", 8.9), ("Sep", 6.1), ("Oct", 10.4), ("Nov", 9.9), ("Dec", 6.4)]
    for mth, v in vals:
        h = int(v / 10.4 * 84)
        bars += (f'<div style="flex: 1; display: flex; flex-direction: column; align-items: center; gap: 4px; justify-content: flex-end; height: 112px">'
                 f'<span style="font-size: 10px; color: {MUTED}">{v}k</span><div style="width: 22px; height: {h}px; border-radius: 6px 6px 2px 2px; background: {"#FF9F6B" if mth=="Dec" else "#FF9F6B55"}"></div>'
                 f'<span style="font-size: 11px; color: {MUTED}">{mth}</span></div>')
    body = (header("Food", "Last 6 months", iconbtn("cal", "Change period"), "V2-Spends.dc.html")
            + card(f'<div style="display: flex; align-items: center; gap: 12px">{cat_tile("Food", 44, 13)}<div style="flex: 1">{money("₹8,140", 24, 600)}<div style="font-size: 12px; color: {MUTED}">average a month · 6 months ₹48,900</div></div></div>'
                   + f'<div role="img" aria-label="Food spending by month, July to December" style="display: flex; gap: 6px; align-items: flex-end">{bars}</div>', 16)
            + blocks)
    return page("Food", body, 860)

# ---------------------------------------------------------------- Wealth
@screen("V2-Wealth.dc.html", "Wealth: all time", 1180)
def wealth():
    right = iconbtn("cal", "Change period") + eye_btn(False, "V2-Home-hidden.dc.html") + iconbtn("plus", "Add to wealth")
    pts = [70, 69, 66, 64, 63, 60, 56, 55, 50, 46, 44, 40, 37, 30, 26, 22, 18, 12]
    inv = [70, 69, 68, 66, 65, 63, 61, 60, 57, 55, 54, 51, 49, 46, 44, 42, 40, 37]
    step = 310 / (len(pts) - 1)
    line = " ".join(f"{'M' if i==0 else 'L'}{i*step:.1f} {p}" for i, p in enumerate(pts))
    line2 = " ".join(f"{'M' if i==0 else 'L'}{i*step:.1f} {p}" for i, p in enumerate(inv))
    area = line + f" L310 80 L0 80 Z"
    chart = (f'<svg role="img" aria-label="Net worth rising over 18 months, above money put in" width="100%" height="92" viewBox="0 0 310 80" preserveAspectRatio="none">'
             f'<path d="{area}" fill="{SAGE}" fill-opacity="0.12"/><path d="{line2}" fill="none" stroke="{MUTED}" stroke-width="1.5" stroke-dasharray="4 4"/>'
             f'<path d="{line}" fill="none" stroke="{SAGE}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></svg>'
             f'<div style="display: flex; justify-content: space-between; font-size: 11px; color: {MUTED}"><span>Jul 2025</span><span style="display: flex; gap: 12px"><span style="display: flex; align-items: center; gap: 4px"><span style="width: 10px; height: 2px; background: {SAGE}"></span>Worth</span><span style="display: flex; align-items: center; gap: 4px"><span style="width: 10px; height: 2px; background: {MUTED}"></span>Put in</span></span><span>Dec 2026</span></div>')
    top = card(f'<a href="V2-Networth.dc.html" style="display: flex; justify-content: space-between; align-items: center"><span style="font-size: 13px; color: {MUTED}">Net worth · all time</span><span style="display: flex; align-items: center; gap: 2px; font-size: 13px; color: {SAGE}; font-weight: 500">Where from{ic("chev", SAGE, 16)}</span></a>'
               + f'<div style="display: flex; align-items: baseline; gap: 10px">{money("₹8,46,210", 32, 600)}</div>'
               + f'<div style="display: flex; gap: 16px">{stat("Grew", "+₹1,92,400", SAGE, 15)}{stat("Put in", "₹1,58,000", TXT, 15)}{stat("Market", "+₹34,400", SAGE, 15)}</div>'
               + chart, 16, 10)
    banks = [("HDFC Bank", "#7AA7FF", "H", "Savings 2207", "₹1,84,300", 22), ("SBI", "#6FC3FF", "S", "Savings 6630", "₹2,41,900", 29),
             ("Kotak Bank", "#FF8A8A", "K", "Savings 1188", "₹58,210", 7), ("Cash wallet", "#E8C07A", None, "Set by you, minus cash spends", "₹6,800", 1)]
    brow = ""
    for n, col, l, sub, amt, pct in banks:
        t = bank_tile(l, col) if l else bank_tile("", col, 40, "cash")
        brow += (f'<div style="display: flex; align-items: center; gap: 12px; min-height: 58px">{t}<div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 5px">'
                 f'<div style="display: flex; justify-content: space-between"><span style="font-weight: 500">{n}</span>{money(amt, 15, 500)}</div>{bar(pct*3, col, 4)}<span style="font-size: 11px; color: {MUTED}">{sub}</span></div></div>')
    types = [("Savings accounts", "bank", "#7AA7FF", "₹4,84,410", 57), ("Mutual funds", "trend", SAGE, "₹2,10,500", 25), ("Stocks", "pie", "#B49CFF", "₹82,000", 10),
             ("Gold", "gold", "#E8C07A", "₹38,500", 5), ("PF", "shield", "#5FD4C8", "₹24,000", 3), ("Cash", "cash", "#FFD166", "₹6,800", 1)]
    seg = "".join(f'<div style="width: {p}%; background: {c}"></div>' for _, _, c, _, p in types)
    trow = ""
    for n, i, c, amt, p in types:
        trow += (f'<div style="display: flex; align-items: center; gap: 12px; min-height: 48px">{bank_tile("", c, 36, i)}'
                 f'<span style="flex: 1; font-weight: 500">{n}</span><span style="font-size: 12px; color: {MUTED}; width: 34px; text-align: right">{p}%</span>{money(amt, 14, 500)}</div>')
    body = (header("Wealth", None, right) + top
            + card(section_title("By bank", f'<span style="font-size: 12px; color: {MUTED}">balances from SMS</span>') + brow, 14, 2)
            + card(section_title("By type") + f'<div role="img" aria-label="Wealth split by type" style="display: flex; height: 10px; border-radius: 5px; overflow: hidden; gap: 2px">{seg}</div>' + trow, 14, 4))
    return page("Wealth", body, 1180, navtab="Wealth")

# ---------------------------------------------------------------- Net worth sources
@screen("V2-Networth.dc.html", "Net worth: where the number comes from", 960)
def networth():
    parts = [("H", "#7AA7FF", "HDFC Savings 2207", "Last SMS balance · 11 Dec", "₹1,84,300"),
             ("S", "#6FC3FF", "SBI Savings 6630", "Last SMS balance · 12 Dec", "₹2,41,900"),
             ("K", "#FF8A8A", "Kotak Savings 1188", "Entered by you · 1 Dec", "₹58,210"),
             (None, "#E8C07A", "Cash wallet", "₹10,000 set by you, less cash spends", "₹6,800")]
    rows = "".join(row(bank_tile(l, c) if l else bank_tile("", c, 40, "cash"), n, s, money(a, 15, 500)) for l, c, n, s, a in parts)
    hold = [("trend", SAGE, "Index fund", "Value updated 1 Dec", "₹2,10,500"), ("pie", "#B49CFF", "Stocks", "Value updated 1 Dec", "₹82,000"),
            ("gold", "#E8C07A", "Gold", "Value updated 15 Nov", "₹38,500"), ("shield", "#5FD4C8", "PF", "Entered by you", "₹24,000")]
    hrows = "".join(row(bank_tile("", c, 40, i), n, s, money(a, 15, 500)) for i, c, n, s, a in hold)
    none = [("I", "#FF9F6B", "ICICI Card 9021", "Card dues not entered · adds ₹0"), ("A", "#5FD4C8", "Axis Savings 3310", "No balance yet · adds ₹0")]
    nrows = "".join(row(bank_tile(l, c), n, s, f'<button type="button" style="min-height: 36px; padding: 0 12px; border-radius: 10px; border: 1px solid {LINE}; background: transparent; color: {TXT}; font-size: 13px; font-weight: 500">Set</button>') for l, c, n, s in none)
    body = (header("Net worth", "₹8,46,210 today", "", "V2-Wealth.dc.html")
            + card(section_title("Accounts and cash", money("₹4,91,210", 14, 500, SUB)) + rows, 14, 2)
            + card(section_title("Investments", money("₹3,55,000", 14, 500, SUB)) + hrows, 14, 2)
            + card(section_title("Not counted yet") + nrows, 14, 2)
            + f'<div style="font-size: 12px; color: {MUTED}">Growth needs a few weeks of history. Until then the app says so instead of showing ₹0.</div>')
    return page("Net worth", body, 960)

# ---------------------------------------------------------------- Accounts
@screen("V2-Accounts.dc.html", "Accounts: merged, no duplicates")
def accounts():
    sug = card(f'<div style="display: flex; align-items: center; gap: 10px">{bank_tile("", SAFF, 36, "merge")}<div style="flex: 1"><div style="font-weight: 600">Same card twice?</div>'
               f'<div style="font-size: 12px; color: {MUTED}">"AU Bank credit 5562" from Axio and "AU Card 5562" from SMS</div></div></div>'
               f'<div style="display: flex; gap: 8px">{btn("Keep both", False)}{btn("Merge", icon="merge")}</div>', 14, 10, f"border: 1px solid {SAFF}55")
    groups = [("Bank accounts", [("H", "#7AA7FF", "HDFC Savings 2207", "SMS + Axio · 412 txns"), ("S", "#6FC3FF", "SBI Savings 6630", "SMS + Axio · 233 txns"), ("K", "#FF8A8A", "Kotak Savings 1188", "SMS · 51 txns")]),
              ("Cards", [("H", "#7AA7FF", "HDFC Card 4417", "SMS + Axio · 380 txns"), ("I", "#FF9F6B", "ICICI Card 9021", "SMS · 96 txns"), ("A", "#5FD4C8", "AU Card 5562", "SMS + Axio · 40 txns")]),
              ("Wallets and cash", [(None, "#E8C07A", "Cash wallet", "Axio CASH Spends merged in · 120 txns")])]
    blocks = ""
    for g, items in groups:
        rs = "".join(row(bank_tile(l, c) if l else bank_tile("", c, 40, "cash"), n, s, ic("chev", MUTED, 16), href="#") for l, c, n, s in items)
        blocks += label(g) + card(rs, 12, 0)
    body = header("Accounts", "7 accounts", iconbtn("plus", "Add an account"), "V2-Home.dc.html") + sug + blocks
    return page("Accounts", body)

# ---------------------------------------------------------------- Insights
@screen("V2-Insights.dc.html", "Insights (was Plan)", 1260)
def insights():
    right = iconbtn("cal", "Change period")
    ideas = [("AI tools now cost ₹3,400 a month, up from ₹1,700 in July. ChatGPT and two others renew this month.", "spark", "#B49CFF"),
             ("Food is ₹1,400 lower than your 6-month average so far. At this pace December ends near ₹10,600.", "food", "#FF9F6B"),
             ("Fixed costs take 25% of what came in this month. Rent is most of it.", "home", "#E8C07A")]
    irows = "".join(f'<div style="display: flex; gap: 12px; align-items: flex-start; padding: 8px 0">{bank_tile("", c, 36, i)}<p style="margin: 0; flex: 1; font-size: 14px; color: {TXT}">{t}</p></div>' for t, i, c in ideas)
    # category trend table
    trend = [("Food", [7.2, 8.9, 6.1, 10.4, 9.9, 6.4], "−35%"), ("AI tools", [1.7, 1.7, 2.5, 2.5, 3.4, 3.4], "0%"),
             ("Subscriptions", [0.5, 0.5, 0.5, 0.6, 0.6, 0.6], "0%"), ("Groceries", [5.2, 4.8, 5.5, 4.6, 5.0, 4.1], "−18%"),
             ("Shopping", [3.1, 9.4, 2.0, 6.8, 2.2, 1.5], "−32%")]
    trows = ""
    for n, vals, ch in trend:
        mx = max(vals)
        spark = "".join(f'<div style="width: 8px; height: {max(3, int(v/mx*28))}px; border-radius: 2px; background: {CAT[n][1] if i==5 else CAT[n][1]+"66"}"></div>' for i, v in enumerate(vals))
        colour = SAGE if ch.startswith("−") else (SAFF if ch.startswith("+") else MUTED)
        trows += (f'<div style="display: flex; align-items: center; gap: 10px; min-height: 52px">{cat_tile(n, 34, 10)}<span style="flex: 1; font-weight: 500">{n}</span>'
                  f'<div aria-hidden="true" style="display: flex; gap: 3px; align-items: flex-end; height: 28px">{spark}</div>'
                  f'<div style="width: 70px; text-align: right">{money("₹" + str(vals[-1]) + "k", 14, 500)}<div style="font-size: 11px; color: {colour}">{ch} vs Nov</div></div></div>')
    fixed = [("Rent", "₹22,000"), ("Subscriptions", "₹618"), ("AI tools", "₹3,400"), ("Bills", "₹1,400")]
    tot = 22000 + 618 + 3400 + 1400
    seg = "".join(f'<div style="width: {int(v.replace("₹","").replace(",",""))/tot*100:.1f}%; background: {CAT[n][1]}"></div>' for n, v in fixed)
    frows = "".join(f'<div style="display: flex; align-items: center; gap: 10px; min-height: 44px">{cat_tile(n, 30, 9)}<span style="flex: 1">{n}</span>{money(v, 14, 500)}</div>' for n, v in fixed)
    up = [("AI tools", "+₹1,700 a month since July"), ("Bills", "+₹300 a month since September")]
    urows = "".join(row(cat_tile(n, 36, 10), n, s, ic("trend", SAFF, 18), minh=50) for n, s in up)
    body = (header("Insights", "Last 6 months", right)
            + card(section_title("Ideas", f'<span style="font-size: 12px; color: {MUTED}">from your numbers</span>') + irows, 14, 2)
            + card(section_title("Fixed every month", money(f"₹{tot:,}", 15, 600))
                   + f'<div role="img" aria-label="Fixed monthly costs by category" style="display: flex; height: 10px; border-radius: 5px; overflow: hidden; gap: 2px">{seg}</div>' + frows, 14, 4)
            + card(section_title("Per category, each month", f'<span style="font-size: 12px; color: {MUTED}">Jul to Dec</span>') + trows, 14, 2)
            + card(section_title("Going up") + urows, 14, 2))
    return page("Insights", body, 1260, navtab="Insights")

# ---------------------------------------------------------------- Search
@screen("V2-Search.dc.html", "Search: instant")
def search():
    res = (txn_row("Food", "Swiggy", "12 Dec · HDFC Card 4417", "₹450") + txn_row("Food", "Swiggy Instamart", "10 Dec · ICICI Card 9021", "₹780")
           + txn_row("Food", "Swiggy", "28 Nov · HDFC Card 4417", "₹530") + txn_row("Food", "Swiggy", "21 Nov · HDFC Card 4417", "₹612"))
    body = (header("Search", None, "", "V2-Spends.dc.html")
            + f'<label style="display: flex; align-items: center; gap: 10px; min-height: 48px; padding: 0 14px; border-radius: 14px; background: {SURF}; border: 1px solid {SAGE}">{ic("search", MUTED, 18)}<input value="swig" aria-label="Search" style="flex: 1; background: transparent; border: 0; color: {TXT}; font-size: 16px"></label>'
            + f'<div style="display: flex; gap: 8px">{chip("All time", True)}{chip("Food", colour=CAT["Food"][1])}{chip("Any account")}</div>'
            + f'<div style="display: flex; justify-content: space-between; font-size: 12px; color: {MUTED}"><span>142 results · ₹58,320</span><span>found in 40 ms</span></div>' + res)
    return page("Search", body)

def main():
    os.makedirs(OUT, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        html = fn()
        open(os.path.join(OUT, path), "w").write(html)
    print("\n".join(SCREENS))

if __name__ == "__main__":
    main()
