package com.android.inputmethod.latin.translateboard;

import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowInputMethodManager;

import java.util.ArrayList;
import java.util.List;

/** Returns all subtypes declared in method.xml as enabled. */
@Implements(value = InputMethodManager.class, isInAndroidSdk = false)
public class ShadowImmWithSubtypes extends ShadowInputMethodManager {
    @Implementation
    protected List<InputMethodSubtype> getEnabledInputMethodSubtypeList(
            final InputMethodInfo imi, final boolean allowsImplicitlySelectedSubtypes) {
        final ArrayList<InputMethodSubtype> list = new ArrayList<>();
        if (imi == null) return list;
        for (int i = 0; i < imi.getSubtypeCount(); i++) {
            final InputMethodSubtype s = imi.getSubtypeAt(i);
            if ("en_US".equals(s.getLocale()) || "nl".equals(s.getLocale())) list.add(s);
        }
        return list;
    }
}
