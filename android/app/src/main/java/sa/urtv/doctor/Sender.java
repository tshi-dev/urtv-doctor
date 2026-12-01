package sa.urtv.doctor;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.probe.Device;
import sa.urtv.doctor.probe.Probes;

/**
 * The report's road to our endpoint (server/src, docs/PROTOCOL.md): op=report, then op=analyse with the investigation loop.
 * Every probe the server asks for is checked against the app's own allow-lists (Probes.validateRound) before it runs; one
 * refused probe ends the loop. At most Probes.MAX_ROUNDS rounds and Probes.BUDGET_MS in all.
 */
final class Sender {
    interface Progress {
        void probing(int round);
    }

    private final Context c;

    Sender(Context c) { this.c = c.getApplicationContext(); }

    String endpoint() {
        if (!BuildConfig.ENDPOINT.isEmpty()) return BuildConfig.ENDPOINT;
        String cached = Config.get(c, "endpoint");
        Net.Reply r = Net.get(Config.ENDPOINT_FILE, 6000, 16 * 1024);
        if (r.status == 200) {
            String t;
            try {
                t = Json.s(Json.obj(Json.parse(r.text())), "endpoint");
            } catch (RuntimeException e) {
                t = null;
            }
            if (validEndpoint(t)) {
                Config.put(c, "endpoint", t);
                return t;
            }
            return null;   // the file answers and has no endpoint: no sending (a kept one is dropped too)
        }
        return cached;   // no answer: the last one known
    }

    static boolean validEndpoint(String t) {
        return t != null && t.startsWith("https://script.google.com/macros/s/") && t.endsWith("/exec") && t.length() < 200
            && t.indexOf('\n') < 0 && t.indexOf(' ') < 0;
    }

    private Map<String, Object> post(String ep, Map<String, Object> body, int timeoutMs) {
        if (ep == null) return null;
        Net.Reply r = Net.postJson(ep, Json.write(body), timeoutMs);
        if (r.status != 200) return null;
        try { return Json.obj(Json.parse(r.text())); } catch (RuntimeException e) { return null; }
    }

    /** op=report: the server's quick answer (code, fixes, tips), or null when it could not be sent */
    Map<String, Object> report(Map<String, Object> report) {
        Map<String, Object> b = new TreeMap<>();
        b.put("op", "report");
        b.put("report", report);
        Map<String, Object> a = post(endpoint(), b, 15000);
        return a != null && Boolean.TRUE.equals(a.get("ok")) ? a : null;
    }

    /** the investigation loop; returns the final answer {status, cause, tips, confidence} or a "later" answer; trail is filled */
    Map<String, Object> analyse(Map<String, Object> report, Device device, Progress p, List<Object> trail) {
        String ep = endpoint();
        long start = System.currentTimeMillis();
        Map<String, Object> b = new TreeMap<>();
        b.put("op", "analyse");
        b.put("install", report.get("install"));
        b.put("hash", report.get("hash"));
        b.put("round", 0L);
        Map<String, Object> a = post(ep, b, 25000);
        int round = 0;
        while (a != null && "probe".equals(a.get("status"))) {
            round++;
            long left = Probes.BUDGET_MS - (System.currentTimeMillis() - start);
            List<Probes.Ask> asks = Probes.validateRound(a.get("probes"));
            if (asks == null || round > Probes.MAX_ROUNDS || left <= 0 || Json.l(a, "round", -1) != round) {
                Config.log("probes refused or out of budget: round " + round);
                b.put("round", (long) round);
                b.remove("results");
                b.put("stop", asks == null ? "refused" : "budget");
                a = post(ep, b, 25000);
                break;
            }
            p.probing(round);
            List<Object> results = new ArrayList<>();
            for (Probes.Ask ask : asks) {
                if (System.currentTimeMillis() - start > Probes.BUDGET_MS) break;
                Map<String, Object> res = Probes.run(ask, device);
                results.add(res);
                trail.add(res);
                Config.log("probe " + Json.write(res));
            }
            b.put("round", (long) round);
            b.put("results", results);
            b.remove("stop");
            a = post(ep, b, 25000);
        }
        if (a == null) {
            Map<String, Object> later = new TreeMap<>();
            later.put("status", "later");
            return later;
        }
        return a;
    }

    /** op=after (Doctor 1010): one look after a restart; true when the server kept it (or refused it for good: never resent) */
    boolean after(Map<String, Object> look) {
        Map<String, Object> b = new TreeMap<>();
        b.put("op", "after");
        b.put("after", look);
        String ep = endpoint();
        if (ep == null) return false;
        Net.Reply r = Net.postJson(ep, Json.write(b), 15000);
        if (r.status != 200) return false;
        try {
            Map<String, Object> a = Json.obj(Json.parse(r.text()));
            // a refusal by rule (unknown report, consent, schema) will not change: count it as done, so the TV stops asking
            return a != null && (Boolean.TRUE.equals(a.get("ok")) || a.get("error") instanceof String && !"server".equals(a.get("error"))
                && !((String) a.get("error")).startsWith("rate"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** op=analysis: a verdict decided after the TV stopped waiting (kept 7 days on the server) */
    Map<String, Object> analysisLater(String install, String hash) {
        Map<String, Object> b = new TreeMap<>();
        b.put("op", "analysis");
        b.put("install", install);
        b.put("hash", hash);
        return post(endpoint(), b, 15000);
    }
}
