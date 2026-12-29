# The endpoint protocol

**Two servers, one protocol.** From Doctor 1.0.1 on, the app and the phone page send to our own service,
`https://c.urtv.tv/d` (`Config.SERVICE`; the worker urtv-counts, whose rules are generated from `server/src` and `contract/`, so both
servers read one source). Doctor builds up to 1010 keep sending to the Apps Script web app until they are updated; it stays up for them.
New QR codes open `https://urtv.tv/report#d.…` directly. For older apps, `docs/share` hands the link to `https://urtv.tv/report`
with everything behind the `#`. If that does not answer within three
seconds, its own small form stays and sends. It is made in the website's repository (`tools/door.mjs`), never by hand here.

What our own service does differently:

- **Kept:** readable lines made from the report's allowed values, never the report itself. The install's random id is not kept, only a
  one-way sum of it, to know the same TV again; nor the signer, the hash or the time. The city only with its own yes. 180 days, then all
  of it goes. Every line passes the scrub for addresses and numbers as well.
- **No analysis:** no model reads a report. `op=report` always answers `"analyse": false`, with the tips and fixes of the server rules;
  `op=analyse` and `op=analysis` answer `{"ok": true, "status": "later"}`.
- **Limits:** 3 reports a minute from one address (10 for the other ops; the address is not kept), 200 new reports a day. No
  `MIN_DOCTOR_BUILD`, no `DOCTOR_CERT`, no per-install count, and refusals are not counted.
- **Answers:** a refusal by rule is HTTP 200 with `{"ok": false, "error": "<reason>"}` and is final. What may work later is 429
  (`rate`) or 503 (`server`). From a browser only `https://urtv.tv` and `https://tshi-dev.github.io` are let in. No redirect.
- **Folding:** the same install and signature within 7 days are one row, until a look after a restart has joined it.
- **Looks** (`op=after`) find a report by code and install on the server it was sent to. A TV updated between its report and its restart
  asks the new server about a report of the old one, hears `unknown_report` and stops: those two looks are lost, nothing else.

The rest of this page describes the messages, the same for both, and the Apps Script side.

## The Apps Script web app

One web app (`server/src`). Every request is a `POST` of JSON text (`Content-Type: text/plain`, to avoid a CORS
preflight); the answer is JSON. Apps Script answers through one redirect to `script.googleusercontent.com`, which the app follows
with a `GET` (builds up to 1010). `GET` alone answers `{"ok":true,"service":"urtv-doctor"}`.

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

### What Doctor 1010 adds to a report (all optional, so older builds' reports stay valid)

- `consent.after_restart`: the person's «ونشيك مرتين بعد أول إعادة تشغيل» (asked only where UrTV is installed; on by default; false
  whenever `send` is false). Only a report with `true` can receive `op=after` looks.
- `previous_code`: this TV's earlier report, sent before UrTV was installed (`urtv.installed` false), carried once by the first report
  sent with UrTV, so the same TV is seen before and after.
- `perf`: the performance snapshot over the run's first 10 s: `/proc/loadavg` ×100 at both ends, the busy share of all cores
  (`/proc/stat`, null where Android hides it, as on 8 and newer) and the doctor's own share, total and available memory, the
  number of running processes (`processes` on 5.0, `services` up to 7.1, else null), the top 5 by memory (old Android only; a
  package outside our lists is only `other`), the uptime, and whether UrTV's home, screensaver and extras processes are alive
  (null where unreadable).
- K1's keys: `missing` now means nobody pressed the key in its 10 s (K1 SKIP `not_pressed:<key>`, never a problem); `lost` means the
  person pressed other keys in that step and the asked one never came (FAIL `lost:<key>` for the arrows, OK, Back). `raw.other` counts
  those presses. The server treats `K1:FAIL:missing` from builds before 1010 as noise (`known.json` `noise`): never a cause, never an
  unexplained FAIL, never shown to the model.
- N3's `raw.fallbacks`: UrTV's other data hosts (`contract/hosts.json` `data_fallbacks`: cdn.jsdelivr.net, tshi-dev.github.io and its
  markets card's CORS fallbacks), probed the same way, apart from `hosts` (they do not change N3's verdict); `raw.data` is
  `primary` (raw.githubusercontent.com answers), `fallback` (only jsDelivr or GitHub Pages does) or `none`.
