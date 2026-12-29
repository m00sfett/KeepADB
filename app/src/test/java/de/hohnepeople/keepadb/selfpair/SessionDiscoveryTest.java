package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** #1352: use the real session, including its wait, retry, grant and reset decisions.
 * Replace the platform and transport boundaries only. No real network or device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 31}, shadows = {SessionDiscoveryTest.Nsd.class, SessionDiscoveryTest.Scan.class,
        SessionDiscoveryTest.Keys.class, SessionDiscoveryTest.Pair.class, SessionDiscoveryTest.Adb.class})
public class SessionDiscoveryTest {
    private static final Set<RevokeItem> ITEMS = Set.of(RevokeItem.SYSTEM_PERMISSION);
    private static Device device;
    private SelfPairSession session;

    private static final class Device {
        NsdManager.DiscoveryListener pairing, connect;
        NsdManager.ResolveListener pending;
        NsdServiceInfo held;
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch refused = new CountDownLatch(1);
        final List<Integer> grants = new ArrayList<>(), resets = new ArrayList<>();
        int busy, connects, scans, pairs, loads;
        List<Integer> fallback = List.of();
        boolean silent, stale, answerDuringGrant;
        boolean busyShown;
        Runnable beforeRefusal;
        int windowPort = 41001;
        boolean oldWindowClosed, refuseGrant, lostResetReply, refuseKey, anotherPort;

        void answer(int port) {
            NsdManager.ResolveListener callback = pending;
            pending = null;
            held.setHost(InetAddress.getLoopbackAddress());
            held.setPort(port);
            callback.onServiceResolved(held);
        }
    }

    @Implements(NsdManager.class)
    public static class Nsd {
        @Implementation protected void discoverServices(String type, int protocol,
                NsdManager.DiscoveryListener listener) {
            if (LocalAdbDiscovery.PAIRING.equals(type)) device.pairing = listener;
            else device.connect = listener;
        }

        @Implementation protected void stopServiceDiscovery(NsdManager.DiscoveryListener listener) {}

        @Implementation protected void resolveService(NsdServiceInfo info, NsdManager.ResolveListener cb) {
            if (device.pending != null) {
                device.busy++;
                cb.onResolveFailed(info, NsdManager.FAILURE_ALREADY_ACTIVE);
                return;
            }
            device.pending = cb;
            device.held = info;
            if (LocalAdbDiscovery.PAIRING.equals(info.getServiceType())) {
                device.answer(device.windowPort);
            } else {
                device.connects++;
                device.started.countDown();
                if (device.stale && device.connects == 1) device.answer(41002);
                else if (!device.silent) device.answer(41003);
            }
        }
    }

    @Implements(value = LoopbackAdbScan.class, isInAndroidSdk = false)
    public static class Scan {
        @Implementation protected static List<Integer> find(BooleanSupplier cancelled) {
            assertFalse(cancelled.getAsBoolean());
            device.scans++;
            return device.fallback;
        }
    }

    @Implements(value = AndroidAdbKeyStore.class, isInAndroidSdk = false)
    public static class Keys {
        @Implementation protected AdbIdentity load() throws GeneralSecurityException {
            device.loads++;
            return AdbIdentity.create();
        }
    }

    @Implements(value = AdbPairingClient.class, isInAndroidSdk = false)
    public static class Pair {
        @Implementation protected void pair(int port, String code, AdbIdentity key, String name,
                Cancellation cancellation) throws ConnectException {
            if (device.oldWindowClosed || port == 41005) {
                if (device.beforeRefusal != null) device.beforeRefusal.run();
                throw new ConnectException("closed window");
            }
            assertEquals(41001, port);
            device.pairs++;
        }
    }

    @Implements(value = AdbGrantClient.class, isInAndroidSdk = false)
    public static class Adb {
        @Implementation protected String grant(int port, AdbIdentity key, String pkg, int user,
                Set<OptionalGrant> optional, Cancellation cancellation) throws IOException {
            device.grants.add(port);
            if (port == 41002) {
                if (device.answerDuringGrant) device.answer(41003);
                device.refused.countDown();
                throw new ConnectException("stale");
            }
            cancellation.startCommand();
            return device.refuseGrant ? "refused" : "";
        }

