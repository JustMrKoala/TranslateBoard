package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

/** Turns raw OCR paragraphs into text worth translating. */
final class TextCleanup {
    private TextCleanup() {}

    /** Joins the lines of a paragraph (OCR breaks at every visual line). */
    static String clean(final String raw) {
        final StringBuilder sb = new StringBuilder();
        for (String line : raw.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            if (sb.length() > 0) {
                final char last = sb.charAt(sb.length() - 1);
                if (last == '-' && sb.length() > 1
                        && Character.isLetter(sb.charAt(sb.length() - 2))
                        && Character.isLowerCase(line.codePointAt(0))) {
                    sb.setLength(sb.length() - 1); // hyphenated word
                } else {
                    sb.append(isCjk(last) ? "" : " ");
                }
            }
            sb.append(line);
        }
        return sb.toString();
    }

    static int lineCount(final String raw) {
        int n = 0;
        for (final String line : raw.split("\n")) {
            if (!line.trim().isEmpty()) n++;
        }
        return Math.max(1, n);
    }

    /** At least two letters: skips clock times, icons read as symbols, stray characters. */
    static boolean isMeaningful(final String t) {
        int letters = 0;
        for (int i = 0; i < t.length(); ) {
            final int cp = t.codePointAt(i);
            if (Character.isLetter(cp)) letters++;
            i += Character.charCount(cp);
        }
        return letters >= 2;
    }

    private static boolean isCjk(final char c) {
        final Character.UnicodeScript s = Character.UnicodeScript.of(c);
        return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA
                || s == Character.UnicodeScript.KATAKANA;
    }
}
