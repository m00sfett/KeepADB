package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests {@link LocalAdbDiscovery}'s serial resolve queue and deferred retry handling for
 * {@link NsdManager#FAILURE_ALREADY_ACTIVE} on Android &lt; 13.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LocalAdbDiscoveryTest {

    private static final class FakeBridge implements LocalAdbDiscovery.Bridge {
        final List<NsdServiceInfo> resolvedRequests = new ArrayList<>();
        final ArrayDeque<NsdManager.ResolveListener> listeners = new ArrayDeque<>();
        int stopCalls;
        int stoppedResolutions;
        RuntimeException throwOnNextResolve;
        /** Android &lt; 13: a second resolve while one is active fails with ALREADY_ACTIVE. */
        boolean singleSlot;
        NsdManager.ResolveListener active;
        int busyRejections;

        @Override
        public void stopServiceResolution(NsdManager.ResolveListener listener) {
            stoppedResolutions++;
        }

        @Override
        public void discoverServices(String serviceType, NsdManager.DiscoveryListener listener) {
        }

        @Override
        public void stopServiceDiscovery(NsdManager.DiscoveryListener listener) {
            stopCalls++;
        }

        @Override
        public void resolveService(
                NsdServiceInfo serviceInfo, NsdManager.ResolveListener listener) {
            if (throwOnNextResolve != null) {
                RuntimeException error = throwOnNextResolve;
                throwOnNextResolve = null;
                throw error;
            }
            if (singleSlot && active != null) {
                busyRejections++;
                listener.onResolveFailed(serviceInfo, NsdManager.FAILURE_ALREADY_ACTIVE);
                return;
            }
            resolvedRequests.add(serviceInfo);
            listeners.add(listener);
            active = listener;
        }
    }

    @Test
    @Config(sdk = {30, 31})
    public void pilot1352PairingRecoversWhenConnectAnswersBeforeRetryBudgetEnds() {
        assertSharedSlotRecovery(400);
    }

    @Test
    @Config(sdk = {30, 31})
    public void pilot1352PairingRecoversWhenConnectAnswersAfterTimeout() {
        assertSharedSlotRecovery(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS + 500);
    }

    @Test
    @Config(sdk = {30, 31})
    public void pilot1352PairingDiscoverySurvivesSilentConnect() {
        assertSharedSlotRecovery(-1);
    }

    // Two discovery instances share a single platform slot. This probes discovery,
    // not the alternative of providing actionable guidance at the UI layer.
    private void assertSharedSlotRecovery(long answerAtMs) {
        FakeBridge bridge = new FakeBridge();
        bridge.singleSlot = true;
        LocalAdbDiscovery pairing = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        LocalAdbDiscovery connect = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.CONNECT, () -> {});
        pairing.start();
        connect.start();
        try {
            NsdServiceInfo endpoint = service("adb-connect");
            endpoint.setServiceType(LocalAdbDiscovery.CONNECT);
            connect.onServiceFound(endpoint);
            // Only the platform controls response timing. Do not prescribe which
            // request gets the slot first or require a collision to happen.
            pairing.onServiceFound(service("adb-pair"));
            for (int elapsed = 0; elapsed <= 40_000; elapsed += 100) {
                if (!bridge.listeners.isEmpty()) {
                    NsdServiceInfo current = bridge.resolvedRequests.get(bridge.resolvedRequests.size() - 1);
                    boolean isPairing = LocalAdbDiscovery.PAIRING.equals(current.getServiceType());
                    if (isPairing || (answerAtMs >= 0 && elapsed >= answerAtMs)) {
                        NsdServiceInfo answer = resolvedService(current.getServiceName(),
                                isPairing ? 40002 : 40001);
                        answer.setServiceType(current.getServiceType());
                        bridge.active = null;
                        bridge.listeners.remove().onServiceResolved(answer);
                        if (isPairing) break;
                        assertEquals(List.of(40001), connect.candidatePorts());
                    }
                }
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
            }
            assertEquals("connect answer ms=" + answerAtMs + ", busy rejections="
                    + bridge.busyRejections + ", accepted resolves=" + bridge.resolvedRequests.size(),
                    List.of(40002), pairing.candidatePorts());
        } finally {
            pairing.stop();
            connect.stop();
        }
    }

    @Test
    @Config(sdk = {30, 31})
    public void connectCanStillAnswerAfterPairingEvenAfterTimeout() {
        FakeBridge bridge = new FakeBridge();
        bridge.singleSlot = true;
        LocalAdbDiscovery pairing = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        LocalAdbDiscovery connect = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.CONNECT, () -> {});
        pairing.start();
        connect.start();
        try {
            connect.onServiceFound(connectService("adb-connect"));
            pairing.onServiceFound(service("adb-pair"));
            assertEquals("adb-pair", bridge.resolvedRequests.get(0).getServiceName());
            bridge.active = null;
            bridge.listeners.remove().onServiceResolved(resolvedService("adb-pair", 40002));
            connect.resolveConnectServices();
            assertEquals(LocalAdbDiscovery.CONNECT, bridge.resolvedRequests.get(1).getServiceType());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    Duration.ofMillis(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS + 500));
            assertTrue(connect.candidatePorts().isEmpty());
            assertEquals(List.of(40002), pairing.candidatePorts());
            NsdServiceInfo answer = resolvedService("adb-connect", 40001);
            answer.setServiceType(LocalAdbDiscovery.CONNECT);
            bridge.listeners.remove().onServiceResolved(answer);
            assertEquals(List.of(40001), connect.candidatePorts());
            assertEquals(List.of(40002), pairing.candidatePorts());
        } finally {
            pairing.stop();
            connect.stop();
        }
    }

    @Test
    @Config(sdk = {30, 31, 32})
    public void deferredConnectKeepsOnlyLiveAnnouncementsAndAcceptsNewOnes() {
        FakeBridge bridge = new FakeBridge();
        LocalAdbDiscovery connect = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.CONNECT, () -> {});
        connect.start();
        try {
            for (int i = 0; i < 40; i++) {
                NsdServiceInfo lost = connectService("lost-" + i);
                connect.onServiceFound(lost);
                connect.onServiceLost(lost);
            }
            connect.onServiceFound(connectService("live"));
            connect.onServiceFound(connectService("live"));
            assertTrue(bridge.resolvedRequests.isEmpty());
            connect.resolveConnectServices();
            connect.resolveConnectServices();
            assertEquals("live", bridge.resolvedRequests.get(0).getServiceName());
            bridge.listeners.remove().onResolveFailed(bridge.resolvedRequests.get(0), 0);
            connect.onServiceFound(connectService("new"));
            assertEquals(2, bridge.resolvedRequests.size());
            assertEquals("new", bridge.resolvedRequests.get(1).getServiceName());
        } finally {
            connect.stop();
        }
    }

    @Test
    @Config(sdk = 31)
    public void stopDiscardsDeferredConnect() {
        FakeBridge bridge = new FakeBridge();
        LocalAdbDiscovery connect = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.CONNECT, () -> {});
        connect.start();
        connect.onServiceFound(connectService("live"));
        connect.stop();
        connect.resolveConnectServices();
        assertTrue(bridge.resolvedRequests.isEmpty());
    }

    @Test
    @Config(sdk = 33)
    public void android13StillResolvesConnectImmediately() {
        FakeBridge bridge = new FakeBridge();
        LocalAdbDiscovery connect = new LocalAdbDiscovery(bridge, LocalAdbDiscovery.CONNECT, () -> {});
        connect.start();
        try {
            connect.onServiceFound(connectService("live"));
            assertEquals(1, bridge.resolvedRequests.size());
        } finally {
            connect.stop();
        }
    }

    private static NsdServiceInfo connectService(String name) {
        NsdServiceInfo info = service(name);
        info.setServiceType(LocalAdbDiscovery.CONNECT);
        return info;
    }

    private static NsdServiceInfo service(String name) {
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName(name);
        info.setServiceType(LocalAdbDiscovery.PAIRING);
        return info;
    }

    private static NsdServiceInfo resolvedService(String name, int port) {
        NsdServiceInfo info = service(name);
        info.setHost(InetAddress.getLoopbackAddress());
        info.setPort(port);
        return info;
    }

    @Test
    public void failureAlreadyActiveRetriesAfterDelayAndDeliversPort() {
        FakeBridge bridge = new FakeBridge();
        AtomicInteger changes = new AtomicInteger();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, changes::incrementAndGet);
        discovery.start();

        discovery.onServiceFound(service("adb-pair-1"));
        assertEquals(1, bridge.resolvedRequests.size());

        bridge.listeners.poll().onResolveFailed(
                bridge.resolvedRequests.get(0), NsdManager.FAILURE_ALREADY_ACTIVE);
        assertEquals(1, bridge.resolvedRequests.size());
        assertEquals(0, changes.get());

        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RETRY_DELAY_MS));
        assertEquals(2, bridge.resolvedRequests.size());

        bridge.listeners.poll().onServiceResolved(resolvedService("adb-pair-1", 37123));
        assertEquals(1, changes.get());
        assertEquals(List.of(37123), discovery.candidatePorts());
    }

    @Test
    public void failureAlreadyActiveStopsAfterMaxRetriesAndAdvancesQueue() {
        FakeBridge bridge = new FakeBridge();
        AtomicInteger changes = new AtomicInteger();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, changes::incrementAndGet);
        discovery.start();

        discovery.onServiceFound(service("adb-first"));

        for (int attempt = 0; attempt < 5; attempt++) {
            assertEquals("attempt " + attempt, attempt + 1, bridge.resolvedRequests.size());
            assertEquals("adb-first", bridge.resolvedRequests.get(attempt).getServiceName());
            if (attempt == 4) {
                // Queue a second service before the final failure triggers drop + advance.
                discovery.onServiceFound(service("adb-second"));
            }
            bridge.listeners.poll().onResolveFailed(
                    bridge.resolvedRequests.get(attempt), NsdManager.FAILURE_ALREADY_ACTIVE);
            Shadows.shadowOf(Looper.getMainLooper())
                    .idleFor(Duration.ofMillis(LocalAdbDiscovery.RETRY_DELAY_MS));
        }

        // After exhausting retries for adb-first, the queue moves on to adb-second.
        assertEquals(6, bridge.resolvedRequests.size());
        assertEquals("adb-second", bridge.resolvedRequests.get(5).getServiceName());
        bridge.listeners.poll().onServiceResolved(resolvedService("adb-second", 41234));
        assertEquals(List.of(41234), discovery.candidatePorts());
        assertEquals(1, changes.get());
    }

    @Test
    public void nonAlreadyActiveFailureDoesNotRetry() {
        FakeBridge bridge = new FakeBridge();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        discovery.start();

        discovery.onServiceFound(service("adb-bad"));
        assertEquals(1, bridge.resolvedRequests.size());

        bridge.listeners.poll().onResolveFailed(
                bridge.resolvedRequests.get(0), NsdManager.FAILURE_INTERNAL_ERROR);
        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RETRY_DELAY_MS * 2));
        assertEquals(1, bridge.resolvedRequests.size());
        assertTrue(discovery.candidatePorts().isEmpty());
    }

    @Test
    public void stopCancelsPendingAlreadyActiveRetry() {
        FakeBridge bridge = new FakeBridge();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        discovery.start();

        discovery.onServiceFound(service("adb-pair-1"));
        assertEquals(1, bridge.resolvedRequests.size());
        bridge.listeners.poll().onResolveFailed(
                bridge.resolvedRequests.get(0), NsdManager.FAILURE_ALREADY_ACTIVE);

        discovery.stop();
        assertEquals(1, bridge.stopCalls);

        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RETRY_DELAY_MS * 2));
        assertEquals(1, bridge.resolvedRequests.size());
    }

    @Test
    public void resolveExceptionUnblocksQueueAndContinuesToNextService() {
        FakeBridge bridge = new FakeBridge();
        bridge.throwOnNextResolve = new IllegalArgumentException("nsd failed synchronously");
        AtomicInteger changes = new AtomicInteger();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, changes::incrementAndGet);
        discovery.start();

        discovery.onServiceFound(service("adb-throws"));
        discovery.onServiceFound(service("adb-recovers"));

        assertEquals(1, bridge.resolvedRequests.size());
        assertEquals("adb-recovers", bridge.resolvedRequests.get(0).getServiceName());
        bridge.listeners.poll().onServiceResolved(resolvedService("adb-recovers", 39876));
        assertEquals(List.of(39876), discovery.candidatePorts());
        assertEquals(1, changes.get());
    }

    @Test
    public void silentResolveTimesOutAndALateAnswerStillCounts() {
        // #1212: a resolve whose callback never arrives used to block the queue for the session.
        FakeBridge bridge = new FakeBridge();
        AtomicInteger changes = new AtomicInteger();
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, changes::incrementAndGet);
        discovery.start();

        discovery.onServiceFound(service("adb-silent"));
        discovery.onServiceFound(service("adb-next"));
        assertEquals(1, bridge.resolvedRequests.size());
        NsdManager.ResolveListener silent = bridge.listeners.poll();

        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS));
        assertEquals(2, bridge.resolvedRequests.size());
        assertEquals("adb-next", bridge.resolvedRequests.get(1).getServiceName());
        assertEquals(1, bridge.stoppedResolutions);

        bridge.listeners.poll().onServiceResolved(resolvedService("adb-next", 40002));
        assertEquals(List.of(40002), discovery.candidatePorts());

        // The late answer is still validated and kept; a second callback is ignored.
        silent.onServiceResolved(resolvedService("adb-silent", 40001));
        silent.onServiceResolved(resolvedService("adb-silent", 40009));
        assertEquals(List.of(40001, 40002), discovery.candidatePorts());
        assertEquals(2, changes.get());

        // The settled resolve's timeout must not later drop the next one.
        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS * 2));
        assertEquals(List.of(40001, 40002), discovery.candidatePorts());
    }

    @Test
    public void queuedServiceWaitsForATimedOutResolveToFreeTheSingleSlot() {
        // #1212 (review): before Android 13 a timed-out resolve still holds the platform's only
        // slot; the next entry must wait for it instead of spending its retries.
        FakeBridge bridge = new FakeBridge();
        bridge.singleSlot = true;
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        discovery.start();

        discovery.onServiceFound(service("adb-a"));
        discovery.onServiceFound(service("adb-b"));
        NsdManager.ResolveListener a = bridge.listeners.poll();

        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS
                        + LocalAdbDiscovery.RETRY_DELAY_MS * 10));
        assertEquals("B tried once and then waited", 1, bridge.busyRejections);

        bridge.active = null;
        a.onServiceResolved(resolvedService("adb-a", 40001));
        assertEquals(2, bridge.resolvedRequests.size());
        assertEquals("adb-b", bridge.resolvedRequests.get(1).getServiceName());
        bridge.active = null;
        bridge.listeners.poll().onServiceResolved(resolvedService("adb-b", 40002));
        assertEquals(List.of(40002, 40001), discovery.candidatePorts());
    }

    @Test
    public void anOrphanThatNeverAnswersFallsBackToTheBoundedRetries() {
        FakeBridge bridge = new FakeBridge();
        bridge.singleSlot = true;
        LocalAdbDiscovery discovery =
                new LocalAdbDiscovery(bridge, LocalAdbDiscovery.PAIRING, () -> {});
        discovery.start();

        discovery.onServiceFound(service("adb-a"));
        discovery.onServiceFound(service("adb-b"));
        Shadows.shadowOf(Looper.getMainLooper())
                .idleFor(Duration.ofMillis(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS
                        + LocalAdbDiscovery.ORPHAN_WAIT_MS + LocalAdbDiscovery.RETRY_DELAY_MS * 10));
        assertEquals("one wait plus the retry budget",
                2 + 4, bridge.busyRejections);
        assertTrue(discovery.candidatePorts().isEmpty());
    }
}
