#!/usr/bin/env python3
"""Turns the canvas screens made by gen_v3.py into plain HTML pages under design/v3/screens (411 dp wide)."""
import re, sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from gen_v3 import ORDER as order
src, dst = sys.argv[1], sys.argv[2]
os.makedirs(dst, exist_ok=True)
def name(n): return "%02d-%s.html" % (order.index(n) + 1, n[3:])
for n in order:
    s = open(f"{src}/{n}.dc.html").read()
    title = re.search(r"<title>(.*?)</title>", s).group(1)
    helm = re.search(r"<helmet>(.*?)</helmet>", s, re.S).group(1).strip()
    body = re.search(r"</helmet>(.*?)</x-dc>", s, re.S).group(1).strip()
    body = re.sub(r'href="(V3-[A-Za-z-]+)\.dc\.html"', lambda m: f'href="{name(m.group(1))}"', body)
    open(f"{dst}/{name(n)}", "w").write(
        f'<!doctype html>\n<html lang="en">\n<head>\n<meta charset="utf-8">\n<meta name="viewport" content="width=411">\n'
        f'<title>Track-it · {title}</title>\n{helm}\n</head>\n<body>\n{body}\n</body>\n</html>\n')
print(len(order), "pages")
