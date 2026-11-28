package sa.urtv.doctor;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Sanitize;
import sa.urtv.doctor.probe.Device;
import sa.urtv.doctor.probe.Probes;

/**
 * The probes' reads on a real TV. Each method checks its argument against the allow-list again (the first check is Probes'),
 * and only reads: ProbeSafetyTest scans this file for any writing or personal-data API.
 */
final class AndroidDevice implements Device {
    interface Interact {
        Map<String, Object> askKey(String key, long timeoutMs);

        Map<String, Object> startOurs(String pkg);
    }

    private final Runner runner;
    private final Reader r;
    private final Interact ui;

    AndroidDevice(Runner runner, Interact ui) {
        this.runner = runner;
        this.r = runner.r;
        this.ui = ui;
    }

    private static void must(boolean ok) {
        if (!ok) throw new IllegalArgumentException("outside the allow-list");
    }

    @Override
    public Map<String, Object> readCheck(String checkId) {
        must(Probes.catalog().get("recheck").get("check").contains(checkId));
        return runner.safe(checkId).toJson();
    }

    @Override
    public Map<String, Object> readPackage(String pkg) {
        must(Probes.PACKAGES.contains(pkg));
        Map<String, Object> m = new TreeMap<>();
        PackageInfo pi = r.pkgInfo(pkg, 0);
        m.put("installed", pi != null);
        if (pi == null) return m;
        ApplicationInfo ai = pi.applicationInfo;
        int setting;
        try { setting = r.c().getPackageManager().getApplicationEnabledSetting(pkg); } catch (RuntimeException e) { setting = -1; }
        m.put("enabled_setting", (long) setting);
        m.put("app_enabled", ai != null && ai.enabled);
        m.put("version", Sanitize.tok(pi.versionName == null ? "" : pi.versionName));
        m.put("build", Reader.versionCode(pi));
        m.put("system", ai != null && (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0);
        m.put("updated_system", ai != null && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0);
        return m;
    }

    static Intent intentOf(String name) {
        switch (name) {
            case "home": return Reader.homeIntent();
            case "launcher": return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            case "leanback_launcher": return new Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_LAUNCHER");
            case "recognize_speech": return new Intent("android.speech.action.RECOGNIZE_SPEECH");
            case "recognition_service": return new Intent("android.speech.RecognitionService");
            case "dream_service": return new Intent("android.service.dreams.DreamService");
            case "home_settings": return new Intent("android.settings.HOME_SETTINGS");
            case "default_apps_settings": return new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS");
            case "assist": return new Intent(Intent.ACTION_ASSIST);
            case "web_search": return new Intent(Intent.ACTION_WEB_SEARCH);
            default: return null;
        }
    }

    static final List<String> SERVICES = Arrays.asList("recognition_service", "dream_service");

    @Override
    public List<String> resolveIntent(String intentName) {
        must(Probes.catalog().get("resolve_intent").get("intent").contains(intentName));
        Intent i = intentOf(intentName);
        PackageManager pm = r.c().getPackageManager();
        List<String> out = new ArrayList<>();
        if (SERVICES.contains(intentName)) {
            out.add(null);
            for (ResolveInfo ri : pm.queryIntentServices(i, 0)) if (ri.serviceInfo != null) out.add(ri.serviceInfo.packageName);
            return out;
        }
        ResolveInfo def = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        out.add(def == null || def.activityInfo == null || "android".equals(def.activityInfo.packageName) ? null : def.activityInfo.packageName);
        for (ResolveInfo ri : pm.queryIntentActivities(i, 0)) if (ri.activityInfo != null) out.add(ri.activityInfo.packageName);
        return out;
    }

    @Override
    public String readSetting(String namespace, String key) {
        must(Probes.catalog().get("setting").get("key").contains(namespace + ":" + key));
        return r.settingText(namespace, key);
    }

    @Override
    public Map<String, Object> timeKey(String key, long timeoutMs) {
        must(Probes.catalog().get("time_key").get("key").contains(key));
        return ui.askKey(key, Math.min(timeoutMs, 10_000L));
    }

    @Override
    public Map<String, Object> timeStart(String pkg) {
        must(Probes.catalog().get("time_start").get("pkg").contains(pkg));
        return ui.startOurs(pkg);
    }

    @Override
    public Map<String, Object> headHost(String host) {
        must(Probes.HOSTS.contains(host));
        return Net.head(host, 6000);
    }

    /** our app's own launch intent (TV first), for time_start: nothing but its main screen */
    static Intent launchOf(PackageManager pm, String pkg) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }
}
