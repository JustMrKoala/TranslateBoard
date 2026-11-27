package com.android.inputmethod.latin.translateboard;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.android.inputmethod.latin.R;

/**
 * Small window on top of the current app that translates received text into your own language.
 * Opened from the text selection menu ("Translate"), the share sheet, or the keyboard's
 * "Translate clipboard" chip.
 */
public final class TranslatePopupActivity extends Activity {
    /** Text to translate when started from the keyboard. */
    public static final String EXTRA_TEXT = Intent.EXTRA_TEXT;

    private Translator mTranslator;
    private String mText;
    private String mTarget;
    private String mTranslation;
    private int mRequestId;

    private TextView mTranslationView;
    private TextView mSourceLabel;
    private Button mCopy;
    private Button mReplace;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mText = textFrom(getIntent());
        if (TextUtils.isEmpty(mText) || mText.trim().isEmpty()) {
            Toast.makeText(this, R.string.tb_popup_no_text, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        mText = mText.trim();
        setContentView(R.layout.tb_popup);
        mTranslator = new Translator(this);
        mTarget = TranslateBoardSettings.ownLanguage(this);

        mTranslationView = findViewById(R.id.tb_popup_translation);
        mSourceLabel = findViewById(R.id.tb_popup_source_label);
        ((TextView) findViewById(R.id.tb_popup_original)).setText(mText);
        mCopy = findViewById(R.id.tb_popup_copy);
        mReplace = findViewById(R.id.tb_popup_replace);
        findViewById(R.id.tb_popup_close).setOnClickListener(v -> finish());
        mCopy.setOnClickListener(v -> copy());
        // From the selection menu in an editable field, the translation can replace the text.
        final boolean editable = Intent.ACTION_PROCESS_TEXT.equals(getIntent().getAction())
                && !getIntent().getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false);
        mReplace.setVisibility(editable ? View.VISIBLE : View.GONE);
        mReplace.setOnClickListener(v -> replace());

        setUpTargetSpinner();
        limitScrollHeight();
        translate();
    }

    static String textFrom(final Intent intent) {
        if (intent == null) return null;
        CharSequence text = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(intent.getAction())) {
            text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        }
        if (text == null) text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        return text == null ? null : text.toString();
    }

    private void setUpTargetSpinner() {
        final String[] codes = TranslateBoardSettings.languagesForPicker(this)
                .toArray(new String[0]);
        final String[] names = new String[codes.length];
        int selected = 0;
        for (int i = 0; i < codes.length; i++) {
            names[i] = TranslateBoardSettings.displayName(codes[i]);
            if (codes[i].equals(mTarget)) selected = i;
        }
        final Spinner spinner = findViewById(R.id.tb_popup_target);
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected, false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (codes[pos].equals(mTarget)) return;
                mTarget = codes[pos];
                TranslateBoardSettings.noteLanguageUsed(TranslatePopupActivity.this, mTarget);
                TranslateBoardSettings.setOwnLanguage(TranslatePopupActivity.this, mTarget);
                translate();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    /** Keep the buttons on screen for long texts: cap the scrolling part at 60% of the screen. */
    private void limitScrollHeight() {
        final ScrollView scroll = findViewById(R.id.tb_popup_scroll);
        final int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.6f);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            final ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (b - t > max && lp.height != max) {
                lp.height = max;
                v.setLayoutParams(lp);
            }
        });
    }

    private void translate() {
        final int id = ++mRequestId;
        mTranslation = null;
        mCopy.setEnabled(false);
        mReplace.setEnabled(false);
        mTranslationView.setText(R.string.tb_translating);
        mTranslationView.setAlpha(0.6f);
        mSourceLabel.setText(R.string.tb_popup_original);
        mTranslator.translate(mText, TranslateBoardSettings.AUTO, mTarget,
                new Translator.Callback() {
                    @Override
                    public void onResult(final String translation, final String detected) {
                        if (id != mRequestId || isFinishing()) return;
                        mTranslation = translation;
                        mTranslationView.setText(translation);
                        mTranslationView.setAlpha(1f);
                        mCopy.setEnabled(true);
                        mReplace.setEnabled(true);
                        final String name = detected == null ? null
                                : TranslateBoardSettings.displayName(detected);
                        mSourceLabel.setText(name == null
                                ? getString(R.string.tb_popup_original)
                                : getString(R.string.tb_popup_original) + " · " + name);
                    }

                    @Override
                    public void onError(final String message) {
                        if (id != mRequestId || isFinishing()) return;
                        mTranslationView.setText(getString(R.string.tb_error, message));
                        mTranslationView.setAlpha(1f);
                    }
                });
    }

    private void copy() {
        if (mTranslation == null) return;
        final ClipboardManager cm = getSystemService(ClipboardManager.class);
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.tb_popup_title), mTranslation));
        // Android 13+ shows its own confirmation.
        if (android.os.Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, R.string.tb_popup_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void replace() {
        if (mTranslation == null) return;
        setResult(RESULT_OK, new Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, mTranslation));
        finish();
    }
}
