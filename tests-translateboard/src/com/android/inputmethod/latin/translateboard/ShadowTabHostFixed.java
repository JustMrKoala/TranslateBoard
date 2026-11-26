package com.android.inputmethod.latin.translateboard;

import android.widget.TabHost;
import android.widget.TabWidget;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowTabHost;

/** Robolectric's TabHost shadow returns no TabWidget; look it up from the layout instead. */
@Implements(value = TabHost.class, isInAndroidSdk = false)
public class ShadowTabHostFixed extends ShadowTabHost {
    @RealObject TabHost mReal;

    @Implementation
    protected TabWidget getTabWidget() {
        return (TabWidget) mReal.findViewById(android.R.id.tabs);
    }
}
