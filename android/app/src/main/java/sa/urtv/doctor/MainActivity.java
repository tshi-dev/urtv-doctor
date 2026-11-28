package sa.urtv.doctor;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import sa.urtv.doctor.core.Check;
import sa.urtv.doctor.core.Classes;
import sa.urtv.doctor.core.Codes;
import sa.urtv.doctor.core.Compare;
import sa.urtv.doctor.core.Digits;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Report;
import sa.urtv.doctor.core.Rules;
import sa.urtv.doctor.core.Tips;

/**
 * «فحص تلفزيونك»: start, the automatic checks, the key test, consent, results, «تحليل», the HOME result, the code.
 * adb (optimize/dock.sh doctor, the CI): am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false
 *   [--ez quick true] [--ez keys true] [--es usb yes|no]; the results go to logcat under UrTVDoctor.
 */
public class MainActivity extends Activity implements Runner.Host, AndroidDevice.Interact {
    private Ui ui;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private String screen = "";

    private boolean auto, quick, keysInAuto;
    private Boolean sendExtra;
    private String usbExtra;

    private Runner runner;
    private KeyTest keys;
    private List<Check> checks;
    private Map<String, Object> report, reply, analysis;
    private String analysisState = "local";   // local, probing, done, later
    private int probeRound;
    private boolean sent;
    private String compareLine, recheckLine;
    private final List<Object> trail = new ArrayList<>();

    private TextView progressLine, keyPrompt, keyTimer;
    private LinearLayout keyGrid;
    private FrameLayout workArea;
    private volatile boolean running;

