package sa.urtv.doctor.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The verdict of each check from its raw values (PLAN.md section 6), with no Android in it. The Android side only reads; every
 * threshold lives here and is tested on fixtures (RulesTest).
 */
public final class Rules {
    private Rules() { }

    // ------------------------------------------------------------ helpers

    static Long n(Map<String, Object> m, String k) {
        Object o = m == null ? null : m.get(k);
        return o instanceof Number ? ((Number) o).longValue() : null;
    }

    static Double d(Map<String, Object> m, String k) {
        Object o = m == null ? null : m.get(k);
        return o instanceof Number ? ((Number) o).doubleValue() : null;
    }

    static Boolean bool(Map<String, Object> m, String k) {
        Object o = m == null ? null : m.get(k);
        return o instanceof Boolean ? (Boolean) o : null;
    }

    static boolean t(Map<String, Object> m, String k) { return Boolean.TRUE.equals(bool(m, k)); }

    static String s(Map<String, Object> m, String k) {
        Object o = m == null ? null : m.get(k);
        return o instanceof String ? (String) o : null;
    }

    static List<Object> list(Map<String, Object> m, String k) {
        return m == null ? null : Json.arr(m.get(k));
    }

    private static Check c(String id, String v, String why, Map<String, Object> raw) { return new Check(id, v, why, raw); }

    // ------------------------------------------------------------ the TV

    public static Check d1(Map<String, Object> raw) {
        Long sdk = n(raw, "sdk");
        if (sdk == null) return c("D1", Check.UNKNOWN, "unread", raw);
        return sdk < 26 ? c("D1", Check.FAIL, "sdk_too_old", raw) : c("D1", Check.PASS, "ok", raw);
    }

    public static Check d2(Map<String, Object> raw) {
        Long major = n(raw, "major");
        if (major == null) return c("D2", Check.FAIL, "no_webview", raw);
        if (major >= 80) return c("D2", Check.PASS, "ok", raw);
        if (major >= 73) return c("D2", Check.WARN, "webview_old", raw);
        return c("D2", Check.FAIL, "webview_too_old", raw);
    }

    public static final String[] JS_FEATURES = {"from_entries", "flat", "match_all", "replace_all", "all_settled", "opt_chain", "nullish"};
    public static final String[] CSS_FEATURES = {"flex_gap", "clamp"};

    public static Check d3(Map<String, Object> raw) {
        if (raw == null) return c("D3", Check.UNKNOWN, "no_run", null);
        boolean any = false;
        for (String f : JS_FEATURES) {
            Boolean b = bool(raw, f);
            if (b != null) any = true;
            if (Boolean.FALSE.equals(b)) return c("D3", Check.FAIL, "js_missing:" + f, raw);
        }
        for (String f : CSS_FEATURES) {
            Boolean b = bool(raw, f);
            if (b != null) any = true;
            if (Boolean.FALSE.equals(b)) return c("D3", Check.WARN, "css_missing:" + f, raw);
        }
        if (!any) return c("D3", Check.UNKNOWN, s(raw, "error") == null ? "no_answer" : "error", raw);
        return c("D3", Check.PASS, "ok", raw);
    }

    // ------------------------------------------------------------ HOME

    public static Check h1(Map<String, Object> raw, boolean urtv) {
        if (raw == null) return c("H1", Check.UNKNOWN, "unread", null);
        String def = s(raw, "default");
        String kind = defaultKind(raw);
        if (def == null) return c("H1", Check.WARN, "no_default", raw);
        if ("ours".equals(kind)) return c("H1", Check.PASS, "ours", raw);
        return c("H1", urtv ? Check.FAIL : Check.PASS, "default_" + kind, raw);
    }

    /** the kind of the default HOME answer, from the candidates list */
    public static String defaultKind(Map<String, Object> h1) {
        String def = s(h1, "default");
        if (def == null) return null;
        List<Object> cands = list(h1, "candidates");
        if (cands != null) {
            for (Object o : cands) {
                Map<String, Object> m = Json.obj(o);
                if (def.equals(s(m, "pkg"))) return s(m, "kind");
            }
        }
        return "other";
    }

