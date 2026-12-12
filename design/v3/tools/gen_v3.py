#!/usr/bin/env python3
"""Round 3 screens for Track-it: Warm ink, compact. Sample data only.

Frame is 411 x 915 dp, the owner's phone width (OnePlus Nord 5). Writes canvas files
V3-*.dc.html into the folder given as the first argument (default: ./project).
"""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "v2", "tools"))
import gen_v2 as v2  # icons and category colours from round 2

BG, SURF, SURF2, LINE = "#12100E", "#1C1916", "#25211D", "#2E2924"
TXT, MUTED, SUB = "#F3EDE3", "#9A9083", "#C2B8AA"
SAFF, SAGE, BLUE, RED = "#F2A93B", "#9ED6B0", "#7AA7FF", "#FF8A8A"
SERIF = v2.SERIF
W, H = 411, 915

P = dict(v2.P)
P.update({
 "arrow": '<path d="M5 12h14M13 6l6 6-6 6"/>',
 "up": '<path d="M7 17 17 7M9 7h8v8"/>',
 "down": '<path d="M17 7 7 17M15 17H7V9"/>',
 "pencil": '<path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/>',
 "trash": '<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"/>',
 "refund": '<path d="M9 14 4 9l5-5"/><path d="M4 9h10a6 6 0 0 1 0 12h-3"/>',
 "coins": '<ellipse cx="9" cy="7" rx="6" ry="3"/><path d="M3 7v5c0 1.7 2.7 3 6 3s6-1.3 6-3V7"/><path d="M9 15v2c0 1.7 2.7 3 6 3s6-1.3 6-3v-5c0-1.7-2.7-3-6-3"/>',
 "percent": '<path d="M19 5 5 19"/><circle cx="7" cy="7" r="2.5"/><circle cx="17" cy="17" r="2.5"/>',
 "key": '<circle cx="8" cy="15" r="4"/><path d="m11 12 9-9M16 7l3 3M14 9l2 2"/>',
 "building": '<rect x="5" y="3" width="14" height="18" rx="1"/><path d="M9 7h2M13 7h2M9 11h2M13 11h2M9 15h2M13 15h2M10 21v-3h4v3"/>',
 "piggy": '<path d="M5 11a7 6 0 0 1 12-3l3-1-1 4a6 6 0 0 1-2 6v3h-3v-2H9v2H6v-3a6 6 0 0 1-1-6z"/><circle cx="15" cy="11" r=".8"/>',
 "post": '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/>',
 "umbrella": '<path d="M3 12a9 9 0 0 1 18 0z"/><path d="M12 12v7a2 2 0 0 1-4 0"/>',
 "handcoin": '<path d="M3 15h4l5 3 8-4-2-2-5 2"/><path d="M7 15l4-3h4"/><circle cx="16" cy="6" r="3"/>',
 "bitcoin": '<path d="M8 4v16M11 4v2M11 18v2M8 6h6a3 3 0 0 1 0 6H8M8 12h7a3 3 0 0 1 0 6H8"/>',
 "people2": '<circle cx="9" cy="8" r="3"/><path d="M3 20a6 6 0 0 1 12 0"/><circle cx="17" cy="9" r="2.5"/><path d="M16 14a5 5 0 0 1 5 5"/>',
 "chart": '<path d="M4 20V10M10 20V4M16 20v-7M22 20H2"/>',
 "receive": '<path d="M12 3v12M7 10l5 5 5-5"/><path d="M4 21h16"/>',
 "clock": '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
 "note": '<path d="M5 3h10l4 4v14H5z"/><path d="M9 11h6M9 15h6"/>',
 "flag": '<path d="M5 21V4h11l-2 4 2 4H5"/>',
 "gear": '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
 "tag2": '<path d="M3 12V4h8l10 10-8 8z"/><circle cx="7.5" cy="7.5" r="1.3"/>',
 "cloud": '<path d="M7 18a5 5 0 1 1 1-9.9A6 6 0 0 1 19.5 10 4 4 0 0 1 18 18z"/>',
 "info": '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5v.5"/>',
 "sliders": '<path d="M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0"/><circle cx="16" cy="6" r="2"/><circle cx="10" cy="12" r="2"/><circle cx="18" cy="18" r="2"/>',
 "sms": '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/><path d="M8 9h8M8 13h5"/>',
 "upload": '<path d="M12 16V4M7 9l5-5 5 5"/><path d="M4 20h16"/>',
})

def ic(name, color="currentColor", size=20, sw=1.8):
    return (f'<svg aria-hidden="true" width="{size}" height="{size}" viewBox="0 0 24 24" fill="none" stroke="{color}" '
            f'stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round" style="flex-shrink: 0">{P[name]}</svg>')

CAT = dict(v2.CAT)
CAT.update({"Pets": ("heart", "#F7B37A")})
INC = {  # income categories (R3-4)
 "Salary": ("brief", "#9ED6B0"), "Investment income": ("trend", "#7AD3A8"), "Interest": ("percent", "#6FC3FF"),
 "Cashback": ("coins", "#FFD166"), "Rental income": ("key", "#E8C07A"), "Gifts received": ("gift", "#F7A1C4"),
 "Other income": ("dots", "#A89F92"), "Refund": ("refund", "#B9E66A"),
}

def tile(icon, colour, size=36, radius=None):
    r = radius if radius is not None else round(size * 0.28)
    return (f'<span aria-hidden="true" style="width: {size}px; height: {size}px; border-radius: {r}px; background: {colour}24; '
            f'display: flex; align-items: center; justify-content: center; flex-shrink: 0">{ic(icon, colour, round(size*0.5))}</span>')

def ctile(name, size=36):
    i, c = CAT.get(name) or INC[name]
    return tile(i, c, size)

def btile(letter, colour, size=36, icon=None):
    inner = ic(icon, colour, round(size*0.5)) if icon else f'<span style="color: {colour}; font-weight: 700; font-size: {round(size*0.4)}px">{letter}</span>'
    return (f'<span aria-hidden="true" style="width: {size}px; height: {size}px; border-radius: {size//2}px; background: {colour}22; '
            f'display: flex; align-items: center; justify-content: center; flex-shrink: 0">{inner}</span>')

def money(s, size=15, weight=600, color=TXT, serif=False):
    fam = SERIF if serif else "font-variant-numeric: tabular-nums"
    return f'<span style="{fam}; font-size: {size}px; font-weight: {weight}; color: {color}; white-space: nowrap">{s}</span>'

def hero(s, size=34, color=TXT):
    return f'<div style="{SERIF}; font-size: {size}px; font-weight: 600; color: {color}; white-space: nowrap; line-height: 1.1">{s}</div>'

def iconbtn(name, label, href=None, color=TXT, size=40):
    st = (f'width: {size}px; height: {size}px; box-sizing: border-box; border-radius: {size//2}px; background: {SURF}; border: none; '
          f'display: flex; align-items: center; justify-content: center; color: {color}; padding: 0; flex-shrink: 0')
    if href:
        return f'<a href="{href}" aria-label="{label}" style="{st}">{ic(name, color, 19)}</a>'
    return f'<button type="button" aria-label="{label}" style="{st}">{ic(name, color, 19)}</button>'

def statusbar():
    return (f'<div aria-hidden="true" style="height: 28px; display: flex; align-items: center; justify-content: space-between; padding: 0 20px; '
            f'font-size: 12px; color: {SUB}; flex-shrink: 0"><span>9:41</span><span style="letter-spacing: 2px">▂▄▆ ▮</span></div>')

def topbar(title, sub=None, right="", back=None, size=22):
    b = iconbtn("back", "Back", back) if back else ""
    s = f'<div style="font-size: 12px; color: {MUTED}; line-height: 1.2">{sub}</div>' if sub else ""
    return (f'<header style="display: flex; align-items: center; gap: 10px; min-height: 52px">{b}<div style="flex: 1; min-width: 0">{s}'
            f'<h1 style="margin: 0; font-size: {size}px; font-weight: 650; letter-spacing: -0.01em; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{title}</h1></div>'
            f'<div style="display: flex; gap: 8px">{right}</div></header>')

def card(inner, pad=16, gap=0, extra="", href=None):
    st = f'background: {SURF}; border-radius: 20px; padding: {pad}px; display: flex; flex-direction: column; gap: {gap}px; {extra}'
    if href:
        return f'<a href="{href}" style="{st}; text-decoration: none">{inner}</a>'
    return f'<div style="{st}">{inner}</div>'

def caption(t, right=""):
    return (f'<div style="display: flex; justify-content: space-between; align-items: center; min-height: 28px; padding: 0 4px">'
            f'<h2 style="margin: 0; font-size: 13px; font-weight: 600; color: {MUTED}">{t}</h2>{right}</div>')

def link(t, href="#", colour=SAGE):
    return f'<a href="{href}" style="font-size: 13px; font-weight: 600; color: {colour}; padding: 10px 0">{t}</a>'

def row(left, title, sub, right="", href=None, divider=True, minh=56):
    d = f'border-top: 1px solid {LINE};' if divider else ""
    inner = (f'{left}<div style="flex: 1; min-width: 0"><div style="font-size: 15px; font-weight: 500; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{title}</div>'
             + (f'<div style="font-size: 12px; color: {MUTED}; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{sub}</div>' if sub else "")
             + f'</div>{right}')
    st = f'display: flex; align-items: center; gap: 12px; min-height: {minh}px; {d}'
    return f'<a href="{href}" style="{st}">{inner}</a>' if href else f'<div style="{st}">{inner}</div>'

def rows(items):
    return "".join(row(*it[:4], **(it[4] if len(it) > 4 else {}), divider=i > 0) for i, it in enumerate(items))

