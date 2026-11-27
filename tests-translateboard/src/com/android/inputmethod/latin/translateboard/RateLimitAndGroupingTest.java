package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RateLimitAndGroupingTest {
    private final List<String> mRequests = Collections.synchronizedList(new ArrayList<>());
    private final AtomicLong mNow = new AtomicLong(1_000_000);
    private volatile boolean mLimited;
    private Context mContext;

    @Before
    public void setUp() {
        mContext = RuntimeEnvironment.getApplication();
        TranslationCache.getInstance(mContext).clear();
        Translator.resetRateLimitsForTest();
        Translator.sClock = mNow::get;
        Translator.sTestBackend = (text, source, target) -> {
            mRequests.add(source + ":" + text);
            if (mLimited) throw new RateLimitedException(-1);
            final StringBuilder sb = new StringBuilder();
            for (final String line : text.split("\n", -1)) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(line.isEmpty() ? "" : "T(" + line + ")");
            }
            return new String[] { sb.toString(), "xx" };
        };
    }

    @After
    public void tearDown() {
        Translator.sTestBackend = null;
        Translator.sClock = System::currentTimeMillis;
        Translator.resetRateLimitsForTest();
        LanguageDetector.sTestDetector = null;
    }

    private String translate(final String text) throws Exception {
        final String[] out = new String[1];
        new Translator(mContext).translate(text, "auto", "nl", new Translator.Callback() {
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
    public void rateLimitWaitsBeforeAskingAgain() throws Exception {
        mLimited = true;
        final String first = translate("Hello there.");
        assertTrue(first, first.startsWith("ERROR ") && first.contains("1 min"));
        assertEquals(1, mRequests.size());
        // During the cooldown nothing is sent.
        mLimited = false;
        mNow.addAndGet(30_000);
        final String second = translate("Something else.");
        assertTrue(second, second.contains("30 s"));
        assertEquals(1, mRequests.size());
        // After it, requests go out again.
        mNow.addAndGet(31_000);
        assertEquals("T(Something else.)", translate("Something else."));
        assertEquals(2, mRequests.size());
    }

    @Test
    public void repeatedRateLimitsWaitLonger() throws Exception {
        mLimited = true;
        translate("One.");
        mNow.addAndGet(61_000);
        final String again = translate("Two.");
        assertTrue(again, again.contains("2 min"));
        mNow.addAndGet(121_000);
        mLimited = false;
        assertEquals("T(Three.)", translate("Three."));
        // A success resets the waiting time.
        mLimited = true;
        mNow.addAndGet(1);
        assertTrue(translate("Four.").contains("1 min"));
    }

    @Test
    public void textsAreGroupedPerDetectedLanguage() throws Exception {
        final Map<String, String> langs = new HashMap<>();
        langs.put("Hola amigo, ¿qué tal?", "es");
        langs.put("¿Dónde estás ahora mismo?", "es");
        langs.put("Hoe gaat het met jou?", "nl");
        langs.put("Guten Morgen zusammen!", "de");
        LanguageDetector.sTestDetector = langs::get; // "ok" is unknown
        final List<String> texts = Arrays.asList("Hola amigo, ¿qué tal?", "Hoe gaat het met jou?",
                "¿Dónde estás ahora mismo?", "Guten Morgen zusammen!", "ok");
        final String[] out = new String[texts.size()];
        final String[] det = new String[texts.size()];
        final boolean[] done = new boolean[1];
        new Translator(mContext).translateEach(texts, "auto", "nl", new Translator.EachCallback() {
            @Override
            public void onItem(int index, String translation, String detected) {
                out[index] = translation;
                det[index] = detected;
            }

            @Override
            public void onDone(String firstError) {
                assertNull(firstError);
                done[0] = true;
            }
        });
        for (int i = 0; i < 300 && !done[0]; i++) {
            Thread.sleep(10);
            ShadowLooper.idleMainLooper();
        }
        assertTrue(done[0]);
        assertEquals("T(Hola amigo, ¿qué tal?)", out[0]);
        assertEquals("Hoe gaat het met jou?", out[1]); // own language: not sent
        assertEquals("T(¿Dónde estás ahora mismo?)", out[2]);
        assertEquals("T(Guten Morgen zusammen!)", out[3]);
        assertEquals("T(ok)", out[4]);
        assertEquals("es", det[0]);
        assertEquals("de", det[3]);
        // Spanish (2 texts) in one request with a fixed source, German, and the unknown one.
        assertEquals(3, mRequests.size());
        assertTrue(mRequests.toString(), mRequests.contains(
                "es:Hola amigo, ¿qué tal?\n¿Dónde estás ahora mismo?"));
        assertTrue(mRequests.toString(), mRequests.contains("de:Guten Morgen zusammen!"));
        assertTrue(mRequests.toString(), mRequests.contains("auto:ok"));
    }
}
