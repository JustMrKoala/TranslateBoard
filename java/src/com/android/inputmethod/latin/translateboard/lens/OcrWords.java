package com.android.inputmethod.latin.translateboard.lens;

import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds text blocks from OCR words, leaving out what is not text: emoji, icons and stray
 * symbols that Tesseract reads as characters such as "©", "@", "Q" or "&amp;".
 */
final class OcrWords {
    /** One recognized word. */
    static final class Word {
        final String text;
        final float confidence;
        final Rect bounds;
        /** First word of a paragraph / of a line. */
        final boolean paragraphStart;
        final boolean lineStart;

        Word(final String text, final float confidence, final Rect bounds,
                final boolean paragraphStart, final boolean lineStart) {
            this.text = text;
            this.confidence = confidence;
            this.bounds = bounds;
            this.paragraphStart = paragraphStart;
            this.lineStart = lineStart;
        }
    }

    /** Words below this confidence are dropped. */
    static final float MIN_CONFIDENCE = 35f;
    /** Very short words need more confidence (emoji often come out as 1–2 characters). */
    static final float MIN_SHORT_CONFIDENCE = 60f;
    /** Punctuation on its own ("?" after a space) needs to be read clearly. */
    static final float MIN_PUNCTUATION_CONFIDENCE = 75f;
    private static final String PUNCTUATION = "?!.,:;-–—…\"'()¿¡";

    private static final java.util.regex.Pattern TIME =
            java.util.regex.Pattern.compile("\\d{1,2}[:.]\\d{2}");
    private static final java.util.regex.Pattern CHECKMARKS =
            java.util.regex.Pattern.compile("[vVwW\u2713\u2714]{1,3}");

    private OcrWords() {}

    /** The word without junk symbols around it, or null to leave it out. */
    static String clean(final String raw, final float confidence) {
        if (raw == null || confidence < MIN_CONFIDENCE) return null;
        String t = raw.trim();
        // Count symbols in the whole token: "@Q&" is an icon even after trimming the edges.
        int rawLetters = 0;
        int rawSymbols = 0;
        for (int i = 0; i < t.length(); ) {
            final int cp = t.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) rawLetters++;
            else if (!isWordChar(cp)) rawSymbols++;
            i += Character.charCount(cp);
        }
        if (rawLetters > 0 && rawSymbols >= rawLetters) return null;
        int a = 0;
        int b = t.length();
        while (a < b && isJunk(t.codePointAt(a))) a += Character.charCount(t.codePointAt(a));
        while (b > a && isJunk(t.codePointBefore(b))) b -= Character.charCount(t.codePointBefore(b));
        t = t.substring(a, b);
        if (t.isEmpty()) return null;
        int letters = 0;
        int other = 0;
        for (int i = 0; i < t.length(); ) {
            final int cp = t.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) letters++;
            else if (!isWordChar(cp)) other++;
            i += Character.charCount(cp);
        }
        if (letters == 0) {
            // Only punctuation, or only symbols: keep clear punctuation only.
            return other == 0 && confidence >= MIN_PUNCTUATION_CONFIDENCE ? t : null;
        }
        final int length = t.codePointCount(0, t.length());
        if (length <= 2 && confidence < MIN_SHORT_CONFIDENCE) return null;
        return t;
    }

    /** Punctuation, currency and signs that belong to words ("€5", "50%", "1/2"). */
    private static boolean isWordChar(final int cp) {
        return PUNCTUATION.indexOf(cp) >= 0 || "%+/".indexOf(cp) >= 0
                || Character.getType(cp) == Character.CURRENCY_SYMBOL;
    }

    /** Emoji, icons and decorations that are never part of a word's edge. */
    static boolean isJunk(final int cp) {
        switch (Character.getType(cp)) {
            case Character.OTHER_SYMBOL:
            case Character.MODIFIER_SYMBOL:
            case Character.PRIVATE_USE:
            case Character.SURROGATE:
            case Character.UNASSIGNED:
            case Character.CONTROL:
                return true;
            default:
                return "|¦§©®™°¤•·~^`_=<>*#@".indexOf(cp) >= 0;
        }
    }

    /** Groups the kept words into paragraphs (one block per paragraph). */
    static List<TextBlock> assemble(final List<Word> words) {
        final List<TextBlock> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        Rect bounds = null;
        int lines = 0;
        float confSum = 0;
        int kept = 0;
        boolean newLine = false;
        boolean lastWasTime = false;
        for (final Word w : words) {
            if (w.paragraphStart && sb.length() > 0) {
                out.add(block(sb, bounds, lines, confSum / kept));
                sb = new StringBuilder();
                bounds = null;
                lines = 0;
                confSum = 0;
                kept = 0;
            }
            if (w.paragraphStart || w.lineStart) newLine = true;
            final String t = clean(w.text, w.confidence);
            if (t == null) continue;
            // Read receipts (✓ / ✓✓) after a message time come out as "v", "vv" or "W".
            if (lastWasTime && CHECKMARKS.matcher(t).matches()) continue;
            lastWasTime = TIME.matcher(t).matches();
            if (sb.length() == 0) {
                lines = 1;
            } else if (newLine) {
                sb.append('\n');
                lines++;
            } else {
                sb.append(' ');
            }
            newLine = false;
            sb.append(t);
            if (bounds == null) bounds = new Rect(w.bounds);
            else bounds.union(w.bounds);
            confSum += w.confidence;
            kept++;
        }
        if (sb.length() > 0) out.add(block(sb, bounds, lines, confSum / kept));
        return out;
    }

    private static TextBlock block(final StringBuilder sb, final Rect bounds, final int lines,
            final float confidence) {
        final String raw = sb.toString();
        return new TextBlock(bounds, TextCleanup.clean(raw),
                bounds.height() / Math.max(1, lines), confidence);
    }
}
