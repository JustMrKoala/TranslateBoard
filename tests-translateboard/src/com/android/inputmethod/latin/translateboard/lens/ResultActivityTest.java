package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ResultActivityTest {
    static final class FakeOcr implements OcrEngine {
        @Override
        public List<TextBlock> recognize(Bitmap image, List<String> languages) {
            return Arrays.asList(
                    new TextBlock(new Rect(72, 348, 646, 490), "Hi! How are you doing?"),
                    new TextBlock(new Rect(419, 604, 1010, 642), "Super goed!"),
                    new TextBlock(new Rect(70, 756, 639, 890), "Shall we have lunch?"));
        }

        @Override
        public void cancel() {}
    }

    @After
    public void tearDown() {
        ResultActivity.sEngineOverride = null;
    }

    static File screenshot(String name) throws Exception {
        final String src = System.getProperty("lens.sample", "");
        final File f = new File(RuntimeEnvironment.getApplication().getCacheDir(), name);
        if (!src.isEmpty() && new File(src).exists()) {
            java.nio.file.Files.copy(new File(src).toPath(), f.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return f;
        }
        final Bitmap b = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xffefeae2);
        try (FileOutputStream os = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, os);
        }
        return f;
    }

    private ResultActivity start() throws Exception {
        ResultActivity.sEngineOverride = new FakeOcr();
        final File png = screenshot("capture.png");
        final ActivityController<ResultActivity> c = Robolectric.buildActivity(
                ResultActivity.class, ResultActivity.forFile(
                        RuntimeEnvironment.getApplication(), png)).setup();
        final ResultActivity a = c.get();
        for (int i = 0; i < 100; i++) {
            ShadowLooper.idleMainLooper();
            final ScreenshotView v = a.findViewById(R.id.lens_screenshot);
            if (!v.getBlocks().isEmpty()) break;
            Thread.sleep(20);
        }
        // The screenshot file is removed once loaded.
        assertTrue(!png.exists());
        return a;
    }

    private static void tap(View v, float x, float y) {
        final long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void tapSelectsBubbleAndTranslatesIt() throws Exception {
        final ResultActivity a = start();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        assertEquals(3, view.getBlocks().size());
        final Button translate = a.findViewById(R.id.lens_translate);
        assertEquals(a.getString(R.string.lens_action_translate_all), translate.getText().toString());

        final RectF r = view.viewBounds(view.getBlocks().get(2));
        tap(view, r.centerX(), r.centerY());
        assertEquals(1, view.selectedCount());
        assertEquals(a.getString(R.string.lens_action_translate), translate.getText().toString());

        translate.performClick();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(
                com.android.inputmethod.latin.translateboard.TranslatePopupActivity.class.getName(),
                started.getComponent().getClassName());
        assertEquals("Shall we have lunch?", started.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test
    public void translateAllInReadingOrder() throws Exception {
        final ResultActivity a = start();
        assertEquals("Hi! How are you doing?\n\nSuper goed!\n\nShall we have lunch?",
                a.selectedText());
    }

    @Test
    public void tapOutsideTextDoesNothing() throws Exception {
        final ResultActivity a = start();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        assertEquals(-1, view.blockAt(5, 5));
    }

    @Test
    public void renderPreview() throws Exception {
        final String dir = System.getProperty("lens.screenshots", "");
        org.junit.Assume.assumeTrue(!dir.isEmpty());
        // Boxes as found by Tesseract on the sample (light) chat screenshot.
        ResultActivity.sEngineOverride = new OcrEngine() {
            @Override
            public List<TextBlock> recognize(Bitmap image, List<String> languages) {
                return Arrays.asList(
                        new TextBlock(new Rect(173, 148, 266, 178), "Sofia"),
                        new TextBlock(new Rect(72, 348, 646, 490), "Hi!"),
                        new TextBlock(new Rect(419, 604, 1010, 642), "Super"),
                        new TextBlock(new Rect(70, 756, 639, 890), "Thanks"),
                        new TextBlock(new Rect(72, 1012, 681, 1094), "Conoces"),
                        new TextBlock(new Rect(482, 1216, 1008, 1254), "Ja"),
                        new TextBlock(new Rect(72, 1368, 608, 1450), "Bis"));
            }

            @Override
            public void cancel() {}
        };
        final File png = screenshot("preview.png");
        final ResultActivity a = Robolectric.buildActivity(ResultActivity.class,
                ResultActivity.forFile(RuntimeEnvironment.getApplication(), png)).setup().get();
        for (int i = 0; i < 100; i++) {
            ShadowLooper.idleMainLooper();
            if (!((ScreenshotView) a.findViewById(R.id.lens_screenshot)).getBlocks().isEmpty()) break;
            Thread.sleep(20);
        }
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        final View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
        final RectF r = view.viewBounds(view.getBlocks().get(4));
        tap(view, r.centerX(), r.centerY());
        final Bitmap out = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888);
        root.draw(new android.graphics.Canvas(out));
        try (FileOutputStream os = new FileOutputStream(new File(dir, "lens-result.png"))) {
            out.compress(Bitmap.CompressFormat.PNG, 100, os);
        }
    }

    @Test
    public void bubbleToggleAsksForOverlayPermissionFirst() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
        final ResultActivity a = start();
        a.findViewById(R.id.lens_bubble_toggle).performClick();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                started.getAction());
    }

    @Test
    public void bubbleToggleWithoutSessionAsksForCapturePermission() throws Exception {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
        final ResultActivity a = start();
        a.findViewById(R.id.lens_bubble_toggle).performClick();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(CaptureActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(CaptureActivity.EXTRA_START_BUBBLE, false));
    }
}
