package de.hohnepeople.keepadb.selfpair;

import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.function.BooleanSupplier;

/**
 * The hard-crippled ADB client of the fixed TCP port (#1069). It can open exactly two adbd
 * services, {@code tcpip:<port>} and {@code usb:}, through {@link Service}, whose only instances
 * come from its two factories. There is no way to build any other service string, and this
 * client never reads more than adbd's short status line.
 *
 * <p>Two transports: TLS over Wifi-ADB's port with the paired key (as {@link AdbGrantClient}),
 * and classic plain-TCP ADB with {@code A_AUTH} token signing on the fixed port. Plain TCP does not
 * authenticate the peer, so a local app that holds the port first could relay adbd's token and
 * use the signature (#1171). The plain path is therefore only the teardown fallback for when no
 * TLS port is reachable (Wifi-ADB off); verifying a freshly opened port never signs anything
 * ({@link #verifyChallenge}). If adbd rejects the signature the client gives up: it never offers
 * its public key ({@code AUTH RSAPUBLICKEY}), because that raises Android's "Allow USB debugging?"
 * dialog on every attempt.
 *
 * <p>Both services restart adbd, which drops every connection, this one included. Once the
 * service request is out, a dropped or silent connection therefore counts as sent; the caller
 * verifies the effect on the port.
 */
class FixedPortClient {
    static final int A_AUTH = 0x48545541;
    static final int AUTH_TOKEN = 1;
    static final int AUTH_SIGNATURE = 2;
    /** ADB's token length; any other token is not signed. */
    static final int TOKEN_SIZE = 20;
    /** DER prefix of DigestInfo for SHA-1 (RFC 8017, section 9.2, note 1). */
    private static final byte[] SHA1_DIGEST_INFO = Bytes.hex("3021300906052b0e03021a05000414");
    private static final int LOCAL_ID = 1;
    private static final int MAX_STATUS_PACKETS = 8;
    private static final int MAX_STATUS_BYTES = 1024;

    /** One of the two services this client can open. */
    static final class Service {
        static final Service USB = new Service("usb:");

        final String name;

        private Service(String name) {
            this.name = name;
        }

        static Service tcpip(int port) {
            return new Service("tcpip:" + FixedPortEngine.requireValidPort(port));
        }
    }

    /** What a bare TCP connect to a port shows. */
    enum Probe {
        OPEN,
        /** A confirmed ECONNREFUSED: the only proof that the port is closed. */
        REFUSED,
        /** Timeout or another transport error: the port may still be open. */
        UNKNOWN
    }

    /** adbd did not accept the key: the pairing is gone and needs to be renewed. */
    static final class UnauthorizedException extends IOException {
        UnauthorizedException(String message) {
            super(message);
        }
    }

    /** adbd answered the service with an error instead of restarting. */
    static final class RefusedException extends IOException {
        RefusedException(String message) {
            super(message);
        }
    }

    private final TlsChannel.Factory tls;
    private final int connectTimeoutMs;
    private final int operationTimeoutMs;

    FixedPortClient(TlsChannel.Factory tls, int connectTimeoutMs, int operationTimeoutMs) {
        this.tls = tls;
        this.connectTimeoutMs = connectTimeoutMs;
        this.operationTimeoutMs = operationTimeoutMs;
    }

    /** The caller withdrew its go-ahead after authentication; nothing was sent. */
    static final class NotAllowedException extends IOException {
        NotAllowedException() {
            super("go-ahead withdrawn before the service request");
        }
    }

    /** Opens {@code service} through Wifi-ADB's TLS port with the paired key. */
    void sendOverTls(InetAddress host, int tlsPort, AdbIdentity identity, Service service)
            throws IOException {
        sendOverTls(host, tlsPort, identity, service, () -> true);
    }

