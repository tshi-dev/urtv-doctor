package sa.urtv.doctor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;

import java.util.Map;

import sa.urtv.doctor.core.After;
import sa.urtv.doctor.core.Json;

/**
 * The check after a restart (Doctor 1010), its first look: at the TV's start, which app answers Home now, the time from power on to
 * this moment, and whether the setup wizard or Google TV's home took over. Nothing happens unless the person agreed
 * («نشيك بعد إعادة التشغيل») and a report with UrTV was sent; two looks or three days, then never again. It only reads.
 */
public final class AfterBoot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        try {
            After.State s = Config.afterState(c);
            long now = System.currentTimeMillis();
            if (!s.armed || s.used) return;
            if (After.over(s, now)) {
                Config.afterOff(c);
                return;
            }
            if (s.taken == 0) {
                long bootS = SystemClock.elapsedRealtime() / 1000;
                Config.afterLook(c, 1, Json.write(look(c, 1, bootS)));
                Config.log("after look 1 at " + bootS + " s");
            }
            // the second look about 10 minutes from now, and the sending, when the TV has a network
            AfterJob.schedule(c, s.taken >= After.MAX_LOOKS ? 0 : After.SECOND_MS);
        } catch (RuntimeException e) {
            Config.log("after error " + e.getClass().getSimpleName());
        }
    }

    /** one look: H1 and H3's reads, as the report has them (packages outside our lists only as "unlisted"/"other") */
    static Map<String, Object> look(Context c, int n, Long bootS) {
        Reader r = new Reader(c);
        Map<String, Object> h1 = r.h1Raw();
        Map<String, Object> h3 = r.h3Raw(h1);
        android.content.pm.ApplicationInfo lx = r.app("com.google.android.apps.tv.launcherx");
        return After.build(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, Config.installId(c), Config.get(c, "fu_code"), n,
            Build.VERSION.SDK_INT, SystemClock.elapsedRealtime() / 1000, bootS, h1, h3, lx == null ? null : lx.enabled);
    }
}
