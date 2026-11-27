package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import android.graphics.Bitmap;

import java.util.List;

/** Text recognition. Called on a background thread. */
public interface OcrEngine {
    List<TextBlock> recognize(Bitmap image, List<String> languages) throws Exception;

    /** Abort a running {@link #recognize} as soon as possible. */
    void cancel();
}
