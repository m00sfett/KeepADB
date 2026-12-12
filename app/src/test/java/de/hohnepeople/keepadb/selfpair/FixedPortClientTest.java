package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;

/** #1069: the hard-crippled fixed-port client and its classic ADB token signature. */
public class FixedPortClientTest {
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();
    private static AdbIdentity key;
    private final FixedPortClient client =
            new FixedPortClient(ScriptedAdbServer.PASS_THROUGH, 2_000, 5_000);

    @BeforeClass
    public static void createKey() throws Exception {
        key = AdbIdentity.create();
    }

    @Test
    public void onlyTcpipAndUsbCanBeBuilt() throws Exception {
        assertEquals("tcpip:5555", FixedPortClient.Service.tcpip(5555).name);
        assertEquals("usb:", FixedPortClient.Service.USB.name);
        for (Constructor<?> constructor
                : FixedPortClient.Service.class.getDeclaredConstructors()) {
            assertTrue(Modifier.isPrivate(constructor.getModifiers()));
        }
        for (Method method : FixedPortClient.Service.class.getDeclaredMethods()) {
            if (!method.isSynthetic()) {
                assertEquals("tcpip", method.getName());
                assertArrayEquals(new Class<?>[] {int.class}, method.getParameterTypes());
            }
        }
        for (Field field : FixedPortClient.Service.class.getDeclaredFields()) {
            assertTrue(field.getName(), Modifier.isFinal(field.getModifiers()));
        }
    }

    @Test
    public void tcpipRejectsPortsOutsideTheAllowedRange() {
        for (int port : new int[] {-1, 0, 80, 1023, 65536, Integer.MAX_VALUE}) {
            try {
                FixedPortClient.Service.tcpip(port);
                fail("accepted port " + port);
            } catch (IllegalArgumentException expected) {
                // fine
            }
        }
    }

    /** No shell path in the source: neither a "shell" service nor a second way to build one. */
    @Test
    public void sourceHasNoShellAndNoOtherServiceString() throws Exception {
        String source = read("app/src/main/java/de/hohnepeople/keepadb/selfpair/"
                + "FixedPortClient.java");
        assertFalse(source.toLowerCase(java.util.Locale.ROOT).contains("shell"));
        assertEquals(2, count(source, "new Service("));
        assertEquals(1, count(source, "A_OPEN"));
    }

    @Test
    public void authSignatureIsPkcs1OverSha1DigestInfoAndToken() throws Exception {
        byte[] token = new byte[FixedPortClient.TOKEN_SIZE];
        new SecureRandom().nextBytes(token);
        byte[] signature = FixedPortClient.authSignature(key.privateKey, token);
        // Undo the RSA operation with the public key and check the encoded message byte by byte.
        byte[] em = toFixed(new BigInteger(1, signature).modPow(
                key.publicKey.getPublicExponent(), key.publicKey.getModulus()), 256);
        byte[] payload = concat(Bytes.hex("3021300906052b0e03021a05000414"), token);
        int padding = em.length - 3 - payload.length;
        assertEquals(0x00, em[0]);
        assertEquals(0x01, em[1]);
        for (int i = 2; i < 2 + padding; i++) {
            assertEquals((byte) 0xff, em[i]);
        }
        assertEquals(0x00, em[2 + padding]);
        assertArrayEquals(payload, Arrays.copyOfRange(em, 3 + padding, em.length));
    }

    @Test(expected = GeneralSecurityException.class)
    public void authSignatureRefusesOtherTokenLengths() throws Exception {
        FixedPortClient.authSignature(key.privateKey, new byte[21]);
    }

