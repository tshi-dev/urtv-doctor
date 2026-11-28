#!/usr/bin/env python3
"""The weekly summary's input (owner addition 3): one of our Claude sessions reads this each week instead of an API call.

Reads a CSV export of the «doctor» tab (File > Download > CSV of that tab) and writes a compact, anonymised summary:
counts, models, Android versions, HOME causes, the most common problem signatures, the investigation loop's verdicts and
probes, which fixes hold per model, and the cost. It never writes an install id, a report code or hash, a city, a raw
report, or a date finer than the ISO week. Groups with fewer distinct installs than --min-installs (default 2) are folded
into «other» so that no single TV can be picked out.

    python3 tools/weekly_input.py doctor.csv                    # the 7 days before the newest row, Markdown
    python3 tools/weekly_input.py doctor.csv --week 2026-W48    # one ISO week
    python3 tools/weekly_input.py doctor.csv --json             # the same as JSON

Standard library only. Tests: tools/tests/test_weekly_input.py (made-up rows only).
"""
import argparse
import collections
import csv
import datetime as dt
import json
import statistics
import sys

csv.field_size_limit(10 * 1024 * 1024)

DROP = {"install", "code", "hash", "city", "report_json", "trail_json"}   # never copied out as they are


def parse_time(s):
    s = (s or "").strip()
    if not s:
        return None
    for f in ("%Y-%m-%dT%H:%M:%S.%fZ", "%Y-%m-%dT%H:%M:%SZ", "%Y-%m-%d %H:%M:%S", "%m/%d/%Y %H:%M:%S", "%d/%m/%Y %H:%M:%S", "%Y-%m-%d"):
        try:
            return dt.datetime.strptime(s, f)
        except ValueError:
            pass
    try:
        return dt.datetime.fromisoformat(s.replace("Z", "+00:00")).replace(tzinfo=None)
    except ValueError:
        return None


def iso_week(t):
    y, w, _ = t.isocalendar()
    return "%d-W%02d" % (y, w)


def load_json(s):
    try:
        return json.loads(s) if s else None
    except (ValueError, TypeError):
        return None


def fold_small(counter_by_install, k):
    """{name: set(installs)} -> [(name, installs)], small groups folded into 'other'"""
    out, other, other_n = [], set(), 0
    for name, inst in sorted(counter_by_install.items(), key=lambda x: (-len(x[1]), x[0])):
        if len(inst) >= k:
            out.append((name, len(inst)))
        else:
            other |= inst
            other_n += 1
    if other:
        out.append(("other (%d groups)" % other_n, len(other)))
    return out


def summarise(rows, week=None, k=2, top=15):
    for r in rows:
        r["_t"] = parse_time(r.get("seen")) or parse_time(r.get("received"))
    rows = [r for r in rows if r["_t"] is not None]
    if not rows:
        return {"period": None, "reports": 0}
    if week:
        rows = [r for r in rows if iso_week(r["_t"]) == week]
        period = week
    else:
        newest = max(r["_t"] for r in rows)
        start = newest - dt.timedelta(days=7)
        rows = [r for r in rows if r["_t"] > start]
        period = "%s to %s" % (iso_week(start), iso_week(newest))
    installs = {r.get("install", "") for r in rows}

    def by(field):
        d = collections.defaultdict(set)
        for r in rows:
            d[(r.get(field) or "?").strip()].add(r.get("install", ""))
        return fold_small(d, k)

    models = collections.defaultdict(set)
    for r in rows:
        models["%s %s" % (r.get("maker", "?"), r.get("model", "?"))].add(r.get("install", ""))

    sigs = collections.defaultdict(lambda: {"installs": set(), "models": collections.Counter(), "reports": 0})
    for r in rows:
        s = sigs[r.get("signature", "")]
        s["installs"].add(r.get("install", ""))
        s["models"]["%s %s" % (r.get("maker", "?"), r.get("model", "?"))] += 1
        s["reports"] += int(float(r.get("count") or 1))
    sig_list = []
    for sig, s in sorted(sigs.items(), key=lambda x: (-len(x[1]["installs"]), x[0])):
        if len(s["installs"]) < k:
            continue
        sig_list.append({"signature": sig, "installs": len(s["installs"]), "reports": s["reports"],
                         "models": [m for m, _ in s["models"].most_common(3) if len(models[m]) >= k]})
        if len(sig_list) >= top:
            break

    checks = collections.defaultdict(collections.Counter)
    measures = collections.defaultdict(list)
    fix_hold = collections.defaultdict(lambda: collections.defaultdict(lambda: [0, 0]))   # (model) -> home build -> [ok, problem]
    for r in rows:
        rep = load_json(r.get("report_json"))
        if not rep:
            continue
        for c in rep.get("checks", []):
            checks[c.get("id")][c.get("verdict")] += 1
            raw = c.get("raw") or {}
            if c.get("id") == "K2" and isinstance(raw.get("median_ms"), (int, float)) and raw.get("n"):
                measures["k2_median_ms"].append(raw["median_ms"])
            if c.get("id") == "S7" and isinstance(raw.get("jank_pct"), (int, float)) and raw.get("frames", 0) >= 10:
                measures["s7_jank_pct"].append(raw["jank_pct"])
            if c.get("id") == "N3" and isinstance(raw.get("speed_kbs"), (int, float)):
                measures["n3_speed_kbs"].append(raw["speed_kbs"])
        model = "%s %s" % (r.get("maker", "?"), r.get("model", "?"))
        build = str(r.get("home_build") or "").split(".")[0]
        if build and r.get("home_cause") not in ("not_installed", "", None):
            fix_hold[model][build][0 if r.get("home_cause") == "ok" else 1] += 1

    verdicts, sources, rounds, probes, agree = collections.Counter(), collections.Counter(), collections.Counter(), collections.Counter(), [0, 0]
    cost = 0.0
    for r in rows:
        if r.get("verdict_cause"):
            verdicts[r["verdict_cause"]] += 1
            sources[r.get("verdict_source") or "?"] += 1
            rounds[str(r.get("rounds") or 0)] += 1
            if r.get("rules_cause"):
                agree[0 if r["rules_cause"] == r["verdict_cause"] else 1] += 1
        for step in load_json(r.get("trail_json")) or []:
            for a in step.get("asked", []) if isinstance(step, dict) else []:
                params = a.get("params") or {}
                probes["%s(%s)" % (a.get("id"), ",".join(str(v) for v in params.values()))] += 1
        try:
            cost += float(r.get("cost_usd") or 0)
        except ValueError:
            pass

    return {
        "period": period,
        "reports": sum(int(float(r.get("count") or 1)) for r in rows),
        "rows": len(rows),
        "installs": len(installs),
        "with_urtv": len({r.get("install") for r in rows if str(r.get("urtv_installed")).lower() == "true"}),
        "doctor_builds": by("doctor_build"),
        "android": by("android"),
        "models": fold_small(models, k)[:top],
        "home_causes": by("home_cause"),
        "top_signatures": sig_list,
        "checks": {cid: dict(v) for cid, v in sorted(checks.items())},
        "medians": {m: {"n": len(v), "median": statistics.median(v)} for m, v in sorted(measures.items()) if len(v) >= k},
        "home_fix_by_model": {m: {b: {"ok": v[0], "problem": v[1]} for b, v in sorted(bs.items())}
                              for m, bs in sorted(fix_hold.items()) if len(models[m]) >= k},
        "analysis": {
            "verdicts": dict(verdicts.most_common()),
            "sources": dict(sources.most_common()),
            "rounds": dict(sorted(rounds.items())),
            "probes_asked": dict(probes.most_common(top)),
            "rules_and_verdict": {"same": agree[0], "different": agree[1]},
            "unknown_share": round(verdicts.get("unknown", 0) / max(1, sum(verdicts.values())), 3),
            "cost_usd": round(cost, 4),
        },
    }


