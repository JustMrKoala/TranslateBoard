package com.android.inputmethod.latin.translateboard;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.android.inputmethod.keyboard.internal.KeyboardTextsTable;
import com.android.inputmethod.latin.translateboard.lens.LensSettings;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LanguagesTest {
    @Test
    public void frisianAndManyMoreCanBeTranslated() {
        final List<String> all = Arrays.asList(TranslateBoardSettings.LANGUAGES);
        assertTrue(all.contains("fy"));
        assertTrue(all.size() > 100);
        assertEquals("duplicates", all.size(), new HashSet<>(all).size());
        for (final String c : all) {
            final String name = TranslateBoardSettings.displayName(c);
            assertTrue(c + " has no name", name != null && !name.isEmpty());
        }
        Locale.setDefault(new Locale("nl"));
        assertEquals("Fries", TranslateBoardSettings.displayName("fy"));
        Locale.setDefault(Locale.ENGLISH);
        assertTrue(TranslateBoardSettings.displayName("fy").contains("Frisian"));
    }

    @Test
    public void serviceCodes() {
        assertEquals("zh-CN", Translator.googleCode("zh"));
        assertEquals("iw", Translator.googleCode("he"));
        assertEquals("jw", Translator.googleCode("jv"));
        assertEquals("tl", Translator.googleCode("fil"));
        assertEquals("fy", Translator.googleCode("fy"));
        assertEquals("he", TranslateBoardSettings.normalize("iw"));
        assertEquals("zh", TranslateBoardSettings.normalize("zh-CN"));
    }

    @Test
    public void pickerShowsRecentLanguagesFirst() {
        final Context c = RuntimeEnvironment.getApplication();
        TranslateBoardSettings.noteLanguageUsed(c, "fy");
        TranslateBoardSettings.noteLanguageUsed(c, "es");
        TranslateBoardSettings.noteLanguageUsed(c, "fy");
        final List<String> picker = TranslateBoardSettings.languagesForPicker(c);
        assertEquals(Arrays.asList("fy", "es"), picker.subList(0, 2));
        assertEquals(TranslateBoardSettings.LANGUAGES.length, picker.size());
        assertEquals(picker.size(), new HashSet<>(picker).size());
    }

    @Test
    public void frisianKeyboardHasDutchAccents() {
        final String[] fy = KeyboardTextsTable.getTextsTable(new Locale("fy"));
        final String[] nl = KeyboardTextsTable.getTextsTable(new Locale("nl"));
        assertArrayEquals(nl, fy);
        assertNotEquals(KeyboardTextsTable.getTextsTable(Locale.ROOT).length, 0);
        final String moreA = KeyboardTextsTable.getText("morekeys_a", fy);
        final String moreE = KeyboardTextsTable.getText("morekeys_e", fy);
        final String moreU = KeyboardTextsTable.getText("morekeys_u", fy);
        assertTrue(moreA, moreA.contains("â")); // â
        assertTrue(moreE, moreE.contains("ê")); // ê
        assertTrue(moreU, moreU.contains("û") && moreU.contains("ú")); // û ú
    }

    @Test
    public void frisianCanBeRecognized() {
        assertTrue(Arrays.asList(LensSettings.LANGUAGES).contains("fry"));
        assertFalse(LensSettings.isBundled("fry"));
        Locale.setDefault(new Locale("nl"));
        assertEquals("Fries", LensSettings.displayName("fry"));
        assertEquals("Nederlands", LensSettings.displayName("nld"));
        assertEquals("fy", LensSettings.localeCode("fry"));
        Locale.setDefault(Locale.ENGLISH);
    }
}
