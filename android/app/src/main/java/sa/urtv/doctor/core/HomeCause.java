package sa.urtv.doctor.core;

import java.util.List;
import java.util.Map;

/**
 * Why UrTV is not the Home screen on this TV (PLAN.md section 5): one cause per TV, the first that holds, in the table's order.
 * Plain Java, tested on fixtures (HomeCauseTest).
 */
public final class HomeCause {
    private HomeCause() { }

    public static final String[] ORDER = {
        "not_installed", "signed_other_key", "not_provisioned", "wizard_owns_home", "cast_device_wizard", "wizard_still_home", "gtv_starts_launcherx",
        "stock_reenabled_at_boot", "operator_launcher", "other_launcher", "no_default", "unknown_own_home", "ok"
    };

    /**
     * @param homeInstalled sa.urtv.home is installed
     * @param homeOtherKey  our home is signed by another key (A1)
     * @param h1 H1's raw (default, candidates), h3 H3's, h4 H4's, h5 H5's, h7 H7's; any may be null when unread
     */
    public static String decide(boolean homeInstalled, boolean homeOtherKey, Map<String, Object> h1, Map<String, Object> h3,
                                Map<String, Object> h4, Map<String, Object> h5, Map<String, Object> h7, boolean googleTv) {
        if (!homeInstalled) return "not_installed";
        if (homeOtherKey) return "signed_other_key";
        Long prov = Rules.n(h3, "provisioned"), setup = Rules.n(h3, "setup_complete");
        if ((prov != null && prov == 0) || (setup != null && setup == 0)) return "not_provisioned";
        String kind = h1 == null ? null : Rules.defaultKind(h1);
        boolean wizardHome = Rules.t(h3, "wizard_enabled") && Rules.t(h3, "wizard_home");
        if (wizardHome && !"ours".equals(kind)) {
            return Rules.t(h3, "cast_device") ? "cast_device_wizard" : "wizard_owns_home";
        }
        // ours is the home today, but the wizard still answers HOME: after a restart the TV may go back to it (Doctor 1010; a
        // Chromecast keeps its wizard for casting, so it is not this cause there)
        if (wizardHome && "ours".equals(kind) && !Rules.t(h3, "cast_device")) return "wizard_still_home";
        if ("ours".equals(kind) && googleTv && "left".equals(Rules.s(h7, "pressed")) && Boolean.FALSE.equals(Rules.bool(h7, "reached_ours"))) {
            return "gtv_starts_launcherx";
        }
        List<Object> stock = Rules.list(h4, "stock");
        if (stock != null) {
            for (Object o : stock) {
                Map<String, Object> m = Json.obj(o);
                Long boot = Rules.n(m, "on_at_boot");
                if (Rules.t(m, "ours_off") && boot != null && boot > 0) return "stock_reenabled_at_boot";
            }
        }
        if ("operator".equals(kind)) return "operator_launcher";
        if ("other".equals(kind)) return "other_launcher";
        if (h1 != null && Rules.s(h1, "default") == null) {
            List<Object> c = Rules.list(h1, "candidates");
            boolean stockKnown = false;
            if (c != null) for (Object o : c) if ("stock".equals(Rules.s(Json.obj(o), "kind"))) stockKnown = true;
            return stockKnown || (c != null && c.size() == 1) ? "no_default" : "unknown_own_home";
        }
        if ("ours".equals(kind)) return "ok";
        return "unknown";
    }
}
