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
import android.graphics.Paint;
import android.os.LocaleList;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Offline emoji search based on Unicode CLDR annotations (via emojibase-data), bundled as
 * assets/emoji/&lt;lang&gt;.tsv. English is always loaded, plus the languages of the device
 * locales and the active keyboard subtype.
 */
public final class EmojiSearchIndex {
    private static final String TAG = "TB.EmojiSearch";
    private static final String ASSET_DIR = "emoji";
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WORD_SPLIT = Pattern.compile("[\\s\\-_:,.()“”\"']+");

    private static final class Entry {
        final String mEmoji;
        final int mOrder;
        // Normalized labels (full phrases) and individual keywords.
        final ArrayList<String> mLabels = new ArrayList<>(4);
        final ArrayList<String> mWords = new ArrayList<>(24);

        Entry(final String emoji, final int order) {
            mEmoji = emoji;
            mOrder = order;
        }
    }

    private static volatile EmojiSearchIndex sInstance;

    private final Object mLock = new Object();
    private final HashMap<String, Entry> mEntries = new HashMap<>();
    private final Set<String> mLoadedLanguages = new LinkedHashSet<>();
    private final Context mContext;
    private final Paint mPaint = new Paint();
    private final HashMap<String, Boolean> mGlyphCache = new HashMap<>();
    private List<String> mAvailableLanguages;

    private EmojiSearchIndex(final Context context) {
        mContext = context.getApplicationContext();
    }

    public static EmojiSearchIndex getInstance(final Context context) {
        if (sInstance == null) {
            synchronized (EmojiSearchIndex.class) {
                if (sInstance == null) {
                    sInstance = new EmojiSearchIndex(context);
                }
            }
        }
        return sInstance;
    }

    /** Make sure the keyword lists for English, the system languages and {@code extra} exist. */
    public void ensureLoaded(final Locale extra) {
        final LinkedHashSet<String> wanted = new LinkedHashSet<>();
        wanted.add("en");
        final LocaleList locales = LocaleList.getDefault();
        for (int i = 0; i < locales.size(); i++) {
            wanted.add(locales.get(i).getLanguage());
        }
        if (extra != null) {
            wanted.add(extra.getLanguage());
        }
        for (final String lang : wanted) {
            loadLanguage(normalizeLanguage(lang));
        }
    }

    private static String normalizeLanguage(final String lang) {
        // Norwegian Bokmål is shipped as "nb".
        if ("no".equals(lang) || "nn".equals(lang)) return "nb";
        return lang;
    }

    private List<String> availableLanguages() {
        if (mAvailableLanguages == null) {
            final ArrayList<String> langs = new ArrayList<>();
            try {
                final String[] files = mContext.getAssets().list(ASSET_DIR);
                if (files != null) {
                    for (final String f : files) {
                        if (f.endsWith(".tsv")) langs.add(f.substring(0, f.length() - 4));
                    }
                }
            } catch (IOException e) {
                Log.w(TAG, "Cannot list emoji assets", e);
            }
            mAvailableLanguages = langs;
        }
        return mAvailableLanguages;
    }

    private void loadLanguage(final String lang) {
        synchronized (mLock) {
            if (mLoadedLanguages.contains(lang) || !availableLanguages().contains(lang)) {
                return;
            }
            mLoadedLanguages.add(lang);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    mContext.getAssets().open(ASSET_DIR + "/" + lang + ".tsv"),
                    StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    final String[] cols = line.split("\t", -1);
                    if (cols.length < 4) continue;
                    final String emoji = cols[0];
                    Entry entry = mEntries.get(emoji);
                    if (entry == null) {
                        int order;
                        try {
                            order = Integer.parseInt(cols[1]);
                        } catch (NumberFormatException e) {
                            order = Integer.MAX_VALUE;
                        }
                        entry = new Entry(emoji, order);
                        mEntries.put(emoji, entry);
                    }
                    final String label = normalize(cols[2]);
                    if (!label.isEmpty()) {
                        entry.mLabels.add(label);
                        addWords(entry, label);
                    }
                    if (!cols[3].isEmpty()) {
                        for (final String tag : cols[3].split("\\|")) {
                            final String t = normalize(tag);
                            if (t.isEmpty()) continue;
                            if (!entry.mWords.contains(t)) entry.mWords.add(t);
                            if (t.indexOf(' ') >= 0) addWords(entry, t);
                        }
                    }
                }
            } catch (IOException e) {
                Log.w(TAG, "Cannot load emoji keywords for " + lang, e);
            }
        }
    }

    private static void addWords(final Entry entry, final String phrase) {
        for (final String w : WORD_SPLIT.split(phrase)) {
            if (!w.isEmpty() && !entry.mWords.contains(w)) entry.mWords.add(w);
        }
    }

    static String normalize(final String s) {
        final String lower = s.toLowerCase(Locale.ROOT).trim();
        return COMBINING_MARKS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD))
                .replaceAll("");
    }

    // Robolectric has no emoji font; tests disable the glyph check.
    static boolean sSkipGlyphCheck = false;

    private boolean canRender(final String emoji) {
        if (sSkipGlyphCheck) return true;
        Boolean ok = mGlyphCache.get(emoji);
        if (ok == null) {
            ok = mPaint.hasGlyph(emoji);
            mGlyphCache.put(emoji, ok);
        }
        return ok;
    }

    private static int scoreToken(final Entry e, final String token, final boolean substring) {
        int best = 0;
        for (final String w : e.mWords) {
            if (w.equals(token)) return 4;
            if (w.startsWith(token)) best = Math.max(best, 3);
            else if (substring && token.length() >= 3 && w.contains(token)) {
                best = Math.max(best, 1);
            }
        }
        return best;
    }

    /** Returns up to {@code limit} emojis matching all words of {@code query}, best first. */
    public List<String> search(final String query, final int limit) {
        // Whole words and word prefixes first; substrings ("hart" in "chart") only as fallback.
        final List<String> result = search(query, limit, false);
        return result.isEmpty() ? search(query, limit, true) : result;
    }

    private List<String> search(final String query, final int limit, final boolean substring) {
        final String q = normalize(query);
        if (q.isEmpty()) return Collections.emptyList();
        final String[] tokens = WORD_SPLIT.split(q);
        final ArrayList<long[]> scored = new ArrayList<>();
        final ArrayList<Entry> matches = new ArrayList<>();
        synchronized (mLock) {
            for (final Entry e : mEntries.values()) {
                int total = 0;
                boolean all = true;
                for (final String token : tokens) {
                    if (token.isEmpty()) continue;
                    final int s = scoreToken(e, token, substring);
                    if (s == 0) {
                        all = false;
                        break;
                    }
                    total += s;
                }
                if (!all) continue;
                for (final String label : e.mLabels) {
                    if (label.equals(q)) {
                        total += 6;
                        break;
                    } else if (label.startsWith(q)) {
                        total += 2;
                        break;
                    }
                }
                if (!canRender(e.mEmoji)) continue;
                scored.add(new long[] { total, e.mOrder, matches.size() });
                matches.add(e);
            }
        }
        Collections.sort(scored, (a, b) -> {
            if (a[0] != b[0]) return Long.compare(b[0], a[0]);
            return Long.compare(a[1], b[1]);
        });
        final ArrayList<String> result = new ArrayList<>(Math.min(limit, scored.size()));
        for (int i = 0; i < scored.size() && result.size() < limit; i++) {
            result.add(matches.get((int) scored.get(i)[2]).mEmoji);
        }
        return result;
    }
}
