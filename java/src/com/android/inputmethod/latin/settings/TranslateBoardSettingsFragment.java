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

package com.android.inputmethod.latin.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;

import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.translateboard.TranslateBoardSettings;

/** Settings screen for the TranslateBoard translation and emoji search features. */
public final class TranslateBoardSettingsFragment extends SubScreenFragment {
    @Override
    public void onCreate(final Bundle icicle) {
        super.onCreate(icicle);
        addPreferencesFromResource(R.xml.prefs_screen_translateboard);

        final ListPreference target =
                (ListPreference) findPreference(TranslateBoardSettings.PREF_TARGET_LANG);
        final String[] codes = TranslateBoardSettings.sortedLanguages().toArray(new String[0]);
        final String[] names = new String[codes.length];
        for (int i = 0; i < codes.length; i++) {
            names[i] = TranslateBoardSettings.displayName(codes[i]);
        }
        target.setEntries(names);
        target.setEntryValues(codes);
        target.setValue(TranslateBoardSettings.targetLanguage(getActivity()));
        final ListPreference own =
                (ListPreference) findPreference(TranslateBoardSettings.PREF_OWN_LANG);
        own.setEntries(names);
        own.setEntryValues(codes);
        own.setValue(TranslateBoardSettings.ownLanguage(getActivity()));

        final android.preference.MultiSelectListPreference ocr =
                (android.preference.MultiSelectListPreference) findPreference(
                        com.android.inputmethod.latin.translateboard.lens.LensSettings
                                .PREF_OCR_LANGUAGES);
        final String[] ocrCodes =
                com.android.inputmethod.latin.translateboard.lens.LensSettings.LANGUAGES;
        final String[] ocrNames = new String[ocrCodes.length];
        for (int i = 0; i < ocrCodes.length; i++) {
            final String name = com.android.inputmethod.latin.translateboard.lens.LensSettings
                    .displayName(ocrCodes[i]);
            ocrNames[i] = com.android.inputmethod.latin.translateboard.lens.OcrModels
                    .isAvailable(getActivity(), ocrCodes[i])
                    ? name : getString(R.string.lens_settings_download_suffix, name);
        }
        ocr.setEntries(ocrNames);
        ocr.setEntryValues(ocrCodes);
        ocr.setValues(new java.util.HashSet<>(
                com.android.inputmethod.latin.translateboard.lens.LensSettings
                        .languages(getActivity())));
        final Preference clear = findPreference(TranslateBoardSettings.PREF_CACHE_CLEAR);
        clear.setOnPreferenceClickListener(p -> {
            com.android.inputmethod.latin.translateboard.TranslationCache
                    .getInstance(getActivity()).clear();
            android.widget.Toast.makeText(getActivity(), R.string.tb_settings_cache_cleared,
                    android.widget.Toast.LENGTH_SHORT).show();
            refresh();
            return true;
        });
        refresh();
    }

    @Override
    public void onSharedPreferenceChanged(final SharedPreferences prefs, final String key) {
        if (com.android.inputmethod.latin.translateboard.lens.LensSettings.PREF_OCR_LANGUAGES
                .equals(key)) {
            // Download newly chosen languages now, not when the screen is translated.
            com.android.inputmethod.latin.translateboard.lens.OcrModels.downloadInBackground(
                    getActivity());
        }
        if (TranslateBoardSettings.PREF_CACHE.equals(key)) {
            com.android.inputmethod.latin.translateboard.TranslationCache
                    .getInstance(getActivity()).onSettingChanged();
        }
        refresh();
    }

    private void refresh() {
        final Preference clear = findPreference(TranslateBoardSettings.PREF_CACHE_CLEAR);
        if (clear != null) {
            clear.setSummary(getString(R.string.tb_settings_cache_count,
                    com.android.inputmethod.latin.translateboard.TranslationCache
                            .getInstance(getActivity()).size()));
        }
        updateListPreferenceSummaryToCurrentValue(TranslateBoardSettings.PREF_PROVIDER);
        updateListPreferenceSummaryToCurrentValue(TranslateBoardSettings.PREF_TARGET_LANG);
        updateListPreferenceSummaryToCurrentValue(TranslateBoardSettings.PREF_OWN_LANG);
        final String provider = TranslateBoardSettings.provider(getActivity());
        setPreferenceEnabled(TranslateBoardSettings.PREF_LINGVA_URL,
                TranslateBoardSettings.PROVIDER_LINGVA.equals(provider));
        setPreferenceEnabled(TranslateBoardSettings.PREF_LIBRE_URL,
                TranslateBoardSettings.PROVIDER_LIBRE.equals(provider));
        setPreferenceEnabled(TranslateBoardSettings.PREF_LIBRE_KEY,
                TranslateBoardSettings.PROVIDER_LIBRE.equals(provider));
        setPreferenceEnabled(TranslateBoardSettings.PREF_DEEPL_KEY,
                TranslateBoardSettings.PROVIDER_DEEPL.equals(provider));
        for (final String key : new String[] { TranslateBoardSettings.PREF_LINGVA_URL,
                TranslateBoardSettings.PREF_LIBRE_URL }) {
            final Preference p = findPreference(key);
            if (p != null) {
                p.setSummary(getSharedPreferences().getString(key,
                        TranslateBoardSettings.PREF_LINGVA_URL.equals(key)
                                ? TranslateBoardSettings.DEFAULT_LINGVA_URL
                                : TranslateBoardSettings.DEFAULT_LIBRE_URL));
            }
        }
    }
}