    public static Check h2(Map<String, Object> raw) {
        if (raw == null || bool(raw, "role_available") == null) return c("H2", Check.UNKNOWN, "sdk_lt_29", raw);
        if (Boolean.FALSE.equals(bool(raw, "role_ours"))) return c("H2", Check.WARN, "role_not_ours", raw);
        if (!t(raw, "role_available")) return c("H2", Check.WARN, "no_role", raw);
        return c("H2", Check.PASS, t(raw, "request_screen") ? "ok" : "no_request_screen", raw);
    }

    public static Check h3(Map<String, Object> raw) {
        if (raw == null) return c("H3", Check.UNKNOWN, "unread", null);
        Long prov = n(raw, "provisioned"), setup = n(raw, "setup_complete");
        if ((prov != null && prov == 0) || (setup != null && setup == 0)) return c("H3", Check.FAIL, "not_provisioned", raw);
        if (t(raw, "wizard_enabled") && t(raw, "wizard_home")) return c("H3", Check.WARN, t(raw, "cast_device") ? "cast_wizard_home" : "wizard_home", raw);
        return c("H3", Check.PASS, s(raw, "wizard") == null ? "no_wizard" : "wizard_quiet", raw);
    }

    public static Check h4(Map<String, Object> raw, boolean urtv) {
        if (raw == null) return c("H4", Check.UNKNOWN, "unread", null);
        int on = 0;
        for (Object o : list(raw, "stock")) {
            Map<String, Object> m = Json.obj(o);
            Long boot = n(m, "on_at_boot");
            if (t(m, "ours_off") && boot != null && boot > 0) return c("H4", Check.FAIL, "reenabled_at_boot", raw);
            if (t(m, "enabled")) on++;
        }
        if (urtv && on > 0) return c("H4", Check.PASS, "stock_on", raw);
        return c("H4", Check.PASS, on > 0 ? "stock_on" : "stock_off", raw);
    }

    public static Check h5(Map<String, Object> raw) {
        if (raw == null) return c("H5", Check.UNKNOWN, "unread", null);
        List<Object> op = list(raw, "operator");
        if (op != null && !op.isEmpty()) return c("H5", Check.WARN, "operator", raw);
        Long other = n(raw, "other");
        if (other != null && other > 0) return c("H5", Check.WARN, "other_launcher", raw);
        return c("H5", Check.PASS, "none", raw);
    }

    public static Check h6(Map<String, Object> raw) {
        if (raw == null) return c("H6", Check.UNKNOWN, "unread", null);
        if (t(raw, "home_settings") || t(raw, "default_apps")) return c("H6", Check.PASS, "ok", raw);
        return c("H6", Check.WARN, "no_home_screen", raw);
    }

    public static Check h7(Map<String, Object> raw, boolean urtv) {
        String p = s(raw, "pressed");
        if (p == null || "skipped".equals(p) || "none".equals(p)) return c("H7", Check.SKIP, "not_run", raw);
        if ("missing".equals(p)) return c("H7", Check.WARN, "home_missing", raw);
        if ("stuck".equals(p)) return c("H7", Check.FAIL, "home_stuck", raw);
        if (urtv && Boolean.FALSE.equals(bool(raw, "reached_ours"))) return c("H7", Check.FAIL, "not_ours", raw);
        return c("H7", Check.PASS, p, raw);
    }

    // ------------------------------------------------------------ slowness

    public static Check s1(Map<String, Object> raw) {
        if (raw == null) return c("S1", Check.UNKNOWN, "unread", null);
        Long total = n(raw, "total_mb"), avail = n(raw, "avail_mb");
        if (t(raw, "low_now") || (total != null && avail != null && total > 0 && avail * 10 < total)) return c("S1", Check.WARN, "mem_low", raw);
        if ("LOW".equals(s(raw, "tier")) && "off".equals(s(raw, "lite"))) return c("S1", Check.WARN, "lite_off", raw);
        return c("S1", Check.PASS, "tier_" + s(raw, "tier"), raw);
    }

