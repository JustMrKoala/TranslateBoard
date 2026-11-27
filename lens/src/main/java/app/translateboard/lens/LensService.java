package app.translateboard.lens;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.File;

/**
 * Holds the screen capture permission (Android requires a foreground service of type
 * mediaProjection for that).
 *
 * <p>One-shot mode (tile without the floating button): grabs one frame and stops.
 * Bubble mode: shows a floating button on top of all apps and keeps the permission, so every
 * tap translates the screen without asking again, until stopped.
 */
public final class LensService extends Service {
    private static final String TAG = "LensService";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    static final String EXTRA_BUBBLE = "bubble";
    static final String ACTION_STOP = "app.translateboard.lens.STOP";
    private static final String CHANNEL = "capture";
    /** Time for the consent dialog and the notification shade to disappear. */
    static final long SETTLE_AFTER_CONSENT_MS = 500;
    /** Time for the floating button to disappear from the screen. */
    private static final long SETTLE_AFTER_BUBBLE_MS = 150;

    /** One-shot result receiver (CaptureActivity), main thread. */
    static ScreenGrabber.Callback sOneShotListener;
    /** The running bubble session, if any. */
    static LensService sBubbleSession;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private MediaProjection mProjection;
    private ScreenGrabber mGrabber;
    private boolean mBubbleMode;
    private boolean mCapturing;
    private ImageView mBubble;
    private WindowManager.LayoutParams mBubbleParams;

    static boolean isBubbleRunning() {
        return sBubbleSession != null;
    }

    static Intent startIntent(final Context c, final int resultCode, final Intent data,
            final boolean bubble) {
        return new Intent(c, LensService.class)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
                .putExtra(EXTRA_BUBBLE, bubble);
    }

