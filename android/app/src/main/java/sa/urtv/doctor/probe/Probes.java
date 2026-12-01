package sa.urtv.doctor.probe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Lists;
import sa.urtv.doctor.core.Sanitize;

/**
 * The investigation probes (contract/probes.json): fixed ids, each with its parameters' allow-lists. The server only names an id
 * and parameters; validate() refuses anything outside the lists, and run() maps each probe to one read of Device.
 * The answers are cleaned (Sanitize) and any package outside our lists comes back as "other".
 */
public final class Probes {
    private Probes() { }

    public static final int MAX_ROUNDS = ProbeLists.MAX_ROUNDS, MAX_PER_ROUND = ProbeLists.MAX_PER_ROUND;
    public static final long BUDGET_MS = ProbeLists.BUDGET_S * 1000L;

    /** every package a probe may name or report by name */
    public static final Set<String> PACKAGES;
    public static final Set<String> HOSTS;

    static {
        Set<String> p = new HashSet<>();
        for (String[] l : new String[][] {Lists.OURS, Lists.STOCK_HOMES, Lists.WIZARDS, Lists.OPERATORS, Lists.KEEP}) p.addAll(Arrays.asList(l));
        PACKAGES = Collections.unmodifiableSet(p);
        Set<String> h = new HashSet<>(Arrays.asList(Lists.HOSTS_N3));
        h.addAll(Arrays.asList(Lists.HOSTS_EXTRA));
        h.addAll(Arrays.asList(Lists.HOSTS_FALLBACK));
        HOSTS = Collections.unmodifiableSet(h);
    }

    /** the parameter names and their allowed values, per probe id (the order of contract/probes.json) */
    public static Map<String, Map<String, Set<String>>> catalog() {
        Map<String, Map<String, Set<String>>> c = new LinkedHashMap<>();
        c.put("recheck", one("check", set(ProbeLists.RECHECK_CHECK)));
        c.put("pkg_state", one("pkg", PACKAGES));
        c.put("resolve_intent", one("intent", set(ProbeLists.RESOLVE_INTENT_INTENT)));
        c.put("setting", one("key", set(ProbeLists.SETTING_KEY)));
        c.put("time_key", one("key", set(ProbeLists.TIME_KEY_KEY)));
        c.put("time_start", one("pkg", set(ProbeLists.TIME_START_PKG)));
        c.put("host", one("host", HOSTS));
        return c;
    }

    private static Map<String, Set<String>> one(String k, Set<String> v) { return Collections.singletonMap(k, v); }

    private static Set<String> set(String[] a) { return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(a))); }

    /** one asked probe, already checked */
    public static final class Ask {
        public final String id;
        public final Map<String, String> params;

        Ask(String id, Map<String, String> params) { this.id = id; this.params = Collections.unmodifiableMap(params); }

        public Map<String, Object> toJson() {
            Map<String, Object> m = new TreeMap<>();
            m.put("id", id);
            m.put("params", new TreeMap<String, Object>(params));
            return m;
        }
    }

    /** one probe from the server's answer, or null when anything about it is outside the lists */
    public static Ask validate(Object o) {
        Map<String, Object> m = Json.obj(o);
        if (m == null || m.size() != 2 || !(m.get("id") instanceof String)) return null;
        Map<String, Set<String>> spec = catalog().get((String) m.get("id"));
        if (spec == null) return null;
        Map<String, Object> params = Json.obj(m.get("params"));
        if (params == null || !params.keySet().equals(spec.keySet())) return null;
        Map<String, String> ok = new TreeMap<>();
        for (Map.Entry<String, Set<String>> e : spec.entrySet()) {
            Object v = params.get(e.getKey());
            if (!(v instanceof String) || !e.getValue().contains(v)) return null;
            ok.put(e.getKey(), (String) v);
        }
        return new Ask((String) m.get("id"), ok);
    }

    /** a round's list: at most MAX_PER_ROUND, every one valid, no repeats; null when any is not */
    public static List<Ask> validateRound(Object o) {
        List<Object> l = Json.arr(o);
        if (l == null || l.isEmpty() || l.size() > MAX_PER_ROUND) return null;
        List<Ask> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object x : l) {
            Ask a = validate(x);
            if (a == null || !seen.add(Json.write(a.toJson()))) return null;
            out.add(a);
        }
        return out;
    }

    /** runs one probe: {id, params, ok, ms, value} */
    public static Map<String, Object> run(Ask a, Device d) {
        long t0 = System.nanoTime();
        Map<String, Object> r = new TreeMap<>();
        r.put("id", a.id);
        r.put("params", new TreeMap<String, Object>(a.params));
        Object value;
        try {
            value = value(a, d);
            r.put("ok", value != null);
        } catch (RuntimeException e) {
            value = null;
            r.put("ok", false);
            r.put("error", Sanitize.tok(e.getClass().getSimpleName()));
        }
        r.put("value", Sanitize.deep(value, 0));
        r.put("ms", (System.nanoTime() - t0) / 1_000_000L);
        return r;
    }

    private static Object value(Ask a, Device d) {
        switch (a.id) {
            case "recheck": return d.readCheck(a.params.get("check"));
            case "pkg_state": return d.readPackage(a.params.get("pkg"));
            case "resolve_intent": {
                List<String> got = d.resolveIntent(a.params.get("intent"));
                if (got == null) return null;
                Map<String, Object> m = new TreeMap<>();
                List<Object> named = new ArrayList<>();
                int other = 0;
                for (int i = 0; i < got.size(); i++) {
                    String p = got.get(i);
                    if (i == 0) m.put("default", p == null ? null : PACKAGES.contains(p) ? p : "other");
                    else if (p != null && PACKAGES.contains(p)) named.add(p);
                    else other++;
                }
                if (got.isEmpty()) m.put("default", null);
                m.put("listed", named);
                m.put("other", (long) other);
                return m;
            }
            case "setting": {
                String[] k = a.params.get("key").split(":", 2);
                String v = d.readSetting(k[0], k[1]);
                Map<String, Object> m = new TreeMap<>();
                m.put("key", a.params.get("key"));
                m.put("readable", v != null);
                m.put("value", settingValue(k[1], v));
                return m;
            }
            case "time_key": return d.timeKey(a.params.get("key"), 10_000L);
            case "time_start": return d.timeStart(a.params.get("pkg"));
            case "host": return d.headHost(a.params.get("host"));
            default: return null;
        }
    }

    /** a Settings value as a number when it is one; the screensaver's component only as ours/other/none; anything else dropped */
    static Object settingValue(String key, String v) {
        if (v == null) return null;
        if ("screensaver_components".equals(key)) {
            String t = v.trim();
            if (t.isEmpty() || "null".equals(t)) return "none";
            return t.startsWith("sa.urtv.") ? "ours" : "other";
        }
        try {
            if (v.indexOf('.') >= 0) return Double.parseDouble(v.trim());
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            return "not_number";
        }
    }
}
