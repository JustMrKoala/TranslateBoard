package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** On-device OCR with Tesseract (models bundled in assets/tessdata). */
public final class TesseractOcr implements OcrEngine {
    private final Context mContext;
    private volatile TessBaseAPI mApi;

    public TesseractOcr(final Context context) {
        mContext = context.getApplicationContext();
    }

    /** Copies the models out of the APK once; Tesseract needs real files. */
    private File installModels(final List<String> languages) throws IOException {
        final File base = new File(mContext.getFilesDir(), "ocr");
        final File dir = new File(base, "tessdata");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdir " + dir);
        final long apkTime = apkUpdateTime();
        for (final String lang : languages) {
            final File f = new File(dir, lang + ".traineddata");
            if (f.length() > 0 && f.lastModified() >= apkTime) continue;
            final File tmp = new File(dir, lang + ".tmp");
            try (InputStream in = mContext.getAssets().open("tessdata/" + lang + ".traineddata");
                 OutputStream out = new FileOutputStream(tmp)) {
                final byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (!tmp.renameTo(f)) throw new IOException("rename " + f);
        }
        return base;
    }

    private long apkUpdateTime() {
        try {
            return mContext.getPackageManager()
                    .getPackageInfo(mContext.getPackageName(), 0).lastUpdateTime;
        } catch (Exception e) {
            return 0;
        }
    }

    @Override
    public List<TextBlock> recognize(final Bitmap image, final List<String> languages)
            throws Exception {
        final File base = installModels(languages);
        final TessBaseAPI api = new TessBaseAPI();
        mApi = api;
        try {
            if (!api.init(base.getAbsolutePath(), String.join("+", languages),
                    TessBaseAPI.OEM_LSTM_ONLY)) {
                throw new IllegalStateException("Tesseract init failed");
            }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
            api.setImage(prepare(image));
            api.getUTF8Text();
            final List<TextBlock> out = new ArrayList<>();
            final ResultIterator it = api.getResultIterator();
            if (it == null) return out;
            final int level = TessBaseAPI.PageIteratorLevel.RIL_PARA;
            it.begin();
            do {
                final String text = it.getUTF8Text(level);
                final Rect r = it.getBoundingRect(level);
                if (text != null && r != null && it.confidence(level) >= 40f) {
                    final String t = TextCleanup.clean(text);
                    if (!t.isEmpty()) {
                        out.add(new TextBlock(r, t, r.height() / TextCleanup.lineCount(text)));
                    }
                }
            } while (it.next(level));
            it.delete();
            return BlockMerger.finish(out);
        } finally {
            mApi = null;
            api.recycle();
        }
    }

    @Override
    public void cancel() {
        final TessBaseAPI api = mApi;
        if (api != null) api.stop();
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
