package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.nsd.NsdServiceInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.Queue;

/** #1207: the mDNS resolve queue stays bounded and holds each service name once. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBEndpointResolveQueueTest {
    private static NsdServiceInfo service(String name) {
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName(name);
        info.setServiceType("_adb-tls-connect._tcp");
        return info;
    }

    @Test
    public void duplicatesAreSkippedAndTheQueueIsCapped() {
        Queue<NsdServiceInfo> queue = new ArrayDeque<>();
        assertTrue(KeepADBEndpoint.offerBounded(queue, service("adb-real")));
        assertFalse("duplicate name", KeepADBEndpoint.offerBounded(queue, service("adb-real")));
        for (int i = 1; i < KeepADBEndpoint.MAX_RESOLVE_QUEUE; i++) {
            assertTrue(KeepADBEndpoint.offerBounded(queue, service("flood-" + i)));
        }
        assertEquals(KeepADBEndpoint.MAX_RESOLVE_QUEUE, queue.size());
        assertFalse("full", KeepADBEndpoint.offerBounded(queue, service("flood-extra")));
        assertEquals("adb-real", queue.peek().getServiceName());
        queue.poll();
        assertTrue("room again", KeepADBEndpoint.offerBounded(queue, service("adb-real")));
    }
}
