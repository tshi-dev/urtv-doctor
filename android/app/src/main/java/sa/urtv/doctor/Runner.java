package sa.urtv.doctor;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.HomeCause;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Report;
import sa.urtv.doctor.core.Rules;

/**
 * Runs the automatic checks in order (off the main thread), then joins the key test's results and builds the report.
 * The parts that need the screen (D3's hidden page, S7's test animation, the key probes) go through Host.
 */
final class Runner {
    interface Host {
        /** D3: the hidden page's answer, or null; blocks up to 8 s */
        Map<String, Object> runJs();

        /** S7: the 3-second test animation's frame numbers, or null */
        Map<String, Object> runSmooth();

        void progress(String line, int done, int total);
    }

    final Reader r;
    final Host host;
    final boolean quick;
    private Map<String, Object> h1;
    final List<Check> checks = new ArrayList<>();
    /** the performance snapshot (Doctor 1010): the 10 seconds from the run's start, read once */
    volatile Map<String, Object> perf;
    static final long PERF_WINDOW_MS = 10_000;

    Runner(Context c, Host host, boolean quick) {
        this.r = new Reader(c);
        this.host = host;
        this.quick = quick;
    }

    static final String[][] STEPS = {
        {"D1 D2 D3", "نشوف التلفزيون"},
        {"H1 H2 H3 H4 H5 H6", "نشوف زر الرئيسية"},
        {"S1 S2 S3 S4 S5 S8", "نشوف السرعة"},
        {"S7", "نشوف حركة الشاشة"},
        {"K4 K5", "نشوف الريموت"},
        {"N1 N2 N3 T1", "نشوف الإنترنت والساعة"},
        {"Q1", "نشوف إذاعة القرآن"},
        {"A1 P1 V1", "نشوف تطبيقاتنا"},
    };

    boolean urtv() { return r.installed("sa.urtv.home"); }

    /** the automatic checks: every one in the plan except the key test's (K1 K2 K3 H7) and U1 */
    List<Check> runAuto() {
        int total = STEPS.length, done = 0;
        Thread sampler = perfSampler();
        for (String[] step : STEPS) {
            host.progress(step[1], done++, total);
            // right after a wake or a start the network can still be coming up: wait for it (at most 10 s) before reading it
            // (20 s: a TV just woken from sleep reconnects its Wi-Fi first)
            if (step[0].startsWith("N1")) Config.log("network settle " + r.settleNetwork(20_000) + " ms");
            for (String id : step[0].split(" ")) {
                if (quick && !Report.QUICK.contains(id)) {
                    checks.add(Check.skip(id, "quick"));
                    continue;
                }
                Check ch = safe(id);
                if (("N1".equals(id) || "N2".equals(id)) && Check.FAIL.equals(ch.verdict)) {
                    // one more look after a short settle before calling the TV offline (the tester's unattended run)
                    try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
                    Config.log("check " + ch.id + " " + ch.verdict + " " + ch.why + " (again after 3 s)");
                    ch = safe(id);
                }
                checks.add(ch);
                Config.log("check " + ch.id + " " + ch.verdict + " " + ch.why);
            }
        }
        for (String id : Report.NEED_PROVIDER) checks.add(Check.skip(id, "needs_home_provider"));
        try { sampler.join(PERF_WINDOW_MS + 5000); } catch (InterruptedException ignored) { }
        Config.log("perf " + (perf == null ? "none" : Json.write(perf)));
        host.progress("", total, total);
        return checks;
    }

    /** reads /proc and the memory at the start and 10 s later, beside the checks (light: a few small files and one system call) */
    private Thread perfSampler() {
        Thread th = new Thread(() -> {
            try {
                Object[] s = r.perfStart();
                Thread.sleep(PERF_WINDOW_MS);
                perf = r.perfEnd(s);
            } catch (InterruptedException | RuntimeException e) {
                perf = null;
            }
        }, "doctor-perf");
        th.start();
        return th;
    }

    Check safe(String id) {
        try {
            return check(id);
        } catch (RuntimeException e) {
            return Check.unknown(id, "error:" + e.getClass().getSimpleName());
        }
    }

