package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.net.InetAddress;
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

    @Test
    public void onlyTheCurrentDiscoveryMayResolveTheSameValidService() {
        KeepADBFakeNsdProbe probe = new KeepADBFakeNsdProbe();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADBEndpoint endpoint = new KeepADBEndpoint(RuntimeEnvironment.getApplication(), probe, scheduler);
        endpoint.discover(null, false);
        NsdManager.DiscoveryListener old = probe.discoveryListener;
        NsdServiceInfo record = service("adb-current");
        endpoint.stop();
        old.onServiceFound(record);
        assertEquals(0, probe.resolveServiceCallCount);

        endpoint.discover(null, false);
        old.onServiceFound(record);
        assertEquals(0, probe.resolveServiceCallCount);
        probe.discoveryListener.onServiceFound(record);
        assertEquals(1, probe.resolveServiceCallCount);
        assertSame(record, probe.lastResolveRequest);
        endpoint.stop();
        assertEquals(2, probe.stopServiceDiscoveryCallCount);
        assertFalse(scheduler.hasAnyPending());
    }

    @Test
    public void lateResolveFailureCannotAdvanceTheReplacementQueue() {
        KeepADBFakeNsdProbe probe = new KeepADBFakeNsdProbe();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADBEndpoint endpoint = new KeepADBEndpoint(RuntimeEnvironment.getApplication(), probe, scheduler);
        endpoint.discover(null, false);
        NsdServiceInfo previous = service("adb-old");
        probe.discoveryListener.onServiceFound(previous);
        NsdManager.ResolveListener old = probe.resolveListener;
        endpoint.stop();

        endpoint.discover(null, false);
        NsdServiceInfo active = service("adb-active");
        NsdServiceInfo next = service("adb-next");
        probe.discoveryListener.onServiceFound(active);
        NsdManager.ResolveListener current = probe.resolveListener;
        probe.discoveryListener.onServiceFound(next);
        old.onResolveFailed(previous, NsdManager.FAILURE_INTERNAL_ERROR);
        assertEquals(2, probe.resolveServiceCallCount);
        assertSame(active, probe.lastResolveRequest);
        current.onResolveFailed(active, NsdManager.FAILURE_INTERNAL_ERROR);
        assertEquals(3, probe.resolveServiceCallCount);
        assertSame(next, probe.lastResolveRequest);
        endpoint.stop();
        assertFalse(scheduler.hasAnyPending());
    }

    @Test
    public void lateResolutionAfterWatchdogCannotConsumeTheNextAttemptsSlot() throws Exception {
        assertLateCallbackIgnored(Callback.HOSTLESS);
    }

    @Test
    public void lateFailureAfterWatchdogCannotConsumeTheNextAttemptsSlot() throws Exception {
        assertLateCallbackIgnored(Callback.FAILURE);
    }

    @Test
    public void latePopulatedResultCannotDisplaceTheCurrentResolve() throws Exception {
        assertLateCallbackIgnored(Callback.FOREIGN_HOST);
    }

    private enum Callback { HOSTLESS, FAILURE, FOREIGN_HOST }

    private void assertLateCallbackIgnored(Callback callback) throws Exception {
        KeepADBFakeNsdProbe probe = new KeepADBFakeNsdProbe();
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        KeepADBEndpoint endpoint = new KeepADBEndpoint(RuntimeEnvironment.getApplication(), probe, scheduler);
        endpoint.discover(null, false);
        NsdServiceInfo first = service("adb-first");
        NsdServiceInfo second = service("adb-second");
        NsdServiceInfo third = service("adb-third");
        probe.discoveryListener.onServiceFound(first);
        NsdManager.ResolveListener timedOut = probe.resolveListener;
        probe.discoveryListener.onServiceFound(second);
        probe.discoveryListener.onServiceFound(third);
        scheduler.advanceBy(1_500);
        assertSame(second, probe.lastResolveRequest);
        NsdManager.ResolveListener current = probe.resolveListener;

        // A foreign address rejects the current candidate before any socket is opened.
        // The stale callback must not advance the queue through that rejection.
        if (callback == Callback.FOREIGN_HOST) {
            for (NsdServiceInfo record : new NsdServiceInfo[] { first, second }) {
                record.setHost(InetAddress.getByName("192.0.2.7"));
                record.setPort(41000);
            }
        }
        if (callback == Callback.FAILURE) timedOut.onResolveFailed(first, NsdManager.FAILURE_INTERNAL_ERROR);
        else timedOut.onServiceResolved(first);
        assertEquals(2, probe.resolveServiceCallCount);
        assertSame(second, probe.lastResolveRequest);
        if (callback == Callback.FAILURE) current.onResolveFailed(second, NsdManager.FAILURE_INTERNAL_ERROR);
        else current.onServiceResolved(second);
        assertEquals(3, probe.resolveServiceCallCount);
        assertSame(third, probe.lastResolveRequest);
        endpoint.stop();
        assertFalse(scheduler.hasAnyPending());
    }
}
