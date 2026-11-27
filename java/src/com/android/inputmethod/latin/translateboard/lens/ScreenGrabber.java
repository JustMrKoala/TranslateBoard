package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/**
 * Mirrors the screen into an ImageReader while a MediaProjection is active and hands out the
 * newest frame on request.
 */
final class ScreenGrabber {
    private static final String TAG = "LensGrabber";
    /** If the screen does not change, no new frame arrives; use the newest one after this. */
    private static final long FRAME_WAIT_MS = 400;

    interface Callback {
        void onCaptured(File png);
        void onFailed(String reason);
    }

    private final Context mContext;
    private final MediaProjection mProjection;
    private final Handler mHandler;
    private VirtualDisplay mDisplay;
    private ImageReader mReader;
    private int mWidth;
    private int mHeight;
    private Image mLatest;
    private long mLatestTime;
    private Callback mPending;
    private long mWantFramesAfter;

    ScreenGrabber(final Context context, final MediaProjection projection, final Handler handler) {
        mContext = context;
        mProjection = projection;
        mHandler = handler;
    }

    private Rect screenBounds() {
        final WindowManager wm = mContext.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return wm.getMaximumWindowMetrics().getBounds();
        }
        final DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new Rect(0, 0, dm.widthPixels, dm.heightPixels);
    }

    /** Starts mirroring (or re-sizes after a rotation). */
    void start() {
        final Rect b = screenBounds();
        if (mDisplay != null && b.width() == mWidth && b.height() == mHeight) return;
        mWidth = b.width();
        mHeight = b.height();
        final ImageReader old = mReader;
        closeLatest();
        mReader = ImageReader.newInstance(mWidth, mHeight, PixelFormat.RGBA_8888, 3);
        mReader.setOnImageAvailableListener(this::onImage, mHandler);
        final int dpi = mContext.getResources().getDisplayMetrics().densityDpi;
        if (mDisplay == null) {
            // Only one virtual display may be created per projection (Android 14+).
            mDisplay = mProjection.createVirtualDisplay("TranslateBoardLens", mWidth, mHeight,
                    dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mReader.getSurface(),
                    null, mHandler);
        } else {
            mDisplay.resize(mWidth, mHeight, dpi);
            mDisplay.setSurface(mReader.getSurface());
        }
        if (old != null) old.close();
    }

    private void onImage(final ImageReader reader) {
        final Image image;
        try {
            image = reader.acquireLatestImage();
        } catch (IllegalStateException e) {
            return;
        }
        if (image == null) return;
        closeLatest();
        mLatest = image;
        mLatestTime = SystemClock.uptimeMillis();
        if (mPending != null && mLatestTime >= mWantFramesAfter) deliver();
    }

    /**
     * Captures the screen as it is {@code settleMs} from now (time for our own UI, the shade or
     * a dialog to disappear).
     */
    void grab(final long settleMs, final Callback cb) {
        try {
            start();
        } catch (RuntimeException e) {
            cb.onFailed(String.valueOf(e.getMessage()));
            return;
        }
        mPending = cb;
        mWantFramesAfter = SystemClock.uptimeMillis() + settleMs;
        mHandler.postDelayed(() -> {
            if (mPending == cb && mLatest != null) deliver();
        }, settleMs + FRAME_WAIT_MS);
        mHandler.postDelayed(() -> {
            if (mPending == cb) {
                mPending = null;
                cb.onFailed("no frame");
            }
        }, settleMs + FRAME_WAIT_MS + 2500);
    }

    private void deliver() {
        final Callback cb = mPending;
        mPending = null;
        try {
            final Bitmap bitmap = toBitmap(mLatest, mWidth, mHeight);
            final File out = new File(mContext.getCacheDir(), "capture.png");
            try (FileOutputStream os = new FileOutputStream(out)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
            }
            bitmap.recycle();
            cb.onCaptured(out);
        } catch (Exception e) {
            Log.e(TAG, "capture", e);
            cb.onFailed(String.valueOf(e.getMessage()));
        }
    }

    static Bitmap toBitmap(final Image image, final int w, final int h) {
        final Image.Plane plane = image.getPlanes()[0];
        final ByteBuffer buffer = plane.getBuffer();
        buffer.rewind();
        final int pixelStride = plane.getPixelStride();
        final int rowPadding = plane.getRowStride() - pixelStride * w;
        final Bitmap padded = Bitmap.createBitmap(w + rowPadding / pixelStride, h,
                Bitmap.Config.ARGB_8888);
        padded.copyPixelsFromBuffer(buffer);
        if (padded.getWidth() == w) return padded;
        final Bitmap out = Bitmap.createBitmap(padded, 0, 0, w, h);
        padded.recycle();
        return out;
    }

    private void closeLatest() {
        if (mLatest != null) {
            mLatest.close();
            mLatest = null;
        }
    }

    void release() {
        mPending = null;
        closeLatest();
        if (mDisplay != null) mDisplay.release();
        if (mReader != null) mReader.close();
        mDisplay = null;
        mReader = null;
    }
}
