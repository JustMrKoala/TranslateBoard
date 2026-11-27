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

import java.util.Locale;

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

    /** Language codes offered for translation (ISO 639-1). */
    public static final String[] LANGUAGES = {
        "nl", "en", "de", "fr", "es", "it", "pt", "pl", "tr", "ar", "zh", "ja", "ko", "ru",
        "uk", "sv", "da", "no", "fi", "el", "cs", "sk", "hu", "ro", "bg", "hr", "id", "hi",
        "he", "th", "vi", "fa",
    };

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

    /** Human readable language name in the user's language, e.g. "Nederlands". */
    public static String displayName(final String code) {
        if (AUTO.equals(code)) return null;
        final Locale locale = Locale.forLanguageTag(code);
        final String name = locale.getDisplayLanguage(Locale.getDefault());
        if (name.isEmpty()) return code;
        return name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1);
    }
}
