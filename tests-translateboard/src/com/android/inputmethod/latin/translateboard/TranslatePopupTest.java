package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import com.android.inputmethod.latin.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TranslatePopupTest {
    private volatile String mLastTarget;

    @Before
    public void setUp() {
        Translator.sTestBackend = (text, source, target) -> {
            mLastTarget = target;
            assertEquals(TranslateBoardSettings.AUTO, source);
            return new String[] { "[" + target + "] " + text, "en" };
        };
        TranslateBoardSettings.setOwnLanguage(
                org.robolectric.RuntimeEnvironment.getApplication(), "nl");
    }

    @After
    public void tearDown() {
        Translator.sTestBackend = null;
    }

    private static void waitForTranslation(final TextView view, final String expected)
            throws Exception {
        final long end = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(5);
        while (!expected.contentEquals(view.getText()) && System.currentTimeMillis() < end) {
            Thread.sleep(20);
            ShadowLooper.idleMainLooper();
        }
        assertEquals(expected, view.getText().toString());
    }

    @Test
    public void processTextTranslatesIntoOwnLanguage() throws Exception {
        final Intent intent = new Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, "How are you?")
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
        final Activity a = Robolectric.buildActivity(TranslatePopupActivity.class, intent)
                .setup().get();
        final TextView translation = a.findViewById(R.id.tb_popup_translation);
        waitForTranslation(translation, "[nl] How are you?");
        assertEquals("nl", mLastTarget);
        // Read-only selection: no replace button.
        assertEquals(View.GONE, a.findViewById(R.id.tb_popup_replace).getVisibility());

        a.findViewById(R.id.tb_popup_copy).performClick();
        final ClipboardManager cm = a.getSystemService(ClipboardManager.class);
        assertEquals("[nl] How are you?",
                cm.getPrimaryClip().getItemAt(0).getText().toString());
    }

    @Test
    public void editableSelectionCanBeReplaced() throws Exception {
        final Intent intent = new Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, "Danke");
        final Activity a = Robolectric.buildActivity(TranslatePopupActivity.class, intent)
                .setup().get();
        waitForTranslation(a.findViewById(R.id.tb_popup_translation), "[nl] Danke");
        a.findViewById(R.id.tb_popup_replace).performClick();
        assertTrue(a.isFinishing());
        assertEquals("[nl] Danke", Shadows.shadowOf(a).getResultIntent()
                .getStringExtra(Intent.EXTRA_PROCESS_TEXT));
    }

    @Test
    public void sharedText() throws Exception {
        final Intent intent = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Merci");
        final Activity a = Robolectric.buildActivity(TranslatePopupActivity.class, intent)
                .setup().get();
        waitForTranslation(a.findViewById(R.id.tb_popup_translation), "[nl] Merci");
    }

    @Test
    public void emptyTextCloses() {
        final Activity a = Robolectric.buildActivity(TranslatePopupActivity.class,
                new Intent(Intent.ACTION_SEND).setType("text/plain")).setup().get();
        assertTrue(a.isFinishing());
    }
}
