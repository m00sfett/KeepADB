package de.hohnepeople.keepadb.selfpair;

import android.net.nsd.NsdManager;
import android.util.Log;

import java.io.IOException;
import java.net.ConnectException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One attempt to let the app grant itself {@code WRITE_SECURE_SETTINGS} through the device's own
 * Wireless debugging (#962). This is the only door into the package: it finds the device's ADB
 * services, pairs with the code the user read off Android's pairing dialog, and runs the one
 * grant command. For a reset it runs the fixed commands that take the access back (#1268), with a
 * freshly paired key or with the one the user chose to keep.
 *
 * <p>It decides nothing about the outcome. Whether the permission is there, and what happens to
 * Wireless debugging afterwards, is the caller's business and has to be checked by the caller
 * after every {@link #run}, however it ended: {@code adbd} may execute the command and drop the
 * connection before saying so.
 */
public final class SelfPairSession {
    /** Why an attempt did not complete. */
    public enum Failure {
        /** The pairing dialog is not open (any more). */
        NO_PAIRING_DIALOG,
        /** Android reported a busy resolver for an announced pairing window. */
        DISCOVERY_BUSY,
        /** The code is not the one the dialog shows. */
        WRONG_CODE,
        /** Pairing failed for another reason. */
        PAIRING_FAILED,
        /** Paired, but no ADB service was found to run the command. */
        NO_ADB_SERVICE,
        /** Paired, but the command's connection failed; it may still have run. */
        GRANT_UNCONFIRMED,
        /** The command ran and printed an error. */
        GRANT_REFUSED,
        /**
         * Cancelled before the grant command was started; a cancel after that point ends the
         * attempt as {@link #GRANT_UNCONFIRMED}. The caller checks the permission as always.
         */
        CANCELLED,
        /** There is no kept key, or the device no longer accepts it (#1268). */
        KEY_REFUSED
    }

    /** The outcome of {@link #run}. */
    public static final class Result {
        /** {@code null} if the command ran and printed nothing. */
        public final Failure failure;
        /** Fingerprint of the key as Android lists it under paired devices; {@code null} if not paired. */
        public final String fingerprint;
        /** Whether the key stays on this device for a later reset (#1268). */
        public final boolean keyKept;

        public Result(Failure failure, String fingerprint) {
            this(failure, fingerprint, false);
        }

        public Result(Failure failure, String fingerprint, boolean keyKept) {
            this.failure = failure;
            this.fingerprint = fingerprint;
            this.keyKept = keyKept;
        }
    }

    /** Called on an arbitrary thread whenever the pairing dialog appears or disappears. */
    public interface Listener {
        void onPairingDialogChanged(boolean visible);
        default void onDiscoveryBusy() {}
    }

    /**
     * Called on the thread of {@link #run} the moment the key is registered with the device,
     * before the grant command can be sent. Whatever the caller needs in place before a grant
     * may happen belongs here, and it can still call the grant off.
     */
    public interface PairedListener {
        /** Returns whether the grant may go ahead; {@code false} ends the attempt as cancelled. */
        boolean onPaired(String fingerprint);
    }

    private static final String TAG = "KeepADBSelfPair";
    /** How a key used for one run only is listed under Android's paired devices. */
    public static final String KEY_NAME = "KeepADB";
    /** How the fixed-port key is listed under Android's paired devices (#1069). */
    public static final String FIXED_PORT_KEY_NAME = "KeepADB-fixed-port";
    /** How the key kept for a reset is listed there (#1268). */
    public static final String RESET_KEY_NAME = "KeepADB-reset";
    private static final long CONNECT_PORT_WAIT_MS = 3_000;
    /** Wireless debugging may only just have been switched on for a reset with the kept key. */
    private static final long CONNECT_PORT_WAIT_AFTER_SWITCH_MS = 10_000;
    private static final int GRANT_ATTEMPTS = 3;
    private static final long GRANT_RETRY_PAUSE_MS = 500;
    /** Pairing services tried in one attempt at most; each try may take up to 20 s. */
    static final int MAX_PAIR_CANDIDATES = 4;

    private final String packageName;
    /** The Android user the app runs in; its grants are its own (#1292). */
    private final int userId;
    private final LocalAdbDiscovery pairing;
    private final LocalAdbDiscovery connect;
    private final Object connectChanged = new Object();
    private final Cancellation cancellation = new Cancellation();
    private volatile String pairedFingerprint;

    public SelfPairSession(NsdManager nsd, String packageName, int userId, Listener listener) {
        this.packageName = packageName;
        this.userId = userId;
        this.pairing = new LocalAdbDiscovery(nsd, LocalAdbDiscovery.PAIRING,
                () -> reportDialog(listener));
        this.connect = new LocalAdbDiscovery(nsd, LocalAdbDiscovery.CONNECT, () -> {
            synchronized (connectChanged) {
                connectChanged.notifyAll();
            }
        });
    }

    /** Starts looking for the device's own ADB services. */
    public void start() {
        pairing.start();
        connect.start();
    }

    /** Stops looking; safe to call more than once. */
    public void stop() {
        pairing.stop();
        connect.stop();
    }

    /**
     * Cancels an ongoing attempt and closes its connection (#1038); returns at once. A grant
     * command that has not been started will not be sent; one already started may still take
     * effect.
     */
    public void cancel() {
        cancellation.cancel();
        synchronized (connectChanged) {
            connectChanged.notifyAll();
        }
    }

    /** Fingerprint of the key if pairing succeeded, even if grant failed or was cancelled. */
    public String pairedFingerprint() {
        return pairedFingerprint;
    }

    private void reportDialog(Listener listener) {
        if (pairing.discoveryBusy()) listener.onDiscoveryBusy();
        else listener.onPairingDialogChanged(pairingDialogVisible());
    }

    public boolean pairingDialogVisible() {
        return !pairing.candidatePorts().isEmpty();
    }

    /** Six ASCII digits, as Android's pairing dialog shows them. */
    public static boolean isCode(String text) {
        return text != null && text.matches("[0-9]{6}");
    }

    /**
     * Pairs with {@code code}, tells {@code onPaired} (may be null), and runs the grant. Blocks;
     * call it off the main thread. One call at a time.
     */
    public Result run(String code, PairedListener onPaired) throws InterruptedException {
        return run(code, Collections.emptySet(), onPaired);
    }

    /**
     * As {@link #run(String, PairedListener)}; after a successful grant it also sends the fixed
     * commands for {@code optional} (#1123). They never change the result.
     */
    public Result run(String code, Set<OptionalGrant> optional, PairedListener onPaired)
            throws InterruptedException {
        return run(code, optional, false, onPaired);
    }

    /**
     * As {@link #run(String, Set, PairedListener)}; with {@code keepKey} the key is created in the
     * Android Keystore, replacing an earlier kept one, and stays there if the grant went through
     * (#1268). Any other end deletes it: a kept key without a grant would have no use.
     */
    public Result run(String code, Set<OptionalGrant> optional, boolean keepKey,
            PairedListener onPaired) throws InterruptedException {
        return run(code, optional, keepKey ? resetKeys() : null, onPaired);
    }

    private Result run(String code, Set<OptionalGrant> optional, AdbKeyStore keep,
            PairedListener onPaired) throws InterruptedException {
        AdbIdentity[] identity = new AdbIdentity[1];
        Result paired = pair(code, keep, identity);
        if (paired.failure != null) {
            return paired;
        }
        boolean kept = false;
        try {
            Failure failure = onPaired != null && !onPaired.onPaired(paired.fingerprint)
                    || cancellation.isCancelled()
                    ? Failure.CANCELLED : grant(identity[0], optional);
            kept = keep != null && failure == null;
            return new Result(failure, paired.fingerprint, kept);
        } finally {
            if (keep != null && !kept) {
                deleteQuietly(keep);
            }
        }
    }

    /**
     * Takes {@code items} back over ADB with the kept key (#1268). As with {@link #run} the caller
     * checks the outcome itself. Blocks; call it off the main thread.
     */
    public Result revokeWithKeptKey(Set<RevokeItem> items, BooleanSupplier maySwitchOff)
            throws InterruptedException {
        AdbIdentity identity;
        try {
            identity = resetKeys().load();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot read the kept key", e);
            return new Result(Failure.KEY_REFUSED, null);
        }
        if (identity == null) {
            return new Result(Failure.KEY_REFUSED, null);
        }
        return new Result(revoke(identity, items, CONNECT_PORT_WAIT_AFTER_SWITCH_MS, maySwitchOff), null);
    }

    /**
     * As {@link #revokeWithKeptKey}, but pairs a key for this one connection with {@code code}
     * first; it is discarded afterwards.
     */
    public Result revokeAfterPairing(String code, Set<RevokeItem> items, BooleanSupplier maySwitchOff)
            throws InterruptedException {
        AdbIdentity[] identity = new AdbIdentity[1];
        Result paired = pair(code, null, identity);
        return paired.failure != null ? paired : new Result(
                revoke(identity[0], items, CONNECT_PORT_WAIT_MS, maySwitchOff), paired.fingerprint);
    }

    /** Fingerprint of the kept key as Android lists it, or {@code null} if there is none. */
    public static String keptKeyFingerprint() throws GeneralSecurityException {
        AdbIdentity identity = resetKeys().load();
        return identity == null ? null : identity.fingerprint();
    }

    /** Removes the kept key from the Android Keystore; does nothing if there is none. */
    public static void deleteKeptKey() throws GeneralSecurityException {
        resetKeys().delete();
    }

    private static AdbKeyStore resetKeys() {
        return new AndroidAdbKeyStore(AndroidAdbKeyStore.RESET);
    }

    /**
     * Pairs a new key with {@code code}: in memory only, or in {@code keep} if that is given. On
     * success {@code identity} holds the key.
     */
    private Result pair(String code, AdbKeyStore keep, AdbIdentity[] identity) {
        if (!isCode(code)) {
            return new Result(Failure.WRONG_CODE, null);
        }
        List<Integer> pairPorts = pairing.candidatePorts();
        if (pairPorts.isEmpty()) {
            return new Result(pairing.discoveryBusy() ? Failure.DISCOVERY_BUSY
                    : Failure.NO_PAIRING_DIALOG, null);
        }
        Result result;
        if (keep != null) {
            result = pairPersistentKey(pairPorts, keep, key -> {
                identity[0] = key;
                return attempt(code, key, RESET_KEY_NAME);
            }, cancellation::isCancelled);
        } else {
            String fingerprint;
            try {
                identity[0] = AdbIdentity.create();
                fingerprint = identity[0].fingerprint();
            } catch (GeneralSecurityException e) {
                Log.w(TAG, "cannot create a key", e);
                return new Result(Failure.PAIRING_FAILED, null);
            }
            Failure failure = pairFirst(pairPorts, attempt(code, identity[0], KEY_NAME),
                    cancellation::isCancelled);
            result = new Result(failure, failure == null ? fingerprint : null);
        }
        return pairingResult(result);
    }

    private Result pairingResult(Result result) {
        if (result.failure == null) {
            pairedFingerprint = result.fingerprint;
        } else if (result.failure == Failure.NO_PAIRING_DIALOG && pairing.hasBlockedWindow()) {
            // All cached ports refused the connection, but another window is still pending.
            return new Result(Failure.DISCOVERY_BUSY, null);
        }
        return result;
    }

    private PairAttempt attempt(String code, AdbIdentity identity, String name) {
        return port -> {
            Runnable discardRefused = pairing.onPairingRefusal(port);
            try {
                new AdbPairingClient(Tls13Channel.FACTORY)
                        .pair(port, code, identity, name, cancellation);
            } catch (ConnectException e) {
                discardRefused.run();
                throw e;
            }
        };
    }

    /**
     * Pairs the persistent fixed-port key (#1069) with {@code code}: creates a new key in the
     * Android Keystore, replacing an earlier one, and pairs it exactly like {@link #run} pairs its
     * ephemeral key, but sends no command at all. A failed pairing deletes the new key again, so
     * a key exists only while it is paired. Blocks; call it off the main thread.
     */
    public Result pairFixedPortKey(String code) {
        return pairFixedPortKey(code, new AndroidAdbKeyStore(AndroidAdbKeyStore.FIXED_PORT));
    }

    Result pairFixedPortKey(String code, AdbKeyStore keys) {
        if (!isCode(code)) {
            return new Result(Failure.WRONG_CODE, null);
        }
        List<Integer> pairPorts = pairing.candidatePorts();
        if (pairPorts.isEmpty()) {
            return new Result(pairing.discoveryBusy() ? Failure.DISCOVERY_BUSY
                    : Failure.NO_PAIRING_DIALOG, null);
        }
        Result result = pairPersistentKey(pairPorts, keys,
                identity -> attempt(code, identity, FIXED_PORT_KEY_NAME),
                cancellation::isCancelled);
        return pairingResult(result);
    }

    /**
     * Creates the persistent key and pairs it. Every exit that does not end paired deletes the
     * key again, unchecked exceptions included (#1069 review), so a key exists only while it is
     * paired. The caller runs one attempt at a time. Package-private for tests.
     */
    static Result pairPersistentKey(List<Integer> pairPorts, AdbKeyStore keys,
            Function<AdbIdentity, PairAttempt> attemptFor, BooleanSupplier isCancelled) {
        boolean paired = false;
        try {
            AdbIdentity identity;
            String fingerprint;
            try {
                identity = keys.create();
                fingerprint = identity.fingerprint();
            } catch (GeneralSecurityException e) {
                Log.w(TAG, "cannot create the persistent key", e);
                return new Result(Failure.PAIRING_FAILED, null);
            }
            Failure failure = pairFirst(pairPorts, attemptFor.apply(identity), isCancelled);
            if (failure != null) {
                return new Result(failure, null);
            }
            paired = true;
            return new Result(null, fingerprint);
        } finally {
            if (!paired) {
                deleteQuietly(keys);
            }
        }
    }

    private static void deleteQuietly(AdbKeyStore keys) {
        try {
            keys.delete();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot delete the persistent key", e);
        }
    }

    /** One pairing exchange with the service on {@code port}. */
    interface PairAttempt {
        void pair(int port) throws IOException, GeneralSecurityException;
    }

    /**
     * Tries the candidates in order until one pairs (#1039). mDNS may still list a dialog that
     * was closed, and any local app can announce a pairing service of its own, so a candidate
     * that refuses the connection or fails before the code-derived confirmation is sent (TLS
     * or protocol error) only means try the next one; each try is a fresh TLS and SPAKE2
     * exchange. A wrong code ends the attempt at once, and so does any failure after the
     * encrypted PeerInfo went out: from then on the peer can check the code, so every further
     * try could be one more online guess against the dialog. Package-private for tests.
     */
    static Failure pairFirst(List<Integer> candidates, PairAttempt attempt,
            BooleanSupplier isCancelled) {
        Failure failure = Failure.NO_PAIRING_DIALOG;
        int tried = 0;
        for (int port : candidates) {
            if (isCancelled.getAsBoolean()) {
                return Failure.CANCELLED;
            }
            if (tried++ == MAX_PAIR_CANDIDATES) {
                Log.w(TAG, "pairing candidate budget used up");
                break;
            }
            try {
                attempt.pair(port);
                return null;
            } catch (ConnectException e) {
                // A closed dialog; keeps an earlier PAIRING_FAILED.
            } catch (AdbPairingClient.WrongCodeException e) {
                return Failure.WRONG_CODE;
            } catch (AdbPairingClient.ConfirmationSentException e) {
                // The peer has what it needs to check the code; a lost answer may hide a
                // rejection, so another candidate would be another guess (Codex review).
                Log.w(TAG, "pairing failed after the code was submitted: " + e.getCause());
                return isCancelled.getAsBoolean() ? Failure.CANCELLED : Failure.PAIRING_FAILED;
            } catch (IOException | GeneralSecurityException e) {
                Log.w(TAG, "pairing failed on a candidate: " + e);
                failure = Failure.PAIRING_FAILED;
            }
        }
        return isCancelled.getAsBoolean() ? Failure.CANCELLED : failure;
    }

    private Failure grant(AdbIdentity identity, Set<OptionalGrant> optional)
            throws InterruptedException {
        return overAdb(CONNECT_PORT_WAIT_MS, (port, lastAttempt) -> {
            String output = new AdbGrantClient(Tls13Channel.FACTORY)
                    .grant(port, identity, packageName, userId, optional, cancellation);
            if (output.isEmpty()) {
                return null;
            }
            // Peer text stays out of the log's detail; its length says enough.
            Log.w(TAG, "grant printed " + output.length() + " characters");
            return Failure.GRANT_REFUSED;
        });
    }

    private Failure revoke(AdbIdentity identity, Set<RevokeItem> items, long waitMs,
            BooleanSupplier maySwitchOff)
            throws InterruptedException {
        return overAdb(waitMs, (port, lastAttempt) -> {
            try {
                new AdbGrantClient(Tls13Channel.FACTORY)
                        .revoke(port, identity, packageName, userId, items, cancellation, maySwitchOff);
                return null;
            } catch (FixedPortClient.UnauthorizedException e) {
                // A transient disconnect can look like refusal. Exhaust this port's retries
                // first, but do not delay a clear refusal with a new search.
                if (lastAttempt && !cancellation.commandStarted()) return Failure.KEY_REFUSED;
                throw e;
            }
        });
    }

    /** One connection to the ADB service on {@code port}; {@code null} means it did its work. */
    private interface AdbAttempt {
        Failure run(int port, boolean lastAttempt) throws IOException, GeneralSecurityException;
    }

    private Failure overAdb(long waitMs, AdbAttempt adb) throws InterruptedException {
        if (cancellation.isCancelled()) {
            return Failure.CANCELLED;
        }
        cancellation.beginAttempt();
        // Grant and both reset paths need the connect port. Fixed-port pairing does not.
        connect.resolveConnectServices();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(waitMs);
        Set<Integer> tried = new HashSet<>();
        Failure failure = Failure.NO_ADB_SERVICE;
        while (!cancellation.isCancelled()) {
            // A second service may have resolved during the failed handshake.
            boolean finalBatch = failure == Failure.KEY_REFUSED;
            List<Integer> candidates = finalBatch ? connect.candidatePorts()
                    : awaitConnectPorts(deadline, tried);
            if (cancellation.isCancelled()) return cancelledGrant();
            if (!finalBatch && candidates.isEmpty()) {
                // Android 11 may miss an earlier announcement. A stale refusal also
                // leaves us without a usable port. Only fall back once per attempt.
                finalBatch = true;
                candidates = LoopbackAdbScan.find(cancellation::isCancelled);
            }
            for (int port : candidates) {
                if (!tried.add(port)) continue;
                Failure result = tryPort(port, adb);
                if (result == Failure.NO_ADB_SERVICE) continue;
                if (result != Failure.KEY_REFUSED && result != Failure.GRANT_UNCONFIRMED) {
                    return result;
                }
                if (failure != Failure.KEY_REFUSED || cancellation.commandStarted()) {
                    failure = result;
                }
            }
            // Only deferred discovery needs another snapshot. Never extend the
            // original discovery deadline or expand a possibly sent command.
            if (finalBatch || android.os.Build.VERSION.SDK_INT >= 33 || cancellation.commandStarted()
                    || tried.size() >= LocalAdbDiscovery.MAX_SERVICES) break;
        }
        return cancellation.isCancelled() ? cancelledGrant() : failure;
    }

    private Failure tryPort(int port, AdbAttempt adb) throws InterruptedException {
        Failure failure = Failure.NO_ADB_SERVICE;
        for (int attempt = 1; attempt <= GRANT_ATTEMPTS; attempt++) {
            if (cancellation.isCancelled()) {
                return cancelledGrant();
            }
            try {
                return adb.run(port, attempt == GRANT_ATTEMPTS);
            } catch (IOException | GeneralSecurityException e) {
                if (cancellation.isCancelled()) {
                    return cancelledGrant();
                }
                if (e instanceof ConnectException) {
                    Log.w(TAG, "connect refused on port " + port);
                    break;
                }
                // adbd drops a new connection while it still tears down the previous one,
                // and it may drop this one after the command already ran.
                Log.w(TAG, "attempt " + attempt + " failed: " + e);
                failure = Failure.GRANT_UNCONFIRMED;
                cancellation.pause(GRANT_RETRY_PAUSE_MS);
            }
        }
        return failure;
    }

    /** A cancel during the grant: once the command may have gone out, its outcome is open. */
    private Failure cancelledGrant() {
        return cancellation.commandStarted() ? Failure.GRANT_UNCONFIRMED : Failure.CANCELLED;
    }

    private List<Integer> awaitConnectPorts(long deadline, Set<Integer> tried)
            throws InterruptedException {
        synchronized (connectChanged) {
            while (!cancellation.isCancelled()) {
                List<Integer> ports = connect.candidatePorts();
                ports.removeAll(tried);
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (!ports.isEmpty() || left <= 0) return ports;
                connectChanged.wait(left);
            }
        }
        return Collections.emptyList();
    }
}
