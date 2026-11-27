package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TranslationCacheTest {
    private final List<String> mRequests = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean mMergeLines;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        TranslationCache.resetForTest();
        new File(mContext.getFilesDir(), "translation_cache_v2.json").delete();
        Translator.sTestBackend = (text, source, target) -> {
            mRequests.add(text);
            final StringBuilder sb = new StringBuilder();
            for (final String line : text.split("\n", -1)) {
                if (sb.length() > 0) sb.append(mMergeLines ? " " : "\n");
                sb.append("T(").append(line).append(")");
            }
            return new String[] { sb.toString(), "nl" };
        };
    }

    @After
    public void tearDown() {
        Translator.sTestBackend = null;
        TranslationCache.resetForTest();
    }

    private String translate(final Translator t, final String text) throws Exception {
        final String[] out = new String[1];
        t.translate(text, "auto", "en", new Translator.Callback() {
            @Override
            public void onResult(String translation, String detected) {
                out[0] = translation;
            }

            @Override
            public void onError(String message) {
                out[0] = "ERROR " + message;
            }
        });
        for (int i = 0; i < 200 && out[0] == null; i++) {
            Thread.sleep(10);
            ShadowLooper.idleMainLooper();
        }
        return out[0];
    }

    @Test
    public void newSentencesGoInOneRequest() throws Exception {
        final Translator t = new Translator(mContext);
        assertEquals("T(Hallo.) T(Hoe gaat het?)", translate(t, "Hallo. Hoe gaat het?"));
        assertEquals(1, mRequests.size());
        assertEquals("Hallo.\nHoe gaat het?", mRequests.get(0));
    }

    @Test
    public void editingOnlyTranslatesTheChangedSentence() throws Exception {
        final Translator t = new Translator(mContext);
        translate(t, "Hallo. Hoe gaat het?");
        mRequests.clear();
        // Live typing: the second sentence grows.
        assertEquals("T(Hallo.) T(Hoe gaat het met je?)",
                translate(t, "Hallo. Hoe gaat het met je?"));
        assertEquals(Collections.singletonList("Hoe gaat het met je?"), mRequests);
        mRequests.clear();
        // A new sentence: only that one.
        assertEquals("T(Hallo.) T(Hoe gaat het met je?) T(Tot morgen!)",
                translate(t, "Hallo. Hoe gaat het met je? Tot morgen!"));
        assertEquals(Collections.singletonList("Tot morgen!"), mRequests);
        mRequests.clear();
        // Same text again: nothing is sent.
        translate(t, "Hallo. Hoe gaat het met je? Tot morgen!");
        assertTrue(mRequests.isEmpty());
    }

    @Test
    public void whitespaceAndLineBreaksAreKept() throws Exception {
        final Translator t = new Translator(mContext);
        assertEquals("  T(Hi!)\n\nT(How are you?) ",
                translate(t, "  Hi!\n\nHow are you? "));
    }

    @Test
    public void savedOnTheDeviceAcrossRestarts() throws Exception {
        translate(new Translator(mContext), "Goedemorgen. Fijne dag!");
        TranslationCache.getInstance(mContext).saveNow();
        assertTrue(new File(mContext.getFilesDir(), "translation_cache_v2.json").exists());
        TranslationCache.resetForTest();
        mRequests.clear();
        assertEquals("T(Goedemorgen.) T(Fijne dag!)",
                translate(new Translator(mContext), "Goedemorgen. Fijne dag!"));
        assertTrue(mRequests.isEmpty());
    }

    @Test
    public void notSavedWhenTurnedOff() throws Exception {
        TranslateBoardSettings.prefs(mContext).edit()
                .putBoolean(TranslateBoardSettings.PREF_CACHE, false).commit();
        try {
            final Translator t = new Translator(mContext);
            translate(t, "Geheim bericht.");
            TranslationCache.getInstance(mContext).saveNow();
            assertFalse(new File(mContext.getFilesDir(), "translation_cache_v2.json").exists());
            // Still remembered while running.
            mRequests.clear();
            translate(t, "Geheim bericht.");
            assertTrue(mRequests.isEmpty());
        } finally {
            TranslateBoardSettings.prefs(mContext).edit()
                    .remove(TranslateBoardSettings.PREF_CACHE).commit();
        }
    }

    @Test
    public void clearForgetsEverything() throws Exception {
        final Translator t = new Translator(mContext);
        translate(t, "Hallo.");
        TranslationCache.getInstance(mContext).saveNow();
        TranslationCache.getInstance(mContext).clear();
        assertEquals(0, TranslationCache.getInstance(mContext).size());
        assertFalse(new File(mContext.getFilesDir(), "translation_cache_v2.json").exists());
        mRequests.clear();
        translate(t, "Hallo.");
        assertEquals(1, mRequests.size());
    }

    @Test
    public void fallsBackToOneRequestPerSentenceIfLinesAreMerged() throws Exception {
        mMergeLines = true;
        final Translator t = new Translator(mContext);
        assertEquals("T(Een.) T(Twee.)", translate(t, "Een. Twee."));
        // The batch came back as one line, so each sentence was asked separately.
        assertEquals(3, mRequests.size());
    }

    @Test
    public void untranslatedTextIsNotRemembered() throws Exception {
        // The service returns the text unchanged although it detected another language.
        Translator.sTestBackend = (text, source, target) -> {
            mRequests.add(text);
            return new String[] { text, "es" };
        };
        final Translator t = new Translator(mContext);
        translate(t, "Hola amigo.");
        translate(t, "Hola amigo.");
        assertEquals(2, mRequests.size());
    }

    @Test
    public void oldCacheFileIsRemoved() throws Exception {
        final File old = new File(mContext.getFilesDir(), "translation_cache.json");
        java.nio.file.Files.write(old.toPath(), "[]".getBytes());
        TranslationCache.resetForTest();
        TranslationCache.getInstance(mContext).size();
        assertFalse(old.exists());
    }
}
