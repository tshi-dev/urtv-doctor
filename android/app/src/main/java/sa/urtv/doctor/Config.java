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

    static String get(Context c, String k) { return sp(c).getString(k, null); }

    static void put(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }
}
