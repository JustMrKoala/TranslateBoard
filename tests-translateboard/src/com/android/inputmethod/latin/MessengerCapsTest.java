package com.android.inputmethod.latin;

import com.android.inputmethod.latin.translateboard.LatinImeIntegrationTest;
import com.android.inputmethod.latin.translateboard.ShadowImmWithSubtypes;
import com.android.inputmethod.latin.translateboard.ShadowTabHostFixed;

import static org.junit.Assert.assertEquals;

import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;

import com.android.inputmethod.keyboard.KeyboardSwitcher;


import com.android.inputmethod.latin.common.Constants;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Field;
import java.util.ArrayDeque;

/**
 * Drives the whole keyboard against a fake messenger text field, typing the way a person does:
 * a letter key produces an uppercase letter when the keyboard is shifted. The field can deliver
 * its cursor updates late and answer with stale text, as some messengers do.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = { ShadowImmWithSubtypes.class, ShadowTabHostFixed.class })
public class MessengerCapsTest {

    /** A text field. Cursor updates are queued until {@link #deliver} is called. */
    static final class FakeField extends InputConnectionWrapper {
        final SpannableStringBuilder mText = new SpannableStringBuilder();
        int mSel, mCs = -1, mCe = -1;
        int mBatch;
        /** Text as the IME last saw it through a delivered update (for stale answers). */
        String mStaleText = "";
        int mStaleSel;
        boolean mAnswerStale;
        /** Answer text queries with null, like a busy app whose IPC times out. */
        boolean mAnswerNull;
        final ArrayDeque<int[]> mPending = new ArrayDeque<>();
        int mReportedSel;
        LatinIME mIme;

        FakeField() { super(null, false); }

        private void changed(final int oldSel) {
            if (mBatch > 0) return;
            mPending.add(new int[] { mReportedSel, mSel, mCs, mCe, 0 });
            mReportedSel = mSel;
        }

        /** Delivers all pending cursor updates, the way the framework would. */
        void deliver() {
            while (!mPending.isEmpty()) {
                final int[] u = mPending.poll();
                mIme.onUpdateSelection(u[0], u[0], u[1], u[1], u[2], u[3]);
                mStaleText = mText.toString();
                mStaleSel = mSel;
                ShadowLooper.idleMainLooper();
            }
        }

        private String before() {
            return mAnswerStale ? mStaleText.substring(0, Math.min(mStaleSel, mStaleText.length()))
                    : mText.subSequence(0, mSel).toString();
        }

        private void replace(final int start, final int end, final CharSequence t) {
            mText.replace(start, end, t);
            mSel = start + t.length();
        }

        private void dropComposing() { mCs = mCe = -1; }

        /** The app clears the field, for example after sending the message. */
        void appClear() {
            mText.clear();
            mSel = 0;
            dropComposing();
            changed(0);
        }

        void setText(final String text) {
            mText.clear();
            mText.append(text);
            mSel = text.length();
            dropComposing();
            mReportedSel = mSel;
            mStaleText = text;
            mStaleSel = mSel;
        }

        @Override public CharSequence getTextBeforeCursor(int n, int flags) {
            if (mAnswerNull) return null;
            final String b = before();
            return b.substring(Math.max(0, b.length() - n));
        }
        @Override public CharSequence getTextAfterCursor(int n, int flags) {
            if (mAnswerNull) return null;
            final String a = mText.subSequence(mSel, mText.length()).toString();
            return a.substring(0, Math.min(n, a.length()));
        }
        @Override public CharSequence getSelectedText(int flags) { return null; }
        @Override public int getCursorCapsMode(int reqModes) {
            return TextUtils.getCapsMode(mText, mSel, reqModes);
        }
        @Override public ExtractedText getExtractedText(ExtractedTextRequest r, int flags) {
            return null;
        }
        @Override public boolean commitText(CharSequence text, int pos) {
            final int old = mSel;
            if (mCs >= 0) replace(mCs, mCe, text); else replace(mSel, mSel, text);
            dropComposing();
            changed(old);
            return true;
        }
        @Override public boolean setComposingText(CharSequence text, int pos) {
            final int old = mSel;
            final int start = mCs >= 0 ? mCs : mSel;
            replace(start, mCs >= 0 ? mCe : mSel, text);
            mCs = start;
            mCe = start + text.length();
            changed(old);
            return true;
        }
        @Override public boolean setComposingRegion(int start, int end) {
            mCs = start;
            mCe = end;
            return true;
        }
        @Override public boolean finishComposingText() {
            dropComposing();
            return true;
        }
        @Override public boolean deleteSurroundingText(int before, int after) {
            final int old = mSel;
            final int start = Math.max(0, mSel - before);
            mText.delete(mSel, Math.min(mText.length(), mSel + after));
            mText.delete(start, mSel);
            mSel = start;
            dropComposing();
            changed(old);
            return true;
        }
        @Override public boolean sendKeyEvent(KeyEvent event) {
            if (event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getKeyCode() == KeyEvent.KEYCODE_DEL && mSel > 0) {
                deleteSurroundingText(1, 0);
            }
            return true;
        }
        @Override public boolean setSelection(int start, int end) {
            final int old = mSel;
            mSel = start;
            changed(old);
            return true;
        }
        @Override public boolean beginBatchEdit() { mBatch++; return true; }
        @Override public boolean endBatchEdit() {
            if (mBatch > 0 && --mBatch == 0) changed(mReportedSel);
            return true;
        }
        @Override public boolean requestCursorUpdates(int mode) { return false; }
        @Override public boolean performEditorAction(int action) { return true; }
        @Override public boolean performPrivateCommand(String a, Bundle b) { return true; }
        @Override public boolean clearMetaKeyStates(int states) { return true; }
        @Override public boolean commitCorrection(
                android.view.inputmethod.CorrectionInfo info) { return true; }
    }

    private LatinIME mIme;
    private View mInputView;
    private final FakeField mField = new FakeField();

    @Before
    public void setUp() throws Exception {
        final String hostLib = System.getProperty("tb.hostlib", "");
        Assume.assumeTrue(new java.io.File(hostLib, "libjni_latinime.so").exists());
        new LatinImeIntegrationTest().registerIme();
        mIme = Robolectric.buildService(LatinIME.class).create().get();
        mField.mIme = mIme;
        final View inputView = mIme.onCreateInputView();
        mInputView = inputView;
        mIme.setInputView(inputView);
        setField(InputMethodService.class, "mStartedInputConnection", mField);
        setField(InputMethodService.class, "mInputConnection", mField);
    }

    private void start(final String text) throws Exception {
        mField.setText(text);
        final EditorInfo ei = new EditorInfo();
        ei.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        ei.packageName = "com.example.messenger";
        ei.initialSelStart = ei.initialSelEnd = text.length();
        ei.initialCapsMode = TextUtils.getCapsMode(text, text.length(), ei.inputType);
        setField(InputMethodService.class, "mInputEditorInfo", ei);
        setField(InputMethodService.class, "mInputStarted", true);
        mIme.onStartInput(ei, false);
        setField(InputMethodService.class, "mStartedInputConnection", mField);
        mIme.onStartInputView(ei, false);
        // Pretend the keyboard window is visible, so cursor updates are processed.
        setField(InputMethodService.class, "mDecorViewVisible", true);
        setField(InputMethodService.class, "mWindowVisible", true);
        ShadowLooper.idleMainLooper();
        org.junit.Assert.assertTrue("input view not shown", mIme.isInputViewShown());
    }

    private void setField(Class<?> c, String name, Object value) {
        try {
            final Field f = c.getDeclaredField(name);
            f.setAccessible(true);
            f.set(mIme, value);
        } catch (NoSuchFieldException e) {
            // Field not present on this platform version.
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private boolean shifted() {
        return KeyboardSwitcher.getInstance().getKeyboardShiftMode() != WordComposer.CAPS_MODE_OFF;
    }

    /** Presses the key for {@code c}; letters come out uppercase when the keyboard is shifted. */
    private void press(final char c) {
        final int code = Character.isLetter(c) && shifted() ? Character.toUpperCase(c) : c;
        mIme.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false);
        ShadowLooper.idleMainLooper();
    }

    /** Types {@code s}, delivering cursor updates after every key (an app that keeps up). */
    private void type(final String s) {
        for (final char c : s.toCharArray()) {
            press(c);
            mField.deliver();
        }
    }

    /** Types {@code s} while the app delivers each cursor update one key late. */
    private void typeLagging(final String s) {
        for (final char c : s.toCharArray()) {
            final ArrayDeque<int[]> held = new ArrayDeque<>(mField.mPending);
            mField.mPending.clear();
            press(c);
            final ArrayDeque<int[]> fresh = new ArrayDeque<>(mField.mPending);
            mField.mPending.clear();
            mField.mPending.addAll(held);
            mField.deliver();
            mField.mPending.addAll(fresh);
        }
        mField.deliver();
    }

    @Test
    public void normalField() throws Exception {
        start("");
        type("hallo daar");
        assertEquals("Hallo daar", mField.mText.toString());
    }

    @Test
    public void lateCursorUpdates() throws Exception {
        start("");
        typeLagging("hallo daar");
        assertEquals("Hallo daar", mField.mText.toString());
    }

    @Test
    public void staleTextAnswers() throws Exception {
        start("");
        mField.mAnswerStale = true;
        typeLagging("hallo daar");
        assertEquals("Hallo daar", mField.mText.toString());
    }

    @Test
    public void unansweredTextQueries() throws Exception {
        start("");
        mField.mAnswerNull = true;
        type("hallo daar");
        assertEquals("Hallo daar", mField.mText.toString());
    }

    @Test
    public void unansweredTextQueriesWithLateUpdates() throws Exception {
        start("");
        mField.mAnswerNull = true;
        typeLagging("hallo daar");
        assertEquals("Hallo daar", mField.mText.toString());
    }

    @Test
    public void unansweredTextQueriesMidMessage() throws Exception {
        start("");
        type("hallo ");
        mField.mAnswerNull = true;
        typeLagging("daar. dag");
        assertEquals("Hallo daar. Dag", mField.mText.toString());
    }

    @Test
    public void afterSendingTheFieldIsCleared() throws Exception {
        start("");
        type("hoi");
        // Send: the app commits and clears the field.
        mIme.onFinishInput();
        mField.appClear();
        mField.deliver();
        mField.mAnswerNull = true;
        typeLagging("hallo");
        assertEquals("Hallo", mField.mText.toString());
    }

    @Test
    public void translateBarFollowsItsOwnText() throws Exception {
        start("");
        mIme.onCodeInput(Constants.CODE_TRANSLATE, Constants.NOT_A_COORDINATE,
                Constants.NOT_A_COORDINATE, false);
        ShadowLooper.idleMainLooper();
        final com.android.inputmethod.latin.translateboard.TranslateBoardBar bar =
                mInputView.findViewById(R.id.tb_toolbar);
        org.junit.Assert.assertTrue(bar.isCapturingInput());
        for (final char c : "hallo. dag".toCharArray()) press(c);
        assertEquals("Hallo. Dag", bar.getTypedText().toString());
        // The editor was not touched.
        assertEquals("", mField.mText.toString());
    }
}
