/*
 * Copyright (C) 2026 TranslateBoard contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.latin.translateboard;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;
import com.android.inputmethod.latin.utils.InputTypeUtils;

import java.util.List;
import java.util.Locale;

/**
 * TranslateBoard toolbar shown above the suggestion strip.
 *
 * <p>Idle it offers a "Translate" button; emoji search is started from the magnifier key in
 * the emoji palette. In one of those modes the
 * keyboard's key presses are captured into a private buffer (shown in the toolbar) instead of
 * being sent to the editor, and a results row is drawn over the suggestion strip with the
 * matching emoji or the live translation.
 */
public final class TranslateBoardBar extends LinearLayout implements View.OnClickListener {

    /** Implemented by LatinIME. */
    public interface Host {
        /** Commit text to the editor through the normal input logic. */
        void tbCommitText(String text);
        /** Finish any composing text so the editor can be edited directly. */
        void tbFinishComposing();
        InputConnection tbGetInputConnection();
        Locale tbGetCurrentLocale();
        void tbOnModeChanged();
        void tbPerformKeyFeedback(View view);
        /** Switch back to the emoji palette (closing emoji search). */
        void tbShowEmojiPalette();
        /** Screen translation: hide the keyboard and capture the screen once. */
        default void tbTranslateScreen() {}
    }

    public static final int MODE_NONE = 0;
    public static final int MODE_EMOJI_SEARCH = 1;
    public static final int MODE_TRANSLATE = 2;

    private static final int PICKER_NONE = 0;
    private static final int PICKER_SOURCE = 1;
    private static final int PICKER_TARGET = 2;

    private static final int MAX_EMOJI_RESULTS = 80;
    private static final long TRANSLATE_DEBOUNCE_MS = 300;
    private static final int MAX_FIELD_CHARS = 5000;

    private Host mHost;
    private HorizontalScrollView mResults;
    private LinearLayout mResultsContainer;

    private View mIdleGroup;
    private View mActiveGroup;
    private View mBtnTranslate;
    private ImageButton mBtnClose;
    private ImageView mModeIcon;
    private TextView mQuery;
    private View mLangGroup;
    private TextView mLangSource;
    private ImageButton mLangSwap;
    private TextView mLangTarget;

    private int mTextColor;
    private ColorStateList mTextColors;

    private int mMode = MODE_NONE;
    private int mPicker = PICKER_NONE;
    private final StringBuilder mBuffer = new StringBuilder();
    private boolean mEnabledForEditor = true;

    // Emoji search
    private EmojiSearchIndex mEmojiIndex;
    private boolean mEmojiIndexReady;

    // Translation
    private Translator mTranslator;
    private String mSource;
    private String mTarget;
    private int mRequestId;
    private String mTranslatedFor;
    private String mTranslation;
    private String mDetected;
    private String mError;
    private boolean mLoading;
    private boolean mInsertWhenReady;
    private String mStatus;
    private String mUndoText;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mTranslateRunnable = this::startLiveTranslation;

    public TranslateBoardBar(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        LayoutInflater.from(context).inflate(R.layout.tb_toolbar, this);
        mIdleGroup = findViewById(R.id.tb_idle_group);
        mActiveGroup = findViewById(R.id.tb_active_group);
        mBtnTranslate = findViewById(R.id.tb_btn_translate);
        mBtnClose = findViewById(R.id.tb_btn_close);
        mModeIcon = findViewById(R.id.tb_mode_icon);
        mQuery = findViewById(R.id.tb_query);
        mLangGroup = findViewById(R.id.tb_lang_group);
        mLangSource = findViewById(R.id.tb_lang_source);
        mLangSwap = findViewById(R.id.tb_lang_swap);
        mLangTarget = findViewById(R.id.tb_lang_target);

        // Pick up the themed suggestion text color for icons and plain text.
        final TextView probe = new TextView(context, null, R.attr.suggestionWordStyle);
        mTextColors = probe.getTextColors();
        mTextColor = probe.getCurrentTextColor();
        mQuery.setTextColor(mTextColors);

        for (final int id : new int[] { R.id.tb_btn_translate_icon }) {
            ((ImageView) findViewById(id)).setImageTintList(mTextColors);
        }
        for (final int id : new int[] { R.id.tb_btn_translate_text }) {
            ((TextView) findViewById(id)).setTextColor(mTextColors);
        }
        mBtnClose.setImageTintList(mTextColors);
        mLangSwap.setImageTintList(mTextColors);
        mModeIcon.setImageTintList(mTextColors);

        for (final View v : new View[] { mBtnTranslate, mBtnClose, mLangSource,
                mLangSwap, mLangTarget, mQuery }) {
            v.setOnClickListener(this);
        }
    }

