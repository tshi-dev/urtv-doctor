package sa.urtv.doctor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import sa.urtv.doctor.core.Theme;

/**
 * The theme family (UrTV docs/design/THEME.md, 1 Dec 2026): the doctor is the soft dark by default, with THEME.md's colours, box, corners
 * and focus (fill and 3 px ring), and every word keeps 4.5:1 on what it stands on, the ring 3:1 against both its neighbours.
 */
public class ThemeTest {

    @Test
    public void defaultIsTheSoftDark() {
        assertSame(Theme.DARK, Theme.DEFAULT);
        assertTrue(Theme.DEFAULT.dark);
        assertFalse(Theme.LIGHT.dark);
        assertEquals(0xFF1E2126, Theme.DEFAULT.page);
        assertEquals(0xFFEEF0F2, Theme.DEFAULT.text);
        // soft: no pure black page, no pure white ink, text on the box well under the old 18:1 glare
        assertTrue(Theme.DEFAULT.page != 0xFF000000 && Theme.DEFAULT.text != 0xFFFFFFFF);
        assertTrue(Theme.contrast(Theme.DEFAULT.text, Theme.DEFAULT.box) < 15);
    }

    @Test
    public void sizesMatchTheTokens() {
        assertEquals(560, Theme.BOX_W_DP);
        assertEquals(600, Theme.BOX_H_DP);
        assertEquals(22, Theme.RADIUS_BOX_DP);
        assertEquals(14, Theme.RADIUS_BUTTON_DP);
        assertEquals(44, Theme.BUTTON_DP);
        assertEquals(3, Theme.FOCUS_RING_PX);
        assertEquals(8, Theme.SPACE_S_DP);
        assertEquals(16, Theme.SPACE_M_DP);
        assertEquals(24, Theme.SPACE_L_DP);
        assertEquals(22, Theme.TITLE_SP);
        assertEquals(17, Theme.BODY_SP);
        assertEquals(14, Theme.SECONDARY_SP);
    }

    @Test
    public void coloursMatchTheTokens() {
        Theme l = Theme.LIGHT, d = Theme.DARK;
        int[][] pairs = {
            {l.page, 0xFFECEDEF}, {l.box, 0xFFFCFCFD}, {l.line, 0x1F14161A}, {l.text, 0xFF14161A}, {l.sub, 0xFF3A3E46},
            {l.accent, 0xFF14161A}, {l.warn, 0xFF8E2A10}, {l.button, 0x9EFFFFFF}, {l.focus, 0xF214161A}, {l.onFocus, 0xFFFFFFFF},
            {d.page, 0xFF1E2126}, {d.box, 0xFF25292F}, {d.line, 0x29FFFFFF}, {d.text, 0xFFEEF0F2}, {d.sub, 0xFFC4C9D0},
            {d.accent, 0xFFEEF0F2}, {d.warn, 0xFFFFC2B3}, {d.button, 0x8C2A2E35}, {d.focus, 0xF2EEF0F2}, {d.onFocus, 0xFF1E2126},
        };
        for (int[] p : pairs) assertEquals(Integer.toHexString(p[1]), Integer.toHexString(p[0]));
    }

    @Test
    public void everyWordKeeps45To1() {
        for (Theme t : new Theme[] {Theme.LIGHT, Theme.DARK}) {
            int[] grounds = {t.page, Theme.over(t.button, t.page), t.box};
            for (int g : grounds) {
                for (int ink : new int[] {t.text, t.sub, t.ok, t.bad, t.wait, t.off}) {
                    double c = Theme.contrast(ink, g);
                    assertTrue(Integer.toHexString(ink) + " on " + Integer.toHexString(g) + " is " + c, c >= 4.5);
                }
            }
            int f = Theme.over(t.focus, t.page);
            for (int ink : new int[] {t.onFocus, t.onFocusSub, t.onFocus(t.ok), t.onFocus(t.bad), t.onFocus(t.wait), t.onFocus(t.off)}) {
                double c = Theme.contrast(ink, f);
                assertTrue(Integer.toHexString(ink) + " on the focus is " + c, c >= 4.5);
            }
        }
    }

    @Test
    public void theFocusRingReadsOnBothSides() {
        assertEquals(3, Theme.FOCUS_RING_PX);
        for (Theme t : new Theme[] {Theme.LIGHT, Theme.DARK}) {
            // the ring sits between the page (outside) and a gap of the page (inside, before the fill); cards put a box behind it
            for (int ground : new int[] {t.page, t.box, Theme.over(t.button, t.page)}) {
                double c = Theme.contrast(t.ring(), ground);
                assertTrue(Integer.toHexString(t.ring()) + " ring on " + Integer.toHexString(ground) + " is " + c, c >= 3);
            }
        }
    }

    @Test
    public void theAppDrawsTheTheme() throws Exception {
        File root = new File(System.getProperty("doctor.root", "../.."));
        String ui = new String(Files.readAllBytes(new File(root, "android/app/src/main/java/sa/urtv/doctor/Ui.java").toPath()), StandardCharsets.UTF_8);
        assertTrue(ui.contains("Theme.DEFAULT"));
        assertTrue(ui.contains("setBackgroundColor(T.page)"));
        assertTrue("the focus has its ring", ui.contains("setStroke(ring, T.ring())") && ui.contains("Theme.FOCUS_RING_PX"));
        assertFalse("every focus goes through focusBg", ui.contains("round(FOCUS, rButton())"));
        assertTrue(ui.contains("Theme.BUTTON_DP") && ui.contains("Theme.RADIUS_BUTTON_DP") && ui.contains("Theme.RADIUS_BOX_DP"));
        assertFalse("no brown gradient", ui.contains("0xFF3B2A1C"));
        assertTrue("RTL kept", ui.contains("LAYOUT_DIRECTION_RTL"));
        String manifest = new String(Files.readAllBytes(new File(root, "android/app/src/main/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        assertTrue("the window is dark before the first frame", manifest.contains("@android:style/Theme.Material.NoActionBar.Fullscreen"));
        String share = new String(Files.readAllBytes(new File(root, "docs/share/index.html").toPath()), StandardCharsets.UTF_8);
        assertTrue("the share page is the soft dark", share.contains("--bg:#1e2126") && share.contains("--text:#eef0f2"));
        assertFalse("no OS following", share.contains("prefers-color-scheme"));
    }
}
