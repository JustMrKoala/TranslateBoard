package app.translateboard.lens;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import java.io.File;

/**
 * Invisible activity started by the tile (or the app): captures the screen and opens
 * {@link ResultActivity}. Uses the floating button's session when it runs (no new consent);
 * otherwise asks for permission and grabs one frame. Being transparent, it is not in the
 * screenshot.
 *
 * <p>With {@link #EXTRA_START_BUBBLE}, it only asks for permission and starts the floating
 * button.
 */
public final class CaptureActivity extends Activity implements ScreenGrabber.Callback {
    private static final String TAG = "LensCapture";
    static final String EXTRA_START_BUBBLE = "start_bubble";
    private static final int REQUEST_CAPTURE = 1;
    private boolean mStartBubble;

    static Intent startBubbleIntent(final android.content.Context c) {
        return new Intent(c, CaptureActivity.class).putExtra(EXTRA_START_BUBBLE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return;
        mStartBubble = getIntent().getBooleanExtra(EXTRA_START_BUBBLE, false);
        final LensService session = LensService.sBubbleSession;
        if (session != null && !mStartBubble) {
            session.capture(LensService.SETTLE_AFTER_CONSENT_MS, this);
            return;
        }
        try {
            final MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
            final Intent consent = Build.VERSION.SDK_INT >= 34
                    // Whole screen: the app being translated is not this one.
                    ? mpm.createScreenCaptureIntent(
                            MediaProjectionConfig.createConfigForDefaultDisplay())
                    : mpm.createScreenCaptureIntent();
            startActivityForResult(consent, REQUEST_CAPTURE);
            overridePendingTransition(0, 0);
        } catch (RuntimeException e) {
            onFailed(String.valueOf(e.getMessage()));
        }
    }

    @Override
    protected void onActivityResult(final int requestCode, final int resultCode,
            final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            finishQuietly();
            return;
        }
        try {
            if (mStartBubble) {
                startForegroundService(LensService.startIntent(this, resultCode, data, true));
                finishQuietly();
            } else {
                LensService.sOneShotListener = this;
                startForegroundService(LensService.startIntent(this, resultCode, data, false));
            }
        } catch (RuntimeException e) {
            onFailed(String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void onCaptured(final File png) {
        LensService.sOneShotListener = null;
        startActivity(ResultActivity.forFile(this, png));
        finishQuietly();
    }

    @Override
    public void onFailed(final String reason) {
        Log.w(TAG, "capture failed: " + reason);
        LensService.sOneShotListener = null;
        Toast.makeText(this, getString(R.string.capture_failed) + ": " + reason,
                Toast.LENGTH_LONG).show();
        LensService.onResultClosed();
        finishQuietly();
    }

    private void finishQuietly() {
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        if (LensService.sOneShotListener == this) LensService.sOneShotListener = null;
        super.onDestroy();
    }
}
