package sa.urtv.doctor;

import android.content.Context;
import android.graphics.Typeface;

import java.util.Arrays;
import java.util.List;

/**
 * The UI font, as UrTV's player does it: Thmanyah when CI put its files into assets/fonts at build time (from the private
 * tshi-dev/urtv-fonts, with the secret FONTS_TOKEN; its licence allows the files only inside a built product, so they are never
 * committed here), else the open IBM Plex Sans Arabic (licenses/OFL-IBM-Plex-Sans-Arabic.txt), which is in the repository.
 */
final class Fonts {
    private Fonts() { }

    static volatile Typeface regular = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;
    static volatile boolean thmanyah;

    static void init(Context c) {
        List<String> names;
        try {
            String[] l = c.getAssets().list("fonts");
            names = l == null ? Arrays.<String>asList() : Arrays.asList(l);
        } catch (Exception e) {
            return;
        }
        try {
            if (names.contains("Thmanyah-Regular.otf")) {
                regular = Typeface.createFromAsset(c.getAssets(), "fonts/Thmanyah-Regular.otf");
                String b = names.contains("Thmanyah-Bold.otf") ? "Thmanyah-Bold.otf" : names.contains("Thmanyah-Medium.otf") ? "Thmanyah-Medium.otf" : "Thmanyah-Regular.otf";
                bold = Typeface.createFromAsset(c.getAssets(), "fonts/" + b);
                thmanyah = true;
                return;
            }
            if (names.contains("plex-regular.ttf")) regular = Typeface.createFromAsset(c.getAssets(), "fonts/plex-regular.ttf");
            if (names.contains("plex-semibold.ttf")) bold = Typeface.createFromAsset(c.getAssets(), "fonts/plex-semibold.ttf");
        } catch (RuntimeException ignored) {
            // the system font stays
        }
    }
}