def amt(s, colour=TXT, sub=None):
    t = money(s, 15, 600, colour)
    if sub:
        return f'<div style="text-align: right; flex-shrink: 0">{t}<div style="font-size: 11px; color: {MUTED}">{sub}</div></div>'
    return t

def stats3(items):
    cells = []
    for i, (lbl, val, col) in enumerate(items):
        bl = f"border-left: 1px solid {LINE};" if i else ""
        cells.append(f'<div style="flex: 1; min-width: 0; text-align: center; {bl} padding: 2px 4px"><div style="font-size: 12px; color: {MUTED}">{lbl}</div>'
                     f'<div style="font-size: 15px; font-weight: 600; color: {col}; white-space: nowrap; font-variant-numeric: tabular-nums">{val}</div></div>')
    return f'<div style="display: flex">{"".join(cells)}</div>'

def ring(pct, size=156, stroke=12, colour=SAFF, centre=""):
    r = (size - stroke) / 2
    c = 2 * 3.14159 * r
    return (f'<div style="position: relative; width: {size}px; height: {size}px; flex-shrink: 0; align-self: center">'
            f'<svg role="img" aria-label="{pct}% of budget spent" width="{size}" height="{size}" viewBox="0 0 {size} {size}">'
            f'<circle cx="{size/2}" cy="{size/2}" r="{r:.1f}" fill="none" stroke="{LINE}" stroke-width="{stroke}"/>'
            f'<circle cx="{size/2}" cy="{size/2}" r="{r:.1f}" fill="none" stroke="{colour}" stroke-width="{stroke}" stroke-linecap="round" '
            f'stroke-dasharray="{c*pct/100:.1f} {c:.1f}" transform="rotate(-90 {size/2} {size/2})"/></svg>'
            f'<div style="position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center">{centre}</div></div>')

def chip(t, on=False, colour=None, icon=None):
    st = (f'background: {TXT}; color: {BG}; border: 1px solid {TXT}' if on else f'background: transparent; color: {TXT}; border: 1px solid {LINE}')
    dot = f'<span style="width: 8px; height: 8px; border-radius: 50%; background: {colour}"></span>' if colour else ""
    i = ic(icon, BG if on else MUTED, 15) if icon else ""
    return (f'<button type="button" aria-pressed="{"true" if on else "false"}" style="display: inline-flex; align-items: center; gap: 6px; height: 34px; padding: 0 12px; '
            f'border-radius: 17px; font-size: 13px; font-weight: 500; white-space: nowrap; flex-shrink: 0; {st}">{i}{dot}{t}</button>')

def btn(t, kind="primary", href=None, flex="1", icon=None):
    st = {"primary": f"background: {SAGE}; color: #10201A; border: 0",
          "ghost": f"background: transparent; color: {TXT}; border: 1px solid {LINE}",
          "quiet": f"background: transparent; color: {SUB}; border: 0",
          "danger": f"background: transparent; color: {RED}; border: 1px solid {RED}55"}[kind]
    i = ic(icon, "#10201A" if kind == "primary" else TXT, 18, 2.2) if icon else ""
    base = (f'flex: {flex}; min-width: 0; height: 48px; border-radius: 14px; font-size: 15px; font-weight: 600; display: flex; align-items: center; '
            f'justify-content: center; gap: 8px; padding: 0 14px; box-sizing: border-box; white-space: nowrap; {st}')
    return f'<a href="{href}" style="{base}">{i}{t}</a>' if href else f'<button type="button" style="{base}">{i}{t}</button>'

def switch(on=True, label=""):
    bg = SAGE if on else LINE
    knob = f'right: 3px; background: #10201A' if on else f'left: 3px; background: {MUTED}'
    return (f'<span role="switch" aria-checked="{"true" if on else "false"}" aria-label="{label}" style="width: 44px; height: 26px; border-radius: 13px; background: {bg}; position: relative; flex-shrink: 0">'
            f'<span style="position: absolute; top: 3px; width: 20px; height: 20px; border-radius: 50%; {knob}"></span></span>')

def seg(options, on, small=False):
    h = 36 if small else 40
    b = "".join(f'<button type="button" aria-pressed="{"true" if o==on else "false"}" style="flex: 1; min-width: 0; height: {h}px; border: 0; border-radius: 10px; '
                f'font-size: {13 if small else 14}px; font-weight: 600; white-space: nowrap; {"background: " + SURF2 + "; color: " + TXT if o==on else "background: transparent; color: " + MUTED}">{o}</button>'
                for o in options)
    return f'<div role="group" style="display: flex; gap: 2px; padding: 3px; background: {SURF}; border-radius: 13px; border: 1px solid {LINE}">{b}</div>'

def tabs(options, on):
    b = "".join(f'<button type="button" aria-pressed="{"true" if o==on else "false"}" style="flex: 1; min-width: 0; height: 44px; background: transparent; border: 0; '
                f'border-bottom: 2px solid {SAGE if o==on else "transparent"}; color: {TXT if o==on else MUTED}; font-size: 14px; font-weight: {600 if o==on else 500}; white-space: nowrap">{o}</button>'
                for o in options)
    return f'<div role="tablist" style="display: flex; border-bottom: 1px solid {LINE}">{b}</div>'

def grid_tile(name, on=False, icon=None, colour=None, href=None, dashed=False):
    i, c = (icon, colour) if icon else (CAT.get(name) or INC[name])
    t = tile(i, c, 44, 13) if not dashed else (f'<span style="width: 44px; height: 44px; border-radius: 13px; border: 1px dashed {LINE}; display: flex; align-items: center; justify-content: center">{ic(i, SUB, 20)}</span>')
    ring_ = f'box-shadow: 0 0 0 2px {c}; border-radius: 13px;' if on else ""
    inner = (f'<span style="{ring_} display: flex">{t}</span><span style="font-size: 12px; line-height: 1.2; text-align: center; color: {TXT if on else SUB}; '
             f'font-weight: {600 if on else 500}; max-width: 74px; {"font-size: 10.5px; letter-spacing: -0.1px;" if max(len(w) for w in name.split()) > 10 else ""} display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden">{name}</span>')
    st = "display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 4px 0; background: transparent; border: 0; color: inherit; min-height: 76px"
    return f'<a href="{href}" style="{st}">{inner}</a>' if href else f'<button type="button" aria-pressed="{"true" if on else "false"}" style="{st}">{inner}</button>'

def grid(tiles, cols=5, gap=4):
    return f'<div style="display: grid; grid-template-columns: repeat({cols}, 1fr); gap: {gap}px 2px">{"".join(tiles)}</div>'

def field(lbl, val, left="", right=None, colour=TXT, href=None):
    r = right if right is not None else ic("chevd", MUTED, 18)
    inner = (f'{left}<span style="flex: 1; min-width: 0"><span style="display: block; font-size: 12px; color: {MUTED}">{lbl}</span>'
             f'<span style="display: block; font-size: 15px; font-weight: 500; color: {colour}; white-space: nowrap; overflow: hidden; text-overflow: ellipsis">{val}</span></span>{r}')
    st = f'display: flex; align-items: center; gap: 12px; min-height: 56px; padding: 0 14px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; color: {TXT}; text-align: left; box-sizing: border-box; width: 100%'
    return f'<a href="{href}" style="{st}">{inner}</a>' if href else f'<button type="button" style="{st}">{inner}</button>'

def inputf(lbl, val, ph=False):
    return (f'<label style="display: flex; flex-direction: column; gap: 4px"><span style="font-size: 12px; color: {MUTED}">{lbl}</span>'
            f'<input {"placeholder" if ph else "value"}="{val}" style="height: 48px; border-radius: 14px; background: {SURF}; border: 1px solid {LINE}; color: {TXT}; font-size: 15px; padding: 0 14px; box-sizing: border-box; width: 100%"></label>')

NAV = [("Home", "home", "V3-Home.dc.html"), ("Spends", None, "V3-Spends.dc.html"), ("Wealth", "trend", "V3-Wealth.dc.html"), ("Insights", "pie", "V3-Insights.dc.html")]
SPENDS_ICON = '<path d="M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2z"/><path d="M9 8h6M9 12h6"/>'

def nav(active):
    out = []
    for name, icn, href in NAV:
        col = SAGE if name == active else MUTED
        svg = (f'<svg aria-hidden="true" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="{col}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">{SPENDS_ICON}</svg>'
               if icn is None else ic(icn, col, 22))
        cur = ' aria-current="page"' if name == active else ""
        out.append(f'<a href="{href}"{cur} style="flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px; color: {col}; font-size: 11px; font-weight: {600 if name==active else 500}">{svg}<span>{name}</span></a>')
    return (f'<nav aria-label="Main" style="position: absolute; left: 0; right: 0; bottom: 0; height: 64px; display: flex; background: #161310; border-top: 1px solid {LINE}">{"".join(out)}</nav>')

def fab(href="V3-Add-expense.dc.html"):
    return (f'<a href="{href}" aria-label="Add expense, income or transfer" style="position: absolute; right: 16px; bottom: 80px; width: 56px; height: 56px; border-radius: 18px; '
            f'background: {SAGE}; display: flex; align-items: center; justify-content: center; box-shadow: 0 6px 18px rgba(0,0,0,0.45)">{ic("plus", "#10201A", 26, 2.4)}</a>')

def sheet(inner, top=None):
    t = f"top: {top}px;" if top else ""
    return (f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.6)"></div>'
            f'<div style="position: absolute; left: 0; right: 0; bottom: 0; {t} background: {SURF}; border-radius: 24px 24px 0 0; padding: 10px 20px 24px; '
            f'display: flex; flex-direction: column; gap: 12px; box-sizing: border-box">'
            f'<div style="width: 36px; height: 4px; border-radius: 2px; background: {LINE}; align-self: center"></div>{inner}</div>')

