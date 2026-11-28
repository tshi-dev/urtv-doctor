package sa.urtv.doctor.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Machine values only: a string keeps only the report schema's token characters ([A-Za-z0-9._:,/+-], at most 64), lists keep at
 * most 40 items, objects at most 40 keys, depth at most 5. Nothing a person typed can pass through here as text.
 */
public final class Sanitize {
    private Sanitize() { }

    public static String tok(String s) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder(Math.min(64, s.length()));
        for (int i = 0; i < s.length() && sb.length() < 64; i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || "._:,/+-".indexOf(c) >= 0) sb.append(c);
        }
        return sb.toString();
    }

    public static Object deep(Object v, int depth) {
        if (v == null || v instanceof Boolean) return v;
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return null;
            if (v instanceof Double || v instanceof Float) return d;
            return ((Number) v).longValue();
        }
        if (v instanceof String) return tok((String) v);
        if (depth >= 5) return null;
        if (v instanceof Map) {
            Map<String, Object> out = new TreeMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (out.size() >= 40) break;
                String k = tok(String.valueOf(e.getKey()));
                if (k.isEmpty()) continue;
                out.put(k, deep(e.getValue(), depth + 1));
            }
            return out;
        }
        if (v instanceof List) {
            List<Object> out = new ArrayList<>();
            for (Object o : (List<?>) v) {
                if (out.size() >= 40) break;
                out.add(deep(o, depth + 1));
            }
            return out;
        }
        return null;
    }
}
