package sa.urtv.doctor;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * The check after a restart's persisted job (1010b): scheduled when the report is sent, kept by the system across restarts
 * (setPersisted, which RECEIVE_BOOT_COMPLETED allows), so it runs after a restart even when the boot broadcast never reaches us.
 * Each run looks (AfterCheck.look), sends what is due, and schedules the next run; it ends with the two looks sent or the three
 * days over.
 */
public final class AfterJob extends JobService {
    static final int ID = 1010;

    static void schedule(Context c, long delayMs) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            JobInfo.Builder b = new JobInfo.Builder(ID, new ComponentName(c, AfterJob.class))
                .setPersisted(true)
                .setMinimumLatency(Math.max(1000, delayMs))
                .setOverrideDeadline(Math.max(1000, delayMs) + 60_000)
                .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_LINEAR);
            int r = js.schedule(b.build());
            Config.log("after job scheduled in " + delayMs / 1000 + " s " + (r == JobScheduler.RESULT_SUCCESS ? "ok" : "refused"));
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
        Config.log("after entry job");
        new Thread(() -> {
            try {
                AfterCheck.work(getApplicationContext(), "job");
            } catch (RuntimeException e) {
                Config.log("after error " + e.getClass().getSimpleName());
            }
            jobFinished(p, false);   // the next run is scheduled by work() itself
        }, "doctor-after").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) { return false; }
}