    /** UrTV's Ram.tier: the low-RAM flag or under 2000 MB is LOW, under 2600 MB MID; two cores or fewer LOW */
    public static String tier(boolean lowRam, long totalMb, int cores) {
        if (cores > 0 && cores <= 2) return "LOW";
        if (lowRam || (totalMb > 0 && totalMb < 2000)) return "LOW";
        return totalMb > 0 && totalMb < 2600 ? "MID" : "HIGH";
    }

    public static Check s2(Map<String, Object> raw) {
        if (raw == null) return c("S2", Check.UNKNOWN, "unread", null);
        Long cores = n(raw, "cores");
        if ((cores != null && cores <= 2) || Boolean.FALSE.equals(bool(raw, "abi64"))) return c("S2", Check.WARN, "weak_cpu", raw);
        return c("S2", Check.PASS, "ok", raw);
    }

    public static Check s3(Map<String, Object> raw) {
        if (raw == null) return c("S3", Check.UNKNOWN, "unread", null);
        return c("S3", Check.PASS, "own_view", raw);
    }

    public static Check s4(Map<String, Object> raw) {
        Long free = n(raw, "free_mb");
        if (free == null) return c("S4", Check.UNKNOWN, "unread", raw);
        if (free < 300) return c("S4", Check.FAIL, "storage_critical", raw);
        if (free < 1024) return c("S4", Check.WARN, "storage_low", raw);
        return c("S4", Check.PASS, "ok", raw);
    }

    public static Check s5(Map<String, Object> raw) {
        Long th = n(raw, "thermal");
        if (th == null) return c("S5", Check.UNKNOWN, "sdk_lt_29", raw);
        if (th >= 3) return c("S5", Check.FAIL, "hot", raw);
        if (th == 2) return c("S5", Check.WARN, "warm", raw);
        return c("S5", Check.PASS, "ok", raw);
    }

    public static Check s7(Map<String, Object> raw) {
        Long frames = n(raw, "frames"), jank = n(raw, "jank_pct");
        if (frames == null || frames < 10 || jank == null) return c("S7", Check.UNKNOWN, "few_frames", raw);
        if (jank <= 5) return c("S7", Check.PASS, "smooth", raw);
        if (jank <= 20) return c("S7", Check.WARN, "some_jank", raw);
        return c("S7", Check.FAIL, "janky", raw);
    }

    public static Check s8(Map<String, Object> raw) {
        if (raw == null) return c("S8", Check.UNKNOWN, "unread", null);
        boolean zero = false;
        for (String k : new String[] {"animator", "transition", "window"}) {
            Double v = d(raw, k);
            if (v != null && v > 1.0) return c("S8", Check.WARN, "slow_anim", raw);
            if (v != null && v == 0.0) zero = true;
        }
        return c("S8", Check.PASS, zero ? "anim_off" : "ok", raw);
    }

    // ------------------------------------------------------------ the remote

    public static final String[] K1_KEYS = {"up", "down", "left", "right", "ok", "back", "home", "color", "app", "settings", "voice"};
    static final String[] K1_MUST = {"up", "down", "left", "right", "ok", "back"};

