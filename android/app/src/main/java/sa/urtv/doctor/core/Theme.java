package sa.urtv.doctor.core;

/**
 * UrTV's theme family (UrTV docs/design/THEME.md, 1 Dec 2026): the soft dark by default (slate, soft white), light only when the person
 * switches; the same colours, corners, box and focus as every other UrTV app, copied as UrTV's Theme.java is. The doctor has no switch,
 * so it is always {@link #DEFAULT} (the soft dark). Plain Java so the JVM tests hold it to THEME.md.
 */
public final class Theme {
    /** THEME.md §3: the one box, its corners, button / row corners and height, spacing, the focus ring */
    public static final int BOX_W_DP = 560, BOX_H_DP = 600, RADIUS_BOX_DP = 22, RADIUS_BUTTON_DP = 14, BUTTON_DP = 44;
    public static final int SPACE_S_DP = 8, SPACE_M_DP = 16, SPACE_L_DP = 24, FOCUS_RING_PX = 3;
    /** THEME.md §5 */
    public static final int TITLE_SP = 22, BODY_SP = 17, SECONDARY_SP = 14;

    public final boolean dark;
    /** THEME.md §2 */
    public final int page, box, line, text, sub, accent, warn, button, focus, onFocus, onFocusSub;
    /** the doctor's status words (good, bad, waiting, off) on the page and on the focus fill; each keeps 4.5:1 */
    public final int ok, bad, wait, off, okOnFocus, badOnFocus, waitOnFocus;

    private Theme(boolean dark, int page, int box, int line, int text, int sub, int warn, int button, int focus, int onFocus, int onFocusSub,
                  int ok, int wait, int okOnFocus, int badOnFocus, int waitOnFocus) {
        this.dark = dark;
        this.page = page; this.box = box; this.line = line; this.text = text; this.sub = sub; this.accent = text; this.warn = warn;
        this.button = button; this.focus = focus; this.onFocus = onFocus; this.onFocusSub = onFocusSub;
        this.ok = ok; this.bad = warn; this.wait = wait; this.off = sub;
        this.okOnFocus = okOnFocus; this.badOnFocus = badOnFocus; this.waitOnFocus = waitOnFocus;
    }

    public static final Theme LIGHT = new Theme(false,
        0xFFECEDEF, 0xFFFCFCFD, 0x1F14161A, 0xFF14161A, 0xFF3A3E46, 0xFF8E2A10, 0x9EFFFFFF, 0xF214161A, 0xFFFFFFFF, 0xFFDADCE0,
        0xFF1D6B38, 0xFF7A4E00, 0xFF8FE0AC, 0xFFFFC2B3, 0xFFFFD98A);

    /** the soft dark: slate page, soft white ink (no pure black, no pure white) */
    public static final Theme DARK = new Theme(true,
        0xFF1E2126, 0xFF25292F, 0x29FFFFFF, 0xFFEEF0F2, 0xFFC4C9D0, 0xFFFFC2B3, 0x8C2A2E35, 0xF2EEF0F2, 0xFF1E2126, 0xFF3A3E46,
        0xFF8FE0AC, 0xFFFFD98A, 0xFF1D6B38, 0xFF8E2A10, 0xFF7A4E00);

    /** the soft dark, always, unless the person switches (the doctor has no switch) */
    public static final Theme DEFAULT = DARK;

    /** the focus ring (THEME.md §4, 3 px) in the ink colour, kept off the fill by a gap of the page, so it is at least 3:1 to both sides */
    public int ring() { return text; }

    /** the colour a status word takes when its row holds the focus fill */
    public int onFocus(int status) {
        if (status == ok) return okOnFocus;
        if (status == bad) return badOnFocus;
        if (status == wait) return waitOnFocus;
        return onFocusSub;
    }

    /** a colour drawn over another (alpha blended), opaque */
    public static int over(int fg, int bg) {
        float a = (fg >>> 24) / 255f;
        int r = Math.round(((fg >> 16) & 255) * a + ((bg >> 16) & 255) * (1 - a));
        int g = Math.round(((fg >> 8) & 255) * a + ((bg >> 8) & 255) * (1 - a));
        int b = Math.round((fg & 255) * a + (bg & 255) * (1 - a));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** WCAG contrast of two opaque colours */
    public static double contrast(int x, int y) {
        double lx = lum(x), ly = lum(y);
        return (Math.max(lx, ly) + 0.05) / (Math.min(lx, ly) + 0.05);
    }

    private static double lum(int c) {
        return 0.2126 * ch((c >> 16) & 255) + 0.7152 * ch((c >> 8) & 255) + 0.0722 * ch(c & 255);
    }

    private static double ch(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
