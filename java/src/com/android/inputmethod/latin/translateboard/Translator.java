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
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small client for a few translation back ends. All network work happens on a background thread;
 * callbacks are delivered on the main thread.
 */
public final class Translator {
    public interface Callback {
        void onResult(String translation, String detectedSource);
        void onError(String message);
    }

    /** Test hook: replaces the network back end. Returns {translation, detectedSource}. */
    public interface Backend {
        String[] translate(String text, String source, String target) throws Exception;
    }

    public static volatile Backend sTestBackend;

    private static final int TIMEOUT_MS = 10000;
    private static final int MAX_CHARS = 5000;

    private final Context mContext;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    public Translator(final Context context) {
        mContext = context.getApplicationContext();
    }

    /** Results of {@link #translateEach}, on the main thread. */
    public interface EachCallback {
        /** Text {@code index} is translated ({@code detected}: its own source language). */
        void onItem(int index, String translation, String detected);
        /** All done; {@code firstError} is null if every text was translated. */
        void onDone(String firstError);
    }

    /** Parallel requests for {@link #translateEach} (kept low to avoid rate limits). */
    private static final ExecutorService sEachPool = Executors.newFixedThreadPool(2);
    /** Separates texts of one language in a single request (kept by the sentence splitter). */
    static final String GROUP_SEPARATOR = "\n\n";

    /**
     * Translates several independent texts (e.g. chat messages on a screenshot). A screen often
     * mixes languages, and one request with mixed languages is detected as a single language,
     * leaving the others untranslated. So the language of each text is detected on the device
     * first: texts in the same language share one request, texts already in the target language
     * are not sent at all, and texts the device can't classify get a request of their own.
     */
    public void translateEach(final List<String> texts, final String source,
            final String target, final EachCallback callback) {
        final String provider = TranslateBoardSettings.provider(mContext);
        if (texts.isEmpty()) {
            mMainHandler.post(() -> callback.onDone(null));
            return;
        }
        sEachPool.execute(() -> {
            final java.util.LinkedHashMap<String, List<Integer>> groups =
                    new java.util.LinkedHashMap<>();
            final List<Integer> unknown = new ArrayList<>();
            int kept = 0;
            for (int i = 0; i < texts.size(); i++) {
                final String lang = TranslateBoardSettings.AUTO.equals(source)
                        ? LanguageDetector.detect(mContext, texts.get(i)) : source;
                if (lang == null) {
                    unknown.add(i);
                } else if (lang.equals(target)) {
                    // Already in the target language: nothing to translate.
                    final int index = i;
                    mMainHandler.post(() -> callback.onItem(index, texts.get(index), target));
                    kept++;
                } else {
                    groups.computeIfAbsent(lang, k -> new ArrayList<>()).add(i);
                }
            }
            final List<Runnable> jobs = new ArrayList<>();
            final java.util.concurrent.atomic.AtomicInteger left =
                    new java.util.concurrent.atomic.AtomicInteger();
            final String[] firstError = new String[1];
            final Runnable[] finish = new Runnable[1];
            finish[0] = () -> {
                if (left.decrementAndGet() == 0) {
                    mMainHandler.post(() -> callback.onDone(firstError[0]));
                }
            };
            for (final java.util.Map.Entry<String, List<Integer>> g : groups.entrySet()) {
                jobs.add(() -> {
                    try {
                        translateGroup(texts, g.getValue(), g.getKey(), target, provider,
                                callback);
                    } catch (Exception e) {
                        noteError(firstError, e);
                    }
                    finish[0].run();
                });
            }
            for (final int i : unknown) {
                jobs.add(() -> {
                    try {
                        final String[] r = translateCached(clip(texts.get(i)), source, target,
                                provider);
                        mMainHandler.post(() -> callback.onItem(i, r[0], r[1]));
                    } catch (Exception e) {
                        noteError(firstError, e);
                    }
                    finish[0].run();
                });
            }
            if (jobs.isEmpty()) {
                mMainHandler.post(() -> callback.onDone(null));
                return;
            }
            left.set(jobs.size());
            for (final Runnable job : jobs) sEachPool.execute(job);
        });
    }

