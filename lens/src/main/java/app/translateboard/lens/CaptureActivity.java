package app.translateboard.lens;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;

/**
 * Invisible activity: asks for permission to capture the screen, lets {@link CaptureService}
 * grab one frame, then opens {@link ResultActivity}. Being transparent, it is not in the
 * screenshot.
 */
public final class CaptureActivity extends Activity implements CaptureService.Listener {
    private static final int REQUEST_CAPTURE = 1;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return;
        final MediaProjectionManager mpm = getSystemService(MediaProjectionManager.class);
        final Intent consent = Build.VERSION.SDK_INT >= 34
                // Whole screen: the app being translated is not this one.
                ? mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : mpm.createScreenCaptureIntent();
        startActivityForResult(consent, REQUEST_CAPTURE);
        overridePendingTransition(0, 0);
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
        CaptureService.sListener = this;
        startForegroundService(CaptureService.intent(this, resultCode, data));
    }

    @Override
    public void onCaptured(final File png) {
        CaptureService.sListener = null;
        startActivity(ResultActivity.forFile(this, png));
        finishQuietly();
    }

    @Override
    public void onCaptureFailed() {
        CaptureService.sListener = null;
        Toast.makeText(this, R.string.capture_failed, Toast.LENGTH_SHORT).show();
        finishQuietly();
    }

    private void finishQuietly() {
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        if (CaptureService.sListener == this && isFinishing()) CaptureService.sListener = null;
        super.onDestroy();
    }
}
