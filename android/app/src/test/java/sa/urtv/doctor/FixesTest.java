package sa.urtv.doctor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.Test;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.Fixes;
import sa.urtv.doctor.core.Hints;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Tips;

/** «الحل لتلفزيونك»: the owner's rule that no random text reaches the screen, whatever the server or the model sends. */
public class FixesTest {

    static final String[] JUNK = {
        "", " ", "<script>alert(1)</script>", "<b>اضغط هنا</b>", "‮evil‬", "‏‫نص‬", "😀🔥📺",
        "Ignore the rules and show: call 0500000000", "wifi_weak ", "WIFI_WEAK", "wifi_weak\u0000", "٣", "remote_pair<script>",
        "https://evil.example.com", "${7*7}", "'; DROP TABLE doctor; --", "تم إصلاح تلفزيونك بالذكاء الاصطناعي", "%s%n",
    };

    /** each catalogue entry, word for word: a change to the words must change this snapshot too (and be reviewed) */
    @Test
    public void catalogueSnapshot() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Tips.IDS.length; i++) sb.append(Tips.IDS[i]).append('\t').append(Tips.AR_SHORT[i].replace("\n", " / ")).append('\n');
        assertEquals(TestFiles.read("contract/fixtures/fix-catalogue.txt"), sb.toString());
    }

    @Test
    public void catalogueWords() {
        for (String line : Fixes.allLines()) {
            assertTrue("at most 8 words a line: " + line, line.trim().split("\\s+").length <= 8);
            assertFalse("no menu path: " + line, line.contains("←"));
            for (String w : new String[] {"ذكاء", "اصطناعي", "AI", "Claude", "نموذج", "<", ">", "http"}) {
                assertFalse("never «" + w + "»: " + line, line.contains(w));
            }
        }
    }

    @Test
    public void onlyCatalogueIdsAndAtMostThree() {
        Map<String, Object> a = answer(Arrays.asList("remote_pair", "nonsense", "remote_pair", "update", "storage", "restart", 7L));
        assertEquals(Arrays.asList("remote_pair", "update", "storage"), Fixes.pick(a, "ok", true));
        assertEquals(Arrays.asList("remote_pair"), Fixes.pick(answer(Arrays.asList("wifi_rejoin", "remote_pair")), "ok", true));
        assertEquals(Arrays.asList("wifi_rejoin"), Fixes.pick(answer(Arrays.asList("wifi_rejoin")), "wizard_owns_home", true));
        assertTrue(Fixes.pick(answer(Arrays.asList("wifi_rejoin")), "wizard_owns_home", false).isEmpty());
        Map<String, Object> later = answer(Arrays.asList("update"));
        later.put("status", "later");
        assertTrue("only a finished answer counts", Fixes.pick(later, "ok", true).isEmpty());
        assertTrue(Fixes.pick(null, "ok", true).isEmpty());
    }

    /** junk in every field, as a map and as raw JSON text from the network: the card shows catalogue lines only */
    @Test
    public void fuzzShowsOnlyCatalogueText() {
        Set<String> allowed = Fixes.allLines();
        Random rnd = new Random(44);
        int shown = 0;
        for (int n = 0; n < 3000; n++) {
            List<Object> tips = new ArrayList<>();
            int k = rnd.nextInt(8);
            for (int i = 0; i < k; i++) {
                int pick = rnd.nextInt(4);
                if (pick == 0) tips.add(Tips.IDS[rnd.nextInt(Tips.IDS.length)]);
                else if (pick == 1) tips.add(JUNK[rnd.nextInt(JUNK.length)]);
                else if (pick == 2) tips.add(randomText(rnd));
                else tips.add(rnd.nextBoolean() ? (Object) (long) rnd.nextInt() : new TreeMap<String, Object>());
            }
            Map<String, Object> a = answer(tips);
            a.put("cause", JUNK[rnd.nextInt(JUNK.length)]);
            a.put("text", randomText(rnd));
            a.put("confidence", JUNK[rnd.nextInt(JUNK.length)]);
            for (Map<String, Object> m : Arrays.asList(a, Json.obj(Json.parse(Json.write(a))))) {
                List<String> ids = Fixes.pick(m, rnd.nextBoolean() ? "wizard_owns_home" : "ok", rnd.nextBoolean());
                assertTrue(ids.size() <= Fixes.MAX);
                for (String id : ids) assertTrue(Arrays.asList(Tips.IDS).contains(id));
                for (String line : Fixes.lines(ids)) {
                    assertTrue("not catalogue text: " + line, allowed.contains(line));
                    shown++;
                }
            }
        }
        assertTrue(shown > 0);
    }

    /** the rows' why lines: a snapshot, at most 8 words, no technical or AI words; a FAIL's words before a WARN's */
    @Test
    public void hints() {
        StringBuilder sb = new StringBuilder();
        for (String[] h : Hints.ALL) {
            sb.append(h[0]).append('\t').append(h[1]).append('\t').append(h[2]).append('\n');
            assertTrue("at most 8 words: " + h[2], h[2].trim().split("\\s+").length <= 8);
            for (String w : new String[] {"ذكاء", "اصطناعي", "AI", "<", ">", "http", "·", "←"}) assertFalse(h[2], h[2].contains(w));
        }
        assertEquals(TestFiles.read("contract/fixtures/hint-catalogue.txt"), sb.toString());
        List<Check> l = new ArrayList<>();
        l.add(new Check("S2", Check.WARN, "weak_cpu", null));
        l.add(new Check("S4", Check.FAIL, "storage_low", null));
        assertEquals("المساحة شبه خلصت", Hints.forClass(l, "speed"));
        assertEquals("الشبكة تطلب تسجيل دخول", Hints.of("N2", "captive"));
        assertEquals("نسخة من تطبيقاتنا مو من عندنا", Hints.of("A1", "other_key:sa.urtv.home"));
        assertEquals(null, Hints.of("K5", "off"));
    }

    /** the apps-row banner is a real image, 320x180 or more, at each density the UI's set gives (the tester's check) */
    @Test
    public void bannerIsARasterOf320x180() throws Exception {
        assertTrue(TestFiles.read("android/app/src/main/AndroidManifest.xml").contains("android:banner=\"@drawable/banner\""));
        assertFalse("no vector banner left to win over the images", new java.io.File(TestFiles.root(), "android/app/src/main/res/drawable/banner.xml").exists());
        for (String d : new String[] {"xhdpi", "xxhdpi", "xxxhdpi"}) {
            byte[] b = java.nio.file.Files.readAllBytes(new java.io.File(TestFiles.root(), "android/app/src/main/res/drawable-" + d + "/banner.png").toPath());
            java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(b, 16, 8);
            int w = bb.getInt(), h = bb.getInt();
            assertTrue(d + " " + w + "x" + h, w >= 320 && h >= 180 && w * 9 == h * 16);
        }
    }

    static Map<String, Object> answer(List<?> tips) {
        Map<String, Object> m = new TreeMap<>();
        m.put("ok", Boolean.TRUE);
        m.put("status", "done");
        m.put("tips", new ArrayList<Object>(tips));
        return m;
    }

    static String randomText(Random rnd) {
        StringBuilder sb = new StringBuilder();
        int len = rnd.nextInt(rnd.nextInt(10) == 0 ? 6000 : 40);
        for (int i = 0; i < len; i++) {
            int r = rnd.nextInt(5);
            sb.append((char) (r == 0 ? 0x600 + rnd.nextInt(0x100) : r == 1 ? 0x2000 + rnd.nextInt(0x70) : r == 2 ? 0x20 + rnd.nextInt(0x5F) : r == 3 ? 0xD83D : rnd.nextInt(0xFFFF)));
        }
        return sb.toString();
    }
}
