package app.translateboard.lens;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/**
 * Holds the screen capture permission just long enough to grab one frame of the whole screen.
 * Android requires a foreground service of type mediaProjection for this.
 */
public final class CaptureService extends Service {
    private static final String TAG = "LensCapture";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL = "capture";
    /** Time for the consent dialog and the notification shade to disappear. */
    private static final long SETTLE_MS = 450;
    private static final long TIMEOUT_MS = 4000;

    /** Receives the result on the main thread. */
    interface Listener {
        void onCaptured(File png);
        void onCaptureFailed();
    }

    static Listener sListener;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private MediaProjection mProjection;
    private VirtualDisplay mDisplay;
    private ImageReader mReader;
    private boolean mDone;

    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        startForegroundWithNotification();
        final int resultCode = intent == null ? 0
                : intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        final Intent data = intent == null ? null : intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultCode != Activity.RESULT_OK || data == null) {
            finish(null);
            return START_NOT_STICKY;
        }
        try {
            final MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
            mProjection = mpm.getMediaProjection(resultCode, data);
            mProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    if (!mDone) finish(null);
                }
            }, mHandler);
        } catch (RuntimeException e) {
            Log.e(TAG, "getMediaProjection", e);
            finish(null);
            return START_NOT_STICKY;
        }
        mHandler.postDelayed(this::startCapture, SETTLE_MS);
        mHandler.postDelayed(() -> finish(null), SETTLE_MS + TIMEOUT_MS);
        return START_NOT_STICKY;
    }

    private void startForegroundWithNotification() {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW));
        final Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(getString(R.string.capture_notification))
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    private void startCapture() {
        if (mDone || mProjection == null) return;
        final Rect bounds;
        final int dpi;
        final WindowManager wm = getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bounds = wm.getMaximumWindowMetrics().getBounds();
        } else {
            final DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            bounds = new Rect(0, 0, dm.widthPixels, dm.heightPixels);
        }
        dpi = getResources().getDisplayMetrics().densityDpi;
        final int w = bounds.width();
        final int h = bounds.height();
        mReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
        mReader.setOnImageAvailableListener(reader -> {
            if (mDone) return;
            final Image image = reader.acquireLatestImage();
            if (image == null) return;
            try {
                final Bitmap bitmap = toBitmap(image, w, h);
                final File out = new File(getCacheDir(), "capture.png");
                try (FileOutputStream os = new FileOutputStream(out)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                }
                finish(out);
            } catch (Exception e) {
                Log.e(TAG, "capture", e);
                finish(null);
            } finally {
                image.close();
            }
        }, mHandler);
        mDisplay = mProjection.createVirtualDisplay("TranslateBoardLens", w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, mReader.getSurface(), null,
                mHandler);
    }

    static Bitmap toBitmap(final Image image, final int w, final int h) {
        final Image.Plane plane = image.getPlanes()[0];
        final ByteBuffer buffer = plane.getBuffer();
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

    private void finish(final File result) {
        if (mDone) return;
        mDone = true;
        mHandler.removeCallbacksAndMessages(null);
        if (mDisplay != null) mDisplay.release();
        if (mReader != null) mReader.close();
        if (mProjection != null) mProjection.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        final Listener l = sListener;
        if (l != null) {
            if (result != null) l.onCaptured(result);
            else l.onCaptureFailed();
        }
    }

    static Intent intent(final Context c, final int resultCode, final Intent data) {
        return new Intent(c, CaptureService.class)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data);
    }
}