    public void init(final Host host, final View inputView) {
        mHost = host;
        mResults = inputView.findViewById(R.id.tb_results);
        mResultsContainer = inputView.findViewById(R.id.tb_results_container);
        mTranslator = new Translator(getContext());
        mEmojiIndex = EmojiSearchIndex.getInstance(getContext());
    }

    // ---------------------------------------------------------------------------------------
    // Lifecycle, called by LatinIME

    /** Called when the keyboard is shown for an editor. */
    public void onStartInputView(final EditorInfo editorInfo) {
        exitMode();
        final boolean password = editorInfo != null
                && InputTypeUtils.isPasswordInputType(editorInfo.inputType)
                || editorInfo != null
                && InputTypeUtils.isVisiblePasswordInputType(editorInfo.inputType);
        mEnabledForEditor = !password && TranslateBoardSettings.showToolbar(getContext());
        // The bar only takes space while it is in use, so the keyboard keeps the stock height.
        setVisibility(GONE);
    }

    /** The text typed into the bar (the translate input or emoji query). */
    public CharSequence getTypedText() {
        return mBuffer;
    }

    /** Whether the translate key should be offered for the current editor. */
    public boolean isTranslateAvailable() {
        return mEnabledForEditor;
    }

    public void onFinishInputView() {
        exitMode();
    }

    public int getMode() {
        return mMode;
    }

    /** True while key presses should go to this bar instead of the editor. */
    public boolean isCapturingInput() {
        if (mMode == MODE_NONE || mHost == null || getVisibility() != VISIBLE) return false;
        // The main keyboard frame is hidden while the emoji palette is shown; keys pressed there
        // (emoji, space) go to the editor.
        final android.view.ViewParent parent = getParent();
        return !(parent instanceof View) || ((View) parent).getVisibility() == VISIBLE;
    }

    /** Extra height above the suggestion strip that must be part of the touchable region. */
    public int getExtraTouchableHeight(final boolean suggestionStripVisible) {
        int h = (getVisibility() == VISIBLE) ? getHeight() : 0;
        if (!suggestionStripVisible && mResults != null && mResults.getVisibility() == VISIBLE) {
            h += mResults.getHeight();
        }
        return h;
    }

    public void startEmojiSearch() {
        enterMode(MODE_EMOJI_SEARCH);
    }

    public void startTranslate() {
        enterMode(MODE_TRANSLATE);
    }

    private void enterMode(final int mode) {
        if (mHost == null) return;
        mHost.tbFinishComposing();
        mMode = mode;
        mPicker = PICKER_NONE;
        mBuffer.setLength(0);
        clearTranslationState();
        mStatus = null;
        mUndoText = null;
        if (mode == MODE_TRANSLATE) {
            mSource = TranslateBoardSettings.sourceLanguage(getContext());
            mTarget = TranslateBoardSettings.targetLanguage(getContext());
        } else if (mode == MODE_EMOJI_SEARCH) {
            loadEmojiIndex();
        }
        mIdleGroup.setVisibility(GONE);
        mActiveGroup.setVisibility(VISIBLE);
        mResults.setVisibility(VISIBLE);
        setVisibility(VISIBLE);
        mModeIcon.setImageResource(mode == MODE_TRANSLATE ? R.drawable.ic_tb_translate
                : R.drawable.ic_tb_search);
        mLangGroup.setVisibility(mode == MODE_TRANSLATE ? VISIBLE : GONE);
        render();
        mHost.tbOnModeChanged();
    }

    public void exitMode() {
        mHandler.removeCallbacks(mTranslateRunnable);
        mRequestId++;
        final boolean changed = mMode != MODE_NONE;
        mMode = MODE_NONE;
        mPicker = PICKER_NONE;
        mBuffer.setLength(0);
        clearTranslationState();
        mIdleGroup.setVisibility(GONE);
        mActiveGroup.setVisibility(GONE);
        setVisibility(GONE);
        if (mResults != null) {
            mResults.setVisibility(GONE);
            mResultsContainer.removeAllViews();
        }
        if (changed && mHost != null) mHost.tbOnModeChanged();
    }

