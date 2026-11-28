"""weekly_input.py on made-up rows only (never a real row)."""
import csv
import io
import json
import os
import sys
import tempfile
import unittest
from contextlib import redirect_stdout

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import weekly_input  # noqa: E402

COLS = ['received', 'seen', 'count', 'code', 'install', 'hash', 'schema', 'doctor_version', 'doctor_build', 'channel', 'maker', 'model',
        'device', 'android', 'sdk', 'urtv_installed', 'home_build', 'home_cause', 'fails', 'warns', 'signature', 'city', 'rules_cause',
        'verdict_cause', 'verdict_tips', 'verdict_confidence', 'verdict_source', 'rounds', 'trail_json', 'cost_usd', 'report_json']


def row(i, model="Smart-TV-Pro", cause="wizard_owns_home", day="2026-11-25", city="Riyadh"):
    install = "INSTALL%019d" % i
    rep = {"checks": [{"id": "K2", "verdict": "PASS", "why": "ok", "raw": {"n": 30, "median_ms": 40 + i}},
                      {"id": "N1", "verdict": "WARN", "why": "weak_signal", "raw": {"transport": "wifi", "rssi": -70}}]}
    trail = [{"round": 1, "asked": [{"id": "setting", "params": {"key": "global:auto_time"}}], "results": []}]
    v = {"received": day + "T10:00:00Z", "seen": day + "T10:00:00Z", "count": "1", "code": "D-SECR-ET%02d" % i, "install": install,
         "hash": ("%064x" % (i + 99)), "schema": "urtv-doctor/1", "doctor_version": "1.0.0", "doctor_build": "7", "channel": "doctor-beta",
         "maker": "TCL", "model": model, "device": "g08", "android": "11", "sdk": "30", "urtv_installed": "true", "home_build": "517",
         "home_cause": cause, "fails": "", "warns": "N1:weak_signal", "signature": cause + "|N1:WARN:weak_signal", "city": city,
         "rules_cause": cause, "verdict_cause": "wifi_weak" if i % 2 else cause, "verdict_tips": "wifi_weak", "verdict_confidence": "medium",
         "verdict_source": "model", "rounds": "1", "trail_json": json.dumps(trail), "cost_usd": "0.0011", "report_json": json.dumps(rep)}
    return v


class WeeklyInputTest(unittest.TestCase):
    def run_tool(self, rows, *args):
        with tempfile.NamedTemporaryFile("w", suffix=".csv", delete=False, newline="", encoding="utf-8") as f:
            w = csv.DictWriter(f, fieldnames=COLS)
            w.writeheader()
            for r in rows:
                w.writerow(r)
            path = f.name
        buf = io.StringIO()
        try:
            with redirect_stdout(buf):
                weekly_input.main([path] + list(args))
        finally:
            os.unlink(path)
        return buf.getvalue()

    def test_anonymised(self):
        rows = [row(i) for i in range(6)] + [row(50, model="Rare-One", cause="other_launcher")]
        for out in (self.run_tool(rows), self.run_tool(rows, "--json")):
            self.assertNotIn("INSTALL", out)
            self.assertNotIn("D-SECR", out)
            self.assertNotIn("Riyadh", out)
            self.assertNotIn("%064x" % 100, out)
            self.assertNotIn("2026-11-25", out)
            self.assertNotIn("Rare-One", out, "a model seen on one TV is folded into other")
            self.assertNotIn("other_launcher|", out, "a signature of one TV is not listed")

    def test_counts(self):
        rows = [row(i) for i in range(6)]
        s = json.loads(self.run_tool(rows, "--json"))
        self.assertEqual(s["installs"], 6)
        self.assertEqual(s["models"][0], ["TCL Smart-TV-Pro", 6])
        self.assertEqual(s["top_signatures"][0]["installs"], 6)
        self.assertEqual(s["analysis"]["verdicts"]["wifi_weak"], 3)
        self.assertEqual(s["analysis"]["rules_and_verdict"], {"same": 3, "different": 3})
        self.assertIn("setting(global:auto_time)", s["analysis"]["probes_asked"])
        self.assertAlmostEqual(s["analysis"]["cost_usd"], 0.0066)
        self.assertEqual(s["medians"]["k2_median_ms"]["n"], 6)
        self.assertEqual(s["home_fix_by_model"]["TCL Smart-TV-Pro"]["517"]["problem"], 6)

    def test_week_filter(self):
        rows = [row(i) for i in range(3)] + [row(i + 10, day="2026-10-01") for i in range(3)]
        s = json.loads(self.run_tool(rows, "--json", "--week", "2026-W40"))
        self.assertEqual(s["installs"], 3)
        s = json.loads(self.run_tool(rows, "--json"))
        self.assertEqual(s["installs"], 3, "the default is the 7 days before the newest row")

    def test_empty(self):
        self.assertIn("No rows", self.run_tool([]))


if __name__ == "__main__":
    unittest.main()