def page(title, body, h=H, navtab=None, footer="", overlay="", fab_on=False, gap=12):
    padb = 150 if navtab else (92 if footer else 24)
    f = (f'<div style="position: absolute; left: 0; right: 0; bottom: 0; box-sizing: border-box; padding: 12px 20px 16px; background: {BG}; '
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
button,input{{font-family:inherit;cursor:pointer}}
input::placeholder{{color:{MUTED}}}
</style>
</helmet>
<div style="width: {W}px; height: {h}px; position: relative; overflow: hidden; background: {BG}; color: {TXT}; font-family: 'Instrument Sans', system-ui, sans-serif; font-size: 14px; line-height: 1.35; box-sizing: border-box">
{statusbar()}<div style="box-sizing: border-box; padding: 0 16px {padb}px; display: flex; flex-direction: column; gap: {gap}px">{body}</div>{f}{fab() if fab_on else ""}{nav(navtab) if navtab else ""}{overlay}
</div>
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{{"$preview":{{"width":{W},"height":{h}}}}}'>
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
def screen(path, title, h=H):
    def deco(fn):
        SCREENS[path] = (title, h, fn)
        return fn
    return deco

# ------------------------------------------------------------------ Home
def home_body():
    right = iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("search", "Search", "V3-Search.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    budget = card(
        f'<div style="display: flex; justify-content: space-between; align-items: center"><span style="font-size: 13px; color: {MUTED}">Spent in December</span>{ic("chev", MUTED, 18)}</div>'
        + ring(62, 156, 12, SAFF, f'{hero("₹21,640", 28)}<span style="font-size: 12px; color: {MUTED}; margin-top: 2px">of ₹35,000</span>')
        + stats3([("Left", "₹13,360", SAGE), ("Per day", "₹703", TXT), ("Days left", "19", TXT)]),
        16, 14, href="V3-Spends.dc.html")
    sms = (f'<a href="V3-Review.dc.html" style="display: flex; align-items: center; gap: 12px; padding: 0 14px; height: 56px; border-radius: 16px; background: rgba(158,214,176,0.12)">'
           f'{ic("msg", SAGE, 20)}<span style="flex: 1; min-width: 0"><span style="display: block; font-weight: 600">3 new from SMS to check</span>'
           f'<span style="display: block; font-size: 12px; color: {MUTED}">41 were already in your Axio import</span></span>{ic("chev", SAGE, 18)}</a>')
    nw = card(row(tile("trend", SAGE, 36), "Net worth", '<span style="color: #9ED6B0">+₹33,400</span> in 6 months',
                  f'{money("₹8,46,210", 17, 600)}{ic("chev", MUTED, 18)}', divider=False), 4, 0, "padding: 4px 16px", href="V3-Wealth.dc.html")
    coming = card(rows([
        (ctile("Rent"), "Rent", "1 Jan · Rent account", amt("₹22,000")),
        (ctile("Subscriptions"), "Netflix", "14 Dec · Everyday card", amt("₹499")),
        (tile("trend", SAGE, 36), "Index fund SIP", "5 Jan · SBI 6630", amt("₹10,000")),
    ]), 4, 0, "padding: 4px 16px")
    recent = card(rows([
        (ctile("Food"), "Swiggy", "Today, 1:42 PM", amt("−₹450")),
        (ctile("Groceries"), "D-Mart", "Yesterday", amt("−₹1,284")),
        (ctile("Salary"), "Acme Pvt Ltd", "1 Dec · Salary", amt("+₹1,20,000", SAGE)),
    ]), 4, 0, "padding: 4px 16px")
    return (topbar("Good evening", "Friday, 12 Dec", right) + budget + sms + nw
            + caption("Repeating, subscriptions and SIPs", link("All")) + coming + caption("Recent", link("All", "V3-Spends.dc.html")) + recent)

@screen("V3-Home.dc.html", "Home: compact, tap the budget card for Spends", 1240)
def home():
    return page("Home", home_body(), 1240, navtab="Home", fab_on=True)

def add_sheet():  # dropped in round 3 at the owner's request: + opens Add directly
    opts = [("up", SAFF, "Expense", "Money you spent", "V3-Add-expense.dc.html"),
            ("down", SAGE, "Income", "Salary, interest, money received", "V3-Add-income.dc.html"),
            ("swap", BLUE, "Transfer", "Between your own accounts, or a card bill", "#")]
    r = "".join(row(tile(i, c, 44, 14), t, s, ic("chev", MUTED, 18), h, divider=k > 0, minh=68) for k, (i, c, t, s, h) in enumerate(opts))
    inner = f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Add</h2>{r}'
    base = page("Add", home_body(), H, navtab="Home")
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1)

# ------------------------------------------------------------------ Add expense / income
def detail_rows(repeat="Every month on the 13th, 9:00 AM", budget=True):
    return card(rows([
        (ic("note", MUTED, 20), "Lunch with the team", "Note", ic("chev", MUTED, 18)),
        (ic("repeat", MUTED, 20), repeat, "Repeat", ic("chev", MUTED, 18), {"href": "V3-Repeat.dc.html"}),
    ] + ([(ic("pie", MUTED, 20), "Count in my budget", "Turn off for one-off costs", switch(True, "Count in my budget"))] if budget else [])), 4, 0, "padding: 2px 16px")

def tags_row():
    return (caption("Tags") + f'<div style="display: flex; gap: 8px; flex-wrap: wrap">{chip("Office", True, "#7AA7FF")}{chip("Flat", colour="#5FD4C8")}'
            f'{chip("Online", colour="#F08BC0")}{chip("New tag", icon="plus")}</div>')

@screen("V3-Add-expense.dc.html", "Add an expense: small square icons", 1130)
def add_expense():
    tiles = [grid_tile(n, n == "Food") for n in ["Food", "Groceries", "Transport", "Shopping", "Bills", "AI tools", "Health", "Entertainment", "Rent"]]
    tiles.append(grid_tile("More", icon="dots", colour=SUB, dashed=True, href="V3-Category-sheet.dc.html"))
    body = (topbar("Add", None, link("Clear", colour=SUB), "V3-Home.dc.html")
            + seg(["Expense", "Income", "Transfer"], "Expense").replace(">Income<", "><a href=\"V3-Add-income.dc.html\">Income</a><").replace(">Transfer<", "><a href=\"V3-Add-transfer.dc.html\">Transfer</a><")
            + f'<div style="display: flex; align-items: baseline; justify-content: center; gap: 4px; padding: 8px 0 2px"><span style="{SERIF}; font-size: 26px; color: {MUTED}">₹</span>{hero("450", 48)}</div>'
            + inputf("Payee", "Swiggy")
            + f'<div style="display: flex; gap: 8px"><div style="flex: 1; min-width: 0">{field("Paid from", "Everyday card", btile("", BLUE, 32, "card"), "")}</div><div style="flex: 1; min-width: 0">{field("When", "Today, 1:42 PM", tile("clock", SUB, 32), "", href="V3-Date-pick.dc.html")}</div></div>'
            + caption("Category", f'<span style="font-size: 12px; color: {MUTED}">most used</span>') + grid(tiles)
            + tags_row() + detail_rows())
    return page("Add an expense", body, 1130, footer=btn("Save expense"))

@screen("V3-Add-income.dc.html", "Add income: income categories only", 1060)
def add_income():
    tiles = [grid_tile(n, n == "Salary") for n in ["Salary", "Investment income", "Interest", "Cashback", "Rental income", "Gifts received", "Other income"]]
    tiles.append(grid_tile("New", icon="plus", colour=SUB, dashed=True))
    body = (topbar("Add", None, link("Clear", colour=SUB), "V3-Home.dc.html")
            + seg(["Expense", "Income", "Transfer"], "Income").replace(">Expense<", "><a href=\"V3-Add-expense.dc.html\">Expense</a><").replace(">Transfer<", "><a href=\"V3-Add-transfer.dc.html\">Transfer</a><")
            + f'<div style="display: flex; align-items: baseline; justify-content: center; gap: 4px; padding: 8px 0 2px"><span style="{SERIF}; font-size: 26px; color: {MUTED}">₹</span>{hero("1,20,000", 48, SAGE)}</div>'
            + inputf("From", "Acme Pvt Ltd")
            + f'<div style="display: flex; gap: 8px"><div style="flex: 1; min-width: 0">{field("Received in", "Salary account", btile("H", BLUE, 32), "")}</div><div style="flex: 1; min-width: 0">{field("When", "1 Dec, 9:00 AM", tile("clock", SUB, 32), "", href="V3-Date-pick.dc.html")}</div></div>'
            + caption("Income category") + grid(tiles)
            + tags_row().replace(chip("Office", True, "#7AA7FF"), chip("Office", False, "#7AA7FF"))
            + detail_rows("Every month on the 1st, 9:00 AM", budget=False))
    return page("Add income", body, 1060, footer=btn("Save income"))

