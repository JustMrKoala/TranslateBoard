package com.android.inputmethod.latin.translateboard;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Remembers translations per sentence, so the same text is never sent twice. Kept in memory and,
 * unless turned off in the settings, in a private file of the app (least recently used entries
 * are dropped).
 */
public final class TranslationCache {
    private static final String TAG = "TranslationCache";
    static final int MAX_ENTRIES = 3000;
    /** v2: v1 could hold untranslated text from mixed-language requests (1.1.1–1.2.0). */
    private static final String FILE = "translation_cache_v2.json";
    private static final String OLD_FILE = "translation_cache.json";
    private static final long SAVE_DELAY_MS = 2000;

    private static TranslationCache sInstance;

    private final Context mContext;
    private final LinkedHashMap<String, String[]> mMap =
            new LinkedHashMap<String, String[]>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(final Map.Entry<String, String[]> e) {
                    return size() > MAX_ENTRIES;
                }
            };
    private final ScheduledExecutorService mSaver = Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> mPendingSave;
    private boolean mLoaded;

    public static synchronized TranslationCache getInstance(final Context context) {
        if (sInstance == null) sInstance = new TranslationCache(context.getApplicationContext());
        return sInstance;
    }

    private TranslationCache(final Context context) {
        mContext = context;
    }

    static String key(final String provider, final String source, final String target,
            final String text) {
        return provider + '\u0001' + source + '\u0001' + target + '\u0001' + text;
    }

    private File file() {
        return new File(mContext.getFilesDir(), FILE);
    }

    private boolean persistent() {
        return TranslateBoardSettings.cacheEnabled(mContext);
    }

    private void ensureLoaded() {
        if (mLoaded) return;
        mLoaded = true;
        //noinspection ResultOfMethodCallIgnored
        new File(mContext.getFilesDir(), OLD_FILE).delete();
        if (!persistent()) return;
        final File f = file();
        if (!f.exists()) return;
        try {
            final JSONArray all = new JSONArray(
                    new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < all.length(); i++) {
                final JSONArray e = all.getJSONArray(i);
                mMap.put(e.getString(0), new String[] {
                        e.getString(1), e.isNull(2) ? null : e.getString(2) });
            }
        } catch (Exception e) {
            Log.w(TAG, "Cannot read cache, starting empty", e);
            mMap.clear();
        }
    }

    /** @return {translation, detectedSource} or null. */
    public synchronized String[] get(final String key) {
        ensureLoaded();
        return mMap.get(key);
    }

    public synchronized void put(final String key, final String translation,
            final String detected) {
        ensureLoaded();
        mMap.put(key, new String[] { translation, detected });
        scheduleSave();
    }

    public synchronized int size() {
        ensureLoaded();
        return mMap.size();
    }

    /** Forgets everything, in memory and on disk. */
    public synchronized void clear() {
        mMap.clear();
        mLoaded = true;
        if (mPendingSave != null) mPendingSave.cancel(false);
        //noinspection ResultOfMethodCallIgnored
        file().delete();
    }

    /** Called when the "remember translations" setting changes. */
    public synchronized void onSettingChanged() {
        if (persistent()) {
            scheduleSave();
        } else {
            if (mPendingSave != null) mPendingSave.cancel(false);
            //noinspection ResultOfMethodCallIgnored
            file().delete();
        }
    }

    private void scheduleSave() {
        if (!persistent()) return;
        if (mPendingSave != null && !mPendingSave.isDone()) return;
        mPendingSave = mSaver.schedule(this::save, SAVE_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    /** Writes the cache now (tests); normally done shortly after a change. */
    synchronized void saveNow() {
        if (mPendingSave != null) mPendingSave.cancel(false);
        save();
    }

    private void save() {
        final List<Map.Entry<String, String[]>> entries;
        synchronized (this) {
            if (!persistent()) return;
            entries = new ArrayList<>(mMap.entrySet());
        }
        final JSONArray all = new JSONArray();
        for (final Map.Entry<String, String[]> e : entries) {
            final JSONArray a = new JSONArray();
            a.put(e.getKey());
            a.put(e.getValue()[0]);
            a.put(e.getValue()[1] == null ? org.json.JSONObject.NULL : e.getValue()[1]);
            all.put(a);
        }
        final File f = file();
        final File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(all.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.w(TAG, "Cannot write cache", e);
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** Test hook: forget the in-memory state so the next access reloads from disk. */
    static synchronized void resetForTest() {
        sInstance = null;
    }
}
