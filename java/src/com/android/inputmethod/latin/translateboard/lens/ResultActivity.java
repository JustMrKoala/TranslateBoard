package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.translateboard.TranslatePopupActivity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shows the screenshot full screen (so it looks like the app underneath), recognizes the text
 * and lets the user tap the text to translate.
 */
public final class ResultActivity extends Activity implements ScreenshotView.Listener {
    static final String EXTRA_FILE = "file";
    /** Test hook. */
    static OcrEngine sEngineOverride;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private OcrEngine mEngine;
    private ScreenshotView mView;
    private TextView mStatus;
    private View mProgress;
    private Button mTranslate;
    private Button mCopy;
    private android.widget.ImageButton mBubbleToggle;
    /** Waiting for "display over other apps" to turn on the floating button. */
    private boolean mWaitingForOverlayPermission;

    static Intent forFile(final Context c, final File png) {
        return new Intent(c, ResultActivity.class).putExtra(EXTRA_FILE, png.getAbsolutePath())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    static Intent forUri(final Context c, final Uri uri) {
        return new Intent(c, ResultActivity.class).setAction(Intent.ACTION_SEND)
                .setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LensService.onResultOpened();
        setContentView(R.layout.lens_activity_result);
        hideSystemBars();
        mView = findViewById(R.id.lens_screenshot);
        mStatus = findViewById(R.id.lens_status);
        mProgress = findViewById(R.id.lens_progress);
        mTranslate = findViewById(R.id.lens_translate);
        mCopy = findViewById(R.id.lens_copy);
        mView.setListener(this);
        findViewById(R.id.lens_close).setOnClickListener(v -> finish());
        mTranslate.setOnClickListener(v -> translate());
        mCopy.setOnClickListener(v -> copy());
        mBubbleToggle = findViewById(R.id.lens_bubble_toggle);
        mBubbleToggle.setOnClickListener(v -> toggleBubble());
        updateBubbleToggle();
        mEngine = sEngineOverride != null ? sEngineOverride : new TesseractOcr(this);

        final Bitmap bitmap = load(getIntent());
        if (bitmap == null) {
            Toast.makeText(this, R.string.lens_capture_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        mView.setBitmap(bitmap);
        recognize(bitmap);
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
            final WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    private Bitmap load(final Intent intent) {
        try {
            final String path = intent.getStringExtra(EXTRA_FILE);
            if (path != null) {
                final Bitmap b = BitmapFactory.decodeFile(path);
                // The screenshot is only kept in memory while this screen is open.
                new File(path).delete();
                return b;
            }
            final Uri uri = Intent.ACTION_SEND.equals(intent.getAction())
                    ? intent.getParcelableExtra(Intent.EXTRA_STREAM) : intent.getData();
            if (uri == null) return null;
            final ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                // Very large photos: keep OCR fast and memory bounded.
                final int max = 3000;
                final int w = info.getSize().getWidth();
                final int h = info.getSize().getHeight();
                if (Math.max(w, h) > max) {
                    final float f = (float) max / Math.max(w, h);
                    decoder.setTargetSize(Math.round(w * f), Math.round(h * f));
                }
            });
        } catch (Exception e) {
            return null;
        }
    }

    private void recognize(final Bitmap bitmap) {
        mProgress.setVisibility(View.VISIBLE);
        mStatus.setText(R.string.lens_recognizing);
        mTranslate.setEnabled(false);
        mCopy.setEnabled(false);
        final List<String> languages = LensSettings.languages(this);
        mExecutor.execute(() -> {
            List<TextBlock> blocks = null;
            String error = null;
            try {
                blocks = mEngine.recognize(bitmap, languages);
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            final List<TextBlock> result = blocks;
            final String err = error;
            mMain.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                onRecognized(result, err);
            });
        });
    }

    void onRecognized(final List<TextBlock> blocks, final String error) {
        mProgress.setVisibility(View.GONE);
        if (blocks == null || blocks.isEmpty()) {
            mStatus.setText(error != null ? getString(R.string.lens_capture_failed) + ": " + error
                    : getString(R.string.lens_no_text_found));
            return;
        }
        mView.setBlocks(blocks);
        mStatus.setText(R.string.lens_hint_tap);
        mMain.postDelayed(() -> mStatus.setVisibility(View.GONE), 3000);
        mTranslate.setEnabled(true);
        mCopy.setEnabled(true);
    }

    @Override
    public void onSelectionChanged(final int selectedCount) {
        mTranslate.setText(selectedCount == 0 ? R.string.lens_action_translate_all
                : R.string.lens_action_translate);
    }

    String selectedText() {
        final StringBuilder sb = new StringBuilder();
        for (final TextBlock b : mView.selectedOrAll()) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(b.text);
        }
        return sb.toString();
    }

    private void translate() {
        final String text = selectedText();
        if (text.isEmpty()) return;
        startActivity(new Intent(this, TranslatePopupActivity.class)
                .setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(TranslatePopupActivity.EXTRA_TEXT, text));
    }

    private void copy() {
        final String text = selectedText();
        if (text.isEmpty()) return;
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(
                android.content.ClipData.newPlainText("text", text));
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, R.string.lens_copied, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Floating button

    @Override
    protected void onResume() {
        super.onResume();
        if (mWaitingForOverlayPermission && android.provider.Settings.canDrawOverlays(this)) {
            mWaitingForOverlayPermission = false;
            enableBubble();
        }
        updateBubbleToggle();
    }

    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
            updateBubbleToggle();
        }
    }

    void updateBubbleToggle() {
        if (mBubbleToggle == null) return;
        final boolean on = LensService.isBubbleEnabled();
        mBubbleToggle.setSelected(on);
        mBubbleToggle.setImageTintList(android.content.res.ColorStateList.valueOf(
                getColor(on ? R.color.lens_box_stroke : android.R.color.white)));
        mBubbleToggle.setContentDescription(getString(on ? R.string.lens_bubble_turn_off
                : R.string.lens_bubble_turn_on));
    }

    private void toggleBubble() {
        if (LensService.isBubbleEnabled()) {
            LensService.sInstance.setBubbleEnabled(false);
            Toast.makeText(this, R.string.lens_bubble_off, Toast.LENGTH_SHORT).show();
            updateBubbleToggle();
            return;
        }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            mWaitingForOverlayPermission = true;
            Toast.makeText(this, R.string.lens_overlay_permission, Toast.LENGTH_LONG).show();
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        enableBubble();
    }

    private void enableBubble() {
        if (LensService.hasSession()) {
            LensService.sInstance.setBubbleEnabled(true);
        } else {
            // E.g. a shared image: ask for screen capture permission first.
            startActivity(CaptureActivity.startBubbleIntent(this));
        }
        Toast.makeText(this, R.string.lens_bubble_on, Toast.LENGTH_LONG).show();
        mMain.postDelayed(this::updateBubbleToggle, 500);
        updateBubbleToggle();
    }

    @Override
    protected void onDestroy() {
        LensService.onResultClosed();
        mEngine.cancel();
        mExecutor.shutdownNow();
        super.onDestroy();
    }
}
