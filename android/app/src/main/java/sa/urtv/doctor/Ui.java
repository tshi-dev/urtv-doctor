package sa.urtv.doctor;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The look of the mockups (docs/doctor/mockups in UrTV): dark warm background, rows with a colour mark, the focused row white,
 * a little larger and with a shadow. Focus = scale + shadow; no pills, no «·». Sizes are given in 1920-wide pixels and scaled.
 */
final class Ui {
    static final int FG = 0xFFF4F2EE, DIM = 0xA8F4F2EE, FAINT = 0x66F4F2EE, ROW = 0x13FFFFFF;
    static final int OK = 0xFF5FD38A, WARN = 0xFFF0B34A, BAD = 0xFFFF6B5E, GREY = 0x73F4F2EE;
    static final int OK_ON_WHITE = 0xFF1D8A46, WARN_ON_WHITE = 0xFFA86A00, BAD_ON_WHITE = 0xFFC0291C;

    final Activity a;
    final float k;

    Ui(Activity a) {
        this.a = a;
        int w = Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
        this.k = w / 1920f;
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
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[] {0xFF3B2A1C, 0xFF1A1410, 0xFF100D0B});
        f.setBackground(bg);
        f.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return f;
    }

    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        t.setLineSpacing(0, 1.25f);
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

    /** a focusable button row (the right column of the mockups) */
    TextView button(String s, View.OnClickListener click) {
        TextView t = text(s, 34, FG, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(ROW, px(22)));
        t.setMinHeight(px(96));
        t.setPadding(px(24), px(8), px(24), px(8));
        focusable(t, null);
        t.setOnClickListener(click);
        return t;
    }

    /** one result row: a colour mark, the name, the status at the end, and under it an optional line */
    LinearLayout row(String name, String status, int color, String under, View.OnClickListener click) {
        LinearLayout outer = column();
        outer.setPadding(px(32), px(18), px(32), px(18));
        outer.setBackground(round(ROW, px(20)));
        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        View mark = new View(a);
        mark.setBackground(round(color, px(4)));
        line.addView(mark, new LinearLayout.LayoutParams(px(8), px(44)));
        TextView n = text(name, 30, FG, false);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, WRAP, 1);
        np.setMarginStart(px(22));
        line.addView(n, np);
        TextView st = text(status, 25, color, true);
        st.setTag("status");
        line.addView(st, new LinearLayout.LayoutParams(WRAP, WRAP));
        outer.addView(line);
        TextView u = null;
        if (under != null) {
            u = text(under, 26, DIM, false);
            u.setPadding(px(30), px(10), 0, 0);
            outer.addView(u);
        }
        final TextView fn = n, fst = st, fu = u;
        final int c = color;
        focusable(outer, (v, has) -> {
            fn.setTextColor(has ? 0xFF111111 : FG);
            fst.setTextColor(has ? onWhite(c) : c);
            if (fu != null) fu.setTextColor(has ? 0xFF444444 : DIM);
        });
        if (click != null) outer.setOnClickListener(click);
        return outer;
    }

    static int onWhite(int c) {
        if (c == OK) return OK_ON_WHITE;
        if (c == WARN) return WARN_ON_WHITE;
        if (c == BAD) return BAD_ON_WHITE;
        return 0xFF555555;
    }

    /** focus: white, 3% larger, a soft shadow; the extra listener colours the texts */
    void focusable(final View v, final View.OnFocusChangeListener extra) {
        v.setFocusable(true);
        final android.graphics.drawable.Drawable normal = v.getBackground();
        final GradientDrawable white = round(Color.WHITE, px(20));
        v.setOnFocusChangeListener((view, has) -> {
            view.setBackground(has ? white : normal);
            view.animate().scaleX(has ? 1.03f : 1f).scaleY(has ? 1.03f : 1f).setDuration(120).start();
            view.setElevation(has ? px(16) : 0);
            view.setTranslationZ(has ? px(8) : 0);
            if (view instanceof TextView) ((TextView) view).setTextColor(has ? 0xFF111111 : FG);
            if (extra != null) extra.onFocusChange(view, has);
        });
    }
}
