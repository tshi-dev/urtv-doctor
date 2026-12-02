package sa.urtv.doctor.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The check after a restart (Doctor 1010): «does UrTV stay the home after a restart?» on real TVs. Only with the person's
 * consent, and only when UrTV is installed: one look at the next start (n 1) and one about 10 minutes later (n 2), sent as small
 * urtv-doctor-after/1 messages (contract/doctor-after-1.schema.json) linked to the report by install and code. Two looks or three
 * days, whichever comes first, and it never runs again. No Android here; AfterBoot and AfterJob do the reading and sending.
 */
public final class After {
    private After() { }

    public static final String SCHEMA = "urtv-doctor-after/1";
    public static final int MAX_LOOKS = 2;
    public static final long DAYS_MS = 3L * 24 * 3600 * 1000;
    /**
     * the second look, after look 1: about 9 minutes, so the one job run that took look 1 can wait for it inside the system's
     * 10-minute limit for a job (1010b: an app in a low standby bucket may get no second job run at all)
     */
    public static final long SECOND_MS = 9L * 60 * 1000;
    static final String LAUNCHERX = "com.google.android.apps.tv.launcherx";

    /**
     * 1010b: how often the persisted job looks whether the TV restarted (it survives a restart without our boot receiver, which
     * TCL's boot manager holds back), so look 1 comes at most this long after the start when the job is the one that runs
     */
    public static final long POLL_MS = 5L * 60 * 1000;

    /** the state kept on the TV between restarts */
    public static final class State {
        public boolean armed, used;
        public long until;
        public int taken, sent;
        /** at arming: Settings.Global boot_count (null below Android 7), elapsedRealtime, and the wall time of that boot */
        public Long armCount;
        public long armElapsed, armBootWall;
        /** elapsedRealtime of look 1 (in that boot) */
        public long look1Elapsed;
    }

    /**
     * Whether the TV restarted since arming. Android 7 and newer count boots (boot_count): exact. Older: the time since boot went
     * back below the arming's, or the boot's wall time moved by more than 10 minutes (a clock correction alone moves it less often
     * than a restart does; a look taken a little early is better than none)
     */
    public static boolean newBoot(Long armCount, Long nowCount, long armElapsed, long nowElapsed, long armBootWall, long nowBootWall) {
        if (armCount != null && nowCount != null) return nowCount > armCount;
        if (nowElapsed < armElapsed) return true;
        return Math.abs(nowBootWall - armBootWall) > 10L * 60 * 1000;
    }

    /** the look to take now (1 or 2), or 0 */
    public static int lookNow(State s, boolean newBoot, long nowElapsed, long secondMs) {
        if (!s.armed || s.used) return 0;
        if (s.taken == 0) return newBoot ? 1 : 0;
        if (s.taken == 1 && nowElapsed >= s.look1Elapsed + secondMs - 30_000) return 2;
        return 0;
    }

    /** when the job should run again (ms from now), or -1: nothing left to wait for */
    public static long nextRun(State s, long nowElapsed, long pollMs, long secondMs, boolean unsent) {
        if (!s.armed || s.used) return -1;
        if (s.taken == 0) return pollMs;
        if (s.taken == 1) return Math.max(0, s.look1Elapsed + secondMs - nowElapsed);
        return unsent ? pollMs : -1;
    }

    /**
     * 1010c: what a report sent with the after-restart consent on does to the state, whatever an earlier build left there:
     * «arm» (a fresh arming with this report's code: nothing armed, or armed with no look taken yet, as 1009 left it on the
     * tester's TCL where the boot broadcast never came, or turned off and on, or three days over with nothing sent), «keep» (a
     * look is taken and its pair is still due: the job is scheduled again) or «done» (a look of an earlier arming reached the
     * server and that arming is over: never again for this install)
     */
    public static String armDecision(State s, long now) {
        boolean finished = s.used || over(s, now);
        if (s.sent > 0 && finished) return "done";
        if (s.armed && !finished && s.taken > 0) return "keep";
        return "arm";
    }

