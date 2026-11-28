package sa.urtv.doctor.core;

import java.util.Map;
import java.util.TreeMap;

/** One check's result: id, verdict, the internal reason (a short token, never shown) and the raw values. */
public final class Check {
    public static final String PASS = "PASS", WARN = "WARN", FAIL = "FAIL", UNKNOWN = "UNKNOWN", SKIP = "SKIP";

    public final String id, verdict, why;
    public final Map<String, Object> raw;

    public Check(String id, String verdict, String why, Map<String, Object> raw) {
        this.id = id;
        this.verdict = verdict;
        this.why = Sanitize.tok(why == null ? "" : why);
        this.raw = raw;
    }

    public static Check skip(String id, String why) { return new Check(id, SKIP, why, null); }

    public static Check unknown(String id, String why) { return new Check(id, UNKNOWN, why, null); }

    public boolean bad() { return FAIL.equals(verdict) || WARN.equals(verdict); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new TreeMap<>();
        m.put("id", id);
        m.put("verdict", verdict);
        m.put("why", why);
        m.put("raw", raw);
        return m;
    }

    /** the signature part, as triage folds reports: id:verdict:why */
    public String sig() { return id + ":" + verdict + ":" + why; }

    /** a verdict's weight: FAIL 3, WARN 2, PASS 1, others 0 */
    public static int weight(String v) {
        return FAIL.equals(v) ? 3 : WARN.equals(v) ? 2 : PASS.equals(v) ? 1 : 0;
    }
}