    /**
     * K1 (Doctor 1010): a key nobody pressed is never a problem. «missing» is a step that ran out with no key at all (the person
     * did not press: SKIP); «lost» is a step where the person pressed other keys and the asked one never arrived (FAIL for the
     * arrows, OK and Back, WARN for the rest). Only lost keys and stuck or repeated presses make K1 a problem.
     */
    public static Check k1(Map<String, Object> raw) {
        Map<String, Object> keys = raw == null ? null : Json.obj(raw.get("keys"));
        if (keys == null) return c("K1", Check.SKIP, "not_run", raw);
        int got = 0;
        for (String k : K1_KEYS) if ("got".equals(s(keys, k)) || "left".equals(s(keys, k))) got++;
        if (got == 0) return c("K1", Check.SKIP, "not_run", raw);
        for (String k : K1_MUST) if ("lost".equals(s(keys, k))) return c("K1", Check.FAIL, "lost:" + k, raw);
        Long stuck = n(raw, "stuck"), rep = n(raw, "repeated");
        if (stuck != null && stuck > 0) return c("K1", Check.FAIL, "stuck", raw);
        for (String k : K1_KEYS) if ("stuck".equals(s(keys, k))) return c("K1", Check.FAIL, "stuck:" + k, raw);
        if (rep != null && rep > 0) return c("K1", Check.WARN, "repeated", raw);
        for (String k : new String[] {"app", "voice", "settings", "color"}) {
            if ("lost".equals(s(keys, k))) return c("K1", Check.WARN, "nothing:" + k, raw);
        }
        for (String k : K1_MUST) if ("missing".equals(s(keys, k))) return c("K1", Check.SKIP, "not_pressed:" + k, raw);
        return c("K1", Check.PASS, "ok", raw);
    }

    public static Check k2(Map<String, Object> raw) {
        Long n = n(raw, "n");
        if (n == null || n == 0) return c("K2", Check.SKIP, "not_run", raw);
        Long un = n(raw, "unanswered"), moves = n(raw, "moves"), med = n(raw, "median_ms"), worst = n(raw, "worst_ms");
        if ((un != null && un > 0) || (moves != null && moves < 4)) return c("K2", Check.FAIL, "unanswered", raw);
        if ((med != null && med > 300) || (worst != null && worst > 1000)) return c("K2", Check.FAIL, "slow", raw);
        if (med != null && med > 100) return c("K2", Check.WARN, "slowish", raw);
        return c("K2", Check.PASS, "ok", raw);
    }

    /** K2's median of a list of latencies */
    public static long median(List<Long> v) {
        if (v.isEmpty()) return 0;
        List<Long> s = new ArrayList<>(v);
        java.util.Collections.sort(s);
        int m = s.size() / 2;
        return s.size() % 2 == 1 ? s.get(m) : (s.get(m - 1) + s.get(m)) / 2;
    }

    public static Check k3(Map<String, Object> raw) {
        if (raw == null) return c("K3", Check.SKIP, "no_key", null);
        return c("K3", Check.PASS, t(raw, "external") ? "external" : "builtin", raw);
    }

    public static Check k4(Map<String, Object> raw) {
        if (raw == null) return c("K4", Check.UNKNOWN, "unread", null);
        Long f = n(raw, "others_filter_keys");
        if (f != null && f > 0) return c("K4", Check.WARN, "key_filter", raw);
        if (t(raw, "ours_lost")) return c("K4", Check.WARN, "ours_lost", raw);
        return c("K4", Check.PASS, "ok", raw);
    }

    public static Check k5(Map<String, Object> raw) {
        Long cec = n(raw, "cec");
        if (cec == null) return c("K5", Check.UNKNOWN, "unreadable", raw);
        return c("K5", Check.PASS, cec == 1 ? "on" : "off", raw);
    }

    // ------------------------------------------------------------ network

    public static Check n1(Map<String, Object> raw) {
        if (raw == null) return c("N1", Check.UNKNOWN, "unread", null);
        String tr = s(raw, "transport");
        if ("none".equals(tr)) return c("N1", Check.FAIL, "offline", raw);
        if ("ethernet".equals(tr)) return c("N1", Check.PASS, "ethernet", raw);
        Long rssi = n(raw, "rssi");
        if (!"wifi".equals(tr)) return c("N1", Check.PASS, "other", raw);
        if (rssi == null) return c("N1", Check.UNKNOWN, "no_rssi", raw);
        if (rssi >= -67) return c("N1", Check.PASS, "strong", raw);
        if (rssi >= -75) return c("N1", Check.WARN, "weak_signal", raw);
        return c("N1", Check.FAIL, "very_weak_signal", raw);
    }

