# Setup for the owner

Nothing here needs a key in the repository or in the app. The only secret is the Anthropic API key, kept as a Script Property.

## 0. Where reports go now

New builds and the phone page send to `https://c.urtv.tv/d` (the worker urtv-counts; docs/PROTOCOL.md). Nothing has to be set for it. After a
change in `contract/` or `server/src/{canon,rules,validate}.gs`: `python3 tools/gen_server.py` here, then
`node tools/build_doctor.mjs <this folder>` in urtv-counts, and put that worker online.

Sections 1 and 2 are the Apps Script web app of the builds up to 1010. Keep it, and the `endpoint` field of `release/doctor.json`, until nobody
uses those builds any more.

## 1. The older endpoint: one file added to the existing Apps Script project

The doctor uses **the same Apps Script project** as the setup reports: the one bound to the form's responses sheet, which already holds
`sync.gs` (urtv-reports, docs/REPORTS-SYNC.md). It already has the only two scopes the doctor needs (this spreadsheet, outside
requests), so nothing new is asked for. `sync.gs`, its nightly trigger, `GITHUB_TOKEN` and `LAST_ROW` are not touched.

The whole server is **one file**, `server/dist/doctor.gs` (generated from `server/src`; everything inside it sits in one closure, so
no name can clash with `sync.gs`; only `doPost` and `doGet` are global). The doctor writes its own tabs `doctor` and
`doctor_refused`, added **after** the form's responses tab, so `sync.gs` (which reads the first tab) sees nothing new.

The clicks, in the responses sheet:

1. **Extensions → Apps Script** (the existing project opens).
2. **Files: ＋ → Script**, name it `doctor`, paste the content of `server/dist/doctor.gs`, **Save** (Ctrl+S).
3. **Deploy → New deployment → ⚙ Select type: Web app**. Execute as: **Me**. Who has access: **Anyone**. **Deploy**. Copy the web
   app URL (`https://script.google.com/macros/s/…/exec`). If Google asks to authorise, it lists the same two permissions the
   project already has.
4. Give the URL to the older builds: the optional field `endpoint` of `release/doctor.json` on the `data` branch of `tshi-dev/urtv-data` (the same flag file UrTV's offer reads, written by its `tools/publish.py`): read by those builds at run time; missing means no sending.
   The URL is not a secret.

That is all for the first beta. The analysis stays off (rules only) until you add `ANTHROPIC_API_KEY` (section 2).

**Updating later**: paste the new `doctor.gs` over the old one, then **Deploy → Manage deployments → ✎ Edit → Version: New version →
Deploy**. The URL stays the same.

**Not changed and not needed**: `appsscript.json` (the project's manifest already has exactly the two scopes), the Triggers panel,
the form. `server/appsscript.json` here is only the reference for a fresh project.

**The nightly sync of the doctor tab** (PLAN.md section 8, `reports-doctor/YYYY-MM-DD.jsonl` in urtv-reports) is a later change to
`sync.gs` in urtv-reports, its own reviewed step; the doctor works without it, and the tab can be exported by hand
(File → Download → CSV of the `doctor` tab) for `tools/weekly_input.py`.

## 2. Script Properties (Project Settings → Script Properties)

| Property | Value | Default |
|---|---|---|
| `ANTHROPIC_API_KEY` | the key of the Console workspace `urtv-analysis`, with a monthly spend limit as the hard stop | none: rules only |
| `AI_DAILY_USD` | the daily cost cap of the analysis, in USD (Riyadh days) | `1` |
| `ANALYSES_INSTALL_6H` | analyses per install in 6 h | `3` |
| `RATE_INSTALL_6H` | reports per install in 6 h | `4` |
| `RATE_ALL_6H` | reports in all in 6 h | `1000` |
| `DOCTOR_CERT` | the release certificate's SHA-256 (lower-case hex; several comma-separated). Empty accepts any signer: keep it empty while builds are debug-signed | empty |
| `MIN_DOCTOR_BUILD` | the oldest doctor build accepted | `0` |
| `ACCEPT_SCHEMAS` | accepted report schemas, comma-separated | `urtv-doctor/1` |
| `ANALYSIS` | `off` to stop every model call at once | `on` |
| `KNOWN_JSON` | the private `known.json` (causes with `fixed_in`), replacing the public `contract/known.json` | empty |

The script also keeps `ai_usd_YYYY-MM-DD` counters there; leave them.

## 3. The release key (when you are ready)

Make a keystore once (`keytool -genkeypair -v -keystore doctor.jks -alias doctor -keyalg RSA -keysize 4096 -validity 10000`); keep it
off GitHub. Add three repository secrets: `DOCTOR_KEYSTORE_B64` (`base64 -w0 doctor.jks`), `DOCTOR_KEYSTORE_PASS`,
`DOCTOR_KEYSTORE_ALIAS`. Until they exist, every build is debug-signed (and the release workflow says so). Use the same key as UrTV's
apps if you want. A1 counts an app as ours when its signer is the doctor's own or UrTV's certificate (pinned in `Config.URTV_CERT`,
bc71eeac…dab2b); the repository variable `DOCTOR_PINNED_CERTS` can add more (comma-separated). Then set
`DOCTOR_CERT` above to the doctor's certificate digest (the release workflow prints it).

Debug builds are signed by a key made on each CI runner, so a newer debug APK cannot install over an older one: uninstall first
(`adb uninstall sa.urtv.doctor`, or the TV's Apps settings).

## 3b. The UI font

As in UrTV's player: add the repository secret `FONTS_TOKEN` (the same read token for the private `tshi-dev/urtv-fonts` the player
uses). With it, CI puts Thmanyah into the APK at build time and uploads no build artifact (a public repository's artifacts can be
downloaded by anyone signed in); the release APK carries it as a built product. Without it, the app uses IBM Plex Sans Arabic, which
is in this repository under its open licence (`licenses/`). CI fails if a Thmanyah file is ever committed.

## 4. Releases

- `doctor-beta`: push a tag `doctor-v1.0.1-beta.N`, or run the **release** workflow by hand with channel `doctor-beta`.
- `doctor-latest`: a tag `doctor-v1.0.1`, or the workflow by hand with channel `doctor-latest`.
Each publishes `urtv-doctor.apk` and `version.txt` (`1.0.1.<build>`) on that release tag, and fails above 2 MB. UrTV's `apk-*` tags are
untouched. Register a Downloader code for `…/releases/download/doctor-latest/urtv-doctor.apk` when you want one (decision 2).

## 5. Phone reports

New QR codes open `https://urtv.tv/report#d.…` directly. Keep GitHub Pages enabled for older apps.

Settings → Pages → Deploy from a branch → `main`, folder `/docs`. Older QR codes open `…/urtv-doctor/share/`, which forwards the
fragment to the new page and keeps a small form available if that page cannot open.

## 6. urtv-data files (optional)

On the `data` branch of `tshi-dev/urtv-data`: `speed-512k.bin` (512 KB of random bytes, decision 12), the `endpoint` field of `release/doctor.json` (builds up to 1010),
and `doctor/known-fixes.json` (later).
