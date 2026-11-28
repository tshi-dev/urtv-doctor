package sa.urtv.doctor;

import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.Deflater;

import sa.urtv.doctor.core.Json;

/**
 * The phone fallback (mockup 06): the report, deflated, after «#d.» on the share page (docs/share/index.html, GitHub Pages of
 * this repository). The fragment never reaches a server; the page's «أرسل» posts the same JSON to our endpoint.
 */
final class Share {
    private Share() { }

    static final String PAGE = "https://tshi-dev.github.io/urtv-doctor/share/#d.";

    /** the link, or null when the report is too big for one QR code (version 40, about 2.9 KB) */
    static String link(Map<String, Object> report) {
        byte[] json = Json.write(report).getBytes(StandardCharsets.UTF_8);
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION, true);
        d.setInput(json);
        d.finish();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) bo.write(buf, 0, d.deflate(buf));
        d.end();
        String s = PAGE + Base64.encodeToString(bo.toByteArray(), Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        return s.length() <= 2900 ? s : null;
    }
}