def markdown(s):
    if not s.get("period"):
        return "# Doctor reports\n\nNo rows.\n"
    L = ["# Doctor reports, %s" % s["period"], "",
         "%d reports in %d rows from %d TVs (%d with UrTV)." % (s["reports"], s["rows"], s["installs"], s["with_urtv"]), ""]

    def table(title, pairs, head=("", "TVs")):
        if not pairs:
            return
        L.extend(["## " + title, "", "| %s | %s |" % head, "|---|---|"])
        L.extend("| %s | %s |" % (a, b) for a, b in pairs)
        L.append("")

    table("HOME causes", s["home_causes"], ("cause", "TVs"))
    table("Models", s["models"], ("model", "TVs"))
    table("Android", s["android"], ("version", "TVs"))
    table("Doctor builds", s["doctor_builds"], ("build", "TVs"))
    if s["top_signatures"]:
        L.extend(["## Most common problems (HOME cause | FAIL and WARN checks)", "", "| signature | TVs | reports | models |", "|---|---|---|---|"])
        for g in s["top_signatures"]:
            L.append("| `%s` | %d | %d | %s |" % (g["signature"], g["installs"], g["reports"], ", ".join(g["models"])))
        L.append("")
    a = s["analysis"]
    L.extend(["## The analysis and its probes", "",
              "Verdicts: %s" % (", ".join("%s %d" % kv for kv in a["verdicts"].items()) or "none"),
              "Sources: %s" % (", ".join("%s %d" % kv for kv in a["sources"].items()) or "none"),
              "Rounds: %s" % (", ".join("%s: %d" % kv for kv in a["rounds"].items()) or "none"),
              "Rules and verdict: %d same, %d different; unknown share %.1f%%; cost $%.4f" % (
                  a["rules_and_verdict"]["same"], a["rules_and_verdict"]["different"], a["unknown_share"] * 100, a["cost_usd"]), ""])
    if a["probes_asked"]:
        L.extend(["Probes asked most:", ""] + ["- %s: %d" % kv for kv in a["probes_asked"].items()] + [""])
    if s["home_fix_by_model"]:
        L.extend(["## HOME per model and UrTV build (does the fix hold?)", "", "| model | build | ok | problem |", "|---|---|---|---|"])
        for m, bs in s["home_fix_by_model"].items():
            for b, v in bs.items():
                L.append("| %s | %s | %d | %d |" % (m, b, v["ok"], v["problem"]))
        L.append("")
    if s["medians"]:
        L.extend(["## Medians", ""] + ["- %s: %s (n %d)" % (m, v["median"], v["n"]) for m, v in s["medians"].items()] + [""])
    L.extend(["## Checks (verdict counts)", ""])
    for cid, v in s["checks"].items():
        L.append("- %s: %s" % (cid, ", ".join("%s %d" % kv for kv in sorted(v.items()))))
    return "\n".join(L) + "\n"


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("csv")
    ap.add_argument("--week", help="ISO week, e.g. 2026-W48")
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--min-installs", type=int, default=2)
    ap.add_argument("--top", type=int, default=15)
    a = ap.parse_args(argv)
    with open(a.csv, newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    s = summarise(rows, a.week, a.min_installs, a.top)
    out = json.dumps(s, ensure_ascii=False, indent=1) if a.json else markdown(s)
    sys.stdout.write(out if out.endswith("\n") else out + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
