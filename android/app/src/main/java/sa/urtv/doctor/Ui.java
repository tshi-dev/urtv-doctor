package sa.urtv.doctor;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import sa.urtv.doctor.core.Theme;

/**
 * UrTV's family theme (core/Theme, UrTV docs/design/THEME.md): the soft dark by default (the doctor has no switch, so always it): soft white
 * ink on the slate page, rows and buttons a slate glass with a hairline, the focus a solid soft-white fill with slate ink and a 3 px ring
 * round it (a page-coloured gap between); only tiles (the key test's) take scale + shadow. Corners and the button height are THEME.md's dp; the other sizes are written in 1920-wide pixels,
 * scaled to the screen and to the TV's font size. No pills, no «·».
 */
final class Ui {
    static final Theme T = Theme.DEFAULT;
    static final int FG = T.text, DIM = T.sub, FAINT = T.sub, ROW = T.button, PRIMARY = T.button, LINE = T.line, BOX = T.box;
    static final int OK = T.ok, BAD = T.bad, GOLD = T.wait, GREY = T.off;
    /** UrTV's focus fill and its ink (Theme: focus, onFocus, onFocusSub) */
    static final int FOCUS = T.focus, ON_FOCUS = T.onFocus, ON_FOCUS_SUB = T.onFocusSub;

    final Activity a;
    final float k, font, density;
    /** a small screen or large text (720p at 1.3): titles that repeat the first line go, the rows get tighter */
    final boolean compact;

    Ui(Activity a) {
        this.a = a;
        int w = Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
        this.k = w / 1920f;
        this.font = Math.max(1f, a.getResources().getConfiguration().fontScale);
        this.density = a.getResources().getDisplayMetrics().density;
        int hgt = Math.min(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
        this.compact = hgt / font < 800;
    }

    int px(float v) { return Math.round(v * k); }

    int dp(float v) { return Math.round(v * density); }

    /** THEME.md: a button's or row's corners (14 dp), a box's or card's (22 dp) */
    int rButton() { return dp(Theme.RADIUS_BUTTON_DP); }

    int rBox() { return dp(Theme.RADIUS_BOX_DP); }

    static GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    /** the focus: THEME.md's 3 px ring at the edge, a gap of the page, then the solid fill inside, so the ring reads on both sides */
    Drawable focusBg(float r) {
        int ring = Math.max(Theme.FOCUS_RING_PX, dp(1.5f)), gap = ring;
        GradientDrawable outer = round(T.page, r);
        outer.setStroke(ring, T.ring());
        LayerDrawable l = new LayerDrawable(new Drawable[] {outer, round(FOCUS, Math.max(0, r - ring - gap))});
        l.setLayerInset(1, ring + gap, ring + gap, ring + gap, ring + gap);
        return l;
    }

    /** a surface at rest: its fill and THEME.md's hairline */
    GradientDrawable rest(int color, float r) {
        GradientDrawable g = round(color, r);
        if (color != 0) g.setStroke(Math.max(1, dp(1)), LINE);
        return g;
    }

    FrameLayout root() {
        FrameLayout f = new FrameLayout(a);
        f.setBackgroundColor(T.page);
        f.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return f;
    }

    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size) * font);
        t.setTextColor(color);
        t.setTypeface(bold ? Fonts.bold : Fonts.regular);
        t.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    TextView title(String s) { return text(s, 56, FG, true); }

    TextView line(String s) {
        TextView t = text(s, 28, DIM, false);
        t.setPadding(0, px(12), 0, 0);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int h, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.bottomMargin = px(bottom);
        return p;
    }

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** a button: primary (filled) or quiet; both the same size and corners; focus = the look's fill */
    TextView button(String s, boolean primary, View.OnClickListener click) {
        final TextView t = text(s, 32, primary ? FG : DIM, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(Theme.BUTTON_DP));
        t.setPadding(px(28), px(10), px(28), px(10));
        final GradientDrawable rest = rest(primary ? PRIMARY : 0x00000000, rButton());
        final Drawable focus = focusBg(rButton());
        final int restInk = primary ? FG : DIM;
        t.setBackground(rest);
        t.setFocusable(true);
        t.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? focus : rest);
            t.setTextColor(has ? ON_FOCUS : restInk);
        });
        t.setOnClickListener(click);
        return t;
    }

    /** a result row the remote can move through to read (the look's focus fill, dark ink); it does nothing when pressed */
    LinearLayout readRow(String name, String status, int color, String under) {
        final LinearLayout r = row(name, status, color, under);
        final GradientDrawable rest = rest(ROW, rButton());
        final Drawable focus = focusBg(rButton());
        r.setFocusable(true);
        r.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? focus : rest);
            LinearLayout line = (LinearLayout) r.getChildAt(0);
            ((TextView) line.getChildAt(0)).setTextColor(has ? ON_FOCUS : FG);
            TextView st = r.findViewWithTag("status");
            if (st != null) st.setTextColor(has ? T.onFocus(color) : color);
            if (r.getChildCount() > 1) ((TextView) r.getChildAt(1)).setTextColor(has ? ON_FOCUS : FG);
        });
        return r;
    }

    /** a result row: the name, its status word in colour, a sentence under it */
    LinearLayout row(String name, String status, int color, String under) {
        LinearLayout outer = column();
        outer.setPadding(px(32), px(compact ? 12 : 20), px(32), px(compact ? 12 : 20));
        outer.setBackground(rest(ROW, rButton()));
        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(text(name, 32, FG, true), new LinearLayout.LayoutParams(0, WRAP, 1));
        if (status != null) {
            TextView st = text(status, 27, color, true);
            st.setTag("status");
            line.addView(st, new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        outer.addView(line);
        if (under != null) {
            TextView u = text(under, compact ? 26 : 28, FG, false);
            u.setPadding(0, px(compact ? 4 : 10), 0, 0);
            u.setLineSpacing(0, compact ? 1.05f : 1.2f);
            outer.addView(u);
        }
        return outer;
    }

    /** a key-test tile: at rest the button glass; the current one the focus fill, larger and lifted (tiles take scale + shadow) */
    void tile(View v, boolean current) {
        v.setBackground(current ? focusBg(rButton()) : rest(ROW, rButton()));
        v.setScaleX(current ? 1.06f : 1f);
        v.setScaleY(current ? 1.06f : 1f);
        v.setElevation(current ? px(18) : 0);
    }
}
