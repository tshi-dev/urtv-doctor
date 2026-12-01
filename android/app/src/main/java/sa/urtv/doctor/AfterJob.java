package sa.urtv.doctor;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.SystemClock;

import java.util.Map;

import sa.urtv.doctor.core.After;
import sa.urtv.doctor.core.Json;

/**
 * The check after a restart (Doctor 1010), its second half: the second look about 10 minutes after the start, then each look sent
 * (op=after) once the TV has a network. A failed send is tried again later by the system; after two sent, or three days, it stops
 * for good (Config.afterOff).
 */
public final class AfterJob extends JobService {
    static final int ID = 1010;

    static void schedule(Context c, long delayMs) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            JobInfo.Builder b = new JobInfo.Builder(ID, new ComponentName(c, AfterJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(5 * 60 * 1000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL);
            if (delayMs > 0) b.setMinimumLatency(delayMs);
            js.schedule(b.build());
        } catch (RuntimeException e) {
            Config.log("after schedule error " + e.getClass().getSimpleName());
        }
    }

    static void cancel(Context c) {
        try {
            ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(ID);
        } catch (RuntimeException ignored) { }
    }

    @Override
    public boolean onStartJob(final JobParameters p) {
        new Thread(() -> {
            boolean again;
            try {
                again = work(getApplicationContext());
            } catch (RuntimeException e) {
                again = false;
            }
            jobFinished(p, again);
        }, "doctor-after").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return true; }

    /** true: something is left to send, try again later */
    static boolean work(Context c) {
        After.State s = Config.afterState(c);
        if (!s.armed || s.used) return false;
        if (After.over(s, System.currentTimeMillis())) {
            Config.afterOff(c);
            return false;
        }
        if (s.taken == 1 && SystemClock.elapsedRealtime() >= After.SECOND_MS - 60_000) {
            Config.afterLook(c, 2, Json.write(AfterBoot.look(c, 2, null)));
            s.taken = 2;
            Config.log("after look 2");
        }
        Sender sender = new Sender(c);
        boolean left = false;
        for (int n = 1; n <= s.taken; n++) {
            if (n <= s.sent) continue;
            String look = Config.get(c, "fu_look" + n);
            if (look == null) continue;
            Map<String, Object> m = Json.obj(Json.parse(look));
            if (sender.after(m)) {
                Config.afterSent(c, n);
                Config.log("after sent " + n);
            } else left = true;
        }
        if (Config.afterState(c).sent >= After.MAX_LOOKS) {
            Config.afterOff(c);
            return false;
        }
        return left;
    }
}
