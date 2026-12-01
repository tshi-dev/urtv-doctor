package sa.urtv.doctor;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;

import java.io.BufferedReader;
import java.io.FileReader;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.Codes;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Lists;
import sa.urtv.doctor.core.Perf;
import sa.urtv.doctor.core.Rules;
import sa.urtv.doctor.core.Sanitize;

/**
 * The automatic checks' reads (PLAN.md sections 5 and 6). It only reads and measures: no setting is written, no package is
 * turned on or off, nothing is installed, no permission is asked at run time. Packages outside our lists are never named
 * (they come back as "other" or "unlisted"). The verdicts are Rules'. Runs off the main thread, except where noted.
 */
final class Reader {
    private final Context c;
    private final PackageManager pm;

    Reader(Context c) {
        this.c = c.getApplicationContext();
        this.pm = this.c.getPackageManager();
    }

    // ------------------------------------------------------------ helpers

    Context c() { return c; }

    private static List<String> list(String[] a) { return Arrays.asList(a); }

    static boolean listed(String pkg) {
        for (String[] l : new String[][] {Lists.OURS, Lists.STOCK_HOMES, Lists.WIZARDS, Lists.OPERATORS, Lists.KEEP}) {
            for (String s : l) if (s.equals(pkg)) return true;
        }
        return false;
    }

