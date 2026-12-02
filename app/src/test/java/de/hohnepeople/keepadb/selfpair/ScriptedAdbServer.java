package de.hohnepeople.keepadb.selfpair;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * A fake adbd for the fixed-port tests (#1069). In plain mode it runs classic ADB with
 * {@code A_AUTH} and checks the token signature with the expected public key; in TLS mode it
 * sends {@code STLS} and then speaks ADB over the pass-through "TLS" of the tests. It accepts
 * connections until closed and records what the client did.
 */
final class ScriptedAdbServer implements AutoCloseable {
    static final int A_CNXN = 0x4e584e43;
    static final int A_STLS = 0x534c5453;
    static final int A_AUTH = 0x48545541;
    static final int A_OPEN = 0x4e45504f;
    static final int A_OKAY = 0x59414b4f;
    static final int A_WRTE = 0x45545257;
    static final int A_CLSE = 0x45534c43;
    /** "TLS" that passes bytes through, so the ADB framing behind STLS can be scripted. */
    static final TlsChannel.Factory PASS_THROUGH = (socket, identity) -> new TlsChannel() {
        @Override
        public InputStream input() {
            try {
                return socket.getInputStream();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public OutputStream output() {
            try {
                return socket.getOutputStream();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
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
    private static final byte[] SHA1_DIGEST_INFO = Bytes.hex("3021300906052b0e03021a05000414");

    /**
     * How the server answers the client's key. In TLS mode GARBAGE sends a malformed ServerHello
     * after STLS and SILENT sends nothing, both before the client's key is ever presented.
     */
    enum Auth { ACCEPT, REJECT, GARBAGE, SILENT }

    /** How the server answers a service request. */
    enum Reply {
        /** OKAY, the "restarting" status line, then the connection drops like a restarting adbd. */
        RESTART,
        /** OKAY, an error line, CLSE. */
        ERROR,
        /** CLSE without OKAY. */
        REFUSE,
        /** The connection drops right after the request. */
        DROP,
        /** OKAY, then a status packet far over the client's budget. */
        OVERSIZED
    }

    private final ServerSocket listener;
    private final boolean tls;
    private final Auth auth;
    private final RSAPublicKey key;
    private final Reply reply;
    private final Consumer<String> onService;
    final List<String> services = new CopyOnWriteArrayList<>();
    /** The AUTH types the client sent, in order. */
    final List<Integer> authTypes = new CopyOnWriteArrayList<>();
    final List<Boolean> signatureValid = new CopyOnWriteArrayList<>();
    volatile int connections;
    /** Stop listening once a service was handled, like adbd leaving TCP mode. */
    volatile boolean closeAfterService;

    ScriptedAdbServer(InetAddress bind, int port, boolean tls, Auth auth, RSAPublicKey key,
            Reply reply, Consumer<String> onService) throws IOException {
        this.listener = new ServerSocket();
        this.listener.setReuseAddress(true);
        this.listener.bind(new InetSocketAddress(bind, port), 8);
        this.tls = tls;
        this.auth = auth;
        this.key = key;
        this.reply = reply;
        this.onService = onService;
        TestThreads.EXECUTOR.execute(this::serve);
    }

    static ScriptedAdbServer plain(InetAddress bind, int port, Auth auth, RSAPublicKey key,
            Reply reply) throws IOException {
        return new ScriptedAdbServer(bind, port, false, auth, key, reply, service -> { });
    }

    static ScriptedAdbServer tls(InetAddress bind, Auth auth, Reply reply,
            Consumer<String> onService) throws IOException {
        return new ScriptedAdbServer(bind, 0, true, auth, null, reply, onService);
    }

    int port() {
        return listener.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        listener.close();
    }

    private void serve() {
        while (!listener.isClosed()) {
            try (Socket peer = listener.accept()) {
                connections++;
                peer.setSoTimeout(5_000);
                session(peer.getInputStream(), peer.getOutputStream());
            } catch (IOException e) {
                // Client hung up, or the listener was closed.
            }
        }
    }

    private void session(InputStream in, OutputStream out) throws IOException {
        if (read(in).command != A_CNXN) {
            return;
        }
        if (tls) {
            write(out, A_STLS, 0x01000000, 0, new byte[0]);
            if (read(in).command != A_STLS) {
                return;
            }
            if (auth == Auth.REJECT) {
                return; // adbd ends the connection for an unknown key
            }
            if (auth == Auth.GARBAGE || auth == Auth.SILENT) {
                if (auth == Auth.GARBAGE) {
                    // A handshake record holding a ServerHello with an empty body.
                    out.write(new byte[] {0x16, 0x03, 0x03, 0x00, 0x04, 0x02, 0x00, 0x00, 0x00});
                    out.flush();
                }
                while (in.read() >= 0) {
                    // wait for the client to give up
                }
                return;
            }
        } else if (!authenticate(in, out)) {
            return;
        }
        write(out, A_CNXN, 0x01000000, 4096, Bytes.ascii("device::\0"));
        Message open = read(in);
        if (open.command != A_OPEN) {
            return;
        }
        String service = new String(open.data, StandardCharsets.UTF_8);
        services.add(service);
        switch (reply) {
            case RESTART:
                write(out, A_OKAY, 7, open.arg0, new byte[0]);
                write(out, A_WRTE, 7, open.arg0, Bytes.ascii("restarting in TCP mode\n"));
                break;
            case ERROR:
                write(out, A_OKAY, 7, open.arg0, new byte[0]);
                write(out, A_WRTE, 7, open.arg0, Bytes.ascii("invalid port\n"));
                write(out, A_CLSE, 7, open.arg0, new byte[0]);
                break;
            case REFUSE:
                write(out, A_CLSE, 0, open.arg0, new byte[0]);
                break;
            case DROP:
                break;
            case OVERSIZED:
                write(out, A_OKAY, 7, open.arg0, new byte[0]);
                write(out, A_WRTE, 7, open.arg0, new byte[16 * 1024]);
                break;
        }
        onService.accept(service);
        if (closeAfterService) {
            listener.close();
        }
    }

    /** One token, one answer; a rejected key gets a fresh token, as adbd does. */
    private boolean authenticate(InputStream in, OutputStream out) throws IOException {
        byte[] token = new byte[20];
        new SecureRandom().nextBytes(token);
        write(out, A_AUTH, 1, 0, token);
        while (true) {
            Message answer;
            try {
                answer = read(in);
            } catch (IOException e) {
                return false;
            }
            if (answer.command != A_AUTH) {
                return false;
            }
            authTypes.add(answer.arg0);
            if (answer.arg0 != 2) {
                return false;
            }
            boolean valid = verify(token, answer.data);
            signatureValid.add(valid);
            if (valid && auth == Auth.ACCEPT) {
                return true;
            }
            new SecureRandom().nextBytes(token);
            write(out, A_AUTH, 1, 0, token);
        }
    }

    /** What adbd's RSA_verify(NID_sha1) checks: PKCS#1 v1.5 over DigestInfo(SHA-1) || token. */
    private boolean verify(byte[] token, byte[] signature) {
        try {
            Signature verifier = Signature.getInstance("NONEwithRSA");
            verifier.initVerify(key);
            verifier.update(Bytes.concat(SHA1_DIGEST_INFO, token));
            return verifier.verify(signature);
        } catch (Exception e) {
            return false;
        }
    }

    static void write(OutputStream out, int command, int arg0, int arg1, byte[] data)
            throws IOException {
        int checksum = 0;
        for (byte b : data) {
            checksum += b & 0xff;
        }
        ByteBuffer buffer = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(command).putInt(arg0).putInt(arg1).putInt(data.length).putInt(checksum)
                .putInt(~command).put(data);
        out.write(buffer.array());
        out.flush();
    }

    static Message read(InputStream in) throws IOException {
        ByteBuffer header = ByteBuffer.wrap(Bytes.readFully(in, 24))
                .order(ByteOrder.LITTLE_ENDIAN);
        int command = header.getInt();
        int arg0 = header.getInt();
        header.getInt();
        int length = header.getInt();
        header.getInt();
        if (header.getInt() != ~command || length < 0 || length > 64 * 1024) {
            throw new IOException("malformed adb message");
        }
        return new Message(command, arg0, Bytes.readFully(in, length));
    }

    static final class Message {
        final int command;
        final int arg0;
        final byte[] data;

        Message(int command, int arg0, byte[] data) {
            this.command = command;
            this.arg0 = arg0;
            this.data = data;
        }
    }
}
