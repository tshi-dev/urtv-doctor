package sa.urtv.doctor;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.security.SecureRandom;

import sa.urtv.doctor.core.Codes;

/** Build settings, the doctor's own small storage, and its log (logcat tag UrTVDoctor, read by optimize/dock.sh and the CI). */
final class Config {
    private Config() { }

    static final String TAG = "UrTVDoctor";

    /** the owner's decision 7: the tip wifi_rejoin may be shown for wizard_owns_home, with its guard in the words */
    static final boolean WIFI_REJOIN_APPROVED = true;

    /**
     * the report endpoint (the Apps Script web app): set at build time (DOCTOR_ENDPOINT), else the optional "endpoint" field of
     * urtv-data's release/doctor.json (the same flag file UrTV's offer reads; written by its tools/publish.py); missing: no sending
     */
    static final String ENDPOINT_FILE = "https://raw.githubusercontent.com/tshi-dev/urtv-data/data/release/doctor.json";
    static final String KNOWN_FIXES_URL = "https://raw.githubusercontent.com/tshi-dev/urtv-data/data/doctor/known-fixes.json";
    static final String PRIVACY_URL = "https://github.com/tshi-dev/urtv-doctor/blob/main/docs/PRIVACY.md";

    /** UrTV's own signing certificate (SHA-256): the same on every UrTV build (read from a TV and from the 4.3.6 and 4.3.7 APKs) */
    static final String URTV_CERT = "bc71eeacc4614d3c165129898b8fea979c75f8918c355070e84436e3183dab2b";

    /** certificates counted as ours besides the doctor's own: UrTV's, and any the build adds (DOCTOR_PINNED_CERTS) */
    static final String[] PINNED = (URTV_CERT + (BuildConfig.PINNED_CERTS.isEmpty() ? "" : "," + BuildConfig.PINNED_CERTS)).split(",");

    static boolean pinned(String cert) {
        for (String p : PINNED) if (p.trim().equalsIgnoreCase(cert)) return true;
        return false;
    }

    static void log(String msg) { Log.i(TAG, msg); }

    // ------------------------------------------------------------ storage (the doctor's own, nothing else)