    ApplicationInfo app(String pkg) {
        try {
            return pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    PackageInfo pkgInfo(String pkg, int flags) {
        try {
            return pm.getPackageInfo(pkg, flags);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    boolean installed(String pkg) { return app(pkg) != null; }

    /** SHA-256 of a package's one signing certificate, or null */
    @SuppressWarnings("deprecation")
    String certOf(String pkg) {
        try {
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null || pi.signingInfo.hasMultipleSigners()) return null;
                sigs = pi.signingInfo.getSigningCertificateHistory();
            } else {
                sigs = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
            }
            if (sigs == null || sigs.length == 0) return null;
            return Codes.hex(MessageDigest.getInstance("SHA-256").digest(sigs[sigs.length - 1].toByteArray()));
        } catch (Exception e) {
            return null;
        }
    }

    String ownCert() { return certOf(c.getPackageName()); }

    static long versionCode(PackageInfo pi) {
        if (Build.VERSION.SDK_INT >= 28) return pi.getLongVersionCode();
        return legacyCode(pi);
    }

    @SuppressWarnings("deprecation")
    private static long legacyCode(PackageInfo pi) { return pi.versionCode; }

    Integer globalInt(String key) {
        try { return Settings.Global.getInt(c.getContentResolver(), key); } catch (Exception e) { return null; }
    }

    Float globalFloat(String key) {
        try { return Settings.Global.getFloat(c.getContentResolver(), key); } catch (Exception e) { return null; }
    }

    Integer secureInt(String key) {
        try { return Settings.Secure.getInt(c.getContentResolver(), key); } catch (Exception e) { return null; }
    }

    /** a Settings value as text, or null (hidden keys may throw on Android 12 and later) */
    String settingText(String ns, String key) {
        try {
            ContentResolver r = c.getContentResolver();
            switch (ns) {
                case "global": return Settings.Global.getString(r, key);
                case "secure": return Settings.Secure.getString(r, key);
                case "system": return Settings.System.getString(r, key);
                default: return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> m() { return new TreeMap<>(); }

    // ------------------------------------------------------------ D

    Map<String, Object> tv() {
        Map<String, Object> m = m();
        m.put("maker", Sanitize.tok(Build.MANUFACTURER));
        m.put("model", Sanitize.tok(Build.MODEL));
        m.put("device", Sanitize.tok(Build.DEVICE));
        m.put("android", Sanitize.tok(Build.VERSION.RELEASE));
        m.put("sdk", (long) Build.VERSION.SDK_INT);
        m.put("build_id", Sanitize.tok(Build.ID));
        m.put("patch", Build.VERSION.SDK_INT >= 23 ? Sanitize.tok(Build.VERSION.SECURITY_PATCH) : "");
        m.put("leanback", pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK));
        m.put("google_tv", installed("com.google.android.apps.tv.launcherx"));
        return m;
    }

    Check d1() { return Rules.d1(tv()); }

    Check d2() {
        Map<String, Object> m = m();
        PackageInfo pi = null;
        if (Build.VERSION.SDK_INT >= 26) {
            try { pi = android.webkit.WebView.getCurrentWebViewPackage(); } catch (RuntimeException ignored) { }
        }
        if (pi == null) {
            for (String p : new String[] {"com.google.android.webview", "com.android.webview", "com.tcl.android.webview"}) {
                pi = pkgInfo(p, 0);
                if (pi != null) break;
            }
        }
        m.put("pkg", pi == null ? null : listed(pi.packageName) || pi.packageName.endsWith("webview") ? Sanitize.tok(pi.packageName) : "other");
        m.put("version", pi == null ? null : Sanitize.tok(pi.versionName));
        Long major = null;
        if (pi != null && pi.versionName != null) {
            String v = pi.versionName.trim();
            int i = 0;
            while (i < v.length() && Character.isDigit(v.charAt(i))) i++;
            if (i > 0) try { major = Long.parseLong(v.substring(0, i)); } catch (NumberFormatException ignored) { }
        }
        m.put("major", major);
        return Rules.d2(m);
    }

    // ------------------------------------------------------------ H

    @SuppressWarnings("deprecation")
    private int disabledFlag() { return Build.VERSION.SDK_INT >= 24 ? PackageManager.MATCH_DISABLED_COMPONENTS : PackageManager.GET_DISABLED_COMPONENTS; }

    static Intent homeIntent() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME); }

    static String kindOf(String pkg, boolean system) {
        if (pkg.startsWith("sa.urtv.")) return "ours";
        for (String s : Lists.WIZARDS) if (s.equals(pkg)) return "wizard";
        for (String s : Lists.OPERATORS) if (s.equals(pkg)) return "operator";
        for (String s : Lists.STOCK_HOMES) if (s.equals(pkg)) return "stock";
        return system ? "stock" : "other";
    }

    /** a HOME package as the report may name it: listed packages by name, the rest only as unlisted (system) or other */
    static String nameOf(String pkg, boolean system) {
        if (listed(pkg)) return pkg;
        return system ? "unlisted" : "other";
    }

    Map<String, Object> h1Raw() {
        Map<String, Object> m = m();
        String def = null;
        try {
            ResolveInfo ri = pm.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
                boolean sys = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                def = nameOf(ri.activityInfo.packageName, sys);
            }
        } catch (RuntimeException ignored) { }
        m.put("default", def);
        List<Object> cands = new ArrayList<>();
        try {
            for (ResolveInfo ri : pm.queryIntentActivities(homeIntent(), disabledFlag())) {
                if (cands.size() >= 12) break;
                if (ri.activityInfo == null || ri.priority <= -1000) continue;   // Android's FallbackHome
                String p = ri.activityInfo.packageName;
                boolean sys = (ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                Map<String, Object> x = m();
                x.put("pkg", nameOf(p, sys));
                x.put("system", sys);
                x.put("enabled", ri.activityInfo.enabled && ri.activityInfo.applicationInfo.enabled);
                x.put("priority", (long) ri.priority);
                x.put("kind", kindOf(p, sys));
                cands.add(x);
            }
        } catch (RuntimeException ignored) { }
        m.put("candidates", cands);
        // the default named "unlisted"/"other" still needs its kind: take it from the resolved activity
        return m;
    }

    Map<String, Object> h2Raw() {
        Map<String, Object> m = m();
        m.put("role_available", null);
        m.put("request_screen", null);
        m.put("role_ours", null);
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.app.role.RoleManager rm = c.getSystemService(android.app.role.RoleManager.class);
                m.put("role_available", rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME));
                Intent i = rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME);
                m.put("request_screen", pm.resolveActivity(i, 0) != null);
            } catch (RuntimeException ignored) { }
        }
        return m;
    }

    Map<String, Object> h3Raw(Map<String, Object> h1) {
        Map<String, Object> m = m();
        String wizard = null;
        Boolean enabled = null;
        for (String w : Lists.WIZARDS) {
            ApplicationInfo ai = app(w);
            if (ai != null) {
                wizard = w;
                enabled = ai.enabled;
                break;
            }
        }
        boolean wizHome = false;
        if (wizard != null) {
            for (Object o : Json.arr(h1.get("candidates"))) {
                Map<String, Object> x = Json.obj(o);
                if (wizard.equals(x.get("pkg")) && Boolean.TRUE.equals(x.get("enabled"))) wizHome = true;
            }
        }
        m.put("wizard", wizard);
        m.put("wizard_enabled", enabled);
        m.put("wizard_home", wizard == null ? null : wizHome);
        Integer prov = globalInt(Settings.Global.DEVICE_PROVISIONED);
        m.put("provisioned", prov == null ? null : (long) prov);
        Integer setup = secureInt("user_setup_complete");
        m.put("setup_complete", setup == null ? null : (long) setup);
        String dev = Build.DEVICE == null ? "" : Build.DEVICE.toLowerCase(Locale.ROOT);
        boolean google = "google".equalsIgnoreCase(Build.MANUFACTURER) || dev.equals("sabrina") || dev.equals("boreal") || dev.equals("kirkwood");
        m.put("cast_device", "com.google.android.tungsten.setupwraith".equals(wizard) && google);
        return m;
    }

    Map<String, Object> h4Raw() {
        Map<String, Object> m = m();
        List<Object> st = new ArrayList<>();
        for (String p : Lists.STOCK_HOMES) {
            if (st.size() >= 6) break;
            ApplicationInfo ai = app(p);
            if (ai == null) continue;
            Map<String, Object> x = m();
            x.put("pkg", p);
            x.put("enabled", ai.enabled);
            x.put("ours_off", null);     // needs UrTV's ledger (the home's provider, phase 2)
            x.put("on_at_boot", null);   // needs the home's boot-home.txt (phase 2)
            st.add(x);
        }
        m.put("stock", st);
        return m;
    }

    Map<String, Object> h5Raw(Map<String, Object> h1) {
        Map<String, Object> m = m();
        List<Object> op = new ArrayList<>();
        long other = 0;
        for (Object o : Json.arr(h1.get("candidates"))) {
            Map<String, Object> x = Json.obj(o);
            if ("operator".equals(x.get("kind")) && op.size() < 4) op.add(x.get("pkg"));
            if ("other".equals(x.get("kind"))) other++;
        }
        m.put("operator", op);
        m.put("other", other);
        return m;
    }

    Map<String, Object> h6Raw() {
        Map<String, Object> m = m();
        m.put("home_settings", resolves(new Intent("android.settings.HOME_SETTINGS")));
        m.put("default_apps", resolves(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS")));
        return m;
    }

    boolean resolves(Intent i) {
        try { return pm.resolveActivity(i, 0) != null; } catch (RuntimeException e) { return false; }
    }

    // ------------------------------------------------------------ S

    Map<String, Object> s1Raw() {
        Map<String, Object> m = m();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long total = mi.totalMem / (1024 * 1024);
        boolean lowRam = am.isLowRamDevice();
        m.put("total_mb", total);
        m.put("avail_mb", mi.availMem / (1024 * 1024));
        m.put("threshold_mb", mi.threshold / (1024 * 1024));
        m.put("low_ram", lowRam);
        m.put("low_now", mi.lowMemory);
        m.put("mem_class", (long) am.getMemoryClass());
        m.put("tier", Rules.tier(lowRam, total, Runtime.getRuntime().availableProcessors()));
        m.put("lite", null);        // UrTV's «الوضع الخفيف», through the home's provider (phase 2)
        m.put("lite_auto", null);
        return m;
    }

    Map<String, Object> s2Raw() {
        Map<String, Object> m = m();
        m.put("cores", (long) Runtime.getRuntime().availableProcessors());
        m.put("abi64", Build.SUPPORTED_64_BIT_ABIS != null && Build.SUPPORTED_64_BIT_ABIS.length > 0);
        Long mhz = null;
        try (BufferedReader r = new BufferedReader(new FileReader("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq"))) {
            String l = r.readLine();
            if (l != null) mhz = Long.parseLong(l.trim()) / 1000;
        } catch (Exception ignored) { }
        m.put("max_mhz", mhz);
        return m;
    }

    Map<String, Object> s3Raw() {
        Map<String, Object> m = m();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> l = am.getRunningAppProcesses();
        m.put("doctor_procs", (long) (l == null ? 0 : l.size()));
        m.put("home_alive", null);
        m.put("saver_alive", null);
        m.put("extras_alive", null);
        return m;
    }

    Map<String, Object> s4Raw() {
        Map<String, Object> m = m();
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        m.put("free_mb", fs.getAvailableBytes() / (1024 * 1024));
        m.put("total_mb", fs.getTotalBytes() / (1024 * 1024));
        return m;
    }

    Map<String, Object> s5Raw() {
        Map<String, Object> m = m();
        Long th = null;
        if (Build.VERSION.SDK_INT >= 29) {
            try { th = (long) ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus(); } catch (RuntimeException ignored) { }
        }
        m.put("thermal", th);
        return m;
    }

    Map<String, Object> s8Raw() {
        Map<String, Object> m = m();
        m.put("animator", num(globalFloat(Settings.Global.ANIMATOR_DURATION_SCALE)));
        m.put("transition", num(globalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE)));
        m.put("window", num(globalFloat(Settings.Global.WINDOW_ANIMATION_SCALE)));
        return m;
    }

    private static Double num(Float f) { return f == null ? null : (double) f; }

    // ------------------------------------------------------------ K (the automatic ones)

    Map<String, Object> k4Raw() {
        Map<String, Object> m = m();
        List<Object> ours = new ArrayList<>();
        long others = 0, filter = 0;
        try {
            AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
            for (AccessibilityServiceInfo si : am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                String p = si.getResolveInfo() == null || si.getResolveInfo().serviceInfo == null ? "" : si.getResolveInfo().serviceInfo.packageName;
                if (p.startsWith("sa.urtv.")) {
                    if (ours.size() < 4) ours.add(Sanitize.tok(p));
                } else {
                    others++;
                    if ((si.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_FILTER_KEY_EVENTS) != 0) filter++;
                }
            }
        } catch (RuntimeException ignored) { }
        m.put("ours", ours);
        m.put("others", others);
        m.put("others_filter_keys", filter);
        m.put("ours_lost", null);
        return m;
    }

    Map<String, Object> k5Raw() {
        Map<String, Object> m = m();
        Integer v = globalInt("hdmi_control_enabled");
        m.put("cec", v == null ? null : (long) v);
        return m;
    }

    // ------------------------------------------------------------ N

    @SuppressWarnings("deprecation")
    /** waits until the active network is up (validated from API 23); returns the ms waited, capped at max */
    long settleNetwork(long max) {
        long start = SystemClock.uptimeMillis();
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        while (SystemClock.uptimeMillis() - start < max) {
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    Network n = cm.getActiveNetwork();
                    NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                    if (nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) break;
                } else {
                    NetworkInfo ni = cm.getActiveNetworkInfo();
                    if (ni != null && ni.isConnected()) break;
                }
            } catch (RuntimeException ignored) { }
            SystemClock.sleep(500);
        }
        return SystemClock.uptimeMillis() - start;
    }

    Map<String, Object> n1Raw() {
        Map<String, Object> m = m();
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        String transport = "none";
        boolean validated = false;
        Long rssi = null;
        if (Build.VERSION.SDK_INT >= 23) {
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            if (nc != null) {
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transport = "wifi";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transport = "ethernet";
                else transport = "other";
                validated = nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                if (Build.VERSION.SDK_INT >= 29 && "wifi".equals(transport)) {
                    int s = nc.getSignalStrength();
                    if (s != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) rssi = (long) s;
                }
            }
        } else {
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni != null && ni.isConnected()) {
                transport = ni.getType() == ConnectivityManager.TYPE_WIFI ? "wifi" : ni.getType() == ConnectivityManager.TYPE_ETHERNET ? "ethernet" : "other";
                validated = true;
            }
        }
        if (rssi == null && "wifi".equals(transport)) {
            try {
                WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
                int r = wm.getConnectionInfo().getRssi();   // only the signal level is kept, never the network's name or address
                if (r > -127 && r < 0) rssi = (long) r;
            } catch (RuntimeException ignored) { }
        }
        m.put("transport", transport);
        m.put("validated", validated);
        m.put("rssi", rssi);
        return m;
    }

    Map<String, Object> n2Raw() {
        Map<String, Object> m = m();
        boolean captive = false;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                Network n = cm.getActiveNetwork();
                NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                captive = nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL);
            } catch (RuntimeException ignored) { }
        }
        Net.Reply r = Net.get("http://connectivitycheck.gstatic.com/generate_204", 6000, 0);
        String probe = r.status == 204 ? "204" : r.status == 200 ? "200" : r.status >= 300 && r.status < 400 ? "30x" : "fail";
        m.put("captive", captive);
        m.put("probe", probe);
        return m;
    }

    // ------------------------------------------------------------ the performance snapshot (Doctor 1010)

    static String firstLine(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            return r.readLine();
        } catch (Exception e) {
            return null;   // Android 8 and newer usually hide /proc/stat from apps
        }
    }

    /** the start of the 10-second window: {at, /proc/stat, /proc/loadavg, /proc/self/stat} */
    Object[] perfStart() {
        return new Object[] {SystemClock.elapsedRealtime(), Perf.cpuTimes(firstLine("/proc/stat")), Perf.loadX100(firstLine("/proc/loadavg")),
            Perf.selfTicks(firstLine("/proc/self/stat"))};
    }

    @SuppressWarnings("deprecation")
    Map<String, Object> perfEnd(Object[] s) {
        long window = SystemClock.elapsedRealtime() - (Long) s[0];
        long[] cpu1 = Perf.cpuTimes(firstLine("/proc/stat"));
        Long load1 = Perf.loadX100(firstLine("/proc/loadavg"));
        Long self1 = Perf.selfTicks(firstLine("/proc/self/stat"));
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        Long procs = null;
        String source = "none";
        List<Object> top = null;
        Boolean home = null, saver = null, extras = null;
        // other apps' processes are visible only on old Android: all of them on 5.0, their services up to 7.1; newer: nothing
        Map<Integer, String> pids = new TreeMap<>();
        try {
            if (Build.VERSION.SDK_INT < 22) {
                List<ActivityManager.RunningAppProcessInfo> l = am.getRunningAppProcesses();
                if (l != null) {
                    for (ActivityManager.RunningAppProcessInfo p : l) pids.put(p.pid, p.pkgList != null && p.pkgList.length > 0 ? p.pkgList[0] : p.processName);
                    procs = (long) l.size();
                    source = "processes";
                    home = saver = extras = Boolean.FALSE;
                }
            } else if (Build.VERSION.SDK_INT < 26) {
                List<ActivityManager.RunningServiceInfo> l = am.getRunningServices(200);
                if (l != null) {
                    for (ActivityManager.RunningServiceInfo si : l) if (si.pid > 0 && si.service != null) pids.put(si.pid, si.service.getPackageName());
                    procs = (long) pids.size();
                    source = "services";
                }
            }
        } catch (RuntimeException ignored) { }
        for (String p : pids.values()) {
            if (p == null) continue;
            if (p.startsWith("sa.urtv.home")) home = Boolean.TRUE;
            if (p.startsWith("sa.urtv.screensaver")) saver = Boolean.TRUE;
            if (p.startsWith("sa.urtv.extras")) extras = Boolean.TRUE;
        }
        if (!pids.isEmpty()) {
            try {
                int[] ids = new int[pids.size()];
                int i = 0;
                for (Integer id : pids.keySet()) ids[i++] = id;
                android.os.Debug.MemoryInfo[] mem = am.getProcessMemoryInfo(ids);
                List<long[]> rows = new ArrayList<>();
                for (int j = 0; j < ids.length && mem != null && j < mem.length; j++) rows.add(new long[] {mem[j].getTotalPss() / 1024L, ids[j]});
                java.util.Collections.sort(rows, (a, b) -> Long.compare(b[0], a[0]));
                top = new ArrayList<>();
                for (long[] row : rows) {
                    if (top.size() >= 5) break;
                    String p = pids.get((int) row[1]);
                    top.add(Perf.memEntry(p == null ? "other" : p, p != null && (listed(p) || p.startsWith("sa.urtv.")), row[0]));
                }
            } catch (RuntimeException ignored) { top = null; }
        }
        return Perf.snapshot(window, (Long) s[2], load1, Perf.busyPct((long[]) s[1], cpu1),
            Perf.selfPct((Long) s[3], self1, window, Runtime.getRuntime().availableProcessors()), mi.totalMem / (1024 * 1024),
            mi.availMem / (1024 * 1024), procs, source, top, SystemClock.elapsedRealtime() / 1000, home, saver, extras);
    }

    static final String SPEED_URL = "https://raw.githubusercontent.com/tshi-dev/urtv-data/data/speed-512k.bin";

    Map<String, Object> n3Raw(boolean quick) {
        Map<String, Object> m = m();
        List<String> hosts = new ArrayList<>(list(Lists.HOSTS_N3));
        if (quick) hosts = hosts.subList(0, 5);
        List<Object> out = new ArrayList<>();
        ExecutorService ex = Executors.newFixedThreadPool(4);
        try {
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (String h : hosts) fs.add(ex.submit(() -> Net.head(h, 6000)));
            for (Future<Map<String, Object>> f : fs) {
                try { out.add(f.get(15, TimeUnit.SECONDS)); } catch (Exception e) { /* counted as missing */ }
            }
        } finally {
            ex.shutdownNow();
        }
        m.put("hosts", out);
        // Doctor 1010: UrTV's other data hosts, apart from the list above, so we learn whether a fallback would save a TV that
        // cannot reach raw.githubusercontent.com (a Sony BRAVIA could not)
        List<Object> fb = new ArrayList<>();
        ExecutorService fx = Executors.newFixedThreadPool(4);
        try {
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (String h : Lists.HOSTS_FALLBACK) fs.add(fx.submit(() -> Net.head(h, 6000)));
            for (Future<Map<String, Object>> f : fs) {
                try { fb.add(f.get(15, TimeUnit.SECONDS)); } catch (Exception e) { /* counted as missing */ }
            }
        } finally {
            fx.shutdownNow();
        }
        m.put("fallbacks", fb);
        m.put("data", dataPath(out, fb));
        Long speed = null;
        if (!quick) {
            Net.Reply r = Net.get(SPEED_URL, 15000, 512 * 1024);
            if (r.status == 200 && r.body.length >= 64 * 1024 && r.totalMs > 0) speed = r.body.length * 1000L / 1024L / r.totalMs;
        }
        m.put("speed_kbs", speed);
        return m;
    }

    /** primary: UrTV's main data host answers; fallback: only jsDelivr or GitHub Pages does; none: neither; null: not probed */
    static String dataPath(List<Object> hosts, List<Object> fallbacks) {
        Boolean main = null;
        for (Object o : hosts) {
            Map<String, Object> x = Json.obj(o);
            if ("raw.githubusercontent.com".equals(x.get("h"))) main = Boolean.TRUE.equals(x.get("ok"));
        }
        if (main == null) return null;
        if (main) return "primary";
        for (Object o : fallbacks) {
            Map<String, Object> x = Json.obj(o);
            if (("cdn.jsdelivr.net".equals(x.get("h")) || "tshi-dev.github.io".equals(x.get("h"))) && Boolean.TRUE.equals(x.get("ok"))) return "fallback";
        }
        return "none";
    }

    Map<String, Object> t1Raw() {
        Map<String, Object> m = m();
        Long off = null;
        if (Net.lastDate > 0) off = Math.round((Net.lastDateLocal - Net.lastDate) / 1000.0);
        m.put("offset_s", off);
        Integer at = globalInt(Settings.Global.AUTO_TIME), az = globalInt(Settings.Global.AUTO_TIME_ZONE);
        m.put("auto_time", at == null ? null : (long) at);
        m.put("auto_zone", az == null ? null : (long) az);
        m.put("zone_same", null);   // needs UrTV's city
        return m;
    }

    // ------------------------------------------------------------ Q

    Map<String, Object> q1Raw() {
        Map<String, Object> m = m();
        List<Object> out = new ArrayList<>();
        try {
            java.io.InputStream in = c.getAssets().open("stations.json");
            byte[] b = new byte[in.available() + 1024];
            int n = 0, k;
            while ((k = in.read(b, n, b.length - n)) > 0) n += k;
            in.close();
            List<Object> st = Json.arr(Json.obj(Json.parse(new String(b, 0, n, "UTF-8"))).get("stations"));
            ExecutorService ex = Executors.newFixedThreadPool(3);
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (Object o : st) {
                Map<String, Object> s = Json.obj(o);
                fs.add(ex.submit(() -> station(s)));
                if (fs.size() >= 24) break;
            }
            for (Future<Map<String, Object>> f : fs) {
                try { out.add(f.get(25, TimeUnit.SECONDS)); } catch (Exception ignored) { }
            }
            ex.shutdownNow();
        } catch (Exception ignored) { }
        m.put("stations", out);
        m.put("week", null);
        return m;
    }

    private Map<String, Object> station(Map<String, Object> s) {
        Map<String, Object> x = m();
        String en = Json.s(s, "en");
        x.put("n", Sanitize.tok(en == null ? "station" : en.replace(' ', '-')));
        Net.Reply r = Net.request("GET", Json.s(s, "url"), null, 8000, 16 * 1024, true);
        boolean alt = false;
        if (r.status != 200 && Json.s(s, "alt") != null) {
            r = Net.request("GET", Json.s(s, "alt"), null, 8000, 16 * 1024, true);
            alt = true;
        }
        boolean ok = r.status == 200 && r.body.length > 0;
        String t = r.type == null ? "" : r.type.toLowerCase(Locale.ROOT);
        x.put("ok", ok);
        x.put("first_ms", r.firstMs < 0 ? null : r.firstMs);
        x.put("kb16_ms", ok && r.body.length >= 16 * 1024 ? r.totalMs : ok ? r.totalMs : null);
        x.put("alt", alt);
        x.put("http", r.status < 0 ? null : (long) r.status);
        x.put("audio", r.type == null ? null : t.startsWith("audio/") || t.contains("mpegurl") || t.contains("octet-stream"));
        return x;
    }

    // ------------------------------------------------------------ A, P, V, U

    /** our apps: version, build, enabled, signed by our key (the doctor's own signer, or a pinned one) */
    List<Object> ourApps() {
        List<Object> apps = new ArrayList<>();
        String own = ownCert();
        for (String p : Lists.OURS) {
            PackageInfo pi = pkgInfo(p, 0);
            if (pi == null) continue;
            Map<String, Object> x = m();
            x.put("pkg", p);
            x.put("version", Sanitize.tok(pi.versionName == null ? "" : pi.versionName));
            x.put("build", versionCode(pi));
            x.put("enabled", pi.applicationInfo != null && pi.applicationInfo.enabled);
            String cert = certOf(p);
            x.put("ours", cert != null && (cert.equals(own) || Config.pinned(cert)));
            apps.add(x);
        }
        return apps;
    }

    Map<String, Object> a1Raw() {
        Map<String, Object> m = m();
        List<Object> apps = ourApps();
        m.put("apps", apps);
        long home = -1, saver = -1;
        for (Object o : apps) {
            Map<String, Object> x = Json.obj(o);
            if ("sa.urtv.home".equals(x.get("pkg"))) home = (Long) x.get("build");
            if ("sa.urtv.screensaver".equals(x.get("pkg"))) saver = (Long) x.get("build");
        }
        Long newest = null;
        if (home >= 0) {
            Net.Reply r = Net.request("GET", "https://github.com/tshi-dev/UrTV/releases/download/apk-latest/version.txt", null, 8000, 64, true);
            if (r.status == 200) newest = buildOf(r.text());
        }
        m.put("newest", newest);
        m.put("mismatch", Rules.mismatch(home, saver));
        return m;
    }

    /** UrTV's version.txt «3.517»: the build after the dot */
    static Long buildOf(String t) {
        if (t == null) return null;
        t = t.trim();
        int dot = t.indexOf('.');
        try { return dot < 0 ? null : Long.parseLong(t.substring(dot + 1).trim()); } catch (NumberFormatException e) { return null; }
    }

    Map<String, Object> p1Raw() {
        Map<String, Object> m = m();
        long visible = 0, offTv = 0;
        List<Object> offUnknown = new ArrayList<>(), offKeep = new ArrayList<>(), offButton = new ArrayList<>();
        List<String> urtvKeep = list(Lists.URTV_KEEP), buttons = list(Lists.REMOTE_BUTTONS);
        for (String p : Lists.KEEP) {
            ApplicationInfo ai = app(p);
            if (ai == null) continue;
            visible++;
            if (!ai.enabled) {
                offTv++;
                if (offUnknown.size() < 10) offUnknown.add(p);
                // Doctor 1010: UrTV's tools never turn off what is on its keep list, so one of these off was turned off by
                // something else (a community list, another tool, the person); a remote button's app off: that button does nothing
                if (urtvKeep.contains(p) && offKeep.size() < 10) offKeep.add(p);
                if (buttons.contains(p) && offButton.size() < 10) offButton.add(p);
            }
        }
        m.put("off_urtv_keep", offKeep);
        m.put("off_remote_button", offButton);
        m.put("checked", (long) Lists.KEEP.length);
        m.put("visible", visible);
        m.put("off_ours", new ArrayList<>());   // needs UrTV's ledger (phase 2)
        m.put("off_tv", offTv);
        m.put("off_unknown", offUnknown);
        boolean rec = false;
        try { rec = !pm.queryIntentServices(new Intent("android.speech.RecognitionService"), 0).isEmpty(); } catch (RuntimeException ignored) { }
        m.put("recognizer", rec);
        m.put("speech_activity", resolves(new Intent("android.speech.action.RECOGNIZE_SPEECH")));
        ApplicationInfo gms = app("com.google.android.gms"), gsf = app("com.google.android.gsf");
        m.put("accounts_pkgs_on", gms == null && gsf == null ? null : (gms == null || gms.enabled) && (gsf == null || gsf.enabled));
        return m;
    }

    Map<String, Object> v1Raw() {
        Map<String, Object> m = m();
        Long to = null;
        try { to = (long) Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT); } catch (Exception ignored) { }
        if (to != null) to = Math.max(-1L, Math.min(to, 1_000_000_000L));   // «never» is often Integer.MAX_VALUE: the schema's ceiling stands for it
        m.put("timeout_ms", to);
        Integer en = secureInt("screensaver_enabled");
        m.put("enabled", en == null ? null : (long) en);
        String comp = settingText("secure", "screensaver_components");
        m.put("ours_chosen", comp == null ? null : comp.contains("sa.urtv.screensaver"));
        m.put("readable", comp != null);
        m.put("idle_set_ms", null);
        boolean dream = false;
        try {
            for (ResolveInfo ri : pm.queryIntentServices(new Intent("android.service.dreams.DreamService"), 0)) {
                if (ri.serviceInfo != null && "sa.urtv.screensaver".equals(ri.serviceInfo.packageName)) dream = true;
            }
        } catch (RuntimeException ignored) { }
        m.put("dream_installed", dream);
        return m;
    }

    /** U1, after the person said whether a USB drive is plugged in; null below Android 7 (no volume list there) */
    Map<String, Object> u1Raw(boolean asked) {
        Map<String, Object> m = m();
        m.put("asked", asked ? "yes" : "no");
        long rem = 0, mounted = 0, bad = 0;
        Boolean readable = null;
        if (Build.VERSION.SDK_INT < 24) return null;
        try {
            StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (!v.isRemovable()) continue;
                rem++;
                String st = v.getState();
                if (Environment.MEDIA_MOUNTED.equals(st) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(st)) {
                    mounted++;
                    if (Build.VERSION.SDK_INT >= 30) {
                        java.io.File d = v.getDirectory();
                        readable = d != null && d.canRead();
                    }
                } else if (Environment.MEDIA_UNMOUNTABLE.equals(st) || Environment.MEDIA_NOFS.equals(st) || Environment.MEDIA_BAD_REMOVAL.equals(st)) {
                    bad++;
                }
            }
        } catch (RuntimeException e) {
            return null;
        }
        m.put("removable", rem);
        m.put("mounted", mounted);
        m.put("unmountable", bad);
        m.put("readable", readable);
        return m;
    }
}
