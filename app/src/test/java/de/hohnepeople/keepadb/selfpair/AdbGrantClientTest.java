package de.hohnepeople.keepadb.selfpair;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public class AdbGrantClientTest {
    private static final int A_CNXN = 0x4e584e43;
    private static final int A_STLS = 0x534c5453;
    private static final int A_OPEN = 0x4e45504f;
    private static final int A_OKAY = 0x59414b4f;
    private static final int A_WRTE = 0x45545257;
    private static final int A_CLSE = 0x45534c43;

    /** "TLS" that passes bytes through, so the ADB framing can be tested on its own. */
    private static final TlsChannel.Factory PASS_THROUGH = (socket, identity) -> new TlsChannel() {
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
        public void close() {
        }
    };

    @Test
    public void commandIsTheGrantForTheGivenPackage() {
        assertEquals("pm grant --user 0 de.hohnepeople.keepadb.debug "
                + "android.permission.WRITE_SECURE_SETTINGS",
                AdbGrantClient.command("de.hohnepeople.keepadb.debug", 0));
    }

    /** #1292: without {@code --user} they would go to user 0, not to the app's work profile. */
    @Test
    public void everyGrantNamesTheUserTheAppRunsIn() {
        assertEquals("pm grant --user 10 " + PKG + " android.permission.WRITE_SECURE_SETTINGS",
                AdbGrantClient.command(PKG, 10));
        assertEquals(Arrays.asList(
                "pm grant --user 10 " + PKG + " android.permission.ACCESS_COARSE_LOCATION",
                "pm grant --user 10 " + PKG + " android.permission.ACCESS_FINE_LOCATION",
                "pm grant --user 10 " + PKG + " android.permission.ACCESS_BACKGROUND_LOCATION",
                DOZE), AdbGrantClient.optionalCommands(PKG, 10,
                        EnumSet.allOf(OptionalGrant.class)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void aNegativeUserIsRefused() {
        AdbGrantClient.command(PKG, -1);
    }

    @Test(expected = IllegalArgumentException.class)
    public void commandRejectsShellMetacharacters() {
        AdbGrantClient.command("a.b; reboot", 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void commandRejectsNullPackageName() {
        AdbGrantClient.command(null, 0);
    }

    private static final String PKG = "de.hohnepeople.keepadb.debug";
    private static final String COARSE = "pm grant --user 0 " + PKG
            + " android.permission.ACCESS_COARSE_LOCATION";
    private static final String FINE = "pm grant --user 0 " + PKG
            + " android.permission.ACCESS_FINE_LOCATION";
    private static final String BACKGROUND = "pm grant --user 0 " + PKG
            + " android.permission.ACCESS_BACKGROUND_LOCATION";
    private static final String DOZE = "cmd deviceidle whitelist +" + PKG;

    /** #1123: the complete allowlist. Any new command must show up here first. */
    @Test
    public void optionalCommandsAreTheFixedAllowlist() {
        assertEquals(Collections.emptyList(),
                AdbGrantClient.optionalCommands(PKG, 0, EnumSet.noneOf(OptionalGrant.class)));
        assertEquals(Arrays.asList(COARSE, FINE),
                AdbGrantClient.optionalCommands(PKG, 0, EnumSet.of(OptionalGrant.LOCATION)));
        assertEquals(Arrays.asList(DOZE),
                AdbGrantClient.optionalCommands(PKG, 0, EnumSet.of(OptionalGrant.BATTERY)));
        assertEquals(Arrays.asList(COARSE, FINE, BACKGROUND, DOZE),
                AdbGrantClient.optionalCommands(PKG, 0, EnumSet.allOf(OptionalGrant.class)));
    }

    /** #1125: background location alone has no effect, so foreground location comes along. */
    @Test
    public void backgroundLocationAlwaysBringsForegroundLocationFirst() {
        assertEquals(Arrays.asList(COARSE, FINE, BACKGROUND), AdbGrantClient.optionalCommands(
                PKG, 0, EnumSet.of(OptionalGrant.BACKGROUND_LOCATION)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void optionalCommandsRejectShellMetacharacters() {
        AdbGrantClient.optionalCommands("a.b;reboot", 0, EnumSet.of(OptionalGrant.BATTERY));
    }

    @Test(timeout = 30_000)
    public void optionalCommandsRunAfterASuccessfulGrantEachInItsOwnStream() throws Exception {
        List<String> services = runAgainst(-1, "", "", "", "Added: " + PKG + "\n");
        assertEquals(Arrays.asList("shell:" + AdbGrantClient.command(PKG, 0), "shell:" + COARSE,
                "shell:" + FINE, "shell:" + DOZE), services);
    }

    @Test(timeout = 30_000)
    public void noOptionalCommandAfterAGrantThatPrintedAnError() throws Exception {
        List<String> services = runAgainst(-1, "Exception occurred\n");
        assertEquals(Arrays.asList("shell:" + AdbGrantClient.command(PKG, 0)), services);
    }

    /** A dropped connection during the extras must not turn the done grant into a failure. */
    @Test(timeout = 30_000)
    public void aDropDuringTheOptionalCommandsKeepsTheGrantsResult() throws Exception {
        List<String> services = runAgainst(2, "", "", "");
        assertEquals(2, services.size());
    }

    /**
     * #1126 review: a late CLSE of the finished grant stream arrives after the next OPEN. It must
     * be skipped, not taken as the end of the next command, and every acknowledgement must name
     * the right stream on both ends.
     */
    @Test(timeout = 30_000)
    public void aLateFrameOfTheFinishedStreamDoesNotEndTheNextCommand() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<List<String>> seen = CompletableFuture.supplyAsync(() -> {
                List<String> log = new ArrayList<>();
                try (Socket peer = server.accept()) {
                    InputStream in = peer.getInputStream();
                    OutputStream out = peer.getOutputStream();
                    read(in);
                    write(out, A_STLS, 0x01000000, 0, new byte[0]);
                    read(in);
                    write(out, A_CNXN, 0x01000001, 1 << 20, new byte[0]);
                    Frame first = read(in);
                    write(out, A_OKAY, 7, first.arg0, new byte[0]);
                    write(out, A_CLSE, 7, first.arg0, new byte[0]);
                    Frame ack = read(in);
                    log.add("ack1 " + ack.arg0 + "/" + ack.arg1);
                    Frame second = read(in);
                    // The stale duplicate of stream 1's close, then stream 2's real answers.
                    write(out, A_CLSE, 7, first.arg0, new byte[0]);
                    write(out, A_OKAY, 9, second.arg0, new byte[0]);
                    write(out, A_WRTE, 9, second.arg0, "out".getBytes(StandardCharsets.UTF_8));
                    Frame okay = read(in);
                    log.add("okay2 " + okay.command + " " + okay.arg0 + "/" + okay.arg1);
                    write(out, A_CLSE, 9, second.arg0, new byte[0]);
                    Frame ack2 = read(in);
                    log.add("ack2 " + ack2.command + " " + ack2.arg0 + "/" + ack2.arg1);
                    while (in.read() >= 0) {
                        // until the client hangs up
                    }
                } catch (IOException e) {
                    // the client hung up
                }
                return log;
            }, TestThreads.EXECUTOR);
            String output = new AdbGrantClient(PASS_THROUGH).grant(server.getLocalPort(), null,
                    PKG, 0, EnumSet.of(OptionalGrant.BATTERY), new Cancellation());
            assertEquals("", output);
            assertEquals(Arrays.asList("ack1 1/7", "okay2 " + A_OKAY + " 2/9",
                    "ack2 " + A_CLSE + " 2/9"), seen.get(10, TimeUnit.SECONDS));
        }
    }

    /**
     * A frame for a stream the client never opened ends the extras at once, without an answer,
     * and keeps the grant's result. Without the check the client would wait for the next frame
     * until its socket timeout (10 s).
     */
    @Test(timeout = 30_000)
    public void aFrameForAnUnknownStreamEndsTheExtrasAtOnceButKeepsTheGrant() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<Integer> bytesAfterBogusFrame = CompletableFuture.supplyAsync(() -> {
                try (Socket peer = server.accept()) {
                    InputStream in = peer.getInputStream();
                    OutputStream out = peer.getOutputStream();
                    read(in);
                    write(out, A_STLS, 0x01000000, 0, new byte[0]);
                    read(in);
                    write(out, A_CNXN, 0x01000001, 1 << 20, new byte[0]);
                    Frame first = read(in);
                    write(out, A_OKAY, 7, first.arg0, new byte[0]);
                    write(out, A_CLSE, 7, first.arg0, new byte[0]);
                    read(in); // CLSE of stream 1
                    read(in); // OPEN of stream 2
                    write(out, A_OKAY, 9, 42, new byte[0]);
                    int count = 0;
                    while (in.read() >= 0) {
                        count++;
                    }
                    return count;
                } catch (IOException e) {
                    return 0; // reset by the client's close
                }
            }, TestThreads.EXECUTOR);
            long start = System.nanoTime();
            assertEquals("", new AdbGrantClient(PASS_THROUGH).grant(server.getLocalPort(), null,
                    PKG, 0, EnumSet.of(OptionalGrant.BATTERY), new Cancellation()));
            assertTrue("the client waited instead of rejecting the frame",
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 5_000);
            assertEquals("the bogus frame got an answer", Integer.valueOf(0),
                    bytesAfterBogusFrame.get(10, TimeUnit.SECONDS));
        }
    }

    /**
     * Runs a grant with location and battery ticked against a fake adbd that answers the n-th
     * stream with {@code outputs[n]} and hangs up once {@code dropAfter} streams were opened
     * (-1: never). Returns the services the client opened; the grant must return "" or the
     * first output.
     */
    private static List<String> runAgainst(int dropAfter, String... outputs) throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<List<String>> opened = CompletableFuture.supplyAsync(() -> {
                try (Socket peer = server.accept()) {
                    return fakeAdbdStreams(peer, dropAfter, outputs);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            String output = new AdbGrantClient(PASS_THROUGH).grant(server.getLocalPort(), null,
                    PKG, 0, EnumSet.of(OptionalGrant.LOCATION, OptionalGrant.BATTERY),
                    new Cancellation());
            assertEquals(outputs[0].trim(), output);
            return opened.get(10, TimeUnit.SECONDS);
        }
    }

    private static List<String> fakeAdbdStreams(Socket peer, int dropAfter, String... outputs)
            throws IOException {
        InputStream in = peer.getInputStream();
        OutputStream out = peer.getOutputStream();
        assertEquals(A_CNXN, read(in).command);
        write(out, A_STLS, 0x01000000, 0, new byte[0]);
        assertEquals(A_STLS, read(in).command);
        write(out, A_CNXN, 0x01000001, 1 << 20, "device::".getBytes(StandardCharsets.UTF_8));
        List<String> services = new ArrayList<>();
        int remoteId = 7;
        while (true) {
            Frame open;
            try {
                open = read(in);
            } catch (IOException e) {
                return services; // the client hung up
            }
            assertEquals(A_OPEN, open.command);
            String service = new String(open.data, StandardCharsets.UTF_8);
            services.add(service.substring(0, service.length() - 1));
            if (services.size() == dropAfter) {
                return services; // closing the socket drops the connection
            }
            String output = outputs[Math.min(services.size() - 1, outputs.length - 1)];
            write(out, A_OKAY, ++remoteId, open.arg0, new byte[0]);
            if (!output.isEmpty()) {
                write(out, A_WRTE, remoteId, open.arg0, output.getBytes(StandardCharsets.UTF_8));
                Frame okay = read(in);
                assertEquals(A_OKAY, okay.command);
                assertEquals(open.arg0, okay.arg0);
                assertEquals(remoteId, okay.arg1);
            }
            write(out, A_CLSE, remoteId, open.arg0, new byte[0]);
            Frame close = read(in);
            assertEquals(A_CLSE, close.command);
            assertEquals(open.arg0, close.arg0);
            assertEquals(remoteId, close.arg1);
        }
    }

    private static final String REVOKE = "pm revoke --user 10 " + PKG
            + " android.permission.WRITE_SECURE_SETTINGS";
    private static final String DOZE_OFF = "cmd deviceidle whitelist -" + PKG;
    private static final String WIFI_ADB_OFF = "settings put global adb_wifi_enabled 0";

    /** #1268: the complete allowlist of a reset. The switch comes last, it ends the connection. */
    @Test
    public void revokeCommandsAreTheFixedAllowlist() {
        assertEquals(Collections.emptyList(),
                AdbGrantClient.revokeCommands(PKG, 0, EnumSet.noneOf(RevokeItem.class)));
        assertEquals(Arrays.asList(REVOKE, DOZE_OFF, WIFI_ADB_OFF),
                AdbGrantClient.revokeCommands(PKG, 10, EnumSet.allOf(RevokeItem.class)));
    }

    @Test(expected = IllegalArgumentException.class)
    public void revokeCommandsRejectShellMetacharacters() {
        AdbGrantClient.revokeCommands("a.b;reboot", 0, EnumSet.of(RevokeItem.BATTERY));
    }

    @Test(timeout = 30_000)
    public void revokeSendsEachCommandAndIgnoresWhatItPrints() throws Exception {
        assertEquals(Arrays.asList("shell:" + REVOKE, "shell:" + DOZE_OFF,
                "shell:" + WIFI_ADB_OFF), revokeAgainst(-1, "some notice\n", "Removed: x\n", ""));
    }

    /** Switching Wireless debugging off takes the connection with it; that is not a failure. */
    @Test(timeout = 30_000)
    public void aDropAtTheSwitchIsNotAFailureButAnEarlierOneIs() throws Exception {
        assertEquals(3, revokeAgainst(3, "", "", "").size());
        try {
            revokeAgainst(2, "", "", "");
            fail("the battery command never got an answer");
        } catch (IOException expected) {
            // the caller tries again
        }
    }

    @Test(timeout = 30_000)
    public void aRefusedKeyIsReportedAsSuch() throws Exception {
        try (ScriptedAdbServer server = ScriptedAdbServer.tls(
                java.net.InetAddress.getLoopbackAddress(), ScriptedAdbServer.Auth.REJECT,
                ScriptedAdbServer.Reply.DROP, service -> { })) {
            new AdbGrantClient(PASS_THROUGH).revoke(server.port(), null, PKG, 0,
                    EnumSet.allOf(RevokeItem.class), new Cancellation());
            fail("adbd refused the key");
        } catch (FixedPortClient.UnauthorizedException expected) {
            // the caller offers a new pairing
        }
    }

    private static List<String> revokeAgainst(int dropAfter, String... outputs) throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<List<String>> opened = CompletableFuture.supplyAsync(() -> {
                try (Socket peer = server.accept()) {
                    return fakeAdbdStreams(peer, dropAfter, outputs);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            new AdbGrantClient(PASS_THROUGH).revoke(server.getLocalPort(), null, PKG, 10,
                    EnumSet.allOf(RevokeItem.class), new Cancellation());
            return opened.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    public void runsExactlyTheGrantAndReturnsItsOutput() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<String> opened = CompletableFuture.supplyAsync(() -> {
                try (Socket peer = server.accept()) {
                    return fakeAdbd(peer, "Exception occurred while executing 'grant'\n");
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            String output = new AdbGrantClient(PASS_THROUGH)
                    .grant(server.getLocalPort(), null, "de.hohnepeople.keepadb.debug", 0);
            assertEquals("Exception occurred while executing 'grant'", output);
            assertEquals("shell:pm grant --user 0 de.hohnepeople.keepadb.debug "
                    + "android.permission.WRITE_SECURE_SETTINGS\0", opened.get());
        }
    }

    @Test(expected = IOException.class)
    public void refusesAPeerThatDoesNotOfferTls() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture.runAsync(() -> {
                try (Socket peer = server.accept()) {
                    read(peer.getInputStream());
                    write(peer.getOutputStream(), A_CNXN, 0, 0, new byte[0]);
                    peer.getInputStream().read();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            new AdbGrantClient(PASS_THROUGH).grant(server.getLocalPort(), null, "a.b", 0);
        }
    }

    /** Review finding: a peer must not be able to keep the client busy with empty output. */
    @Test(expected = IOException.class)
    public void givesUpOnEndlessEmptyOutput() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture.runAsync(() -> {
                try (Socket peer = server.accept()) {
                    InputStream in = peer.getInputStream();
                    OutputStream out = peer.getOutputStream();
                    read(in);
                    write(out, A_STLS, 0x01000000, 0, new byte[0]);
                    read(in);
                    write(out, A_CNXN, 0x01000001, 1 << 20, new byte[0]);
                    Frame open = read(in);
                    write(out, A_OKAY, 7, open.arg0, new byte[0]);
                    while (true) {
                        write(out, A_WRTE, 7, open.arg0, new byte[0]);
                        read(in);
                    }
                } catch (IOException e) {
                    // expected: the client hangs up
                }
            }, TestThreads.EXECUTOR);
            new AdbGrantClient(PASS_THROUGH).grant(server.getLocalPort(), null, "a.b", 0);
        }
    }

    /**
     * #1038: the peer completes the transport setup and holds back its CNXN; the user cancels;
     * then the CNXN arrives. The grant command must never reach the peer.
     */
    @Test(timeout = 30_000)
    public void aCancelBeforeCnxnKeepsTheCommandFromGoingOut() throws Exception {
        Cancellation cancellation = new Cancellation();
        CountDownLatch transportReady = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<Boolean> sawOpen = CompletableFuture.supplyAsync(() -> {
                try (Socket peer = server.accept()) {
                    InputStream in = peer.getInputStream();
                    OutputStream out = peer.getOutputStream();
                    read(in);
                    write(out, A_STLS, 0x01000000, 0, new byte[0]);
                    read(in);
                    transportReady.countDown();
                    cancelled.await(10, TimeUnit.SECONDS);
                    try {
                        write(out, A_CNXN, 0x01000001, 1 << 20, new byte[0]);
                        return read(in).command == A_OPEN;
                    } catch (IOException e) {
                        return false; // the client hung up
                    }
                } catch (IOException | InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            CompletableFuture<String> grant = CompletableFuture.supplyAsync(() -> {
                try {
                    return new AdbGrantClient(PASS_THROUGH)
                            .grant(server.getLocalPort(), null, "a.b", 0, cancellation);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            assertTrue(transportReady.await(10, TimeUnit.SECONDS));
            cancellation.cancel();
            cancelled.countDown();
            assertFalse("the grant command went out after the cancel",
                    sawOpen.get(10, TimeUnit.SECONDS));
            try {
                grant.get(10, TimeUnit.SECONDS);
                fail("a cancelled grant must not complete");
            } catch (ExecutionException expected) {
                assertTrue(expected.getCause().getCause() instanceof IOException);
            }
        }
    }

    /**
     * Codex review of #1038: a cancel from the main thread must not wait for a write that is
     * stuck, and it must close the connection so the write fails.
     */
    @Test(timeout = 30_000)
    public void aCancelDoesNotWaitForAStuckCommandWrite() throws Exception {
        Cancellation cancellation = new Cancellation();
        CountDownLatch writing = new CountDownLatch(1);
        TlsChannel.Factory stuckOnOpen = (socket, identity) -> new TlsChannel() {
            @Override
            public InputStream input() {
                return passThroughInput(socket);
            }

            @Override
            public OutputStream output() {
                return new OutputStream() {
                    @Override
                    public void write(int b) throws IOException {
                        write(new byte[] {(byte) b}, 0, 1);
                    }

                    @Override
                    public void write(byte[] b, int off, int len) throws IOException {
                        // Stands for a write that blocks until the socket is closed.
                        writing.countDown();
                        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                        while (!socket.isClosed() && System.nanoTime() < until) {
                            Thread.yield();
                        }
                        throw new java.net.SocketException("socket closed");
                    }
                };
            }

            @Override
            public byte[] exportKeyingMaterial(String label, int length) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void close() {
            }
        };
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture.runAsync(() -> {
                try (Socket peer = server.accept()) {
                    InputStream in = peer.getInputStream();
                    OutputStream out = peer.getOutputStream();
                    read(in);
                    write(out, A_STLS, 0x01000000, 0, new byte[0]);
                    read(in);
                    write(out, A_CNXN, 0x01000001, 1 << 20, new byte[0]);
                    while (in.read() >= 0) {
                        // until the client hangs up
                    }
                } catch (IOException e) {
                    // the client hung up
                }
            }, TestThreads.EXECUTOR);
            CompletableFuture<String> grant = CompletableFuture.supplyAsync(() -> {
                try {
                    return new AdbGrantClient(stuckOnOpen)
                            .grant(server.getLocalPort(), null, "a.b", 0, cancellation);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }, TestThreads.EXECUTOR);
            assertTrue(writing.await(10, TimeUnit.SECONDS));
            long start = System.nanoTime();
            cancellation.cancel();
            assertTrue("cancel waited for the stuck write",
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 1_000);
            assertTrue(cancellation.commandStarted());
            try {
                grant.get(5, TimeUnit.SECONDS);
                fail("the stuck write must fail once the socket is closed");
            } catch (ExecutionException expected) {
                assertTrue(expected.getCause().getCause() instanceof IOException);
            }
        }
    }

    private static InputStream passThroughInput(Socket socket) {
        try {
            return socket.getInputStream();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void deadlineClosesTheSocket() throws Exception {
        try (ServerSocket server = new ServerSocket(0);
                Socket socket = new Socket(server.getInetAddress(), server.getLocalPort());
                Deadline deadline = Deadline.closeAfter(socket, 200)) {
            try {
                socket.getInputStream().read();
                org.junit.Assert.fail("read should have been cut off");
            } catch (IOException expected) {
                org.junit.Assert.assertTrue(deadline.expired());
            }
        }
    }

    private static String fakeAdbd(Socket peer, String commandOutput) throws IOException {
        InputStream in = peer.getInputStream();
        OutputStream out = peer.getOutputStream();
        assertEquals(A_CNXN, read(in).command);
        write(out, A_STLS, 0x01000000, 0, new byte[0]);
        assertEquals(A_STLS, read(in).command);
        write(out, A_CNXN, 0x01000001, 1 << 20, "device::".getBytes(StandardCharsets.UTF_8));
        Frame open = read(in);
        assertEquals(A_OPEN, open.command);
        write(out, A_OKAY, 7, open.arg0, new byte[0]);
        write(out, A_WRTE, 7, open.arg0, commandOutput.getBytes(StandardCharsets.UTF_8));
        assertEquals(A_OKAY, read(in).command);
        write(out, A_CLSE, 7, open.arg0, new byte[0]);
        assertEquals(A_CLSE, read(in).command);
        return new String(open.data, StandardCharsets.UTF_8);
    }

    private static void write(OutputStream out, int command, int arg0, int arg1, byte[] data)
            throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(command).putInt(arg0).putInt(arg1).putInt(data.length).putInt(0)
                .putInt(~command).put(data);
        out.write(buffer.array());
        out.flush();
    }

    private static Frame read(InputStream in) throws IOException {
        ByteBuffer header = ByteBuffer.wrap(Bytes.readFully(in, 24))
                .order(ByteOrder.LITTLE_ENDIAN);
        Frame frame = new Frame();
        frame.command = header.getInt();
        frame.arg0 = header.getInt();
        frame.arg1 = header.getInt();
        frame.data = Bytes.readFully(in, header.getInt());
        return frame;
    }

    private static final class Frame {
        int command;
        int arg0;
        int arg1;
        byte[] data;
    }
}