    public static Check n2(Map<String, Object> raw) {
        String p = s(raw, "probe");
        if (p == null || "skipped".equals(p)) return c("N2", Check.SKIP, "not_run", raw);
        if (t(raw, "captive") || "200".equals(p) || "30x".equals(p)) return c("N2", Check.FAIL, "captive", raw);
        if ("fail".equals(p)) return c("N2", Check.FAIL, "no_internet", raw);
        return c("N2", Check.PASS, "ok", raw);
    }

    public static Check n3(Map<String, Object> raw) {
        List<Object> hosts = list(raw, "hosts");
        if (hosts == null || hosts.isEmpty()) return c("N3", Check.SKIP, "not_run", raw);
        int fail = 0, tls = 0;
        for (Object o : hosts) {
            Map<String, Object> m = Json.obj(o);
            if (!t(m, "ok")) {
                fail++;
                if ("tls".equals(s(m, "fail"))) tls++;
            }
        }
        if (fail * 2 > hosts.size()) return c("N3", Check.FAIL, tls * 2 > hosts.size() ? "tls" : "most_fail", raw);
        if (fail > 0) return c("N3", Check.WARN, "some_fail", raw);
        Long sp = n(raw, "speed_kbs");
        if (sp != null && sp < 100) return c("N3", Check.WARN, "slow", raw);
        return c("N3", Check.PASS, "ok", raw);
    }

    // ------------------------------------------------------------ the rest

    public static Check t1(Map<String, Object> raw) {
        Long off = n(raw, "offset_s");
        if (off == null) return c("T1", Check.UNKNOWN, "no_net_time", raw);
        long a = Math.abs(off);
        if (a > 600) return c("T1", Check.FAIL, "clock_off", raw);
        if (a > 120) return c("T1", Check.WARN, "clock_drift", raw);
        if (Boolean.FALSE.equals(bool(raw, "zone_same"))) return c("T1", Check.WARN, "zone", raw);
        return c("T1", Check.PASS, "ok", raw);
    }

    public static Check q1(Map<String, Object> raw) {
        List<Object> st = list(raw, "stations");
        if (st == null || st.isEmpty()) return c("Q1", Check.SKIP, "not_run", raw);
        int ok = 0;
        boolean slow = false;
        for (Object o : st) {
            Map<String, Object> m = Json.obj(o);
            if (t(m, "ok")) {
                ok++;
                Long kb = n(m, "kb16_ms");
                if (t(m, "alt") || (kb != null && kb > 3000)) slow = true;
            } else slow = true;
        }
        if (ok == 0) return c("Q1", Check.FAIL, "none", raw);
        if (ok * 2 < st.size()) return c("Q1", Check.FAIL, "most_fail", raw);
        return slow ? c("Q1", Check.WARN, "some_slow", raw) : c("Q1", Check.PASS, "ok", raw);
    }

    /** signerKnown: false on a debug build of the doctor, whose key is not ours, so "ours" says nothing then */
    public static Check a1(Map<String, Object> raw, boolean signerKnown) {
        List<Object> apps = list(raw, "apps");
        if (apps == null) return c("A1", Check.UNKNOWN, "unread", raw);
        int others = 0;
        long homeBuild = -1;
        for (Object o : apps) {
            Map<String, Object> m = Json.obj(o);
            if ("sa.urtv.doctor".equals(s(m, "pkg"))) continue;
            others++;
            if (signerKnown && Boolean.FALSE.equals(bool(m, "ours"))) return c("A1", Check.FAIL, "other_key:" + s(m, "pkg"), raw);
            if ("sa.urtv.home".equals(s(m, "pkg"))) homeBuild = n(m, "build") == null ? -1 : n(m, "build");
        }
        if (others == 0) return c("A1", Check.SKIP, "not_installed", raw);
        String mm = s(raw, "mismatch");
        if ("HOME_OLDER".equals(mm) || "SAVER_OLDER".equals(mm)) return c("A1", Check.FAIL, "mismatch", raw);
        Long newest = n(raw, "newest");
        if (newest != null && homeBuild >= 0 && homeBuild < newest) return c("A1", Check.WARN, "behind", raw);
        return c("A1", Check.PASS, signerKnown ? "ok" : "ok_signer_unchecked", raw);
    }

