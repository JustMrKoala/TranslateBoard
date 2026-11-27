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

    /** Parallel requests for {@link #translateEach}. */
    private static final ExecutorService sEachPool = Executors.newFixedThreadPool(4);

    /**
     * Translates several independent texts (e.g. chat messages on a screenshot), each with its
     * own language detection: one request with a mix of languages would be detected as a single
     * language, leaving the others untranslated. Runs in parallel and uses the cache.
     */
    public void translateEach(final List<String> texts, final String source,
            final String target, final EachCallback callback) {
        final String provider = TranslateBoardSettings.provider(mContext);
        final java.util.concurrent.atomic.AtomicInteger left =
                new java.util.concurrent.atomic.AtomicInteger(texts.size());
        final String[] firstError = new String[1];
        if (texts.isEmpty()) {
            mMainHandler.post(() -> callback.onDone(null));
            return;
        }
        for (int i = 0; i < texts.size(); i++) {
            final int index = i;
            final String text = texts.get(i);
            final String input = text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
            sEachPool.execute(() -> {
                try {
                    final String[] r = translateCached(input, source, target, provider);
                    mMainHandler.post(() -> callback.onItem(index, r[0], r[1]));
                } catch (Exception e) {
                    synchronized (firstError) {
                        if (firstError[0] == null) {
                            firstError[0] = e.getMessage() != null ? e.getMessage()
                                    : e.getClass().getSimpleName();
                        }
                    }
                }
                if (left.decrementAndGet() == 0) {
                    mMainHandler.post(() -> callback.onDone(firstError[0]));
                }
            });
        }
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
                final String msg = e.getMessage() != null ? e.getMessage()
                        : e.getClass().getSimpleName();
                mMainHandler.post(() -> callback.onError(msg));
            }
        });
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
    private String[] backend(final String text, final String source, final String target,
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
                if (code == 429) {
                    throw new IOException(msg + " (rate limited, try again later or choose "
                            + "another translation service in the settings)");
                }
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