@screen("V3-Repeat.dc.html", "Repeat: how often, from when, until when")
def repeat():
    freq = f'<div style="display: flex; gap: 8px; flex-wrap: wrap">{"".join(chip(f, f=="Monthly") for f in ["Daily", "Weekly", "Monthly", "Yearly", "Custom"])}</div>'
    custom = (f'<div style="display: flex; align-items: center; gap: 8px; color: {MUTED}; font-size: 13px">Custom: every'
              f'<span style="height: 34px; min-width: 40px; border-radius: 10px; border: 1px solid {LINE}; display: inline-flex; align-items: center; justify-content: center; color: {TXT}">2</span>'
              f'<div style="flex: 1; min-width: 0">{seg(["days", "weeks", "months"], "weeks", True)}</div></div>')
    start = card(rows([
        (ic("cal", MUTED, 20), "Sat, 13 Dec 2026", "First date", ic("chev", MUTED, 18)),
        (ic("clock", MUTED, 20), "9:00 AM", "Time", ic("chev", MUTED, 18)),
        (ic("repeat", MUTED, 20), "On the 13th of each month", "Day", ic("chev", MUTED, 18)),
    ]), 4, 0, "padding: 2px 16px; background: " + SURF2)
    inner = (f'<div style="display: flex; justify-content: space-between; align-items: center"><h2 style="margin: 0; font-size: 18px; font-weight: 650">Repeat</h2>{switch(True, "Repeat")}</div>'
             + f'<div style="font-size: 12px; color: {MUTED}">How often</div>' + freq + custom
             + start
             + f'<div style="font-size: 12px; color: {MUTED}">Ends</div>' + seg(["Never", "On a date", "After N times"], "Never", True)
             + f'<div style="font-size: 13px; color: {SUB}">Next: 13 Jan, 13 Feb, 13 Mar. Works the same for income and transfers.</div>'
             + f'<div style="display: flex">{btn("Done", href="V3-Add-expense.dc.html")}</div>')
    base = page("Add an expense", "", H)
    return base.replace("\n</div>\n</x-dc>", sheet(inner, 150) + "\n</div>\n</x-dc>", 1).replace("<title>Add an expense</title>", "<title>Repeat</title>")

# ------------------------------------------------------------------ SMS review
def smsbox(text, sender):
    return (f'<div style="background: {BG}; border-radius: 12px; padding: 10px 12px; display: flex; flex-direction: column; gap: 4px">'
            f'<div style="display: flex; justify-content: space-between; font-size: 11px; color: {MUTED}"><span>{sender}</span><span style="color: {SAGE}; font-weight: 600">Full message</span></div>'
            f'<div style="font-size: 12px; line-height: 1.45; color: {SUB}; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden">{text}</div></div>')

def badge(t, colour):
    return f'<span style="font-size: 11px; font-weight: 600; color: {colour}; background: {colour}1F; padding: 3px 8px; border-radius: 8px; white-space: nowrap">{t}</span>'

def actions(primary="Confirm", secondary="Not a transaction"):
    return f'<div style="display: flex; gap: 8px; align-items: center">{btn(secondary, "quiet", flex="0 0 auto")}<span style="flex: 1"></span>{btn(primary, flex="0 0 132px", icon="check")}</div>'

@screen("V3-Review.dc.html", "Check new SMS: spends, card bills and refunds", 1290)
def review():
    small = [grid_tile(n, n == "Food") for n in ["Food", "Groceries", "Shopping", "Transport"]] + [grid_tile("More", icon="dots", colour=SUB, dashed=True, href="V3-Category-sheet.dc.html")]
    c1 = card(row(ctile("Food", 40), "Swiggy", "Everyday card · 1:42 PM", amt("₹450"), divider=False)
              + smsbox("Rs.450.00 spent on HDFC Bank Card x4417 at SWIGGY BANGALORE on 12-12-26 at 13:42. Avl limit: Rs.1,12,300.", "HDFCBK · 1:42 PM")
              + grid(small)
              + f'<div style="display: flex; gap: 8px; flex-wrap: wrap">{chip("Office", colour="#7AA7FF")}{chip("Online", True, "#F08BC0")}{chip("Tag", icon="plus")}</div>'
              + actions(), 14, 12)
    c2 = card(row(btile("", BLUE, 40, "card"), "Card bill paid", "Everyday card · 11:05 AM", amt("₹12,400", BLUE), divider=False)
              + f'<div style="display: flex; gap: 8px; align-items: center; flex-wrap: wrap">{badge("Bill payment", BLUE)}<span style="font-size: 12px; color: {MUTED}">Paired with ₹12,400 out of Rent account. Not income.</span></div>'
              + smsbox("Online payment of Rs.12400 vide Ref# 9KX2... was credited to your HDFC Bank Credit Card XX4417 on 12-12-26.", "HDFCBK · 11:05 AM")
              + actions(), 14, 12)
    c3 = card(row(tile("refund", "#B9E66A", 40), "Amazon refund", "ICICI Card 9021 · 6 Dec", amt("+₹282", SAGE), divider=False)
              + f'<div style="display: flex; gap: 8px; align-items: center; flex-wrap: wrap">{badge("Refund", "#B9E66A")}<span style="font-size: 12px; color: {MUTED}">Goes back to Groceries, from your Amazon spend on 2 Dec.</span></div>'
              + smsbox("AMAZON PAY refund of Rs 282.55 credited to ICICI Bank Credit Card XX9021 on 06-DEC-26.", "ICICIT · 6 Dec")
              + actions(), 14, 12)
    nxt = (f'<a href="V3-Review-credit.dc.html" style="display: flex; align-items: center; gap: 12px; padding: 0 16px; height: 56px; border-radius: 16px; border: 1px solid {LINE}">'
           f'{ic("receive", SAGE, 20)}<span style="flex: 1">Next: ₹45,000 received in SBI 6630</span>{ic("chev", MUTED, 18)}</a>')
    body = (topbar("3 to check", "41 already in your import, skipped", link("Confirm all"), "V3-Home.dc.html")
            + c1 + c2 + c3 + nxt)
    return page("Check new SMS", body, 1290)

@screen("V3-Review-credit.dc.html", "Money received: transfer question, then income category", 1000)
def review_credit():
    q = (f'<div style="background: {SURF2}; border-radius: 14px; padding: 14px; display: flex; flex-direction: column; gap: 12px">'
         f'<div style="font-size: 15px; font-weight: 500; line-height: 1.4">The same amount left your Rent account a minute before. Is this a transfer between your accounts?</div>'
         f'<div style="display: flex; gap: 8px">{btn("Keep separate", "ghost")}{btn("Transfer")}</div>'
         f'<div style="font-size: 12px; color: {MUTED}">I remember your answer for these two accounts.</div></div>')
    c1 = card(row(btile("S", "#6FC3FF", 40), "Money received", "SBI 6630 · 8:15 PM", amt("+₹45,000", SAGE), divider=False)
              + smsbox("A/c *6630 Credited for Rs:45000.00 on 04-12-2026 20:15:41 by Mob Bk ref no 07980...", "SBIUPI · 8:15 PM")
              + smsbox("Sent Rs.45000.00 From Kotak Bank A/C *1188 To A SAMPLE On 04/12/26 Ref 0798...", "KOTAKB · 8:14 PM") + q, 14, 12)
    inc = [grid_tile(n, n == "Salary") for n in ["Salary", "Investment income", "Interest", "Cashback", "Other income"]]
    c2 = card(row(btile("H", BLUE, 40), "Acme Pvt Ltd", "Salary account · 1 Dec", amt("+₹1,20,000", SAGE), divider=False)
              + smsbox("Rs.120000.00 credited to A/c XX2207 on 01-12-26 by NEFT from ACME PVT LTD. Avl bal Rs.2,31,500.83", "HDFCBK · 1 Dec")
              + f'<div style="font-size: 12px; color: {MUTED}">Income category</div>' + grid(inc) + actions(), 14, 12)
    body = topbar("Money received", "2 to check", "", "V3-Review.dc.html") + c1 + c2
    return page("Money received", body, 1000)

@screen("V3-Category-sheet.dc.html", "Pick a category and tags (Add and SMS review)")
def category_sheet():
    names = ["Food", "Groceries", "Rent", "Bills", "Subscriptions", "AI tools", "Transport", "Shopping", "Health", "Entertainment",
             "Travel", "Fuel", "Gifts", "Education", "Miscellaneous"]
    tiles = [grid_tile(n, n == "Groceries") for n in names] + [grid_tile("New", icon="plus", colour=SUB, dashed=True)]
    inner = (f'<div style="display: flex; align-items: center; justify-content: space-between"><h2 style="margin: 0; font-size: 18px; font-weight: 650">Category</h2>{iconbtn("x", "Close", "V3-Review.dc.html")}</div>'
             f'<label style="display: flex; align-items: center; gap: 10px; height: 44px; padding: 0 14px; border-radius: 12px; background: {BG}">{ic("search", MUTED, 18)}'
             f'<input placeholder="Search categories" aria-label="Search categories" style="flex: 1; background: transparent; border: 0; color: {TXT}; font-size: 15px"></label>'
             + grid(tiles)
             + f'<div style="font-size: 12px; color: {MUTED}">Tags</div><div style="display: flex; gap: 8px; flex-wrap: wrap">{chip("Office", colour="#7AA7FF")}{chip("Flat", True, "#5FD4C8")}{chip("Online", colour="#F08BC0")}{chip("New tag", icon="plus")}</div>'
             + f'<div style="display: flex">{btn("Done", href="V3-Review.dc.html")}</div>')
    base = page("Check new SMS", "", H)
    return base.replace("\n</div>\n</x-dc>", sheet(inner, 110) + "\n</div>\n</x-dc>", 1).replace("<title>Check new SMS</title>", "<title>Pick a category</title>")

# ------------------------------------------------------------------ Spends, period
def spends_body():
    right = iconbtn("search", "Search", "V3-Search.dc.html") + iconbtn("cal", "Change period", "V3-Period.dc.html") + iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    top = card(ring(62, 156, 12, SAFF, f'{hero("₹21,640", 28)}<span style="font-size: 12px; color: {MUTED}; margin-top: 2px">spent</span>')
               + stats3([("Came in", "₹1,20,000", SAGE), ("Left", "₹13,360", TXT), ("Per day", "₹703", TXT)])
               + f'<div style="font-size: 12px; color: {MUTED}; text-align: center">₹15,000 moved between your accounts, not counted</div>', 16, 14)
    lst = [("Rent", "1 spend · Fixed ₹22,000 a month", "₹22,000", "45%"), ("Food", "22 spends", "₹6,420", "13%"),
           ("Groceries", "5 spends", "₹3,344", "7%"), ("AI tools", "2 spends", "₹3,400", "7%"), ("Shopping", "4 spends", "₹2,180", "4%")]
    items = [(ctile(n), n, s, amt(a, sub=p), {"href": "V3-Category-detail.dc.html"}) for n, s, a, p in lst]
    return (topbar("Spends", "December 2026", right) + top + tabs(["Categories", "Tags", "Accounts", "Transfers"], "Categories")
            + card(rows(items), 4, 0, "padding: 2px 16px"))