    // ------------------------------------------------------------ life

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fonts.init(this);
        ui = new Ui(this);
        root = ui.root();
        setContentView(root);
        readExtras(getIntent());
        if (auto) startRun(quick);
        else showStart();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        boolean was = auto;
        readExtras(i);
        if (auto && !was && !running) startRun(quick);
    }

    private void readExtras(Intent i) {
        auto = i.getBooleanExtra("auto", false);
        quick = i.getBooleanExtra("quick", false);
        keysInAuto = i.getBooleanExtra("keys", false);
        sendExtra = i.hasExtra("send") ? i.getBooleanExtra("send", false) : null;
        usbExtra = i.getStringExtra("usb");
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if ("keys".equals(screen) && keys != null && "home".equals(keys.stepName()) && !keys.k2Phase) {
            keys.left();
            Config.log("key home left");
        }
    }

    private final Object stopLock = new Object();
    private long stoppedAt;

    @Override
    protected void onStop() {
        super.onStop();
        if ("keys".equals(screen) && keys != null && "home".equals(keys.stepName()) && !keys.k2Phase) {
            keys.left();   // the system took Home and our screen went away
            Config.log("key home left");
        }
        synchronized (stopLock) {
            stoppedAt = SystemClock.uptimeMillis();
            stopLock.notifyAll();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if ("keys".equals(screen)) renderKeys();
    }

    private void clear(String name) {
        screen = name;
        root.removeAllViews();
    }

    private LinearLayout page(float right, float left) {
        LinearLayout col = ui.column();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        p.setMargins(ui.px(left), ui.px(70), ui.px(right), ui.px(50));
        root.addView(col, p);
        return col;
    }

    // ------------------------------------------------------------ start (mockup 01)

    private void showStart() {
        clear("start");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("فحص تلفزيونك", 56, Ui.FG, true));
        TextView sub = ui.text("نفحص التلفزيون ونقول لك وش فيه. الفحص يقرأ بس، ما يغيّر أي شي في تلفزيونك.", 28, Ui.DIM, false);
        sub.setPadding(0, ui.px(12), 0, ui.px(24));
        col.addView(sub);
        Reader r = new Reader(this);
        boolean urtv = r.installed("sa.urtv.home");
        col.addView(ui.text(urtv ? "لقينا UrTV مثبّت على تلفزيونك" : "UrTV مو مثبّت على هذا التلفزيون، نفحص التلفزيون نفسه", 28, urtv ? Ui.OK : Ui.WARN, false));
        if (android.os.Build.VERSION.SDK_INT < 26) {
            col.addView(ui.text("أندرويد هذا التلفزيون أقدم من اللي يحتاجه UrTV (أندرويد ٨ أو أحدث)", 28, Ui.BAD, false));
        }
        String last = Config.get(this, "last_code");
        if (last != null) col.addView(ui.text("آخر تقرير: " + last, 24, Ui.FAINT, false));
        LinearLayout buttons = ui.column();
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(620), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(buttons, bp);
        TextView go = ui.button("ابدأ الفحص", v -> startRun(false));
        buttons.addView(go, ui.lp(Ui.MATCH, Ui.WRAP, 16));
        buttons.addView(ui.button("فحص سريع (٣٠ ثانية)", v -> startRun(true)), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        Boolean send = Config.sendConsent(this);
        final TextView sendBtn = ui.button(sendWords(send), null);
        sendBtn.setOnClickListener(v -> {
            Boolean now = Config.sendConsent(this);
            Config.sendConsent(this, now == null || !now);
            sendBtn.setText(sendWords(Config.sendConsent(this)));
        });
        buttons.addView(sendBtn, ui.lp(Ui.MATCH, Ui.WRAP, 16));
        buttons.addView(ui.button("الخصوصية", v -> showPrivacy()), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        TextView ver = ui.text("الإصدار " + Digits.of(BuildConfig.VERSION_NAME), 22, Ui.FAINT, false);
        col.addView(ver);
        go.requestFocus();
    }

    private static String sendWords(Boolean send) {
        return "إرسال التقرير: " + (send == null ? "نسألك بعد الفحص" : send ? "مشغّل" : "مطفي");
    }

    private void showPrivacy() {
        clear("privacy");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("الخصوصية", 56, Ui.FG, true));
        String[] lines = {
            "الفحص يقرأ بس: ما يغيّر إعداد، ولا يطفّي تطبيق، ولا يثبّت شي.",
            "اللي نرسله: نوع التلفزيون، نسخة أندرويد، نسخ تطبيقاتنا، ونتيجة كل فحص بالأرقام.",
            "اللي ما نرسله أبد: اسم الشبكة، العناوين، الرقم التسلسلي، الحسابات، الموقع، وأي شي تكتبه.",
            "يُحلَّل التقرير آليًا لدى مزوّد خدمة نستخدمه.",
            "المدينة ما ترسل إلا إذا وافقت.",
            "التفاصيل: github.com/tshi-dev/urtv-doctor ← docs/PRIVACY.md",
        };
        for (String l : lines) {
            TextView t = ui.text(l, 28, Ui.DIM, false);
            t.setPadding(0, ui.px(14), 0, 0);
            col.addView(t);
        }
        TextView back = ui.button("رجوع", v -> showStart());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(420), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(back, bp);
        back.requestFocus();
    }

    // ------------------------------------------------------------ the automatic checks

    private void startRun(boolean q) {
        if (running) return;
        running = true;
        quick = q;
        keys = null;
        report = reply = analysis = null;
        analysisState = "local";
        trail.clear();
        sent = false;
        clear("running");
        LinearLayout col = page(100, 100);
        col.addView(ui.text(q ? "فحص سريع…" : "نفحص تلفزيونك…", 56, Ui.FG, true));
        progressLine = ui.text("", 30, Ui.WARN, false);
        progressLine.setPadding(0, ui.px(24), 0, ui.px(24));
        col.addView(progressLine);
        col.addView(ui.text(q ? "ياخذ تقريبًا ٣٠ ثانية." : "ياخذ تقريبًا دقيقة، وبعدها نفحص أزرار الريموت.", 26, Ui.DIM, false));
        workArea = new FrameLayout(this);
        col.addView(workArea, new LinearLayout.LayoutParams(Ui.MATCH, ui.px(360)));
        runner = new Runner(this, this, q);
        Config.log("run start quick=" + q);
        new Thread(() -> {
            runner.runAuto();
            h.post(() -> {
                if (!q && (!auto || keysInAuto)) showKeys();
                else finishRun(null, auto && usbExtra != null ? "yes".equals(usbExtra) : null);
            });
        }, "doctor-run").start();
    }

    @Override
    public void progress(String line, int done, int total) {
        h.post(() -> {
            if (progressLine != null) progressLine.setText(line.isEmpty() ? "خلصنا" : Digits.of((done + 1) + " من " + total) + "  " + line + "…");
        });
    }

    /** D3: a hidden 1-pixel page runs the feature checks of UrTV's tests/check.py */
    static final String JS = "(function(){var r={};function t(n,f){try{r[n]=!!f()}catch(e){r[n]=false}}"
        + "t('from_entries',function(){return Object.fromEntries([['a',1]]).a===1});"
        + "t('flat',function(){return [[1],[2]].flat().length===2});"
        + "t('match_all',function(){return typeof ''.matchAll==='function'});"
        + "t('replace_all',function(){return 'aa'.replaceAll('a','b')==='bb'});"
        + "t('all_settled',function(){return typeof Promise.allSettled==='function'});"
        + "t('opt_chain',function(){return new Function('var o={a:{b:1}};return o?.a?.b===1')()});"
        + "t('nullish',function(){return new Function('return (null??1)===1')()});"
        + "t('flex_gap',function(){return !!(window.CSS&&CSS.supports&&CSS.supports('row-gap','1px'))});"
        + "t('clamp',function(){return !!(window.CSS&&CSS.supports&&CSS.supports('width','clamp(1px,2px,3px)'))});"
        + "return JSON.stringify(r)})()";

    @Override
    public Map<String, Object> runJs() {
        final Map<String, Object>[] out = new Map[1];
        final CountDownLatch done = new CountDownLatch(1);
        h.post(() -> {
            try {
                final WebView w = new WebView(this);
                workArea.addView(w, new FrameLayout.LayoutParams(1, 1));
                w.getSettings().setJavaScriptEnabled(true);
                w.setWebViewClient(new android.webkit.WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        view.evaluateJavascript(JS, v -> {
                            try {
                                Object s = Json.parse(v);
                                Map<String, Object> m = Json.obj(Json.parse((String) s));
                                out[0] = d3Raw(m, null);
                            } catch (RuntimeException e) {
                                out[0] = d3Raw(null, "bad_answer");
                            }
                            workArea.removeView(view);
                            view.destroy();
                            done.countDown();
                        });
                    }
                });
                w.loadDataWithBaseURL("about:blank", "<html><body></body></html>", "text/html", "utf-8", null);
            } catch (RuntimeException e) {
                out[0] = d3Raw(null, "no_webview");
                done.countDown();
            }
        });
        try {
            if (!done.await(8, TimeUnit.SECONDS)) return d3Raw(null, "timeout");
        } catch (InterruptedException e) {
            return d3Raw(null, "interrupted");
        }
        return out[0];
    }

    static Map<String, Object> d3Raw(Map<String, Object> got, String error) {
        Map<String, Object> m = new TreeMap<>();
        for (String f : Rules.JS_FEATURES) m.put(f, got == null ? null : got.get(f));
        for (String f : Rules.CSS_FEATURES) m.put(f, got == null ? null : got.get(f));
        m.put("error", error);
        return m;
    }

    /** S7: a card the size of a home tile moves for 3 s; the frame intervals give the jank */
    @Override
    public Map<String, Object> runSmooth() {
        final List<Long> gaps = new ArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);
        final float[] hz = {60f};
        h.post(() -> {
            View card = new View(this);
            card.setBackground(Ui.round(0xFF3A5A8C, ui.px(20)));
            workArea.addView(card, new FrameLayout.LayoutParams(ui.px(300), ui.px(170), Gravity.CENTER_VERTICAL));
            try { hz[0] = getWindowManager().getDefaultDisplay().getRefreshRate(); } catch (RuntimeException ignored) { }
            card.animate().translationX(-ui.px(1200)).setDuration(1500).withEndAction(() -> card.animate().translationX(0).setDuration(1500).start()).start();
            final long end = System.nanoTime() + 3_000_000_000L;
            final long[] last = {0};
            Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
                @Override
                public void doFrame(long t) {
                    if (last[0] != 0) gaps.add(t - last[0]);
                    last[0] = t;
                    if (t < end) Choreographer.getInstance().postFrameCallback(this);
                    else {
                        workArea.removeView(card);
                        done.countDown();
                    }
                }
            });
        });
        try { done.await(6, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        Map<String, Object> m = new TreeMap<>();
        long period = (long) (1_000_000_000L / Math.max(24f, hz[0]));
        int jank = 0;
        List<Long> ms = new ArrayList<>();
        synchronized (gaps) {
            for (Long g : gaps) {
                if (g > period * 3 / 2) jank++;
                ms.add(g / 1_000_000L);
            }
        }
        java.util.Collections.sort(ms);
        m.put("frames", (long) gaps.size());
        m.put("jank_pct", gaps.isEmpty() ? 0L : (long) Math.round(jank * 100.0 / gaps.size()));
        m.put("refresh_hz", (long) Math.round(hz[0]));
        m.put("p90_ms", ms.isEmpty() ? 0L : ms.get(Math.min(ms.size() - 1, ms.size() * 9 / 10)));
        return m;
    }

    // ------------------------------------------------------------ the key test (mockup 02)

    private final Runnable keyTick = new Runnable() {
        @Override
        public void run() {
            if (!"keys".equals(screen) || keys == null) return;
            if (keys.tick()) Config.log("key " + keys.keys);
            if (keys.k2Stalled()) Config.log("k2 stalled");
            if (keys.done) {
                keysDone();
                return;
            }
            renderKeys();
            h.postDelayed(this, 250);
        }
    };

    private void showKeys() {
        clear("keys");
        keys = new KeyTest();
        LinearLayout col = page(110, 110);
        col.addView(ui.text("فحص أزرار الريموت", 52, Ui.FG, true));
        col.addView(ui.text("اضغط كل زر نطلبه، ونقول لك إذا وصل.", 28, Ui.DIM, false));
        keyPrompt = ui.text("", 64, Ui.FG, true);
        keyPrompt.setPadding(0, ui.px(40), 0, ui.px(10));
        col.addView(keyPrompt);
        keyTimer = ui.text("", 30, Ui.WARN, false);
        col.addView(keyTimer);
        TextView hint = ui.text("ما عندك هذا الزر، أو ما يشتغل؟ اضغط رجوع ونكمّل.", 26, Ui.DIM, false);
        hint.setPadding(0, ui.px(16), 0, ui.px(26));
        col.addView(hint);
        keyGrid = ui.column();
        col.addView(keyGrid);
        TextView skip = ui.text("تبي تتخطّى فحص الأزرار؟ اضغط مطوّلًا على رجوع", 22, Ui.FAINT, false);
        col.addView(skip);
        renderKeys();
        h.postDelayed(keyTick, 250);
        Config.log("keys start");
    }

    private void renderKeys() {
        if (keys == null || keyPrompt == null) return;
        keyPrompt.setText(keys.prompt());
        keyTimer.setText(keys.k2Phase ? Digits.of(keys.k2Count + " من " + KeyTest.K2_PRESSES)
            : "ننتظر… باقي " + Digits.of(String.valueOf((keys.remainingMs() + 999) / 1000)) + " ثواني");
        keyGrid.removeAllViews();
        if (keys.k2Phase) {
            LinearLayout tiles = new LinearLayout(this);
            tiles.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 6; i++) {
                View t = new View(this);
                boolean f = i == (keys.k2Count % 2 == 0 ? 2 : 3);
                t.setBackground(Ui.round(f ? 0xFFFFFFFF : Ui.ROW, ui.px(20)));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ui.px(220), ui.px(130));
                p.setMarginEnd(ui.px(20));
                tiles.addView(t, p);
                if (f) {
                    t.setScaleX(1.05f);
                    t.setScaleY(1.05f);
                    t.setElevation(ui.px(16));
                }
            }
            keyGrid.addView(tiles);
            return;
        }
        LinearLayout line = null;
        int i = 0;
        for (Map.Entry<String, String> e : keys.keys.entrySet()) {
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                keyGrid.addView(line, ui.lp(Ui.MATCH, Ui.WRAP, 10));
            }
            String st = e.getValue();
            boolean current = i == keys.step;
            int color = "got".equals(st) || "left".equals(st) ? Ui.OK : "missing".equals(st) ? Ui.BAD : current ? Ui.WARN : Ui.GREY;
            String words = "got".equals(st) ? "وصل" : "left".equals(st) ? "طلع من الشاشة" : "missing".equals(st) ? "ما وصل" : "skipped".equals(st) ? "تخطّينا" : current ? "ننتظر" : "";
            LinearLayout row = ui.row(KeyTest.NAMES_AR[i], words, color, null, null);
            row.setFocusable(false);
            if (current) {
                row.setBackground(Ui.round(0xFFFFFFFF, ui.px(20)));
                ((TextView) row.findViewWithTag("status")).setTextColor(Ui.onWhite(color));
                ((TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(1)).setTextColor(0xFF111111);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            p.setMarginEnd(ui.px(16));
            line.addView(row, p);
            i++;
        }
    }

    private long backDownAt;

    private boolean onKeyTest(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) backDownAt = SystemClock.uptimeMillis();
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() > 0
            && SystemClock.uptimeMillis() - backDownAt > 1200) {
            keys.skipAll();
            keysDone();
            return true;
        }
        if (keys.k2Phase) {
            if (keys.onK2(e)) {
                final long at = e.getEventTime();
                renderKeys();
                Choreographer.getInstance().postFrameCallback(t -> keys.k2Moved(Math.max(0, SystemClock.uptimeMillis() - at)));
                if (keys.done) h.post(this::keysDone);
            }
            return true;
        }
        boolean moved = keys.onKey(e);
        if (moved) {
            Config.log("key " + keys.keys);
            renderKeys();
        }
        return true;
    }

    private void keysDone() {
        if (!"keys".equals(screen)) return;
        screen = "keys-done";
        h.removeCallbacks(keyTick);
        Config.log("keys done " + Json.write(keys.result().k1()) + " " + Json.write(keys.result().k2()));
        if (auto) {
            finishRun(keys.result(), usbExtra == null ? null : "yes".equals(usbExtra));
            return;
        }
        clear("usb");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("فيه فلاشة موصّلة بالتلفزيون الحين؟", 52, Ui.FG, true));
        col.addView(ui.text("نشوف إذا التلفزيون يقرأها. ما نفتح ملفاتها ولا نقرأ اسمها.", 28, Ui.DIM, false));
        LinearLayout b = ui.column();
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(b, bp);
        final KeyTest.Result kr = keys.result();
        TextView no = ui.button("لا", v -> finishRun(kr, null));
        b.addView(ui.button("نعم", v -> finishRun(kr, true)), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        b.addView(no, ui.lp(Ui.MATCH, Ui.WRAP, 16));
        no.requestFocus();
    }

    // ------------------------------------------------------------ the report, consent and sending

    private void finishRun(KeyTest.Result kr, Boolean usb) {
        clear("finishing");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("نجهّز النتيجة…", 56, Ui.FG, true));
        new Thread(() -> {
            checks = runner.finish(kr, usb);
            h.post(() -> {
                Boolean consent = Config.sendConsent(this);
                if (auto) proceed(sendExtra != null && sendExtra);
                else if (consent == null) showConsent();
                else proceed(consent);
            });
        }, "doctor-finish").start();
    }

    /** mockup 04: once, before the first report */
    private void showConsent() {
        clear("consent");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("نرسل تقرير الفحص؟", 56, Ui.FG, true));
        String[] lines = {
            "اللي يروح: نوع التلفزيون، نسخة أندرويد، نسخ تطبيقاتنا، ونتيجة كل فحص.",
            "اللي ما يروح أبد: اسم الشبكة، العناوين، الرقم التسلسلي، الحسابات، الموقع، وأي شي تكتبه.",
            "يُحلَّل التقرير آليًا لدى مزوّد خدمة نستخدمه.",
            "تقدر تغيّر رأيك من شاشة البداية.",
        };
        for (String l : lines) {
            TextView t = ui.text(l, 28, Ui.DIM, false);
            t.setPadding(0, ui.px(14), 0, 0);
            col.addView(t);
        }
        LinearLayout b = ui.column();
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(b, bp);
        TextView yes = ui.button("إرسال", v -> {
            Config.sendConsent(this, true);
            proceed(true);
        });
        b.addView(yes, ui.lp(Ui.MATCH, Ui.WRAP, 16));
        b.addView(ui.button("لا ترسل", v -> {
            Config.sendConsent(this, false);
            proceed(false);
        }), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        // «أرسل المدينة مع التقرير» appears only when a city is known (UrTV's city setting, through the home's provider: phase 2)
        yes.requestFocus();
    }

    private void proceed(boolean send) {
        report = runner.report(this, send, Config.cityConsent(this));
        String code = Codes.shortCode((String) report.get("hash"));
        logReport(report);
        Map<String, String> now = Classes.statuses(checks, null);
        recheckLine = recheckWords(now);
        Config.put(this, "last_statuses", Json.write(new TreeMap<String, Object>(now)));
        Config.put(this, "last_versions", versions());
        Config.put(this, "last_code", code);
        Config.put(this, "last_report", Json.write(report));
        running = false;
        if (!send) {
            showResults();
            loadCompare();
            return;
        }
        clear("sending");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("نرسل التقرير…", 56, Ui.FG, true));
        new Thread(() -> {
            Map<String, Object> a = new Sender(this).report(report);
            h.post(() -> {
                reply = a;
                sent = a != null;
                Config.log("sent " + sent + (a == null ? "" : " " + Json.write(a)));
                if (sent) {
                    showSent();
                    startAnalysis();
                } else showPhone();
                loadCompare();
            });
        }, "doctor-send").start();
    }

    private String versions() {
        StringBuilder sb = new StringBuilder(BuildConfig.VERSION_NAME);
        for (Object o : Json.arr(Json.obj(report.get("urtv")).get("apps"))) sb.append(',').append(Json.obj(o).get("build"));
        return sb.toString();
    }

    /** the re-check: what got better since the last run (after an update, it says so) */
    private String recheckWords(Map<String, String> now) {
        String before = Config.get(this, "last_statuses");
        if (before == null) return null;
        Map<String, String> was = new TreeMap<>();
        for (Map.Entry<String, Object> e : Json.obj(Json.parse(before)).entrySet()) was.put(e.getKey(), String.valueOf(e.getValue()));
        List<String> better = Classes.compare(was, now).get("better");
        if (better.isEmpty()) return null;
        StringBuilder sb = new StringBuilder(versions().equals(Config.get(this, "last_versions")) ? "من آخر فحص تحسّن: " : "بعد التحديث تحسّن: ");
        for (int i = 0; i < better.size(); i++) {
            if (i > 0) sb.append("، ");
            sb.append(Classes.ar(better.get(i)));
        }
        return sb.toString();
    }

    private void loadCompare() {
        new Thread(() -> {
            Net.Reply r = Net.get(Config.MEDIANS_URL, 6000, 64 * 1024);
            if (r.status != 200) return;
            try {
                Map<String, Object> med = Json.obj(Json.parse(r.text()));
                Check k2 = Rules.find(checks, "K2"), s7 = Rules.find(checks, "S7"), s1 = Rules.find(checks, "S1");
                Long k2m = k2 == null || k2.raw == null ? null : Json.l(k2.raw, "median_ms", -1) < 0 ? null : Json.l(k2.raw, "median_ms", -1);
                Long jank = s7 == null || s7.raw == null ? null : Json.l(s7.raw, "jank_pct", -1) < 0 ? null : Json.l(s7.raw, "jank_pct", -1);
                String tier = s1 == null || s1.raw == null ? "MID" : Json.s(s1.raw, "tier");
                String line = Compare.line(med, android.os.Build.VERSION.SDK_INT, tier, k2m, jank);
                h.post(() -> {
                    compareLine = line;
                    if ("results".equals(screen)) showResults();
                });
            } catch (RuntimeException ignored) { }
        }, "doctor-compare").start();
    }

    private void logReport(Map<String, Object> r) {
        String s = Json.write(r);
        int n = (s.length() + 2999) / 3000;
        Config.log("report-begin " + n + " " + r.get("hash"));
        for (int i = 0; i < n; i++) Config.log("report-part " + i + " " + s.substring(i * 3000, Math.min(s.length(), (i + 1) * 3000)));
        Config.log("report-end " + Codes.shortCode((String) r.get("hash")));
        for (Check c : checks) Config.log("result " + c.id + " " + c.verdict + " " + c.why);
    }

    // ------------------------------------------------------------ «تحليل» and the probes

    private void startAnalysis() {
        if (reply == null || !Boolean.TRUE.equals(reply.get("analyse"))) {
            analysisState = "done";
            return;
        }
        analysisState = "probing";
        final Map<String, Object> rep = report;
        new Thread(() -> {
            AndroidDevice dev = new AndroidDevice(runner, this);
            Map<String, Object> a = new Sender(this).analyse(rep, dev, round -> h.post(() -> {
                probeRound = round;
                if ("analysis".equals(screen)) showAnalysis();
            }), trail);
            h.post(() -> {
                analysis = a;
                analysisState = "done".equals(a.get("status")) ? "done" : "later";
                Config.log("analysis " + Json.write(a));
                if ("analysis".equals(screen) || "results".equals(screen)) refresh();
            });
        }, "doctor-analyse").start();
    }

    private void refresh() {
        if ("analysis".equals(screen)) showAnalysis();
        else if ("results".equals(screen)) showResults();
    }

    /** the tips to show: the local rules' and the server's, only ids we know, each once */
    private List<String> tips() {
        Set<String> t = new LinkedHashSet<>(Rules.localTips(checks, (String) report.get("home_cause"), runner.urtv(), Config.WIFI_REJOIN_APPROVED));
        for (Map<String, Object> src : new Map[] {reply, analysis}) {
            List<Object> l = src == null ? null : Json.arr(src.get("tips"));
            if (l != null) for (Object o : l) if (o instanceof String && Tips.ar((String) o) != null) t.add((String) o);
        }
        if (!Config.WIFI_REJOIN_APPROVED) t.remove("wifi_rejoin");
        return new ArrayList<>(t);
    }

    static String classOfTip(String tip) {
        switch (tip) {
            case "wifi_weak": case "captive": return "wifi";
            case "clock_auto": return "clock";
            case "storage": case "lite_on": case "restart": return "speed";
            case "update": return "apps";
            case "remote_pair": return "remote";
            case "usb_fat32": case "usb_port": return "usb";
            case "wifi_rejoin": return "home";
            default: return null;
        }
    }

    private Map<String, String> fixes() {
        Map<String, String> f = new TreeMap<>();
        Map<String, Object> m = reply == null ? null : Json.obj(reply.get("fixes"));
        if (m != null) for (Map.Entry<String, Object> e : m.entrySet()) if (e.getValue() instanceof String) f.put(e.getKey(), (String) e.getValue());
        return f;
    }

    /** mockup 07 */
    private void showAnalysis() {
        clear("analysis");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("تحليل", 56, Ui.FG, true));
        Map<String, String> st = Classes.statuses(checks, fixes());
        int problems = 0;
        for (String s : st.values()) if (Classes.PROBLEM.equals(s)) problems++;
        String overall = problems == 0 ? "تلفزيونك تمام، ما لقينا مشكلة." : problems == 1 ? "لقينا مشكلة وحدة." : "لقينا " + Digits.of(problems) + " مشاكل.";
        col.addView(ui.text(overall, 34, problems == 0 ? Ui.OK : Ui.WARN, true));
        String state;
        if ("probing".equals(analysisState)) state = "نفحص أكثر…" + (probeRound > 0 ? " (" + Digits.of(probeRound) + " من " + Digits.of(3) + ")" : "");
        else if ("later".equals(analysisState)) state = "التحليل يوصل بعدين، افتح النتيجة مرة ثانية.";
        else if (analysis != null && "unknown".equals(analysis.get("cause"))) state = "ما نعرف السبب للحين، وصلنا تقريرك.";
        else state = sent ? "خلص التحليل." : "هذا تحليل التلفزيون نفسه، بدون إرسال.";
        TextView s = ui.text(state, 28, Ui.DIM, false);
        s.setPadding(0, ui.px(12), 0, ui.px(28));
        col.addView(s);
        List<String> tips = tips();
        if (!tips.isEmpty()) col.addView(ui.text("الحل المقترح", 30, Ui.OK, true));
        for (String t : tips) {
            TextView tv = ui.text(Tips.ar(t), 30, Ui.FG, false);
            tv.setPadding(0, ui.px(12), 0, 0);
            col.addView(tv);
        }
        TextView back = ui.button("رجوع", v -> showResults());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(420), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(back, bp);
        back.requestFocus();
    }

    // ------------------------------------------------------------ results (mockup 03) and HOME (mockup 08)

    private void showResults() {
        clear("results");
        Map<String, String> fixes = fixes();
        Map<String, String> st = Classes.statuses(checks, fixes);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        pp.setMargins(ui.px(100), ui.px(60), ui.px(80), ui.px(40));
        root.addView(page, pp);

        LinearLayout main = ui.column();
        page.addView(main, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        main.addView(ui.text("نتيجة الفحص", 56, Ui.FG, true));
        int bad = 0, fixed = 0, ok = 0;
        for (String s : st.values()) {
            if (Classes.PROBLEM.equals(s)) bad++;
            else if (Classes.FIXED.equals(s)) fixed++;
            else if (Classes.OK.equals(s)) ok++;
        }
        LinearLayout counts = new LinearLayout(this);
        counts.setOrientation(LinearLayout.HORIZONTAL);
        counts.setPadding(0, ui.px(10), 0, ui.px(14));
        if (bad > 0) addCount(counts, Digits.of(bad) + " " + (sent ? "فيها مشكلة ووصلنا تقريرك" : "فيها مشكلة"), Ui.BAD);
        if (fixed > 0) addCount(counts, Digits.of(fixed) + " انحلّت بتحديث", Ui.WARN);
        addCount(counts, Digits.of(ok) + " تمام", Ui.OK);
        main.addView(counts);
        if (recheckLine != null) main.addView(ui.text(recheckLine, 26, Ui.OK, false));
        if (compareLine != null) main.addView(ui.text(compareLine, 26, Ui.DIM, false));

        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setPadding(ui.px(14), ui.px(14), ui.px(14), ui.px(14));
        LinearLayout rows = ui.column();
        sv.addView(rows);
        main.addView(sv, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        List<String> tips = tips();
        View first = null;
        for (Map.Entry<String, String> e : st.entrySet()) {
            String cls = e.getKey(), s = e.getValue();
            int color = Classes.OK.equals(s) ? Ui.OK : Classes.PROBLEM.equals(s) ? Ui.BAD : Classes.FIXED.equals(s) ? Ui.WARN : Ui.GREY;
            String under = null;
            for (String t : tips) if (cls.equals(classOfTip(t))) under = "الحل المقترح: " + Tips.ar(t);
            final String fc = cls;
            View row = ui.row(Classes.ar(cls), Classes.words(s, sent, fixes.get(cls)), color, under, v -> {
                if ("home".equals(fc)) showHome();
                else showAnalysis();
            });
            rows.addView(row, ui.lp(Ui.MATCH, Ui.WRAP, 12));
            if (first == null) first = row;
        }

        LinearLayout side = ui.column();
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.px(520), Ui.MATCH);
        sp.setMarginStart(ui.px(60));
        sp.topMargin = ui.px(190);
        page.addView(side, sp);
        side.addView(ui.button("تحليل", v -> showAnalysis()), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        side.addView(ui.button("افحص مرة ثانية", v -> startRun(quick)), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        side.addView(ui.button("رجوع", v -> showStart()), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        String code = Codes.shortCode((String) report.get("hash"));
        side.addView(ui.text((sent ? "أرسلنا التقرير، رقمه " : "رقم التقرير ") + code, 24, Ui.FAINT, false));
        if (!sent && Boolean.TRUE.equals(Config.sendConsent(this))) {
            side.addView(ui.button("أرسل بالجوال", v -> showPhone()), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        }
        if (first != null) first.requestFocus();
    }

    private void addCount(LinearLayout l, String s, int color) {
        TextView t = ui.text(s, 28, color, false);
        t.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        p.setMarginEnd(ui.px(40));
        l.addView(t, p);
    }

    private void showHome() {
        clear("home");
        LinearLayout col = page(100, 100);
        col.addView(ui.text("زر الرئيسية", 56, Ui.FG, true));
        String cause = (String) report.get("home_cause");
        String words;
        int color;
        if ("ok".equals(cause)) {
            words = "الرئيسية تمام";
            color = Ui.OK;
        } else if ("not_installed".equals(cause)) {
            words = "UrTV مو مثبّت، فما فيه شي نفحصه هنا";
            color = Ui.GREY;
        } else {
            words = sent ? "زر الرئيسية ما يفتح تلفزيونك، ووصلنا تقريرك" : "زر الرئيسية ما يفتح تلفزيونك";
            color = Ui.BAD;
        }
        TextView t = ui.text(words, 36, color, true);
        t.setPadding(0, ui.px(20), 0, ui.px(20));
        col.addView(t);
        String fix = fixes().get("home");
        if (fix != null) col.addView(ui.text(Classes.words(Classes.FIXED, sent, fix), 30, Ui.WARN, false));
        for (String tip : tips()) {
            if (!"home".equals(classOfTip(tip))) continue;
            col.addView(ui.text("الحل المقترح", 30, Ui.OK, true));
            col.addView(ui.text(Tips.ar(tip), 30, Ui.FG, false));
        }
        TextView back = ui.button("رجوع", v -> showResults());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(420), Ui.WRAP);
        bp.topMargin = ui.px(40);
        col.addView(back, bp);
        back.requestFocus();
    }

    // ------------------------------------------------------------ sent (mockup 05) and by phone (mockup 06)

    /** «رمز التقرير»: big, Latin, spaced, to quote on the phone */
    private void showSent() {
        clear("sent");
        LinearLayout col = page(100, 100);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(ui.text("وصل التقرير، شكرًا", 56, Ui.FG, true));
        TextView sub = ui.text("إذا كلّمتنا، قل لنا هذا الرمز:", 30, Ui.DIM, false);
        sub.setPadding(0, ui.px(30), 0, ui.px(10));
        col.addView(sub);
        col.addView(ui.text("رمز التقرير", 30, Ui.DIM, true));
        String code = Codes.shortCode((String) report.get("hash"));
        TextView big = ui.text(code.replace("-", " - "), 120, Ui.FG, true);
        big.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
        big.setTextDirection(View.TEXT_DIRECTION_LTR);
        big.setLetterSpacing(0.08f);
        big.setPadding(0, ui.px(10), 0, ui.px(40));
        col.addView(big);
        TextView go = ui.button("شوف النتيجة", v -> showResults());
        col.addView(go, new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP));
        go.requestFocus();
    }

    private void showPhone() {
        clear("phone");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        pp.setMargins(ui.px(100), ui.px(70), ui.px(100), ui.px(50));
        root.addView(page, pp);
        LinearLayout col = ui.column();
        page.addView(col, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        col.addView(ui.text("ما قدرنا نرسل التقرير", 52, Ui.FG, true));
        col.addView(ui.text("الإنترنت ما وصلنا. صوّر الرمز بالجوال واضغط «أرسل»، أو جرّب مرة ثانية.", 28, Ui.DIM, false));
        String code = Codes.shortCode((String) report.get("hash"));
        TextView c = ui.text("رمز التقرير " + code, 34, Ui.FG, true);
        c.setPadding(0, ui.px(24), 0, ui.px(24));
        col.addView(c);
        LinearLayout b = ui.column();
        col.addView(b, new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP));
        TextView retry = ui.button("حاول مرة ثانية", v -> proceed(true));
        b.addView(retry, ui.lp(Ui.MATCH, Ui.WRAP, 16));
        b.addView(ui.button("شوف النتيجة", v -> showResults()), ui.lp(Ui.MATCH, Ui.WRAP, 16));
        String link = Share.link(report);
        if (link != null) {
            QrView q = new QrView(this, link);
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(ui.px(860), ui.px(860));
            qp.setMarginStart(ui.px(60));
            page.addView(q, qp);
        }
        retry.requestFocus();
    }

    // ------------------------------------------------------------ probes that need the person

    private volatile BlockingQueue<KeyEvent> probeKeys;
    private TextView probeLine;

    @Override
    public Map<String, Object> askKey(String key, long timeoutMs) {
        final String ar;
        switch (key) {
            case "up": ar = "اضغط السهم اللي فوق"; break;
            case "down": ar = "اضغط السهم اللي تحت"; break;
            case "left": ar = "اضغط السهم اليسار"; break;
            case "right": ar = "اضغط السهم اليمين"; break;
            case "ok": ar = "اضغط موافق"; break;
            default: ar = "اضغط رجوع";
        }
        BlockingQueue<KeyEvent> q = new ArrayBlockingQueue<>(8);
        h.post(() -> {
            if (probeLine == null || probeLine.getParent() == null) {
                probeLine = ui.text("", 44, Ui.WARN, true);
                FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                p.bottomMargin = ui.px(60);
                probeLine.setBackground(Ui.round(0xEE1A1410, ui.px(20)));
                probeLine.setPadding(ui.px(40), ui.px(20), ui.px(40), ui.px(20));
                root.addView(probeLine, p);
            }
            probeLine.setText("نفحص أكثر… " + ar);
        });
        probeKeys = q;
        Map<String, Object> m = new TreeMap<>();
        int want = keyCode(key);
        long end = SystemClock.uptimeMillis() + timeoutMs;
        String pressed = "missing";
        Long lat = null;
        try {
            while (SystemClock.uptimeMillis() < end) {
                KeyEvent e = q.poll(end - SystemClock.uptimeMillis(), TimeUnit.MILLISECONDS);
                if (e == null) break;
                if (e.getKeyCode() == want) {
                    pressed = "got";
                    lat = Math.max(0, SystemClock.uptimeMillis() - e.getEventTime());
                    break;
                }
            }
        } catch (InterruptedException ignored) { }
        probeKeys = null;
        h.post(() -> {
            if (probeLine != null) root.removeView(probeLine);
        });
        m.put("pressed", pressed);
        m.put("latency_ms", lat);
        return m;
    }

    static int keyCode(String key) {
        switch (key) {
            case "up": return KeyEvent.KEYCODE_DPAD_UP;
            case "down": return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left": return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right": return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok": return KeyEvent.KEYCODE_DPAD_CENTER;
            default: return KeyEvent.KEYCODE_BACK;
        }
    }

    @Override
    public Map<String, Object> startOurs(String pkg) {
        Map<String, Object> m = new TreeMap<>();
        Intent i = AndroidDevice.launchOf(getPackageManager(), pkg);
        if (i == null) {
            m.put("started", false);
            m.put("ms", null);
            return m;
        }
        long t0;
        synchronized (stopLock) {
            stoppedAt = 0;
            t0 = SystemClock.uptimeMillis();
            final Intent fi = i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            h.post(() -> {
                try { startActivity(fi); } catch (RuntimeException ignored) { }
            });
            try {
                long end = t0 + 15_000;
                while (stoppedAt == 0 && SystemClock.uptimeMillis() < end) stopLock.wait(end - SystemClock.uptimeMillis());
            } catch (InterruptedException ignored) { }
        }
        m.put("started", stoppedAt > 0);
        m.put("ms", stoppedAt > 0 ? stoppedAt - t0 : null);
        // come back to the doctor; Android may refuse a start from the background, then the person returns by hand
        h.postDelayed(() -> {
            try { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); } catch (RuntimeException ignored) { }
        }, 1500);
        return m;
    }

    // ------------------------------------------------------------ keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        BlockingQueue<KeyEvent> q = probeKeys;
        if (q != null) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) q.offer(e);
            return true;
        }
        if ("keys".equals(screen) && keys != null) return onKeyTest(e);
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            switch (screen) {
                case "results": showStart(); return true;
                case "analysis": case "home": case "sent": case "phone": if (report != null) { showResults(); return true; } break;
                case "privacy": showStart(); return true;
                case "running": case "finishing": case "sending": case "usb": return true;
                default: break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

}
