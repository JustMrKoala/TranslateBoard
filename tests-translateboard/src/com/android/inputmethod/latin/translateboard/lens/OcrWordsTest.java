package com.android.inputmethod.latin.translateboard.lens;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Uses real Tesseract word output for a chat screenshot with emoji and symbols. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class OcrWordsTest {
    private static OcrWords.Word w(String t, float c, int l, int top, int r, int b, boolean ps,
            boolean ls) {
        return new OcrWords.Word(t, c, new Rect(l, top, r, b), ps, ls);
    }

    private static final List<OcrWords.Word> WORDS = Arrays.asList(
        w("Hey!", 96.502426f, 74, 99, 158, 136, true, true),
        w("How", 95.543335f, 181, 99, 263, 128, false, false),
        w("are", 95.789978f, 279, 105, 340, 128, false, false),
        w("you?", 91.998100f, 356, 98, 446, 136, false, false),
        w("&", 76.431610f, 469, 102, 494, 127, false, false),
        w("Happy", 95.969910f, 74, 259, 197, 296, true, true),
        w("birthday", 96.055428f, 216, 258, 378, 296, false, false),
        w("kx", 12.525360f, 395, 260, 461, 288, false, false),
        w("¥", 62.722672f, 481, 259, 509, 288, false, false),
        w("See", 96.717110f, 73, 418, 143, 448, true, true),
        w("you", 96.579971f, 158, 425, 227, 456, false, false),
        w("at", 93.753693f, 246, 420, 283, 448, false, false),
        w("12:30", 91.803070f, 300, 418, 409, 448, false, false),
        w("v", 91.803070f, 430, 423, 451, 444, false, false),
        w("Ich", 95.508850f, 74, 578, 126, 608, true, true),
        w("liebe", 95.943512f, 146, 578, 237, 608, false, false),
        w("es", 89.939003f, 255, 585, 295, 608, false, false),
        w("@&", 59.160866f, 370, 582, 395, 607, false, false),
        w("Best", 93.284225f, 74, 739, 158, 768, true, true),
        w("*product*", 91.908997f, 172, 738, 364, 776, false, false),
        w("ever", 75.867180f, 380, 745, 467, 768, false, false),
        w("™", 75.867180f, 486, 739, 511, 750, false, false),
        w("©", 92.990318f, 539, 739, 567, 768, false, false),
        w("®", 92.990318f, 591, 739, 619, 768, false, false),
        w("|", 95.888214f, 643, 738, 646, 778, false, false),
        w("ok", 96.205261f, 666, 738, 712, 768, false, false),
        w("lol", 94.442444f, 128, 898, 167, 928, true, true));

    @Test
    public void emojiAndSymbolsAreLeftOut() {
        final List<String> texts = new ArrayList<>();
        for (final TextBlock b : OcrWords.assemble(WORDS)) texts.add(b.text);
        assertEquals(Arrays.asList(
                "Hey! How are you?",
                "Happy birthday",
                "See you at 12:30",
                "Ich liebe es",
                "Best product ever ok",
                "lol"), texts);
    }

    @Test
    public void boxesOnlyCoverTheWords() {
        final List<TextBlock> blocks = OcrWords.assemble(WORDS);
        // The emoji after "you?" (x 469-494) is not inside the box.
        assertEquals(446, blocks.get(0).bounds.right);
        // Nor the checkmark after the time.
        assertEquals(409, blocks.get(2).bounds.right);
    }

    @Test
    public void cleanRules() {
        assertEquals("Hallo", OcrWords.clean("Hallo", 90));
        assertEquals("@sofia".substring(1), OcrWords.clean("@sofia", 90));
        assertEquals("ok", OcrWords.clean("ok", 96));
        assertEquals("I", OcrWords.clean("I", 95));
        assertEquals("?", OcrWords.clean("?", 90));
        assertEquals("€5", OcrWords.clean("€5", 90));
        assertEquals("café", OcrWords.clean("café", 88));
        assertEquals("привет", OcrWords.clean("привет", 80));
        assertNull(OcrWords.clean("Q", 45));          // emoji read as a letter
        assertNull(OcrWords.clean("?", 50));          // unclear punctuation
        assertNull(OcrWords.clean("😀", 90)); // a real emoji character
        assertNull(OcrWords.clean("hallo", 20));      // too unsure
        assertNull(OcrWords.clean("@Q&", 70));
    }
}
