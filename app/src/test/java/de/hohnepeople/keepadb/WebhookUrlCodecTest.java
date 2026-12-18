package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * #1050 / #1175: unit tests for {@link WebhookUrlCodec}, ensuring percent-encoded reserved
 * characters in paths and query parameters survive sanitization intact.
 */
public class WebhookUrlCodecTest {

    @Test
    public void sanitizePreservesPercentEscapesInPathAndQuery() {
        String base64Query = "https://hooks.example.test/register?token=ab%2Bcd%3D%3D&dev=s20";
        assertEquals(base64Query, WebhookUrlCodec.sanitize(base64Query));

        String ampersandInValue = "https://hooks.example.test/register?sig=a%2Bb%26x=y";
        assertEquals(ampersandInValue, WebhookUrlCodec.sanitize(ampersandInValue));

        String encodedSlashInPath = "https://hooks.example.test/a%2Fb/c?pct=%25&eq=%3D";
        assertEquals(encodedSlashInPath, WebhookUrlCodec.sanitize(encodedSlashInPath));

        // Idempotent across repeated reads and writes.
        assertEquals(encodedSlashInPath,
                WebhookUrlCodec.sanitize(WebhookUrlCodec.sanitize(encodedSlashInPath)));
    }

    @Test
    public void sanitizeStripsUserinfoAndFragmentWhilePreservingEscapes() {
        String raw = "  HTTPS://user:p%40ss@hooks.example.test:8443/a%2Fb?token=ab%2Bcd%3D%3D#frag  ";
        assertEquals("https://hooks.example.test:8443/a%2Fb?token=ab%2Bcd%3D%3D",
                WebhookUrlCodec.sanitize(raw));
    }

    @Test
    public void sanitizePreservesBracketedIpv6HostAndEmptyQuery() {
        assertEquals("http://[::1]:8080/p%2Fq?k=v%2B1",
                WebhookUrlCodec.sanitize("http://user:pw@[::1]:8080/p%2Fq?k=v%2B1#top"));
        assertEquals("https://hooks.example.test/?",
                WebhookUrlCodec.sanitize("https://hooks.example.test/?#frag"));
        assertEquals("https://hooks.example.test",
                WebhookUrlCodec.sanitize("https://hooks.example.test#frag"));
    }

    @Test
    public void mixedCaseSchemeIsValidAndOnlyTheSchemeIsLowerCased() {
        // #1232: RFC 3986 schemes are case-insensitive; host, path and query stay byte-identical.
        String raw = "HTTPS://Hooks.Example.TEST/A%2fB/c?Tok=ab%2Bcd%3D&X=Y";
        assertTrue(WebhookUrlCodec.isValid(raw));
        assertTrue(WebhookUrlCodec.isValid("Http://hooks.example.test/hook"));
        assertTrue(WebhookUrlCodec.isValid("hTtPs://hooks.example.test"));
        String sanitized = WebhookUrlCodec.sanitize(raw);
        assertEquals("https://Hooks.Example.TEST/A%2fB/c?Tok=ab%2Bcd%3D&X=Y", sanitized);
        assertTrue(WebhookUrlCodec.isValid(sanitized));
        assertEquals("http://hooks.example.test/hook",
                WebhookUrlCodec.sanitize("Http://hooks.example.test/hook"));
    }

    @Test
    public void otherSchemesAndHostlessUrlsStayInvalid() {
        assertFalse(WebhookUrlCodec.isValid("ftp://hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("FTP://hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("HTTPSX://hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("httpx://hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("javascript:alert(1)"));
        assertFalse(WebhookUrlCodec.isValid("JAVASCRIPT://hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("HTTPS:/hooks.example.test"));
        assertFalse(WebhookUrlCodec.isValid("HTTPS://"));
        assertFalse(WebhookUrlCodec.isValid("https:///path"));
        assertFalse(WebhookUrlCodec.isValid("HTTPS://hooks.example.test/a b"));
        assertFalse(WebhookUrlCodec.isValid(null));
        assertFalse(WebhookUrlCodec.isValid("   "));
    }

    @Test
    public void sanitizeRejectsControlCharsAndHandlesBlankOrNull() {
        assertNull(WebhookUrlCodec.sanitize(null));
        assertEquals("", WebhookUrlCodec.sanitize("   "));
        assertNull(WebhookUrlCodec.sanitize("https://hooks.example.test/a\nb"));
    }
}
