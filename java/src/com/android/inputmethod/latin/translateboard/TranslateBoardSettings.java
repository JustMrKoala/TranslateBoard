/*
 * Copyright (C) 2026 TranslateBoard contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.latin.translateboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Preference keys and accessors for the TranslateBoard additions. */
public final class TranslateBoardSettings {
    public static final String PREF_SHOW_TOOLBAR = "tb_show_toolbar";
    public static final String PREF_PROVIDER = "tb_provider";
    public static final String PREF_LINGVA_URL = "tb_lingva_url";
    public static final String PREF_LIBRE_URL = "tb_libre_url";
    public static final String PREF_LIBRE_KEY = "tb_libre_key";
    public static final String PREF_DEEPL_KEY = "tb_deepl_key";
    public static final String PREF_SOURCE_LANG = "tb_source_lang";
    public static final String PREF_TARGET_LANG = "tb_target_lang";
    /** Language that received text (popup / clipboard) is translated into: your own. */
    public static final String PREF_OWN_LANG = "tb_own_lang";
    /** Remember translations on the device (otherwise only while the app runs). */
    public static final String PREF_CACHE = "tb_cache_translations";
    public static final String PREF_CACHE_CLEAR = "tb_cache_clear";

    public static final String PROVIDER_GOOGLE = "google";
    public static final String PROVIDER_LINGVA = "lingva";
    public static final String PROVIDER_LIBRE = "libretranslate";
    public static final String PROVIDER_DEEPL = "deepl";

    public static final String DEFAULT_LINGVA_URL = "https://lingva.ml";
    public static final String DEFAULT_LIBRE_URL = "https://libretranslate.com";
    public static final String AUTO = "auto";

    /**
     * Language codes offered for translation (BCP 47; what Google Translate supports, e.g.
     * "fy" Frisian). Other services support fewer and report an error for the rest.
     */
    public static final String[] LANGUAGES = {
        "af", "sq", "am", "ar", "hy", "as", "ay", "az", "bm", "eu", "be", "bn", "bho", "bs", "bg",
        "ca", "ceb", "ny", "zh", "zh-TW", "co", "hr", "cs", "da", "dv", "doi", "nl", "en", "eo",
        "et", "ee", "fil", "fi", "fr", "fy", "gl", "ka", "de", "el", "gn", "gu", "ht", "ha", "haw",
        "he", "hi", "hmn", "hu", "is", "ig", "ilo", "id", "ga", "it", "ja", "jv", "kn", "kk", "km",
        "rw", "gom", "ko", "kri", "ku", "ckb", "ky", "lo", "la", "lv", "ln", "lt", "lg", "lb",
        "mk", "mai", "mg", "ms", "ml", "mt", "mi", "mr", "lus", "mn", "my", "ne", "no", "or", "om",
        "ps", "fa", "pl", "pt", "pa", "qu", "ro", "ru", "sm", "sa", "gd", "nso", "sr", "st", "sn",
        "sd", "si", "sk", "sl", "so", "es", "su", "sw", "sv", "tg", "ta", "tt", "te", "th", "ti",
        "ts", "tr", "tk", "ak", "uk", "ur", "ug", "uz", "vi", "cy", "xh", "yi", "yo", "zu",
    };

    private static final String PREF_RECENT_LANGS = "tb_recent_langs";
    private static final int MAX_RECENT = 6;

    private TranslateBoardSettings() {}

    public static SharedPreferences prefs(final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static boolean showToolbar(final Context context) {
        return prefs(context).getBoolean(PREF_SHOW_TOOLBAR, true);
    }

    public static String provider(final Context context) {
        return prefs(context).getString(PREF_PROVIDER, PROVIDER_GOOGLE);
    }

    public static String sourceLanguage(final Context context) {
        return prefs(context).getString(PREF_SOURCE_LANG, AUTO);
    }

    public static String targetLanguage(final Context context) {
        String def = Locale.getDefault().getLanguage();
        // Most people translate their own language into English, and English into theirs.
        def = "en".equals(def) ? "nl" : "en";
        return prefs(context).getString(PREF_TARGET_LANG, def);
    }

    public static boolean cacheEnabled(final Context context) {
        return prefs(context).getBoolean(PREF_CACHE, true);
    }

    public static String ownLanguage(final Context context) {
        String def = Locale.getDefault().getLanguage();
        if (!java.util.Arrays.asList(LANGUAGES).contains(def)) def = "en";
        return prefs(context).getString(PREF_OWN_LANG, def);
    }

    public static void setOwnLanguage(final Context context, final String code) {
        prefs(context).edit().putString(PREF_OWN_LANG, code).apply();
    }

    public static void setLanguages(final Context context, final String source,
            final String target) {
        prefs(context).edit().putString(PREF_SOURCE_LANG, source)
                .putString(PREF_TARGET_LANG, target).apply();
    }

    public static String stringPref(final Context context, final String key, final String def) {
        final String v = prefs(context).getString(key, def);
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }

    /** Human readable language name in the user's language, e.g. "Nederlands", "Fries". */
    public static String displayName(final String code) {
        if (AUTO.equals(code)) return null;
        final String c = normalize(code);
        final Locale locale = Locale.forLanguageTag(c);
        // With a region or script (zh-TW, mni-Mtei) show it too.
        String name = c.indexOf('-') > 0 ? locale.getDisplayName(Locale.getDefault())
                : locale.getDisplayLanguage(Locale.getDefault());
        if (name.isEmpty() || name.equalsIgnoreCase(c)) return c;
        return name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1);
    }

    /** Maps codes some services return (old or service-specific) to ours. */
    public static String normalize(final String code) {
        if (code == null) return null;
        switch (code) {
            case "iw": return "he";
            case "jw": return "jv";
            case "tl": return "fil";
            case "zh-CN": return "zh";
            default: return code;
        }
    }

    /** All languages, sorted by name in the user's language. */
    public static List<String> sortedLanguages() {
        final List<String> out = new ArrayList<>(Arrays.asList(LANGUAGES));
        final java.text.Collator collator = java.text.Collator.getInstance(Locale.getDefault());
        final Map<String, String> names = new HashMap<>();
        for (final String c : out) names.put(c, displayName(c));
        out.sort((a, b) -> collator.compare(names.get(a), names.get(b)));
        return out;
    }

    /** Recently chosen languages, most recent first. */
    public static List<String> recentLanguages(final Context context) {
        final String v = prefs(context).getString(PREF_RECENT_LANGS, "");
        final List<String> out = new ArrayList<>();
        for (final String c : v.split(",")) {
            if (!c.isEmpty() && Arrays.asList(LANGUAGES).contains(c)) out.add(c);
        }
        return out;
    }

    public static void noteLanguageUsed(final Context context, final String code) {
        if (code == null || AUTO.equals(code)) return;
        final List<String> recent = recentLanguages(context);
        recent.remove(code);
        recent.add(0, code);
        while (recent.size() > MAX_RECENT) recent.remove(recent.size() - 1);
        prefs(context).edit().putString(PREF_RECENT_LANGS, String.join(",", recent)).apply();
    }

    /** Recent languages first, then all others by name. */
    public static List<String> languagesForPicker(final Context context) {
        final List<String> out = new ArrayList<>(recentLanguages(context));
        for (final String c : sortedLanguages()) {
            if (!out.contains(c)) out.add(c);
        }
        return out;
    }
}