    /** One request for several texts of the same (detected) language. */
    private void translateGroup(final List<String> texts, final List<Integer> indexes,
            final String lang, final String target, final String provider,
            final EachCallback callback) throws Exception {
        if (indexes.size() > 1) {
            final StringBuilder joined = new StringBuilder();
            for (final int i : indexes) {
                if (joined.length() > 0) joined.append(GROUP_SEPARATOR);
                joined.append(texts.get(i).trim());
            }
            final String[] r = translateCached(clip(joined.toString()), lang, target, provider);
            final String[] parts = r[0].split(GROUP_SEPARATOR, -1);
            if (parts.length == indexes.size()) {
                for (int k = 0; k < parts.length; k++) {
                    final int index = indexes.get(k);
                    final String t = parts[k].trim();
                    mMainHandler.post(() -> callback.onItem(index, t, lang));
                }
                return;
            }
        }
        for (final int i : indexes) {
            final String[] r = translateCached(clip(texts.get(i)), lang, target, provider);
            mMainHandler.post(() -> callback.onItem(i, r[0], lang));
        }
    }

    private void noteError(final String[] firstError, final Exception e) {
        synchronized (firstError) {
            if (firstError[0] == null) firstError[0] = errorMessage(e);
        }
    }

    private static String clip(final String text) {
        return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
    }

    public void translate(final String text, final String source, final String target,
            final Callback callback) {
        final String provider = TranslateBoardSettings.provider(mContext);
        final String input = text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
        mExecutor.execute(() -> {
            try {
                final String[] result = translateCached(input, source, target, provider);
                mMainHandler.post(() -> callback.onResult(result[0], result[1]));
            } catch (Exception e) {
                final String msg = errorMessage(e);
                mMainHandler.post(() -> callback.onError(msg));
            }
        });
    }

    /** A message for the user; for rate limiting it says how long to wait. */
    String errorMessage(final Exception e) {
        if (e instanceof RateLimitedException) {
            final long s = Math.max(1, (((RateLimitedException) e).waitMs + 999) / 1000);
            final String wait = s < 60 ? mContext.getString(
                    com.android.inputmethod.latin.R.string.tb_seconds, s)
                    : mContext.getString(com.android.inputmethod.latin.R.string.tb_minutes,
                            (s + 59) / 60);
            return mContext.getString(com.android.inputmethod.latin.R.string.tb_rate_limited,
                    wait);
        }
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }

