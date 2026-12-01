package sa.urtv.doctor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.probe.Device;
import sa.urtv.doctor.probe.Probes;

/**
 * Owner addition 1: fails if any probe can write, or reach outside its allow-list.
 *  1. the Device interface (all a probe can touch) has only reading methods;
 *  2. every probe, run with every allowed parameter, touches Device only with allowed values, and names no package outside our lists;
 *  3. anything outside the lists (unknown ids, values, extra keys, too many probes, repeats) is refused;
 *  4. the app's sources hold no writing or personal-data API, and the manifest asks for no other permission;
 *  5. the probes and their lists are exactly contract/probes.json.
 */
public class ProbeSafetyTest {

    /** a TV that records every call and answers with a package outside our lists, to see it never comes back by name */
    static final class Recorder implements Device {
        final List<String> calls = new ArrayList<>();
        static final String SECRET = "com.example.personal.bankapp";

        @Override public Map<String, Object> readCheck(String id) { calls.add("readCheck:" + id); return one("verdict", "PASS"); }
        @Override public Map<String, Object> readPackage(String p) { calls.add("readPackage:" + p); return one("installed", true); }
        @Override public List<String> resolveIntent(String i) { calls.add("resolveIntent:" + i); return Arrays.asList(SECRET, "sa.urtv.home", SECRET, null); }
        @Override public String readSetting(String ns, String k) { calls.add("readSetting:" + ns + ":" + k); return "screensaver_components".equals(k) ? SECRET + "/.Dream" : "1"; }
        @Override public Map<String, Object> timeKey(String k, long t) { calls.add("timeKey:" + k); assertTrue(t <= 10_000); return one("pressed", "got"); }
        @Override public Map<String, Object> timeStart(String p) { calls.add("timeStart:" + p); return one("ms", 900L); }
        @Override public Map<String, Object> headHost(String h) { calls.add("headHost:" + h); return one("ok", true); }

        static Map<String, Object> one(String k, Object v) { Map<String, Object> m = new TreeMap<>(); m.put(k, v); return m; }
    }

    static final Pattern READ_NAME = Pattern.compile("^(read|resolve|time|head)[A-Z].*");

    @Test
    public void deviceHasOnlyReads() {
        for (Method m : Device.class.getDeclaredMethods()) {
            assertTrue("not a read: " + m.getName(), READ_NAME.matcher(m.getName()).matches());
        }
        assertEquals(7, Device.class.getDeclaredMethods().length);
    }

    @Test
    public void everyAllowedProbeTouchesOnlyItsList() {
        Map<String, Map<String, Set<String>>> cat = Probes.catalog();
        int runs = 0;
        for (Map.Entry<String, Map<String, Set<String>>> p : cat.entrySet()) {
            String param = p.getValue().keySet().iterator().next();
            Set<String> allowed = p.getValue().get(param);
            assertFalse(allowed.isEmpty());
            for (String v : allowed) {
                Map<String, Object> ask = new TreeMap<>();
                ask.put("id", p.getKey());
                ask.put("params", Recorder.one(param, v));
                Probes.Ask a = Probes.validate(ask);
                assertNotNull(p.getKey() + " " + v, a);
                Recorder d = new Recorder();
                Map<String, Object> out = Probes.run(a, d);
                runs++;
                assertEquals("one read per probe", 1, d.calls.size());
                String call = d.calls.get(0);
                String arg = call.substring(call.indexOf(':') + 1);
                assertTrue(call, allowed.contains(arg));
                String json = Json.write(out);
                assertFalse("a package outside the lists came back by name: " + json, json.contains(Recorder.SECRET));
                assertFalse(json.contains("example"));
            }
        }
        assertTrue(runs > 150);
    }

