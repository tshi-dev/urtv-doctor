package sa.urtv.doctor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The boot broadcast, and UrTV home's poke as an explicit broadcast (ACTION_POKE). Either one only wakes the check after a restart
 * (AfterCheck), which decides by itself whether anything is due; the job then sends. Some makers' boot managers (TCL) hold the
 * boot broadcast back from apps: the persisted job (AfterJob) and the home's poke cover that.
 */
public final class AfterBoot extends BroadcastReceiver {
    static final String ACTION_POKE = "sa.urtv.doctor.AFTER_BOOT";

    @Override
    public void onReceive(Context c, Intent i) {
        String action = i == null ? null : i.getAction();
        Config.log("after entry receiver " + action);
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !ACTION_POKE.equals(action)) return;
        try {
            AfterCheck.look(c, ACTION_POKE.equals(action) ? "poke" : "boot");
            // send now (the job runs it off the main thread); not in the debug test of the job path, which must find its own job
            if (Config.afterState(c).armed && !Config.sp(c).getBoolean("fu_job_only", false)) AfterJob.schedule(c, 0);
        } catch (RuntimeException e) {
            Config.log("after error " + e.getClass().getSimpleName());
        }
    }
}