    /** UrTV's VersionMismatchRule, by build numbers: the screensaver and the home must be the same build */
    public static String mismatch(long home, long saver) {
        if (home < 0 || saver < 0) return "NONE";
        if (home == saver) return "SAME";
        return home < saver ? "HOME_OLDER" : "SAVER_OLDER";
    }

    public static Check p1(Map<String, Object> raw, boolean urtv) {
        if (raw == null) return c("P1", Check.UNKNOWN, "unread", null);
        List<Object> ours = list(raw, "off_ours");
        if (ours != null && !ours.isEmpty()) return c("P1", Check.FAIL, "off_by_us", raw);
        List<Object> unk = list(raw, "off_unknown");
        if (!urtv && unk != null && !unk.isEmpty()) return c("P1", Check.WARN, "off", raw);
        if (!t(raw, "recognizer") && !t(raw, "speech_activity")) return c("P1", Check.WARN, "no_voice", raw);
        return c("P1", Check.PASS, "ok", raw);
    }

    public static Check v1(Map<String, Object> raw) {
        if (raw == null) return c("V1", Check.UNKNOWN, "unread", null);
        Long to = n(raw, "timeout_ms"), idle = n(raw, "idle_set_ms");
        if (to != null && to >= 86_400_000L) return c("V1", Check.FAIL, "never", raw);
        if (to != null && idle != null && !to.equals(idle)) return c("V1", Check.WARN, "put_back", raw);
        if (t(raw, "readable") && Boolean.FALSE.equals(bool(raw, "ours_chosen")) && t(raw, "dream_installed")) return c("V1", Check.WARN, "other_dream", raw);
        return c("V1", Check.PASS, to == null ? "timeout_unread" : "ok", raw);
    }

    public static Check u1(Map<String, Object> raw) {
        if (raw == null || !"yes".equals(s(raw, "asked"))) return c("U1", Check.SKIP, "not_asked", raw);
        Long un = n(raw, "unmountable"), rem = n(raw, "removable");
        if (un != null && un > 0) return c("U1", Check.FAIL, "unmountable", raw);
        if (rem == null || rem == 0) return c("U1", Check.FAIL, "none_seen", raw);
        return c("U1", Check.PASS, "ok", raw);
    }

    // ------------------------------------------------------------ cross-checks and tips

    /** rules that need two checks: K4 with K2 slow is FAIL */
    public static List<Check> cross(List<Check> in) {
        Check k2 = find(in, "K2");
        List<Check> out = new ArrayList<>();
        for (Check ch : in) {
            if ("K4".equals(ch.id) && Check.WARN.equals(ch.verdict) && "key_filter".equals(ch.why) && k2 != null && Check.FAIL.equals(k2.verdict)) {
                out.add(new Check("K4", Check.FAIL, "key_filter_slow", ch.raw));
            } else out.add(ch);
        }
        return out;
    }

    public static Check find(List<Check> l, String id) {
        for (Check c : l) if (c.id.equals(id)) return c;
        return null;
    }

    static boolean bad(List<Check> l, String id) {
        Check c = find(l, id);
        return c != null && c.bad();
    }

    static boolean fail(List<Check> l, String id) {
        Check c = find(l, id);
        return c != null && Check.FAIL.equals(c.verdict);
    }

