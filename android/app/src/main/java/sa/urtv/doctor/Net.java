package sa.urtv.doctor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

import javax.net.ssl.SSLException;

import sa.urtv.doctor.probe.Probes;

/**
 * The doctor's network: GET with a byte cap, HEAD of a listed host, and the report POST. No redirect is followed except the
 * Apps Script answer's own (script.google.com sends the reply from script.googleusercontent.com). Nothing personal is sent;
 * the TV's address is not read.
 */
final class Net {
    private Net() { }

    static final class Reply {
        int status = -1;
        byte[] body = new byte[0];
        String type, location;
        long date = -1, firstMs = -1, totalMs = -1;
        String fail = "";

        String text() { return new String(body, StandardCharsets.UTF_8); }
    }

    /** the last Date header seen, and the TV's clock at that moment (T1) */
    static volatile long lastDate = -1, lastDateLocal = -1;

    static Reply get(String url, int timeoutMs, int maxBytes) { return request("GET", url, null, timeoutMs, maxBytes, false); }

    static Reply request(String method, String url, byte[] body, int timeoutMs, int maxBytes, boolean follow) {
        Reply r = new Reply();
        long t0 = System.nanoTime();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(follow);
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            c.setUseCaches(false);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", "urtv-doctor");
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream os = c.getOutputStream()) { os.write(body); }
            }
            r.status = c.getResponseCode();
            r.firstMs = (System.nanoTime() - t0) / 1_000_000L;
            r.type = c.getContentType();
            r.location = c.getHeaderField("Location");
            long d = c.getHeaderFieldDate("Date", -1);
            if (d > 0) {
                r.date = d;
                lastDate = d;
                lastDateLocal = System.currentTimeMillis();
            }
            if (maxBytes > 0 && !"HEAD".equals(method)) {
                InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
                if (in != null) {
                    try (InputStream is = in) {
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        byte[] b = new byte[8192];
                        int n;
                        while (bo.size() < maxBytes && (n = is.read(b, 0, Math.min(b.length, maxBytes - bo.size()))) > 0) bo.write(b, 0, n);
                        r.body = bo.toByteArray();
                    }
                }
            }
        } catch (UnknownHostException e) {
            r.fail = "dns";
        } catch (SocketTimeoutException e) {
            r.fail = "timeout";
        } catch (SSLException e) {
            r.fail = "tls";
        } catch (IOException | RuntimeException e) {
            r.fail = "http";
        } finally {
            if (c != null) c.disconnect();
            r.totalMs = (System.nanoTime() - t0) / 1_000_000L;
        }
        return r;
    }

    /** N3 and the host probe: DNS time, then an HTTPS HEAD of the host's root; only listed hosts */
    static Map<String, Object> head(String host, int timeoutMs) {
        Map<String, Object> m = new TreeMap<>();
        m.put("h", host);
        if (!Probes.HOSTS.contains(host)) throw new IllegalArgumentException("host not listed");
        long t0 = System.nanoTime();
        try {
            InetAddress.getAllByName(host);   // the addresses are not kept
            m.put("dns_ms", (System.nanoTime() - t0) / 1_000_000L);
        } catch (UnknownHostException e) {
            m.put("ok", false);
            m.put("dns_ms", null);
            m.put("ms", null);
            m.put("fail", "dns");
            m.put("http", null);
            return m;
        }
        Reply r = request("HEAD", "https://" + host + "/", null, timeoutMs, 0, false);
        boolean ok = r.status > 0;
        m.put("ok", ok);
        m.put("ms", ok ? r.firstMs : null);
        m.put("fail", ok ? "" : r.fail.isEmpty() ? "http" : r.fail);
        m.put("http", ok ? (long) r.status : null);
        return m;
    }

    /** POST a JSON text to the Apps Script endpoint and read its JSON answer (following its one redirect with GET) */
    static Reply postJson(String endpoint, String json, int timeoutMs) {
        Reply r = request("POST", endpoint, json.getBytes(StandardCharsets.UTF_8), timeoutMs, 64 * 1024, false);
        for (int i = 0; i < 3 && r.status >= 300 && r.status < 400 && r.location != null; i++) {
            String loc = r.location;
            if (!loc.startsWith("https://script.google.com/") && !loc.startsWith("https://script.googleusercontent.com/")) break;
            r = request("GET", loc, null, timeoutMs, 64 * 1024, false);
        }
        return r;
    }
}