    /**
     * Translates sentence by sentence, using {@link TranslationCache} for sentences translated
     * before. All new sentences go to the service in one request.
     */
    private String[] translateCached(final String input, final String source,
            final String target, final String provider) throws Exception {
        final TranslationCache cache = TranslationCache.getInstance(mContext);
        final List<Segmenter.Segment> segs = Segmenter.split(input);
        final String[] out = new String[segs.size()];
        String detected = null;
        final List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < segs.size(); i++) {
            final String text = segs.get(i).text;
            if (text.isEmpty()) {
                out[i] = "";
                continue;
            }
            final String[] hit = cache.get(TranslationCache.key(provider, source, target, text));
            if (hit != null) {
                out[i] = hit[0];
                if (detected == null) detected = hit[1];
            } else {
                missing.add(i);
            }
        }
        if (!missing.isEmpty()) {
            String[] lines = null;
            String fetchedDetected = null;
            if (missing.size() > 1) {
                // One request for all new sentences, one per line.
                final StringBuilder joined = new StringBuilder();
                for (final int i : missing) {
                    if (joined.length() > 0) joined.append('\n');
                    joined.append(segs.get(i).text);
                }
                final String[] r = backend(joined.toString(), source, target, provider);
                final String[] split = r[0].split("\n", -1);
                if (split.length == missing.size()) {
                    lines = split;
                    fetchedDetected = r[1];
                }
            }
            if (lines == null) {
                // A single sentence, or the service merged lines: one request per sentence.
                lines = new String[missing.size()];
                for (int k = 0; k < missing.size(); k++) {
                    final String[] r = backend(segs.get(missing.get(k)).text, source, target,
                            provider);
                    lines[k] = r[0];
                    if (fetchedDetected == null) fetchedDetected = r[1];
                }
            }
            for (int k = 0; k < missing.size(); k++) {
                final int i = missing.get(k);
                out[i] = lines[k].trim();
                // Text returned unchanged although it is in another language was not really
                // translated (e.g. a mixed-language request): don't remember that.
                final boolean suspicious = out[i].equals(segs.get(i).text)
                        && fetchedDetected != null && !fetchedDetected.equals(target)
                        && !"auto".equals(fetchedDetected);
                if (!suspicious) {
                    cache.put(TranslationCache.key(provider, source, target, segs.get(i).text),
                            out[i], fetchedDetected);
                }
            }
            if (fetchedDetected != null) detected = fetchedDetected;
        }
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segs.size(); i++) {
            final Segmenter.Segment seg = segs.get(i);
            sb.append(seg.before).append(out[i]).append(seg.after);
        }
        return new String[] { sb.toString(), detected };
    }

    /** One request to the selected translation service. */
    // --- Rate limiting: after an HTTP 429, send nothing to that service for a while. ---
    static final long FIRST_COOLDOWN_MS = 60_000;
    static final long MAX_COOLDOWN_MS = 30 * 60_000;
    private static final java.util.Map<String, Long> sCooldownUntil = new java.util.HashMap<>();
    private static final java.util.Map<String, Integer> sStrikes = new java.util.HashMap<>();
    /** Test hook: the clock. */
    static java.util.function.LongSupplier sClock = System::currentTimeMillis;

    /** Milliseconds until {@code provider} may be asked again (0 if now). */
    static synchronized long cooldownLeft(final String provider) {
        final Long until = sCooldownUntil.get(provider);
        return until == null ? 0 : Math.max(0, until - sClock.getAsLong());
    }

    private static synchronized long onRateLimited(final String provider, final long hintMs) {
        final int strikes = sStrikes.getOrDefault(provider, 0);
        final long wait = hintMs > 0 ? Math.min(hintMs, MAX_COOLDOWN_MS)
                : Math.min(FIRST_COOLDOWN_MS << Math.min(strikes, 10), MAX_COOLDOWN_MS);
        sStrikes.put(provider, strikes + 1);
        sCooldownUntil.put(provider, sClock.getAsLong() + wait);
        return wait;
    }

    private static synchronized void onSuccess(final String provider) {
        sStrikes.remove(provider);
        sCooldownUntil.remove(provider);
    }

    static synchronized void resetRateLimitsForTest() {
        sStrikes.clear();
        sCooldownUntil.clear();
    }

    private String[] backend(final String text, final String source, final String target,
            final String provider) throws Exception {
        final long left = cooldownLeft(provider);
        if (left > 0) throw new RateLimitedException(left);
        try {
            final String[] r = backendRequest(text, source, target, provider);
            onSuccess(provider);
            return r;
        } catch (RateLimitedException e) {
            throw new RateLimitedException(onRateLimited(provider, e.waitMs));
        }
    }

    private String[] backendRequest(final String text, final String source, final String target,
            final String provider) throws Exception {
        final Backend testBackend = sTestBackend;
        if (testBackend != null) return testBackend.translate(text, source, target);
        switch (provider) {
            case TranslateBoardSettings.PROVIDER_LINGVA:
                return lingva(text, source, target);
            case TranslateBoardSettings.PROVIDER_LIBRE:
                return libre(text, source, target);
            case TranslateBoardSettings.PROVIDER_DEEPL:
                return deepl(text, source, target);
            default:
                return google(text, source, target);
        }
    }

    // --- Google Translate (public "gtx" web endpoint, no key) ---
    static String googleCode(final String code) {
        switch (code) {
            case "zh": return "zh-CN";
            case "he": return "iw";
            case "jv": return "jw";
            case "fil": return "tl";
            default: return code;
        }
    }

    private String[] google(final String text, final String source, final String target)
            throws Exception {
        final String url = "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t"
                + "&sl=" + enc(googleCode(source)) + "&tl=" + enc(googleCode(target));
        final String body = http("POST", url, "application/x-www-form-urlencoded;charset=UTF-8",
                "q=" + enc(text), null);
        final JSONArray root = new JSONArray(body);
        final JSONArray sentences = root.getJSONArray(0);
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sentences.length(); i++) {
            final JSONArray s = sentences.optJSONArray(i);
            if (s != null && !s.isNull(0)) sb.append(s.getString(0));
        }
        final String detected = root.length() > 2 ? root.optString(2, null) : null;
        return new String[] { sb.toString(), TranslateBoardSettings.normalize(detected) };
    }

    // --- Lingva (privacy front end for Google Translate) ---
    private String[] lingva(final String text, final String source, final String target)
            throws Exception {
        final String base = trimSlash(TranslateBoardSettings.stringPref(mContext,
                TranslateBoardSettings.PREF_LINGVA_URL, TranslateBoardSettings.DEFAULT_LINGVA_URL));
        final String url = base + "/api/v1/" + Uri.encode(source) + "/" + Uri.encode(target) + "/"
                + Uri.encode(text);
        final JSONObject o = new JSONObject(http("GET", url, null, null, null));
        if (o.has("error")) throw new IOException(o.getString("error"));
        String detected = null;
        final JSONObject info = o.optJSONObject("info");
        if (info != null) detected = info.optString("detectedSource", null);
        return new String[] { o.getString("translation"), detected };
    }

    // --- LibreTranslate (self-hostable, open source) ---
    private String[] libre(final String text, final String source, final String target)
            throws Exception {
        final String base = trimSlash(TranslateBoardSettings.stringPref(mContext,
                TranslateBoardSettings.PREF_LIBRE_URL, TranslateBoardSettings.DEFAULT_LIBRE_URL));
        final JSONObject req = new JSONObject();
        req.put("q", text);
        req.put("source", source);
        req.put("target", "zh".equals(target) ? "zh-Hans" : target);
        req.put("format", "text");
        final String key = TranslateBoardSettings.stringPref(mContext,
                TranslateBoardSettings.PREF_LIBRE_KEY, "");
        if (!key.isEmpty()) req.put("api_key", key);
        final JSONObject o = new JSONObject(http("POST", base + "/translate",
                "application/json", req.toString(), null));
        if (o.has("error")) throw new IOException(o.getString("error"));
        String detected = null;
        final JSONObject det = o.optJSONObject("detectedLanguage");
        if (det != null) detected = det.optString("language", null);
        return new String[] { o.getString("translatedText"), detected };
    }

    // --- DeepL API (free or pro key) ---
    private static String deeplCode(final String code, final boolean target) {
        if ("no".equals(code)) return "NB";
        if (target && "en".equals(code)) return "EN-GB";
        if (target && "pt".equals(code)) return "PT-PT";
        return code.toUpperCase(Locale.ROOT);
    }

    private String[] deepl(final String text, final String source, final String target)
            throws Exception {
        final String key = TranslateBoardSettings.stringPref(mContext,
                TranslateBoardSettings.PREF_DEEPL_KEY, "");
        if (key.isEmpty()) throw new IOException("DeepL API key missing (settings)");
        final String host = key.endsWith(":fx") ? "https://api-free.deepl.com"
                : "https://api.deepl.com";
        final StringBuilder form = new StringBuilder();
        form.append("text=").append(enc(text))
                .append("&target_lang=").append(enc(deeplCode(target, true)));
        if (!TranslateBoardSettings.AUTO.equals(source)) {
            form.append("&source_lang=").append(enc(deeplCode(source, false)));
        }
        final JSONObject o = new JSONObject(http("POST", host + "/v2/translate",
                "application/x-www-form-urlencoded", form.toString(), "DeepL-Auth-Key " + key));
        final JSONObject t = o.getJSONArray("translations").getJSONObject(0);
        final String detected = t.optString("detected_source_language", null);
        return new String[] { t.getString("text"),
                detected == null ? null : detected.toLowerCase(Locale.ROOT) };
    }

    // --- helpers ---
    private static String enc(final String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static String trimSlash(final String s) {
        String r = s;
        while (r.endsWith("/")) r = r.substring(0, r.length() - 1);
        if (!r.startsWith("http://") && !r.startsWith("https://")) r = "https://" + r;
        return r;
    }

    /** Retry-After header (seconds or an HTTP date), or -1. */
    static long retryAfterMs(final HttpURLConnection conn) {
        final String v = conn.getHeaderField("Retry-After");
        if (v == null) return -1;
        try {
            return Long.parseLong(v.trim()) * 1000L;
        } catch (NumberFormatException e) {
            final long date = conn.getHeaderFieldDate("Retry-After", -1);
            return date > 0 ? Math.max(0, date - System.currentTimeMillis()) : -1;
        }
    }

    private static String http(final String method, final String url, final String contentType,
            final String body, final String authorization) throws IOException {
        final HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) TranslateBoard");
            if (authorization != null) conn.setRequestProperty("Authorization", authorization);
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", contentType);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            final int code = conn.getResponseCode();
            final InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            final String response = is == null ? "" : readAll(is);
            if (code >= 400) {
                String msg = "HTTP " + code;
                if (code == 429) throw new RateLimitedException(retryAfterMs(conn));
                try {
                    final JSONObject err = new JSONObject(response);
                    msg += ": " + err.optString("error", err.optString("message", ""));
                } catch (Exception ignored) {
                    // Not JSON.
                }
                throw new IOException(msg);
            }
            return response;
        } finally {
            conn.disconnect();
        }
    }

    private static String readAll(final InputStream is) throws IOException {
        try (InputStream in = is) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }
}
