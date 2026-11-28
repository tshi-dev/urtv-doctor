package sa.urtv.doctor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.Classes;
import sa.urtv.doctor.core.Codes;
import sa.urtv.doctor.core.Compare;
import sa.urtv.doctor.core.Digits;
import sa.urtv.doctor.core.HomeCause;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Lists;
import sa.urtv.doctor.core.Report;
import sa.urtv.doctor.core.Rules;
import sa.urtv.doctor.core.Tips;

/** the rules, the HOME cause, the codes, the canonical JSON, the classes and the contract copies */
public class CoreTest {
    static Map<String, Object> m(Object... kv) {
        Map<String, Object> m = new TreeMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    // ------------------------------------------------------------ JSON and codes

    @Test
    public void canonicalJson() {
        Map<String, Object> x = m("b", 1L, "a", Arrays.asList(true, null, 0.5, 1.0, "q\"\\\n"), "é", "ع");
        assertEquals("{\"a\":[true,null,0.5,1,\"q\\\"\\\\\\u000a\"],\"b\":1,\"é\":\"ع\"}", Json.write(x));
        assertEquals(Json.write(x), Json.write(Json.parse(Json.write(x))));
        assertEquals("1.5", Json.num(1.5));
        assertEquals("0", Json.num(0.0));
    }

    /** the same vector is in server/test/canon.test.js: the two sides must agree */
    @Test
    public void hashVector() {
        Map<String, Object> r = m("schema", "urtv-doctor/1", "n", 3L, "f", 0.25, "s", "سلام", "l", Arrays.asList(1L, "x"), "hash", "ignored");
        assertEquals("{\"f\":0.25,\"l\":[1,\"x\"],\"n\":3,\"s\":\"سلام\",\"schema\":\"urtv-doctor/1\"}", Json.write(without(r)));
        assertEquals(Codes.sha256(Json.write(without(r))), Codes.reportHash(r));
        assertEquals(TestFiles.read("contract/fixtures/hash-vector.txt").trim(), Codes.reportHash(r));
    }

    static Map<String, Object> without(Map<String, Object> r) {
        Map<String, Object> c = new TreeMap<>(r);
        c.remove("hash");
        return c;
    }

    @Test
    public void shortCodeAndInstall() {
        String h = Codes.sha256("x");
        String code = Codes.shortCode(h);
        assertTrue(code, code.matches("^D-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}$"));
        assertEquals(code, Codes.normalizeCode(code.toLowerCase(Locale.ROOT).replace("-", " ")));
        assertEquals("D-0000-0000", Codes.shortCode("0000000000"));
        assertEquals("D-ZZZZ-ZZZZ", Codes.shortCode("ffffffffff"));
        assertEquals("D-1000-0000", Codes.normalizeCode("d-ioo0-oooo"));
        assertNull(Codes.normalizeCode("D-123"));
        for (int i = 0; i < 50; i++) assertTrue(Codes.validInstallId(Codes.newInstallId(new SecureRandom())));
        assertFalse(Codes.validInstallId("0123456789ABCDEFGHJKMNPQRI"));
    }

    @Test
    public void digits() {
        assertEquals("٤٫٤٫١", Digits.convert("4.4.1", false));
        assertEquals("٧٠٪", Digits.convert("70٪", false));
        assertEquals("12", Digits.convert("١٢", true));
    }

    // ------------------------------------------------------------ rules

    @Test
    public void rulesThresholds() {
        assertEquals(Check.FAIL, Rules.d1(m("sdk", 25L)).verdict);
        assertEquals(Check.PASS, Rules.d1(m("sdk", 26L)).verdict);
        assertEquals(Check.WARN, Rules.d2(m("major", 75L)).verdict);
        assertEquals(Check.FAIL, Rules.d2(m("major", 72L)).verdict);
        assertEquals(Check.FAIL, Rules.d2(m("major", null)).verdict);
        assertEquals(Check.PASS, Rules.d2(m("major", 80L)).verdict);
        assertEquals("js_missing:replace_all", Rules.d3(m("from_entries", true, "replace_all", false)).why);
        assertEquals(Check.WARN, Rules.d3(m("from_entries", true, "clamp", false)).verdict);
        assertEquals(Check.UNKNOWN, Rules.d3(m("error", "timeout")).verdict);
        assertEquals(Check.FAIL, Rules.s4(m("free_mb", 299L)).verdict);
        assertEquals(Check.WARN, Rules.s4(m("free_mb", 1000L)).verdict);
        assertEquals(Check.PASS, Rules.s4(m("free_mb", 1024L)).verdict);
        assertEquals(Check.UNKNOWN, Rules.s5(m("thermal", null)).verdict);
        assertEquals(Check.WARN, Rules.s5(m("thermal", 2L)).verdict);
        assertEquals(Check.FAIL, Rules.s5(m("thermal", 3L)).verdict);
        assertEquals(Check.PASS, Rules.s7(m("frames", 170L, "jank_pct", 5L)).verdict);
        assertEquals(Check.WARN, Rules.s7(m("frames", 170L, "jank_pct", 20L)).verdict);
        assertEquals(Check.FAIL, Rules.s7(m("frames", 170L, "jank_pct", 21L)).verdict);
        assertEquals(Check.WARN, Rules.s8(m("animator", 1.5, "transition", 1.0, "window", 1.0)).verdict);
        assertEquals("anim_off", Rules.s8(m("animator", 0.0, "transition", 1.0, "window", 1.0)).why);
        assertEquals(Check.WARN, Rules.s1(m("total_mb", 2000L, "avail_mb", 150L, "low_now", false, "tier", "MID")).verdict);
        assertEquals("LOW", Rules.tier(false, 1900, 4));
        assertEquals("MID", Rules.tier(false, 2394, 4));
        assertEquals("HIGH", Rules.tier(false, 2800, 4));
        assertEquals("LOW", Rules.tier(false, 4000, 2));
        assertEquals(Check.PASS, Rules.n1(m("transport", "wifi", "rssi", -67L)).verdict);
        assertEquals(Check.WARN, Rules.n1(m("transport", "wifi", "rssi", -70L)).verdict);
        assertEquals(Check.FAIL, Rules.n1(m("transport", "wifi", "rssi", -80L)).verdict);
        assertEquals(Check.PASS, Rules.n1(m("transport", "ethernet", "rssi", null)).verdict);
        assertEquals(Check.FAIL, Rules.n1(m("transport", "none")).verdict);
        assertEquals("captive", Rules.n2(m("captive", false, "probe", "200")).why);
        assertEquals(Check.PASS, Rules.n2(m("captive", false, "probe", "204")).verdict);
        assertEquals(Check.FAIL, Rules.t1(m("offset_s", 700L)).verdict);
        assertEquals(Check.WARN, Rules.t1(m("offset_s", -200L)).verdict);
        assertEquals(Check.PASS, Rules.t1(m("offset_s", 2L)).verdict);
        assertEquals(Check.FAIL, Rules.v1(m("timeout_ms", 86_400_000L)).verdict);
        assertEquals("HOME_OLDER", Rules.mismatch(500, 517));
        assertEquals("SAME", Rules.mismatch(517, 517));
        assertEquals("NONE", Rules.mismatch(-1, 517));
    }

    @Test
    public void n3AndQ1() {
        List<Object> hosts = new ArrayList<>();
        for (int i = 0; i < 6; i++) hosts.add(m("h", "x", "ok", i < 2, "fail", i < 2 ? "" : "tls"));
        assertEquals("tls", Rules.n3(m("hosts", hosts, "speed_kbs", null)).why);
        hosts.clear();
        for (int i = 0; i < 6; i++) hosts.add(m("h", "x", "ok", i > 0, "fail", i > 0 ? "" : "dns"));
        assertEquals(Check.WARN, Rules.n3(m("hosts", hosts, "speed_kbs", 900L)).verdict);
        List<Object> st = new ArrayList<>();
        for (int i = 0; i < 4; i++) st.add(m("ok", true, "kb16_ms", 900L, "alt", false));
        assertEquals(Check.PASS, Rules.q1(m("stations", st)).verdict);
        st.add(m("ok", false));
        assertEquals(Check.WARN, Rules.q1(m("stations", st)).verdict);
    }

    @Test
    public void keyTestRules() {
        Map<String, Object> keys = new TreeMap<>();
        for (String k : Rules.K1_KEYS) keys.put(k, "got");
        assertEquals(Check.PASS, Rules.k1(m("keys", keys, "stuck", 0L, "repeated", 0L)).verdict);
        keys.put("voice", "missing");
        assertEquals("nothing:voice", Rules.k1(m("keys", keys, "stuck", 0L, "repeated", 0L)).why);
        keys.put("left", "missing");
        assertEquals("missing:left", Rules.k1(m("keys", keys, "stuck", 0L, "repeated", 0L)).why);
        keys.put("left", "got");
        assertEquals(Check.FAIL, Rules.k1(m("keys", keys, "stuck", 1L, "repeated", 0L)).verdict);
        assertEquals(Check.FAIL, Rules.k2(m("n", 10L, "unanswered", 1L, "moves", 9L, "median_ms", 50L, "worst_ms", 80L)).verdict);
        assertEquals(Check.FAIL, Rules.k2(m("n", 30L, "unanswered", 0L, "moves", 3L, "median_ms", 50L, "worst_ms", 80L)).verdict);
        assertEquals(Check.PASS, Rules.k2(m("n", 30L, "unanswered", 0L, "moves", 30L, "median_ms", 100L, "worst_ms", 400L)).verdict);
        assertEquals(Check.WARN, Rules.k2(m("n", 30L, "unanswered", 0L, "moves", 30L, "median_ms", 150L, "worst_ms", 400L)).verdict);
        assertEquals(Check.FAIL, Rules.k2(m("n", 30L, "unanswered", 0L, "moves", 30L, "median_ms", 90L, "worst_ms", 1200L)).verdict);
        assertEquals(150, Rules.median(Arrays.asList(100L, 200L)));
        List<Check> l = new ArrayList<>(Arrays.asList(Rules.k4(m("others_filter_keys", 1L)), new Check("K2", Check.FAIL, "slow", null)));
        assertEquals("key_filter_slow", Rules.find(Rules.cross(l), "K4").why);
    }

    // ------------------------------------------------------------ HOME

    static Map<String, Object> h1(String def, String... cands) {
        List<Object> l = new ArrayList<>();
        for (int i = 0; i < cands.length; i += 2) l.add(m("pkg", cands[i], "kind", cands[i + 1], "enabled", true, "system", true, "priority", 0L));
        return m("default", def, "candidates", l);
    }

    @Test
    public void homeCauseTable() {
        Map<String, Object> ok3 = m("provisioned", 1L, "setup_complete", 1L, "wizard_enabled", false, "wizard_home", false, "cast_device", false);
        assertEquals("not_installed", HomeCause.decide(false, false, null, null, null, null, null, false));
        assertEquals("signed_other_key", HomeCause.decide(true, true, null, null, null, null, null, false));
        assertEquals("not_provisioned", HomeCause.decide(true, false, null, m("provisioned", 0L), null, null, null, false));
        Map<String, Object> wiz = m("provisioned", 1L, "wizard_enabled", true, "wizard_home", true, "cast_device", false);
        assertEquals("wizard_owns_home", HomeCause.decide(true, false, h1(null, "sa.urtv.home", "ours", "com.google.android.tungsten.setupwraith", "wizard"), wiz, null, null, null, true));
        wiz.put("cast_device", true);
        assertEquals("cast_device_wizard", HomeCause.decide(true, false, h1(null, "com.google.android.tungsten.setupwraith", "wizard"), wiz, null, null, null, true));
        assertEquals("gtv_starts_launcherx", HomeCause.decide(true, false, h1("sa.urtv.home", "sa.urtv.home", "ours"), ok3, null, null,
            m("pressed", "left", "reached_ours", false), true));
        assertEquals("stock_reenabled_at_boot", HomeCause.decide(true, false, h1("sa.urtv.home", "sa.urtv.home", "ours"), ok3,
            m("stock", Arrays.asList(m("pkg", "com.google.android.tvlauncher", "enabled", true, "ours_off", true, "on_at_boot", 2L))), null, null, false));
        assertEquals("operator_launcher", HomeCause.decide(true, false, h1("com.jm.jmlauncher", "com.jm.jmlauncher", "operator", "sa.urtv.home", "ours"), ok3, null, null, null, false));
        assertEquals("other_launcher", HomeCause.decide(true, false, h1("other", "other", "other", "sa.urtv.home", "ours"), ok3, null, null, null, false));
        assertEquals("no_default", HomeCause.decide(true, false, h1(null, "sa.urtv.home", "ours", "com.google.android.tvlauncher", "stock"), ok3, null, null, null, false));
        assertEquals("unknown_own_home", HomeCause.decide(true, false, h1(null, "sa.urtv.home", "ours", "other", "other"), ok3, null, null, null, false));
        assertEquals("ok", HomeCause.decide(true, false, h1("sa.urtv.home", "sa.urtv.home", "ours"), ok3, null, null, m("pressed", "left"), true));
        for (String c : HomeCause.ORDER) assertTrue(TestFiles.read("contract/doctor-report-1.schema.json").contains("\"" + c + "\""));
    }

    // ------------------------------------------------------------ classes, tips, comparison

    @Test
    public void classesAndRecheck() {
        List<Check> l = Arrays.asList(new Check("N1", Check.WARN, "weak_signal", m("transport", "wifi", "rssi", -70L)),
            new Check("T1", Check.PASS, "ok", null), new Check("Q1", Check.SKIP, "quick", null), new Check("V1", Check.UNKNOWN, "x", null));
        Map<String, String> st = Classes.statuses(l, null);
        assertEquals(Arrays.asList("wifi", "clock", "saver"), new ArrayList<>(st.keySet()));
        assertEquals(Classes.PROBLEM, st.get("wifi"));
        assertEquals(Classes.UNKNOWN, st.get("saver"));
        Map<String, String> fx = new TreeMap<>();
        fx.put("wifi", "4.4.1");
        assertEquals(Classes.FIXED, Classes.statuses(l, fx).get("wifi"));
        assertEquals("فيها مشكلة", Classes.words(Classes.FIXED));
        assertEquals("فيه شيئين يبيلهم انتباه", Classes.summary(2));
        assertEquals("٨ أشياء تمام", Classes.okLine(8));
        assertEquals("١١ شي تمام", Classes.okLine(11));
        assertEquals("فيه ٣ أشياء تبيلها انتباه", Classes.summary(3));
        Map<String, String> now = new TreeMap<>(st);
        now.put("wifi", Classes.OK);
        assertEquals(Arrays.asList("wifi"), Classes.compare(st, now).get("better"));
        assertEquals(Arrays.asList("wifi_weak"), Rules.localTips(l, "ok", true, true));
        assertEquals("wifi_weak", Rules.localCause(l, "ok"));
        assertEquals("wizard_owns_home", Rules.localCause(l, "wizard_owns_home"));
        assertTrue(Rules.localTips(l, "wizard_owns_home", true, true).contains("wifi_rejoin"));
        assertFalse(Rules.localTips(l, "wizard_owns_home", true, false).contains("wifi_rejoin"));
        for (String[] c : Classes.ALL) for (String id : c[3].split(" ")) assertTrue(id, Report.ALL.contains(id));
        List<Object> cj = Json.arr(TestFiles.json("contract/classes.json").get("classes"));
        assertEquals(cj.size(), Classes.ALL.length);
        for (int i = 0; i < cj.size(); i++) {
            assertEquals(Json.obj(cj.get(i)).get("id"), Classes.ALL[i][0]);
            assertEquals(String.join(" ", (List) Json.arr(Json.obj(cj.get(i)).get("checks"))), Classes.ALL[i][3]);
        }
        assertEquals(34, Report.ALL.size());
    }

    @Test
    public void compareLine() {
        Map<String, Object> med = Json.obj(Json.parse("{\"groups\":{\"sdk31+-MID\":{\"k2_median_ms\":[40,50,60,70,80,90,100,120,150],\"jank_pct\":[1,2,3,4,5,6,8,10,15]}}}"));
        assertEquals("أسرع من ٦٠٪ من التلفزيونات المشابهة", Compare.line(med, 34, "MID", 65L, null));
        assertNull(Compare.line(med, 34, "MID", 130L, null));
        assertNull(Compare.line(med, 26, "MID", 30L, null));
        assertEquals("أسرع من ٩٠٪ من التلفزيونات المشابهة", Compare.line(med, 34, "MID", 10L, 0L));
    }

    // ------------------------------------------------------------ the contract copies and the tips' safety

    @Test
    public void listsAndTipsAreTheContract() {
        Map<String, Object> pk = TestFiles.json("contract/packages.json");
        assertEquals(Json.arr(pk.get("keep")), Arrays.asList((Object[]) Lists.KEEP));
        assertEquals(Json.arr(pk.get("ours")), Arrays.asList((Object[]) Lists.OURS));
        assertEquals(93, Lists.KEEP.length);
        List<Object> tips = Json.arr(TestFiles.json("contract/tips.json").get("tips"));
        assertEquals(tips.size(), Tips.IDS.length);
        for (int i = 0; i < tips.size(); i++) {
            Map<String, Object> t = Json.obj(tips.get(i));
            assertEquals(t.get("id"), Tips.IDS[i]);
            assertEquals(t.get("ar"), Tips.AR[i]);
        }
        for (Object o : Json.arr(TestFiles.json("contract/known.json").get("causes"))) {
            Map<String, Object> c = Json.obj(o);
            assertTrue(((String) c.get("id")).matches("^[a-z_]{2,40}$"));
            for (Object t : Json.arr(c.get("tips"))) assertTrue(t + " is not a vetted tip", Tips.ar((String) t) != null);
        }
    }

    /** PLAN.md 7.1: never a factory reset, turning packages off or on, uninstalling, accounts, PINs, payments, developer options, adb */
    static final String[] NEVER_IN_A_TIP = {"ضبط المصنع", "إعادة تعيين", "إعادة ضبط", "تعطيل", "عطّل", "إلغاء التثبيت", "أوقف التطبيق",
        "حساب", "الحسابات", "رمز سري", "الرمز السري", "PIN", "دفع", "الدفع", "بطاقة", "خيارات المطوّر", "المطور", "adb", "ADB",
        "factory", "reset", "disable", "uninstall", "account", "payment", "developer", "root"};

    @Test
    public void tipsSayNothingUnsafe() {
        for (int i = 0; i < Tips.IDS.length; i++) {
            for (String bad : NEVER_IN_A_TIP) {
                assertFalse(Tips.IDS[i] + " says " + bad, Tips.AR[i].contains(bad));
                assertFalse(Tips.IDS[i] + " (short) says " + bad, Tips.AR_SHORT[i].contains(bad));
                assertFalse(Tips.IDS[i] + " says " + bad, Tips.EN[i].toLowerCase(Locale.ROOT).contains(bad.toLowerCase(Locale.ROOT)));
            }
            assertFalse("no «·» on screen", Tips.AR[i].contains("·"));
        }
        assertTrue("wifi_rejoin keeps its guard", Tips.ar("wifi_rejoin").startsWith("إذا تعرف كلمة سر الواي فاي"));
        assertTrue("and in its short words", Tips.arShort("wifi_rejoin").startsWith("إذا تعرف كلمة سر الواي فاي"));
        for (String s : Tips.AR_SHORT) assertFalse("no menu path in the short words: " + s, s.contains("←"));
    }
}