    /**
     * As above; {@code allowed} is asked once more after the handshake and authentication, which
     * can take seconds, immediately before the service request is written (#1069 review). A
     * withdrawn go-ahead closes the connection without sending it.
     */
    void sendOverTls(InetAddress host, int tlsPort, AdbIdentity identity, Service service,
            BooleanSupplier allowed) throws IOException {
        try (Socket socket = connect(host, tlsPort);
                Deadline deadline = Deadline.closeAfter(socket, operationTimeoutMs)) {
            AdbGrantClient.write(socket.getOutputStream(), AdbGrantClient.A_CNXN,
                    AdbGrantClient.A_VERSION, AdbGrantClient.MAX_DATA,
                    AdbGrantClient.nulTerminated("host::"));
            if (AdbGrantClient.read(socket.getInputStream()).command != AdbGrantClient.A_STLS) {
                throw new IOException("adbd did not offer TLS");
            }
            AdbGrantClient.write(socket.getOutputStream(), AdbGrantClient.A_STLS,
                    AdbGrantClient.A_STLS_VERSION, 0, new byte[0]);
            TlsChannel channel;
            try {
                // Any failure in here comes before our Certificate, CertificateVerify and
                // Finished went out, so the peer has not judged our key yet: not a rejection.
                channel = tls.handshake(socket, identity);
            } catch (GeneralSecurityException e) {
                throw new IOException("TLS handshake failed: " + e, e);
            }
            try (TlsChannel open = channel) {
                AdbGrantClient.Message reply;
                try {
                    reply = AdbGrantClient.read(open.input());
                } catch (IOException e) {
                    // adbd checks the client key after our Finished and then alerts or closes.
                    throw rejectedAfterHandshake(e, deadline.expired())
                            ? new UnauthorizedException("adbd ended the connection: " + e) : e;
                }
                if (reply.command != AdbGrantClient.A_CNXN) {
                    // #1161: TLS already accepted our client certificate; a non-CNXN frame is a
                    // protocol mismatch, not a key rejection.
                    throw new IOException("adbd did not accept the connection");
                }
                if (!allowed.getAsBoolean()) {
                    throw new NotAllowedException();
                }
                openService(open.input(), open.output(), service);
            }
        }
    }

    /**
     * Opens {@code service} through a classic plain-TCP ADB port with token signing. Only the
     * teardown fallback without a reachable TLS port uses this (#1171): the peer is not
     * authenticated, so whoever holds the port could relay the signature to adbd.
     */
    void sendPlain(InetAddress host, int port, AdbIdentity identity, Service service)
            throws IOException {
        try (Socket socket = connect(host, port);
                Deadline deadline = Deadline.closeAfter(socket, operationTimeoutMs)) {
            authenticatePlain(socket.getInputStream(), socket.getOutputStream(), identity);
            openService(socket.getInputStream(), socket.getOutputStream(), service);
        }
    }

    /**
     * #1171: checks that the port answers {@code CNXN} with an adbd-style {@code A_AUTH} token and
     * disconnects without answering it. It takes no key, so it can never sign a token for a
     * foreign listener; a peer that skips authentication is not accepted either.
     */
    void verifyChallenge(InetAddress host, int port) throws IOException {
        try (Socket socket = connect(host, port);
                Deadline deadline = Deadline.closeAfter(socket, operationTimeoutMs)) {
            AdbGrantClient.write(socket.getOutputStream(), AdbGrantClient.A_CNXN,
                    AdbGrantClient.A_VERSION, AdbGrantClient.MAX_DATA,
                    AdbGrantClient.nulTerminated("host::"));
            AdbGrantClient.Message reply = AdbGrantClient.read(socket.getInputStream());
            if (reply.command != A_AUTH || reply.arg0 != AUTH_TOKEN
                    || reply.data.length != TOKEN_SIZE) {
                throw new IOException("no adbd token challenge on the port");
            }
        }
    }

    /** A bare TCP connect; sends nothing. */
    Probe probe(InetAddress host, int port) {
        try (Socket socket = connect(host, port)) {
            return Probe.OPEN;
        } catch (IOException e) {
            return classifyConnectFailure(e);
        }
    }

