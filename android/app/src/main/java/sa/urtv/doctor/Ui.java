package sa.urtv.doctor;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The look of UrTV's dark look (GlassStyle.DARK): white text on a warm dark background; rows and buttons take the look's focus
 * fill (near-white, dark ink), never a ring; only tiles (the key test's) take scale + shadow. One button shape: the primary filled,
 * the others quiet. Sizes are written in 1920-wide pixels, scaled to the screen and to the TV's font size. No pills, no «·».
 */
final class Ui {
    static final int FG = 0xFFF4F2EE, DIM = 0xA8F4F2EE, FAINT = 0x66F4F2EE, ROW = 0x13FFFFFF, PRIMARY = 0x2EFFFFFF;
    static final int OK = 0xFF5FD38A, BAD = 0xFFFF6B5E, GOLD = 0xFFE8C46A, GREY = 0x73F4EEE2;
    /** UrTV's focus fill and its ink (GlassStyle.DARK: focus, onFocus, onFocusSub) */
    static final int FOCUS = 0xF2FFFFFF, ON_FOCUS = 0xFF14161A, ON_FOCUS_SUB = 0xFF3A3E46;
    static final int RADIUS = 22, BUTTON_H = 92;

    final Activity a;
    final float k, font;
    /** a small screen or large text (720p at 1.3): titles that repeat the first line go, the rows get tighter */
    final boolean compact;

    Ui(Activity a) {
        this.a = a;
        int w = Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
        this.k = w / 1920f;
        this.font = Math.max(1f, a.getResources().getConfiguration().fontScale);
        int hgt = Math.min(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
        this.compact = hgt / font < 800;
    }

    int px(float v) { return Math.round(v * k); }

    static GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    FrameLayout root() {
        FrameLayout f = new FrameLayout(a);
        f.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[] {0xFF3B2A1C, 0xFF1A1410, 0xFF100D0B}));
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
        t.setMinHeight(px(BUTTON_H));
        t.setPadding(px(28), px(10), px(28), px(10));
        final GradientDrawable rest = round(primary ? PRIMARY : 0x00000000, px(RADIUS));
        final GradientDrawable focus = round(FOCUS, px(RADIUS));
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
        final GradientDrawable rest = round(ROW, px(RADIUS)), focus = round(FOCUS, px(RADIUS));
        r.setFocusable(true);
        r.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? focus : rest);
            LinearLayout line = (LinearLayout) r.getChildAt(0);
            ((TextView) line.getChildAt(0)).setTextColor(has ? ON_FOCUS : FG);
            TextView st = r.findViewWithTag("status");
            if (st != null) st.setTextColor(has ? (color == BAD ? 0xFFB3261A : color == OK ? 0xFF1D7A3E : ON_FOCUS_SUB) : color);
            if (r.getChildCount() > 1) ((TextView) r.getChildAt(1)).setTextColor(has ? ON_FOCUS : FG);
        });
        return r;
    }

    /** a result row: the name, its status word in colour, a sentence under it */
    LinearLayout row(String name, String status, int color, String under) {
        LinearLayout outer = column();
        outer.setPadding(px(32), px(compact ? 12 : 20), px(32), px(compact ? 12 : 20));
        outer.setBackground(round(ROW, px(RADIUS)));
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

    /** a key-test tile: at rest a quiet fill; the current one white, larger and lifted (tiles take scale + shadow) */
    void tile(View v, boolean current) {
        v.setBackground(round(current ? 0xFFFFFFFF : ROW, px(RADIUS)));
        v.setScaleX(current ? 1.06f : 1f);
        v.setScaleY(current ? 1.06f : 1f);
        v.setElevation(current ? px(18) : 0);
    }
}