@screen("V3-Spends.dc.html", "Spends: underline tabs, compact rows", 1130)
def spends():
    return page("Spends", spends_body(), 1130, navtab="Spends", fab_on=True)

@screen("V3-Period.dc.html", "Period filter: All time and a clean custom range")
def period():
    opts = ["This month", "Last month", "Last 3 months", "Last 6 months", "This year", "All time", "Custom"]
    def radio(t, on):
        dot = (f'<span style="width: 22px; height: 22px; border-radius: 50%; border: 2px solid {SAGE if on else MUTED}; display: flex; align-items: center; justify-content: center; flex-shrink: 0">'
               + (f'<span style="width: 10px; height: 10px; border-radius: 50%; background: {SAGE}"></span>' if on else "") + '</span>')
        return f'<button type="button" role="radio" aria-checked="{"true" if on else "false"}" style="display: flex; align-items: center; gap: 14px; height: 48px; background: transparent; border: 0; color: {TXT}; font-size: 15px; padding: 0">{dot}{t}</button>'
    custom = card(rows([
        (ic("cal", MUTED, 20), "Mon, 1 Dec 2026", "Start date", ic("chev", MUTED, 18), {"href": "V3-Date-pick.dc.html"}),
        (ic("cal", MUTED, 20), "Wed, 31 Dec 2026", "End date", ic("chev", MUTED, 18), {"href": "V3-Date-pick.dc.html"}),
    ]), 4, 0, f"padding: 2px 16px; background: {SURF2}; margin-left: 36px")
    inner = (f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Show spends for</h2>'
             + f'<div role="radiogroup" style="display: flex; flex-direction: column">{"".join(radio(o, o == "Custom") for o in opts)}</div>' + custom
             + f'<div style="font-size: 12px; color: {MUTED}">All time: from your first record, Aug 2025, to today.</div>'
             + f'<div style="display: flex; gap: 10px">{btn("Clear", "ghost", flex="0 0 110px")}{btn("Apply", href="V3-Spends.dc.html")}</div>')
    base = page("Spends", spends_body(), H, navtab="Spends")
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>Spends</title>", "<title>Period</title>")

@screen("V3-Date-pick.dc.html", "One date at a time: header on one line")
def date_pick():
    days = ""
    for i in range(1):  # Dec 2026 starts on a Tuesday
        days += '<span></span>'
    for d in range(1, 32):
        on = d == 1
        today = d == 12
        st = (f"background: {SAGE}; color: #10201A; font-weight: 700" if on else (f"color: {SAGE}; font-weight: 700" if today else f"color: {TXT}"))
        days += f'<button type="button" style="width: 40px; height: 40px; border-radius: 50%; border: 0; justify-self: center; font-size: 14px; {"background: transparent;" if not on else ""} {st}">{d}</button>'
    wk = "".join(f'<span style="text-align: center; font-size: 12px; color: {MUTED}">{d}</span>' for d in "MTWTFSS")
    dlg = (f'<div style="position: absolute; inset: 0; background: rgba(0,0,0,0.6)"></div>'
           f'<div role="dialog" aria-label="Start date" style="position: absolute; left: 24px; right: 24px; top: 200px; background: {SURF}; border-radius: 24px; padding: 20px; display: flex; flex-direction: column; gap: 14px">'
           f'<div style="font-size: 12px; color: {MUTED}">Start date</div><div style="font-size: 24px; font-weight: 650; white-space: nowrap">Tue, 1 Dec 2026</div>'
           f'<div style="height: 1px; background: {LINE}"></div>'
           f'<div style="display: flex; align-items: center; justify-content: space-between">{iconbtn("back", "Previous month")}<span style="font-weight: 600">December 2026</span>{iconbtn("chev", "Next month")}</div>'
           f'<div style="display: grid; grid-template-columns: repeat(7, 1fr); row-gap: 4px">{wk}{days}</div>'
           f'<div style="display: flex; gap: 10px; justify-content: flex-end">{btn("Cancel", "quiet", flex="0 0 auto")}{btn("OK", flex="0 0 96px", href="V3-Period.dc.html")}</div></div>')
    base = page("Spends", spends_body(), H, navtab="Spends")
    return base.replace("\n</div>\n</x-dc>", dlg + "\n</div>\n</x-dc>", 1).replace("<title>Spends</title>", "<title>Pick a date</title>")

# ------------------------------------------------------------------ New category, colour
SW = ["#FF9F6B", "#F2C14E", "#B9E66A", "#5FD4C8", "#6FC3FF", "#7AA7FF", "#B49CFF", "#F08BC0"]

@screen("V3-New-category.dc.html", "New category: round colours, custom colour, plain Fixed", 1120)
def new_category():
    sw = "".join(f'<button type="button" aria-label="Colour {c}" aria-pressed="{"true" if c == "#6FC3FF" else "false"}" style="width: 32px; height: 32px; border-radius: 50%; padding: 0; background: {c}; flex-shrink: 0; '
                 f'border: 0; {"box-shadow: 0 0 0 2px " + BG + ", 0 0 0 4px " + TXT if c == "#6FC3FF" else ""}"></button>' for c in SW)
    sw += (f'<a href="V3-Colour-picker.dc.html" aria-label="Pick your own colour" style="width: 32px; height: 32px; border-radius: 50%; flex-shrink: 0; '
           f'background: conic-gradient(#FF6B6B, #FFD166, #9ED6B0, #6FC3FF, #B49CFF, #FF6B6B); display: flex; align-items: center; justify-content: center">'
           f'<span style="width: 18px; height: 18px; border-radius: 50%; background: {SURF}; display: flex; align-items: center; justify-content: center">{ic("plus", TXT, 12, 2.6)}</span></a>')
    icons = ["food", "cart", "home", "bolt", "repeat", "spark", "car", "bag", "heart", "film", "plane", "fuel", "gift", "book",
             "brief", "trend", "bank", "card", "wallet", "cash", "shield", "coins", "key", "piggy", "people2", "chart", "dots", "tag"]
    it = "".join(f'<button type="button" aria-label="Icon {n}" style="width: 44px; height: 44px; border-radius: 13px; border: 0; padding: 0; justify-self: center; '
                 f'background: #6FC3FF{"40" if n == "plane" else "1C"}; display: flex; align-items: center; justify-content: center; '
                 f'{"box-shadow: 0 0 0 2px #6FC3FF;" if n == "plane" else ""}">{ic(n, "#6FC3FF", 20)}</button>' for n in icons)
    fixed = (f'<div style="font-size: 13px; color: {SUB}">Same amount every month, like rent. Enter that amount.</div>'
             + inputf("Every month", "₹22,000"))
    body = (topbar("New category", None, "", "V3-Spends.dc.html")
            + seg(["Category", "Tag"], "Category")
            + inputf("Name", "Travel")
            + caption("Colour") + f'<div style="display: flex; justify-content: space-between; align-items: center; padding: 0 2px">{sw}</div>'
            + caption("Icon") + f'<div style="display: grid; grid-template-columns: repeat(7, 1fr); gap: 8px 0">{it}</div>'
            + caption("Kind") + seg(["Spending", "Income"], "Spending")
            + caption("Monthly budget") + seg(["Amount", "Fixed", "None"], "Fixed") + fixed)
    return page("New category", body, 1120, footer=btn("Create category"))

@screen("V3-Colour-picker.dc.html", "Your own colour")
def colour_picker():
    inner = (f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Your own colour</h2>'
             f'<div role="img" aria-label="Shade picker" style="position: relative; height: 200px; border-radius: 16px; background: linear-gradient(to top, #000, transparent), linear-gradient(to right, #fff, #2E7BFF)">'
             f'<span style="position: absolute; left: 62%; top: 26%; width: 22px; height: 22px; border-radius: 50%; border: 3px solid #fff; box-shadow: 0 0 0 1px rgba(0,0,0,0.4); transform: translate(-50%, -50%)"></span></div>'
             f'<div role="slider" aria-label="Hue" aria-valuenow="218" style="position: relative; height: 20px; border-radius: 10px; background: linear-gradient(to right, #f00, #ff0, #0f0, #0ff, #00f, #f0f, #f00)">'
             f'<span style="position: absolute; left: 60%; top: 50%; width: 24px; height: 24px; border-radius: 50%; background: #2E7BFF; border: 3px solid #fff; transform: translate(-50%, -50%)"></span></div>'
             f'<div style="display: flex; align-items: center; gap: 12px"><span style="width: 40px; height: 40px; border-radius: 50%; background: #7AA7FF; flex-shrink: 0"></span>'
             f'<label style="flex: 1; display: flex; align-items: center; gap: 8px; height: 48px; padding: 0 14px; border-radius: 14px; background: {BG}; border: 1px solid {LINE}">'
             f'<span style="color: {MUTED}">#</span><input value="7AA7FF" aria-label="Hex colour" style="flex: 1; background: transparent; border: 0; color: {TXT}; font-size: 15px; letter-spacing: 1px"></label></div>'
             f'<div style="font-size: 12px; color: {MUTED}">Text and icons on this colour stay readable: the app checks the contrast.</div>'
             f'<div style="display: flex; gap: 10px">{btn("Cancel", "ghost", flex="0 0 110px", href="V3-New-category.dc.html")}{btn("Use colour", href="V3-New-category.dc.html")}</div>')
    base = page("New category", "", H)
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>New category</title>", "<title>Your own colour</title>")

