package sa.urtv.doctor;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;

import java.util.Map;

import sa.urtv.doctor.core.After;
import sa.urtv.doctor.core.Json;

/**
 * The check after a restart (Doctor 1010, 1010b): one place that every way in calls. The boot broadcast (AfterBoot), UrTV home's
 * poke (AfterPoke, or AfterBoot's sa.urtv.doctor.AFTER_BOOT), and the persisted job (AfterJob) all come here, so a TV whose boot
 * manager holds back the boot broadcast (TCL) still gets its looks. Whoever comes, the doctor decides by itself: armed, not used
 * up, in time, and a restart really happened (After.newBoot); so a poke from anyone can only make it look sooner, never invent a
 * restart. Times are SystemClock.elapsedRealtime(), from power on, whoever starts us.
 */
final class AfterCheck {
    private AfterCheck() { }

    private static final Object LOCK = new Object();

    /** takes the look that is due, if any; may run on the main thread (no network here); true when a look was taken */
    static boolean look(Context c, String via) {
        synchronized (LOCK) {
            After.State s = Config.afterState(c);
            if (!s.armed || s.used) {
                Config.log("after " + via + ": not armed");
                return false;
            }
            if (After.over(s, System.currentTimeMillis())) {
                Config.log("after " + via + ": over");
                Config.afterOff(c);
                return false;
            }
            if ("boot".equals(via) && Config.sp(c).getBoolean("fu_job_only", false)) {
                Config.log("after boot: ignored (test of the job path)");
                return false;
            }
            long now = SystemClock.elapsedRealtime();
            boolean restarted = After.newBoot(s.armCount, Config.bootCount(c), s.armElapsed, now, s.armBootWall, Config.bootWall());
            int n = After.lookNow(s, restarted, now, Config.secondMs(c));
            Config.log("after " + via + ": restarted " + restarted + " taken " + s.taken + " sent " + s.sent + " up " + now / 1000 + " s"
                + (n > 0 ? " -> look " + n : ""));
            if (n == 0) return false;
            Map<String, Object> m = build(c, n, now, via);
            Config.afterLook(c, n, Json.write(m));
            Config.log("after look " + n + " via " + via + " took_over " + m.get("took_over") + " up " + now / 1000 + " s");
            return true;
        }
    }

    static Map<String, Object> build(Context c, int n, long now, String via) {
        Reader r = new Reader(c);
        Map<String, Object> h1 = r.h1Raw();
        Map<String, Object> h3 = r.h3Raw(h1);
        android.content.pm.ApplicationInfo lx = r.app("com.google.android.apps.tv.launcherx");
        // boot_s: look 1's time from power on (elapsedRealtime), whichever way in woke us
        return After.build(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, Config.installId(c), Config.get(c, "fu_code"), n,
            Build.VERSION.SDK_INT, now / 1000, n == 1 ? now / 1000 : null, h1, h3, lx == null ? null : lx.enabled, via);
    }

    /** sends what is taken and not sent (network: never on the main thread); true when something is left to send */
    static boolean send(Context c) {
        After.State s = Config.afterState(c);
        if (!s.armed || s.used) return false;
        boolean dry = Config.sp(c).getBoolean("fu_dry", false);
        Sender sender = new Sender(c);
        boolean left = false;
        for (int n = 1; n <= s.taken; n++) {
            if (n <= s.sent) continue;
            String look = Config.get(c, "fu_look" + n);
            if (look == null) continue;
            boolean ok;
            if (dry) {
                Config.log("after dry " + n + " " + look);
                ok = true;
            } else ok = sender.after(Json.obj(Json.parse(look)));
            if (ok) {
                Config.afterSent(c, n);
                Config.log("after sent " + n);
            } else left = true;
        }
        if (Config.afterState(c).sent >= After.MAX_LOOKS) {
            Config.log("after done");
            Config.afterOff(c);
            return false;
        }
        return left;
    }

    /**
     * what the job does each time: look, send; when look 1 was just taken, wait in this same run for look 2 (a second job run may
     * never come for an app in a low standby bucket: the emulator's «WITHIN_QUOTA» stall), then schedule itself again while
     * anything is left. stopped: the system ended the job; the next run picks up where this one was.
     */
    static void work(Context c, String via, java.util.concurrent.atomic.AtomicBoolean stopped) {
        look(c, via);
        boolean unsent = send(c);
        After.State s = Config.afterState(c);
        if (s.armed && !s.used && s.taken == 1) {
            long wait = s.look1Elapsed + Config.secondMs(c) - SystemClock.elapsedRealtime();
            Config.log("after waits " + Math.max(0, wait) / 1000 + " s in this run for look 2");
            long end = SystemClock.elapsedRealtime() + Math.max(0, wait);
            while (!stopped.get() && SystemClock.elapsedRealtime() < end) {
                try { Thread.sleep(Math.min(5000, Math.max(1, end - SystemClock.elapsedRealtime()))); } catch (InterruptedException e) { break; }
            }
            if (stopped.get()) {
                Config.log("after: the job was stopped before look 2");
                return;
            }
            look(c, via);
            unsent = send(c);
            s = Config.afterState(c);
        }
        long next = After.nextRun(s, SystemClock.elapsedRealtime(), Config.pollMs(c), Config.secondMs(c), unsent);
        if (next >= 0) AfterJob.schedule(c, next);
        Config.log("after next " + (next < 0 ? "none" : next / 1000 + " s"));
    }
}
