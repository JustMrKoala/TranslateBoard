package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;


/**
 * Holds the screen capture permission (Android requires a foreground service of type
 * mediaProjection for that).
 *
 * <p>After a capture the permission is kept while the result screen is open. From there the
 * user can turn on a floating translate button: the permission is then kept until the button is
 * turned off, and every tap on the button translates the screen again without asking.
 */
public final class LensService extends Service {
    private static final String TAG = "LensService";
    static final String EXTRA_RESULT_CODE = "result_code";
    static final String EXTRA_RESULT_DATA = "result_data";
    /** Start with the floating button instead of capturing right away. */
    static final String EXTRA_BUBBLE = "bubble";
    static final String ACTION_STOP_BUBBLE = "app.translateboard.keyboard.lens.STOP_BUBBLE";
    private static final String CHANNEL = "lens_capture";
    private static final String PREF_BUBBLE_X = "tb_lens_bubble_x";
    private static final String PREF_BUBBLE_Y = "tb_lens_bubble_y";
    /** Time for the consent dialog, the keyboard and the notification shade to disappear. */
    static final long SETTLE_AFTER_CONSENT_MS = 500;
    /** Time for the floating button to disappear from the screen. */
    private static final long SETTLE_AFTER_BUBBLE_MS = 150;
    /** Stop if the result screen does not open (it keeps the permission alive). */
    private static final long RESULT_OPEN_TIMEOUT_MS = 8000;

    /** First-capture result receiver (CaptureActivity), main thread. */
    static ScreenGrabber.Callback sListener;
    /** The running service, if any (main thread only). */
    static LensService sInstance;
    private static int sOpenResults;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private MediaProjection mProjection;
    private ScreenGrabber mGrabber;
    private boolean mCapturing;
    private boolean mBubbleEnabled;
    private ImageView mBubble;
    private WindowManager.LayoutParams mBubbleParams;
    private final Runnable mStopIfUnused = () -> {
        if (sOpenResults == 0 && !mBubbleEnabled) stopSession();
    };

    static Intent startIntent(final Context c, final int resultCode, final Intent data,
            final boolean bubble) {
        return new Intent(c, LensService.class)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
                .putExtra(EXTRA_BUBBLE, bubble);
    }

    /** True if the screen can be captured without asking again. */
    static boolean hasSession() {
        return sInstance != null && sInstance.mProjection != null;
    }

