package sa.urtv.doctor.core;

import java.util.List;
import java.util.Map;

/**
 * «كيف تلفزيونك مقارنة بغيره»: one line from aggregated anonymous medians (doctor/medians.json in urtv-data, written by
 * tools/medians.py from 20 TVs or more per group). Only a line that flatters nobody falsely: shown when this TV is better than
 * at least half of the similar ones, otherwise not shown at all.
 *
 * medians.json: {"version":1, "groups":{"<sdk band>-<tier>": {"k2_median_ms":[p10,p20,...,p90], "jank_pct":[...], "speed_kbs":[...]}}}
 */
public final class Compare {
    private Compare() { }

    /** the share (0..100) of similar TVs this value beats, from nine deciles; lowerIsBetter for times */
    public static int beats(double value, List<Object> deciles, boolean lowerIsBetter) {
        if (deciles == null || deciles.size() != 9) return -1;
        int below = 0;
        for (Object o : deciles) {
            if (!(o instanceof Number)) return -1;
            double d = ((Number) o).doubleValue();
            if (lowerIsBetter ? value < d : value > d) below++;
        }
        // value beats the TVs on the worse side of each decile it passed
        return below * 10;
    }

    /** the group of this TV: "sdk26-29" style band plus the memory tier */
    public static String group(int sdk, String tier) {
        String band = sdk < 26 ? "sdk21-25" : sdk < 29 ? "sdk26-28" : sdk < 31 ? "sdk29-30" : "sdk31+";
        return band + "-" + tier;
    }

    /** the line, or null: e.g. «أسرع من ٧٠٪ من التلفزيونات المشابهة» */
    public static String line(Map<String, Object> medians, int sdk, String tier, Long k2MedianMs, Long jankPct) {
        Map<String, Object> groups = Json.obj(medians == null ? null : medians.get("groups"));
        Map<String, Object> g = Json.obj(groups == null ? null : groups.get(group(sdk, tier)));
        if (g == null) return null;
        int best = -1;
        if (k2MedianMs != null) best = Math.max(best, beats(k2MedianMs, Json.arr(g.get("k2_median_ms")), true));
        if (jankPct != null) best = Math.max(best, beats(jankPct, Json.arr(g.get("jank_pct")), true));
        if (best < 50) return null;
        if (best >= 100) best = 90;
        return "أسرع من " + Digits.of(best) + "٪ من التلفزيونات المشابهة";
    }
}
