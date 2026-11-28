package sa.urtv.doctor.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The problem classes the person sees (one row each, PLAN.md 7.1) and their status. The status is one of: ok, problem, fixed
 * (a fixed_in build is known for it), unknown (nothing in it could be checked), absent (none of its checks ran: no row).
 */
public final class Classes {
    private Classes() { }

    public static final String OK = "ok", PROBLEM = "problem", FIXED = "fixed", UNKNOWN = "unknown", ABSENT = "absent";

    /** class id, Arabic name, English name, its checks */
    public static final String[][] ALL = {
        {"home", "زر الرئيسية", "Home button", "H1 H2 H3 H4 H5 H6 H7 H8"},
        {"remote", "الريموت", "The remote", "K1 K2 K3 K4 K5"},
        {"speed", "السرعة والذاكرة", "Speed and memory", "S1 S2 S3 S4 S5 S6 S7 S8"},
        {"wifi", "الواي فاي والإنترنت", "Wi-Fi and internet", "N1 N2 N3"},
        {"clock", "ساعة التلفزيون", "The TV's clock", "T1"},
        {"radio", "إذاعة القرآن", "Quran radio", "Q1"},
        {"saver", "شاشة التوقف", "The screensaver", "V1"},
        {"apps", "تطبيقاتنا", "Our apps", "A1 C1"},
        {"protected", "تطبيقات التلفزيون المهمة", "The TV's important apps", "P1"},
        {"pages", "عرض الصفحات", "Web pages", "D2 D3"},
        {"tv", "نسخة أندرويد", "Android version", "D1"},
        {"usb", "الفلاشة", "USB drive", "U1"},
    };

    public static String[] checksOf(String classId) {
        for (String[] c : ALL) if (c[0].equals(classId)) return c[3].split(" ");
        return new String[0];
    }

    public static String classOf(String checkId) {
        for (String[] c : ALL) for (String id : c[3].split(" ")) if (id.equals(checkId)) return c[0];
        return null;
    }

    public static String ar(String classId) {
        for (String[] c : ALL) if (c[0].equals(classId)) return c[1];
        return classId;
    }

    /**
     * the status of each class, in the order of ALL with problems first
     * @param fixedIn class id -> the version that fixes what this TV shows (from the server's known-fixes answer), may be empty
     */
    public static Map<String, String> statuses(List<Check> checks, Map<String, String> fixedIn) {
        Map<String, String> problems = new LinkedHashMap<>(), rest = new LinkedHashMap<>();
        for (String[] c : ALL) {
            String st = status(checks, c[0]);
            if (PROBLEM.equals(st) && fixedIn != null && fixedIn.containsKey(c[0])) st = FIXED;
            if (ABSENT.equals(st)) continue;
            (PROBLEM.equals(st) || FIXED.equals(st) ? problems : rest).put(c[0], st);
        }
        problems.putAll(rest);
        return problems;
    }

    static String status(List<Check> checks, String classId) {
        boolean ran = false, read = false, bad = false;
        for (String id : checksOf(classId)) {
            Check ch = Rules.find(checks, id);
            if (ch == null || Check.SKIP.equals(ch.verdict)) continue;
            ran = true;
            if (Check.UNKNOWN.equals(ch.verdict)) continue;
            read = true;
            if (ch.bad()) bad = true;
        }
        if (!ran) return ABSENT;
        if (!read) return UNKNOWN;
        return bad ? PROBLEM : OK;
    }

    /** the words of a status, as the screen says it */
    public static String words(String status, boolean sent, String fixedVersion) {
        switch (status) {
            case OK: return "تمام";
            case PROBLEM: return sent ? "فيه مشكلة ووصلنا تقريرك" : "فيه مشكلة";
            case FIXED: return "انحلّت في الإصدار " + Digits.of(fixedVersion == null ? "" : fixedVersion) + "، حدّث";
            default: return "ما قدرنا نفحص هذا";
        }
    }

    /** the classes whose status got better or worse since the last run (the re-check after an update) */
    public static Map<String, List<String>> compare(Map<String, String> before, Map<String, String> now) {
        List<String> better = new ArrayList<>(), worse = new ArrayList<>();
        if (before != null) {
            for (Map.Entry<String, String> e : now.entrySet()) {
                String was = before.get(e.getKey());
                if (was == null) continue;
                int a = rank(was), b = rank(e.getValue());
                if (a < 0 || b < 0) continue;
                if (b > a) better.add(e.getKey());
                else if (b < a) worse.add(e.getKey());
            }
        }
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("better", better);
        m.put("worse", worse);
        return m;
    }

    private static int rank(String st) {
        switch (st) {
            case OK: return 2;
            case FIXED: return 1;
            case PROBLEM: return 0;
            default: return -1;
        }
    }
}
