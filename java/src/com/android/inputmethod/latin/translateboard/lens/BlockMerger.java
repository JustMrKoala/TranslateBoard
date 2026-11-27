package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * OCR sometimes returns each line of a chat bubble as its own paragraph (especially with dark
 * themes). Joins blocks that are directly below each other and share a left edge, then drops
 * blocks without real words (clock times, icons).
 */
final class BlockMerger {
    private BlockMerger() {}

    static List<TextBlock> finish(final List<TextBlock> raw) {
        final List<TextBlock> merged = merge(raw);
        final List<TextBlock> out = new ArrayList<>();
        for (final TextBlock b : merged) {
            if (TextCleanup.isMeaningful(b.text)) out.add(b);
        }
        return out;
    }

    static List<TextBlock> merge(final List<TextBlock> raw) {
        final List<TextBlock> blocks = new ArrayList<>(raw);
        blocks.sort((a, b) -> Integer.compare(a.bounds.top, b.bounds.top));
        final List<TextBlock> out = new ArrayList<>();
        for (final TextBlock b : blocks) {
            int target = -1;
            for (int i = out.size() - 1; i >= 0; i--) {
                if (belongsBelow(out.get(i), b)) {
                    target = i;
                    break;
                }
            }
            if (target < 0) {
                out.add(b);
            } else {
                final TextBlock a = out.get(target);
                final Rect r = new Rect(a.bounds);
                r.union(b.bounds);
                out.set(target, new TextBlock(r, TextCleanup.clean(a.text + "\n" + b.text),
                        Math.min(a.lineHeight, b.lineHeight),
                        Math.min(a.confidence, b.confidence)));
            }
        }
        return out;
    }

    /** True if {@code b} continues {@code a} on the next line. */
    static boolean belongsBelow(final TextBlock a, final TextBlock b) {
        final int lh = Math.min(a.lineHeight, b.lineHeight);
        final int gap = b.bounds.top - a.bounds.bottom;
        if (gap < -lh / 2 || gap > lh * 0.75f) return false;
        // Similar text size.
        if (Math.max(a.lineHeight, b.lineHeight) > 1.5f * lh) return false;
        // Same left edge (left-aligned text in a bubble or paragraph).
        return Math.abs(a.bounds.left - b.bounds.left) <= lh;
    }
}
