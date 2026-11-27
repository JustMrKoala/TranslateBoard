package com.android.inputmethod.latin.translateboard.lens;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * Tesseract models as files (Tesseract cannot read them from the APK): bundled models are
 * copied out once, others are downloaded from the tessdata_fast repository when needed.
 */
public final class OcrModels {
    static final String BASE_URL =
            "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/";

    /** Test hook: replaces the download. */
    interface Fetcher {
        InputStream open(String lang) throws IOException;
    }

    static volatile Fetcher sTestFetcher;

    private OcrModels() {}

    /** Directory that contains "tessdata/". */
    static File baseDir(final Context c) {
        return new File(c.getFilesDir(), "ocr");
    }

    static File modelFile(final Context c, final String lang) {
        return new File(new File(baseDir(c), "tessdata"), lang + ".traineddata");
    }

    public static boolean isAvailable(final Context c, final String lang) {
        return LensSettings.isBundled(lang) || modelFile(c, lang).length() > 0;
    }

    /** Downloads the chosen languages that are missing, with a toast when done. */
    public static void downloadInBackground(final Context context) {
        final Context app = context.getApplicationContext();
        final List<String> missing = new java.util.ArrayList<>();
        for (final String l : LensSettings.languages(app)) {
            if (!isAvailable(app, l)) missing.add(l);
        }
        if (missing.isEmpty()) return;
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            String error = null;
            try {
                install(app, missing);
            } catch (IOException e) {
                error = String.valueOf(e.getMessage());
            }
            final String err = error;
            main.post(() -> android.widget.Toast.makeText(app, err == null
                    ? app.getString(com.android.inputmethod.latin.R.string.lens_models_downloaded)
                    : app.getString(com.android.inputmethod.latin.R.string
                            .lens_models_download_failed, err),
                    android.widget.Toast.LENGTH_SHORT).show());
        }, "OcrModelDownload").start();
    }

    /** Makes sure all models are present as files; downloads missing ones. Blocking. */
    static File install(final Context context, final List<String> languages) throws IOException {
        final File dir = new File(baseDir(context), "tessdata");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdir " + dir);
        final long apkTime = apkUpdateTime(context);
        for (final String lang : languages) {
            final File f = modelFile(context, lang);
            if (LensSettings.isBundled(lang)) {
                if (f.length() > 0 && f.lastModified() >= apkTime) continue;
                try (InputStream in = context.getAssets().open(
                        "tessdata/" + lang + ".traineddata")) {
                    write(in, f);
                }
            } else if (f.length() == 0) {
                try (InputStream in = download(lang)) {
                    write(in, f);
                }
            }
        }
        return baseDir(context);
    }

    private static InputStream download(final String lang) throws IOException {
        final Fetcher test = sTestFetcher;
        if (test != null) return test.open(lang);
        final HttpURLConnection c = (HttpURLConnection) new URL(
                BASE_URL + lang + ".traineddata").openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        if (c.getResponseCode() != 200) {
            throw new IOException("download " + lang + ": HTTP " + c.getResponseCode());
        }
        return c.getInputStream();
    }

    private static void write(final InputStream in, final File f) throws IOException {
        final File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            final byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (tmp.length() == 0 || !tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw new IOException("write " + f);
        }
    }

    private static long apkUpdateTime(final Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (Exception e) {
            return 0;
        }
    }
}