# ------------------------------------------------------------------ Wealth
def wealth_body():
    right = iconbtn("cal", "Change period", "V3-Period.dc.html") + iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("plus", "Add to wealth", "V3-Add-wealth.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    pts = [36, 37, 39, 40, 42, 41, 45, 47, 46, 50, 53, 52, 56, 60, 61, 63]
    put = [36, 37, 38, 39, 40, 41, 41, 43, 44, 44, 46, 47, 47, 49, 51, 52]
    def path(v):
        return " ".join(f"{'M' if i == 0 else 'L'}{i * 343 / (len(v) - 1):.0f} {80 - (x - 36) * 2.6:.0f}" for i, x in enumerate(v))
    chart = (f'<svg role="img" aria-label="Net worth over the last year" width="100%" height="84" viewBox="0 0 343 84" preserveAspectRatio="none">'
             f'<path d="{path(put)}" fill="none" stroke="{MUTED}" stroke-width="1.5" stroke-dasharray="4 4"/>'
             f'<path d="{path(pts)} L343 84 L0 84 Z" fill="{SAGE}18"/><path d="{path(pts)}" fill="none" stroke="{SAGE}" stroke-width="2.2"/></svg>')
    nw = card(f'<a href="V3-Networth.dc.html" style="display: flex; justify-content: space-between; align-items: center"><span style="font-size: 13px; color: {MUTED}">Net worth · all time</span>'
              f'<span aria-label="Where the number comes from" style="width: 32px; height: 32px; border-radius: 16px; background: {SURF2}; display: flex; align-items: center; justify-content: center">{ic("arrow", TXT, 16)}</span></a>'
              + hero("₹8,46,210", 36)
              + stats3([("Grew", "+₹1,12,400", SAGE), ("Put in", "₹78,000", TXT), ("Market", "+₹34,400", SAGE)])
              + chart + f'<div style="display: flex; gap: 14px; font-size: 12px; color: {MUTED}"><span><span style="color: {SAGE}">━</span> Worth</span><span>┅ Put in</span><span style="flex: 1; text-align: right">Aug 2025 to Dec 2026, from your import</span></div>', 16, 12)
    banks = card(rows([
        (btile("H", BLUE), "Salary account", "from SMS, 10 Dec", f'{amt("₹2,31,500")}{ic("chev", MUTED, 16)}', {"href": "V3-Bank-sheet.dc.html"}),
        (btile("K", RED), "Rent account", f'by hand · <span style="color: {SAGE}">emergency</span>', f'{amt("₹1,20,000")}{ic("chev", MUTED, 16)}', {"href": "V3-Bank-sheet.dc.html"}),
        (btile("S", "#6FC3FF"), "SBI 6630", "from SMS, 8 Dec", f'{amt("₹10,818")}{ic("chev", MUTED, 16)}', {"href": "V3-Bank-sheet.dc.html"}),
        (btile("", "#E0A060", 36, "cash"), "Cash", f'by hand · <span style="color: {SAGE}">emergency</span>', f'{amt("₹8,000")}{ic("chev", MUTED, 16)}', {"href": "V3-Bank-sheet.dc.html"}),
    ]), 4, 0, "padding: 2px 16px")
    types = card(rows([
        (tile("trend", "#7AD3A8"), "Mutual funds", "3 funds · 38%", amt("₹3,21,400")),
        (tile("lock", "#E8C07A"), "Fixed deposit", "1 deposit · 12%", amt("₹1,00,000")),
        (tile("shield", "#6FC3FF"), "EPF and VPF", "6%", amt("₹54,492")),
    ]), 4, 0, "padding: 2px 16px")
    em = card(f'<div style="display: flex; align-items: center; gap: 10px">{ic("shield", SAFF, 20)}<span style="flex: 1; font-weight: 600">Emergency money</span>{money("4.6 of 6 months", 13, 600, SAFF)}</div>'
              + f'<div style="height: 8px; border-radius: 4px; background: {LINE}; overflow: hidden"><div style="width: 76%; height: 100%; background: {SAFF}; border-radius: 4px"></div></div>'
              + f'<div style="font-size: 13px; color: {SUB}">₹1,60,000 marked, against ₹2,10,000: 6 × your ₹35,000 monthly budget.</div>', 16, 10)
    return (topbar("Wealth", "All time", right) + nw + caption("Bank accounts and cash", f'<span style="font-size: 12px; color: {MUTED}">tap to edit</span>') + banks
            + caption("Investments") + types + em)

@screen("V3-Wealth.dc.html", "Wealth: arrow, small add icon, editable balances", 1290)
def wealth():
    return page("Wealth", wealth_body(), 1290, navtab="Wealth", fab_on=True)

@screen("V3-Bank-sheet.dc.html", "A bank balance: edit, emergency, remove")
def bank_sheet():
    inner = (f'<div style="display: flex; align-items: center; gap: 12px">{btile("K", RED, 40)}<div style="flex: 1"><div style="font-size: 18px; font-weight: 650">Rent account</div>'
             f'<div style="font-size: 12px; color: {MUTED}">Bank account · full name in Settings</div></div>{iconbtn("x", "Close", "V3-Wealth.dc.html")}</div>'
             + inputf("Name shown in the app", "Rent account")
             + inputf("Balance", "₹1,20,000")
             + f'<div style="display: flex; align-items: center; gap: 8px; font-size: 13px; color: {MUTED}">Last SMS balance ₹1,18,450 on 10 Dec<span style="flex: 1"></span>{link("Use it")}</div>'
             + card(rows([
                 (ic("shield", SAFF, 20), "Emergency money", "Counts toward your 6 months", switch(True, "Emergency money")),
                 (ic("trend", SAGE, 20), "Count in net worth", None, switch(True, "Count in net worth")),
             ]), 4, 0, f"padding: 2px 16px; background: {SURF2}")
             + f'<div style="display: flex; gap: 10px">{btn("Remove", "danger", flex="0 0 120px", icon="trash")}{btn("Save", href="V3-Wealth.dc.html")}</div>')
    base = page("Wealth", wealth_body(), H, navtab="Wealth")
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>Wealth</title>", "<title>Bank balance</title>")

@screen("V3-Add-wealth.dc.html", "Add to wealth: every type has an icon", 1180)
def add_wealth():
    groups = [("Market", [("Stocks", "chart", "#7AA7FF"), ("Mutual fund or SIP", "trend", "#7AD3A8"), ("ETFs", "chart", "#6FC3FF"),
                          ("Government bonds", "building", "#E8C07A"), ("Corporate bonds", "brief", "#C59BFF"), ("Sovereign gold bonds", "gold", "#F2C14E")]),
              ("Cash and deposits", [("Savings account", "bank", "#7AA7FF"), ("Cash at home", "cash", "#E0A060"), ("Fixed deposit", "lock", "#E8C07A"),
                                     ("Recurring deposit", "repeat", "#5FD4C8"), ("Post office schemes", "post", "#FF9F6B"), ("Money lent", "handcoin", "#B9E66A")]),
              ("Retirement", [("EPF and VPF", "shield", "#6FC3FF"), ("PPF", "piggy", "#F08BC0"), ("NPS", "umbrella", "#B49CFF")]),
              ("Other", [("Gold or silver", "gold", "#F2C14E"), ("Property", "home", "#E8C07A"), ("Crypto", "bitcoin", "#FF9F6B"),
                         ("Insurance with returns", "shield", "#5FD4C8"), ("P2P lending", "people2", "#B9E66A"), ("Your own type", "plus", SUB)])]
    body = topbar("Add to wealth", None, "", "V3-Wealth.dc.html")
    body += (f'<label style="display: flex; align-items: center; gap: 10px; height: 44px; padding: 0 14px; border-radius: 12px; background: {SURF}; border: 1px solid {LINE}">{ic("search", MUTED, 18)}'
             f'<input placeholder="Search, e.g. bonds" aria-label="Search types" style="flex: 1; background: transparent; border: 0; color: {TXT}; font-size: 15px"></label>')
    for g, items in groups:
        tiles = [grid_tile(n, icon=i, colour=c, dashed=(n == "Your own type")) for n, i, c in items]
        body += caption(g) + card(grid(tiles, 3, 6), 12, 0)
    return page("Add to wealth", body, 1180)

# ------------------------------------------------------------------ Accounts
def accounts_body():
    flag = card(f'<div style="display: flex; align-items: center; gap: 10px">{ic("flag", SAFF, 20)}<span style="flex: 1; font-weight: 600">2 might be duplicates</span></div>'
                + f'<div style="font-size: 13px; color: {SUB}">HDFC Card 7731 has 3 transactions, all from the import. It may be your HDFC Card 4417.</div>'
                + f'<div style="display: flex; gap: 8px">{btn("Not the same", "ghost")}{btn("Merge", icon="merge")}</div>', 16, 10, f"border: 1px solid {SAFF}55")
    banks = card(rows([
        (btile("H", BLUE), "Salary account", "HDFC Savings 2207 · 412 transactions", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
        (btile("K", RED), "Rent account", "Kotak 1188 · 96 transactions", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
        (btile("S", "#6FC3FF"), "SBI 6630", "208 transactions · seen 8 Dec", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
    ]), 4, 0, "padding: 2px 16px")
    cards = card(rows([
        (btile("", BLUE, 36, "card"), "Everyday card", "HDFC Card 4417 · 1,204 transactions", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
        (btile("", "#FF9F6B", 36, "card"), "ICICI Card 9021", "388 transactions · seen 12 Dec", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
        (btile("", BLUE, 36, "card"), "HDFC Card 7731", f'<span style="color: {SAFF}">Maybe the same as Everyday card</span> · 3', ic("chev", MUTED, 18), {"href": "V3-Account-delete.dc.html"}),
        (btile("", "#5FD4C8", 36, "card"), "AU Card 5562", "41 transactions · seen 30 Nov", ic("chev", MUTED, 18), {"href": "V3-Account-edit.dc.html"}),
    ]), 4, 0, "padding: 2px 16px")
    other = card(rows([(btile("", "#E0A060", 36, "cash"), "Cash", "Wallet you set by hand", ic("chev", MUTED, 18))]), 4, 0, "padding: 2px 16px")
    body = (topbar("Accounts", "Settings", iconbtn("plus", "Add an account"), "V3-Settings.dc.html") + flag
            + caption("Bank accounts") + banks + caption("Credit cards") + cards + caption("Wallets and cash") + other)
    return body

@screen("V3-Accounts.dc.html", "Settings → Accounts: banks and cards, duplicates flagged", 1080)
def accounts():
    return page("Accounts", accounts_body(), 1080)

@screen("V3-Account-edit.dc.html", "Edit an account: alias, bank or card", 1000)
def account_edit():
    body = (topbar("Edit account", None, "", "V3-Accounts.dc.html")
            + card(f'<div style="font-size: 12px; color: {MUTED}">Original name, from SMS</div><div style="font-size: 15px; font-weight: 500">HDFC Bank Card XX4417</div>'
                   f'<div style="font-size: 12px; color: {MUTED}">Only shown here. Everywhere else you see the name below.</div>', 14, 4, f"background: {SURF2}")
            + inputf("Name shown in the app", "Everyday card")
            + caption("Kind") + seg(["Bank", "Credit card", "Wallet", "Cash"], "Credit card")
            + f'<div style="font-size: 13px; color: {SUB}">Money paid into a credit card is a bill payment or a refund, never income.</div>'
            + inputf("Last 4 digits", "4417")
            + card(rows([
                (ic("trend", SAGE, 20), "Count in net worth", "Card dues are taken off", switch(True, "Count in net worth")),
                (ic("shield", MUTED, 20), "Emergency money", "Only for bank accounts and cash", switch(False, "Emergency money")),
            ]), 4, 0, "padding: 2px 16px")
            + f'<a href="V3-Account-merge.dc.html" style="display: flex; align-items: center; gap: 10px; height: 48px; font-weight: 600">{ic("merge", SUB, 20)}Merge into another account</a>'
            + f'<a href="V3-Account-delete.dc.html" style="display: flex; align-items: center; gap: 10px; height: 48px; color: {RED}; font-weight: 600">{ic("trash", RED, 20)}Delete account</a>')
    return page("Edit account", body, 1000, footer=btn("Save"))

@screen("V3-Account-delete.dc.html", "Delete an account: move its transactions first")
def account_delete():
    def radio(t, sub, on):
        dot = (f'<span style="width: 22px; height: 22px; border-radius: 50%; border: 2px solid {SAGE if on else MUTED}; display: flex; align-items: center; justify-content: center; flex-shrink: 0">'
               + (f'<span style="width: 10px; height: 10px; border-radius: 50%; background: {SAGE}"></span>' if on else "") + '</span>')
        return (f'<button type="button" role="radio" aria-checked="{"true" if on else "false"}" style="display: flex; align-items: center; gap: 14px; min-height: 52px; background: transparent; border: 0; color: {TXT}; padding: 0; text-align: left">'
                f'{dot}<span><span style="display: block; font-size: 15px">{t}</span><span style="display: block; font-size: 12px; color: {MUTED}">{sub}</span></span></button>')
    inner = (f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Delete HDFC Card 7731?</h2>'
             f'<div style="font-size: 14px; color: {SUB}">It has <b style="color: {TXT}">3 transactions</b> and <b style="color: {TXT}">1 repeating item</b>. Move them, and its balance history, to:</div>'
             f'<div role="radiogroup" style="display: flex; flex-direction: column">'
             + radio("Everyday card", "HDFC Card 4417 · same bank and kind", True) + radio("ICICI Card 9021", "Credit card", False)
             + radio("AU Card 5562", "Credit card", False) + radio("Delete them too", "Asks once more before deleting", False) + '</div>'
             + f'<div style="display: flex; gap: 10px">{btn("Cancel", "ghost", flex="0 0 110px", href="V3-Accounts.dc.html")}{btn("Move and delete", href="V3-Accounts.dc.html")}</div>')
    base = page("Accounts", accounts_body(), H)
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>Accounts</title>", "<title>Delete account</title>")

# ------------------------------------------------------------------ Category drill-down, Insights
def bars(vals, labels, hi, colour=SAFF, h=96):
    m = max(vals)
    cols = "".join(
        f'<div style="flex: 1; display: flex; flex-direction: column; align-items: center; gap: 4px; min-width: 0">'
        f'<div style="width: 100%; max-width: 22px; height: {round(h * v / m)}px; border-radius: 5px; background: {colour if i == hi else colour + "55"}"></div>'
        f'<span style="font-size: 11px; color: {TXT if i == hi else MUTED}">{labels[i]}</span></div>' for i, v in enumerate(vals))
    return f'<div role="img" aria-label="Month by month" style="display: flex; align-items: flex-end; gap: 6px; height: {h + 20}px">{cols}</div>'

@screen("V3-Category-detail.dc.html", "Tap a category, tag or account: month by month", 1100)
def category_detail():
    right = iconbtn("pencil", "Edit category") + iconbtn("cal", "Change period", "V3-Period.dc.html")
    top = card(f'<div style="display: flex; align-items: center; gap: 12px">{ctile("Food", 40)}<div style="flex: 1; min-width: 0">'
               f'<div style="font-size: 13px; color: {MUTED}">December so far</div>{hero("₹6,420", 28)}</div>'
               f'<div style="text-align: right"><div style="font-size: 12px; color: {MUTED}">Average</div>{money("₹7,180", 15)}</div></div>'
               + bars([6.8, 7.4, 8.1, 6.9, 7.6, 6.4], ["Jul", "Aug", "Sep", "Oct", "Nov", "Dec"], 5), 16, 14)
    tx = card(rows([
        (ctile("Food"), "Swiggy", "Today, 1:42 PM · Everyday card", amt("−₹450")),
        (ctile("Food"), "Zomato", "10 Dec · Everyday card", amt("−₹612")),
        (ctile("Food"), "Third Wave Coffee", "9 Dec · ICICI Card 9021", amt("−₹320")),
        (ctile("Food"), "Swiggy", "7 Dec · Everyday card", amt("−₹540")),
    ]), 4, 0, "padding: 2px 16px")
    body = (topbar("Food", "Category", right, "V3-Spends.dc.html") + top
            + tabs(["Spends", "Payees", "Tags"], "Spends") + caption("22 spends", f'<span style="font-size: 12px; color: {MUTED}">newest first</span>') + tx)
    return page("Food", body, 1100, fab_on=True, navtab="Spends")

@screen("V3-Insights.dc.html", "Insights: fixed costs match Spends", 1180)
def insights():
    right = iconbtn("cal", "Change period", "V3-Period.dc.html") + iconbtn("eye", "Hide amounts", "V3-Hide.dc.html") + iconbtn("gear", "Settings", "V3-Settings.dc.html")
    month = card(f'<div style="font-size: 13px; color: {MUTED}">Spent each month</div>'
                 + bars([31.2, 33.8, 36.1, 34.4, 35.9, 21.6], ["Jul", "Aug", "Sep", "Oct", "Nov", "Dec"], 5)
                 + stats3([("Average", "₹34,280", TXT), ("Saved", "38%", SAGE), ("Budget", "₹35,000", TXT)]), 16, 14)
    split = card(rows([
        (tile("lock", "#E8C07A"), "Fixed costs", "Rent · same as Spends", amt("₹22,000", sub="every month")),
        (tile("repeat", "#5FD4C8"), "Subscriptions", "Netflix, AI tools, phone", amt("₹4,397", sub="a month")),
        (tile("trend", SAGE), "Investments", "SIPs and RD", amt("₹18,000", sub="a month")),
        (tile("pie", SAFF), "Everything else", "Food, travel, shopping", amt("₹12,200", sub="this month")),
    ]), 4, 0, "padding: 2px 16px")
    pay = card(rows([
        (ctile("Food"), "Swiggy", "14 orders this month", amt("₹3,840")),
        (ctile("Groceries"), "D-Mart", "5 visits", amt("₹3,344")),
        (ctile("AI tools"), "AI tools", "2 subscriptions", amt("₹3,400")),
    ]), 4, 0, "padding: 2px 16px")
    body = (topbar("Insights", "Last 6 months", right) + month + caption("Where the money goes") + split
            + caption("Top payees", link("All")) + pay)
    return page("Insights", body, 1180, navtab="Insights", fab_on=True)

# ------------------------------------------------------------------ Round 3 recheck additions
@screen("V3-Add-transfer.dc.html", "Add a transfer: from, to, when; no category", 900)
def add_transfer():
    body = (topbar("Add", None, link("Clear", colour=SUB), "V3-Home.dc.html")
            + seg(["Expense", "Income", "Transfer"], "Transfer").replace(">Expense<", '><a href="V3-Add-expense.dc.html">Expense</a><').replace(">Income<", '><a href="V3-Add-income.dc.html">Income</a><')
            + f'<div style="display: flex; align-items: baseline; justify-content: center; gap: 4px; padding: 8px 0 2px"><span style="{SERIF}; font-size: 26px; color: {MUTED}">₹</span>{hero("12,400", 48, BLUE)}</div>'
            + field("From", "Salary account", btile("H", BLUE, 32))
            + f'<div style="display: flex; justify-content: center; margin: -6px 0">{iconbtn("swap", "Swap from and to")}</div>'
            + field("To", "Everyday card", btile("", BLUE, 32, "card"))
            + f'<div style="font-size: 13px; color: {SUB}">Paying a credit card counts as a bill payment. Not spending, not income.</div>'
            + field("When", "Today, 11:05 AM", tile("clock", SUB, 32), href="V3-Date-pick.dc.html")
            + card(rows([
                (ic("note", MUTED, 20), "Card bill, December", "Note", ic("chev", MUTED, 18)),
                (ic("repeat", MUTED, 20), "Every month on the 5th, 10:00 AM", "Repeat", ic("chev", MUTED, 18), {"href": "V3-Repeat.dc.html"}),
            ]), 4, 0, "padding: 2px 16px"))
    return page("Add a transfer", body, 900, footer=btn("Save transfer"))

@screen("V3-Settings.dc.html", "Settings: the gear on every main screen opens it", 1000)
def settings():
    def r(icon, col, t, sub, href="#"):
        return (tile(icon, col, 36), t, sub, ic("chev", MUTED, 18), {"href": href})
    money_ = card(rows([
        r("bank", BLUE, "Accounts", "Banks, cards, cash · names, merge, delete", "V3-Accounts.dc.html"),
        r("pie", SAFF, "Categories and tags", "Spending and income categories, your tags", "V3-New-category.dc.html"),
        r("sliders", SAGE, "Budget", "₹35,000 a month · starts on the 1st"),
        r("repeat", "#5FD4C8", "Repeating items", "Rent, subscriptions, SIPs, salary"),
    ]), 4, 0, "padding: 2px 16px")
    data = card(rows([
        r("sms", "#FF9F6B", "Bank SMS", "Which banks to read · 6 on"),
        r("upload", "#B49CFF", "Import from Axio", "Last import 11 Dec · 1,912 rows"),
        r("cloud", "#6FC3FF", "Backup to Google Drive", "Every night at 2:00 AM · encrypted"),
    ]), 4, 0, "padding: 2px 16px")
    app_ = card(rows([
        r("eye", SUB, "Hide amounts", "Wealth, spends, transactions", "V3-Hide.dc.html"),
        r("info", SUB, "About Track-it", "Version 0.2 · open source"),
    ]), 4, 0, "padding: 2px 16px")
    body = (topbar("Settings", None, "", "V3-Home.dc.html") + caption("Your money") + money_ + caption("Data") + data + caption("App") + app_)
    return page("Settings", body, 1000)

@screen("V3-Account-merge.dc.html", "Merge any two accounts you pick")
def account_merge():
    def radio(t, sub, on):
        dot = (f'<span style="width: 22px; height: 22px; border-radius: 50%; border: 2px solid {SAGE if on else MUTED}; display: flex; align-items: center; justify-content: center; flex-shrink: 0">'
               + (f'<span style="width: 10px; height: 10px; border-radius: 50%; background: {SAGE}"></span>' if on else "") + '</span>')
        return (f'<button type="button" role="radio" aria-checked="{"true" if on else "false"}" style="display: flex; align-items: center; gap: 14px; min-height: 52px; background: transparent; border: 0; color: {TXT}; padding: 0; text-align: left">'
                f'{dot}<span><span style="display: block; font-size: 15px">{t}</span><span style="display: block; font-size: 12px; color: {MUTED}">{sub}</span></span></button>')
    inner = (f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Merge HDFC Card 7731 into…</h2>'
             f'<div role="radiogroup" style="display: flex; flex-direction: column">'
             + radio("Everyday card", "HDFC Card 4417 · same bank and kind", True) + radio("ICICI Card 9021", "Credit card", False)
             + radio("AU Card 5562", "Credit card", False) + '</div>'
             + card(f'<div style="font-size: 14px; color: {SUB}; line-height: 1.5">Moves <b style="color: {TXT}">3 transactions</b>, <b style="color: {TXT}">1 repeating item</b> and the balance history. '
                    f'New SMS for HDFC Card 7731 will go to Everyday card from now on.</div>', 14, 0, f"background: {SURF2}")
             + f'<div style="display: flex; gap: 10px">{btn("Cancel", "ghost", flex="0 0 110px", href="V3-Account-edit.dc.html")}{btn("Merge", href="V3-Accounts.dc.html", icon="merge")}</div>')
    base = page("Accounts", accounts_body(), H)
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>Accounts</title>", "<title>Merge accounts</title>")

@screen("V3-Hide.dc.html", "The eye: choose what to hide")
def hide():
    inner = (f'<h2 style="margin: 0; font-size: 18px; font-weight: 650">Hide amounts</h2>'
             + f'<div style="font-size: 13px; color: {SUB}">Tap the eye to turn hiding on or off. It hides what you tick here.</div>'
             + card(rows([
                 (ic("trend", SAGE, 20), "Wealth", "Net worth, balances, investments", switch(True, "Hide wealth")),
                 (ic("pie", SAFF, 20), "Spends", "Budget, totals; shows percent instead", switch(True, "Hide spends")),
                 (ic("list", SUB, 20) if "list" in P else ic("note", SUB, 20), "Transactions", "Amounts in lists", switch(False, "Hide transactions")),
             ]), 4, 0, f"padding: 2px 16px; background: {SURF2}")
             + f'<div style="display: flex">{btn("Done", href="V3-Home.dc.html")}</div>')
    base = page("Home", home_body(), H, navtab="Home")
    return base.replace("\n</div>\n</x-dc>", sheet(inner) + "\n</div>\n</x-dc>", 1).replace("<title>Home</title>", "<title>Hide amounts</title>")

@screen("V3-Search.dc.html", "Search: payee, note, category, tag or amount", 900)
def search():
    field_ = (f'<label style="display: flex; align-items: center; gap: 10px; height: 48px; padding: 0 14px; border-radius: 14px; background: {SURF}; border: 1px solid {SAGE}">{ic("search", MUTED, 18)}'
              f'<input value="swig" aria-label="Search" style="flex: 1; min-width: 0; background: transparent; border: 0; color: {TXT}; font-size: 16px">{ic("x", MUTED, 18)}</label>')
    chips = f'<div style="display: flex; gap: 8px; overflow: hidden">{chip("All time", True)}{chip("Spends")}{chip("Income")}{chip("Transfers")}</div>'
    res = card(rows([
        (ctile("Food"), "Swiggy", "Today, 1:42 PM · Everyday card", amt("−₹450")),
        (ctile("Food"), "Swiggy", "7 Dec · Everyday card", amt("−₹540")),
        (ctile("Food"), "Swiggy Instamart", "2 Dec · ICICI Card 9021", amt("−₹1,120")),
        (ctile("Food"), "Swiggy", "28 Nov · Everyday card", amt("−₹386")),
    ]), 4, 0, "padding: 2px 16px")
    body = (topbar("Search", None, "", "V3-Home.dc.html") + field_ + chips
            + caption("62 results · ₹24,180 in all", f'<span style="font-size: 12px; color: {MUTED}">newest first</span>') + res)
    return page("Search", body, 900)

@screen("V3-Networth.dc.html", "The arrow on Wealth: where net worth comes from", 1000)
def networth():
    src = lambda t, c: f'<span style="color: {c}">{t}</span>'
    parts = card(rows([
        (btile("H", BLUE), "Salary account", "Bank · " + src("SMS, 10 Dec", SUB), amt("₹2,31,500")),
        (btile("K", RED), "Rent account", "Bank · " + src("set by you, 2 Dec", SUB), amt("₹1,20,000")),
        (tile("trend", "#7AD3A8"), "Mutual funds", "3 funds · " + src("values you added", SUB), amt("₹3,21,400")),
        (tile("lock", "#E8C07A"), "Fixed deposit", "Matures Mar 2027", amt("₹1,00,000")),
        (btile("", BLUE, 36, "card"), "Everyday card dues", "Card · " + src("SMS, 12 Dec", SUB), amt("−₹18,240", RED)),
    ]), 4, 0, "padding: 2px 16px")
    missing = card(rows([(btile("S", "#6FC3FF"), "ICICI Card 9021", "No dues known yet · tap to set", ic("chev", MUTED, 18))]), 4, 0, "padding: 2px 16px")
    body = (topbar("Net worth", "Where the number comes from", "", "V3-Wealth.dc.html")
            + card(hero("₹8,46,210", 36) + f'<div style="font-size: 13px; color: {SUB}">Everything you own, minus card dues. Each line says where its number came from.</div>', 16, 8)
            + caption("Counted") + parts + caption("Not counted yet") + missing)
    return page("Net worth", body, 1000)

ORDER = ["V3-Home", "V3-Add-expense", "V3-Add-income", "V3-Repeat", "V3-Review", "V3-Review-credit",
         "V3-Category-sheet", "V3-Spends", "V3-Period", "V3-Date-pick", "V3-New-category", "V3-Colour-picker",
         "V3-Category-detail", "V3-Insights", "V3-Wealth", "V3-Bank-sheet", "V3-Add-wealth", "V3-Accounts", "V3-Account-edit", "V3-Account-merge", "V3-Account-delete",
         "V3-Add-transfer", "V3-Settings", "V3-Hide", "V3-Search", "V3-Networth"]

def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "project")
    os.makedirs(out, exist_ok=True)
    for path, (title, h, fn) in SCREENS.items():
        open(os.path.join(out, path), "w").write(fn())
    print(len(SCREENS), "screens")

if __name__ == "__main__":
    main()
