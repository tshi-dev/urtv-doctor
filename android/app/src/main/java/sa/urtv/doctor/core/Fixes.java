package sa.urtv.doctor.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * «الحل لتلفزيونك»: the analysis's answer, as words the app ships. The answer is read only for tip ids from the catalogue
 * (contract/tips.json); everything else in it is ignored, and nothing from the network is ever shown as text, not even a number.
 */
public final class Fixes {
    private Fixes() { }

    public static final int MAX = 3;

    /** the catalogue ids in an analysis answer: known, each once, at most three; the guarded wifi_rejoin only with its cause */
    public static List<String> pick(Map<String, Object> answer, String homeCause, boolean rejoinApproved) {
        Set<String> out = new LinkedHashSet<>();
        Object tips = answer == null ? null : answer.get("tips");
        if (!(tips instanceof List) || !"done".equals(answer.get("status"))) return new ArrayList<>(out);
        for (Object o : (List<?>) tips) {
            if (!(o instanceof String) || Tips.arShort((String) o) == null) continue;
            if ("wifi_rejoin".equals(o) && !(rejoinApproved && "wizard_owns_home".equals(homeCause))) continue;
            if ("wizard_off".equals(o) && !Rules.wizardOffFits(homeCause)) continue;
            out.add((String) o);
            if (out.size() == MAX) break;
        }
        return new ArrayList<>(out);
    }

    /** the card's lines: the catalogue's own words for each id, line by line */
    public static List<String> lines(List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            String w = Tips.arShort(id);
            if (w != null) for (String line : w.split("\n")) out.add(line);
        }
        return out;
    }

    /** every line the card can ever show: the catalogue, split into lines (the tests check the screen against it) */
    public static Set<String> allLines() {
        Set<String> s = new LinkedHashSet<>();
        for (String w : Tips.AR_SHORT) for (String line : w.split("\n")) s.add(line);
        return s;
    }
}
