# فحص تلفزيونك (UrTV Doctor)

A free, small Android TV app (`sa.urtv.doctor`, under 2 MB, Android 5 and up) that checks a TV on the TV itself, with or without
UrTV. After one consent screen it sends an anonymous report that helps us fix UrTV per TV model. It **only reads and measures**: it
changes no setting, turns nothing on or off, installs nothing, and asks for no permission at run time.

The approved plan is `docs/doctor/PLAN.md` on the branch `work/44-doctor` of [tshi-dev/UrTV](https://github.com/tshi-dev/UrTV); every
default in its decisions list is what this repository builds.

## What the person sees

- **Start**: what it checks, whether UrTV is installed, «ابدأ الفحص», «فحص سريع (٣٠ ثانية)», the send setting, privacy.
- **The automatic checks** (about a minute), then **the key test** (each key, then «يمين ثم يسار» 15 times), skippable.
- **Consent**, once: what goes, what never goes, and that it reaches our own service and is gone after six months. Where UrTV is installed, one
  more line, on by default: «ونشيك مرتين بعد أول إعادة تشغيل» (the check after a restart, below).
- **Sent**: «وصل التقرير، شكرًا» and a big, readable **«رمز التقرير»** (`D-XXXX-XXXX`) to quote.
- **Results**: one status per problem class («تمام», «فيه مشكلة ووصلنا تقريرك», «انحلّت في الإصدار X، حدّث»), problems first, and
  «الحل المقترح» only from the 12 vetted tips. Above them, when there is one, the **re-check** line: what got better
  since the last run, «بعد التحديث تحسّن: …» when a version changed.
- **«تحليل»**: the overall answer, «نفحص أكثر…» while the investigation runs, then the tips.
- **Without UrTV**: a card with how to install it (Downloader code `9378345`, three steps); the run is kept, and the first report
  sent after UrTV is installed carries its code (`previous_code`), so we see the same TV before and after.
- **By phone**, when sending fails: a QR that opens the report directly at `https://urtv.tv/report`, and «حاول مرة ثانية».

Arabic first, plain Gulf words, numbers in Arabic-Indic digits, focus = scale + shadow, no pills, no «·». Nothing on screen says AI.

## Doctor 1010: what every report teaches us

- **After a restart** (`AfterBoot`, `AfterJob`, `core/After`): with the person's yes, one look at the TV's next start and one about
  10 minutes later: which app answers Home, the time from power on, whether the setup wizard or Google TV's home took over. Sent as
  `op=after`, linked to the report by install and code; two looks or three days, then never again (`docs/PROTOCOL.md`).
- **The setup wizard**: `home_cause` `wizard_still_home` when UrTV is the home but setupwraith still answers HOME, with the tip
  `wizard_off` («إعداد تلفزيوني» → «جهّز كل شي» turns it off); H3's row says why in plain words.
- **Data hosts**: N3 also probes UrTV's fallbacks (jsDelivr, GitHub Pages, the markets card's CORS fallbacks) and says whether the
  data would come from the main host, a fallback, or none.
- **Performance snapshot** (`core/Perf`): load, CPU, memory, processes, uptime, UrTV's processes, read-only.
- **K1**: a key nobody pressed is SKIP, never FAIL; only a key pressed and lost can be the cause.
- **P1**: which turned-off packages are on UrTV's keep list (so not UrTV's tools) and which are behind a remote button.
- **Server**: `doctor_after` and `daily` tabs, new columns at the end of `doctor`.

## The investigation loop

After the report, when the rules leave a FAIL unexplained, the server asks the analysis provider (Anthropic, `claude-haiku-5-5`,
structured output) to either pick up to 3 **probes** or give a verdict. Probes are code in the app with fixed ids, each with its own
allow-list (`contract/probes.json`):

| id | reads | parameter from |
|---|---|---|
| `recheck` | one automatic check again, with detail | 26 check ids |
| `pkg_state` | a package's installed/enabled state, version, system flag | our apps, stock homes, wizards, operator homes, KEEP (114) |
| `resolve_intent` | who answers a named intent; unlisted packages come back as "other" | 10 named intents |
| `setting` | one Settings value (numbers; the screensaver only as ours/other/none) | 16 keys |
| `time_key` | asks the person for one key and times it | 6 keys |
| `time_start` | times one of our own apps' start | our 3 apps |
| `host` | DNS time and an HTTPS HEAD, no body | 20 hosts |

The server checks every id and value; the app checks them again before running anything. Up to 3 rounds and 20 s, «نفحص أكثر…» on
screen. The final verdict is a `known.json` cause id or `unknown`; the person only ever sees our own tip words. The whole trail
(asks, cleaned results, verdict, cost) is written to the report's row for triage, so we learn the fix per model.
`ProbeSafetyTest` fails if a probe can write, or reach outside its allow-list.

## Layout