    static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("doctor", Context.MODE_PRIVATE); }

    static String installId(Context c) {
        SharedPreferences sp = sp(c);
        String id = sp.getString("install", null);
        if (!Codes.validInstallId(id)) {
            id = Codes.newInstallId(new SecureRandom());
            sp.edit().putString("install", id).apply();
        }
        return id;
    }

    /** null: not asked yet */
    static Boolean sendConsent(Context c) {
        SharedPreferences sp = sp(c);
        return sp.contains("send") ? sp.getBoolean("send", false) : null;
    }

    static void sendConsent(Context c, boolean on) { sp(c).edit().putBoolean("send", on).apply(); }

    static boolean cityConsent(Context c) { return sp(c).getBoolean("city", false); }

    static void cityConsent(Context c, boolean on) { sp(c).edit().putBoolean("city", on).apply(); }

    /** «نشيك بعد إعادة التشغيل» (Doctor 1010); null: not asked (a person who agreed before 1010 never saw it: off) */
    static Boolean afterConsent(Context c) {
        SharedPreferences sp = sp(c);
        return sp.contains("after") ? sp.getBoolean("after", false) : null;
    }

    static void afterConsent(Context c, boolean on) {
        sp(c).edit().putBoolean("after", on).apply();
        if (!on) afterDisarm(c);
    }

    /** the person turned it off: nothing more runs, and nothing is marked used (turned on again, the next report arms it) */
    static void afterDisarm(Context c) {
        sp(c).edit().putBoolean("fu_armed", false).remove("fu_look1").remove("fu_look2").commit();
        AfterJob.cancel(c);
        log("after disarmed (turned off)");
    }

    // ------------------------------------------------------------ before and after UrTV (Doctor 1010)

    /** this TV's report from before UrTV was installed, until a report with UrTV has carried it once */
    static String baseCode(Context c) { return sp(c).getString("base_code", null); }

    static void baseCode(Context c, String code) {
        if (code == null) sp(c).edit().remove("base_code").apply();
        else sp(c).edit().putString("base_code", code).apply();
    }

    // ------------------------------------------------------------ the check after a restart: its state (core/After)

    static sa.urtv.doctor.core.After.State afterState(Context c) {
        SharedPreferences sp = sp(c);
        sa.urtv.doctor.core.After.State s = new sa.urtv.doctor.core.After.State();
        s.armed = sp.getBoolean("fu_armed", false);
        s.used = sp.getBoolean("fu_used", false);
        s.until = sp.getLong("fu_until", 0);
        s.taken = sp.getInt("fu_taken", 0);
        s.sent = sp.getInt("fu_sent", 0);
        s.armCount = sp.contains("fu_arm_count") ? sp.getLong("fu_arm_count", 0) : null;
        s.armElapsed = sp.getLong("fu_arm_elapsed", 0);
        s.armBootWall = sp.getLong("fu_arm_boot_wall", 0);
        s.look1Elapsed = sp.getLong("fu_look1_elapsed", 0);
        return s;
    }

    /** Settings.Global boot_count (read only), or null below Android 7 or where unreadable */
    static Long bootCount(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 24) return null;
        try {
            return (long) android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT);
        } catch (Exception e) {
            return null;
        }
    }

    static boolean tcl() {
        String m = (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND).toLowerCase(java.util.Locale.ROOT);
        return m.contains("tcl");
    }

    /** the wall time this boot began */
    static long bootWall() { return System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime(); }

    /** armed once per install, after a report with UrTV was sent with the person's yes; never again once used */
    static void armAfter(Context c, String code) {
        sa.urtv.doctor.core.After.State s = afterState(c);
        if (code == null) {
            log("after not armed: no code");
            return;
        }
        String d = sa.urtv.doctor.core.After.armDecision(s, System.currentTimeMillis());
        log("after arm " + d + " (was armed " + s.armed + " used " + s.used + " taken " + s.taken + " sent " + s.sent + ")");
        if ("done".equals(d)) return;
        if ("keep".equals(d)) {
            AfterJob.schedule(c, 0);
            return;
        }
        SharedPreferences.Editor e = sp(c).edit().putBoolean("fu_armed", true).putBoolean("fu_used", false)
            .remove("fu_look1").remove("fu_look2").remove("fu_look1_elapsed")
            .putLong("fu_until", System.currentTimeMillis() + sa.urtv.doctor.core.After.DAYS_MS)
            .putString("fu_code", code).putInt("fu_taken", 0).putInt("fu_sent", 0)
            .putLong("fu_arm_elapsed", android.os.SystemClock.elapsedRealtime()).putLong("fu_arm_boot_wall", bootWall());
        Long count = bootCount(c);
        if (count != null) e.putLong("fu_arm_count", count);
        else e.remove("fu_arm_count");
        e.commit();
        log("after armed " + code + " boot_count " + count);
        // 1010b: a persisted job from now on, so a restart finds it even when the boot broadcast never reaches us (TCL)
        AfterJob.schedule(c, pollMs(c));
        // 1010c: TCL's boot manager (TclAppBoot) holds back our receiver and provider without its auto-start op; there is no
        // settings screen we know an intent for, so nothing is shown: the persisted job is the way on TCL (and UrTV's setup can
        // allow the op over ADB: optimize/autostart.sh)
        if (tcl()) log("after: a TCL (auto-start control): the persisted job is the way in");
    }

    /** the job's poll and the second look's delay; a debug test run (adb, the emulator CI) makes both short */
    static long pollMs(Context c) { return sp(c).getLong("fu_test_poll", sa.urtv.doctor.core.After.POLL_MS); }

    static long secondMs(Context c) { return sp(c).getLong("fu_test_second", sa.urtv.doctor.core.After.SECOND_MS); }

    /** a debug build's test arming: no report is sent and the looks are only logged («after dry»), never posted */
    static void armAfterTest(Context c, String code, boolean jobOnly) {
        sp(c).edit().putBoolean("fu_dry", true).putBoolean("fu_job_only", jobOnly)
            .putLong("fu_test_poll", 20_000).putLong("fu_test_second", 60_000).commit();
        armAfter(c, code);
    }

    /** a debug build's copy of what 1009 left on the tester's TCL: armed with an older code, no look, no job, no 1010b fields */
    static void afterLeftover1009(Context c) {
        sp(c).edit().putBoolean("after", true).putBoolean("fu_armed", true).putString("fu_code", "D-0000-1009").putInt("fu_taken", 0)
            .putInt("fu_sent", 0).putLong("fu_until", System.currentTimeMillis() + sa.urtv.doctor.core.After.DAYS_MS)
            .remove("fu_arm_count").remove("fu_arm_elapsed").remove("fu_arm_boot_wall").commit();
        AfterJob.cancel(c);
        log("after leftover 1009 written");
    }

    /** a look taken (n 1 or 2): kept until it is sent */
    static void afterLook(Context c, int n, String json) {
        SharedPreferences.Editor e = sp(c).edit().putString("fu_look" + n, json).putInt("fu_taken", n);
        if (n == 1) e.putLong("fu_look1_elapsed", android.os.SystemClock.elapsedRealtime());
        e.commit();
    }

    static void afterSent(Context c, int n) {
        sp(c).edit().remove("fu_look" + n).putInt("fu_sent", Math.max(n, sp(c).getInt("fu_sent", 0))).commit();
    }

    /** used for good: two looks sent, three days over, or the person turned it off */
    static void afterOff(Context c) {
        SharedPreferences sp = sp(c);
        if (!sp.getBoolean("fu_armed", false) && sp.getBoolean("fu_used", false)) return;
        sp.edit().putBoolean("fu_armed", false).putBoolean("fu_used", sp.getBoolean("fu_armed", false) || sp.getBoolean("fu_used", false))
            .remove("fu_look1").remove("fu_look2").commit();
        AfterJob.cancel(c);
        log("after off");
    }

    static String get(Context c, String k) { return sp(c).getString(k, null); }

    static void put(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }
}