    /** whether a start of the TV should take a look: armed, not used up, in time */
    public static boolean lookAtBoot(State s, long now) {
        return s.armed && !s.used && s.taken < MAX_LOOKS && now <= s.until;
    }

    /** once two looks are sent, or the three days are over: used for good */
    public static boolean over(State s, long now) {
        return s.used || s.sent >= MAX_LOOKS || now > s.until;
    }

    /** who holds Home: none (ours), the wizard, Google TV's launcherx, a stock, operator or other home, or no default */
    public static String tookOver(Map<String, Object> h1) {
        String def = h1 == null ? null : Rules.s(h1, "default");
        if (def == null) return "no_default";
        if (LAUNCHERX.equals(def)) return "launcherx";
        String kind = Rules.defaultKind(h1);
        if ("ours".equals(kind)) return "none";
        if ("wizard".equals(kind) || "stock".equals(kind) || "operator".equals(kind)) return kind;
        return "other";
    }

    /** the home block from H1's and H3's raw values (packages outside our lists are already "unlisted"/"other" there) */
    public static Map<String, Object> home(Map<String, Object> h1, Map<String, Object> h3, Boolean launcherxEnabled) {
        Map<String, Object> m = new TreeMap<>();
        String def = h1 == null ? null : Rules.s(h1, "default");
        m.put("default", def == null ? null : Sanitize.tok(def));
        String kind = def == null ? "none" : Rules.defaultKind(h1);
        m.put("kind", kind == null ? "none" : kind);
        List<Object> c = h1 == null ? null : Rules.list(h1, "candidates");
        m.put("candidates", (long) (c == null ? 0 : c.size()));
        Boolean ours = null;
        if (c != null) {
            for (Object o : c) {
                Map<String, Object> x = Json.obj(o);
                if ("sa.urtv.home".equals(Rules.s(x, "pkg"))) ours = Rules.t(x, "enabled");
            }
        }
        m.put("ours_enabled", ours);
        m.put("wizard", h3 == null ? null : Rules.s(h3, "wizard"));
        m.put("wizard_enabled", h3 == null ? null : Rules.bool(h3, "wizard_enabled"));
        m.put("wizard_home", h3 == null ? null : Rules.bool(h3, "wizard_home"));
        m.put("launcherx_enabled", launcherxEnabled);
        return m;
    }

    public static Map<String, Object> build(String version, long build, String install, String code, int n, long sdk, long uptimeS,
                                            Long bootS, Map<String, Object> h1, Map<String, Object> h3, Boolean launcherxEnabled) {
        return build(version, build, install, code, n, sdk, uptimeS, bootS, h1, h3, launcherxEnabled, null);
    }

    /** via: what woke the doctor for this look (boot: the boot broadcast; poke: UrTV's home; job: the persisted job) */
    public static Map<String, Object> build(String version, long build, String install, String code, int n, long sdk, long uptimeS,
                                            Long bootS, Map<String, Object> h1, Map<String, Object> h3, Boolean launcherxEnabled,
                                            String via) {
        Map<String, Object> r = new TreeMap<>();
        r.put("schema", SCHEMA);
        Map<String, Object> app = new TreeMap<>();
        app.put("version", Sanitize.tok(version));
        app.put("build", build);
        r.put("app", app);
        r.put("install", install);
        r.put("code", code);
        r.put("n", (long) n);
        Map<String, Object> tv = new TreeMap<>();
        tv.put("sdk", sdk);
        r.put("tv", tv);
        r.put("uptime_s", Math.max(0, uptimeS));
        r.put("boot_s", bootS);
        r.put("home", home(h1, h3, launcherxEnabled));
        r.put("took_over", tookOver(h1));
        Map<String, Object> consent = new TreeMap<>();
        consent.put("after_restart", true);
        r.put("consent", consent);
        if (via != null) r.put("via", via);
        return r;
    }
}