| Folder | What |
|---|---|
| `android/` | the app: plain Java, no library. `core/` and `probe/` have no Android in them and are tested on the JVM |
| `contract/` | shared by the app and the server: the report schema, allow-lists, tips, probes, known causes, classes, fixtures |
| `server/` | the Apps Script endpoint of the builds up to 1010 (`src/*.gs`; our own service takes its rules from here) and its Node tests with a mock of the Messages API |
| `docs/` | [PRIVACY](docs/PRIVACY.md), [SETUP](docs/SETUP.md) for the owner, [PROTOCOL](docs/PROTOCOL.md), the phone page for older apps |
| `tools/` | generators (`gen_java.py`, `gen_server.py`), `weekly_input.py`, `endpoint_check.js` (the deployed endpoint's check, run by `endpoint-check.yml`), the emulator driver, `jvm_test.sh` |
| `.github/workflows/` | `ci` (every push), `emulator` (TV images 21, 26, 29, 34, key test over adb), `release` (tags) |

## Building and testing

```sh
tools/jvm_test.sh                      # core, probes, contract: JUnit without Gradle or the SDK
node --test server/test/*.test.js      # the endpoint, with a mock analysis provider
python3 -m unittest discover -s tools/tests
cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug
python3 tools/gen_java.py && python3 tools/gen_server.py   # after editing contract/*.json
```

adb, as an agent or the tester: `am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false [--ez quick true]
[--ez keys true] [--es usb no]`; results go to logcat under `UrTVDoctor`.

## Releases and signing

`release.yml` publishes `urtv-doctor.apk` and `version.txt` on the tags `doctor-beta` and `doctor-latest` (never UrTV's `apk-*`). It
signs with the release key when the secrets `DOCTOR_KEYSTORE_B64`, `DOCTOR_KEYSTORE_PASS`, `DOCTOR_KEYSTORE_ALIAS` exist; until
then every build is debug-signed. No key is in the repository or the APK. See [SETUP](docs/SETUP.md).

## Not built yet (from the plan)

- UrTV's home provider (`content://sa.urtv.home.doctor`) and its two records: until a home release has them, H8, S6 and C1 are SKIP,
  and H4's «turned back on at boot», H7's «reached our home», P1's «turned off by us», S1's light mode and V1's idle delay are null.
- The city row on the consent screen appears only once the city can be read from UrTV's settings (through that provider).
- The doctor's own update: it does not install itself; a newer `doctor-latest` is for the person to install as today.
- `known-fixes.json` in urtv-data and the triage tools in urtv-reports.

## Phase 3, after the doctor's first beta: the setup decides by facts

The PC and AI setup tools (`optimize/` in UrTV) use the doctor as their precheck and their after-check, so the setup decides by what
the TV is, and the setup report shows before and after.

1. **Install**: `optimize/install.sh doctor` installs `doctor-latest/urtv-doctor.apk` (never a local build), first in every setup.
2. **Precheck**: `optimize/dock.sh doctor` runs `am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false --ez quick true`,
   waits for `report-end` in logcat (tag `UrTVDoctor`), joins the `report-part` lines into the urtv-doctor/1 JSON, and checks it with
   the same validator (`tools/check_report.js`). The setup then decides from the report, not from guesses:
   - D1 `sdk_too_old`: stop before installing (UrTV needs Android 8);
   - S4 `storage_critical`/`storage_low`: ask to free space before the install;
   - H3 `wizard_home` / home cause `wizard_owns_home` or `cast_device_wizard`: take the wizard path of `install.sh launcher`
     (or keep the wizard for casting) at the start, instead of finding out at the `launcher` step;
   - H5 `operator`: use the operator-image install (installer set to the Play Store) from the start;
   - P1 `off`: name the protected packages that are already off before we touch anything, so the ledger never blames us;
   - D2/D3: warn that the home card page will be blank on this WebView;
   - S1/S2 tier LOW: turn light mode on with the install.
3. **After-check**: the same run once the setup ends (the full run with the key test when a person is at the TV, else `quick`).
   `Classes.compare` (the app's own re-check) gives what got better and what got worse; the setup fails loudly on anything worse.
4. **The setup report** (`optimize/share.py`) carries the two doctor codes and the before/after status per class (not the raw
   values), so triage links a setup report to its two doctor reports, and the owner sees «HOME: problem → ok» per TV.
5. **Sending**: the precheck runs with `send false`; the after-check sends only when the person agreed on the TV (the consent
   screen), as any doctor report. The setup never sends a doctor report on the person's behalf.

Needs from UrTV: the two new `optimize` subcommands, the parser of the logcat report (a small Python port of `Report.checksOf`
and `Classes.compare`, with tests on made-up reports), and the `share.py` fields.

## Proposals (not built; for the owner to choose)

1. **A one-line «what we fixed for TVs like yours»** on the start screen, from `known-fixes.json`: shows the loop working.
2. **A tester mode** (a hidden long-press on the version line): runs the checks every 10 minutes for an hour and sends a series, for
   flaky Wi-Fi or heat problems that one run misses.
3. **Probe recipes learned per model**: when the same probes settle the same cause on 10 TVs of one model, the server answers that
   model from the recipe without a model call (cheaper, faster, and a written record of the fix per model).
4. **«Send the code to us on WhatsApp»** as a QR of a prefilled message with only the report code, for people who already talk to us.
5. **A per-check «why this matters»** line in English for agents in `dock.sh doctor`'s output, from the cause list.
6. **The speed test and the radio check sharing one connection pool** to cut the full run to about 40 s.
7. **A monthly «your TV over time»** view of the person's own past runs (kept only on the TV).
8. **An opt-in «tell me when it's fixed»**: the TV checks `known-fixes.json` weekly and shows one notice when its cluster gets a
   `fixed_in` (no account, no push service).
