package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import java.io.File;

/**
 * Invisible activity: asks for permission to capture the screen, lets {@link LensService}
 * grab one frame, then opens {@link ResultActivity}. Being transparent, it is not in the
 * screenshot. Started from the keyboard's translate bar or the quick settings tile.
 */
public final class CaptureActivity extends Activity implements ScreenGrabber.Callback {
    private static final String TAG = "LensCapture";
    private static final int REQUEST_CAPTURE = 1;

    public static Intent intent(final Context c) {
        return new Intent(c, CaptureActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return;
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
            LensService.sListener = this;
            startForegroundService(LensService.startIntent(this, resultCode, data));
        } catch (RuntimeException e) {
            onFailed(String.valueOf(e.getMessage()));
        }
    }

    @Override
    public void onCaptured(final File png) {
        LensService.sListener = null;
        startActivity(ResultActivity.forFile(this, png));
        finishQuietly();
    }

    @Override
    public void onFailed(final String reason) {
        Log.w(TAG, "capture failed: " + reason);
        LensService.sListener = null;
        Toast.makeText(this, getString(R.string.lens_capture_failed) + ": " + reason,
                Toast.LENGTH_LONG).show();
        finishQuietly();
    }

    private void finishQuietly() {
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        if (LensService.sListener == this) LensService.sListener = null;
        super.onDestroy();
    }
}
