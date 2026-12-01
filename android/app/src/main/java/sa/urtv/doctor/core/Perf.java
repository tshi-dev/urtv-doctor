package sa.urtv.doctor.core;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The performance snapshot (Doctor 1010, for «the TV feels heavy»): the parsing and the sums, with no Android in it. The Android
 * side reads /proc/stat, /proc/loadavg and /proc/self/stat twice, about 10 s apart, where the TV lets an app read them (Android 8
 * and newer usually hide /proc/stat: then null), and nothing else; packages outside our lists are only ever "other".
 */
public final class Perf {
    private Perf() { }

    /** /proc/stat's first line («cpu  user nice system idle iowait irq softirq steal …») as {busy, total} ticks, or null */
    public static long[] cpuTimes(String line) {
        if (line == null || !line.startsWith("cpu ")) return null;
        String[] f = line.trim().split("\\s+");
        if (f.length < 5) return null;
        long total = 0, idle = 0;
        try {
            for (int i = 1; i < f.length && i <= 8; i++) {
                long v = Long.parseLong(f[i]);
                total += v;
                if (i == 4 || i == 5) idle += v;   // idle and iowait
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return new long[] {total - idle, total};
    }

    /** the busy share of all cores between two /proc/stat reads, 0..100, or null */
    public static Long busyPct(long[] a, long[] b) {
        if (a == null || b == null) return null;
        long dt = b[1] - a[1], db = b[0] - a[0];
        if (dt <= 0 || db < 0) return null;
        return Math.min(100L, Math.round(db * 100.0 / dt));
    }

    /** utime + stime (ticks) from /proc/self/stat, or null; the name in brackets may hold spaces */
    public static Long selfTicks(String stat) {
        if (stat == null) return null;
        int close = stat.lastIndexOf(')');
        if (close < 0) return null;
        String[] f = stat.substring(close + 1).trim().split("\\s+");
        // after the name: state(3) … utime is field 14, stime 15 of the whole line, so 11 and 12 here
        if (f.length < 13) return null;
        try {
            return Long.parseLong(f[11]) + Long.parseLong(f[12]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** the doctor's own share of all cores over the window (USER_HZ is 100 on Android), so its own load can be taken out */
    public static Long selfPct(Long t0, Long t1, long windowMs, int cores) {
        if (t0 == null || t1 == null || windowMs <= 0 || cores <= 0 || t1 < t0) return null;
        return Math.min(100L, Math.round((t1 - t0) * 1000.0 / windowMs / cores));   // ticks of 10 ms, as a share of all cores
    }

    /** /proc/loadavg's one-minute load ×100, or null */
    public static Long loadX100(String loadavg) {
        if (loadavg == null) return null;
        String[] f = loadavg.trim().split("\\s+");
        if (f.length < 1) return null;
        try {
            double v = Double.parseDouble(f[0]);
            return v < 0 || v > 1e6 ? null : Math.round(v * 100);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** one top_mem entry: a listed package by name, anything else only as "other" */
    public static Map<String, Object> memEntry(String pkg, boolean listed, long mb) {
        Map<String, Object> m = new TreeMap<>();
        m.put("pkg", listed ? Sanitize.tok(pkg) : "other");
        m.put("mb", Math.max(0, mb));
        return m;
    }

    public static Map<String, Object> snapshot(long windowMs, Long load0, Long load1, Long busy, Long self, long totalMb, long availMb,
                                               Long procs, String procsSource, List<Object> topMem, long uptimeS, Boolean home,
                                               Boolean saver, Boolean extras) {
        Map<String, Object> m = new TreeMap<>();
        m.put("window_ms", Math.max(0, windowMs));
        m.put("load_x100_start", load0);
        m.put("load_x100_end", load1);
        m.put("cpu_busy_pct", busy);
        m.put("doctor_cpu_pct", self);
        m.put("mem_total_mb", Math.max(0, totalMb));
        m.put("mem_avail_mb", Math.max(0, availMb));
        m.put("procs", procs);
        m.put("procs_source", procsSource);
        m.put("top_mem", topMem == null ? null : topMem.size() > 5 ? topMem.subList(0, 5) : topMem);
        m.put("uptime_s", Math.max(0, uptimeS));
        Map<String, Object> alive = new TreeMap<>();
        alive.put("home", home);
        alive.put("saver", saver);
        alive.put("extras", extras);
        m.put("urtv_alive", alive);
        return m;
    }
}
