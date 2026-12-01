package sa.urtv.doctor.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Builds one urtv-doctor/1 report (contract/doctor-report-1.schema.json) and its hash. */
public final class Report {
    private Report() { }

    public static final String SCHEMA = "urtv-doctor/1";

    /** every check id in the report's order */
    public static final List<String> ALL = Collections.unmodifiableList(Arrays.asList(
        "D1", "D2", "D3", "H1", "H2", "H3", "H4", "H5", "H6", "H7", "H8", "S1", "S2", "S3", "S4", "S5", "S6", "S7", "S8",
        "K1", "K2", "K3", "K4", "K5", "N1", "N2", "N3", "T1", "Q1", "A1", "P1", "V1", "U1", "C1"));

    /** «فحص سريع»: the checks that fit in about 30 seconds (no key test, no animation, no radio, a short host list) */
    public static final List<String> QUICK = Collections.unmodifiableList(Arrays.asList(
        "D1", "D2", "H1", "H3", "H5", "S1", "S2", "S4", "S5", "S8", "K4", "N1", "N2", "N3", "T1", "A1", "V1"));

    /** checks that need UrTV's home provider (phase 2 of the plan in UrTV): SKIP until it exists */
    public static final List<String> NEED_PROVIDER = Collections.unmodifiableList(Arrays.asList("H8", "S6", "C1"));

    public static Map<String, Object> build(Map<String, Object> app, String install, Map<String, Object> time, Map<String, Object> tv,
                                            Map<String, Object> urtv, List<Check> checks, String homeCause, boolean sendConsent,
                                            boolean cityConsent, String city) {
        return build(app, install, time, tv, urtv, checks, homeCause, sendConsent, cityConsent, city, null, null, null);
    }

    /**
     * Doctor 1010's additions, each left out when null: afterRestart (the person's «نشيك بعد إعادة التشغيل»), previousCode (this
     * TV's earlier report, before UrTV was installed) and perf (the performance snapshot).
     */
    public static Map<String, Object> build(Map<String, Object> app, String install, Map<String, Object> time, Map<String, Object> tv,
                                            Map<String, Object> urtv, List<Check> checks, String homeCause, boolean sendConsent,
                                            boolean cityConsent, String city, Boolean afterRestart, String previousCode,
                                            Map<String, Object> perf) {
        Map<String, Object> r = new TreeMap<>();
        r.put("schema", SCHEMA);
        r.put("app", app);
        r.put("install", install);
        r.put("time", time);
        r.put("tv", tv);
        r.put("urtv", urtv);
        List<Object> cl = new ArrayList<>();
        for (String id : ALL) {
            Check c = Rules.find(checks, id);
            if (c != null) cl.add(c.toJson());
        }
        r.put("checks", cl);
        r.put("home_cause", homeCause == null ? "unknown" : homeCause);
        Map<String, Object> consent = new TreeMap<>();
        consent.put("send", sendConsent);
        consent.put("city", cityConsent && city != null);
        if (afterRestart != null) consent.put("after_restart", afterRestart && sendConsent);
        r.put("consent", consent);
        if (previousCode != null && previousCode.matches("^D-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}$")) r.put("previous_code", previousCode);
        if (perf != null) r.put("perf", perf);
        if (cityConsent && city != null && city.matches("^[A-Za-z][A-Za-z .'-]{0,39}$")) r.put("city", city);
        r.put("hash", Codes.reportHash(r));
        return r;
    }

    /** the signature triage folds on: the HOME cause plus the sorted id:verdict:why of FAIL and WARN */
    public static String signature(String homeCause, List<Check> checks) {
        List<String> s = new ArrayList<>();
        for (Check c : checks) if (c.bad()) s.add(c.sig());
        Collections.sort(s);
        return (homeCause == null ? "unknown" : homeCause) + "|" + String.join(",", s);
    }

    /** checks from a report's JSON (for the re-check comparison and the probes' context) */
    public static List<Check> checksOf(Map<String, Object> report) {
        List<Check> out = new ArrayList<>();
        List<Object> l = Json.arr(report == null ? null : report.get("checks"));
        if (l == null) return out;
        for (Object o : l) {
            Map<String, Object> m = Json.obj(o);
            if (m == null) continue;
            out.add(new Check(Json.s(m, "id"), Json.s(m, "verdict"), Json.s(m, "why"), Json.obj(m.get("raw"))));
        }
        return out;
    }
}
