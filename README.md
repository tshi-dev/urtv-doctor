# فحص تلفزيونك (UrTV Doctor)

A free, small Android TV app (`sa.urtv.doctor`, under 2 MB, Android 5 and up) that checks a TV on the TV itself, with or without
UrTV, and (after one consent screen) sends an anonymous report that helps us fix UrTV per TV model. It only reads and measures:
it changes no setting, turns nothing on or off, installs nothing and asks for no permission at run time.

The approved plan is `docs/doctor/PLAN.md` on the branch `work/44-doctor` of [tshi-dev/UrTV](https://github.com/tshi-dev/UrTV).

| Folder | What |
|---|---|
| `android/` | the app (plain Java, no library) |
| `contract/` | the report schema, the allow-lists, the vetted tips, the probes and the known causes, shared by the app and the server |
| `server/` | the Apps Script endpoint |
| `docs/` | privacy, setup for the owner, the protocol |
| `tools/` | generators, the weekly summary input, tests |

Work in progress: see the milestones in `docs/STATUS.md` once it exists.
