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
 * The theme family (UrTV docs/design/THEME.md, 1 Dec 2026): the doctor is light by default, with THEME.md's colours, box, corners and
 * focus, and every word keeps 4.5:1 on what it stands on.
 */
public class ThemeTest {

    @Test
    public void defaultIsLight() {
        assertSame(Theme.LIGHT, Theme.DEFAULT);
        assertFalse(Theme.DEFAULT.dark);
        assertTrue(Theme.DARK.dark);
        assertEquals(0xFFECEDEF, Theme.LIGHT.page);
        assertEquals(0xFF14161A, Theme.LIGHT.text);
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
            {d.page, 0xFF17181B}, {d.box, 0xFF18191C}, {d.line, 0x24FFFFFF}, {d.text, 0xFFFFFFFF}, {d.sub, 0xFFDADCE0},
            {d.accent, 0xFFFFFFFF}, {d.warn, 0xFFFFC2B3}, {d.button, 0x6B14161A}, {d.focus, 0xF2FFFFFF}, {d.onFocus, 0xFF14161A},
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
    public void theAppDrawsTheTheme() throws Exception {
        File root = new File(System.getProperty("doctor.root", "../.."));
        String ui = new String(Files.readAllBytes(new File(root, "android/app/src/main/java/sa/urtv/doctor/Ui.java").toPath()), StandardCharsets.UTF_8);
        assertTrue(ui.contains("Theme.DEFAULT"));
        assertTrue(ui.contains("setBackgroundColor(T.page)"));
        assertTrue(ui.contains("Theme.BUTTON_DP") && ui.contains("Theme.RADIUS_BUTTON_DP") && ui.contains("Theme.RADIUS_BOX_DP"));
        assertFalse("no brown gradient", ui.contains("0xFF3B2A1C"));
        assertTrue("RTL kept", ui.contains("LAYOUT_DIRECTION_RTL"));
        String manifest = new String(Files.readAllBytes(new File(root, "android/app/src/main/AndroidManifest.xml").toPath()), StandardCharsets.UTF_8);
        assertTrue("the window is light before the first frame", manifest.contains("Theme.Material.Light.NoActionBar"));
    }
}
