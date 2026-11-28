package sa.urtv.doctor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Qr;

/** the QR encoder against matrices made by the Python "qrcode" package (tools/make_qr_fixtures.py) */
public class QrTest {
    @Test
    public void matchesTheReference() {
        List<Object> cases = Json.arr(TestFiles.json("contract/fixtures/qr.json").get("cases"));
        assertEquals(6, cases.size());
        for (Object o : cases) {
            Map<String, Object> c = Json.obj(o);
            Qr q = Qr.encode(((String) c.get("text")).getBytes(StandardCharsets.UTF_8), (int) Json.l(c, "mask", 0));
            assertNotNull(q);
            assertEquals(Json.l(c, "version", 0), q.version);
            List<Object> rows = Json.arr(c.get("rows"));
            for (int y = 0; y < q.size; y++) {
                StringBuilder sb = new StringBuilder();
                for (int x = 0; x < q.size; x++) sb.append(q.get(x, y) ? '1' : '0');
                assertEquals("v" + q.version + " row " + y, rows.get(y), sb.toString());
            }
        }
    }

    @Test
    public void tooBigIsNull() {
        assertNull(Qr.encode(new byte[3000]));
        assertEquals(40, Qr.encode(new byte[2953]).version);
    }
}
