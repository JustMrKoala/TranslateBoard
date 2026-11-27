package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shows the screenshot and paints the translation of each recognized text block over the
 * original text, in the block's own background colour. Tap a block to see the original.
 */
public final class ScreenshotView extends View {
    public interface Listener {
        /** Long-press on a block: show its full text and translation. */
        void onBlockLongPressed(int index);
    }

    private Bitmap mBitmap;
    private final List<TextBlock> mBlocks = new ArrayList<>();
    private String[] mTranslations = new String[0];
    private int[] mBackgrounds = new int[0];
    /** Detected source language per block (null if unknown or your own language). */
    private String[] mDetected = new String[0];
    private final TextPaint mTag = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** Blocks the user tapped to see the original text. */
    private final Set<Integer> mShowOriginal = new HashSet<>();
    private boolean mAllOriginal;
    private final Matrix mMatrix = new Matrix();
    private final Matrix mInverse = new Matrix();
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint();
    private final Paint mCover = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF mTmp = new RectF();
    private final float mPad;
    private final float mRadius;
    private final GestureDetector mGestures;
    private Listener mListener;

    public ScreenshotView(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        final float density = getResources().getDisplayMetrics().density;
        mPad = 3 * density;
        mRadius = 6 * density;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(2 * density);
        mStroke.setColor(context.getColor(R.color.lens_box_stroke));
        mFill.setColor(context.getColor(R.color.lens_box_fill));
        mTag.setTextSize(10 * getResources().getDisplayMetrics().scaledDensity);
        mTag.setFakeBoldText(true);
        mGestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(final MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(final MotionEvent e) {
                final int i = blockAt(e.getX(), e.getY());
                if (i < 0) return false;
                toggleOriginal(i);
                performClick();
                return true;
            }

            @Override
            public void onLongPress(final MotionEvent e) {
                final int i = blockAt(e.getX(), e.getY());
                if (i >= 0 && mListener != null) mListener.onBlockLongPressed(i);
            }
        });
    }

    public void setListener(final Listener l) {
        mListener = l;
    }

    public void setBitmap(final Bitmap b) {
        mBitmap = b;
        updateMatrix();
        invalidate();
    }

    public void setBlocks(final List<TextBlock> blocks) {
        mBlocks.clear();
        mBlocks.addAll(blocks);
        mTranslations = new String[blocks.size()];
        mDetected = new String[blocks.size()];
        mBackgrounds = new int[blocks.size()];
        for (int i = 0; i < blocks.size(); i++) {
            mBackgrounds[i] = mBitmap == null ? Color.WHITE
                    : sampleBackground(mBitmap, blocks.get(i).bounds);
        }
        mShowOriginal.clear();
        invalidate();
    }

    /** Translations in the order of the blocks (null: not translated yet). */
    public void setTranslations(final String[] translations) {
        mTranslations = Arrays.copyOf(translations, mBlocks.size());
        invalidate();
    }

    /** Translation of one block, with its detected language (shown as a small tag). */
    public void setTranslation(final int i, final String translation, final String detected) {
        if (i < 0 || i >= mBlocks.size()) return;
        mTranslations[i] = translation;
        mDetected[i] = detected;
        invalidate();
    }

    public String detectedAt(final int i) {
        return i < mDetected.length ? mDetected[i] : null;
    }

    public String translationAt(final int i) {
        return i < mTranslations.length ? mTranslations[i] : null;
    }

    public boolean hasTranslations() {
        for (final String t : mTranslations) if (t != null) return true;
        return false;
    }

    public List<TextBlock> getBlocks() {
        return Collections.unmodifiableList(mBlocks);
    }

    public void toggleOriginal(final int index) {
        if (!mShowOriginal.remove(index)) mShowOriginal.add(index);
        invalidate();
    }

    public void setAllOriginal(final boolean original) {
        mAllOriginal = original;
        mShowOriginal.clear();
        invalidate();
    }

    public boolean isAllOriginal() {
        return mAllOriginal;
    }

    /** Whether block {@code i} currently shows its translation. */
    public boolean showsTranslation(final int i) {
        return translationAt(i) != null && (mAllOriginal == mShowOriginal.contains(i));
    }

    /** Index of the block under view coordinates, or -1. */
    public int blockAt(final float x, final float y) {
        final float[] p = { x, y };
        mInverse.mapPoints(p);
        final float slop = mPad * 3;
        int best = -1;
        float bestArea = Float.MAX_VALUE;
        for (int i = 0; i < mBlocks.size(); i++) {
            final Rect r = mBlocks.get(i).bounds;
            if (p[0] >= r.left - slop && p[0] <= r.right + slop
                    && p[1] >= r.top - slop && p[1] <= r.bottom + slop) {
                final float area = (float) r.width() * r.height();
                if (area < bestArea) {
                    bestArea = area;
                    best = i;
                }
            }
        }
        return best;
    }

    /** Maps a block's bounds to view coordinates. */
    public RectF viewBounds(final TextBlock block) {
        final RectF r = new RectF(block.bounds);
        r.inset(-mPad, -mPad);
        mMatrix.mapRect(r);
        return r;
    }

    @Override
    protected void onSizeChanged(final int w, final int h, final int ow, final int oh) {
        updateMatrix();
    }

    private void updateMatrix() {
        mMatrix.reset();
        if (mBitmap != null && getWidth() > 0 && getHeight() > 0) {
            mMatrix.setRectToRect(new RectF(0, 0, mBitmap.getWidth(), mBitmap.getHeight()),
                    new RectF(0, 0, getWidth(), getHeight()), Matrix.ScaleToFit.CENTER);
        }
        mMatrix.invert(mInverse);
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        if (mBitmap == null) return;
        canvas.drawBitmap(mBitmap, mMatrix, mBitmapPaint);
        final float scale = mMatrix.mapRadius(1f);
        for (int i = 0; i < mBlocks.size(); i++) {
            final TextBlock block = mBlocks.get(i);
            mTmp.set(viewBounds(block));
            if (showsTranslation(i)) {
                drawTranslation(canvas, mTranslations[i], mTmp, block.lineHeight * scale,
                        mBackgrounds[i], i < mDetected.length ? mDetected[i] : null);
            } else if (mTranslations.length == 0 || translationAt(i) == null) {
                // Not translated (yet): just mark the text.
                canvas.drawRoundRect(mTmp, mRadius, mRadius, mFill);
                canvas.drawRoundRect(mTmp, mRadius, mRadius, mStroke);
            } else {
                // Original shown on request: thin outline so it can be tapped back.
                canvas.drawRoundRect(mTmp, mRadius, mRadius, mStroke);
            }
        }
    }

    /**
     * Covers the original text with its background colour and writes the translation in a
     * size that fits the same box (growing the box downwards when the text is much longer).
     */
    private void drawTranslation(final Canvas canvas, final String text, final RectF box,
            final float lineHeight, final int background, final String detected) {
        final int width = Math.max(1, Math.round(box.width() - 2 * mPad));
        float size = Math.max(10f, lineHeight * 0.72f);
        final float minSize = Math.max(9f * getResources().getDisplayMetrics().density * 0.8f,
                size * 0.6f);
        StaticLayout layout = layout(text, size, width);
        while (layout.getHeight() > box.height() - mPad && size > minSize) {
            size *= 0.92f;
            layout = layout(text, size, width);
        }
        final RectF cover = new RectF(box);
        cover.bottom = Math.max(box.bottom, box.top + layout.getHeight() + mPad * 2);
        mCover.setColor(background);
        canvas.drawRoundRect(cover, mRadius, mRadius, mCover);
        mText.setColor(isDark(background) ? 0xFFF5F5F5 : 0xFF111111);
        canvas.save();
        final float top = cover.top + Math.max(mPad, (cover.height() - layout.getHeight()) / 2f);
        canvas.translate(cover.left + mPad, top);
        layout.draw(canvas);
        canvas.restore();
        if (detected != null) {
            // Small language tag (e.g. "ES") in the top right corner.
            final String tag = detected.toUpperCase(java.util.Locale.ROOT);
            mTag.setColor(isDark(background) ? 0x99FFFFFF : 0x99000000);
            final float w = mTag.measureText(tag);
            canvas.drawText(tag, cover.right - w - mPad, cover.top + mTag.getTextSize() + mPad / 2,
                    mTag);
        }
    }

    private StaticLayout layout(final String text, final float size, final int width) {
        mText.setTextSize(size);
        mText.setColor(Color.BLACK);
        return StaticLayout.Builder.obtain(text, 0, text.length(), mText, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build();
    }

    static boolean isDark(final int color) {
        return (299 * Color.red(color) + 587 * Color.green(color) + 114 * Color.blue(color))
                / 1000 < 128;
    }

    /** The most common colour just around the text: the bubble or page background. */
    static int sampleBackground(final Bitmap bitmap, final Rect bounds) {
        final int pad = Math.max(2, bounds.height() / 20);
        final Rect r = new Rect(bounds.left - pad, bounds.top - pad, bounds.right + pad,
                bounds.bottom + pad);
        r.intersect(0, 0, bitmap.getWidth() - 1, bitmap.getHeight() - 1);
        final java.util.HashMap<Integer, Integer> counts = new java.util.HashMap<>();
        final java.util.HashMap<Integer, Integer> exact = new java.util.HashMap<>();
        final int step = Math.max(1, Math.max(r.width(), r.height()) / 60);
        for (int x = r.left; x <= r.right; x += step) {
            count(counts, exact, bitmap.getPixel(x, r.top));
            count(counts, exact, bitmap.getPixel(x, r.bottom));
        }
        for (int y = r.top; y <= r.bottom; y += step) {
            count(counts, exact, bitmap.getPixel(r.left, y));
            count(counts, exact, bitmap.getPixel(r.right, y));
        }
        int best = Color.WHITE;
        int bestCount = -1;
        for (final java.util.Map.Entry<Integer, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                best = e.getKey();
            }
        }
        // The real colour of the winning group, not its rounded value.
        return exact.getOrDefault(best, best) | 0xFF000000;
    }

    private static void count(final java.util.Map<Integer, Integer> counts,
            final java.util.Map<Integer, Integer> exact, final int pixel) {
        // Group nearly equal colours so anti-aliasing and gradients don't split the vote.
        final int q = pixel & 0xFFF8F8F8;
        counts.merge(q, 1, Integer::sum);
        exact.putIfAbsent(q, pixel);
    }

    @Override
    public boolean onTouchEvent(final MotionEvent event) {
        return mGestures.onTouchEvent(event) || super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
