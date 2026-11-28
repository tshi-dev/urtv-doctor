# Setup for the owner

Nothing here needs a key in the repository or in the app. The only secret is the Anthropic API key, kept as a Script Property.

## 1. The Apps Script endpoint

1. Open the reports spreadsheet (the one the setup reports' form writes to), then **Extensions → Apps Script**. A new project bound
   to that spreadsheet is fine too; the script writes its own tabs `doctor` and `doctor_refused`.
2. In the editor, **Project Settings → Show "appsscript.json" manifest file in editor**. Replace its content with
   `server/appsscript.json`.
3. Create one script file per file of `server/src/` (`canon.gs`, `claude.gs`, `contract.gs`, `limits.gs`, `main.gs`, `probes.gs`,
   `rules.gs`, `sheet.gs`, `validate.gs`) and paste each one's content. `contract.gs` is generated (`python3 tools/gen_server.py`);
   paste the committed one. With [clasp](https://github.com/google/clasp) instead: `clasp clone <scriptId>`, copy `server/src/*.gs`
   and `server/appsscript.json` in, `clasp push`.
4. **Deploy → New deployment → Web app**: Execute as **Me**, Who has access **Anyone**. Authorise the two scopes (this spreadsheet,
   external requests). Copy the web app URL (`https://script.google.com/macros/s/…/exec`).
5. Give the URL to the app, either way:
   - as the GitHub Actions variable `DOCTOR_ENDPOINT` of this repository (Settings → Secrets and variables → Actions → Variables),
     built into the next APK; or
   - as the file `doctor/endpoint.txt` on the `data` branch of `tshi-dev/urtv-data`, one line, read by the app at run time.
   The URL is not a secret: it is in every APK.
6. After each code change: **Deploy → Manage deployments → Edit → Version: New version** (the URL stays the same).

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
apps if you want A1 to count them as ours; otherwise set the variable `DOCTOR_PINNED_CERTS` to UrTV's certificate SHA-256. Then set
`DOCTOR_CERT` above to the doctor's certificate digest (the release workflow prints it).

Debug builds are signed by a key made on each CI runner, so a newer debug APK cannot install over an older one: uninstall first
(`adb uninstall sa.urtv.doctor`, or the TV's Apps settings).

## 4. Releases

- `doctor-beta`: push a tag `doctor-v1.0.0-beta.N`, or run the **release** workflow by hand with channel `doctor-beta`.
- `doctor-latest`: a tag `doctor-v1.0.0`, or the workflow by hand with channel `doctor-latest`.
Each publishes `urtv-doctor.apk` and `version.txt` (`1.0.0.<build>`) on that release tag, and fails above 2 MB. UrTV's `apk-*` tags are
untouched. Register a Downloader code for `…/releases/download/doctor-latest/urtv-doctor.apk` when you want one (decision 2).

## 5. GitHub Pages (the phone fallback)

Settings → Pages → Deploy from a branch → `main`, folder `/docs`. The QR on the TV then opens `…/urtv-doctor/share/`, which reads the
report from the link's fragment (never sent to Pages) and posts it to the endpoint when the person presses «أرسل».

## 6. urtv-data files (optional)

On the `data` branch of `tshi-dev/urtv-data`: `speed-512k.bin` (512 KB of random bytes, decision 12), `doctor/endpoint.txt`,
`doctor/medians.json` (from `tools/medians.py`, for the «how your TV compares» line) and `doctor/known-fixes.json` (later).
