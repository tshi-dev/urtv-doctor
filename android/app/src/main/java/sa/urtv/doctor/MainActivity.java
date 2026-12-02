package sa.urtv.doctor;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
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
import sa.urtv.doctor.core.Digits;
import sa.urtv.doctor.core.Fixes;
import sa.urtv.doctor.core.Hints;
import sa.urtv.doctor.core.Json;
import sa.urtv.doctor.core.Report;
import sa.urtv.doctor.core.Rules;
import sa.urtv.doctor.core.Tips;

/**
 * «فحص تلفزيونك». The person's path: start → (the checks, the key test) → result → send (asked once).
 * adb (optimize/dock.sh doctor, the CI): am start -n sa.urtv.doctor/.MainActivity --ez auto true --ez send false
 *   [--ez quick true] [--ez keys true]; the results go to logcat under UrTVDoctor. Debug builds also take --es demo <screen>
 *   (Demo.java), for the screenshots the UI review reads.
 */
public class MainActivity extends Activity implements Runner.Host, AndroidDevice.Interact {
    private Ui ui;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private String screen = "";

    private boolean auto, quick, keysInAuto;
    private Boolean sendExtra;

    Runner runner;
    private KeyTest keys;
    List<Check> checks;
    Map<String, Object> report, reply, analysis;
    String sendState = "none";   // none, sending, sent, failed
    String analysisState = "none";   // none, probing, done, later
    /** how long the person waits for «الحل لتلفزيونك» before the generic tips stand alone (the owner's 20 s) */
    static final long ANALYSIS_WAIT_MS = sa.urtv.doctor.probe.Probes.BUDGET_MS;
    private int analysisRun;
    private int probeRound;
    String recheckLine;
    private final List<Object> trail = new ArrayList<>();

