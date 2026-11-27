package com.android.inputmethod.latin.translateboard;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import com.android.inputmethod.latin.LatinIME;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;

/** Renders the keyboard into PNG files (only when -Dtb.screenshots=<dir> is given). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xxhdpi",
        shadows = { ShadowImmWithSubtypes.class, ShadowTabHostFixed.class })
public class ScreenshotTest {
    private static void save(View v, File f) throws Exception {
        final int w = v.getWidth();
        final int h = v.getHeight();
        final Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        v.draw(c);
        try (FileOutputStream os = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, os);
        }
    }

    private static void layout(View v) {
        final int w = 1233; // 411dp @ xxhdpi
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
    }

    @Test
    public void screenshots() throws Exception {
        final String dir = System.getProperty("tb.screenshots", "");
        Assume.assumeTrue(!dir.isEmpty()
                && new File(System.getProperty("tb.hostlib", ""), "libjni_latinime.so").exists());
        new LatinImeIntegrationTest().registerIme();
        EmojiSearchIndex.sSkipGlyphCheck = true;
        final LatinIME ime = Robolectric.buildService(LatinIME.class).create().get();
        final View inputView = ime.onCreateInputView();
        ime.setInputView(inputView);
        final EditorInfo ei = new EditorInfo();
        ei.inputType = android.text.InputType.TYPE_CLASS_TEXT;
        ime.onStartInput(ei, false);
        ime.onStartInputView(ei, false);
        ShadowLooper.idleMainLooper();
        final View frame = inputView.findViewById(R.id.main_keyboard_frame);
        layout(frame);
        save(frame, new File(dir, "1-idle.png"));
        final View voiceKey = inputView.findViewById(R.id.suggestions_strip_voice_key);
        voiceKey.setVisibility(View.VISIBLE);
        ((com.android.inputmethod.latin.suggestions.SuggestionStripView) inputView.findViewById(
                R.id.suggestion_strip_view)).setTranslateAvailable(true);
        layout(frame);
        save(frame, new File(dir, "1b-idle-with-mic.png"));
        voiceKey.setVisibility(View.INVISIBLE);

        final TranslateBoardBar bar = inputView.findViewById(R.id.tb_toolbar);
        bar.startEmojiSearch();
        Thread.sleep(1500);
        ShadowLooper.idleMainLooper();
        for (final char c : "heart".toCharArray()) {
            ime.onCodeInput(c, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false);
        }
        layout(frame);
        save(frame, new File(dir, "2-emoji-search.png"));

        bar.exitMode();
        bar.startTranslate();
        layout(frame);
        save(frame, new File(dir, "3-translate-idle.png"));
        bar.findViewById(R.id.tb_lang_target).performClick();
        layout(frame);
        save(frame, new File(dir, "4-translate-picker.png"));
        bar.exitMode();

        ime.onCodeInput(Constants.CODE_EMOJI, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        ShadowLooper.idleMainLooper();
        final View palette = inputView.findViewById(R.id.emoji_palettes_view);
        layout(palette);
        save(palette, new File(dir, "5-emoji-palette.png"));

        // Translation window for a received message.
        Translator.sTestBackend = (text, source, target) ->
                new String[] { "Hoi! Hoe gaat het met je? Zullen we morgen samen lunchen?", "en" };
        try {
            final android.app.Activity popup = Robolectric.buildActivity(
                    TranslatePopupActivity.class, new android.content.Intent(
                            android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT,
                                    "Hi! How are you doing? Shall we have lunch tomorrow?"))
                    .setup().get();
            final android.widget.TextView tv = popup.findViewById(R.id.tb_popup_translation);
            for (int i = 0; i < 100 && tv.getAlpha() < 1f; i++) {
                Thread.sleep(20);
                ShadowLooper.idleMainLooper();
            }
            final View content = popup.findViewById(android.R.id.content);
            final int w = 1100;
            content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
            save(content, new File(dir, "6-translate-popup.png"));
        } finally {
            Translator.sTestBackend = null;
        }
    }
}
