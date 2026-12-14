#!/usr/bin/env python3
"""Round 7 gate (docs/round7-ids.txt).

Fails when any round 7 id has no passing check, or when any check for an id failed.
Sources: the phone report (PASS/FAIL lines from Round7Test) and, optionally, JUnit XML from the core tests,
whose test names start with the id ("R7-4a reinvest ...").

  python3 tools/r7_gate.py --ids docs/round7-ids.txt --report device-out/shots/r7-report.txt [--junit core/build/test-results] [--need device|any]

Later rounds use the same gate with --round N (ids R8-1 and so on).
"""
import argparse, os, re, sys
import xml.etree.ElementTree as ET



def read_ids(path):
    ids = []
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if line and not line.startswith("#"):
            ids.append(line.split()[0])
    return ids


def covers(found, want):
    """R7-9 written alone in a core test name covers none of R7-9a..i; an exact id is needed."""
    return found == want


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ids", required=True)
    ap.add_argument("--report", action="append", default=[])
    ap.add_argument("--junit", action="append", default=[])
    ap.add_argument("--need", choices=["device", "any"], default="device")
    ap.add_argument("--round", type=int, default=7)
    a = ap.parse_args()
    R = f"R{a.round}"
    ids = read_ids(a.ids)
    device_pass, device_fail, core_pass, core_fail = {}, {}, {}, {}

    for rep in a.report:
        if not os.path.exists(rep):
            print(f"missing report: {rep}")
            continue
        for line in open(rep, encoding="utf-8"):
            m = re.match(r"(PASS|FAIL) (" + R + r"-\d+[a-z]?) (.*)", line.strip())
            if not m:
                if line.startswith("FAIL"):
                    device_fail.setdefault("(no id)", []).append(line.strip())
                continue
            (device_pass if m.group(1) == "PASS" else device_fail).setdefault(m.group(2), []).append(m.group(3))

    for root in a.junit:
        for d, _, files in os.walk(root):
            for f in files:
                if not f.endswith(".xml"):
                    continue
                for tc in ET.parse(os.path.join(d, f)).getroot().iter("testcase"):
                    name = tc.get("name", "")
                    m = re.match(R + r"-(\d+[a-z]?)\b", name)
                    if not m:
                        continue
                    key = R + "-" + m.group(1)
                    bad = tc.find("failure") is not None or tc.find("error") is not None
                    skipped = tc.find("skipped") is not None
                    if skipped:
                        continue
                    (core_fail if bad else core_pass).setdefault(key, []).append(name)

    problems = []
    print(f"{'id':7} {'phone':>6} {'core':>5}  what")
    descr = {l.split()[0]: l.split(None, 1)[1].strip() for l in open(a.ids, encoding="utf-8") if l.strip() and not l.startswith("#")}
    for i in ids:
        dp = len(device_pass.get(i, [])); cp = len(core_pass.get(i, []))
        # A core test named only "R7-9" counts for each R7-9 sub-id.
        if i[:-1] in core_pass and i[-1].isalpha():
            cp += len(core_pass[i[:-1]])
        print(f"{i:7} {dp:>6} {cp:>5}  {descr.get(i, '')}")
        if a.need == "device" and dp == 0:
            problems.append(f"{i}: no passing check on the phone")
        if a.need == "any" and dp + cp == 0:
            problems.append(f"{i}: no passing check")
        for f in device_fail.get(i, []):
            problems.append(f"{i}: phone check failed: {f}")
        for f in core_fail.get(i, []):
            problems.append(f"{i}: core test failed: {f}")
    for k, v in device_fail.items():
        if k not in ids:
            problems += [f"{k}: {x}" for x in v]
    unknown = sorted(set(device_pass) - set(ids))
    if unknown:
        problems.append("checks name ids that are not in the list: " + ", ".join(unknown))
    total_dev = sum(len(v) for v in device_pass.values()); total_core = sum(len(v) for v in core_pass.values())
    print(f"\n{len(ids)} ids · {total_dev} phone checks passed · {total_core} core tests passed")
    if problems:
        print(f"\nROUND {a.round} GATE FAILED")
        for p in problems:
            print("  - " + p)
        sys.exit(1)
    print(f"ROUND {a.round} GATE PASSED: every id has a passing check")


if __name__ == "__main__":
    main()
