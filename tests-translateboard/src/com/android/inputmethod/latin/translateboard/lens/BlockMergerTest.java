package com.android.inputmethod.latin.translateboard.lens;

import com.android.inputmethod.latin.R;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Uses real Tesseract paragraph output for a dark-mode chat screenshot. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BlockMergerTest {
    private static TextBlock b(int l, int t, int r, int bottom, int lines, String text) {
        return new TextBlock(new Rect(l, t, r, bottom), text, (bottom - t) / lines);
    }

    private static List<String> texts(List<TextBlock> blocks) {
        final List<String> out = new ArrayList<>();
        for (TextBlock x : blocks) out.add(x.text);
        return out;
    }

    @Test
    public void darkChatLinesAreJoinedPerBubble() {
        final List<TextBlock> raw = Arrays.asList(
                b(43, 31, 118, 51, 1, "12:41"),
                b(173, 148, 266, 178, 1, "Sofia"),
                b(72, 348, 646, 430, 2, "Hi! How are you doing? | just arrived in Barcelona and the"),
                b(72, 452, 646, 524, 2, "weather is amazing. 12:38"),
                b(419, 604, 1011, 676, 2, "Super goed! Veel plezier daar 12:39"),
                b(70, 756, 639, 846, 2, "Thanks! Shall we have lunch together tomorrow when I'm"),
                b(74, 860, 642, 932, 2, "back? 12:30"),
                b(73, 1012, 682, 1050, 1, "¿Conoces un buen restaurante"),
                b(72, 1062, 683, 1136, 2, "cerca de la estación? 12:30"),
                b(482, 1216, 1009, 1288, 2, "Ja, ik stuur je zo een linkje 12:39"),
                b(74, 1368, 608, 1406, 1, "Bis morgen! Ich freue mich"),
                b(72, 1420, 611, 1492, 2, "schon sehr. 12:38"),
                b(84, 2273, 221, 2303, 1, "Bericht"));
        assertEquals(Arrays.asList(
                "Sofia",
                "Hi! How are you doing? | just arrived in Barcelona and the weather is amazing. 12:38",
                "Super goed! Veel plezier daar 12:39",
                "Thanks! Shall we have lunch together tomorrow when I'm back? 12:30",
                "¿Conoces un buen restaurante cerca de la estación? 12:30",
                "Ja, ik stuur je zo een linkje 12:39",
                "Bis morgen! Ich freue mich schon sehr. 12:38",
                "Bericht"), texts(BlockMerger.finish(raw)));
    }

    @Test
    public void lightChatIsKeptAsIs() {
        final List<TextBlock> raw = Arrays.asList(
                b(72, 348, 646, 490, 3, "Hi! How are you doing?"),
                b(419, 604, 1010, 642, 1, "Super goed! Veel plezier daar"),
                b(70, 756, 639, 890, 3, "Thanks! Shall we have lunch?"),
                b(72, 1012, 681, 1094, 2, "¿Conoces un buen restaurante?"));
        assertEquals(4, BlockMerger.finish(raw).size());
    }

    @Test
    public void separateBubblesFromSameSenderStaySeparate() {
        // Two consecutive bubbles: gap between texts about one line height.
        final List<TextBlock> raw = Arrays.asList(
                b(72, 100, 600, 152, 1, "First message"),
                b(72, 204, 600, 256, 1, "Second message"));
        assertEquals(2, BlockMerger.finish(raw).size());
    }

    @Test
    public void cleanup() {
        assertEquals("one two", TextCleanup.clean("one\ntwo\n"));
        assertEquals("hyphenated word", TextCleanup.clean("hyphen-\nated word"));
        assertTrue(TextCleanup.isMeaningful("Hi"));
        assertFalse(TextCleanup.isMeaningful("12:41"));
        assertFalse(TextCleanup.isMeaningful("© •"));
        assertEquals("你好世界", TextCleanup.clean("你好\n世界"));
    }
}
