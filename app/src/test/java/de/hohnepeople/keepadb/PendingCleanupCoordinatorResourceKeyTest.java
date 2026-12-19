package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** #1231: an IPv6 host is bracketed exactly once in the cleanup comparison key. */
public class PendingCleanupCoordinatorResourceKeyTest {

    @Test
    public void bracketedIpv6WithImplicitAndExplicitDefaultPortShareOneKey() {
        assertEquals("http://[::1]:80/register",
                PendingCleanupCoordinator.registrationResourceKey("http://[::1]/register"));
        assertEquals("https://[fd00::1]:443/register?device=tablet",
                PendingCleanupCoordinator.registrationResourceKey("https://[FD00::1]:443/register?device=tablet"));
        assertTrue(PendingCleanupCoordinator.sameRegistrationResource(
                "https://[fd00::1]/register?device=tablet", "https://[fd00::1]:443/register?device=tablet"));
    }

    /** #1258: a trailing slash is another route on some receivers, so another resource. */
    @Test
    public void aTrailingSlashIsAnotherResource() {
        assertEquals("http://example.com:80/register/",
                PendingCleanupCoordinator.registrationResourceKey("http://example.com/register/"));
        assertFalse(PendingCleanupCoordinator.sameRegistrationResource(
                "http://example.com/register", "http://example.com/register/"));
        assertTrue(PendingCleanupCoordinator.sameRegistrationResource(
                "http://example.com", "http://example.com/"));
    }

    @Test
    public void ipv6PathAndQueryStillTellResourcesApart() {
        assertFalse(PendingCleanupCoordinator.sameRegistrationResource(
                "http://[::1]:8080/register?device=a", "http://[::1]:8080/register?device=b"));
        assertFalse(PendingCleanupCoordinator.sameRegistrationResource(
                "http://[::1]:8080/register", "http://[::1]:8080/other"));
        assertFalse(PendingCleanupCoordinator.sameRegistrationResource(
                "http://[::1]/register", "http://[::1]:8080/register"));
    }
}