    static void stop(final Context c) {
        c.startService(new Intent(c, LensService.class).setAction(ACTION_STOP));
    }

    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSession();
            return START_NOT_STICKY;
        }
        final boolean bubble = intent != null && intent.getBooleanExtra(EXTRA_BUBBLE, false);
        startForegroundWithNotification(bubble);
        if (mProjection != null) {
            // Already running: a second consent is not needed.
            if (bubble && !mBubbleMode) enterBubbleMode();
            return START_NOT_STICKY;
        }
        final int resultCode = intent == null ? 0
                : intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        final Intent data = intent == null ? null : intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultCode != Activity.RESULT_OK || data == null) {
            failOneShot("no permission");
            stopSession();
            return START_NOT_STICKY;
        }
        try {
            mProjection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(resultCode, data);
            mProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    // Stopped from the system UI (screen sharing chip) or by us.
                    mProjection = null;
                    stopSession();
                }
            }, mHandler);
            mGrabber = new ScreenGrabber(this, mProjection, mHandler);
            mGrabber.start();
        } catch (RuntimeException e) {
            Log.e(TAG, "projection", e);
            failOneShot(String.valueOf(e.getMessage()));
            stopSession();
            return START_NOT_STICKY;
        }
        if (bubble) {
            enterBubbleMode();
        } else {
            mGrabber.grab(SETTLE_AFTER_CONSENT_MS, new ScreenGrabber.Callback() {
                @Override
                public void onCaptured(final File png) {
                    final ScreenGrabber.Callback l = sOneShotListener;
                    stopSession();
                    if (l != null) l.onCaptured(png);
                }

                @Override
                public void onFailed(final String reason) {
                    failOneShot(reason);
                    stopSession();
                }
            });
        }
        return START_NOT_STICKY;
    }

    private void failOneShot(final String reason) {
        final ScreenGrabber.Callback l = sOneShotListener;
        sOneShotListener = null;
        if (l != null) l.onFailed(reason);
    }

    private void startForegroundWithNotification(final boolean bubble) {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW));
        final Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setOngoing(true)
                .setContentTitle(getString(bubble ? R.string.bubble_notification
                        : R.string.capture_notification));
        if (bubble) {
            final PendingIntent stop = PendingIntent.getService(this, 1,
                    new Intent(this, LensService.class).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null,
                    getString(R.string.bubble_stop), stop).build());
            b.setContentText(getString(R.string.bubble_notification_text));
        }
        startForeground(1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    // ---------------------------------------------------------------------------------------
    // Bubble mode

    private void enterBubbleMode() {
        mBubbleMode = true;
        sBubbleSession = this;
        LensTileService.refresh(this);
        if (Settings.canDrawOverlays(this)) showBubble();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showBubble() {
        if (mBubble != null) return;
        final float density = getResources().getDisplayMetrics().density;
        final int size = Math.round(56 * density);
        mBubble = new ImageView(this);
        mBubble.setImageResource(R.drawable.ic_tile);
        mBubble.setBackgroundResource(R.drawable.bg_bubble);
        final int pad = Math.round(14 * density);
        mBubble.setPadding(pad, pad, pad, pad);
        mBubble.setElevation(6 * density);
        mBubble.setContentDescription(getString(R.string.tile_label));
        mBubbleParams = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        mBubbleParams.gravity = Gravity.TOP | Gravity.START;
        mBubbleParams.x = getResources().getDisplayMetrics().widthPixels - size - pad;
        mBubbleParams.y = getResources().getDisplayMetrics().heightPixels / 3;
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        mBubble.setOnTouchListener(new View.OnTouchListener() {
            private float mDownX, mDownY;
            private int mStartX, mStartY;
            private boolean mDragging;

            @Override
            public boolean onTouch(final View v, final MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        mDownX = e.getRawX();
                        mDownY = e.getRawY();
                        mStartX = mBubbleParams.x;
                        mStartY = mBubbleParams.y;
                        mDragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        final float dx = e.getRawX() - mDownX;
                        final float dy = e.getRawY() - mDownY;
                        if (!mDragging && Math.hypot(dx, dy) > slop) mDragging = true;
                        if (mDragging) {
                            mBubbleParams.x = mStartX + Math.round(dx);
                            mBubbleParams.y = mStartY + Math.round(dy);
                            getSystemService(WindowManager.class)
                                    .updateViewLayout(mBubble, mBubbleParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!mDragging) {
                            v.performClick();
                            captureFromBubble();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        getSystemService(WindowManager.class).addView(mBubble, mBubbleParams);
    }

    private void setBubbleVisible(final boolean visible) {
        if (mBubble != null) mBubble.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void captureFromBubble() {
        capture(SETTLE_AFTER_BUBBLE_MS, new ScreenGrabber.Callback() {
            @Override
            public void onCaptured(final File png) {
                // Allowed from the background: we may draw over other apps.
                startActivity(ResultActivity.forFile(LensService.this, png));
            }

            @Override
            public void onFailed(final String reason) {
                Toast.makeText(LensService.this, getString(R.string.capture_failed) + ": "
                        + reason, Toast.LENGTH_LONG).show();
                setBubbleVisible(true);
            }
        });
    }

    /** Captures the screen with the running session (bubble hidden meanwhile). */
    void capture(final long settleMs, final ScreenGrabber.Callback cb) {
        if (mGrabber == null || mCapturing) return;
        mCapturing = true;
        setBubbleVisible(false);
        mGrabber.grab(settleMs, new ScreenGrabber.Callback() {
            @Override
            public void onCaptured(final File png) {
                mCapturing = false;
                cb.onCaptured(png);
            }

            @Override
            public void onFailed(final String reason) {
                mCapturing = false;
                cb.onFailed(reason);
            }
        });
    }

    /** The result screen was closed: show the button again. */
    static void onResultClosed() {
        final LensService s = sBubbleSession;
        if (s != null && !s.mCapturing) s.setBubbleVisible(true);
    }

    private void stopSession() {
        mHandler.removeCallbacksAndMessages(null);
        if (mBubble != null) {
            try {
                getSystemService(WindowManager.class).removeView(mBubble);
            } catch (RuntimeException ignored) {
            }
            mBubble = null;
        }
        if (mGrabber != null) mGrabber.release();
        mGrabber = null;
        if (mProjection != null) {
            final MediaProjection p = mProjection;
            mProjection = null;
            p.stop();
        }
        if (sBubbleSession == this) sBubbleSession = null;
        mBubbleMode = false;
        LensTileService.refresh(this);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (sBubbleSession == this) stopSession();
        super.onDestroy();
    }
}