        @Implementation protected void revoke(int port, AdbIdentity key, String pkg, int user,
                Set<RevokeItem> items, Cancellation cancellation, BooleanSupplier maySwitchOff)
                throws IOException {
            assertEquals(ITEMS, items);
            device.resets.add(port);
            if (device.refuseKey && port == 41003) {
                if (device.anotherPort && device.resets.size() == 1) {
                    device.silent = true;
                    device.connect.onServiceFound(service("another", LocalAdbDiscovery.CONNECT));
                    device.answer(41004);
                }
                throw new FixedPortClient.UnauthorizedException("key refused");
            }
            if (port == 41002) throw new ConnectException("stale");
            cancellation.startCommand();
            if (device.lostResetReply) throw new IOException("lost reply");
        }
    }

    @Before public void start() {
        device = new Device();
        Context app = ApplicationProvider.getApplicationContext();
        session = new SelfPairSession(Shadow.newInstanceOf(NsdManager.class),
                app.getPackageName(),
                0, new SelfPairSession.Listener() {
                    @Override public void onPairingDialogChanged(boolean visible) {
                        device.busyShown = false;
                    }
                    @Override public void onDiscoveryBusy() {
                        device.busyShown = true;
                    }
                });
        session.start();
        device.connect.onServiceFound(service("connect", LocalAdbDiscovery.CONNECT));
        assertEquals(0, device.connects);
    }

    @After public void stop() {
        if (session == null) return;
        session.cancel();
        session.stop();
    }

    private static NsdServiceInfo service(String name, String type) {
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceType(type);
        info.setServiceName(name);
        return info;
    }

    private void window(String name) {
        device.pairing.onServiceFound(service(name, LocalAdbDiscovery.PAIRING));
    }

