package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Shows the screenshot with the recognized text blocks; tap a block to select it. */
public final class ScreenshotView extends View {
    public interface Listener {
        void onSelectionChanged(int selectedCount);
    }

    private Bitmap mBitmap;
    private final List<TextBlock> mBlocks = new ArrayList<>();
    private final Set<Integer> mSelected = new LinkedHashSet<>();
    private final Matrix mMatrix = new Matrix();
    private final Matrix mInverse = new Matrix();
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint();
    private final Paint mSelectedFill = new Paint();
    private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF mTmp = new RectF();
    private final float mPad;
    private final float mRadius;
    private final GestureDetector mGestures;
    private Listener mListener;

    public ScreenshotView(final Context context, final AttributeSet attrs) {
        super(context, attrs);
        final float density = getResources().getDisplayMetrics().density;
        mPad = 4 * density;
        mRadius = 6 * density;
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(2 * density);
        mStroke.setColor(context.getColor(R.color.lens_box_stroke));
        mFill.setColor(context.getColor(R.color.lens_box_fill));
        mSelectedFill.setColor(context.getColor(R.color.lens_box_selected_fill));
        mGestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(final MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(final MotionEvent e) {
                final int i = blockAt(e.getX(), e.getY());
                if (i < 0) return false;
                toggle(i);
                performClick();
                return true;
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
        mSelected.clear();
        invalidate();
        if (mListener != null) mListener.onSelectionChanged(0);
    }

    public List<TextBlock> getBlocks() {
        return Collections.unmodifiableList(mBlocks);
    }

    public void toggle(final int index) {
        if (!mSelected.remove(index)) mSelected.add(index);
        invalidate();
        if (mListener != null) mListener.onSelectionChanged(mSelected.size());
    }

    /** Selected blocks, or all blocks when nothing is selected, in reading order. */
    public List<TextBlock> selectedOrAll() {
        final List<TextBlock> out = new ArrayList<>();
        if (mSelected.isEmpty()) {
            out.addAll(mBlocks);
        } else {
            for (final int i : mSelected) out.add(mBlocks.get(i));
        }
        out.sort((a, b) -> a.bounds.top != b.bounds.top
                ? Integer.compare(a.bounds.top, b.bounds.top)
                : Integer.compare(a.bounds.left, b.bounds.left));
        return out;
    }

    public int selectedCount() {
        return mSelected.size();
    }

    /** Index of the block under view coordinates, or -1. */
    public int blockAt(final float x, final float y) {
        final float[] p = { x, y };
        mInverse.mapPoints(p);
        final float slop = mPad * 2;
        int best = -1;
        float bestArea = Float.MAX_VALUE;
        for (int i = 0; i < mBlocks.size(); i++) {
            final android.graphics.Rect r = mBlocks.get(i).bounds;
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
        for (int i = 0; i < mBlocks.size(); i++) {
            mTmp.set(viewBounds(mBlocks.get(i)));
            canvas.drawRoundRect(mTmp, mRadius, mRadius,
                    mSelected.contains(i) ? mSelectedFill : mFill);
            canvas.drawRoundRect(mTmp, mRadius, mRadius, mStroke);
        }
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
