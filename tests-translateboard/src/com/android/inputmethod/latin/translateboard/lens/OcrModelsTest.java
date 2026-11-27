package com.android.inputmethod.latin.translateboard.lens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OcrModelsTest {
    @After
    public void tearDown() {
        OcrModels.sTestFetcher = null;
    }

    @Test
    public void extraLanguagesAreDownloadedOnce() throws Exception {
        final Context c = RuntimeEnvironment.getApplication();
        final List<String> fetched = new ArrayList<>();
        OcrModels.sTestFetcher = lang -> {
            fetched.add(lang);
            return new ByteArrayInputStream(("model " + lang).getBytes());
        };
        assertFalse(OcrModels.isAvailable(c, "fry"));
        OcrModels.install(c, Collections.singletonList("fry"));
        assertTrue(OcrModels.isAvailable(c, "fry"));
        assertEquals("model fry".length(), OcrModels.modelFile(c, "fry").length());
        OcrModels.install(c, Collections.singletonList("fry"));
        assertEquals(Collections.singletonList("fry"), fetched);
    }

    @Test
    public void failedDownloadLeavesNothingBehind() {
        final Context c = RuntimeEnvironment.getApplication();
        OcrModels.sTestFetcher = lang -> {
            throw new IOException("offline");
        };
        try {
            OcrModels.install(c, Collections.singletonList("swa"));
            fail();
        } catch (IOException expected) {
            assertEquals("offline", expected.getMessage());
        }
        assertFalse(OcrModels.isAvailable(c, "swa"));
    }

    @Test
    public void bundledLanguagesNeedNoDownload() {
        for (final String l : LensSettings.BUNDLED) {
            assertTrue(OcrModels.isAvailable(RuntimeEnvironment.getApplication(), l));
        }
    }
}
