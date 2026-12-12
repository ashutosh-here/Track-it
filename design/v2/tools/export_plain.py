#!/usr/bin/env python3
"""Turns the canvas screens made by gen_v2.py into plain HTML pages under design/v2/screens."""
import re, sys, os
src, dst = sys.argv[1], sys.argv[2]
order = ["V2-Setup-banks", "V2-Import-map", "V2-Accounts", "V2-Home", "V2-Home-hidden", "V2-Hide-amounts", "V2-Add",
         "V2-Category-picker", "V2-Review", "V2-Transfer", "V2-Spends", "V2-Drilldown", "V2-Search", "V2-Wealth",
         "V2-Networth", "V2-Insights"]
os.makedirs(dst, exist_ok=True)
for i, n in enumerate(order, 1):
    s = open(f"{src}/{n}.dc.html").read()
    title = re.search(r"<title>(.*?)</title>", s).group(1)
    helm = re.search(r"<helmet>(.*?)</helmet>", s, re.S).group(1).strip()
    body = re.search(r"</helmet>(.*?)</x-dc>", s, re.S).group(1).strip()
    body = re.sub(r'href="(V2-[A-Za-z-]+)\.dc\.html"', lambda m: 'href="%02d-%s.html"' % (order.index(m.group(1)) + 1, m.group(1)[3:]), body)
    open(f"{dst}/%02d-%s.html" % (i, n[3:]), "w").write(
        f'<!doctype html>\n<html lang="en">\n<head>\n<meta charset="utf-8">\n<meta name="viewport" content="width=390">\n'
        f'<title>Track-it · {title}</title>\n{helm}\n</head>\n<body>\n{body}\n</body>\n</html>\n')
