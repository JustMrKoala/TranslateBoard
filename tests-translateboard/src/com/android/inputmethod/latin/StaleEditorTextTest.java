package com.android.inputmethod.latin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.text.TextUtils;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;

import com.android.inputmethod.latin.settings.SpacingAndPunctuations;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Editors such as Compose text fields can return the text from before the latest edit. Auto-caps
 * must not be computed from that stale text (first letter lowercase, the rest uppercase).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class StaleEditorTextTest {
    private static final int INPUT_TYPE = InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;

    /** Editor whose getTextBeforeCursor answer is controlled by the test. */
    private static final class FakeEditor extends InputConnectionWrapper {
        CharSequence mTextBeforeCursor = "";
        FakeEditor() { super(null, false); }
        @Override public CharSequence getTextBeforeCursor(int n, int flags) {
            return mTextBeforeCursor.subSequence(
                    Math.max(0, mTextBeforeCursor.length() - n), mTextBeforeCursor.length());
        }
        @Override public boolean commitText(CharSequence text, int pos) { return true; }
        @Override public boolean setComposingText(CharSequence text, int pos) { return true; }
        @Override public boolean finishComposingText() { return true; }
        @Override public boolean beginBatchEdit() { return true; }
        @Override public boolean endBatchEdit() { return true; }
    }

    private final FakeEditor mEditor = new FakeEditor();
    private RichInputConnection mConnection;
    private SpacingAndPunctuations mSp;

    @Before
    public void setUp() {
        final InputMethodService service = new InputMethodService() {
            @Override public InputConnection getCurrentInputConnection() { return mEditor; }
        };
        mConnection = new RichInputConnection(service);
        mSp = new SpacingAndPunctuations(RuntimeEnvironment.getApplication().getResources());
    }

    private boolean capsOn() {
        return mConnection.getCursorCapsMode(INPUT_TYPE, mSp, false)
                != Constants_CAP_MODE_OFF;
    }

    private static final int Constants_CAP_MODE_OFF =
            com.android.inputmethod.latin.common.Constants.TextUtils.CAP_MODE_OFF;

    @Test
    public void clearedFieldWithStaleTextStartsWithCapital() {
        // A message "Hallo" was sent and the app cleared the field, but the editor still
        // answers with the old text.
        mEditor.mTextBeforeCursor = "Hallo";
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(0, 0, false);
        assertEquals(true, capsOn());
    }

    @Test
    public void staleTextAfterTypingKeepsOptimisticCache() {
        mEditor.mTextBeforeCursor = "";
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(0, 0, false);
        assertEquals(true, capsOn());
        // Type "H" + "i": committed through the connection.
        mConnection.commitText("H", 1);
        mConnection.commitText("i", 1);
        assertEquals(false, capsOn());
        // The editor reports the cursor at 2, but still answers with the old (empty) text.
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(2, 2, false);
        assertEquals("Hi", mConnection.getTextBeforeCursor(10, 0).toString());
        assertEquals(false, capsOn());
    }

    @Test
    public void consistentEditorTextIsUsed() {
        mEditor.mTextBeforeCursor = "Hello. ";
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(7, 7, false);
        assertEquals(true, capsOn());
        mEditor.mTextBeforeCursor = "Hello there";
        mConnection.resetCachesUponCursorMoveAndReturnSuccess(11, 11, false);
        assertEquals(false, capsOn());
    }

    @Test
    public void chooseTextBeforeCursorRules() {
        // Consistent: editor wins even if our cache differs (text changed externally).
        assertEquals("abc", RichInputConnection.chooseTextBeforeCursor("abc", 3, "xyz", 3)
                .toString());
        // Cursor moved back inside text we know from the start.
        assertEquals("He", RichInputConnection.chooseTextBeforeCursor("Hello!", 2, "Hello", 5)
                .toString());
        // Unknown cursor: keep the editor's answer.
        assertEquals("abc", RichInputConnection.chooseTextBeforeCursor("abc", -1, "", 0)
                .toString());
        // No usable fallback: keep the editor's answer.
        assertEquals("ab", RichInputConnection.chooseTextBeforeCursor("ab", 5, "zz", 9)
                .toString());
        // Long fields: only the cache-size suffix is expected.
        final String longText = TextUtils.join("", java.util.Collections.nCopies(2000, "a"));
        assertEquals(1024, RichInputConnection.chooseTextBeforeCursor(longText.substring(0, 1024),
                2000, null, -1).length());
        assertNotEquals(null, RichInputConnection.chooseTextBeforeCursor("", 1, longText, 2000));
    }
}