    private void clearTranslationState() {
        mTranslatedFor = null;
        mTranslation = null;
        mDetected = null;
        mError = null;
        mLoading = false;
        mInsertWhenReady = false;
    }

    private void loadEmojiIndex() {
        if (mEmojiIndexReady) return;
        final Locale locale = mHost.tbGetCurrentLocale();
        final EmojiSearchIndex index = mEmojiIndex;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            index.ensureLoaded(locale);
            mHandler.post(() -> {
                mEmojiIndexReady = true;
                if (mMode == MODE_EMOJI_SEARCH) render();
            });
        });
    }

    // ---------------------------------------------------------------------------------------
    // Key handling

    /**
     * Handle a key code / code point while capturing.
     * @return true if consumed; false if the normal keyboard logic should process it.
     */
    public boolean onCodeInput(final int keyCode, final int codePoint) {
        if (!isCapturingInput()) return false;
        if (keyCode == Constants.CODE_EMOJI && mMode == MODE_EMOJI_SEARCH) {
            exitMode();
            return false;
        }
        if (keyCode == Constants.CODE_DELETE) {
            if (mBuffer.length() == 0) {
                // Let backspace work on the editor, e.g. to delete an inserted emoji.
                return false;
            }
            final int len = mBuffer.length();
            final int cpLen = Character.charCount(mBuffer.codePointBefore(len));
            mBuffer.setLength(len - cpLen);
            onBufferChanged();
            return true;
        }
        if (keyCode == Constants.CODE_ENTER || codePoint == Constants.CODE_ENTER) {
            if (mBuffer.length() == 0) {
                return false;
            }
            onAction();
            return true;
        }
        if (codePoint > 0) {
            mBuffer.appendCodePoint(codePoint);
            onBufferChanged();
            return true;
        }
        return false;
    }

    /** Multi character output (e.g. ".com" key, or an emoji from the palette). */
    public boolean onTextInput(final String text) {
        if (!isCapturingInput() || text == null) return false;
        mBuffer.append(text);
        onBufferChanged();
        return true;
    }

    private void onBufferChanged() {
        mStatus = null;
        mUndoText = null;
        if (mMode == MODE_TRANSLATE) {
            mPicker = PICKER_NONE;
            mHandler.removeCallbacks(mTranslateRunnable);
            if (mBuffer.toString().trim().isEmpty()) {
                mRequestId++;
                clearTranslationState();
            } else {
                mHandler.postDelayed(mTranslateRunnable, TRANSLATE_DEBOUNCE_MS);
            }
        }
        render();
    }

    /** Enter key while capturing. */
    private void onAction() {
        if (mMode == MODE_EMOJI_SEARCH) {
            final List<String> results = mEmojiIndex.search(mBuffer.toString(), 1);
            if (!results.isEmpty()) commitEmoji(results.get(0));
        } else if (mMode == MODE_TRANSLATE) {
            insertTranslation();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Translation

    private void startLiveTranslation() {
        final String text = mBuffer.toString();
        if (text.trim().isEmpty()) return;
        if (text.equals(mTranslatedFor) && mTranslation != null) return;
        final int id = ++mRequestId;
        mLoading = true;
        mError = null;
        render();
        mTranslator.translate(text, mSource, mTarget, new Translator.Callback() {
            @Override
            public void onResult(final String translation, final String detected) {
                if (id != mRequestId) return;
                mLoading = false;
                mTranslatedFor = text;
                mTranslation = translation;
                mDetected = detected;
                if (mInsertWhenReady) {
                    mInsertWhenReady = false;
                    insertTranslation();
                    return;
                }
                render();
            }

            @Override
            public void onError(final String message) {
                if (id != mRequestId) return;
                mLoading = false;
                mInsertWhenReady = false;
                mError = message;
                render();
            }
        });
    }

    private void insertTranslation() {
        final String text = mBuffer.toString();
        if (text.trim().isEmpty()) return;
        if (mTranslation == null || !text.equals(mTranslatedFor)) {
            mInsertWhenReady = true;
            mHandler.removeCallbacks(mTranslateRunnable);
            startLiveTranslation();
            return;
        }
        String out = mTranslation;
        final InputConnection ic = mHost.tbGetInputConnection();
        if (ic != null) {
            final CharSequence before = ic.getTextBeforeCursor(1, 0);
            if (!TextUtils.isEmpty(before) && !Character.isWhitespace(before.charAt(0))
                    && !out.isEmpty() && !Character.isWhitespace(out.charAt(0))) {
                out = " " + out;
            }
        }
        mHost.tbCommitText(out);
        mBuffer.setLength(0);
        clearTranslationState();
        mStatus = getContext().getString(R.string.tb_translated) + " ✓";
        render();
    }

    /** Translate the selection, or the whole field, and replace it in place. */
    /** Checks only the clip's type; its text is read when the user taps the chip. */
    private boolean clipboardHasText() {
        try {
            final android.content.ClipboardManager cm =
                    getContext().getSystemService(android.content.ClipboardManager.class);
            final android.content.ClipDescription d =
                    cm == null ? null : cm.getPrimaryClipDescription();
            return d != null && d.hasMimeType("text/*");
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Opens the translation window for the copied text, into your own language. */
    private void translateClipboard() {
        final android.content.ClipboardManager cm =
                getContext().getSystemService(android.content.ClipboardManager.class);
        final android.content.ClipData clip = cm == null ? null : cm.getPrimaryClip();
        final CharSequence text = clip == null || clip.getItemCount() == 0 ? null
                : clip.getItemAt(0).coerceToText(getContext());
        if (TextUtils.isEmpty(text)) {
            mStatus = getContext().getString(R.string.tb_popup_no_text);
            render();
            return;
        }
        final android.content.Intent intent = new android.content.Intent(getContext(),
                TranslatePopupActivity.class)
                .putExtra(TranslatePopupActivity.EXTRA_TEXT, text.toString())
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        exitMode();
        getContext().startActivity(intent);
    }

    private void translateField() {
        final InputConnection ic = mHost.tbGetInputConnection();
        if (ic == null) return;
        mHost.tbFinishComposing();
        final ExtractedTextRequest req = new ExtractedTextRequest();
        req.hintMaxChars = MAX_FIELD_CHARS;
        final ExtractedText et = ic.getExtractedText(req, 0);
        final CharSequence selected = ic.getSelectedText(0);
        final boolean useSelection = !TextUtils.isEmpty(selected);
        final String original;
        if (useSelection) {
            original = selected.toString();
        } else if (et != null && et.text != null) {
            original = et.text.toString();
        } else {
            final CharSequence b = ic.getTextBeforeCursor(MAX_FIELD_CHARS, 0);
            final CharSequence a = ic.getTextAfterCursor(MAX_FIELD_CHARS, 0);
            original = (b == null ? "" : b.toString()) + (a == null ? "" : a.toString());
        }
        if (original.trim().isEmpty()) {
            mStatus = getContext().getString(R.string.tb_field_empty);
            render();
            return;
        }
        final int id = ++mRequestId;
        mLoading = true;
        mError = null;
        mStatus = null;
        render();
        mTranslator.translate(original, mSource, mTarget, new Translator.Callback() {
            @Override
            public void onResult(final String translation, final String detected) {
                if (id != mRequestId) return;
                mLoading = false;
                final InputConnection ic2 = mHost.tbGetInputConnection();
                if (ic2 == null) return;
                ic2.beginBatchEdit();
                if (!useSelection) {
                    selectAll(ic2);
                }
                ic2.commitText(translation, 1);
                ic2.endBatchEdit();
                mUndoText = original;
                mStatus = getContext().getString(R.string.tb_translated) + " ✓";
                render();
            }

            @Override
            public void onError(final String message) {
                if (id != mRequestId) return;
                mLoading = false;
                mError = message;
                render();
            }
        });
    }

    private static void selectAll(final InputConnection ic) {
        final ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
        if (et != null && et.text != null) {
            ic.setSelection(0, et.text.length() + Math.max(0, et.startOffset));
        } else {
            // Fall back: delete everything around the cursor.
            final CharSequence b = ic.getTextBeforeCursor(MAX_FIELD_CHARS, 0);
            final CharSequence a = ic.getTextAfterCursor(MAX_FIELD_CHARS, 0);
            ic.deleteSurroundingText(b == null ? 0 : b.length(), a == null ? 0 : a.length());
        }
    }

    private void undoFieldTranslation() {
        final InputConnection ic = mHost.tbGetInputConnection();
        if (ic == null || mUndoText == null) return;
        mHost.tbFinishComposing();
        ic.beginBatchEdit();
        selectAll(ic);
        ic.commitText(mUndoText, 1);
        ic.endBatchEdit();
        mUndoText = null;
        mStatus = null;
        render();
    }

    private void setLanguages(final String source, final String target) {
        mSource = source;
        mTarget = target;
        TranslateBoardSettings.setLanguages(getContext(), source, target);
        mRequestId++;
        clearTranslationState();
        if (!mBuffer.toString().trim().isEmpty()) {
            startLiveTranslation();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Emoji

    private void commitEmoji(final String emoji) {
        mHost.tbCommitText(emoji);
    }

    // ---------------------------------------------------------------------------------------
    // Rendering

    private String langLabel(final String code) {
        if (TranslateBoardSettings.AUTO.equals(code)) {
            return getContext().getString(R.string.tb_auto);
        }
        return code.toUpperCase(Locale.ROOT);
    }

    private void render() {
        if (mMode == MODE_NONE || mResultsContainer == null) return;
        // Toolbar: query text with a cursor, or a hint.
        if (mBuffer.length() == 0) {
            mQuery.setText(mMode == MODE_TRANSLATE ? R.string.tb_translate_hint
                    : R.string.tb_emoji_hint);
            mQuery.setAlpha(0.6f);
        } else {
            mQuery.setText(mBuffer.toString() + "▏");
            mQuery.setAlpha(1f);
        }
        if (mMode == MODE_TRANSLATE) {
            mLangSource.setText(langLabel(mSource));
            mLangTarget.setText(langLabel(mTarget));
            mLangSource.setTypeface(null, mPicker == PICKER_SOURCE ? Typeface.BOLD
                    : Typeface.NORMAL);
            mLangTarget.setTypeface(null, mPicker == PICKER_TARGET ? Typeface.BOLD
                    : Typeface.NORMAL);
        }

        mResultsContainer.removeAllViews();
        mResults.scrollTo(0, 0);
        if (mMode == MODE_EMOJI_SEARCH) {
            renderEmoji();
        } else if (mPicker != PICKER_NONE) {
            renderLanguagePicker();
        } else {
            renderTranslation();
        }
    }

    private void renderEmoji() {
        if (!mEmojiIndexReady) {
            addLabel(getContext().getString(R.string.tb_emoji_loading), true);
            return;
        }
        if (mBuffer.toString().trim().isEmpty()) {
            addLabel(getContext().getString(R.string.tb_emoji_start_typing), true);
            return;
        }
        final List<String> results = mEmojiIndex.search(mBuffer.toString(), MAX_EMOJI_RESULTS);
        if (results.isEmpty()) {
            addLabel(getContext().getString(R.string.tb_emoji_none), true);
            return;
        }
        final int width = getResources().getDimensionPixelSize(R.dimen.tb_emoji_result_width);
        for (final String emoji : results) {
            final TextView tv = newWordView();
            tv.setText(emoji);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    getResources().getDimension(R.dimen.tb_emoji_result_text_size));
            tv.setMinWidth(width);
            tv.setPadding(0, 0, 0, 0);
            tv.setContentDescription(emoji);
            tv.setOnClickListener(v -> {
                mHost.tbPerformKeyFeedback(v);
                commitEmoji(emoji);
            });
            mResultsContainer.addView(tv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private void renderTranslation() {
        if (mError != null) {
            addLabel(getContext().getString(R.string.tb_error, mError), false);
        }
        if (mBuffer.toString().trim().isEmpty()) {
            if (mLoading) {
                addLabel(getContext().getString(R.string.tb_translating), true);
                return;
            }
            if (mStatus != null) addLabel(mStatus, true);
            if (mUndoText != null) {
                addChip(getContext().getString(R.string.tb_undo), v -> undoFieldTranslation());
            }
            final InputConnection ic = mHost.tbGetInputConnection();
            final CharSequence sel = ic == null ? null : ic.getSelectedText(0);
            addChip(getContext().getString(TextUtils.isEmpty(sel) ? R.string.tb_translate_field
                    : R.string.tb_translate_selection), v -> translateField());
            if (clipboardHasText()) {
                addChip(getContext().getString(R.string.tb_translate_clipboard),
                        v -> translateClipboard());
            }
            addChip(getContext().getString(R.string.lens_translate_screen), v -> {
                exitMode();
                mHost.tbTranslateScreen();
            });
            return;
        }
        if (mError != null) return;
        final TextView preview = newWordView();
        preview.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        preview.setEllipsize(TextUtils.TruncateAt.START);
        if (mTranslation != null && mBuffer.toString().equals(mTranslatedFor)) {
            preview.setText(mTranslation);
            preview.setTypeface(null, Typeface.BOLD);
        } else {
            preview.setText(R.string.tb_translating);
            preview.setAlpha(0.6f);
        }
        preview.setOnClickListener(v -> insertTranslation());
        if (mResults.getWidth() > 0) {
            // Keep the "Insert" chip on screen; long translations are ellipsized at the start.
            preview.setMaxWidth((int) (mResults.getWidth() * 0.68f));
        }
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        mResultsContainer.addView(preview, lp);
        if (mDetected != null && TranslateBoardSettings.AUTO.equals(mSource)
                && mTranslation != null) {
            addLabel(mDetected.toUpperCase(Locale.ROOT) + "→" + langLabel(mTarget), true);
        }
        addChip(getContext().getString(R.string.tb_insert) + " ↵", v -> insertTranslation());
    }

    private void renderLanguagePicker() {
        final boolean source = mPicker == PICKER_SOURCE;
        addLabel(getContext().getString(source ? R.string.tb_pick_source : R.string.tb_pick_target),
                true);
        if (source) {
            addLanguageChip(TranslateBoardSettings.AUTO, true);
        }
        // Recently used languages first, then all others by name.
        for (final String code : TranslateBoardSettings.languagesForPicker(getContext())) {
            addLanguageChip(code, source);
        }
    }

    private void addLanguageChip(final String code, final boolean source) {
        final String current = source ? mSource : mTarget;
        final String name = TranslateBoardSettings.AUTO.equals(code)
                ? getContext().getString(R.string.tb_auto) : TranslateBoardSettings.displayName(code);
        final TextView chip = addChip(name, v -> {
            mPicker = PICKER_NONE;
            TranslateBoardSettings.noteLanguageUsed(getContext(), code);
            if (source) {
                setLanguages(code, code.equals(mTarget) ? mSource : mTarget);
            } else {
                setLanguages(code.equals(mSource) ? mTarget : mSource, code);
            }
            if (TranslateBoardSettings.AUTO.equals(mTarget)) mTarget = "en";
            render();
        });
        if (code.equals(current)) {
            chip.setTypeface(null, Typeface.BOLD);
            chip.setPaintFlags(chip.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        }
    }

    private TextView newWordView() {
        final TextView tv = new TextView(getContext(), null, R.attr.suggestionWordStyle);
        // maxLines instead of singleLine: no horizontally scrolling layout needed.
        tv.setSingleLine(false);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setSoundEffectsEnabled(false);
        tv.setHapticFeedbackEnabled(false);
        return tv;
    }

    private TextView addLabel(final String text, final boolean dim) {
        final TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(mTextColors);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        final int pad = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12,
                getResources().getDisplayMetrics()));
        tv.setPadding(pad, 0, pad, 0);
        if (dim) tv.setAlpha(0.7f);
        mResultsContainer.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return tv;
    }

    private TextView addChip(final String text, final View.OnClickListener listener) {
        final TextView tv = newWordView();
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setOnClickListener(v -> {
            mHost.tbPerformKeyFeedback(v);
            listener.onClick(v);
        });
        mResultsContainer.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return tv;
    }

    // ---------------------------------------------------------------------------------------

    @Override
    public void onClick(final View v) {
        if (mHost == null) return;
        mHost.tbPerformKeyFeedback(v);
        if (v == mBtnTranslate) {
            startTranslate();
        } else if (v == mBtnClose) {
            final boolean wasEmojiSearch = mMode == MODE_EMOJI_SEARCH;
            exitMode();
            if (wasEmojiSearch) mHost.tbShowEmojiPalette();
        } else if (v == mLangSource) {
            mPicker = mPicker == PICKER_SOURCE ? PICKER_NONE : PICKER_SOURCE;
            render();
        } else if (v == mLangTarget) {
            mPicker = mPicker == PICKER_TARGET ? PICKER_NONE : PICKER_TARGET;
            render();
        } else if (v == mLangSwap) {
            if (!TranslateBoardSettings.AUTO.equals(mSource)) {
                setLanguages(mTarget, mSource);
            } else if (mDetected != null) {
                setLanguages(mTarget, mDetected);
            }
            mPicker = PICKER_NONE;
            render();
        } else if (v == mQuery) {
            mPicker = PICKER_NONE;
            render();
        }
    }
}