    /** the vetted tips the local rules allow (PLAN.md 7.1), in the table's order */
    public static List<String> localTips(List<Check> l, String homeCause, boolean urtv, boolean wifiRejoinApproved) {
        Set<String> t = new LinkedHashSet<>();
        Check n1 = find(l, "N1");
        if (n1 != null && n1.bad() && n1.why.contains("signal")) t.add("wifi_weak");
        if (fail(l, "N2") && "captive".equals(find(l, "N2").why)) t.add("captive");
        Check t1 = find(l, "T1");
        if (t1 != null && Check.FAIL.equals(t1.verdict)) {
            Long auto = n(t1.raw, "auto_time");
            if (auto != null && auto == 0) t.add("clock_auto");
        }
        if (bad(l, "S4")) t.add("storage");
        Check a1 = find(l, "A1");
        if (a1 != null && a1.bad() && ("behind".equals(a1.why) || "mismatch".equals(a1.why))) t.add("update");
        Check s1 = find(l, "S1");
        if (urtv && s1 != null && s1.bad()) t.add("lite_on");
        if (bad(l, "S5")) t.add("restart");
        Check k3 = find(l, "K3");
        if (fail(l, "K1") && k3 != null && t(k3.raw, "external")) t.add("remote_pair");
        Check u1 = find(l, "U1");
        if (u1 != null && Check.FAIL.equals(u1.verdict)) t.add("unmountable".equals(u1.why) ? "usb_fat32" : "usb_port");
        if (wifiRejoinApproved && "wizard_owns_home".equals(homeCause)) t.add("wifi_rejoin");
        if (wizardOffFits(homeCause)) t.add("wizard_off");
        return new ArrayList<>(t);
    }

    /** wizard_off («إعداد تلفزيوني» turns the wizard off) only where UrTV is installed and the wizard is the cause */
    public static boolean wizardOffFits(String homeCause) {
        return "wizard_still_home".equals(homeCause) || "wizard_owns_home".equals(homeCause);
    }

    /** layer 1 of «تحليل»: the first known cause the local rules can tell, or null (contract/known.json ids) */
    public static String localCause(List<Check> l, String homeCause) {
        if (homeCause != null && !"ok".equals(homeCause) && !"not_installed".equals(homeCause) && !"unknown".equals(homeCause)) return homeCause;
        Check n3 = find(l, "N3"), t1 = find(l, "T1");
        if (fail(l, "N1") && "offline".equals(find(l, "N1").why)) return null;
        if (fail(l, "N2") && "captive".equals(find(l, "N2").why)) return "captive_portal";
        if (n3 != null && Check.FAIL.equals(n3.verdict) && "tls".equals(n3.why) && t1 != null && Check.FAIL.equals(t1.verdict)) return "tls_clock";
        if (t1 != null && Check.FAIL.equals(t1.verdict)) return "clock_off";
        if (fail(l, "S4")) return "storage_low";
        if (fail(l, "S5")) return "overheating";
        // K1 is a cause only for keys pressed and lost (a key nobody pressed is SKIP, never FAIL)
        if (fail(l, "K1")) return find(l, "K1").why.startsWith("stuck") ? "remote_stuck" : find(l, "K1").why.startsWith("lost") ? "remote_keys_missing" : null;
        if (fail(l, "K4")) return "key_filter_app";
        if (fail(l, "K2")) return "dpad_slow";
        if (fail(l, "D2") || fail(l, "D3")) return "webview_old";
        Check a1 = find(l, "A1");
        if (a1 != null && Check.FAIL.equals(a1.verdict)) return a1.why.startsWith("other_key") ? "signed_other_key" : "apps_mismatch";
        if (fail(l, "P1")) return "protected_off_by_us";
        if (fail(l, "V1")) return "saver_never";
        Check n1 = find(l, "N1");
        if (n1 != null && n1.bad() && n1.why.contains("signal")) return "wifi_weak";
        if (n3 != null && Check.FAIL.equals(n3.verdict)) return "hosts_blocked";
        if (fail(l, "Q1") && n3 != null && Check.PASS.equals(n3.verdict)) return "radio_down";
        if (fail(l, "S7")) return bad(l, "S1") ? "memory_low" : "janky_ui";
        if (fail(l, "U1")) return "unmountable".equals(find(l, "U1").why) ? "usb_unmountable" : "usb_not_seen";
        return null;
    }
}