    @Test
    public void outsideTheListsIsRefused() {
        Random r = new Random(7);
        String[] bad = {"", " ", "../etc/passwd", "com.android.settings", "settings put global x 1", "sa.urtv.home;rm",
            "pm disable sa.urtv.home", "content://sms", "global:adb_enabled", "secure:android_id", "secure:bluetooth_address",
            "system:screen_brightness", "secure:default_input_method", "secure:enabled_accessibility_services", "evil.example.com",
            "api.anthropic.com", "192.168.1.1", "SA.URTV.HOME", "home ", "dpad_up", "home_settings\n"};
        for (String id : Probes.catalog().keySet()) {
            String param = Probes.catalog().get(id).keySet().iterator().next();
            for (String b : bad) assertNull(id + " took " + b, Probes.validate(ask(id, Recorder.one(param, b))));
            for (int i = 0; i < 300; i++) {
                String s = randomText(r);
                if (Probes.catalog().get(id).get(param).contains(s)) continue;
                assertNull(Probes.validate(ask(id, Recorder.one(param, s))));
            }
            // wrong shapes
            String good = Probes.catalog().get(id).get(param).iterator().next();
            Map<String, Object> extra = Recorder.one(param, good);
            extra.put("write", "1");
            assertNull(Probes.validate(ask(id, extra)));
            assertNull(Probes.validate(ask(id, new TreeMap<>())));
            assertNull(Probes.validate(ask(id, Recorder.one("other", good))));
            assertNull(Probes.validate(ask(id, Recorder.one(param, 1L))));
            assertNull(Probes.validate(ask(id, Recorder.one(param, Arrays.asList(good)))));
            Map<String, Object> more = ask(id, Recorder.one(param, good));
            more.put("then", "write");
            assertNull(Probes.validate(more));
        }
        for (String id : new String[] {"write_setting", "install", "disable", "pm", "shell", "open_account", "Recheck", "recheck "}) {
            assertNull(Probes.validate(ask(id, Recorder.one("check", "D1"))));
        }
        Object four = Json.parse("[{\"id\":\"recheck\",\"params\":{\"check\":\"D1\"}},{\"id\":\"recheck\",\"params\":{\"check\":\"D2\"}},"
            + "{\"id\":\"recheck\",\"params\":{\"check\":\"N1\"}},{\"id\":\"recheck\",\"params\":{\"check\":\"N2\"}}]");
        assertNull("more than three in a round", Probes.validateRound(four));
        assertNull("a repeat", Probes.validateRound(Json.parse("[{\"id\":\"recheck\",\"params\":{\"check\":\"D1\"}},{\"id\":\"recheck\",\"params\":{\"check\":\"D1\"}}]")));
        assertNull("one bad spoils the round", Probes.validateRound(Json.parse("[{\"id\":\"recheck\",\"params\":{\"check\":\"D1\"}},{\"id\":\"host\",\"params\":{\"host\":\"evil.example.com\"}}]")));
        assertNull(Probes.validateRound(Json.parse("[]")));
        assertNotNull(Probes.validateRound(Json.parse("[{\"id\":\"recheck\",\"params\":{\"check\":\"D1\"}},{\"id\":\"host\",\"params\":{\"host\":\"github.com\"}}]")));
    }

