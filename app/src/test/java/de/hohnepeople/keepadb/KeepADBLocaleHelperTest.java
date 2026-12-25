package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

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
}