    /**
     * REFUSED only for a confirmed ECONNREFUSED. Android wraps other errors such as ENETUNREACH or
     * EACCES in a ConnectException too, so the errno decides; without one (plain JVM) only the
     * JDK's "Connection refused" wording counts.
     */
    static Probe classifyConnectFailure(IOException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ErrnoException) {
                return ((ErrnoException) cause).errno == OsConstants.ECONNREFUSED
                        ? Probe.REFUSED : Probe.UNKNOWN;
            }
        }
        String message = e.getMessage();
        return e instanceof ConnectException && message != null
                && message.contains("Connection refused") ? Probe.REFUSED : Probe.UNKNOWN;
    }

    /**
     * Whether a failure after our final handshake flight is the peer's answer to our key (a TLS
     * alert, an orderly close or a reset) rather than our own timeout or deadline.
     */
    static boolean rejectedAfterHandshake(IOException e, boolean deadlineExpired) {
        return !deadlineExpired
                && !(e instanceof InterruptedIOException)
                && !(e instanceof AdbGrantClient.OversizedException)
                && !(e instanceof AdbGrantClient.ProtocolException);
    }

    private Socket connect(InetAddress host, int port) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(operationTimeoutMs);
            socket.setTcpNoDelay(true);
            return socket;
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    private static void authenticatePlain(InputStream in, OutputStream out, AdbIdentity identity)
            throws IOException {
        AdbGrantClient.write(out, AdbGrantClient.A_CNXN, AdbGrantClient.A_VERSION,
                AdbGrantClient.MAX_DATA, AdbGrantClient.nulTerminated("host::"));
        AdbGrantClient.Message reply = AdbGrantClient.read(in);
        // #1171: a CNXN without AUTH proves nothing about the peer, so it is not accepted.
        if (reply.command != A_AUTH || reply.arg0 != AUTH_TOKEN) {
            throw new IOException("not a plain ADB port");
        }
        byte[] signature;
        try {
            signature = authSignature(identity.privateKey, reply.data);
        } catch (GeneralSecurityException e) {
            throw new UnauthorizedException("cannot sign the token: " + e);
        }
        AdbGrantClient.write(out, A_AUTH, AUTH_SIGNATURE, 0, signature);
        reply = AdbGrantClient.read(in);
        if (reply.command == AdbGrantClient.A_CNXN) {
            return;
        }
        if (reply.command == A_AUTH) {
            // A new token means the key was rejected. Never answer with the public key.
            throw new UnauthorizedException("adbd rejected the key");
        }
        throw new IOException("unexpected reply to the token signature");
    }

    /**
     * The {@code A_AUTH} signature: PKCS#1 v1.5 over {@code DigestInfo(SHA-1) || token} with no
     * further hashing, which is OpenSSL's {@code RSA_sign(NID_sha1, token)} that adbd verifies.
     */
    static byte[] authSignature(PrivateKey key, byte[] token) throws GeneralSecurityException {
        if (token.length != TOKEN_SIZE) {
            throw new GeneralSecurityException("unexpected token length " + token.length);
        }
        Signature signer = Signature.getInstance("NONEwithRSA");
        signer.initSign(key);
        signer.update(Bytes.concat(SHA1_DIGEST_INFO, token));
        return signer.sign();
    }

    static void openService(InputStream in, OutputStream out, Service service)
            throws IOException {
        AdbGrantClient.write(out, AdbGrantClient.A_OPEN, LOCAL_ID, 0,
                AdbGrantClient.nulTerminated(service.name));
        AdbGrantClient.Message message;
        try {
            message = AdbGrantClient.read(in, MAX_STATUS_BYTES);
        } catch (AdbGrantClient.OversizedException e) {
            throw new RefusedException("oversized reply to " + service.name);
        } catch (IOException e) {
            return; // adbd restarts for both services and may drop the connection at once
        }
        if (message.command == AdbGrantClient.A_CLSE) {
            throw new RefusedException("adbd refused " + service.name);
        }
        if (message.command != AdbGrantClient.A_OKAY) {
            // #1161: the service open request already went out on the wire; treat an unexpected
            // reply conservatively like a dropped connection so FixedPortEngine verifies the port.
            return;
        }
        ByteArrayOutputStream status = new ByteArrayOutputStream();
        try {
            for (int packets = 0; packets < MAX_STATUS_PACKETS; packets++) {
                message = AdbGrantClient.read(in, MAX_STATUS_BYTES - status.size());
                if (message.command != AdbGrantClient.A_WRTE) {
                    break;
                }
                status.write(message.data, 0, message.data.length);
                AdbGrantClient.write(out, AdbGrantClient.A_OKAY, LOCAL_ID, message.arg0,
                        new byte[0]);
            }
        } catch (AdbGrantClient.OversizedException e) {
            throw new RefusedException("status of " + service.name + " too long");
        } catch (IOException e) {
            // The restart dropped the connection: expected.
        }
        String text = new String(status.toByteArray(), StandardCharsets.UTF_8).trim();
        if (!text.isEmpty() && !text.startsWith("restarting")) {
            throw new RefusedException("adbd answered " + service.name + ": " + text);
        }
    }
}
