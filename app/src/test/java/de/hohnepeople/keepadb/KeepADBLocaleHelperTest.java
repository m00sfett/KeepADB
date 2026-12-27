package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBLocaleHelperTest {

    @Test
    public void testSupportedLanguagesCount() {
        assertEquals(30, KeepADBLocaleHelper.SUPPORTED_LANGUAGES.length);
        assertEquals("", KeepADBLocaleHelper.SUPPORTED_LANGUAGES[0].tag);
    }

    @Test
    public void testMatchSupportedTag() {
        assertEquals("de", KeepADBLocaleHelper.matchSupportedTag("de"));
        assertEquals("de", KeepADBLocaleHelper.matchSupportedTag("de-DE"));
        assertEquals("en", KeepADBLocaleHelper.matchSupportedTag("en-US"));
        assertEquals("en", KeepADBLocaleHelper.matchSupportedTag("en-GB"));
        assertEquals("es", KeepADBLocaleHelper.matchSupportedTag("es-ES"));
        assertEquals("fr", KeepADBLocaleHelper.matchSupportedTag("fr-FR"));
        assertEquals("ja", KeepADBLocaleHelper.matchSupportedTag("ja-JP"));
        assertEquals("bn", KeepADBLocaleHelper.matchSupportedTag("bn"));
        assertEquals("bn", KeepADBLocaleHelper.matchSupportedTag("bn-BD"));
        assertEquals("ur", KeepADBLocaleHelper.matchSupportedTag("ur"));
        assertEquals("ur", KeepADBLocaleHelper.matchSupportedTag("ur-PK"));
        assertEquals("fa", KeepADBLocaleHelper.matchSupportedTag("fa"));
        assertEquals("fa", KeepADBLocaleHelper.matchSupportedTag("fa-IR"));
        assertEquals("ro", KeepADBLocaleHelper.matchSupportedTag("ro"));
        assertEquals("ro", KeepADBLocaleHelper.matchSupportedTag("ro-RO"));
        assertEquals("sv", KeepADBLocaleHelper.matchSupportedTag("sv"));
        assertEquals("sv", KeepADBLocaleHelper.matchSupportedTag("sv-SE"));
        assertEquals("el", KeepADBLocaleHelper.matchSupportedTag("el"));
        assertEquals("el", KeepADBLocaleHelper.matchSupportedTag("el-GR"));
        assertEquals("fi", KeepADBLocaleHelper.matchSupportedTag("fi"));
        assertEquals("fi", KeepADBLocaleHelper.matchSupportedTag("fi-FI"));
        assertEquals("ms", KeepADBLocaleHelper.matchSupportedTag("ms"));
        assertEquals("ms", KeepADBLocaleHelper.matchSupportedTag("ms-MY"));
        assertEquals("fil", KeepADBLocaleHelper.matchSupportedTag("fil"));
        assertEquals("fil", KeepADBLocaleHelper.matchSupportedTag("fil-PH"));
        assertEquals("fil", KeepADBLocaleHelper.matchSupportedTag("tl"));
        assertEquals("fil", KeepADBLocaleHelper.matchSupportedTag("tl-PH"));
        assertEquals("hr", KeepADBLocaleHelper.matchSupportedTag("hr"));
        assertEquals("hr", KeepADBLocaleHelper.matchSupportedTag("hr-HR"));
        assertEquals("zh-CN", KeepADBLocaleHelper.matchSupportedTag("zh-CN"));
        assertEquals("zh-TW", KeepADBLocaleHelper.matchSupportedTag("zh-TW"));
        assertEquals("", KeepADBLocaleHelper.matchSupportedTag(""));
        assertEquals("", KeepADBLocaleHelper.matchSupportedTag(null));
    }

    @Test
    public void testEndonymsPresent() {
        for (int i = 1; i < KeepADBLocaleHelper.SUPPORTED_LANGUAGES.length; i++) {
            KeepADBLocaleHelper.LanguageItem item = KeepADBLocaleHelper.SUPPORTED_LANGUAGES[i];
            assertNotNull(item.tag);
            assertTrue(!item.tag.isEmpty());
            assertNotNull(item.endonym);
            assertTrue(!item.endonym.isEmpty());
        }
    }

    @Test
    public void testGetOrderedLanguagesIsDeterministicAcrossLocales() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.ENGLISH);
            List<KeepADBLocaleHelper.LanguageItem> baseline =
                    KeepADBLocaleHelper.getOrderedLanguages();
            assertEquals(29, baseline.size());
            for (KeepADBLocaleHelper.LanguageItem item : baseline) {
                assertFalse("System default entry must be excluded", item.tag.isEmpty());
            }
            List<String> expectedTags = extractTags(baseline);

            Locale[] locales = new Locale[]{
                    Locale.GERMAN,
                    Locale.forLanguageTag("ar"),
                    Locale.JAPANESE
            };
            for (Locale locale : locales) {
                Locale.setDefault(locale);
                List<String> actualTags = extractTags(KeepADBLocaleHelper.getOrderedLanguages());
                assertEquals(
                        "Order must not change under locale " + locale.toLanguageTag(),
                        expectedTags,
                        actualTags);
            }
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    public void testLocalizedDisplayNameHidesDuplicateEndonymAndCapitalizes() {
        Context enContext = contextWithLocale(Locale.ENGLISH);
        assertEquals("", KeepADBLocaleHelper.getLocalizedDisplayName(enContext, "en"));
        assertEquals("", KeepADBLocaleHelper.getLocalizedDisplayName(enContext, "fil"));
        assertEquals("Finnish", KeepADBLocaleHelper.getLocalizedDisplayName(enContext, "fi"));

        Context deContext = contextWithLocale(Locale.GERMAN);
        assertEquals("", KeepADBLocaleHelper.getLocalizedDisplayName(deContext, "de"));
        assertEquals("Finnisch", KeepADBLocaleHelper.getLocalizedDisplayName(deContext, "fi"));

        Context frContext = contextWithLocale(Locale.FRENCH);
        assertEquals("", KeepADBLocaleHelper.getLocalizedDisplayName(frContext, "fr"));
        String frFinnish = KeepADBLocaleHelper.getLocalizedDisplayName(frContext, "fi");
        assertFalse(frFinnish.isEmpty());
        assertTrue(Character.isUpperCase(frFinnish.codePointAt(0)));
    }

    @Test
    public void testMatchesQueryCoversEndonymDiacriticsLocalizedEnglishAndTags() {
        Context enContext = contextWithLocale(Locale.ENGLISH);
        Context deContext = contextWithLocale(Locale.GERMAN);

        KeepADBLocaleHelper.LanguageItem es = findLanguage("es");
        KeepADBLocaleHelper.LanguageItem ro = findLanguage("ro");
        KeepADBLocaleHelper.LanguageItem fr = findLanguage("fr");
        KeepADBLocaleHelper.LanguageItem tr = findLanguage("tr");
        KeepADBLocaleHelper.LanguageItem vi = findLanguage("vi");
        KeepADBLocaleHelper.LanguageItem fi = findLanguage("fi");
        KeepADBLocaleHelper.LanguageItem fil = findLanguage("fil");
        KeepADBLocaleHelper.LanguageItem ur = findLanguage("ur");
        KeepADBLocaleHelper.LanguageItem fa = findLanguage("fa");
        KeepADBLocaleHelper.LanguageItem zhCn = findLanguage("zh-CN");
        KeepADBLocaleHelper.LanguageItem id = findLanguage("id");

        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fi, ""));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fi, "   "));

        // Endonym and diacritic-folded endonym
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fi, "Suomi"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, es, "espanol"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, ro, "romana"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fr, "francais"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, tr, "turkce"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, vi, "tieng viet"));

        // Localized name and English fallback under a non-English context
        assertTrue(KeepADBLocaleHelper.matchesQuery(deContext, fi, "Finnisch"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(deContext, fi, "Finnish"));

        // BCP-47 tags and legacy aliases
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fil, "fil"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fil, "tl"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, ur, "ur"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, fa, "fa"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, zhCn, "zh-CN"));
        assertTrue(KeepADBLocaleHelper.matchesQuery(enContext, id, "in"));

        // Non-matching query
        assertFalse(KeepADBLocaleHelper.matchesQuery(enContext, fi, "zzzzzz"));
        assertFalse(KeepADBLocaleHelper.matchesQuery(enContext, es, "zzzzzz"));
    }

    @Test
    public void testMatchesSystemDefault() {
        Context enContext = contextWithLocale(Locale.ENGLISH);
        Context deContext = contextWithLocale(Locale.GERMAN);

        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(enContext, ""));
        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(enContext, "system"));
        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(enContext, "default"));
        assertFalse(KeepADBLocaleHelper.matchesSystemDefault(enContext, "finnish"));

        // Localized label and English fallback both match in non-English locales
        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(deContext, "Systemstandard"));
        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(deContext, "system"));
        assertTrue(KeepADBLocaleHelper.matchesSystemDefault(deContext, "default"));
        assertFalse(KeepADBLocaleHelper.matchesSystemDefault(deContext, "finnish"));
    }

    private static Context contextWithLocale(Locale locale) {
        Context base = RuntimeEnvironment.getApplication();
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    private static KeepADBLocaleHelper.LanguageItem findLanguage(String tag) {
        for (KeepADBLocaleHelper.LanguageItem item : KeepADBLocaleHelper.SUPPORTED_LANGUAGES) {
            if (tag.equals(item.tag)) {
                return item;
            }
        }
        throw new AssertionError("Missing language tag: " + tag);
    }

    private static List<String> extractTags(List<KeepADBLocaleHelper.LanguageItem> items) {
        List<String> tags = new ArrayList<>(items.size());
        for (KeepADBLocaleHelper.LanguageItem item : items) {
            tags.add(item.tag);
        }
        return tags;
    }

    /** #1328: recreate() keeps the decor view below API 33, so its direction has to follow. */
    @Test
    @Config(sdk = 31)
    public void setAppLanguage_belowApi33_turnsTheKeptWindowAround() {
        android.app.Activity activity =
                org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        android.view.View decor = activity.getWindow().getDecorView();

        KeepADBLocaleHelper.setAppLanguage(activity, "ar");
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, decor.getLayoutDirection());

        KeepADBLocaleHelper.setAppLanguage(activity, "de");
        assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, decor.getLayoutDirection());

        KeepADBLocaleHelper.setAppLanguage(activity, "ur");
        KeepADBLocaleHelper.setAppLanguage(activity, "");
        assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, decor.getLayoutDirection());
    }
}
