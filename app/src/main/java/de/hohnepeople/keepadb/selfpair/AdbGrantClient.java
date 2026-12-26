package de.hohnepeople.keepadb.selfpair;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * A deliberately crippled ADB client (#962): it connects to {@code adbd} on this device, runs
 * the hard-coded {@code WRITE_SECURE_SETTINGS} grant for one package, then, only if that printed
 * nothing, the fixed commands of the optional items the user ticked (#1123), and disconnects. For a
 * reset it runs the fixed counterparts that take the ticked items back (#1268). There is no other
 * command path.
 */
final class AdbGrantClient {
    static final int A_CNXN = 0x4e584e43;
    static final int A_STLS = 0x534c5453;
    static final int A_OPEN = 0x4e45504f;
    static final int A_OKAY = 0x59414b4f;
    static final int A_WRTE = 0x45545257;
    static final int A_CLSE = 0x45534c43;
    static final int A_VERSION = 0x01000000;
    static final int A_STLS_VERSION = 0x01000000;
    static final int MAX_DATA = 4096;
    /** Upper bound for a payload we accept; adbd's banner and any error text are far smaller. */
    private static final int MAX_ACCEPTED_PAYLOAD = 256 * 1024;
    private static final int MAX_OUTPUT = 64 * 1024;
    private static final int LOCAL_ID = 1;
    private static final int TIMEOUT_MS = 10_000;
    private static final int OPERATION_TIMEOUT_MS = 20_000;
    /** More output packets than {@code pm grant} could ever need, error text included. */
    private static final int MAX_OUTPUT_PACKETS = 64;

    private static final String WIFI_ADB_OFF = "settings put global adb_wifi_enabled 0";

    private final TlsChannel.Factory tls;

    AdbGrantClient(TlsChannel.Factory tls) {
        this.tls = tls;
    }

    /**
     * The required command. Package names cannot contain shell metacharacters. {@code pm} would act
     * on user 0 without {@code --user}, not on the profile the app runs in (#1292).
     */
    static String command(String packageName, int userId) {
        return grantOf(packageName, userId, "WRITE_SECURE_SETTINGS");
    }

    /**
     * The fixed commands for the ticked optional items, in the order they run (#1123). Foreground
     * location always comes first: background location granted alone has no effect (#1125).
     */
    static List<String> optionalCommands(String packageName, int userId,
            Set<OptionalGrant> grants) {
        checkPackage(packageName);
        List<String> commands = new ArrayList<>();
        if (grants.contains(OptionalGrant.LOCATION)
                || grants.contains(OptionalGrant.BACKGROUND_LOCATION)) {
            commands.add(grantOf(packageName, userId, "ACCESS_COARSE_LOCATION"));
            commands.add(grantOf(packageName, userId, "ACCESS_FINE_LOCATION"));
        }
        if (grants.contains(OptionalGrant.BACKGROUND_LOCATION)) {
            commands.add(grantOf(packageName, userId, "ACCESS_BACKGROUND_LOCATION"));
        }
        if (grants.contains(OptionalGrant.BATTERY)) {
            commands.add("cmd deviceidle whitelist +" + packageName);
        }
        return commands;
    }

    /**
     * The fixed commands that take {@code items} back (#1268), in the order they run. {@code pm}
     * would act on user 0 without {@code --user}; the battery whitelist and the switch are global.
     */
    static List<String> revokeCommands(String packageName, int userId, Set<RevokeItem> items) {
        checkPackage(packageName);
        checkUser(userId);
        List<String> commands = new ArrayList<>();
        if (items.contains(RevokeItem.SYSTEM_PERMISSION)) {
            commands.add("pm revoke --user " + userId + " " + packageName
                    + " android.permission.WRITE_SECURE_SETTINGS");
        }
        if (items.contains(RevokeItem.BATTERY)) {
            commands.add("cmd deviceidle whitelist -" + packageName);
        }
        if (items.contains(RevokeItem.WIFI_ADB_OFF)) {
            commands.add(WIFI_ADB_OFF);
        }
        return commands;
    }

    private static String grantOf(String packageName, int userId, String permission) {
        checkPackage(packageName);
        checkUser(userId);
        return "pm grant --user " + userId + " " + packageName + " android.permission."
                + permission;
    }

    private static void checkUser(int userId) {
        if (userId < 0) {
            throw new IllegalArgumentException("not a user id");
        }
    }

    private static void checkPackage(String packageName) {
        if (packageName == null || !packageName.matches("[A-Za-z0-9_.]+")) {
            throw new IllegalArgumentException("not a package name");
        }
    }

    /**
     * Runs the grant and returns what the command printed; an empty string means {@code pm}
     * reported no error. The caller still has to check the permission itself.
     */
    String grant(int port, AdbIdentity identity, String packageName, int userId)
            throws IOException, GeneralSecurityException {
        return grant(port, identity, packageName, userId, new Cancellation());
    }

    /**
     * As {@link #grant(int, AdbIdentity, String, int)}; a cancel closes the connection, and a cancel
     * before the command is started keeps it from ever being sent (#1038).
     */
    String grant(int port, AdbIdentity identity, String packageName, int userId,
            Cancellation cancellation) throws IOException, GeneralSecurityException {
        return grant(port, identity, packageName, userId, Collections.emptySet(), cancellation);
    }

    /**
     * As {@link #grant(int, AdbIdentity, String, int, Cancellation)}, and after a grant that printed
     * nothing also the commands for {@code optional}. Their output and failures are ignored: the
     * caller reads the real state back, and only the required grant decides the result.
     */
    String grant(int port, AdbIdentity identity, String packageName, int userId,
            Set<OptionalGrant> optional, Cancellation cancellation)
            throws IOException, GeneralSecurityException {
        String command = command(packageName, userId);
        List<String> extra = optionalCommands(packageName, userId, optional);
        return exchange(port, identity, cancellation,
                (in, out) -> runCommands(in, out, command, extra, cancellation));
    }

    /**
     * Runs the commands that take {@code items} back (#1268). What they print is ignored: the caller
     * reads the real state back. Every command may be repeated safely, so a lost connection is
     * reported and the caller can try again.
     *
     * @throws FixedPortClient.UnauthorizedException if adbd refused the key
     */
    void revoke(int port, AdbIdentity identity, String packageName, int userId,
            Set<RevokeItem> items, Cancellation cancellation, BooleanSupplier maySwitchOff)
            throws IOException, GeneralSecurityException {
        List<String> commands = revokeCommands(packageName, userId, items);
        exchange(port, identity, cancellation, (in, out) -> {
            int localId = LOCAL_ID;
            for (String command : commands) {
                // A newer explicit choice can arrive while a previous command runs.
                if (command.equals(WIFI_ADB_OFF) && !maySwitchOff.getAsBoolean()) return "";
                cancellation.startCommand();
                try {
                    runCommand(in, out, localId++, command);
                } catch (IOException e) {
                    if (!command.equals(WIFI_ADB_OFF)) {
                        throw e;
                    }
                    // adbd closes the connection when Wireless debugging goes off.
                }
            }
            return "";
        });
    }

    /** What runs over an accepted connection. */
    private interface Exchange {
        String run(InputStream in, OutputStream out) throws IOException;
    }

    private String exchange(int port, AdbIdentity identity, Cancellation cancellation,
            Exchange exchange) throws IOException, GeneralSecurityException {
        Socket socket = new Socket();
        try {
            cancellation.attach(socket);
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port),
                    TIMEOUT_MS);
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            try (Deadline deadline = Deadline.closeAfter(socket, OPERATION_TIMEOUT_MS)) {
                write(socket.getOutputStream(), A_CNXN, A_VERSION, MAX_DATA,
                        nulTerminated("host::"));
                Message reply = read(socket.getInputStream());
                if (reply.command != A_STLS) {
                    throw new IOException("adbd did not offer TLS");
                }
                write(socket.getOutputStream(), A_STLS, A_STLS_VERSION, 0, new byte[0]);
                try (TlsChannel channel = tls.handshake(socket, identity)) {
                    try {
                        reply = read(channel.input());
                    } catch (IOException e) {
                        // adbd checks the client key after our Finished and then alerts or closes.
                        throw FixedPortClient.rejectedAfterHandshake(e, deadline.expired())
                                ? new FixedPortClient.UnauthorizedException(
                                        "adbd ended the connection: " + e) : e;
                    }
                    if (reply.command != A_CNXN) {
                        throw new IOException("adbd did not accept the connection");
                    }
                    return exchange.run(channel.input(), channel.output());
                }
            }
        } finally {
            cancellation.detach(socket);
            socket.close();
        }
    }

    private static String runCommands(InputStream in, OutputStream out, String command,
            List<String> optional, Cancellation cancellation) throws IOException {
        // The last point where a cancel keeps the command from going out at all.
        cancellation.startCommand();
        String output = runCommand(in, out, LOCAL_ID, command);
        if (!output.isEmpty()) {
            return output;
        }
        int localId = LOCAL_ID;
        for (String next : optional) {
            if (cancellation.isCancelled()) {
                break;
            }
            try {
                runCommand(in, out, ++localId, next);
            } catch (IOException e) {
                // The required grant went through; a lost connection only ends the extras.
                break;
            }
        }
        return output;
    }

    /** One {@code shell:} stream: opens it, collects its output, closes it. */
    private static String runCommand(InputStream in, OutputStream out, int localId,
            String command) throws IOException {
        write(out, A_OPEN, localId, 0, nulTerminated("shell:" + command));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int[] packets = {0};
        Message message = readFor(in, localId, 0, packets);
        if (message.command == A_OKAY) {
            int remoteId = message.arg0;
            while (true) {
                message = readFor(in, localId, remoteId, packets);
                if (message.command == A_WRTE) {
                    if (++packets[0] > MAX_OUTPUT_PACKETS
                            || output.size() + message.data.length > MAX_OUTPUT) {
                        throw new IOException("command output too long");
                    }
                    output.write(message.data, 0, message.data.length);
                    write(out, A_OKAY, localId, message.arg0, new byte[0]);
                } else if (message.command == A_CLSE) {
                    break;
                } else {
                    throw new IOException("unexpected adb message");
                }
            }
        } else if (message.command != A_CLSE) {
            throw new IOException("adbd refused the command stream");
        }
        write(out, A_CLSE, localId, message.arg0, new byte[0]);
        return new String(output.toByteArray(), StandardCharsets.UTF_8).trim();
    }

    /**
     * The next frame of the stream {@code localId} (#1126 review): a late frame of an earlier,
     * already closed stream of this connection is skipped, within the same packet budget; a frame
     * for any other stream, or from another remote end than the one that accepted this stream
     * ({@code remoteId}, 0 before the OKAY), ends the connection.
     */
    private static Message readFor(InputStream in, int localId, int remoteId, int[] packets)
            throws IOException {
        while (true) {
            Message message = read(in);
            if (message.arg1 >= LOCAL_ID && message.arg1 < localId) {
                if (++packets[0] > MAX_OUTPUT_PACKETS) {
                    throw new IOException("too many stale adb messages");
                }
                continue;
            }
            if (message.arg1 != localId
                    || (remoteId != 0 && message.arg0 != remoteId)) {
                throw new IOException("adb message for another stream");
            }
            return message;
        }
    }

    static byte[] nulTerminated(String text) {
        return Bytes.concat(text.getBytes(StandardCharsets.UTF_8), new byte[1]);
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
        return read(in, MAX_ACCEPTED_PAYLOAD);
    }

    /** As {@link #read(InputStream)}, but refuses a payload over {@code maxData} unread. */
    static Message read(InputStream in, int maxData) throws IOException {
        ByteBuffer header = ByteBuffer.wrap(Bytes.readFully(in, 24))
                .order(ByteOrder.LITTLE_ENDIAN);
        int command = header.getInt();
        int arg0 = header.getInt();
        int arg1 = header.getInt();
        int length = header.getInt();
        header.getInt();
        int magic = header.getInt();
        if (magic != ~command || length < 0 || length > MAX_ACCEPTED_PAYLOAD) {
            throw new ProtocolException("malformed adb message");
        }
        if (length > maxData) {
            throw new OversizedException(length);
        }
        return new Message(command, arg0, arg1, Bytes.readFully(in, length));
    }

    /** A frame whose ADB header or magic failed validation (#1161). */
    static final class ProtocolException extends IOException {
        ProtocolException(String message) {
            super(message);
        }
    }

    /** A payload longer than the caller's budget; its body was not read. */
    static final class OversizedException extends IOException {
        OversizedException(int length) {
            super("adb payload of " + length + " bytes over budget");
        }
    }

    static final class Message {
        final int command;
        final int arg0;
        final int arg1;
        final byte[] data;

        Message(int command, int arg0, int arg1, byte[] data) {
            this.command = command;
            this.arg0 = arg0;
            this.arg1 = arg1;
            this.data = data;
        }
    }
}
