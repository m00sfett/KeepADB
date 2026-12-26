package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNoException;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** #1069: activation, verification and teardown of the fixed port against scripted adbds. */
public class FixedPortEngineTest {
    private static final InetAddress LOOPBACK = address("127.0.0.1");
    private static final InetAddress LAN = address("127.0.0.2");
    private static AdbIdentity key;

    private final SoftwareKeys keys = new SoftwareKeys();
    private final FixedPortEngine engine = new FixedPortEngine(keys,
            new FixedPortClient(ScriptedAdbServer.PASS_THROUGH, 1_000, 1_500), 1_500, 50);
    /** As {@link #engine}, but the LAN address 127.0.0.2 never answers clearly (a timeout). */
    private final FixedPortEngine unclearLan = new FixedPortEngine(keys,
            new FixedPortClient(ScriptedAdbServer.PASS_THROUGH, 1_000, 1_500) {
                @Override
                Probe probe(InetAddress host, int port) {
                    return host.equals(LAN) ? Probe.UNKNOWN : super.probe(host, port);
                }
            }, 600, 50);
    private final List<ScriptedAdbServer> servers = new CopyOnWriteArrayList<>();

    /** The fixed-port key lifecycle with a software key; Robolectric has no AndroidKeyStore. */
    static final class SoftwareKeys implements AdbKeyStore {
        AdbIdentity stored;
        java.security.GeneralSecurityException loadFailure;

        @Override
        public AdbIdentity load() throws java.security.GeneralSecurityException {
            if (loadFailure != null) throw loadFailure;
            return stored;
        }

        @Override
        public AdbIdentity create() {
            stored = key;
            return stored;
        }

        @Override
        public void delete() {
            stored = null;
        }
    }

    @BeforeClass
    public static void createKey() throws Exception {
        key = AdbIdentity.create();
    }

    @After
    public void closeServers() throws IOException {
        for (ScriptedAdbServer server : servers) {
            server.close();
        }
    }

    // ------------------------------------------------------------ port validation

    @Test
    public void portRangeIs1024To65535WithDefault5555() {
        assertTrue(FixedPortEngine.isValidPort(FixedPortEngine.DEFAULT_PORT));
        assertEquals(5555, FixedPortEngine.DEFAULT_PORT);
        assertTrue(FixedPortEngine.isValidPort(1024));
        assertTrue(FixedPortEngine.isValidPort(65535));
        assertFalse(FixedPortEngine.isValidPort(1023));
        assertFalse(FixedPortEngine.isValidPort(65536));
        assertFalse(FixedPortEngine.isValidPort(0));
        assertFalse(FixedPortEngine.isValidPort(-5555));
    }

