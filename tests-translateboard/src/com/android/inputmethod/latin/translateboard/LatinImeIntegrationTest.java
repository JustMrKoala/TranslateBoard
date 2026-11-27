package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import com.android.inputmethod.latin.LatinIME;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = { ShadowImmWithSubtypes.class, ShadowTabHostFixed.class })
public class LatinImeIntegrationTest {
    /** Registers this IME and its subtypes with the shadow InputMethodManager. */
    public void registerIme() {
        final android.content.Context app =
                org.robolectric.RuntimeEnvironment.getApplication();
        final android.content.Intent intent = new android.content.Intent(
                android.view.inputmethod.InputMethod.SERVICE_INTERFACE).setPackage(
                app.getPackageName());
        final java.util.List<android.content.pm.ResolveInfo> services =
                app.getPackageManager().queryIntentServices(intent,
                        android.content.pm.PackageManager.GET_META_DATA);
        assertFalse("IME service not in manifest", services.isEmpty());
        try {
            final android.view.inputmethod.InputMethodInfo imi =
                    new android.view.inputmethod.InputMethodInfo(app, services.get(0));
            final android.view.inputmethod.InputMethodManager imm =
                    app.getSystemService(android.view.inputmethod.InputMethodManager.class);
            org.robolectric.Shadows.shadowOf(imm).setInputMethodInfoList(
                    java.util.Collections.singletonList(imi));
            org.robolectric.Shadows.shadowOf(imm).setEnabledInputMethodInfoList(
                    java.util.Collections.singletonList(imi));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    public void toolbarIsWiredIntoLatinIme() {
        final String hostLib = System.getProperty("tb.hostlib", "");
        org.junit.Assume.assumeTrue("needs -Dtb.hostlib=<dir with host libjni_latinime.so>, got '"
                + hostLib + "' / " + System.getProperty("java.library.path"),
                new java.io.File(hostLib, "libjni_latinime.so").exists());
        EmojiSearchIndex.sSkipGlyphCheck = true;
        registerIme();
        final LatinIME ime = Robolectric.buildService(LatinIME.class).create().get();
        final View inputView = ime.onCreateInputView();
        ime.setInputView(inputView);
        final EditorInfo ei = new EditorInfo();
        ei.inputType = android.text.InputType.TYPE_CLASS_TEXT;
        ei.packageName = "com.example";
        ime.onStartInput(ei, false);
        ime.onStartInputView(ei, false);
        ShadowLooper.idleMainLooper();

        final TranslateBoardBar bar = inputView.findViewById(R.id.tb_toolbar);
        assertNotNull(bar);
        // Idle: no extra row, so the keyboard has the stock height; translate lives in the strip.
        assertEquals(View.GONE, bar.getVisibility());
        final View translateKey = inputView.findViewById(R.id.suggestions_strip_translate_key);
        assertEquals(View.VISIBLE, translateKey.getVisibility());
        // With the voice key shown, the translate key stays, just left of it.
        final com.android.inputmethod.latin.suggestions.SuggestionStripView strip =
                inputView.findViewById(R.id.suggestion_strip_view);
        inputView.findViewById(R.id.suggestions_strip_voice_key).setVisibility(View.VISIBLE);
        strip.setTranslateAvailable(true);
        assertEquals(View.VISIBLE, translateKey.getVisibility());
        assertTrue(((android.view.ViewGroup.MarginLayoutParams) translateKey.getLayoutParams())
                .rightMargin > 0);
        inputView.findViewById(R.id.suggestions_strip_voice_key).setVisibility(View.INVISIBLE);
        strip.setTranslateAvailable(true);
        assertEquals(0, ((android.view.ViewGroup.MarginLayoutParams) translateKey
                .getLayoutParams()).rightMargin);
        // Long-press: screen translation (OCR) starts at once.
        translateKey.performLongClick();
        android.content.Intent started = org.robolectric.Shadows.shadowOf(
                org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(com.android.inputmethod.latin.translateboard.lens.CaptureActivity.class
                .getName(), started.getComponent().getClassName());

        translateKey.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(TranslateBoardBar.MODE_TRANSLATE, bar.getMode());
        // The translate bar offers "Translate screen".
        final android.view.ViewGroup results = inputView.findViewById(R.id.tb_results_container);
        View screenChip = null;
        for (int i = 0; i < results.getChildCount(); i++) {
            final View c = results.getChildAt(i);
            if (c instanceof TextView && ime.getString(R.string.lens_translate_screen)
                    .contentEquals(((TextView) c).getText())) screenChip = c;
        }
        assertNotNull(screenChip);
        screenChip.performClick();
        started = org.robolectric.Shadows.shadowOf(
                org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(com.android.inputmethod.latin.translateboard.lens.CaptureActivity.class
                .getName(), started.getComponent().getClassName());
        assertEquals(TranslateBoardBar.MODE_NONE, bar.getMode());
        translateKey.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(TranslateBoardBar.MODE_TRANSLATE, bar.getMode());
        assertEquals(View.VISIBLE, bar.getVisibility());
        translateKey.performClick();
        assertEquals(TranslateBoardBar.MODE_NONE, bar.getMode());
        assertEquals(View.GONE, bar.getVisibility());

        // Emoji search key in the emoji palette switches back to letters and opens the search.
        ime.onCodeInput(Constants.CODE_EMOJI_SEARCH, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        ShadowLooper.idleMainLooper();
        assertEquals(TranslateBoardBar.MODE_EMOJI_SEARCH, bar.getMode());
        assertTrue(bar.isCapturingInput());

        // Typed letters go into the search query.
        for (final char c : "taco".toCharArray()) {
            ime.onCodeInput(c, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false);
        }
        final TextView query = bar.findViewById(R.id.tb_query);
        assertTrue(query.getText().toString(), query.getText().toString().startsWith("taco"));

        // Multi-character keys too.
        ime.onTextInput(" ");
        assertTrue(query.getText().toString().startsWith("taco "));

        // The close button goes back to the emoji palette.
        bar.findViewById(R.id.tb_btn_close).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(bar.isCapturingInput());
        assertEquals(View.VISIBLE,
                inputView.findViewById(R.id.emoji_palettes_view).getVisibility());
        ime.onCodeInput(Constants.CODE_EMOJI_SEARCH, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        assertTrue(bar.isCapturingInput());

        // The emoji key leaves search mode.
        ime.onCodeInput(Constants.CODE_EMOJI, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        assertFalse(bar.isCapturingInput());

        // Finishing the input view resets the bar.
        ime.onCodeInput(Constants.CODE_ALPHA_FROM_EMOJI, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        bar.startTranslate();
        assertEquals(TranslateBoardBar.MODE_TRANSLATE, bar.getMode());
        ime.onFinishInputView(true);
        ShadowLooper.idleMainLooper();
        assertEquals(TranslateBoardBar.MODE_NONE, bar.getMode());

        // Password fields: no toolbar.
        final EditorInfo pw = new EditorInfo();
        pw.inputType = android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        ime.onStartInput(pw, false);
        ime.onStartInputView(pw, false);
        ShadowLooper.idleMainLooper();
        assertEquals(View.GONE, bar.getVisibility());
        assertEquals(View.GONE, translateKey.getVisibility());
    }
}
