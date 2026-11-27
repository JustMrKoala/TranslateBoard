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
                    new TextBlock(new Rect(72, 348, 646, 490), "Hi, how are you doing?"),
                    new TextBlock(new Rect(419, 604, 1010, 642), "Super goed!"),
                    new TextBlock(new Rect(70, 756, 639, 890), "Shall we have lunch?"));
        }

        @Override
        public void cancel() {}
    }

    /** Requests sent to the (fake) translation service. */
    final java.util.List<String> mRequests =
            java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    @org.junit.Before
    public void setUp() {
        com.android.inputmethod.latin.translateboard.TranslationCache.getInstance(
                RuntimeEnvironment.getApplication()).clear();
        com.android.inputmethod.latin.translateboard.Translator.sTestBackend =
                (text, source, target) -> {
                    mRequests.add(text);
                    final StringBuilder sb = new StringBuilder();
                    for (final String line : text.split("\n", -1)) {
                        if (sb.length() > 0) sb.append("\n");
                        sb.append(line.isEmpty() ? "" : "NL(" + line + ")");
                    }
                    return new String[] { sb.toString(), "en" };
                };
    }

    @After
    public void tearDown() {
        ResultActivity.sEngineOverride = null;
        com.android.inputmethod.latin.translateboard.Translator.sTestBackend = null;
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
        for (int i = 0; i < 200; i++) {
            ShadowLooper.idleMainLooper();
            final ScreenshotView v = a.findViewById(R.id.lens_screenshot);
            if (!v.getBlocks().isEmpty() && v.hasTranslations()) break;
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
    public void translationsArePaintedOverTheText() throws Exception {
        final ResultActivity a = start();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        assertEquals(3, view.getBlocks().size());
        assertEquals("NL(Hi, how are you doing?)", view.translationAt(0));
        assertEquals("NL(Super goed!)", view.translationAt(1));
        assertEquals("NL(Shall we have lunch?)", view.translationAt(2));
        // One request per message: each gets its own language detection.
        assertEquals(3, mRequests.size());
        for (int i = 0; i < 3; i++) assertTrue(view.showsTranslation(i));
        assertEquals("NL(Hi, how are you doing?)\n\nNL(Super goed!)\n\nNL(Shall we have lunch?)",
                a.visibleText());
    }

    @Test
    public void tapShowsOriginalOfThatText() throws Exception {
        final ResultActivity a = start();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        final RectF r = view.viewBounds(view.getBlocks().get(2));
        tap(view, r.centerX(), r.centerY());
        assertTrue(!view.showsTranslation(2));
        assertTrue(view.showsTranslation(0));
        assertEquals("NL(Hi, how are you doing?)\n\nNL(Super goed!)\n\nShall we have lunch?",
                a.visibleText());
        tap(view, r.centerX(), r.centerY());
        assertTrue(view.showsTranslation(2));
    }

    @Test
    public void originalButtonSwitchesEverything() throws Exception {
        final ResultActivity a = start();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        final Button original = a.findViewById(R.id.lens_translate);
        assertEquals(a.getString(R.string.lens_show_original), original.getText().toString());
        original.performClick();
        for (int i = 0; i < 3; i++) assertTrue(!view.showsTranslation(i));
        assertEquals(a.getString(R.string.lens_show_translation), original.getText().toString());
        original.performClick();
        for (int i = 0; i < 3; i++) assertTrue(view.showsTranslation(i));
    }

    @Test
    public void longPressOpensDetails() throws Exception {
        final ResultActivity a = start();
        a.onBlockLongPressed(1);
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(
                com.android.inputmethod.latin.translateboard.TranslatePopupActivity.class.getName(),
                started.getComponent().getClassName());
        assertEquals("Super goed!", started.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test
    public void backgroundColourIsSampledAroundTheText() {
        final Bitmap b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xff0b141a);
        final android.graphics.Canvas c = new android.graphics.Canvas(b);
        final android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(0xff005c4b); // bubble
        c.drawRect(20, 20, 180, 80, p);
        p.setColor(0xffe9edef); // "text"
        c.drawRect(40, 40, 160, 60, p);
        final int bg = ScreenshotView.sampleBackground(b, new Rect(38, 38, 162, 62));
        assertEquals(0xff005c4b, bg);
        assertTrue(ScreenshotView.isDark(bg));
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
                        new TextBlock(new Rect(72, 348, 646, 490), "Hi! How are you doing? I just arrived in Barcelona and the weather is amazing.", 47),
                        new TextBlock(new Rect(419, 604, 1010, 642), "Super goed! Veel plezier daar", 38),
                        new TextBlock(new Rect(70, 756, 639, 890), "Thanks! Shall we have lunch together tomorrow when I'm back?", 45),
                        new TextBlock(new Rect(72, 1012, 681, 1094), "¿Conoces un buen restaurante cerca de la estación?", 41),
                        new TextBlock(new Rect(482, 1216, 1008, 1254), "Ja, ik stuur je zo een linkje", 38),
                        new TextBlock(new Rect(72, 1368, 608, 1450), "Bis morgen! Ich freue mich schon sehr.", 41));
            }

            @Override
            public void cancel() {}
        };
        final java.util.Map<String, String> nl = new java.util.HashMap<>();
        nl.put("Hi!", "Hoi!");
        nl.put("How are you doing?", "Hoe gaat het met je?");
        nl.put("I just arrived in Barcelona and the weather is amazing.",
                "Ik ben net in Barcelona aangekomen en het weer is geweldig.");
        nl.put("Thanks!", "Bedankt!");
        nl.put("Shall we have lunch together tomorrow when I'm back?",
                "Zullen we morgen samen lunchen als ik terug ben?");
        nl.put("¿Conoces un buen restaurante cerca de la estación?",
                "Ken je een goed restaurant in de buurt van het station?");
        nl.put("Bis morgen!", "Tot morgen!");
        nl.put("Ich freue mich schon sehr.", "Ik verheug me er al erg op.");
        com.android.inputmethod.latin.translateboard.Translator.sTestBackend =
                (text, source, target) -> {
                    final StringBuilder sb = new StringBuilder();
                    for (final String line : text.split("\n", -1)) {
                        if (sb.length() > 0) sb.append("\n");
                        sb.append(nl.getOrDefault(line, line));
                    }
                    return new String[] { sb.toString(), "en" };
                };
        final File png = screenshot("preview.png");
        final ResultActivity a = Robolectric.buildActivity(ResultActivity.class,
                ResultActivity.forFile(RuntimeEnvironment.getApplication(), png)).setup().get();
        for (int i = 0; i < 200; i++) {
            ShadowLooper.idleMainLooper();
            if (((ScreenshotView) a.findViewById(R.id.lens_screenshot)).hasTranslations()) break;
            Thread.sleep(20);
        }
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        final View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2400);
        a.findViewById(R.id.lens_status).setVisibility(View.GONE);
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

    @Test
    public void screenshotIsHandedOverInMemory() throws Exception {
        ResultActivity.sEngineOverride = new FakeOcr();
        final Bitmap shot = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888);
        final ResultActivity a = Robolectric.buildActivity(ResultActivity.class,
                ResultActivity.forBitmap(RuntimeEnvironment.getApplication(), shot))
                .setup().get();
        for (int i = 0; i < 200; i++) {
            ShadowLooper.idleMainLooper();
            if (((ScreenshotView) a.findViewById(R.id.lens_screenshot)).hasTranslations()) break;
            Thread.sleep(20);
        }
        assertTrue(!a.isFinishing());
        assertEquals(3, ((ScreenshotView) a.findViewById(R.id.lens_screenshot)).getBlocks().size());
        // No screenshot file was written.
        assertTrue(!new File(RuntimeEnvironment.getApplication().getCacheDir(), "capture.png")
                .exists());
    }

    /** Like Google Translate: one detected language per request; other languages stay as-is. */
    private static String[] googleLike(final String text) {
        final java.util.Map<String, String> dict = new java.util.HashMap<>();
        dict.put("Good morning!", "en:Goedemorgen!");
        dict.put("¿Dónde estás?", "es:Waar ben je?");
        dict.put("Bis später!", "de:Tot later!");
        dict.put("Hoi hoi", "nl:Hoi hoi");
        final String[] lines = text.split("\n", -1);
        String requestLang = null;
        final StringBuilder sb = new StringBuilder();
        for (final String line : lines) {
            final String e = dict.get(line);
            final String lang = e == null ? null : e.substring(0, 2);
            if (requestLang == null) requestLang = lang;
            if (sb.length() > 0) sb.append("\n");
            sb.append(e != null && lang.equals(requestLang) ? e.substring(3) : line);
        }
        return new String[] { sb.toString(), requestLang };
    }

    @Test
    public void mixedLanguagesAreEachDetectedAndTranslated() throws Exception {
        com.android.inputmethod.latin.translateboard.TranslateBoardSettings.setOwnLanguage(
                RuntimeEnvironment.getApplication(), "nl");
        com.android.inputmethod.latin.translateboard.Translator.sTestBackend =
                (text, source, target) -> googleLike(text);
        ResultActivity.sEngineOverride = new OcrEngine() {
            @Override
            public List<TextBlock> recognize(Bitmap image, List<String> languages) {
                return Arrays.asList(
                        new TextBlock(new Rect(70, 100, 600, 150), "Good morning!"),
                        new TextBlock(new Rect(400, 200, 1000, 250), "Hoi hoi"),
                        new TextBlock(new Rect(70, 300, 600, 350), "¿Dónde estás?"),
                        new TextBlock(new Rect(70, 400, 600, 450), "Bis später!"));
            }

            @Override
            public void cancel() {}
        };
        final ResultActivity a = Robolectric.buildActivity(ResultActivity.class,
                ResultActivity.forBitmap(RuntimeEnvironment.getApplication(),
                        Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)))
                .setup().get();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        for (int i = 0; i < 200 && view.translationAt(3) == null; i++) {
            ShadowLooper.idleMainLooper();
            Thread.sleep(20);
        }
        ShadowLooper.idleMainLooper();
        assertEquals("Goedemorgen!", view.translationAt(0));
        assertEquals("Hoi hoi", view.translationAt(1));
        assertEquals("Waar ben je?", view.translationAt(2));
        assertEquals("Tot later!", view.translationAt(3));
        assertEquals("en", view.detectedAt(0));
        assertEquals(null, view.detectedAt(1)); // already your own language
        assertEquals("es", view.detectedAt(2));
        assertEquals("de", view.detectedAt(3));
        // The old single-request way would have left the Spanish and German untranslated:
        assertEquals("Goedemorgen!\nHoi hoi\n¿Dónde estás?\nBis später!",
                googleLike("Good morning!\nHoi hoi\n¿Dónde estás?\nBis später!")[0]);
    }

    @Test
    public void poorlyReadTextPointsToLanguageSettings() throws Exception {
        ResultActivity.sEngineOverride = new OcrEngine() {
            @Override
            public List<TextBlock> recognize(Bitmap image, List<String> languages) {
                return Arrays.asList(
                        new TextBlock(new Rect(70, 100, 600, 150), "Hello", 50, 95f),
                        new TextBlock(new Rect(70, 300, 600, 350), "Bpnbet kak gena", 50, 48f));
            }

            @Override
            public void cancel() {}
        };
        final ResultActivity a = Robolectric.buildActivity(ResultActivity.class,
                ResultActivity.forBitmap(RuntimeEnvironment.getApplication(),
                        Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)))
                .setup().get();
        final ScreenshotView view = a.findViewById(R.id.lens_screenshot);
        for (int i = 0; i < 200 && view.translationAt(1) == null; i++) {
            ShadowLooper.idleMainLooper();
            Thread.sleep(20);
        }
        ShadowLooper.idleMainLooper();
        assertTrue(a.hasPoorlyReadText());
        final android.widget.TextView status = a.findViewById(R.id.lens_status);
        assertEquals(a.getString(R.string.lens_hint_poorly_read), status.getText().toString());
        status.performClick();
        final Intent started = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(com.android.inputmethod.latin.settings.SettingsActivity.class.getName(),
                started.getComponent().getClassName());
        assertEquals(com.android.inputmethod.latin.settings.TranslateBoardSettingsFragment.class
                .getName(), started.getStringExtra(
                        android.preference.PreferenceActivity.EXTRA_SHOW_FRAGMENT));
    }
}