    @Test
    public void parsePortIsStrict() {
        assertEquals(5555, FixedPortEngine.parsePort("5555"));
        assertEquals(1024, FixedPortEngine.parsePort("1024"));
        assertEquals(65535, FixedPortEngine.parsePort("65535"));
        for (String bad : new String[] {null, "", " 5555", "5555 ", "+5555", "-5555", "05555",
                "5555.0", "0x15b3", "1023", "65536", "99999", "123456", "0", "abc", "٥٥٥٥"}) {
            assertEquals(String.valueOf(bad), -1, FixedPortEngine.parsePort(bad));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void activateRejectsAnInvalidPort() {
        engine.activate(80, Collections.singletonList(40000), null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void teardownRejectsAnInvalidPort() {
        engine.teardown(70000, null);
    }

    // ------------------------------------------------------------ addresses

    @Test
    public void loopbackComesFirstThenTheLanAddress() {
        assertEquals(Collections.singletonList(LOOPBACK), FixedPortEngine.hosts(null));
        assertEquals(Arrays.asList(LOOPBACK, address("192.168.1.23")),
                FixedPortEngine.hosts("192.168.1.23"));
        assertEquals(Collections.singletonList(LOOPBACK), FixedPortEngine.hosts("127.0.0.1"));
        for (String bad : new String[] {"", "example.com", "::1", "256.1.1.1", "1.2.3",
                "192.168.001.023"}) {
            assertEquals(bad, Collections.singletonList(LOOPBACK), FixedPortEngine.hosts(bad));
        }
    }

    // ------------------------------------------------------------ key lifecycle

    @Test
    public void withoutAKeyActivationNeedsPairing() throws Exception {
        keys.create();
        keys.delete();
        assertNull(keys.load());
        FixedPortResult result = engine.activate(freePort(LOOPBACK), Collections.singletonList(40000),
                null);
        assertEquals(FixedPortResult.Status.ACTIVATION_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NEEDS_REPAIR, result.reason);
    }

    @Test
    public void createdKeyIsTheOneLoaded() throws Exception {
        assertSame(keys.create(), keys.load());
    }

    // ------------------------------------------------------------ activation

    @Test
    public void withoutATlsPortThereIsNoChannel() throws Exception {
        keys.create();
        FixedPortResult result = engine.activate(freePort(LOOPBACK), Collections.emptyList(), null);
        assertEquals(FixedPortResult.Reason.NO_TLS_PORT, result.reason);
        assertFalse(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void activationSendsTcpipAndVerifiesTheNewPort() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT)));
        FixedPortResult result = engine.activate(target,
                Arrays.asList(freePort(LOOPBACK), tls.port()), null);
        assertEquals(FixedPortResult.Status.ACTIVE, result.status);
        assertEquals(target, result.port);
        assertEquals(Collections.singletonList("tcpip:" + target + "\0"), tls.services);
        assertTrue(result.portMayBeOpen());
    }

    /** #1069 review: a withdrawn authorization stops before the next tcpip: attempt. */
    @Test(timeout = 30_000)
    public void aWithdrawnAuthorizationSendsNothing() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT)));
        int[] asked = {0};
        // Allowed for the first (dead) candidate, withdrawn before the live one.
        FixedPortResult result = engine.activate(target,
                Arrays.asList(freePort(LOOPBACK), tls.port()), null, () -> asked[0]++ == 0);
        assertEquals(FixedPortResult.Reason.NOT_ALLOWED, result.reason);
        assertFalse(result.portMayBeOpen());
        assertEquals(2, asked[0]);
        assertEquals(Collections.emptyList(), tls.services);
    }

    /** #1069 review round 2: withdrawn during the handshake, after the engine's own check. */
    @Test(timeout = 30_000)
    public void aGoAheadWithdrawnDuringTheHandshakeWritesNoOpen() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT)));
        int[] asked = {0};
        // The engine's check before connecting passes; the client's check after it fails.
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                null, () -> asked[0]++ == 0);
        assertEquals(FixedPortResult.Reason.NOT_ALLOWED, result.reason);
        assertFalse(result.portMayBeOpen());
        assertEquals("checked before connecting and after authentication", 2, asked[0]);
        assertEquals("no A_OPEN tcpip: was written", Collections.emptyList(), tls.services);
    }

    @Test(timeout = 30_000)
    public void verificationWaitsForTheRestartedAdbd() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.DROP, service ->
                        TestThreads.EXECUTOR.execute(() -> {
                            sleep(400);
                            startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT);
                        })));
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                null);
        assertEquals(FixedPortResult.Status.ACTIVE, result.status);
    }

    @Test(timeout = 30_000)
    public void portThatNeverOpensIsNotVerified() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART, service -> { }));
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                null);
        assertEquals(FixedPortResult.Status.ACTIVATION_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NOT_VERIFIED, result.reason);
        assertTrue(result.portMayBeOpen());
    }

    /**
     * #1171: another app already listens on the target port and hands out adbd tokens (relayed
     * or made up). Nothing is sent, nothing is signed, and the port is not reported ACTIVE.
     */
    @Test(timeout = 30_000)
    public void foreignListenerOnTheTargetPortGetsNoSignatureAndNoActive() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer foreign = startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART, service -> { }));
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                null);
        assertEquals(FixedPortResult.Status.ACTIVATION_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NOT_VERIFIED, result.reason);
        assertTrue("something listens there", result.portMayBeOpen());
        assertEquals("no tcpip: went out", Collections.emptyList(), tls.services);
        assertTrue("no token was ever signed", foreign.authTypes.isEmpty());
        assertTrue(foreign.signatureValid.isEmpty());
    }

    /**
     * #1171: a listener that grabs the port while adbd restarts can still look like adbd, but it
     * never gets a signature from the verification.
     */
    @Test(timeout = 30_000)
    public void listenerAppearingAfterTcpipGetsNoSignature() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        java.util.concurrent.atomic.AtomicReference<ScriptedAdbServer> foreign =
                new java.util.concurrent.atomic.AtomicReference<>();
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> foreign.set(startPlain(LOOPBACK, target,
                        ScriptedAdbServer.Auth.ACCEPT))));
        engine.activate(target, Collections.singletonList(tls.port()), null);
        assertTrue("the verification connected", foreign.get().connections > 0);
        assertTrue("no token was ever signed", foreign.get().authTypes.isEmpty());
        assertTrue(foreign.get().signatureValid.isEmpty());
    }

    /** #1171: a peer that skips authentication (CNXN without AUTH) is never ACTIVE. */
    @Test(timeout = 30_000)
    public void listenerWithoutAuthenticationIsNotVerified() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.NONE)));
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                null);
        assertEquals(FixedPortResult.Status.ACTIVATION_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NOT_VERIFIED, result.reason);
        assertTrue(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void rejectedTlsKeyNeedsRepair() throws Exception {
        keys.create();
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.REJECT, ScriptedAdbServer.Reply.RESTART, service -> { }));
        FixedPortResult result = engine.activate(freePort(LOOPBACK),
                Collections.singletonList(tls.port()), null);
        assertEquals(FixedPortResult.Status.ACTIVATION_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NEEDS_REPAIR, result.reason);
        assertTrue(tls.services.isEmpty());
        assertFalse(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void unreachableTlsPortIsReported() throws Exception {
        keys.create();
        FixedPortResult result = engine.activate(freePort(LOOPBACK),
                Collections.singletonList(freePort(LOOPBACK)), null);
        assertEquals(FixedPortResult.Reason.NOT_REACHABLE, result.reason);
    }

    @Test(timeout = 30_000)
    public void refusedTcpipIsReported() throws Exception {
        keys.create();
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.ERROR, service -> { }));
        FixedPortResult result = engine.activate(freePort(LOOPBACK),
                Collections.singletonList(tls.port()), null);
        assertEquals(FixedPortResult.Reason.REFUSED, result.reason);
    }

    /** Stale or broken candidates, a rejecting one included, do not end the search. */
    @Test(timeout = 30_000)
    public void stalledAndRejectingCandidatesAreSkipped() throws Exception {
        keys.create();
        int target = freePort(LOOPBACK);
        try (ServerSocket silent = new ServerSocket(0, 1, LOOPBACK)) {
            ScriptedAdbServer rejecting = start(ScriptedAdbServer.tls(LOOPBACK,
                    ScriptedAdbServer.Auth.REJECT, ScriptedAdbServer.Reply.RESTART,
                    service -> { }));
            ScriptedAdbServer working = start(ScriptedAdbServer.tls(LOOPBACK,
                    ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                    service -> startPlain(LOOPBACK, target, ScriptedAdbServer.Auth.ACCEPT)));
            FixedPortResult result = engine.activate(target, Arrays.asList(
                    silent.getLocalPort(), rejecting.port(), working.port()), null);
            assertEquals(FixedPortResult.Status.ACTIVE, result.status);
            assertEquals(1, working.services.size());
        }
    }

    /** OEMs such as HyperOS block loopback: the same ports on the LAN address must work. */
    @Test(timeout = 30_000)
    public void fallsBackToTheLanAddressWhenLoopbackFails() throws Exception {
        keys.create();
        InetAddress lan = address("127.0.0.2");
        int target;
        ScriptedAdbServer tls;
        try {
            target = freePort(lan);
            tls = start(ScriptedAdbServer.tls(lan, ScriptedAdbServer.Auth.ACCEPT,
                    ScriptedAdbServer.Reply.RESTART,
                    service -> startPlain(lan, target, ScriptedAdbServer.Auth.ACCEPT)));
        } catch (IOException e) {
            assumeNoException("this host cannot bind 127.0.0.2", e);
            return;
        }
        FixedPortResult result = engine.activate(target, Collections.singletonList(tls.port()),
                "127.0.0.2");
        assertEquals(FixedPortResult.Status.ACTIVE, result.status);
        assertEquals(1, tls.services.size());
    }

    // ------------------------------------------------------------ teardown

    @Test(timeout = 30_000)
    public void teardownSendsUsbAndWaitsUntilThePortIsClosed() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        plain.closeAfterService = true;
        FixedPortResult result = engine.teardown(plain.port(), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_OK, result.status);
        assertEquals(Collections.singletonList("usb:\0"), plain.services);
        assertFalse(result.portMayBeOpen());
    }

    /** #1171: while Wifi-ADB is on, usb: goes over TLS and the fixed port is never signed on. */
    @Test(timeout = 30_000)
    public void teardownGoesOverTlsWhileATlsPortIsKnown() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART,
                service -> close(plain)));
        FixedPortResult result = engine.teardown(plain.port(),
                Arrays.asList(freePort(LOOPBACK), tls.port()), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_OK, result.status);
        assertEquals(Collections.singletonList("usb:\0"), tls.services);
        // The check that the port is closed may still connect once, but it never signs on.
        assertEquals("no key on the fixed port", Collections.emptyList(), plain.authTypes);
        assertEquals("no command on the fixed port", Collections.emptyList(), plain.services);
    }

    /** #1171: a TLS rejection means the pairing is gone; no plain-TCP signing afterwards. */
    @Test(timeout = 30_000)
    public void rejectedTlsKeyFailsTeardownWithoutPlainFallback() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        ScriptedAdbServer tls = start(ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.REJECT, ScriptedAdbServer.Reply.RESTART, service -> { }));
        FixedPortResult result = engine.teardown(plain.port(),
                Collections.singletonList(tls.port()), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NEEDS_REPAIR, result.reason);
        assertEquals(0, plain.connections);
    }

    /** No reachable TLS port (Wifi-ADB off or stale ports): the documented plain fallback. */
    @Test(timeout = 30_000)
    public void unreachableTlsPortsFallBackToPlainTeardown() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        plain.closeAfterService = true;
        FixedPortResult result = engine.teardown(plain.port(),
                Collections.singletonList(freePort(LOOPBACK)), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_OK, result.status);
        assertEquals(Collections.singletonList("usb:\0"), plain.services);
    }

    @Test(timeout = 30_000)
    public void droppedConnectionDuringTeardownIsNormal() throws Exception {
        keys.create();
        ScriptedAdbServer plain = start(ScriptedAdbServer.plain(LOOPBACK, freePort(LOOPBACK),
                ScriptedAdbServer.Auth.ACCEPT, key.publicKey, ScriptedAdbServer.Reply.DROP));
        plain.closeAfterService = true;
        assertEquals(FixedPortResult.Status.TEARDOWN_OK,
                engine.teardown(plain.port(), null).status);
    }

    @Test(timeout = 30_000)
    public void closedPortNeedsNoTeardown() throws Exception {
        keys.create();
        assertEquals(FixedPortResult.Status.TEARDOWN_OK,
                engine.teardown(freePort(LOOPBACK), null).status);
    }

    /** Loopback refuses, but a LAN timeout proves nothing: the port may still be open there. */
    @Test(timeout = 30_000)
    public void unclearAddressFailsTeardownWithoutAKey() throws Exception {
        FixedPortResult result = unclearLan.teardown(freePort(LOOPBACK), "127.0.0.2");
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NOT_REACHABLE, result.reason);
        assertTrue(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void unclearAddressFailsTheClosingCheck() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        plain.closeAfterService = true;
        FixedPortResult result = unclearLan.teardown(plain.port(), "127.0.0.2");
        assertEquals(Collections.singletonList("usb:\0"), plain.services);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NOT_REACHABLE, result.reason);
        assertTrue(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void revokedKeyFailsTeardownWithoutRetries() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.REJECT);
        FixedPortResult result = engine.teardown(plain.port(), "127.0.0.2");
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.NEEDS_REPAIR, result.reason);
        assertTrue(result.portMayBeOpen());
        assertEquals(1, plain.connections);
        assertEquals(Collections.singletonList(2), plain.authTypes);
    }

    @Test(timeout = 30_000)
    public void portThatStaysOpenFailsTeardown() throws Exception {
        keys.create();
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        FixedPortResult result = engine.teardown(plain.port(), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, result.status);
        assertEquals(FixedPortResult.Reason.STILL_OPEN, result.reason);
        assertTrue(result.portMayBeOpen());
    }

    @Test(timeout = 30_000)
    public void teardownWithoutAKeyFailsOnlyWhileThePortIsOpen() throws Exception {
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        FixedPortResult open = engine.teardown(plain.port(), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, open.status);
        assertEquals(FixedPortResult.Reason.NEEDS_REPAIR, open.reason);
        assertTrue(plain.authTypes.isEmpty());
        plain.close();
        assertEquals(FixedPortResult.Status.TEARDOWN_OK,
                engine.teardown(plain.port(), null).status);
    }

    @Test(timeout = 30_000)
    public void recheckWithoutAKeyOnlyProbes_andSkipsWhileAKeyExists() throws Exception {
        ScriptedAdbServer plain = startPlain(LOOPBACK, freePort(LOOPBACK), ScriptedAdbServer.Auth.ACCEPT);
        FixedPortResult open = engine.recheckWithoutKey(plain.port(), null);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED, open.status);
        assertTrue("no AUTH, no service", plain.authTypes.isEmpty() && plain.services.isEmpty());
        plain.close();
        assertEquals(FixedPortResult.Status.TEARDOWN_OK,
                engine.recheckWithoutKey(plain.port(), null).status);
        assertEquals(FixedPortResult.Status.TEARDOWN_FAILED,
                unclearLan.recheckWithoutKey(freePort(LOOPBACK), "127.0.0.2").status);

        keys.create();
        assertNull("a key exists: the re-check leaves it to the teardown",
                engine.recheckWithoutKey(freePort(LOOPBACK), null));

        keys.stored = null;
        keys.loadFailure = new java.security.GeneralSecurityException("keystore unreadable");
        assertNull("unreadable is not absent: no probe",
                engine.recheckWithoutKey(freePort(LOOPBACK), null));
        assertEquals("teardown keeps treating it as no key (as before)",
                FixedPortResult.Status.TEARDOWN_OK,
                engine.teardown(freePort(LOOPBACK), null).status);
    }

    // ------------------------------------------------------------ helpers

    private ScriptedAdbServer start(ScriptedAdbServer server) {
        servers.add(server);
        return server;
    }

    private ScriptedAdbServer startPlain(InetAddress bind, int port, ScriptedAdbServer.Auth auth) {
        try {
            return start(ScriptedAdbServer.plain(bind, port, auth, key.publicKey,
                    ScriptedAdbServer.Reply.RESTART));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void close(ScriptedAdbServer server) {
        try {
            server.close();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A port nothing listens on right now. */
    private static final java.util.concurrent.atomic.AtomicInteger NEXT_PORT =
            new java.util.concurrent.atomic.AtomicInteger(20_000);

    /**
     * A free port below the default ephemeral ranges (#1199): once closed, nothing that binds
     * port 0 can take it, and a probe to it cannot connect to itself, so a closed port stays
     * refused. A few tries only, so an address this host cannot bind fails fast with its own
     * error instead of using up the range for the other tests.
     */
    private static int freePort(InetAddress bind) throws IOException {
        IOException last = new IOException("no free port below the ephemeral range");
        for (int tries = 0; tries < 50; tries++) {
            int port = NEXT_PORT.getAndIncrement();
            if (port >= 32_000) break;
            try (ServerSocket probe = new ServerSocket(port, 1, bind)) {
                return port;
            } catch (IOException taken) {
                last = taken;
            }
        }
        throw last;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static InetAddress address(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
