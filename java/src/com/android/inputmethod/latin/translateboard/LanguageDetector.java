package com.android.inputmethod.latin.translateboard;

import android.content.Context;
import android.icu.util.ULocale;
import android.os.Build;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextClassifier;
import android.view.textclassifier.TextLanguage;

import java.util.Arrays;

/**
 * On-device language detection (Android's text classifier), used to group texts per language
 * so fewer requests go to the translation service. Returns null when unsure; the service then
 * detects the language itself. Must not be called on the main thread.
 */
final class LanguageDetector {
    interface Detector {
        String detect(String text);
    }

    /** Test hook. */
    static volatile Detector sTestDetector;

    /** Shorter texts are too unreliable to classify. */
    private static final int MIN_LENGTH = 12;
    private static final float MIN_CONFIDENCE = 0.8f;

    private LanguageDetector() {}

    static String detect(final Context context, final String text) {
        final Detector test = sTestDetector;
        if (test != null) return test.detect(text);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || text.trim().length() < MIN_LENGTH) {
            return null;
        }
        try {
            final TextClassificationManager tcm =
                    context.getSystemService(TextClassificationManager.class);
            if (tcm == null) return null;
            final TextClassifier tc = tcm.getTextClassifier();
            final TextLanguage result = tc.detectLanguage(
                    new TextLanguage.Request.Builder(text).build());
            if (result.getLocaleHypothesisCount() == 0) return null;
            final ULocale best = result.getLocale(0);
            if (result.getConfidenceScore(best) < MIN_CONFIDENCE) return null;
            final String code = TranslateBoardSettings.normalize(best.getLanguage());
            return Arrays.asList(TranslateBoardSettings.LANGUAGES).contains(code) ? code : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
