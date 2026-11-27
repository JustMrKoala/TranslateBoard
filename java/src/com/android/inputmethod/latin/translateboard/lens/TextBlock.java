package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.graphics.Rect;

/** A piece of recognized text (roughly a paragraph, e.g. one chat bubble). */
public final class TextBlock {
    public final Rect bounds;
    public final String text;
    /** Approximate height of one line of text, in image pixels. */
    public final int lineHeight;
    /** OCR confidence 0-100 (100 when unknown). */
    public final float confidence;

    public TextBlock(final Rect bounds, final String text) {
        this(bounds, text, bounds.height());
    }

    public TextBlock(final Rect bounds, final String text, final int lineHeight) {
        this(bounds, text, lineHeight, 100f);
    }

    public TextBlock(final Rect bounds, final String text, final int lineHeight,
            final float confidence) {
        this.bounds = bounds;
        this.text = text;
        this.lineHeight = Math.max(1, lineHeight);
        this.confidence = confidence;
    }

    @Override
    public String toString() {
        return text + " @" + bounds.toShortString();
    }
}
