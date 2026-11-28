#!/usr/bin/env python3
"""doctor/medians.json for urtv-data: aggregated, anonymous deciles for the app's «how your TV compares» line (core/Compare).

From a CSV export of the «doctor» tab: one value per install (its newest report), grouped by Android band and memory tier,
and a group is written only with MIN_INSTALLS (20) installs or more, so no single TV can be read back from it.

    python3 tools/medians.py doctor.csv > medians.json
"""
import csv
import json
import sys

csv.field_size_limit(10 * 1024 * 1024)
MIN_INSTALLS = 20
METRICS = {"k2_median_ms": ("K2", "median_ms", lambda r: r.get("n")), "jank_pct": ("S7", "jank_pct", lambda r: (r.get("frames") or 0) >= 10)}


def band(sdk):
    return "sdk21-25" if sdk < 26 else "sdk26-28" if sdk < 29 else "sdk29-30" if sdk < 31 else "sdk31+"


def deciles(v):
    v = sorted(v)
    return [v[min(len(v) - 1, int(len(v) * q / 10))] for q in range(1, 10)]


def build(rows):
    newest = {}
    for r in rows:
        key = r.get("install")
        if key and (key not in newest or (r.get("seen") or "") > (newest[key].get("seen") or "")):
            newest[key] = r
    groups = {}
    for r in newest.values():
        try:
            rep = json.loads(r.get("report_json") or "")
        except ValueError:
            continue
        checks = {c["id"]: c for c in rep.get("checks", [])}
        s1 = (checks.get("S1") or {}).get("raw") or {}
        g = band(int(rep.get("tv", {}).get("sdk", 0))) + "-" + (s1.get("tier") or "MID")
        for name, (cid, field, ok) in METRICS.items():
            raw = (checks.get(cid) or {}).get("raw") or {}
            if isinstance(raw.get(field), (int, float)) and ok(raw):
                groups.setdefault(g, {}).setdefault(name, []).append(raw[field])
    out = {}
    for g, ms in sorted(groups.items()):
        kept = {m: deciles(v) for m, v in ms.items() if len(v) >= MIN_INSTALLS}
        if kept:
            out[g] = kept
    return {"version": 1, "min_installs": MIN_INSTALLS, "groups": out}


def main():
    with open(sys.argv[1], newline="", encoding="utf-8") as f:
        print(json.dumps(build(list(csv.DictReader(f))), indent=1))


if __name__ == "__main__":
    main()
