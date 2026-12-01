package sa.urtv.doctor;

import android.os.Build;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import sa.urtv.doctor.core.Rules;
import sa.urtv.doctor.core.Sanitize;

/**
 * The key test (K1, K2, K3 and H7): one key at a time, then «يمين ثم يسار» 15 times. It records only the key codes, scan codes,
 * timings and the remote's product name and ids. The screen is MainActivity's; this holds the state and the rules of a press.
 */
final class KeyTest {
    /**
     * K1's steps: name, what the screen asks, the key codes that answer it. No Home step: the system keeps Home from every app,
     * so asking for it could only ever end in «ما وصل» (the tester's first real-TV run); H7 stays SKIP not_run.
     */
    static final Object[][] STEPS = {
        {"up", "اضغط السهم اللي فوق", new int[] {KeyEvent.KEYCODE_DPAD_UP}},
        {"down", "اضغط السهم اللي تحت", new int[] {KeyEvent.KEYCODE_DPAD_DOWN}},
        {"right", "اضغط السهم اليمين", new int[] {KeyEvent.KEYCODE_DPAD_RIGHT}},
        {"left", "اضغط السهم اليسار", new int[] {KeyEvent.KEYCODE_DPAD_LEFT}},
        {"ok", "اضغط موافق، الزر اللي بالنص", new int[] {KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, 160}},
        {"back", "اضغط رجوع", new int[] {KeyEvent.KEYCODE_BACK}},
        {"color", "اضغط أي زر ملوّن", new int[] {KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_PROG_BLUE}},
        {"app", "اضغط زر تطبيق، مثل يوتيوب أو نتفلكس", new int[] {190, 191, 4062, 4065, 4099, KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_EXPLORER}},
        {"settings", "اضغط زر الإعدادات", new int[] {KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_MENU}},
        {"voice", "اضغط زر المايك", new int[] {KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST}},
    };

    static final String[] NAMES_AR = {"السهم فوق", "السهم تحت", "السهم يمين", "السهم يسار", "موافق", "رجوع",
        "الأزرار الملوّنة", "أزرار التطبيقات", "الإعدادات", "زر المايك"};

    static final long STEP_MS = 10_000, STUCK_MS = 2_000, REPEAT_MS = 50;
    static final int K2_PRESSES = 30;

    final Map<String, String> keys = new LinkedHashMap<>();
    final List<Long> k1Latency = new ArrayList<>();
    int step, stuck, repeated, deviceId = -1;
    /**
     * Doctor 1010: keys pressed during a step that were not its key, Back, or a key an earlier step already took (a repeat of the
     * last arrow). A step that runs out after such a press is «lost» (the person pressed, the asked key never came); one that runs
     * out with no press at all is «missing» (nobody pressed it), which is never a problem.
     */
    int other;
    private boolean stepOther;
    private final java.util.Set<Integer> earlier = new java.util.HashSet<>();
    long stepStart = SystemClock.uptimeMillis();
    private final Map<Integer, Long> downAt = new TreeMap<>();
    private final Map<Integer, Long> lastDown = new TreeMap<>();

    // K2
    boolean k2Phase, done;
    int k2Count, moves, unanswered;
    final List<Long> k2Latency = new ArrayList<>(), k2Frame = new ArrayList<>();
    long k2LastAt;

    KeyTest() {
        for (Object[] s : STEPS) keys.put((String) s[0], "none");
    }

    String stepName() { return (String) STEPS[Math.min(step, STEPS.length - 1)][0]; }

    String prompt() { return k2Phase ? "اضغط يمين ثم يسار، ١٥ مرة" : (String) STEPS[Math.min(step, STEPS.length - 1)][1]; }

    long remainingMs() { return Math.max(0, STEP_MS - (SystemClock.uptimeMillis() - stepStart)); }

    private static boolean in(int code, int[] codes) {
        for (int c : codes) if (c == code) return true;
        return false;
    }

