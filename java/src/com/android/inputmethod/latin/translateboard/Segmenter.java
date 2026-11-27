package com.android.inputmethod.latin.translateboard;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits text into sentences, so each sentence can be translated and cached on its own: when
 * the user edits one sentence, only that sentence has to be translated again.
 */
final class Segmenter {
    /** A sentence plus the whitespace around it, so the text can be put back together. */
    static final class Segment {
        final String before;
        final String text;
        final String after;

        Segment(final String before, final String text, final String after) {
            this.before = before;
            this.text = text;
            this.after = after;
        }
    }

    private Segmenter() {}

    static List<Segment> split(final String input) {
        final List<Segment> out = new ArrayList<>();
        final BreakIterator it = BreakIterator.getSentenceInstance(Locale.ROOT);
        it.setText(input);
        int start = it.first();
        for (int end = it.next(); end != BreakIterator.DONE; start = end, end = it.next()) {
            final String piece = input.substring(start, end);
            int a = 0;
            while (a < piece.length() && Character.isWhitespace(piece.charAt(a))) a++;
            int b = piece.length();
            while (b > a && Character.isWhitespace(piece.charAt(b - 1))) b--;
            out.add(new Segment(piece.substring(0, a), piece.substring(a, b),
                    piece.substring(b)));
        }
        if (out.isEmpty()) out.add(new Segment("", input, ""));
        return out;
    }
}
