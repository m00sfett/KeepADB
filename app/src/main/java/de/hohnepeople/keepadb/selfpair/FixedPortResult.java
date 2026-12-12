package de.hohnepeople.keepadb.selfpair;

/**
 * Outcome of switching the fixed TCP port on or off (#1069). A failed activation never turns
 * Wifi-ADB off: the engine only talks to adbd and leaves the TLS server as it was.
 *
 * <p>A result describes one call only. An activation failure says nothing about a port that an
 * earlier call opened, and {@link Reason#NOT_VERIFIED} means the port may be open, so
 * {@link #portMayBeOpen()} is true for it. The caller keeps the fixed-port state and clears it
 * only after a teardown that ends in {@link Status#TEARDOWN_OK}.
 */
public final class FixedPortResult {
    public enum Status {
        /**
         * {@code tcpip:<port>} was sent over TLS to a port that was closed before, and the port
         * then answered with adbd's token challenge (#1171: unsigned, so not proof of the key).
         */
        ACTIVE,
        ACTIVATION_FAILED,
        /** Every address refuses connections to the port, after {@code usb:} or before. */
        TEARDOWN_OK,
        /** The port may stay open until a reboot or a USB reset. */
        TEARDOWN_FAILED
    }

    public enum Reason {
        NONE,
        /** No key, or adbd no longer accepts it (pairing revoked or expired). */
        NEEDS_REPAIR,
        /** No TLS port of Wifi-ADB is known, so there is no channel to send {@code tcpip:}. */
        NO_TLS_PORT,
        /** No address could be reached, or one gave no clear answer whether the port is closed. */
        NOT_REACHABLE,
        /** adbd answered the service with an error. */
        REFUSED,
        /**
         * {@code tcpip:} went out but the port did not answer like adbd in time, or the port was
         * already open before (then nothing was sent, #1171); it may be open.
         */
        NOT_VERIFIED,
        /** {@code usb:} went out but the port still accepts connections. */
        STILL_OPEN,
        /** The caller withdrew its authorization before {@code tcpip:} went out; nothing was sent. */
        NOT_ALLOWED
    }

    public final Status status;
    public final Reason reason;
    public final int port;

    private FixedPortResult(Status status, Reason reason, int port) {
        this.status = status;
        this.reason = reason;
        this.port = port;
    }

    // The factories are public so the app's coordinator (#1069 Phase 2) can be tested with fakes.
    public static FixedPortResult active(int port) {
        return new FixedPortResult(Status.ACTIVE, Reason.NONE, port);
    }

    public static FixedPortResult activationFailed(int port, Reason reason) {
        return new FixedPortResult(Status.ACTIVATION_FAILED, reason, port);
    }

    public static FixedPortResult teardownOk(int port) {
        return new FixedPortResult(Status.TEARDOWN_OK, Reason.NONE, port);
    }

    public static FixedPortResult teardownFailed(int port, Reason reason) {
        return new FixedPortResult(Status.TEARDOWN_FAILED, reason, port);
    }

    /** Whether the unencrypted port can still be open, which calls for a warning. */
    public boolean portMayBeOpen() {
        return status == Status.ACTIVE || status == Status.TEARDOWN_FAILED
                || reason == Reason.NOT_VERIFIED;
    }

    @Override
    public String toString() {
        return status + "(" + reason + ", port " + port + ")";
    }
}