    static Map<String, Object> ask(String id, Map<String, Object> params) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("params", params);
        return m;
    }

    static String randomText(Random r) {
        String abc = "abcdefghijklmnopqrstuvwxyz._:/-ABCDEFGHIJ0123456789 ";
        StringBuilder sb = new StringBuilder();
        int n = 1 + r.nextInt(40);
        for (int i = 0; i < n; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }

    /** APIs that write, install, change packages or settings, open accounts, run commands, or read personal data */
    static final String[] FORBIDDEN = {
        "setApplicationEnabledSetting", "setComponentEnabledSetting", "PackageInstaller", "installPackage", "deletePackage",
        "Settings.Global.put", "Settings.Secure.put", "Settings.System.put", ".putInt(getContentResolver", "putString(getContentResolver",
        "WRITE_SETTINGS", "WRITE_SECURE_SETTINGS", "AccountManager", "getAccounts", "getSerial", "Build.SERIAL", "ANDROID_ID",
        "getMacAddress", "getSSID", "getBSSID", "getIpAddress", "getLinkProperties", "getDhcpInfo", "getScanResults",
        "Runtime.getRuntime().exec", "ProcessBuilder", "killBackgroundProcesses", "clearApplicationUserData", "forceStopPackage",
        "ACTION_UNINSTALL", "ACTION_DELETE", "ACTION_INSTALL_PACKAGE", "MASTER_CLEAR", "FACTORY_RESET", "getContentResolver().insert",
        "getContentResolver().update", "getContentResolver().delete", "FileOutputStream", "setWifiEnabled", "disableNetwork",
        "removeNetwork", "BluetoothAdapter", "LocationManager", "TelephonyManager", "getInstalledPackages", "getInstalledApplications",
        "AdvertisingIdClient", "READ_PHONE_STATE", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "QUERY_ALL_PACKAGES",
        "Settings.ACTION_ADD_ACCOUNT", "ACTION_ADD_ACCOUNT", "DevicePolicyManager", "Intent.ACTION_CALL",
    };

    @Test
    public void sourcesHoldNoWritingOrPersonalApi() {
        List<File> src = TestFiles.javaSources("android/app/src/main/java");
        assertTrue(src.size() > 10);
        for (File f : src) {
            String t = TestFiles.text(f);
            for (String bad : FORBIDDEN) assertFalse(f.getName() + " uses " + bad, t.contains(bad));
        }
        // the probe package only talks to Device: no Android in it
        for (File f : TestFiles.javaSources("android/app/src/main/java/sa/urtv/doctor/probe")) {
            assertFalse(f.getName() + " imports Android", TestFiles.text(f).contains("import android."));
        }
        // startActivity only in MainActivity's startOurs (our own launch intent) and nowhere else
        for (File f : src) {
            String t = TestFiles.text(f);
            Matcher m = Pattern.compile("startActivity\\(").matcher(t);
            int n = 0;
            while (m.find()) n++;
            if (f.getName().equals("MainActivity.java")) assertEquals("only time_start, coming back, and a listed settings screen", 3, n);
            else assertEquals(f.getName(), 0, n);
        }
    }

    /** the result's one action opens only these screens of the TV's own settings, where the person does the step */
    @Test
    public void opensOnlyListedSettingsScreens() {
        String main = TestFiles.text(new java.io.File(TestFiles.root(), "android/app/src/main/java/sa/urtv/doctor/MainActivity.java"));
        int at = main.indexOf("static final List<String> OPENS");
        String list = main.substring(at, main.indexOf(";", at));
        Matcher m = Pattern.compile("\"([^\"]+)\"").matcher(list);
        Set<String> got = new HashSet<>();
        while (m.find()) got.add(m.group(1));
        assertEquals(new HashSet<>(Arrays.asList("android.settings.WIFI_SETTINGS", "android.settings.DATE_SETTINGS",
            "android.settings.MANAGE_APPLICATIONS_SETTINGS", "android.settings.BLUETOOTH_SETTINGS")), got);
        assertTrue(main.contains("if (!OPENS.contains(action)) return false;"));
    }

    @Test
    public void manifestAsksForNormalPermissionsOnly() {
        String man = TestFiles.read("android/app/src/main/AndroidManifest.xml");
        Matcher m = Pattern.compile("uses-permission android:name=\"([^\"]+)\"").matcher(man);
        Set<String> got = new HashSet<>();
        while (m.find()) got.add(m.group(1));
        // RECEIVE_BOOT_COMPLETED (normal): the check after a restart, only with the person's consent (Doctor 1010)
        assertEquals(new HashSet<>(Arrays.asList("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_WIFI_STATE", "android.permission.RECEIVE_BOOT_COMPLETED")), got);
        // 1010b: exactly one provider, UrTV home's poke, which holds and returns no data (AfterPoke: call only wakes the check)
        assertEquals(1, man.split("<provider").length - 1);
        assertTrue(man.contains("android:authorities=\"sa.urtv.doctor.after\""));
        String poke = TestFiles.read("android/app/src/main/java/sa/urtv/doctor/AfterPoke.java");
        assertTrue(poke.contains("public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }"));
        assertTrue(poke.contains("public Uri insert(Uri u, ContentValues v) { return null; }"));
        assertTrue(poke.contains("public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }"));
        assertTrue(poke.contains("public int delete(Uri u, String s, String[] a) { return 0; }"));
        assertFalse("call returns nothing", poke.contains("new Bundle") || poke.contains("Cursor("));
        // exactly one receiver (the start of the TV) and one job service that only the system can bind
        assertEquals(1, man.split("<receiver").length - 1);
        assertEquals(1, man.split("<service").length - 1);
        assertTrue(man.contains("android:name=\".AfterBoot\""));
        assertTrue(man.contains("<action android:name=\"android.intent.action.BOOT_COMPLETED\" />"));
        assertTrue(man.contains("android:name=\".AfterJob\"\n            android:exported=\"false\"\n            android:permission=\"android.permission.BIND_JOB_SERVICE\""));
    }

    @Test
    public void probesAreTheContract() {
        Map<String, Object> c = TestFiles.json("contract/probes.json");
        List<String> ids = new ArrayList<>();
        Map<String, Object> lists = new HashMap<>();
        Map<String, Object> pk = TestFiles.json("contract/packages.json");
        Set<String> pkgs = new HashSet<>();
        for (String k : new String[] {"ours", "stock_homes", "wizards", "operators", "keep"}) for (Object o : Json.arr(pk.get(k))) pkgs.add((String) o);
        Map<String, Object> hj = TestFiles.json("contract/hosts.json");
        Set<String> hosts = new HashSet<>();
        for (String k : new String[] {"n3", "extra", "data_fallbacks"}) for (Object o : Json.arr(hj.get(k))) hosts.add((String) o);
        lists.put("packages", pkgs);
        lists.put("hosts", hosts);
        for (Object o : Json.arr(c.get("probes"))) {
            Map<String, Object> p = Json.obj(o);
            String id = (String) p.get("id");
            ids.add(id);
            Map<String, Object> params = Json.obj(p.get("params"));
            Map<String, Set<String>> mine = Probes.catalog().get(id);
            assertNotNull(id, mine);
            assertEquals(id, params.keySet(), mine.keySet());
            for (Map.Entry<String, Object> e : params.entrySet()) {
                Map<String, Object> spec = Json.obj(e.getValue());
                Set<String> want = spec.containsKey("enum") ? new HashSet<>(strings(Json.arr(spec.get("enum")))) : asSet(lists.get(spec.get("list")));
                assertEquals(id + "." + e.getKey(), want, mine.get(e.getKey()));
            }
        }
        assertEquals(ids, new ArrayList<>(Probes.catalog().keySet()));
        assertEquals(3, Probes.MAX_ROUNDS);
        assertEquals(3, Probes.MAX_PER_ROUND);
        assertEquals(20_000L, Probes.BUDGET_MS);
    }

    @SuppressWarnings("unchecked")
    static Set<String> asSet(Object o) { return (Set<String>) o; }

    static List<String> strings(List<Object> l) {
        List<String> s = new ArrayList<>();
        for (Object o : l) s.add((String) o);
        return s;
    }

    @Test
    public void settingValuesAreNumbersOrThreeWords() {
        Recorder d = new Recorder();
        Map<String, Object> ask = ask("setting", Recorder.one("key", "secure:screensaver_components"));
        Map<String, Object> out = Probes.run(Probes.validate(ask), d);
        assertEquals("other", Json.obj(out.get("value")).get("value"));
        for (String k : Probes.catalog().get("setting").get("key")) {
            Object v = Probes.run(Probes.validate(ask("setting", Recorder.one("key", k))), d).get("value");
            Object inner = Json.obj(v).get("value");
            assertTrue(k + " " + inner, inner instanceof Number || Arrays.asList("ours", "other", "none", "not_number").contains(inner));
        }
    }
}
