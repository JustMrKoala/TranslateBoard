package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.io.File;

/**
 * Holds the screen capture permission just long enough to grab one frame. Android requires a
 * foreground service of type mediaProjection for that.
 */
public final class LensService extends Service {
    private static final String TAG = "LensService";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    private static final String CHANNEL = "lens_capture";
    /** Time for the consent dialog, the keyboard and the notification shade to disappear. */
    static final long SETTLE_AFTER_CONSENT_MS = 500;

    /** Result receiver (CaptureActivity), main thread. */
    static ScreenGrabber.Callback sListener;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private MediaProjection mProjection;
    private ScreenGrabber mGrabber;
    private boolean mDone;

    static Intent startIntent(final Context c, final int resultCode, final Intent data) {
        return new Intent(c, LensService.class)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data);
    }

    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        startForegroundWithNotification();
        if (mProjection != null) return START_NOT_STICKY;
        final int resultCode = intent == null ? 0
                : intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        final Intent data = intent == null ? null : intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultCode != Activity.RESULT_OK || data == null) {
            finish(null, "no permission");
            return START_NOT_STICKY;
        }
        try {
            mProjection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(resultCode, data);
            mProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    mProjection = null;
                    finish(null, "stopped");
                }
            }, mHandler);
            mGrabber = new ScreenGrabber(this, mProjection, mHandler);
            mGrabber.start();
        } catch (RuntimeException e) {
            Log.e(TAG, "projection", e);
            finish(null, String.valueOf(e.getMessage()));
            return START_NOT_STICKY;
        }
        mGrabber.grab(SETTLE_AFTER_CONSENT_MS, new ScreenGrabber.Callback() {
            @Override
            public void onCaptured(final File png) {
                finish(png, null);
            }

            @Override
            public void onFailed(final String reason) {
                finish(null, reason);
            }
        });
        return START_NOT_STICKY;
    }

    private void startForegroundWithNotification() {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.lens_capture_channel), NotificationManager.IMPORTANCE_LOW));
        final Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.lens_ic_tile)
                .setOngoing(true)
                .setContentTitle(getString(R.string.lens_capture_notification))
                .build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    private void finish(final File png, final String error) {
        if (mDone) return;
        mDone = true;
        mHandler.removeCallbacksAndMessages(null);
        if (mGrabber != null) mGrabber.release();
        mGrabber = null;
        if (mProjection != null) {
            final MediaProjection p = mProjection;
            mProjection = null;
            p.stop();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        final ScreenGrabber.Callback l = sListener;
        sListener = null;
        if (l != null) {
            if (png != null) l.onCaptured(png);
            else l.onFailed(error);
        }
    }
}