    @Test(timeout = 20_000)
    public void plainLoginSignsTheTokenAndOpensTheService() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.plain(LOOPBACK, 0,
                ScriptedAdbServer.Auth.ACCEPT, key.publicKey, ScriptedAdbServer.Reply.RESTART)) {
            client.sendPlain(LOOPBACK, adbd.port(), key, FixedPortClient.Service.USB);
            awaitService(adbd);
            assertEquals(Collections.singletonList("usb:\0"), adbd.services);
            assertEquals(Collections.singletonList(2), adbd.authTypes);
            assertEquals(Collections.singletonList(true), adbd.signatureValid);
        }
    }

    @Test(timeout = 20_000)
    public void rejectedKeyIsUnauthorizedAndThePublicKeyIsNeverOffered() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.plain(LOOPBACK, 0,
                ScriptedAdbServer.Auth.REJECT, key.publicKey, ScriptedAdbServer.Reply.RESTART)) {
            try {
                client.sendPlain(LOOPBACK, adbd.port(), key, FixedPortClient.Service.USB);
                fail("expected unauthorized");
            } catch (FixedPortClient.UnauthorizedException expected) {
                // fine
            }
            Thread.sleep(200);
            assertEquals(Collections.singletonList(2), adbd.authTypes);
            assertTrue(adbd.services.isEmpty());
        }
    }

    /** #1171: the activation check sees adbd's token challenge but never answers it. */
    @Test(timeout = 20_000)
    public void verifyChallengeNeverSignsTheToken() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.plain(LOOPBACK, 0,
                ScriptedAdbServer.Auth.ACCEPT, key.publicKey, ScriptedAdbServer.Reply.RESTART)) {
            client.verifyChallenge(LOOPBACK, adbd.port());
            Thread.sleep(200);
            assertEquals(1, adbd.connections);
            assertTrue(adbd.authTypes.isEmpty());
            assertTrue(adbd.services.isEmpty());
        }
    }

    /** #1171: CNXN without AUTH is neither a verified port nor a plain login. */
    @Test(timeout = 20_000)
    public void peerWithoutAuthenticationIsNotAccepted() throws Exception {
        try (ScriptedAdbServer peer = ScriptedAdbServer.plain(LOOPBACK, 0,
                ScriptedAdbServer.Auth.NONE, key.publicKey, ScriptedAdbServer.Reply.RESTART)) {
            try {
                client.verifyChallenge(LOOPBACK, peer.port());
                fail("expected no verification");
            } catch (IOException expected) {
                // fine
            }
            try {
                client.sendPlain(LOOPBACK, peer.port(), key, FixedPortClient.Service.USB);
                fail("expected no login");
            } catch (IOException expected) {
                // fine
            }
            assertTrue(peer.services.isEmpty());
        }
    }

    @Test(timeout = 20_000)
    public void tlsPathOpensTheService() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.ACCEPT, ScriptedAdbServer.Reply.RESTART, s -> { })) {
            client.sendOverTls(LOOPBACK, adbd.port(), key, FixedPortClient.Service.tcpip(5555));
            awaitService(adbd);
            assertEquals(Collections.singletonList("tcpip:5555\0"), adbd.services);
        }
    }

    @Test(timeout = 20_000, expected = FixedPortClient.UnauthorizedException.class)
    public void tlsHandshakeEndedByAdbdMeansUnauthorized() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.REJECT, ScriptedAdbServer.Reply.RESTART, s -> { })) {
            client.sendOverTls(LOOPBACK, adbd.port(), key, FixedPortClient.Service.tcpip(5555));
        }
    }

    @Test(timeout = 20_000)
    public void droppedConnectionAfterTheRequestCountsAsSent() throws Exception {
        try (ScriptedAdbServer adbd = ScriptedAdbServer.plain(LOOPBACK, 0,
                ScriptedAdbServer.Auth.ACCEPT, key.publicKey, ScriptedAdbServer.Reply.DROP)) {
            client.sendPlain(LOOPBACK, adbd.port(), key, FixedPortClient.Service.USB);
        }
    }

    @Test(timeout = 20_000)
    public void closeWithoutOkayAndErrorLinesAreRefusals() throws Exception {
        for (ScriptedAdbServer.Reply reply : new ScriptedAdbServer.Reply[] {
                ScriptedAdbServer.Reply.REFUSE, ScriptedAdbServer.Reply.ERROR}) {
            try (ScriptedAdbServer adbd = ScriptedAdbServer.plain(LOOPBACK, 0,
                    ScriptedAdbServer.Auth.ACCEPT, key.publicKey, reply)) {
                client.sendPlain(LOOPBACK, adbd.port(), key, FixedPortClient.Service.USB);
                fail("expected a refusal for " + reply);
            } catch (FixedPortClient.RefusedException expected) {
                // fine
            }
        }
    }

    @Test(expected = FixedPortClient.RefusedException.class)
    public void oversizedStatusIsRefusedWithoutReadingItsBody() throws Exception {
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        ScriptedAdbServer.write(reply, ScriptedAdbServer.A_OKAY, 7, 1, new byte[0]);
        writeHeader(reply, ScriptedAdbServer.A_WRTE, 16 * 1024);
        FixedPortClient.openService(headersOnly(reply.toByteArray()),
                OutputStream.nullOutputStream(), FixedPortClient.Service.USB);
    }

    @Test(expected = FixedPortClient.RefusedException.class)
    public void twoStatusPacketsOverTheBudgetAreRefused() throws Exception {
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        ScriptedAdbServer.write(reply, ScriptedAdbServer.A_OKAY, 7, 1, new byte[0]);
        ScriptedAdbServer.write(reply, ScriptedAdbServer.A_WRTE, 7, 1, new byte[600]);
        writeHeader(reply, ScriptedAdbServer.A_WRTE, 600); // 1200 bytes > 1024 in total
        FixedPortClient.openService(headersOnly(reply.toByteArray()),
                OutputStream.nullOutputStream(), FixedPortClient.Service.USB);
    }

    /** An ADB header announcing {@code length} bytes, without the body. */
    private static void writeHeader(ByteArrayOutputStream out, int command, int length) {
        java.nio.ByteBuffer header = java.nio.ByteBuffer.allocate(24)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN);
        header.putInt(command).putInt(7).putInt(1).putInt(length).putInt(0).putInt(~command);
        out.write(header.array(), 0, 24);
    }

    /** Supplies {@code bytes} and fails the test on any read beyond them. */
    private static InputStream headersOnly(byte[] bytes) {
        return new InputStream() {
            private int position;

            @Override
            public int read() {
                if (position >= bytes.length) {
                    throw new AssertionError("read past the last header: body was read");
                }
                return bytes[position++] & 0xff;
            }
        };
    }

    /** A stalled TLS port is a transport problem, not a rejected key. */
    @Test(timeout = 20_000)
    public void stalledTlsPortIsNotUnauthorized() throws Exception {
        FixedPortClient quick = new FixedPortClient(ScriptedAdbServer.PASS_THROUGH, 1_000, 300);
        try (ServerSocket silent = new ServerSocket(0, 1, LOOPBACK)) {
            quick.sendOverTls(LOOPBACK, silent.getLocalPort(), key,
                    FixedPortClient.Service.tcpip(5555));
            fail("expected a timeout");
        } catch (FixedPortClient.UnauthorizedException e) {
            fail("a timeout is not a rejection");
        } catch (IOException expected) {
            // fine
        }
    }

    @Test
    public void onlyPeerAnswersAfterTheHandshakeCountAsRejection() {
        assertTrue(FixedPortClient.rejectedAfterHandshake(new EOFException("closed"), false));
        assertTrue(FixedPortClient.rejectedAfterHandshake(
                new IOException("TLS alert 42 from peer"), false));
        assertTrue(FixedPortClient.rejectedAfterHandshake(
                new SocketException("Connection reset"), false));
        assertFalse(FixedPortClient.rejectedAfterHandshake(new SocketTimeoutException(), false));
        assertFalse(FixedPortClient.rejectedAfterHandshake(
                new SocketException("Socket closed"), true));
    }

    @Test(timeout = 20_000)
    public void malformedServerHelloIsNotUnauthorized() throws Exception {
        assertTransportFailure(Tls13Channel.FACTORY, ScriptedAdbServer.Auth.GARBAGE);
    }

    @Test(timeout = 20_000)
    public void handshakeTimeoutIsNotUnauthorized() throws Exception {
        assertTransportFailure(Tls13Channel.FACTORY, ScriptedAdbServer.Auth.SILENT);
    }

    @Test(timeout = 20_000)
    public void localSigningFailureIsNotUnauthorized() throws Exception {
        assertTransportFailure((socket, identity) -> {
            throw new java.security.SignatureException("Keystore refused to sign");
        }, ScriptedAdbServer.Auth.ACCEPT);
    }

    @Test(timeout = 20_000, expected = FixedPortClient.UnauthorizedException.class)
    public void peerAlertAfterTheClientFinishedIsUnauthorized() throws Exception {
        TlsChannel.Factory alerting = (socket, identity) -> new TlsChannel() {
            @Override
            public InputStream input() {
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("TLS alert 42 from peer");
                    }
                };
            }

            @Override
            public OutputStream output() {
                return OutputStream.nullOutputStream();
            }

            @Override
            public byte[] exportKeyingMaterial(String label, int length) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void close() throws IOException {
                socket.close();
            }
        };
        try (ScriptedAdbServer adbd = ScriptedAdbServer.tls(LOOPBACK,
                ScriptedAdbServer.Auth.SILENT, ScriptedAdbServer.Reply.RESTART, s -> { })) {
            new FixedPortClient(alerting, 1_000, 5_000).sendOverTls(LOOPBACK, adbd.port(), key,
                    FixedPortClient.Service.tcpip(5555));
        }
    }

    /** After STLS the client fails, but not with UnauthorizedException. */
    private static void assertTransportFailure(TlsChannel.Factory factory,
            ScriptedAdbServer.Auth auth) throws Exception {
        FixedPortClient quick = new FixedPortClient(factory, 1_000, 500);
        try (ScriptedAdbServer adbd = ScriptedAdbServer.tls(LOOPBACK, auth,
                ScriptedAdbServer.Reply.RESTART, s -> { })) {
            quick.sendOverTls(LOOPBACK, adbd.port(), key, FixedPortClient.Service.tcpip(5555));
            fail("expected a failure");
        } catch (FixedPortClient.UnauthorizedException e) {
            fail("not a rejection of the key: " + e);
        } catch (IOException expected) {
            // fine
        }
    }

    @Test(timeout = 20_000)
    public void probeTellsOpenFromRefused() throws Exception {
        try (ServerSocket open = new ServerSocket(0, 1, LOOPBACK)) {
            assertEquals(FixedPortClient.Probe.OPEN, client.probe(LOOPBACK, open.getLocalPort()));
        }
        int closed;
        try (ServerSocket gone = new ServerSocket(0, 1, LOOPBACK)) {
            closed = gone.getLocalPort();
        }
        assertEquals(FixedPortClient.Probe.REFUSED, client.probe(LOOPBACK, closed));
    }

    @Test
    public void rejectedAfterHandshake_excludesProtocolAndOversizedErrors() {
        assertFalse("malformed ADB header is a protocol error, not key rejection (#1161)",
                FixedPortClient.rejectedAfterHandshake(
                        new AdbGrantClient.ProtocolException("malformed"), false));
        assertFalse("oversized payload is a protocol error, not key rejection (#1161)",
                FixedPortClient.rejectedAfterHandshake(
                        new AdbGrantClient.OversizedException(999999), false));
        assertTrue("EOF after handshake is still key rejection",
                FixedPortClient.rejectedAfterHandshake(new EOFException("closed"), false));
        assertTrue("TLS alert after handshake is still key rejection",
                FixedPortClient.rejectedAfterHandshake(new IOException("TLS alert 46 from peer"), false));
        assertTrue("TCP reset after handshake is still key rejection",
                FixedPortClient.rejectedAfterHandshake(new SocketException("reset"), false));
        assertFalse("timeout is not key rejection",
                FixedPortClient.rejectedAfterHandshake(new SocketTimeoutException("timeout"), false));
    }

    @Test
    public void openService_unexpectedPostOpenReplyReturnsConservatively() throws Exception {
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        AdbGrantClient.write(reply, AdbGrantClient.A_CNXN, 0, 0, new byte[0]);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        // A_OPEN goes out; an unexpected non-CLSE reply must return without throwing so
        // FixedPortEngine.activate() proceeds to awaitActive() instead of clearing portMayBeOpen (#1161).
        FixedPortClient.openService(new java.io.ByteArrayInputStream(reply.toByteArray()),
                out, FixedPortClient.Service.tcpip(5555));
        assertTrue("A_OPEN must have been written", out.size() > 0);
    }

    private static void awaitService(ScriptedAdbServer adbd) throws InterruptedException {
        for (int i = 0; i < 100 && adbd.services.isEmpty(); i++) {
            Thread.sleep(20);
        }
    }

    private static int count(String text, String needle) {
        int count = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            count++;
        }
        return count;
    }

    private static byte[] toFixed(BigInteger value, int length) {
        byte[] big = value.toByteArray();
        byte[] out = new byte[length];
        int copy = Math.min(big.length, length);
        System.arraycopy(big, big.length - copy, out, length - copy, copy);
        return out;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static String read(String relativePath) throws Exception {
        Path directory = Paths.get("").toAbsolutePath();
        while (directory != null && !Files.exists(directory.resolve("settings.gradle"))) {
            directory = directory.getParent();
        }
        return new String(Files.readAllBytes(directory.resolve(relativePath)),
                StandardCharsets.UTF_8);
    }
}
