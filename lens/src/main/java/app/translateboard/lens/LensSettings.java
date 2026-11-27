package app.translateboard.lens;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which languages Tesseract should recognize. */
public final class LensSettings {
    /** Bundled Tesseract models (see lens/build.gradle). */
    public static final String[] LANGUAGES = {
        "eng", "nld", "deu", "fra", "spa", "ita", "por", "pol", "tur", "rus", "ukr", "ell",
        "ara", "chi_sim", "jpn", "kor",
    };
    private static final String PREFS = "lens";
    private static final String KEY_LANGS = "ocr_languages";

    private LensSettings() {}

    private static SharedPreferences prefs(final Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** ISO 639-1 / Locale language code for a Tesseract code, e.g. "nld" → "nl". */
    public static String localeCode(final String tess) {
        switch (tess) {
            case "chi_sim": return "zh";
            case "ell": return "el";
            case "nld": return "nl";
            default:
                for (final String iso : Locale.getISOLanguages()) {
                    try {
                        if (new Locale(iso).getISO3Language().equals(tess)) return iso;
                    } catch (RuntimeException ignored) {
                    }
                }
                return tess;
        }
    }

    public static String displayName(final String tess) {
        final String name = new Locale(localeCode(tess)).getDisplayLanguage();
        if (name.isEmpty()) return tess;
        return name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1);
    }

    /** Defaults: English plus the phone's language. */
    static List<String> defaultLanguages() {
        final Set<String> out = new LinkedHashSet<>();
        out.add("eng");
        final String own = Locale.getDefault().getLanguage();
        for (final String l : LANGUAGES) {
            if (localeCode(l).equals(own)) out.add(l);
        }
        return new ArrayList<>(out);
    }

    public static List<String> languages(final Context c) {
        final String v = prefs(c).getString(KEY_LANGS, null);
        if (v == null || v.isEmpty()) return defaultLanguages();
        final List<String> out = new ArrayList<>();
        for (final String l : v.split("\\+")) {
            if (Arrays.asList(LANGUAGES).contains(l)) out.add(l);
        }
        return out.isEmpty() ? defaultLanguages() : out;
    }

    public static void setLanguages(final Context c, final List<String> langs) {
        prefs(c).edit().putString(KEY_LANGS, String.join("+", langs)).apply();
    }
}
