package com.android.inputmethod.latin.translateboard.lens;

import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * On-device OCR with Tesseract. One instance per process: the models stay loaded between uses
 * (loading them is the slowest part), and {@link #prewarm} loads them while the user is still
 * confirming the screen capture.
 */
public final class TesseractOcr implements OcrEngine {
    private static final String TAG = "TesseractOcr";
    private static TesseractOcr sInstance;

    private final Context mContext;
    private final ExecutorService mWarmup = Executors.newSingleThreadExecutor();
    private TessBaseAPI mApi;
    private String mApiLanguages;
    private volatile boolean mRunning;

    public static synchronized TesseractOcr getInstance(final Context context) {
        if (sInstance == null) sInstance = new TesseractOcr(context.getApplicationContext());
        return sInstance;
    }

    private TesseractOcr(final Context context) {
        mContext = context;
        // Free the models when the system needs memory; they are loaded again when needed.
        mContext.registerComponentCallbacks(new ComponentCallbacks2() {
            @Override
            public void onTrimMemory(final int level) {
                if (level >= TRIM_MEMORY_BACKGROUND) release();
            }

            @Override
            public void onConfigurationChanged(final Configuration c) {}

            @Override
            public void onLowMemory() {
                release();
            }
        });
    }

    /** Loads the models for the chosen languages in the background. */
    public void prewarm() {
        final List<String> languages = LensSettings.languages(mContext);
        mWarmup.execute(() -> {
            try {
                api(languages);
            } catch (Exception e) {
                Log.w(TAG, "prewarm", e);
            }
        });
    }

    /** A ready TessBaseAPI for these languages (re-used when they did not change). */
    private synchronized TessBaseAPI api(final List<String> languages) throws Exception {
        final String langs = String.join("+", languages);
        if (mApi != null && langs.equals(mApiLanguages)) return mApi;
        releaseLocked();
        final File base = OcrModels.install(mContext, languages);
        final TessBaseAPI api = new TessBaseAPI();
        if (!api.init(base.getAbsolutePath(), langs, TessBaseAPI.OEM_LSTM_ONLY)) {
            api.recycle();
            throw new IllegalStateException("Tesseract init failed (" + langs + ")");
        }
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
        mApi = api;
        mApiLanguages = langs;
        return api;
    }

    @Override
    public synchronized List<TextBlock> recognize(final Bitmap image, final List<String> languages)
            throws Exception {
        final TessBaseAPI api = api(languages);
        mRunning = true;
        try {
            api.setImage(prepare(image));
            api.getUTF8Text();
            // Word by word: emoji and symbols read as text are left out (see OcrWords).
            final List<OcrWords.Word> words = new ArrayList<>();
            final ResultIterator it = api.getResultIterator();
            if (it == null) return new ArrayList<>();
            final int word = TessBaseAPI.PageIteratorLevel.RIL_WORD;
            it.begin();
            do {
                final String text = it.getUTF8Text(word);
                final Rect r = it.getBoundingRect(word);
                if (text == null || r == null) continue;
                words.add(new OcrWords.Word(text, it.confidence(word), r,
                        it.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_PARA),
                        it.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)));
            } while (it.next(word));
            it.delete();
            final List<TextBlock> out = OcrWords.assemble(words);
            return BlockMerger.finish(out);
        } finally {
            mRunning = false;
            // Drop the image and results, keep the loaded models.
            api.clear();
        }
    }

    @Override
    public void cancel() {
        final TessBaseAPI api = mApi;
        if (api != null && mRunning) api.stop();
    }

    private void release() {
        if (mRunning) return;
        synchronized (this) {
            releaseLocked();
        }
    }

    private void releaseLocked() {
        if (mApi != null) {
            mApi.recycle();
            mApi = null;
            mApiLanguages = null;
        }
    }

    /** Grayscale, and dark-mode screenshots inverted to dark text on a light background. */
    static Bitmap prepare(final Bitmap src) {
        final boolean dark = meanLuminance(src) < 110;
        final ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0);
        if (dark) {
            gray.postConcat(new ColorMatrix(new float[] {
                    -1, 0, 0, 0, 255,
                    0, -1, 0, 0, 255,
                    0, 0, -1, 0, 255,
                    0, 0, 0, 1, 0 }));
        }
        final Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(),
                Bitmap.Config.ARGB_8888);
        final Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(gray));
        new Canvas(out).drawBitmap(src, 0, 0, p);
        return out;
    }

    static int meanLuminance(final Bitmap b) {
        final int step = Math.max(1, Math.min(b.getWidth(), b.getHeight()) / 64);
        long sum = 0;
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += step) {
            for (int x = 0; x < b.getWidth(); x += step) {
                final int c = b.getPixel(x, y);
                sum += (299 * ((c >> 16) & 0xff) + 587 * ((c >> 8) & 0xff) + 114 * (c & 0xff))
                        / 1000;
                n++;
            }
        }
        return n == 0 ? 255 : (int) (sum / n);
    }
}
