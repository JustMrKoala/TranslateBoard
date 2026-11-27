package com.android.inputmethod.latin.translateboard.lens;

import android.content.Context;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which languages the screen translation (OCR) should recognize. */
public final class LensSettings {
    public static final String PREF_OCR_LANGUAGES = "tb_ocr_languages";

    /** Tesseract models inside the APK (see build.gradle). */
    public static final String[] BUNDLED = {
        "eng", "nld", "deu", "fra", "spa", "ita", "por", "pol", "tur", "rus", "ukr", "ell",
        "ara", "chi_sim", "jpn", "kor",
    };

    /** Downloaded from tessdata_fast when the user turns them on. */
    public static final String[] DOWNLOADABLE = {
        "fry", "afr", "sqi", "amh", "hye", "aze", "eus", "bel", "ben", "bos", "bul", "cat",
        "chi_tra", "hrv", "ces", "dan", "est", "fil", "fin", "glg", "kat", "guj", "heb", "hin",
        "hun", "isl", "ind", "gle", "kan", "kaz", "khm", "lao", "lav", "lit", "ltz", "mkd",
        "msa", "mal", "mlt", "mar", "mya", "nep", "nor", "fas", "pan", "ron", "srp", "sin",
        "slk", "slv", "swa", "swe", "tam", "tel", "tha", "urd", "uzb", "vie", "cym", "yor",
    };

    /** All languages that can be recognized. */
    public static final String[] LANGUAGES = concat(BUNDLED, DOWNLOADABLE);

    private LensSettings() {}

    private static String[] concat(final String[] a, final String[] b) {
        final String[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    public static boolean isBundled(final String tess) {
        return Arrays.asList(BUNDLED).contains(tess);
    }

    /** BCP 47 tag for a Tesseract code, e.g. "nld" → "nl", "fry" → "fy". */
    public static String localeCode(final String tess) {
        switch (tess) {
            case "chi_sim": return "zh-Hans";
            case "chi_tra": return "zh-Hant";
            case "fil": return "fil";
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
        final String tag = localeCode(tess);
        final Locale l = Locale.forLanguageTag(tag);
        final String name = tag.indexOf('-') > 0 ? l.getDisplayName() : l.getDisplayLanguage();
        if (name.isEmpty()) return tess;
        return name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1);
    }

    /** Defaults: English plus the phone's language. */
    public static Set<String> defaultLanguages() {
        final Set<String> out = new LinkedHashSet<>();
        out.add("eng");
        final String own = Locale.getDefault().getLanguage();
        for (final String l : BUNDLED) {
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
