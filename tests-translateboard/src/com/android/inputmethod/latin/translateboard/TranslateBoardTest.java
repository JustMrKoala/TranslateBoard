package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TranslateBoardTest {
    private Activity mActivity;
    private TranslateBoardBar mBar;
    private LinearLayout mResultsContainer;
    private final List<String> mCommitted = new ArrayList<>();
    private boolean mPaletteShown;

    private final TranslateBoardBar.Host mHost = new TranslateBoardBar.Host() {
        @Override public void tbCommitText(String text) { mCommitted.add(text); }
        @Override public void tbFinishComposing() {}
        @Override public InputConnection tbGetInputConnection() { return null; }
        @Override public Locale tbGetCurrentLocale() { return new Locale("nl"); }
        @Override public void tbOnModeChanged() {}
        @Override public void tbPerformKeyFeedback(View view) {}
        @Override public void tbShowEmojiPalette() { mPaletteShown = true; }
    };

    @Before
    public void setUp() {
        EmojiSearchIndex.sSkipGlyphCheck = true;
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        com.android.inputmethod.latin.settings.Settings.init(mActivity);
        com.android.inputmethod.latin.settings.Settings.getInstance().loadSettings(mActivity,
                Locale.ENGLISH, new com.android.inputmethod.latin.InputAttributes(
                        new EditorInfo(), false, mActivity.getPackageName()));
        com.android.inputmethod.latin.AudioAndHapticFeedbackManager.init(mActivity);
        final ContextThemeWrapper themed =
                new ContextThemeWrapper(mActivity, R.style.KeyboardTheme_LXX_Light);
        final View frame = LayoutInflater.from(themed).inflate(R.layout.main_keyboard_frame, null);
        mActivity.setContentView(frame);
        mBar = frame.findViewById(R.id.tb_toolbar);
        mResultsContainer = frame.findViewById(R.id.tb_results_container);
        mBar.init(mHost, frame);
        mBar.onStartInputView(new EditorInfo());
        ShadowLooper.idleMainLooper();
    }

    private void type(String s) {
        s.codePoints().forEach(cp -> assertTrue(mBar.onCodeInput(Event_NOT_A_KEY_CODE, cp)));
    }

    private static final int Event_NOT_A_KEY_CODE = 0;

    private void waitFor(java.util.function.BooleanSupplier cond, long timeoutMs) throws Exception {
        final long end = System.currentTimeMillis() + timeoutMs;
        while (!cond.getAsBoolean() && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS);
            Thread.sleep(50);
        }
        assertTrue("condition not met in time; results: " + resultTexts(), cond.getAsBoolean());
    }

    private List<String> resultTexts() {
        final List<String> out = new ArrayList<>();
        for (int i = 0; i < mResultsContainer.getChildCount(); i++) {
            final View v = mResultsContainer.getChildAt(i);
            if (v instanceof TextView) out.add(((TextView) v).getText().toString());
        }
        return out;
    }

    @Test
    public void emojiIndexFindsDutchAndEnglishKeywords() {
        final EmojiSearchIndex index = EmojiSearchIndex.getInstance(mActivity);
        index.ensureLoaded(new Locale("nl"));
        final List<String> kat = index.search("kat", 10);
        System.out.println("kat -> " + kat);
        assertTrue(kat.contains("🐱") || kat.contains("🐈"));
        final List<String> cat = index.search("cat", 10);
        System.out.println("cat -> " + cat);
        assertTrue(cat.contains("🐱") || cat.contains("🐈"));
        final List<String> hart = index.search("rood hart", 10);
        System.out.println("rood hart -> " + hart);
        assertTrue(hart.contains("❤️") || hart.contains("❤"));
        final List<String> lach = index.search("lach", 10);
        System.out.println("lach -> " + lach);
        assertFalse(lach.isEmpty());
        final List<String> thumbs = index.search("thumbs up", 5);
        System.out.println("thumbs up -> " + thumbs);
        assertEquals("👍", thumbs.get(0));
        assertTrue(index.search("xqzzvw", 5).isEmpty());
        // Word/prefix matches win over substrings: "hart" must not give "chart" emoji.
        assertFalse(index.search("hart", 20).contains("📈"));
    }

    @Test
    public void emojiSearchModeCapturesKeysAndCommitsEmoji() throws Exception {
        assertFalse(mBar.isCapturingInput());
        mBar.startEmojiSearch();
        assertTrue(mBar.isCapturingInput());
        waitFor(() -> !resultTexts().isEmpty()
                && !resultTexts().get(0).contains("…"), 5000);
        type("pizza");
        final List<String> results = resultTexts();
        System.out.println("pizza -> " + results);
        assertEquals("🍕", results.get(0));
        // Backspace edits the query.
        assertTrue(mBar.onCodeInput(Constants.CODE_DELETE, -1));
        // Shift / symbol keys go to the keyboard.
        assertFalse(mBar.onCodeInput(Constants.CODE_SHIFT, -1));
        type("a");
        // Tap the first result.
        mResultsContainer.getChildAt(0).performClick();
        assertEquals("🍕", mCommitted.get(0));
        // Enter inserts the best match.
        assertTrue(mBar.onCodeInput(0, Constants.CODE_ENTER));
        assertEquals(2, mCommitted.size());
        mBar.exitMode();
        assertFalse(mBar.isCapturingInput());
        // Empty query: backspace and enter go to the editor.
        mBar.startEmojiSearch();
        assertFalse(mBar.onCodeInput(Constants.CODE_DELETE, -1));
        assertFalse(mBar.onCodeInput(0, Constants.CODE_ENTER));
        // The close button returns to the emoji palette.
        type("x");
        mBar.findViewById(R.id.tb_btn_close).performClick();
        assertTrue(mPaletteShown);
        assertFalse(mBar.isCapturingInput());
        mBar.startEmojiSearch();
        // Emoji key closes the search.
        assertFalse(mBar.onCodeInput(Constants.CODE_EMOJI, -1));
        assertFalse(mBar.isCapturingInput());
    }

    @Test
    public void clipboardChipOpensTranslationWindow() {
        final android.content.ClipboardManager cm =
                mActivity.getSystemService(android.content.ClipboardManager.class);
        mBar.startTranslate();
        assertFalse(resultTexts().toString(), resultTexts().contains(
                mActivity.getString(R.string.tb_translate_clipboard)));
        cm.setPrimaryClip(android.content.ClipData.newPlainText("msg", "Wie geht's?"));
        mBar.startTranslate();
        View chip = null;
        for (int i = 0; i < mResultsContainer.getChildCount(); i++) {
            final View v = mResultsContainer.getChildAt(i);
            if (v instanceof TextView && mActivity.getString(R.string.tb_translate_clipboard)
                    .contentEquals(((TextView) v).getText())) chip = v;
        }
        assertNotNull(resultTexts().toString(), chip);
        chip.performClick();
        final android.content.Intent started = org.robolectric.Shadows.shadowOf(
                org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(TranslatePopupActivity.class.getName(),
                started.getComponent().getClassName());
        assertEquals("Wie geht's?", started.getStringExtra(TranslatePopupActivity.EXTRA_TEXT));
        assertEquals(TranslateBoardBar.MODE_NONE, mBar.getMode());
    }

    @Test
    public void passwordFieldsHideToolbar() {
        final EditorInfo ei = new EditorInfo();
        ei.inputType = android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        mBar.onStartInputView(ei);
        assertEquals(View.GONE, mBar.getVisibility());
        assertEquals(false, mBar.isTranslateAvailable());
        mBar.onStartInputView(new EditorInfo());
        // Idle, the bar takes no space; it only appears while translating or searching.
        assertEquals(View.GONE, mBar.getVisibility());
        assertEquals(true, mBar.isTranslateAvailable());
    }

    @Test
    public void languagePickerChangesTarget() {
        mBar.startTranslate();
        final TextView target = mBar.findViewById(R.id.tb_lang_target);
        target.performClick();
        // Results row now lists languages; pick German.
        final String german = TranslateBoardSettings.displayName("de");
        View chip = null;
        for (int i = 0; i < mResultsContainer.getChildCount(); i++) {
            final View v = mResultsContainer.getChildAt(i);
            if (v instanceof TextView && german.contentEquals(((TextView) v).getText())) chip = v;
        }
        assertNotNull(chip);
        chip.performClick();
        assertEquals("DE", target.getText().toString());
        assertEquals("de", TranslateBoardSettings.targetLanguage(mActivity));
    }

    @Test
    public void liveTranslationWithGoogle() throws Exception {
        org.junit.Assume.assumeTrue(Boolean.getBoolean("tb.network.tests"));
        TranslateBoardSettings.setLanguages(mActivity, "auto", "en");
        mBar.startTranslate();
        type("goedemorgen");
        waitFor(() -> resultTexts().size() > 0
                && resultTexts().get(0).toLowerCase(Locale.ROOT).contains("morning"), 15000);
        System.out.println("translation -> " + resultTexts());
        assertTrue(mBar.onCodeInput(0, Constants.CODE_ENTER));
        assertEquals(1, mCommitted.size());
        assertTrue(mCommitted.get(0).toLowerCase(Locale.ROOT).contains("morning"));
    }
}