    private static void advance(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private void secondWindow() throws Exception {
        device.silent = true;
        window("one");
        assertEquals(SelfPairSession.Failure.NO_ADB_SERVICE, session.run("123456", null).failure);
        assertEquals(1, device.pairs);
        assertEquals(1, device.connects);
        assertEquals(1, device.scans);
        assertNotNull(device.pending);
        device.pairing.onServiceLost(service("one", LocalAdbDiscovery.PAIRING));
        advance(LocalAdbDiscovery.RESOLVE_TIMEOUT_MS + 100);
        window("two");
        advance(2000);
        assertTrue(device.busy > 0);
        assertFalse(session.pairingDialogVisible());
    }

    @Test public void refusedWindowDoesNotHideALaterBlockedWindow() throws Exception {
        device.silent = true;
        window("one");
        assertEquals(SelfPairSession.Failure.NO_ADB_SERVICE, session.run("123456", null).failure);
        device.oldWindowClosed = true;
        assertEquals(SelfPairSession.Failure.NO_PAIRING_DIALOG, session.run("654321", null).failure);
        // No loss event. The second window is announced only after the refusal.
        window("two");
        advance(2000);
        assertTrue(device.busy > 0);
        assertTrue("show why the new window is still pending", device.busyShown);
        assertFalse(session.pairingDialogVisible());
        device.oldWindowClosed = false;
        device.answer(41003);
        advance(2000);
        assertFalse(device.busyShown);
        assertTrue(session.pairingDialogVisible());
        assertEquals(1, device.pairs);
        assertNull(session.run("654321", null).failure);
        assertEquals(List.of(41003), device.grants);
    }

    @Test public void refusedWindowKeepsOtherUsablePorts() throws Exception {
        window("usable");
        device.windowPort = 41005;
        window("closed");
        assertNull(session.run("123456", null).failure);
        device.pairing.onServiceLost(service("usable", LocalAdbDiscovery.PAIRING));
        assertFalse(session.pairingDialogVisible());
    }

    @Test public void refusedWindowDoesNotDropANewerAnnouncementOfTheSamePort() throws Exception {
        window("same");
        device.oldWindowClosed = true;
        device.beforeRefusal = () -> {
            device.pairing.onServiceLost(service("same", LocalAdbDiscovery.PAIRING));
            window("same");
        };
        assertEquals(SelfPairSession.Failure.NO_PAIRING_DIALOG, session.run("123456", null).failure);
        assertTrue(session.pairingDialogVisible());
        device.oldWindowClosed = false;
        assertNull(session.run("654321", null).failure);
    }

    @Test public void refusedWindowCanBeAnnouncedAgainWithoutALossEvent() throws Exception {
        window("same");
        device.oldWindowClosed = true;
        assertEquals(SelfPairSession.Failure.NO_PAIRING_DIALOG, session.run("123456", null).failure);
        assertFalse(session.pairingDialogVisible());
        device.oldWindowClosed = false;
        window("same");
        assertTrue(session.pairingDialogVisible());
        assertNull(session.run("654321", null).failure);
    }

    @Test public void retryWithStaleWindowStillExplainsTheBusySlot() throws Exception {
        device.silent = true;
        window("one");
        assertEquals(SelfPairSession.Failure.NO_ADB_SERVICE, session.run("123456", null).failure);
        // No onServiceLost for the first window. Its old port now refuses connections.
        device.oldWindowClosed = true;
        window("two");
        assertTrue(device.busy > 0);
        assertEquals(SelfPairSession.Failure.DISCOVERY_BUSY, session.run("654321", null).failure);
        assertEquals(1, device.pairs);
        assertTrue(device.grants.isEmpty());
    }

    @Test public void retryWithStaleFixedPortWindowReportsContention() throws Exception {
        window("one");
        device.pending = new NsdManager.ResolveListener() {
            @Override public void onResolveFailed(NsdServiceInfo info, int error) {}
            @Override public void onServiceResolved(NsdServiceInfo info) {}
        };
        window("two");
        device.oldWindowClosed = true;
        SelfPairSessionTest.FreshKeys keys = new SelfPairSessionTest.FreshKeys();
        assertEquals(SelfPairSession.Failure.DISCOVERY_BUSY,
                session.pairFixedPortKey("123456", keys).failure);
        assertNull(keys.stored);
        assertEquals(0, device.connects);
    }

    private void replaceConnectPort() {
        device.connect.onServiceLost(service("connect", LocalAdbDiscovery.CONNECT));
        device.silent = true;
        device.connect.onServiceFound(service("stale", LocalAdbDiscovery.CONNECT));
        device.answer(41002);
        device.fallback = List.of(41004);
        device.pairing.onServiceLost(service("one", LocalAdbDiscovery.PAIRING));
        window("two");
    }

    @Test public void retryAfterSentGrantCanFindANewPort() throws Exception {
        window("one");
        device.refuseGrant = true;
        assertEquals(SelfPairSession.Failure.GRANT_REFUSED, session.run("123456", null).failure);
        device.refuseGrant = false;
        replaceConnectPort();
        assertNull(session.run("654321", null).failure);
        assertEquals(List.of(41003, 41002, 41004), device.grants);
        assertEquals(1, device.scans);
    }

    @Test public void retryAfterSentResetCanFindANewPort() throws Exception {
        window("one");
        device.lostResetReply = true;
        assertEquals(SelfPairSession.Failure.GRANT_UNCONFIRMED,
                session.revokeAfterPairing("123456", ITEMS, () -> true).failure);
        assertEquals(0, device.scans);
        device.lostResetReply = false;
        replaceConnectPort();
        assertNull(session.revokeAfterPairing("654321", ITEMS, () -> true).failure);
        assertEquals(List.of(41003, 41003, 41003, 41002, 41004), device.resets);
        assertEquals(1, device.scans);
    }

    @Test public void refusedKeyDoesNotStartANewSearch() throws Exception {
        device.refuseKey = true;
        assertEquals(SelfPairSession.Failure.KEY_REFUSED,
                session.revokeWithKeptKey(ITEMS, () -> true).failure);
        assertEquals(List.of(41003, 41003, 41003), device.resets);
        assertEquals(0, device.scans);
    }

    @Test public void refusedKeyStillAllowsOtherKnownEndpoints() throws Exception {
        device.refuseKey = true;
        device.anotherPort = true;
        assertNull(session.revokeWithKeptKey(ITEMS, () -> true).failure);
        assertEquals(List.of(41003, 41003, 41003, 41004), device.resets);
        assertEquals(0, device.scans);
    }

    @Test public void silentConnectDoesNotMisreportSecondWindowAsMissing() throws Exception {
        secondWindow();
        assertEquals("DISCOVERY_BUSY", session.run("654321", null).failure.name());
        assertEquals(1, device.pairs);
        assertTrue(device.grants.isEmpty());
    }

    @Test public void lateReleaseRestoresSecondWindowWithoutAnotherAnnouncement() throws Exception {
        secondWindow();
        device.answer(41003);
        advance(2500);
        assertTrue("the second window should now resolve", session.pairingDialogVisible());
        assertNull(session.run("654321", null).failure);
        assertEquals(List.of(41003), device.grants);
        assertEquals(2, device.pairs);
    }

    @Test public void laterPortIsUsedAfterFirstRefusal() throws Exception {
        device.stale = device.silent = device.answerDuringGrant = true;
        device.connect.onServiceFound(service("second", LocalAdbDiscovery.CONNECT));
        window("one");
        assertNull(session.run("123456", null).failure);
        assertEquals(List.of(41002, 41003), device.grants);
        assertEquals(0, device.scans);
    }

    @Test public void staleOnlyFallsBackOnceWithoutRepeatingAnOldPort() throws Exception {
        device.stale = true;
        device.fallback = List.of(41002, 41003);
        window("one");
        assertNull(session.run("123456", null).failure);
        assertEquals(List.of(41002, 41003), device.grants);
        assertEquals(1, device.scans);
    }

    @Test public void waitForAnotherPortAfterRefusalEndsOnCancel() throws Exception {
        device.stale = device.silent = true;
        device.connect.onServiceFound(service("second", LocalAdbDiscovery.CONNECT));
        window("one");
        FutureTask<SelfPairSession.Result> grant = new FutureTask<>(
                () -> session.run("123456", null));
        TestThreads.EXECUTOR.execute(grant);
        assertTrue(device.refused.await(5, TimeUnit.SECONDS));
        session.cancel();
        assertEquals(SelfPairSession.Failure.CANCELLED, grant.get(2, TimeUnit.SECONDS).failure);
        assertEquals(0, device.scans);
        assertEquals(List.of(41002), device.grants);
    }

    @Test public void fixedPortPairingNeverRequestsConnect() throws Exception {
        window("one");
        SelfPairSessionTest.FreshKeys keys = new SelfPairSessionTest.FreshKeys();
        assertNull(session.pairFixedPortKey("123456", keys).failure);
        assertNotNull(keys.stored);
        assertEquals(1, device.pairs);
        assertEquals(0, device.connects);
        assertEquals(0, device.scans);
    }

    @Test public void lostWindowAndStopEndBusyRetries() throws Exception {
        secondWindow();
        device.pairing.onServiceLost(service("two", LocalAdbDiscovery.PAIRING));
        int rejected = device.busy;
        advance(4000);
        assertEquals(rejected, device.busy);
        assertEquals(SelfPairSession.Failure.NO_PAIRING_DIALOG,
                session.run("654321", null).failure);
        window("three");
        advance(2000);
        assertTrue(device.busy > rejected);
        rejected = device.busy;
        session.stop();
        device.answer(41003);
        advance(6000);
        assertEquals(rejected, device.busy);
        assertFalse(session.pairingDialogVisible());
    }

    @Test public void keptKeyResetRequestsConnectWithoutPairing() throws Exception {
        assertNull(session.revokeWithKeptKey(ITEMS, () -> true).failure);
        assertEquals(1, device.loads);
        assertEquals(0, device.pairs);
        assertEquals(1, device.connects);
        assertEquals(List.of(41003), device.resets);
        assertEquals(0, device.scans);
    }

    @Test public void pairedResetRequestsConnectAfterPairing() throws Exception {
        window("one");
        assertNull(session.revokeAfterPairing("123456", ITEMS, () -> true).failure);
        assertEquals(1, device.pairs);
        assertEquals(1, device.connects);
        assertEquals(List.of(41003), device.resets);
    }

    @Test public void cancelWakesKeptKeyWaitAndLateReplyCannotSendAnything() throws Exception {
        device.silent = true;
        FutureTask<SelfPairSession.Result> reset = new FutureTask<>(
                () -> session.revokeWithKeptKey(ITEMS, () -> true));
        TestThreads.EXECUTOR.execute(reset);
        assertTrue(device.started.await(5, TimeUnit.SECONDS));
        session.cancel();
        assertEquals(SelfPairSession.Failure.CANCELLED, reset.get(2, TimeUnit.SECONDS).failure);
        session.stop();
        device.answer(41003);
        advance(6000);
        assertEquals(0, device.scans);
        assertTrue(device.resets.isEmpty());
    }
}