    /** one automatic check (also the recheck probe) */
    Check check(String id) {
        boolean u = urtv();
        switch (id) {
            case "D1": return r.d1();
            case "D2": return r.d2();
            case "D3": return Rules.d3(host.runJs());
            case "H1": return Rules.h1(h1(), u);
            case "H2": return Rules.h2(r.h2Raw());
            case "H3": return Rules.h3(r.h3Raw(h1()));
            case "H4": return Rules.h4(r.h4Raw(), u);
            case "H5": return Rules.h5(r.h5Raw(h1()));
            case "H6": return Rules.h6(r.h6Raw());
            case "S1": return Rules.s1(r.s1Raw());
            case "S2": return Rules.s2(r.s2Raw());
            case "S3": return Rules.s3(r.s3Raw());
            case "S4": return Rules.s4(r.s4Raw());
            case "S5": return Rules.s5(r.s5Raw());
            case "S7": return Rules.s7(host.runSmooth());
            case "S8": return Rules.s8(r.s8Raw());
            case "K4": return Rules.k4(r.k4Raw());
            case "K5": return Rules.k5(r.k5Raw());
            case "N1": return Rules.n1(r.n1Raw());
            case "N2": return Rules.n2(r.n2Raw());
            case "N3": return Rules.n3(r.n3Raw(quick));
            case "T1": return Rules.t1(r.t1Raw());
            case "Q1": return Rules.q1(r.q1Raw());
            // the signer is judged against the doctor's own and UrTV's pinned certificate (Config.URTV_CERT); before that pin,
            // every UrTV app looked «not ours» to a doctor signed with another key (the tester's TCL, other_key on sa.urtv.home)
            case "A1": return Rules.a1(r.a1Raw(), Config.PINNED.length > 0);
            case "P1": return Rules.p1(r.p1Raw(), u);
            case "V1": return Rules.v1(r.v1Raw());
            default: return Check.skip(id, "not_automatic");
        }
    }

    private Map<String, Object> h1() {
        if (h1 == null) h1 = r.h1Raw();
        return h1;
    }

    /** joins the key test (may be null: skipped) and the USB answer, then the cross rules */
    List<Check> finish(KeyTest.Result keys, Boolean usb) {
        boolean u = urtv();
        if (keys != null) {
            checks.add(Rules.k1(keys.k1()));
            checks.add(Rules.k2(keys.k2()));
            checks.add(Rules.k3(keys.k3()));
            checks.add(Rules.h7(keys.h7(), u));
        } else {
            for (String id : new String[] {"K1", "K2", "K3", "H7"}) checks.add(Check.skip(id, quick ? "quick" : "keys_skipped"));
        }
        if (usb == null) checks.add(Check.skip("U1", quick ? "quick" : "not_asked"));
        else {
            Map<String, Object> u1 = r.u1Raw(usb);
            checks.add(u1 == null ? Check.unknown("U1", "sdk_lt_24") : Rules.u1(u1));
        }
        List<Check> out = Rules.cross(checks);
        checks.clear();
        checks.addAll(out);
        return out;
    }

    String homeCause() {
        Check a1 = Rules.find(checks, "A1");
        boolean homeOtherKey = a1 != null && a1.why.equals("other_key:sa.urtv.home");
        Check h3 = Rules.find(checks, "H3"), h4 = Rules.find(checks, "H4"), h5 = Rules.find(checks, "H5"), h7 = Rules.find(checks, "H7");
        return HomeCause.decide(urtv(), homeOtherKey, h1(), h3 == null ? null : h3.raw, h4 == null ? null : h4.raw,
            h5 == null ? null : h5.raw, h7 == null ? null : h7.raw, r.installed("com.google.android.apps.tv.launcherx"));
    }

    Map<String, Object> report(Context c, boolean send, boolean cityConsent) {
        return report(c, send, cityConsent, null, null);
    }

    /** afterRestart: the person's «نشيك بعد إعادة التشغيل» (null: not asked); previousCode: this TV's report before UrTV */
    Map<String, Object> report(Context c, boolean send, boolean cityConsent, Boolean afterRestart, String previousCode) {
        Map<String, Object> app = new TreeMap<>();
        app.put("version", BuildConfig.VERSION_NAME);
        app.put("build", (long) BuildConfig.VERSION_CODE);
        String cert = r.ownCert();
        app.put("cert", cert == null ? "0000000000000000000000000000000000000000000000000000000000000000" : cert);
        app.put("channel", BuildConfig.CHANNEL);
        Map<String, Object> time = new TreeMap<>();
        if (Net.lastDate > 0) {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            time.put("net", f.format(new java.util.Date(Net.lastDate)));
            time.put("source", "date-header");
            time.put("offset_s", Math.round((Net.lastDateLocal - Net.lastDate) / 1000.0));
        } else {
            time.put("net", null);
            time.put("source", "none");
            time.put("offset_s", null);
        }
        Map<String, Object> urtv = new TreeMap<>();
        List<Object> apps = r.ourApps();
        boolean any = false;
        for (Object o : apps) if (!"sa.urtv.doctor".equals(Json.obj(o).get("pkg"))) any = true;
        urtv.put("installed", any);
        urtv.put("apps", apps);
        return Report.build(app, Config.installId(c), time, r.tv(), urtv, checks, homeCause(), send, cityConsent, null, afterRestart,
            any ? previousCode : null, perf);
    }
}
