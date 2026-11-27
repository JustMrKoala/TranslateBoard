package com.android.inputmethod.latin.translateboard.lens;

import android.content.Context;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which languages the screen translation (OCR) should recognize. */
public final class LensSettings {
    public static final String PREF_OCR_LANGUAGES = "tb_ocr_languages";

    /** Bundled Tesseract models (see build.gradle). */
    public static final String[] LANGUAGES = {
        "eng", "nld", "deu", "fra", "spa", "ita", "por", "pol", "tur", "rus", "ukr", "ell",
        "ara", "chi_sim", "jpn", "kor",
    };

    private LensSettings() {}

    /** ISO 639-1 language code for a Tesseract code, e.g. "nld" → "nl". */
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
    public static Set<String> defaultLanguages() {
        final Set<String> out = new LinkedHashSet<>();
        out.add("eng");
        final String own = Locale.getDefault().getLanguage();
        for (final String l : LANGUAGES) {
            if (localeCode(l).equals(own)) out.add(l);
        }
        return out;
    }

    /** Selected languages, in the order of {@link #LANGUAGES}. */
    public static List<String> languages(final Context c) {
        final Set<String> set = PreferenceManager.getDefaultSharedPreferences(c)
                .getStringSet(PREF_OCR_LANGUAGES, null);
        final Set<String> chosen = set == null || set.isEmpty() ? defaultLanguages() : set;
        final List<String> out = new ArrayList<>();
        for (final String l : LANGUAGES) {
            if (chosen.contains(l)) out.add(l);
        }
        if (out.isEmpty()) out.add("eng");
        return out;
    }
}
