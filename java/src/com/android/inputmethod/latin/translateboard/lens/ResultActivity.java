package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.translateboard.TranslateBoardSettings;
import com.android.inputmethod.latin.translateboard.TranslatePopupActivity;
import com.android.inputmethod.latin.translateboard.Translator;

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
    /** Keeps blocks apart in one translation request (kept by the sentence splitter). */
    static final String BLOCK_SEPARATOR = "\n\n";
    /** Below this OCR confidence a block was probably read in the wrong language/script. */
    static final float POOR_CONFIDENCE = 60f;
    static final String EXTRA_FILE = "file";
    /** Test hook. */
    static OcrEngine sEngineOverride;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private OcrEngine mEngine;
    private ScreenshotView mView;
    private TextView mStatus;
    private View mProgress;
    private Button mShowOriginal;
    private Translator mTranslator;
    private Button mCopy;
    private android.widget.ImageButton mBubbleToggle;
    /** Waiting for "display over other apps" to turn on the floating button. */
    private boolean mWaitingForOverlayPermission;

    static Intent forFile(final Context c, final File png) {
        return new Intent(c, ResultActivity.class).putExtra(EXTRA_FILE, png.getAbsolutePath())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    /** The screenshot is handed over in memory; only the newest one is kept. */
    private static Bitmap sPendingBitmap;
    static final String EXTRA_IN_MEMORY = "in_memory";

    static Intent forBitmap(final Context c, final Bitmap screenshot) {
        sPendingBitmap = screenshot;
        return new Intent(c, ResultActivity.class).putExtra(EXTRA_IN_MEMORY, true)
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
        mShowOriginal = findViewById(R.id.lens_translate);
        mTranslator = new Translator(this);
        mCopy = findViewById(R.id.lens_copy);
        mView.setListener(this);
        findViewById(R.id.lens_close).setOnClickListener(v -> finish());
        mShowOriginal.setOnClickListener(v -> toggleAllOriginal());
        mCopy.setOnClickListener(v -> copy());
        mBubbleToggle = findViewById(R.id.lens_bubble_toggle);
        mBubbleToggle.setOnClickListener(v -> toggleBubble());
        updateBubbleToggle();
        mEngine = sEngineOverride != null ? sEngineOverride : TesseractOcr.getInstance(this);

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
            if (intent.getBooleanExtra(EXTRA_IN_MEMORY, false)) {
                final Bitmap b = sPendingBitmap;
                sPendingBitmap = null;
                if (b != null) return b;
            }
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
        for (final String l : LensSettings.languages(this)) {
            if (!OcrModels.isAvailable(this, l)) {
                mStatus.setText(R.string.lens_downloading_models);
                break;
            }
        }
        mShowOriginal.setEnabled(false);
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
        mCopy.setEnabled(true);
        translateBlocks(blocks);
    }

    /**
     * Translates every block into your own language, each with its own language detection (a
     * screen often mixes languages), and paints each translation as soon as it arrives.
     */
    private void translateBlocks(final List<TextBlock> blocks) {
        mProgress.setVisibility(View.VISIBLE);
        mStatus.setVisibility(View.VISIBLE);
        mStatus.setText(R.string.lens_translating);
        final String target = TranslateBoardSettings.ownLanguage(this);
        final List<String> texts = new java.util.ArrayList<>();
        for (final TextBlock b : blocks) texts.add(b.text);
        mTranslator.translateEach(texts, TranslateBoardSettings.AUTO, target,
                new Translator.EachCallback() {
                    @Override
                    public void onItem(final int index, final String translation,
                            final String detected) {
                        if (isFinishing() || isDestroyed()) return;
                        // No tag for text that already was in your own language.
                        final String tag = detected == null || detected.equals(target)
                                ? null : detected;
                        mView.setTranslation(index, translation.trim(), tag);
                    }

                    @Override
                    public void onDone(final String firstError) {
                        if (isFinishing() || isDestroyed()) return;
                        if (firstError != null && !mView.hasTranslations()) {
                            onTranslationFailed(firstError);
                        } else {
                            onTranslated();
                            // Some texts failed (e.g. rate limited halfway): say why.
                            if (firstError != null) onTranslationFailed(firstError);
                        }
                    }
                });
    }

    private void onTranslated() {
        mProgress.setVisibility(View.GONE);
        mShowOriginal.setEnabled(true);
        updateOriginalButton();
        if (hasPoorlyReadText()) {
            // Probably a language (script) that is not turned on for text recognition.
            mStatus.setText(R.string.lens_hint_poorly_read);
            mStatus.setOnClickListener(v -> openOcrLanguageSettings());
            mMain.postDelayed(() -> mStatus.setVisibility(View.GONE), 8000);
        } else {
            mStatus.setText(R.string.lens_hint_tap_original);
            mMain.postDelayed(() -> mStatus.setVisibility(View.GONE), 3000);
        }
    }

    boolean hasPoorlyReadText() {
        for (final TextBlock b : mView.getBlocks()) {
            if (b.confidence < POOR_CONFIDENCE) return true;
        }
        return false;
    }

    private void openOcrLanguageSettings() {
        startActivity(new Intent(this,
                com.android.inputmethod.latin.settings.SettingsActivity.class)
                .putExtra(android.preference.PreferenceActivity.EXTRA_SHOW_FRAGMENT,
                        com.android.inputmethod.latin.settings.TranslateBoardSettingsFragment
                                .class.getName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void onTranslationFailed(final String message) {
        if (isFinishing() || isDestroyed()) return;
        mProgress.setVisibility(View.GONE);
        mStatus.setVisibility(View.VISIBLE);
        mStatus.setText(getString(R.string.tb_error, message));
    }

    @Override
    public void onBlockLongPressed(final int index) {
        final TextBlock block = mView.getBlocks().get(index);
        startActivity(new Intent(this, TranslatePopupActivity.class)
                .setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(TranslatePopupActivity.EXTRA_TEXT, block.text));
    }

    private void toggleAllOriginal() {
        mView.setAllOriginal(!mView.isAllOriginal());
        updateOriginalButton();
    }

    private void updateOriginalButton() {
        mShowOriginal.setText(mView.isAllOriginal() ? R.string.lens_show_translation
                : R.string.lens_show_original);
    }

    /** What is shown on screen, top to bottom: translations (or originals where shown). */
    String visibleText() {
        final List<TextBlock> blocks = mView.getBlocks();
        final Integer[] order = new Integer[blocks.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> {
            final android.graphics.Rect ra = blocks.get(a).bounds;
            final android.graphics.Rect rb = blocks.get(b).bounds;
            return ra.top != rb.top ? Integer.compare(ra.top, rb.top)
                    : Integer.compare(ra.left, rb.left);
        });
        final StringBuilder sb = new StringBuilder();
        for (final int i : order) {
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(mView.showsTranslation(i) ? mView.translationAt(i) : blocks.get(i).text);
        }
        return sb.toString();
    }

    private void copy() {
        final String text = visibleText();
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
