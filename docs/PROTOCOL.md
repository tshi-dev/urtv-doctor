# The endpoint protocol

One Apps Script web app (`server/src`). Every request is a `POST` of JSON text (`Content-Type: text/plain`, to avoid a CORS
preflight); the answer is JSON. Apps Script answers through one redirect to `script.googleusercontent.com`, which the app follows
with a `GET` (`Net.postJson`). `GET` alone answers `{"ok":true,"service":"urtv-doctor"}`.

## op=report

```json
{"op": "report", "report": { …urtv-doctor/1, contract/doctor-report-1.schema.json… }}
```

Checks, in order (a refusal is `{"ok":false,"error":"<reason>"}` and is counted by reason and day in the `doctor_refused` tab; no
payload is kept): size (32 KB), `ACCEPT_SCHEMAS`, the schema, `MIN_DOCTOR_BUILD`, `DOCTOR_CERT` (when set), the hash, the time
(48 h, when the report has a network time), the consent, the rates (`RATE_ALL_6H` 1000, `RATE_INSTALL_6H` 4).

Answer:

```json
{"ok": true, "code": "D-7K3Q-X9AB", "tips": ["wifi_rejoin"],
 "fixes": {"home": "4.4.1"}, "analyse": false}
```

`tips` and `fixes` come from the server rules (`known.json`: `match` patterns and `fixed_in`). `analyse` is true when a
FAIL is left that no rule explains (or the HOME cause is unknown) and the analysis is on.

## op=analyse: the investigation loop

```json
{"op": "analyse", "install": "<26 chars>", "hash": "<64 hex>", "round": 0}
```

The server asks the model (`claude-haiku-5-5`, structured output) with the report's TV block and checks only. The answer is either

```json
{"ok": true, "status": "probe", "round": 1, "probes": [{"id": "setting", "params": {"key": "global:auto_time"}}]}
```

or

```json
{"ok": true, "status": "done", "tips": ["clock_auto"]}
```

Only catalogue tip ids reach the TV (at most 3; none for a low-confidence verdict): the cause and the confidence stay in the
sheet. The app keeps only ids it ships words for (`core/Fixes`) and shows them on the «الحل لتلفزيونك» card in those words; it
never shows network text, not even a number. If no answer comes within 20 s, the generic tips stand alone.

On `probe`, the app checks every probe against its own allow-lists (`Probes.validateRound`); if any is outside them it sends
`{"op":"analyse",…,"round":1,"stop":"refused"}`. Otherwise it shows «نفحص أكثر…», runs them (each only reads) and sends

```json
{"op": "analyse", "install": "…", "hash": "…", "round": 1,
 "results": [{"id": "setting", "params": {"key": "global:auto_time"}, "ok": true, "ms": 4, "value": {"key": "global:auto_time", "readable": true, "value": 0}}]}
```

The server accepts only answers to what it asked, cleans every value to machine tokens, and asks the model again. At most 3 probe
rounds (the 4th call can only give a verdict), at most 3 probes a round, 20 s in all on the TV. Any failure (no key, the daily cap
`AI_DAILY_USD`, 3 analyses per install in 6 h, an HTTP error, a refusal, an output outside the lists) ends the loop with the server
rules' answer. The verdict, its source, the rounds, the whole trail and the cost are written to the report's row.

## op=analysis

```json
{"op": "analysis", "hash": "<64 hex>"}
```

The verdict when one was decided (kept in the row), else `{"ok":true,"status":"later"}`.

## The «doctor» tab

`received, seen, count, code, install, hash, schema, doctor_version, doctor_build, channel, maker, model, device, android, sdk,
urtv_installed, home_build, home_cause, fails, warns, signature, city, rules_cause, verdict_cause, verdict_tips, verdict_confidence,
verdict_source, rounds, trail_json, cost_usd, report_json`. The same install and signature within 7 days fold into one row (`seen`,
`count`). `tools/weekly_input.py` reads its CSV export.