    static boolean isBubbleEnabled() {
        return sInstance != null && sInstance.mBubbleEnabled;
    }

    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (intent != null && ACTION_STOP_BUBBLE.equals(intent.getAction())) {
            setBubbleEnabled(false);
            return START_NOT_STICKY;
        }
        final boolean bubble = intent != null && intent.getBooleanExtra(EXTRA_BUBBLE, false);
        sInstance = this;
        updateForeground(bubble || mBubbleEnabled);
        if (mProjection != null) {
            if (bubble) setBubbleEnabled(true);
            return START_NOT_STICKY;
        }
        final int resultCode = intent == null ? 0
                : intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        final Intent data = intent == null ? null : intent.getParcelableExtra(EXTRA_RESULT_DATA);
        if (resultCode != Activity.RESULT_OK || data == null) {
            failFirst("no permission");
            stopSession();
            return START_NOT_STICKY;
        }
        try {
            mProjection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(resultCode, data);
            mProjection.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    // Stopped by us or from the system UI (screen sharing chip).
                    mProjection = null;
                    stopSession();
                }
            }, mHandler);
            mGrabber = new ScreenGrabber(this, mProjection, mHandler);
            mGrabber.start();
        } catch (RuntimeException e) {
            Log.e(TAG, "projection", e);
            failFirst(String.valueOf(e.getMessage()));
            stopSession();
            return START_NOT_STICKY;
        }
        if (bubble) {
            setBubbleEnabled(true);
        } else {
            capture(SETTLE_AFTER_CONSENT_MS, new ScreenGrabber.Callback() {
                @Override
                public void onCaptured(final Bitmap png) {
                    final ScreenGrabber.Callback l = sListener;
                    sListener = null;
                    mHandler.postDelayed(mStopIfUnused, RESULT_OPEN_TIMEOUT_MS);
                    if (l != null) l.onCaptured(png);
                }

                @Override
                public void onFailed(final String reason) {
                    failFirst(reason);
                    stopSession();
                }
            });
        }
        return START_NOT_STICKY;
    }

    private void failFirst(final String reason) {
        final ScreenGrabber.Callback l = sListener;
        sListener = null;
        if (l != null) l.onFailed(reason);
    }

    private void updateForeground(final boolean bubble) {
        final NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                getString(R.string.lens_capture_channel), NotificationManager.IMPORTANCE_LOW));
        final Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.lens_ic_tile)
                .setOngoing(true)
                .setContentTitle(getString(bubble ? R.string.lens_bubble_notification
                        : R.string.lens_capture_notification));
        if (bubble) {
            b.setContentText(getString(R.string.lens_bubble_notification_text));
            b.addAction(new Notification.Action.Builder(null, getString(R.string.lens_bubble_stop),
                    PendingIntent.getService(this, 1, new Intent(this, LensService.class)
                            .setAction(ACTION_STOP_BUBBLE), PendingIntent.FLAG_IMMUTABLE))
                    .build());
        }
        startForeground(1, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
    }

    /** Captures the screen with the running session (floating button hidden meanwhile). */
    void capture(final long settleMs, final ScreenGrabber.Callback cb) {
        if (mGrabber == null) {
            cb.onFailed("no session");
            return;
        }
        if (mCapturing) return;
        mCapturing = true;
        setBubbleVisible(false);
        mGrabber.grab(settleMs, new ScreenGrabber.Callback() {
            @Override
            public void onCaptured(final Bitmap png) {
                mCapturing = false;
                cb.onCaptured(png);
            }

            @Override
            public void onFailed(final String reason) {
                mCapturing = false;
                updateBubbleVisibility();
                cb.onFailed(reason);
            }
        });
    }

    // ---------------------------------------------------------------------------------------
    // Result screen lifecycle

    static void onResultOpened() {
        sOpenResults++;
        if (sInstance != null) sInstance.mHandler.removeCallbacks(sInstance.mStopIfUnused);
        if (sInstance != null) sInstance.updateBubbleVisibility();
    }

    static void onResultClosed() {
        sOpenResults = Math.max(0, sOpenResults - 1);
        final LensService s = sInstance;
        if (s == null) return;
        if (sOpenResults == 0 && !s.mBubbleEnabled && !s.mCapturing) {
            s.stopSession();
        } else {
            s.updateBubbleVisibility();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Floating button

    /** Turns the floating button on or off (the permission is kept while it is on). */
    void setBubbleEnabled(final boolean enabled) {
        mBubbleEnabled = enabled;
        updateForeground(enabled);
        if (enabled) {
            if (Settings.canDrawOverlays(this)) showBubble();
            updateBubbleVisibility();
        } else {
            removeBubble();
            if (sOpenResults == 0 && !mCapturing) stopSession();
        }
    }

    private void updateBubbleVisibility() {
        // Hidden while the result screen is shown or a capture runs.
        setBubbleVisible(mBubbleEnabled && sOpenResults == 0 && !mCapturing);
    }

    private void setBubbleVisible(final boolean visible) {
        if (mBubble != null) mBubble.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showBubble() {
        if (mBubble != null) return;
        // Same size and look as the translate key in the suggestion strip.
        final int w = getResources().getDimensionPixelSize(
                R.dimen.config_suggestions_strip_edge_key_width);
        final int h = getResources().getDimensionPixelSize(
                R.dimen.config_suggestions_strip_height);
        final float density = getResources().getDisplayMetrics().density;
        mBubble = new ImageView(this);
        mBubble.setImageResource(R.drawable.ic_tb_translate);
        mBubble.setImageTintList(android.content.res.ColorStateList.valueOf(
                getColor(R.color.lens_bubble_icon)));
        mBubble.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mBubble.setBackgroundResource(R.drawable.lens_bg_bubble);
        mBubble.setElevation(4 * density);
        mBubble.setContentDescription(getString(R.string.lens_translate_screen));
        mBubbleParams = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        mBubbleParams.gravity = Gravity.TOP | Gravity.START;
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        final int screenH = getResources().getDisplayMetrics().heightPixels;
        mBubbleParams.x = Math.min(prefs.getInt(PREF_BUBBLE_X, screenW - w), screenW - w);
        mBubbleParams.y = Math.min(prefs.getInt(PREF_BUBBLE_Y, screenH / 3), screenH - h);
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
                        if (mDragging) {
                            prefs.edit().putInt(PREF_BUBBLE_X, mBubbleParams.x)
                                    .putInt(PREF_BUBBLE_Y, mBubbleParams.y).apply();
                        } else {
                            v.performClick();
                            captureFromBubble();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
        try {
            getSystemService(WindowManager.class).addView(mBubble, mBubbleParams);
        } catch (RuntimeException e) {
            Log.e(TAG, "cannot show floating button", e);
            mBubble = null;
        }
    }

    private void removeBubble() {
        if (mBubble == null) return;
        try {
            getSystemService(WindowManager.class).removeView(mBubble);
        } catch (RuntimeException ignored) {
        }
        mBubble = null;
    }

    private void captureFromBubble() {
        capture(SETTLE_AFTER_BUBBLE_MS, new ScreenGrabber.Callback() {
            @Override
            public void onCaptured(final Bitmap png) {
                // Allowed from the background: the app may draw over other apps.
                startActivity(ResultActivity.forBitmap(LensService.this, png));
            }

            @Override
            public void onFailed(final String reason) {
                Toast.makeText(LensService.this, getString(R.string.lens_capture_failed) + ": "
                        + reason, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------------------------------------------------------------------------------------

    private void stopSession() {
        mHandler.removeCallbacksAndMessages(null);
        removeBubble();
        mBubbleEnabled = false;
        if (mGrabber != null) mGrabber.release();
        mGrabber = null;
        if (mProjection != null) {
            final MediaProjection p = mProjection;
            mProjection = null;
            p.stop();
        }
        if (sInstance == this) sInstance = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (sInstance == this) stopSession();
        super.onDestroy();
    }
}