    private TextView progressLine, keyPrompt, keyTimer;
    private View progressFill;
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
        String demo = BuildConfig.DEBUG ? getIntent().getStringExtra("demo") : null;
        if (demo != null) Demo.show(this, demo);
        else if (auto) startRun(quick);
        else showStart();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        boolean was = auto;
        readExtras(i);
        String demo = BuildConfig.DEBUG ? i.getStringExtra("demo") : null;
        if (demo != null) Demo.show(this, demo);
        else if (auto && !was && !running) startRun(quick);
    }

    private void readExtras(Intent i) {
        auto = i.getBooleanExtra("auto", false);
        quick = i.getBooleanExtra("quick", false);
        keysInAuto = i.getBooleanExtra("keys", false);
        sendExtra = i.hasExtra("send") ? i.getBooleanExtra("send", false) : null;
        // a debug build's test of the check after a restart (the emulator CI): armed without a report, looks only logged
        if (BuildConfig.DEBUG && i.getBooleanExtra("after_leftover", false)) Config.afterLeftover1009(this);
        if (BuildConfig.DEBUG && i.getStringExtra("after_test") != null) Config.armAfterTest(this, i.getStringExtra("after_test"), i.getBooleanExtra("after_job_only", false));
        if (auto) wakeScreen();
    }

    /** an unattended run (adb) on a sleeping TV: turn the screen on first, so the app runs in front and the network wakes too */
    @SuppressWarnings("deprecation")
    private void wakeScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setTurnScreenOn(true);
            setShowWhenLocked(true);
        }
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            | android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
            | android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Config.log("wake screen");
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        homeLeft();
    }

    private void homeLeft() {
        if ("keys".equals(screen) && keys != null && "home".equals(keys.stepName()) && !keys.k2Phase) {
            keys.left();   // the system took Home and our screen went away
            Config.log("key home left");
        }
    }

    private final Object stopLock = new Object();
    private long stoppedAt;

    @Override
    protected void onStop() {
        super.onStop();
        homeLeft();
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

    void clear(String name) {
        screen = name;
        root.removeAllViews();
    }

    /** one column of a simple screen, scrolling when the TV's large text needs it; the buttons go in `buttons` */
    LinearLayout page() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        p.setMargins(ui.px(110), ui.px(80), ui.px(110), ui.px(50));
        root.addView(sv, p);
        LinearLayout col = ui.column();
        sv.addView(col);
        return col;
    }

    LinearLayout buttons(LinearLayout col) {
        LinearLayout b = ui.column();
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ui.px(600), Ui.WRAP);
        bp.topMargin = ui.px(44);
        col.addView(b, bp);
        return b;
    }

    TextView add(LinearLayout buttons, TextView button) {
        buttons.addView(button, ui.lp(Ui.MATCH, Ui.WRAP, 14));
        return button;
    }

    // ------------------------------------------------------------ start (mockup 01)

    void showStart() {
        clear("start");
        LinearLayout col = page();
        col.addView(ui.title("فحص تلفزيونك"));
        col.addView(ui.line("شكرًا إنك تساعدنا نحسّن تلفزيونك."));
        col.addView(ui.line("ياخذ دقيقة، وما نغيّر شي في التلفزيون."));
        if (android.os.Build.VERSION.SDK_INT < 26) col.addView(ui.line("تلفزيونك أقدم من اللي يحتاجه UrTV، بس نقدر نفحصه."));
        LinearLayout b = buttons(col);
        TextView go = add(b, ui.button("ابدأ الفحص", true, v -> startRun(false)));
        add(b, ui.button("فحص سريع، نص دقيقة", false, v -> startRun(true)));
        if (Config.get(this, "last_report") != null) add(b, ui.button("آخر نتيجة", false, v -> showLast()));
        add(b, ui.button("الخصوصية", false, v -> showPrivacy()));
        go.requestFocus();
    }

    /** the full list of what goes and what never goes, and the send setting */
    void showPrivacy() {
        clear("privacy");
        LinearLayout col = page();
        col.addView(ui.title("الخصوصية"));
        String[] lines = {
            "الفحص يقرأ بس: ما يغيّر إعداد، ولا يطفّي تطبيق، ولا يثبّت شي.",
            "يروح: نوع التلفزيون، نسخة نظامه، نسخ تطبيقاتنا، ونتيجة كل فحص بالأرقام.",
            "ما يروح أبد: اسم الواي فاي، العناوين، الرقم التسلسلي، حساباتك، موقعك، أو أي شي تكتبه.",
            "يقرأ التقرير برنامج عند شركة نتعامل معها عشان نلقى السبب أسرع.",
            "إذا وافقت: بعد أول إعادة تشغيل نشوف مرتين أي شاشة رئيسية طلعت، ونرسلها بس.",
            "التفاصيل: github.com/tshi-dev/urtv-doctor",
        };
        for (String l : lines) col.addView(ui.line(l));
        LinearLayout toggle = sendRow();
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ui.px(900), Ui.WRAP);
        tp.topMargin = ui.px(36);
        col.addView(toggle, tp);
        if (new Reader(this).installed("sa.urtv.home")) {
            LinearLayout after = afterRow(Boolean.TRUE.equals(Config.afterConsent(this)), v -> {
                Config.afterConsent(this, !Boolean.TRUE.equals(Config.afterConsent(this)));
                showPrivacy();
                View again = root.findViewWithTag("after-row");
                if (again != null) again.requestFocus();
            });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ui.px(900), Ui.WRAP);
            ap.topMargin = ui.px(14);
            col.addView(after, ap);
        }
        LinearLayout b = buttons(col);
        TextView done = add(b, ui.button("تم", true, v -> showStart()));
        done.requestFocus();
    }

    /** «إرسال التقرير» as an on/off row, as in UrTV's settings: its name, then «مفعّل» in green or «متوقف» */
    private LinearLayout sendRow() {
        boolean on = Boolean.TRUE.equals(Config.sendConsent(this));
        final LinearLayout r = ui.readRow("إرسال التقرير", on ? "مفعّل" : "متوقف", on ? Ui.OK : Ui.GREY, null);
        r.setOnClickListener(v -> {
            Config.sendConsent(this, !Boolean.TRUE.equals(Config.sendConsent(this)));
            showPrivacy();
            View again = root.findViewWithTag("send-row");
            if (again != null) again.requestFocus();
        });
        r.setTag("send-row");
        return r;
    }

    // ------------------------------------------------------------ the automatic checks

    private void startRun(boolean q) {
        if (running) return;
        running = true;
        quick = q;
        keys = null;
        report = reply = analysis = null;
        sendState = "none";
        analysisState = "none";
        recheckLine = null;
        trail.clear();
        showRunning(q);
        runner = new Runner(this, this, q);
        Config.log("run start quick=" + q);
        // the screen stays on while the checks and the key test run (an unattended run must not sleep half way)
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            try {
                runner.runAuto();
            } catch (RuntimeException e) {
                Config.log("run error " + e.getClass().getSimpleName());
            }
            h.post(() -> {
                if (!q && (!auto || keysInAuto)) showKeys();
                else finishRun(null);
            });
        }, "doctor-run").start();
    }

    void showRunning(boolean q) {
        clear("running");
        LinearLayout col = page();
        col.addView(ui.title("نفحص تلفزيونك…"));
        progressLine = ui.text("", 30, Ui.GOLD, false);
        progressLine.setPadding(0, ui.px(24), 0, ui.px(16));
        col.addView(progressLine);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(Ui.ROW, ui.px(4)));
        progressFill = new View(this);
        progressFill.setBackground(Ui.round(Ui.GOLD, ui.px(4)));
        track.addView(progressFill, new FrameLayout.LayoutParams(0, Ui.MATCH, Gravity.START));
        col.addView(track, new LinearLayout.LayoutParams(ui.px(900), ui.px(8)));
        workArea = new FrameLayout(this);
        col.addView(workArea, new LinearLayout.LayoutParams(Ui.MATCH, ui.px(320)));
    }

    @Override
    public void progress(String line, int done, int total) {
        h.post(() -> {
            if (progressLine != null && "running".equals(screen)) {
                progressLine.setText(line.isEmpty() ? "خلصنا" : line + "…");
                if (progressFill != null) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
                    lp.width = ui.px(900) * Math.min(total, done + 1) / Math.max(1, total);
                    progressFill.setLayoutParams(lp);
                }
            }
        });
    }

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

    void showKeys() {
        clear("keys");
        keys = new KeyTest();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        pp.setMargins(ui.px(110), ui.px(80), ui.px(90), ui.px(40));
        root.addView(page, pp);
        LinearLayout col = ui.column();
        page.addView(col, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        col.addView(ui.title("أزرار الريموت"));
        col.addView(ui.line("اضغط الزر اللي نطلبه، ونقول لك إذا وصل."));
        keyPrompt = ui.text("", 56, Ui.FG, true);
        keyPrompt.setPadding(0, ui.px(36), 0, ui.px(8));
        col.addView(keyPrompt);
        keyTimer = ui.text("", 30, Ui.GOLD, false);
        col.addView(keyTimer);
        col.addView(ui.line("ما عندك هذا الزر، أو ما يشتغل؟ اضغط رجوع ونكمّل."));
        ScrollView sv = new ScrollView(this);
        keyGrid = ui.column();
        sv.addView(keyGrid);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, Ui.MATCH, 1);
        gp.setMarginStart(ui.px(60));
        page.addView(sv, gp);
        renderKeys();
        h.postDelayed(keyTick, 250);
        Config.log("keys start");
    }

    void renderKeys() {
        if (keys == null || keyPrompt == null) return;
        keyPrompt.setText(keys.prompt());
        keyTimer.setText(keys.k2Phase ? Digits.of(keys.k2Count + " من " + KeyTest.K2_PRESSES)
            : "ننتظر… باقي " + Digits.of(String.valueOf((keys.remainingMs() + 999) / 1000)) + " ثواني");
        keyGrid.removeAllViews();
        if (keys.k2Phase) {
            LinearLayout tiles = new LinearLayout(this);
            tiles.setOrientation(LinearLayout.HORIZONTAL);
            tiles.setPadding(ui.px(20), ui.px(20), ui.px(20), ui.px(20));
            tiles.setClipToPadding(false);
            for (int i = 0; i < 4; i++) {
                View t = new View(this);
                ui.tile(t, i == (keys.k2Count % 2 == 0 ? 1 : 2));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.px(124), 1);
                p.setMarginEnd(ui.px(22));
                tiles.addView(t, p);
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
                keyGrid.addView(line, ui.lp(Ui.MATCH, Ui.WRAP, 8));
            }
            String st = e.getValue();
            boolean current = i == keys.step;
            // «missing» is a step nobody pressed (Doctor 1010: no problem, said as skipped); «lost» is pressed and never arrived
            int color = "got".equals(st) || "left".equals(st) ? Ui.OK : "lost".equals(st) ? Ui.BAD : current ? Ui.GOLD : Ui.GREY;
            String words = "got".equals(st) || "left".equals(st) ? "وصل" : "lost".equals(st) ? "ما وصل" : "skipped".equals(st) || "missing".equals(st) ? "تخطّينا" : "";
            LinearLayout row = ui.row(KeyTest.NAMES_AR[i], words, color, null);
            row.setPadding(ui.px(24), ui.px(8), ui.px(24), ui.px(8));
            if (current) {
                row.setBackground(Ui.round(Ui.FOCUS, ui.px(Ui.RADIUS)));
                ((TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0)).setTextColor(Ui.ON_FOCUS);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.WRAP, 1);
            p.setMarginEnd(ui.px(14));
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
        if (keys.onKey(e)) {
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
        finishRun(keys.result());
    }

    // ------------------------------------------------------------ the result, then sending

    private void finishRun(KeyTest.Result kr) {
        clear("finishing");
        LinearLayout col = page();
        col.addView(ui.title("نجهّز النتيجة…"));
        new Thread(() -> {
            try {
                checks = runner.finish(kr, null);   // the USB drive is not asked in the person's path (U1 SKIP)
            } catch (RuntimeException e) {
                Config.log("done error " + e.getClass().getSimpleName());
                throw e;
            }
            h.post(this::resultReady);
        }, "doctor-finish").start();
    }

    private void resultReady() {
        running = false;
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Boolean consent = Config.sendConsent(this);
        boolean send = auto ? Boolean.TRUE.equals(sendExtra) : Boolean.TRUE.equals(consent);
        build(send);
        Map<String, String> now = Classes.statuses(checks, null);
        recheckLine = recheckWords(now);
        Config.put(this, "last_statuses", Json.write(new TreeMap<String, Object>(now)));
        Config.put(this, "last_versions", versions());
        showResults();
        if (send) send(false);
        // always the last line of a run, for adb and the CI: the classes' statuses in machine words
        Config.log("done " + Json.write(new TreeMap<String, Object>(now)));
    }

    private void build(boolean send) {
        // Doctor 1010: the check after a restart only where UrTV is installed (null: not asked), and this TV's report from before
        // UrTV, when there is one, so the server can put the same TV's before and after side by side
        Boolean after = runner.urtv() ? Boolean.TRUE.equals(Config.afterConsent(this)) : null;
        report = runner.report(this, send, Config.cityConsent(this), after, Config.baseCode(this));
        logReport(report);
        Config.put(this, "last_report", Json.write(report));
        Config.put(this, "last_code", Codes.shortCode((String) report.get("hash")));
    }

    /** sends the report; firstTime: the person just said yes, so the «وصل التقرير» screen follows */
    private void send(boolean firstTime) {
        sendState = "sending";
        if (firstTime) {
            clear("sending");
            page().addView(ui.title("نرسل التقرير…"));
        }
        final Map<String, Object> rep = report;
        new Thread(() -> {
            Map<String, Object> a = new Sender(this).report(rep);
            h.post(() -> {
                reply = a;
                sendState = a != null ? "sent" : "failed";
                Config.put(this, "last_sent", a != null ? "yes" : "no");
                Config.log("sent " + (a != null) + (a == null ? "" : " " + Json.write(a)));
                if (a != null) afterSent(rep, a);
                if (firstTime) {
                    if (a != null) showSent();
                    else showPhone();
                } else if ("results".equals(screen)) showResults();
                if (a != null) startAnalysis();
            });
        }, "doctor-send").start();
    }

    /** Doctor 1010: what a sent report starts: the baseline before UrTV, its use once, and the check after a restart */
    private void afterSent(Map<String, Object> rep, Map<String, Object> a) {
        String code = a.get("code") instanceof String ? (String) a.get("code") : Codes.shortCode((String) rep.get("hash"));
        boolean installed = Boolean.TRUE.equals(Json.obj(rep.get("urtv")).get("installed"));
        if (!installed) Config.baseCode(this, code);
        else if (rep.get("previous_code") != null) Config.baseCode(this, null);
        Map<String, Object> consent = Json.obj(rep.get("consent"));
        boolean home = runner.r.installed("sa.urtv.home");
        Object after = consent.get("after_restart");
        // the effective toggle at send time, whatever build wrote it; every outcome logged (1010c: the tester's TCL saw nothing)
        if (installed && home && Boolean.TRUE.equals(after)) Config.armAfter(this, code);
        else Config.log("after not armed: urtv " + installed + " home " + home + " after_restart " + after + " toggle " + Config.afterConsent(this));
    }

    /** «تم» or Back on the result: the consent question once, else done */
    private void doneWithResult() {
        if (!auto && Config.sendConsent(this) == null) showConsent();
        else finish();
    }

    /** mockup 04: one question, two buttons */
    static final String[] CONSENT_LINES = {
        "يروح: نوع التلفزيون ونتيجة الفحص.",
        "ما يروح أبد: اسم الواي فاي، حساباتك،",
        "موقعك، أو أي شي تكتبه.",
        "يقرأه برنامج عند شركة نتعامل معها",
        "عشان نلقى السبب أسرع.",
    };

    /** Doctor 1010: the one extra line, on by default, shown only where UrTV is installed */
    static final String AFTER_LINE = "ونشيك مرتين بعد أول إعادة تشغيل";
    private boolean afterChoice = true, afterRefocus;

    private LinearLayout afterRow(boolean on, View.OnClickListener click) {
        LinearLayout r = ui.readRow(AFTER_LINE, on ? "مفعّل" : "متوقف", on ? Ui.OK : Ui.GREY, null);
        r.setOnClickListener(click);
        r.setTag("after-row");
        return r;
    }

    void showConsent() {
        clear("consent");
        LinearLayout col = page();
        col.addView(ui.title("نرسل تقرير الفحص؟"));
        // at most 8 words a line
        for (String l : CONSENT_LINES) col.addView(ui.line(l));
        boolean refocus = afterRefocus;
        afterRefocus = false;
        View afterView = null;
        if (runner != null && runner.urtv()) {
            // a press turns it over and draws the screen again, as the send row does in «الخصوصية»
            afterView = afterRow(afterChoice, v -> {
                afterChoice = !afterChoice;
                afterRefocus = true;
                showConsent();
            });
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ui.px(900), Ui.WRAP);
            ap.topMargin = ui.px(24);
            col.addView(afterView, ap);
        }
        LinearLayout b = buttons(col);
        // the default is «لا ترسل»: sending is the person's own choice, never what a stray OK press does
        TextView no = add(b, ui.button("لا ترسل", true, v -> {
            Config.sendConsent(this, false);
            finish();
        }));
        add(b, ui.button("إرسال", false, v -> {
            Config.sendConsent(this, true);
            if (runner != null && runner.urtv()) Config.afterConsent(this, afterChoice);
            build(true);   // the report now says the person agreed
            send(true);
        }));
        if (refocus && afterView != null) afterView.requestFocus();
        else no.requestFocus();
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

    private void logReport(Map<String, Object> r) {
        String s = Json.write(r);
        int n = (s.length() + 2999) / 3000;
        Config.log("report-begin " + n + " " + r.get("hash"));
        for (int i = 0; i < n; i++) Config.log("report-part " + i + " " + s.substring(i * 3000, Math.min(s.length(), (i + 1) * 3000)));
        // this build's own code, labelled: a report built again after «إرسال» has a new hash, and the code that counts is the
        // server's (in the «sent» line, the same as the screen's)
        Config.log("report-end " + Codes.shortCode((String) r.get("hash")) + " local send=" + Json.obj(r.get("consent")).get("send"));
        for (Check c : checks) Config.log("result " + c.id + " " + c.verdict + " " + c.why);
    }

    /** «آخر نتيجة»: the last report as it was kept, with the answer the server decided later */
    private void showLast() {
        try {
            report = Json.obj(Json.parse(Config.get(this, "last_report")));
            checks = Report.checksOf(report);
        } catch (RuntimeException e) {
            showStart();
            return;
        }
        runner = new Runner(this, this, false);
        reply = null;
        analysis = null;
        recheckLine = null;
        boolean wasSent = "yes".equals(Config.get(this, "last_sent"));
        sendState = wasSent ? "sent" : "none";
        analysisState = "none";
        showResults();
        if (wasSent) {
            final String install = (String) report.get("install"), hash = (String) report.get("hash");
            new Thread(() -> {
                Map<String, Object> a = new Sender(this).analysisLater(install, hash);
                h.post(() -> {
                    if (a != null && "done".equals(a.get("status"))) {
                        analysis = a;
                        analysisState = "done";
                        if ("results".equals(screen)) showResults();
                    }
                });
            }, "doctor-last").start();
        }
    }

    // ------------------------------------------------------------ the probes (the server's investigation)

    private void startAnalysis() {
        if (reply == null || !Boolean.TRUE.equals(reply.get("analyse"))) return;
        analysisState = "probing";
        final int run = ++analysisRun;
        if ("results".equals(screen)) showResults();
        h.postDelayed(() -> {
            if (run != analysisRun || !"probing".equals(analysisState)) return;
            analysisRun++;   // a late answer is not shown in this run (it waits for «آخر نتيجة»)
            analysisState = "later";
            Config.log("analysis wait over");
            if ("results".equals(screen)) showResults();
        }, ANALYSIS_WAIT_MS);
        final Map<String, Object> rep = report;
        new Thread(() -> {
            AndroidDevice dev = new AndroidDevice(runner, this);
            Map<String, Object> a = new Sender(this).analyse(rep, dev, round -> h.post(() -> {
                probeRound = round;
                if ("results".equals(screen)) showResults();
            }), trail);
            h.post(() -> {
                Config.log("analysis " + Json.write(a));
                if (run != analysisRun) return;
                analysis = a;
                analysisState = "done".equals(a.get("status")) ? "done" : "later";
                if ("results".equals(screen)) showResults();
            });
        }, "doctor-analyse").start();
    }

    /** the generic tips under the rows: the local rules' and the server rules', only ids we know, each once */
    List<String> tips() {
        Set<String> t = new LinkedHashSet<>(Rules.localTips(checks, (String) report.get("home_cause"), runner.urtv(), Config.WIFI_REJOIN_APPROVED));
        for (Map<String, Object> src : new Map[] {reply}) {
            List<Object> l = src == null ? null : Json.arr(src.get("tips"));
            if (l != null) for (Object o : l) if (o instanceof String && Tips.ar((String) o) != null) t.add((String) o);
        }
        if (!Config.WIFI_REJOIN_APPROVED || !"wizard_owns_home".equals(report.get("home_cause"))) t.remove("wifi_rejoin");
        if (!Rules.wizardOffFits((String) report.get("home_cause"))) t.remove("wizard_off");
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
            case "wifi_rejoin": case "wizard_off": return "home";
            default: return null;
        }
    }

    /** a tip's one action on the TV: a screen of the TV's own settings that the person then uses; null: none */
    static String[] actionOf(String tip) {
        switch (tip) {
            case "wifi_weak": case "captive": case "wifi_rejoin": return new String[] {"افتح إعدادات الواي فاي", "android.settings.WIFI_SETTINGS"};
            case "clock_auto": return new String[] {"افتح إعدادات الوقت", "android.settings.DATE_SETTINGS"};
            case "storage": return new String[] {"افتح التطبيقات", "android.settings.MANAGE_APPLICATIONS_SETTINGS"};
            case "remote_pair": return new String[] {"افتح إعدادات الريموت", "android.settings.BLUETOOTH_SETTINGS"};
            default: return null;
        }
    }

    /** the only screens the doctor opens for the person: the TV's own settings pages above, never one that changes anything by itself */
    static final List<String> OPENS = java.util.Arrays.asList("android.settings.WIFI_SETTINGS", "android.settings.DATE_SETTINGS",
        "android.settings.MANAGE_APPLICATIONS_SETTINGS", "android.settings.BLUETOOTH_SETTINGS");

    private boolean openSettings(String action) {
        if (!OPENS.contains(action)) return false;
        Intent i = new Intent(action);
        if (getPackageManager().resolveActivity(i, 0) == null) return false;
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    Map<String, String> fixes() {
        Map<String, String> f = new TreeMap<>();
        Map<String, Object> m = reply == null ? null : Json.obj(reply.get("fixes"));
        if (m != null) for (Map.Entry<String, Object> e : m.entrySet()) if (e.getValue() instanceof String) f.put(e.getKey(), (String) e.getValue());
        return f;
    }

    /** the HOME row's reason, said before its step (the reviewer's point 7) */
    static final String WIZARD_WHY = "إعداد التلفزيون الأول ماسك الواي فاي، فيوقف زر الرئيسية.";

    // ------------------------------------------------------------ the result (mockups 03, 07 and 08 in one screen)

    void showResults() {
        clear("results");
        Map<String, String> fixes = fixes();
        Map<String, String> st = Classes.statuses(checks, fixes);
        List<String> tips = tips();

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        pp.setMargins(ui.px(110), ui.px(ui.compact ? 40 : 70), ui.px(90), ui.px(30));
        root.addView(page, pp);

        ScrollView sv = new ScrollView(this);
        LinearLayout main = ui.column();
        sv.addView(main);
        page.addView(sv, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        if (!ui.compact) main.addView(ui.title("نتيجة الفحص"));
        int problems = 0, ok = 0;
        for (String s : st.values()) {
            if (Classes.PROBLEM.equals(s) || Classes.FIXED.equals(s)) problems++;
            else if (Classes.OK.equals(s)) ok++;
        }
        TextView sum = ui.text(Classes.summary(problems), ui.compact ? 40 : 34, Ui.FG, true);
        sum.setPadding(0, ui.px(ui.compact ? 0 : 14), 0, 0);
        main.addView(sum);
        String state = stateLine();
        if (state != null) main.addView(ui.text(state, 28, "probing".equals(analysisState) ? Ui.GOLD : Ui.DIM, false));
        if (recheckLine != null) main.addView(ui.text(recheckLine, 28, Ui.OK, false));
        List<String> found = Fixes.pick(analysis, (String) report.get("home_cause"), Config.WIFI_REJOIN_APPROVED);
        View spacer = new View(this);
        main.addView(spacer, new LinearLayout.LayoutParams(1, ui.px(ui.compact ? 14 : 26)));

        String primaryTip = null;
        for (String f : found) if (primaryTip == null && actionOf(f) != null) primaryTip = f;
        for (Map.Entry<String, String> e : st.entrySet()) {
            String cls = e.getKey(), s = e.getValue();
            if (!Classes.PROBLEM.equals(s) && !Classes.FIXED.equals(s)) continue;
            // the row: why (one catalogue line, core/Hints), then what to do when the card does not already say it
            String why = Hints.forClass(checks, cls), todo = null;
            if ("home".equals(cls) && "wizard_owns_home".equals(report.get("home_cause"))) why = WIZARD_WHY;
            boolean onCard = false;
            for (String f : found) if (cls.equals(classOfTip(f))) onCard = true;
            if (Classes.FIXED.equals(s)) todo = Classes.FIXED_LINE;
            else if (!onCard) for (String t : tips) {
                if (!cls.equals(classOfTip(t))) continue;
                todo = Tips.arShort(t);
                if (primaryTip == null && actionOf(t) != null) primaryTip = t;
                break;
            }
            // said once: a tip that starts with the same words as the why replaces it
            if (why != null && todo != null && todo.startsWith(why)) why = null;
            String under = why == null ? todo : todo == null ? why : why + "\n" + todo;
            main.addView(ui.readRow(Classes.ar(cls), null, Ui.BAD, under), ui.lp(Ui.MATCH, Ui.WRAP, ui.compact ? 8 : 12));
        }
        int unknown = 0;
        for (String s : st.values()) if (Classes.UNKNOWN.equals(s)) unknown++;
        // what's wrong, then what to do, then the rest that is fine
        if (!found.isEmpty()) main.addView(fixCard(found), ui.lp(Ui.MATCH, Ui.WRAP, ui.compact ? 8 : 12));
        if (!Boolean.TRUE.equals(Json.obj(report.get("urtv")).get("installed"))) main.addView(installCard(), ui.lp(Ui.MATCH, Ui.WRAP, ui.compact ? 8 : 12));
        if (ok > 0) main.addView(ui.readRow(Classes.okLine(ok), null, Ui.OK, null), ui.lp(Ui.MATCH, Ui.WRAP, 12));
        if (unknown > 0) main.addView(ui.text(unknown == 1 ? "وشي واحد ما قدرنا نفحصه في هذا التلفزيون." : "و" + Digits.of(unknown) + " أشياء ما قدرنا نفحصها في هذا التلفزيون.", 26, Ui.FAINT, false));

        LinearLayout side = ui.column();
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP);
        sp.setMarginStart(ui.px(60));
        sp.topMargin = ui.px(ui.compact ? 90 : 150);
        page.addView(side, sp);
        TextView primary;
        final String[] act = primaryTip == null ? null : actionOf(primaryTip);
        if (act != null) primary = add(side, ui.button(act[0], true, v -> { if (!openSettings(act[1])) doneWithResult(); }));
        else primary = add(side, ui.button("تم", true, v -> doneWithResult()));
        add(side, ui.button("افحص مرة ثانية", false, v -> startRun(quick)));
        if (act != null) add(side, ui.button("تم", false, v -> doneWithResult()));
        if ("failed".equals(sendState)) add(side, ui.button("أرسل بالجوال", false, v -> showPhone()));
        primary.requestFocus();
    }

    /** «الحل لتلفزيونك»: the analysis's answer in the app's own catalogue words only (core/Fixes); never network text */
    private LinearLayout fixCard(List<String> fixes) {
        LinearLayout card = ui.column();
        card.setPadding(ui.px(32), ui.px(ui.compact ? 14 : 22), ui.px(32), ui.px(ui.compact ? 14 : 22));
        card.setBackground(Ui.round(Ui.ROW, ui.px(Ui.RADIUS)));
        card.addView(ui.text("الحل لتلفزيونك", 32, Ui.FG, true));
        // numbered only when there are two or more, so where one fix ends and the next begins is plain
        for (int i = 0; i < fixes.size(); i++) {
            List<String> lines = Fixes.lines(java.util.Collections.singletonList(fixes.get(i)));
            for (int j = 0; j < lines.size(); j++) {
                String line = (j == 0 && fixes.size() > 1 ? Digits.of(String.valueOf(i + 1)) + ". " : "") + lines.get(j);
                TextView t = ui.text(line, 28, Ui.FG, false);
                t.setPadding(0, ui.px(j == 0 && i > 0 ? 18 : 8), 0, 0);
                card.addView(t);
            }
        }
        // read-only words, not a control: focus goes from the card's button to the rows, never to a box with no focus look
        return card;
    }

    /** Doctor 1010: UrTV's Downloader code (typed in Latin digits, as the Downloader app's keyboard has them) */
    static final String DOWNLOADER_CODE = "9378345";
    static final String[] INSTALL_LINES = {
        "ثبّت تطبيق Downloader من المتجر",
        "افتحه واكتب الرمز " + DOWNLOADER_CODE,
        "ثبّت UrTV، وبعدها افحص مرة ثانية هنا",
    };

    /**
     * Without UrTV: how to install it, and that this run is kept, so the next run (with UrTV) carries this report's code and we see
     * the same TV before and after (previous_code)
     */
    private LinearLayout installCard() {
        LinearLayout card = ui.column();
        card.setPadding(ui.px(32), ui.px(ui.compact ? 14 : 22), ui.px(32), ui.px(ui.compact ? 14 : 22));
        card.setBackground(Ui.round(Ui.ROW, ui.px(Ui.RADIUS)));
        card.addView(ui.text("UrTV مو مثبّت، تبي تثبّته؟", 32, Ui.FG, true));
        for (int i = 0; i < INSTALL_LINES.length; i++) {
            TextView t = ui.text(Digits.of(String.valueOf(i + 1)) + ". " + INSTALL_LINES[i], 28, Ui.FG, false);
            t.setPadding(0, ui.px(8), 0, 0);
            card.addView(t);
        }
        TextView keep = ui.text("حفظنا هذا الفحص، ونقارنه بفحصك بعد UrTV.", 26, Ui.DIM, false);
        keep.setPadding(0, ui.px(12), 0, 0);
        card.addView(keep);
        return card;
    }

    /** the state said once, at the top */
    String stateLine() {
        if ("probing".equals(analysisState)) return "نفحص أكثر…";
        if ("sending".equals(sendState)) return "نرسل التقرير…";
        if ("failed".equals(sendState)) return "ما قدرنا نرسل التقرير.";
        if ("sent".equals(sendState)) {
            return "وصلنا تقريرك.";
        }
        return null;
    }

    // ------------------------------------------------------------ sent (mockup 05) and by phone (mockup 06)

    /** the report's number: big, Latin, to quote; shown only here and on the phone screen */
    void showSent() {
        clear("sent");
        LinearLayout col = page();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = ui.title("وصلنا تقريرك، شكرًا");
        title.setGravity(Gravity.CENTER);
        col.addView(title);
        TextView sub = ui.line("إذا كلّمتنا، قل لنا رقم التقرير:");
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, ui.px(30), 0, ui.px(6));
        col.addView(sub);
        TextView big = ui.text(Codes.shortCode((String) report.get("hash")), 110, Ui.FG, true);
        big.setTextDirection(View.TEXT_DIRECTION_LTR);
        big.setGravity(Gravity.CENTER);
        big.setLetterSpacing(0.14f);   // one form everywhere (D-XXXX-XXXX); the big one only spaced
        big.setPadding(0, ui.px(6), 0, ui.px(40));
        col.addView(big);
        TextView done = ui.button("تم", true, v -> finish());
        col.addView(done, new LinearLayout.LayoutParams(ui.px(520), Ui.WRAP));
        done.requestFocus();
    }

    void showPhone() {
        clear("phone");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH);
        pp.setMargins(ui.px(110), ui.px(80), ui.px(110), ui.px(50));
        root.addView(page, pp);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = ui.column();
        sv.addView(col);
        page.addView(sv, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        col.addView(ui.title("ما قدرنا نرسل التقرير"));
        col.addView(ui.line("أرسله من جوالك:"));
        col.addView(ui.line(Digits.of("1") + ". صوّر الرمز بكاميرا الجوال"));
        col.addView(ui.line(Digits.of("2") + ". افتح الرابط اللي يطلع"));
        col.addView(ui.line(Digits.of("3") + ". اضغط «أرسل»"));
        TextView c = ui.text("رقم التقرير " + Codes.shortCode((String) report.get("hash")), 32, Ui.FG, true);
        c.setPadding(0, ui.px(24), 0, 0);
        col.addView(c);
        LinearLayout b = buttons(col);
        TextView retry = add(b, ui.button("جرّب مرة ثانية", true, v -> send(true)));
        add(b, ui.button("تم", false, v -> finish()));
        String link = Share.link(report);
        if (link != null) {
            QrView q = new QrView(this, link);
            int side = Math.min(ui.px(820), getResources().getDisplayMetrics().heightPixels - ui.px(160));
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(side, side);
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
                probeLine = ui.text("", 40, Ui.GOLD, true);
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
                case "results": doneWithResult(); return true;
                case "privacy": showStart(); return true;
                case "consent": case "sent": case "phone": finish(); return true;
                case "running": case "finishing": case "sending": return true;
                default: break;
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && "results".equals(screen)) return true;
        return super.dispatchKeyEvent(e);
    }
}
