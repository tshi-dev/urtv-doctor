package sa.urtv.doctor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.Report;

/**
 * Debug builds only (MainActivity checks BuildConfig.DEBUG): each screen with made-up results, for the screenshots the UI review
 * reads (.github/workflows/shots.yml). Never a real TV's values; nothing is sent.
 *   am start -n sa.urtv.doctor/.MainActivity --es demo start|running|keys|keys2|results|results-ok|probing|consent|sent|phone|privacy
 */
final class Demo {
    private Demo() { }

    static Map<String, Object> m(Object... kv) {
        Map<String, Object> m = new TreeMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static List<Check> problems(boolean any) { return problems(any, false); }

    static List<Check> problems(boolean any, boolean one) {
        List<Check> l = new ArrayList<>();
        for (String id : Report.ALL) l.add(new Check(id, Check.PASS, "ok", null));
        if (one) set(l, new Check("T1", Check.FAIL, "clock_off", m("offset_s", 3600L, "auto_time", 0L, "auto_zone", 1L, "zone_same", null)));
        else if (any) {
            set(l, new Check("N1", Check.WARN, "weak_signal", m("transport", "wifi", "validated", true, "rssi", -71L)));
            set(l, new Check("H3", Check.WARN, "wizard_home", m("wizard", "com.google.android.tungsten.setupwraith", "wizard_enabled", true)));
            set(l, new Check("A1", Check.WARN, "behind", null));
        }
        set(l, new Check("U1", Check.SKIP, "not_asked", null));
        set(l, new Check("C1", Check.SKIP, "needs_home_provider", null));
        return l;
    }

    private static void set(List<Check> l, Check c) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(c.id)) l.set(i, c);
    }

    static Map<String, Object> report(boolean any) {
        Map<String, Object> app = m("version", "1.0.0", "build", 1L, "cert", "0000000000000000000000000000000000000000000000000000000000000000", "channel", "doctor-beta");
        Map<String, Object> tv = m("maker", "Demo", "model", "TV", "device", "demo", "android", "11", "sdk", 30L, "build_id", "x", "patch", "", "leanback", true, "google_tv", true);
        Map<String, Object> urtv = m("installed", true, "apps", new ArrayList<>());
        Map<String, Object> time = m("net", null, "source", "none", "offset_s", null);
        return Report.build(app, "0123456789ABCDEFGHJKMNPQRS", time, tv, urtv, problems(any), any ? "wizard_owns_home" : "ok", true, false, null);
    }

    /** Doctor 1010: a TV without UrTV (the result shows how to install it, and keeps the run for before/after) */
    static Map<String, Object> baseline() {
        Map<String, Object> app = m("version", "1.0.0", "build", 1L, "cert", "0000000000000000000000000000000000000000000000000000000000000000", "channel", "doctor-beta");
        Map<String, Object> tv = m("maker", "Demo", "model", "TV", "device", "demo", "android", "12", "sdk", 31L, "build_id", "x", "patch", "", "leanback", true, "google_tv", false);
        Map<String, Object> urtv = m("installed", false, "apps", new ArrayList<>());
        Map<String, Object> time = m("net", null, "source", "none", "offset_s", null);
        return Report.build(app, "0123456789ABCDEFGHJKMNPQRS", time, tv, urtv, problems(false), "not_installed", true, false, null);
    }

    static void show(MainActivity a, String screen) {
        boolean any = !"results-ok".equals(screen), one = "results-one".equals(screen) || "solution".equals(screen);
        a.runner = new Runner(a, a, false);
        a.checks = problems(any, one);
        a.report = report(any && !one);
        a.reply = m("ok", true, "fixes", m("apps", "4.4.1"), "tips", new ArrayList<>());
        a.analysis = null;
        a.sendState = "sent";
        a.analysisState = "none";
        a.recheckLine = any ? null : "بعد التحديث تحسّن: الإنترنت، زر الرئيسية";
        switch (screen) {
            case "start": a.showStart(); break;
            case "privacy": a.showPrivacy(); break;
            case "keys": a.showKeys(); break;
            case "running": a.showRunning(false); a.progress("نشوف الإنترنت والساعة", 5, Runner.STEPS.length); break;
            case "consent": a.showConsent(); break;
            case "sent": a.showSent(); break;
            case "phone": a.showPhone(); break;
            case "probing": a.analysisState = "probing"; a.showResults(); break;
            case "baseline": a.report = baseline(); a.showResults(); break;
            case "solution":
                a.analysis = m("ok", true, "status", "done", "tips", new ArrayList<Object>(java.util.Arrays.asList("clock_auto", "restart")));
                a.analysisState = "done";
                a.showResults();
                break;
            default: a.showResults(); break;
        }
    }
}