- P1's `raw.off_urtv_keep` (turned-off packages on UrTV's own `optimize/lists/keep.txt`, which its tools never turn off: so something
  else did) and `raw.off_remote_button` (those behind a remote button or its mic: the button does nothing).
- `home_cause` `wizard_still_home`: UrTV is the default home, but the setup wizard is enabled and still answers HOME, so the TV may
  go back to it after a restart; its tip is `wizard_off` («إعداد تلفزيوني» → «جهّز كل شي» turns the wizard off), also given with
  `wizard_owns_home`.

## op=after: the check after a restart (Doctor 1010)

```json
{"op": "after", "after": {"schema": "urtv-doctor-after/1", "install": "<26 chars>", "code": "D-7K3Q-X9AB", "n": 1,
  "app": {"version": "1.0.0", "build": 1010}, "tv": {"sdk": 30}, "uptime_s": 52, "boot_s": 41,
  "home": {"default": "sa.urtv.home", "kind": "ours", "candidates": 3, "ours_enabled": true,
           "wizard": "com.google.android.tungsten.setupwraith", "wizard_enabled": true, "wizard_home": true, "launcherx_enabled": null},
  "took_over": "none", "consent": {"after_restart": true}}}
```

`contract/doctor-after-1.schema.json`. Sent only after a report with `consent.after_restart` true was accepted and UrTV is installed:
look 1 at the TV's next start, look 2 about 9 minutes later, waited for inside the same job run (an app in a low standby bucket may get no second run). `boot_s` is look 1's time from power on (`elapsedRealtime`).
Three ways in (1010b), each logged first as `after entry …` under `UrTVDoctor`, all deciding through one place (`AfterCheck`), which
finds the restart itself (`boot_count` on Android 7+, else the boot's own times), so a stray wake can never invent one:
- `via: boot`: the `BOOT_COMPLETED` broadcast. Some makers' boot managers hold it back from apps (TCL's `TclAppBootManagerImpl` on a
  G08, Android 14);
- `via: job`: a persisted JobScheduler job (`setPersisted`), scheduled when the report is sent; it polls every 5 minutes for a restart
  and survives one without our receiver, so look 1 comes at most about 5 minutes after the start;
- `via: poke`: UrTV's home, which starts at every boot, calls `content://sa.urtv.doctor.after` method `after_boot` (or sends the
  explicit broadcast `sa.urtv.doctor.AFTER_BOOT` to `sa.urtv.doctor/.AfterBoot`). Not signature-protected: the doctor and UrTV have
  different signers; a poke only makes a due look come sooner.

On TCL (1010c, the tester's G08 on Android 14) TclAppBoot also refuses the provider and the receiver
(`callee_does't_have_OP_AUTO_START_permission`) unless the doctor has TCL's auto-start ops, so the persisted job is the way in there.
UrTV's setup can grant them over ADB as `optimize/autostart.sh` does for our own apps: `AUTO_START` (G08) or `APP_AUTO_START` (G10),
`ASSOC_START`, then `appops write-settings`. No TCL settings screen is known to open by an intent, so the doctor shows no line about it.

Arming (1010c): every report sent with `consent.after_restart` true arms by the effective toggle at send time, whatever an earlier
build left (`After.armDecision`): a fresh arming with the new code when nothing was armed, or armed with no look taken (what 1009
left), or turned off and on, or over with nothing sent; the job is scheduled again when a look waits for its pair; never again once a
look of an earlier arming reached the server and that arming is over. Turning the toggle off only disarms. Every outcome is logged
(`after arm arm|keep|done …`, `after not armed: …`). Two looks or three days, whichever comes first, then the TV
never does it again for that install. `home.default` and `took_over` say which app answers Home now (`none`: ours; `wizard`,
`launcherx`, `stock`, `operator`, `other`, `no_default`); packages outside our lists are only `unlisted`/`other`.

Checks: size (8 KB), the schema, `MIN_DOCTOR_BUILD`, 4 per install in 6 h, then the report's row by `code` and `install` (else
`unknown_report`) whose report said `after_restart` true (else `no_consent`). Answer `{"ok": true, "stored": true}` (`false` for
a look already kept). A refusal by rule is final: the TV does not resend it.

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