    /** a key during K1: true when the step moved on */
    boolean onKey(KeyEvent e) {
        int code = e.getKeyCode();
        long now = SystemClock.uptimeMillis();
        if (e.getAction() == KeyEvent.ACTION_UP) {
            Long d = downAt.remove(code);
            if (d != null && now - d > STUCK_MS && e.getRepeatCount() == 0) stuck++;
            return false;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (e.getRepeatCount() > 0) return false;
        Long last = lastDown.get(code);
        if (last != null && e.getEventTime() - last < REPEAT_MS) repeated++;
        lastDown.put(code, e.getEventTime());
        downAt.put(code, now);
        if (deviceId < 0 && e.getDeviceId() > 0) deviceId = e.getDeviceId();
        if (done || k2Phase) return false;
        Object[] s = STEPS[step];
        if (in(code, (int[]) s[2])) {
            for (int c : (int[]) s[2]) earlier.add(c);
            keys.put((String) s[0], "got");
            k1Latency.add(Math.max(0, now - e.getEventTime()));
            next();
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK) {   // «ما عندك هذا الزر؟ اضغط رجوع ونكمّل»
            keys.put((String) s[0], "skipped");
            next();
            return true;
        }
        if (!earlier.contains(code) && now - stepStart > 700) {
            other++;
            stepOther = true;
        }
        return false;
    }

    /** the system took the key (Home): the activity left the screen during this step */
    void left() {
        if (done || k2Phase) return;
        String n = stepName();
        if ("home".equals(n) && "none".equals(keys.get(n))) {
            keys.put(n, "left");
            next();
        }
    }

    /** called every second: a step with no answer in 10 s is «ما وصل» */
    boolean tick() {
        if (done || k2Phase) return false;
        if (remainingMs() == 0) {
            keys.put(stepName(), stepOther ? "lost" : "missing");
            next();
            return true;
        }
        return false;
    }

    private void next() {
        stepOther = false;
        step++;
        stepStart = SystemClock.uptimeMillis();
        if (step >= STEPS.length) k2Phase = true;
    }

    /** a right or left press in K2; returns true when K2 has its 30 presses */
    boolean onK2(KeyEvent e) {
        if (!k2Phase || done || e.getAction() != KeyEvent.ACTION_DOWN) return false;
        int code = e.getKeyCode();
        if (code != KeyEvent.KEYCODE_DPAD_RIGHT && code != KeyEvent.KEYCODE_DPAD_LEFT) return false;
        k2Count++;
        k2Latency.add(Math.max(0, SystemClock.uptimeMillis() - e.getEventTime()));
        k2LastAt = SystemClock.uptimeMillis();
        if (k2Count >= K2_PRESSES) done = true;
        return true;
    }

    void k2Moved(long frameMs) {
        moves++;
        k2Frame.add(frameMs);
    }

    /** K2: no press for 8 s ends it as unanswered */
    boolean k2Stalled() {
        long since = SystemClock.uptimeMillis() - (k2LastAt == 0 ? stepStart : k2LastAt);
        if (k2Phase && !done && since > 8000) {
            unanswered++;
            done = true;
            return true;
        }
        return false;
    }

    void skipAll() {
        for (Map.Entry<String, String> e : keys.entrySet()) if ("none".equals(e.getValue())) e.setValue("skipped");
        k2Phase = true;
        done = true;
    }

    Result result() { return new Result(this); }

    /** the key test's raw values for K1, K2, K3 and H7 */
    static final class Result {
        private final KeyTest t;

        Result(KeyTest t) { this.t = t; }

        Map<String, Object> k1() {
            Map<String, Object> m = new TreeMap<>();
            Map<String, Object> k = new TreeMap<String, Object>(t.keys);
            k.put("home", "skipped");   // never asked (the system keeps Home from every app); the schema lists every key
            m.put("keys", k);
            List<Object> lat = new ArrayList<>();
            for (Long l : t.k1Latency) if (lat.size() < 40) lat.add(l);
            m.put("latency_ms", lat);
            m.put("stuck", (long) t.stuck);
            m.put("repeated", (long) t.repeated);
            m.put("other", (long) t.other);
            return m;
        }

        Map<String, Object> k2() {
            Map<String, Object> m = new TreeMap<>();
            m.put("n", (long) t.k2Count);
            m.put("median_ms", Rules.median(t.k2Latency));
            long worst = 0;
            for (Long l : t.k2Latency) worst = Math.max(worst, l);
            m.put("worst_ms", worst);
            m.put("frame_ms", Rules.median(t.k2Frame));
            m.put("moves", (long) t.moves);
            m.put("unanswered", (long) t.unanswered);
            return m;
        }

        Map<String, Object> k3() {
            if (t.deviceId < 0) return null;
            InputDevice d = InputDevice.getDevice(t.deviceId);
            if (d == null) return null;
            Map<String, Object> m = new TreeMap<>();
            m.put("name", Sanitize.tok(d.getName() == null ? "" : d.getName().replace(' ', '-')));
            m.put("vendor", (long) d.getVendorId());
            m.put("product", (long) d.getProductId());
            m.put("external", Build.VERSION.SDK_INT >= 29 ? d.isExternal() : null);
            return m;
        }

        /** H7 is not asked (no Home step): no raw, so H7 stays SKIP not_run and the report keeps to the schema */
        Map<String, Object> h7() {
            return null;
        }
    }
}
