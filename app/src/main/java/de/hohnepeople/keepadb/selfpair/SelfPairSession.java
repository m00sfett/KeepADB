package de.hohnepeople.keepadb.selfpair;

import android.net.nsd.NsdManager;
import android.util.Log;

import java.io.IOException;
import java.net.ConnectException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One attempt to let the app grant itself {@code WRITE_SECURE_SETTINGS} through the device's own
 * Wireless debugging (#962). This is the only door into the package: it finds the device's ADB
 * services, pairs with the code the user read off Android's pairing dialog, and runs the one
 * grant command.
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
        CANCELLED
    }

    /** The outcome of {@link #run}. */
    public static final class Result {
        /** {@code null} if the command ran and printed nothing. */
        public final Failure failure;
        /** Fingerprint of the key as Android lists it under paired devices; {@code null} if not paired. */
        public final String fingerprint;

        public Result(Failure failure, String fingerprint) {
            this.failure = failure;
            this.fingerprint = fingerprint;
        }
    }

    /** Called on an arbitrary thread whenever the pairing dialog appears or disappears. */
    public interface Listener {
        void onPairingDialogChanged(boolean visible);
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
    private static final String KEY_NAME = "KeepADB";
    /** How the fixed-port key is listed under Android's paired devices (#1069). */
    public static final String FIXED_PORT_KEY_NAME = "KeepADB-fixed-port";
    private static final long CONNECT_PORT_WAIT_MS = 3_000;
    private static final int GRANT_ATTEMPTS = 3;
    private static final long GRANT_RETRY_PAUSE_MS = 500;
    /** Pairing services tried in one attempt at most; each try may take up to 20 s. */
    static final int MAX_PAIR_CANDIDATES = 4;

    private final String packageName;
    private final LocalAdbDiscovery pairing;
    private final LocalAdbDiscovery connect;
    private final Object connectChanged = new Object();
    private final Cancellation cancellation = new Cancellation();
    private volatile String pairedFingerprint;

    public SelfPairSession(NsdManager nsd, String packageName, Listener listener) {
        this.packageName = packageName;
        this.pairing = new LocalAdbDiscovery(nsd, LocalAdbDiscovery.PAIRING,
                () -> listener.onPairingDialogChanged(pairingDialogVisible()));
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
        if (!isCode(code)) {
            return new Result(Failure.WRONG_CODE, null);
        }
        List<Integer> pairPorts = pairing.candidatePorts();
        if (pairPorts.isEmpty()) {
            return new Result(Failure.NO_PAIRING_DIALOG, null);
        }
        AdbIdentity identity;
        String fingerprint;
        try {
            identity = AdbIdentity.create();
            fingerprint = identity.fingerprint();
        } catch (GeneralSecurityException e) {
            Log.w(TAG, "cannot create a key", e);
            return new Result(Failure.PAIRING_FAILED, null);
        }
        Failure pairFailure = pair(pairPorts, code, identity);
        if (pairFailure != null) {
            return new Result(pairFailure, null);
        }
        pairedFingerprint = fingerprint;
        if (onPaired != null && !onPaired.onPaired(fingerprint)) {
            return new Result(Failure.CANCELLED, fingerprint);
        }
        if (cancellation.isCancelled()) {
            return new Result(Failure.CANCELLED, fingerprint);
        }
        return new Result(grant(identity, optional), fingerprint);
    }

    /**
     * Pairs the persistent fixed-port key (#1069) with {@code code}: creates a new key in the
     * Android Keystore, replacing an earlier one, and pairs it exactly like {@link #run} pairs its
     * ephemeral key, but sends no command at all. A failed pairing deletes the new key again, so
     * a key exists only while it is paired. Blocks; call it off the main thread.
     */
    public Result pairFixedPortKey(String code) {
        return pairFixedPortKey(code, new AndroidFixedPortKeyStore());
    }

    Result pairFixedPortKey(String code, FixedPortKeyStore keys) {
        if (!isCode(code)) {
            return new Result(Failure.WRONG_CODE, null);
        }
        List<Integer> pairPorts = pairing.candidatePorts();
        if (pairPorts.isEmpty()) {
            return new Result(Failure.NO_PAIRING_DIALOG, null);
        }
        Result result = pairPersistentKey(pairPorts, keys,
                identity -> port -> new AdbPairingClient(Tls13Channel.FACTORY)
                        .pair(port, code, identity, FIXED_PORT_KEY_NAME, cancellation),
                cancellation::isCancelled);
        if (result.failure == null) {
            pairedFingerprint = result.fingerprint;
        }
        return result;
    }

    /**
     * Creates the persistent key and pairs it. Every exit that does not end paired deletes the
     * key again, unchecked exceptions included (#1069 review), so a key exists only while it is
     * paired. The caller runs one attempt at a time. Package-private for tests.
     */
    static Result pairPersistentKey(List<Integer> pairPorts, FixedPortKeyStore keys,
            Function<AdbIdentity, PairAttempt> attemptFor, BooleanSupplier isCancelled) {
        boolean paired = false;
        try {
            AdbIdentity identity;
            String fingerprint;
            try {
                identity = keys.create();
                fingerprint = identity.fingerprint();
            } catch (GeneralSecurityException e) {
                Log.w(TAG, "cannot create the fixed-port key", e);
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

    private static void deleteQuietly(FixedPortKeyStore keys) {
        try {
            keys.delete();
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.w(TAG, "cannot delete the unpaired fixed-port key", e);
        }
    }

    private Failure pair(List<Integer> candidates, String code, AdbIdentity identity) {
        return pairFirst(candidates,
                port -> new AdbPairingClient(Tls13Channel.FACTORY)
                        .pair(port, code, identity, KEY_NAME, cancellation),
                cancellation::isCancelled);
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
        if (cancellation.isCancelled()) {
            return Failure.CANCELLED;
        }
        List<Integer> candidates = awaitConnectPorts();
        if (cancellation.isCancelled()) {
            return Failure.CANCELLED;
        }
        if (candidates.isEmpty()) {
            Log.w(TAG, "no ADB connect service found");
            return Failure.NO_ADB_SERVICE;
        }
        Failure failure = Failure.NO_ADB_SERVICE;
        for (int port : candidates) {
            for (int attempt = 1; attempt <= GRANT_ATTEMPTS; attempt++) {
                if (cancellation.isCancelled()) {
                    return cancelledGrant();
                }
                try {
                    String output = new AdbGrantClient(Tls13Channel.FACTORY)
                            .grant(port, identity, packageName, optional, cancellation);
                    if (output.isEmpty()) {
                        return null;
                    }
                    // Peer text stays out of the log's detail; its length says enough.
                    Log.w(TAG, "grant printed " + output.length() + " characters");
                    return Failure.GRANT_REFUSED;
                } catch (IOException | GeneralSecurityException e) {
                    if (cancellation.isCancelled()) {
                        return cancelledGrant();
                    }
                    if (e instanceof ConnectException) {
                        Log.w(TAG, "grant connect refused on port " + port);
                        break;
                    }
                    // adbd drops a new connection while it still tears down the previous one,
                    // and it may drop this one after the command already ran.
                    Log.w(TAG, "grant attempt " + attempt + " failed: " + e);
                    failure = Failure.GRANT_UNCONFIRMED;
                    cancellation.pause(GRANT_RETRY_PAUSE_MS);
                }
            }
        }
        return cancellation.isCancelled() ? cancelledGrant() : failure;
    }

    /** A cancel during the grant: once the command may have gone out, its outcome is open. */
    private Failure cancelledGrant() {
        return cancellation.commandStarted() ? Failure.GRANT_UNCONFIRMED : Failure.CANCELLED;
    }

    private List<Integer> awaitConnectPorts() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CONNECT_PORT_WAIT_MS);
        synchronized (connectChanged) {
            while (connect.candidatePorts().isEmpty() && !cancellation.isCancelled()) {
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (left <= 0) {
                    break;
                }
                connectChanged.wait(left);
            }
        }
        if (cancellation.isCancelled()) {
            return Collections.emptyList();
        }
        List<Integer> found = connect.candidatePorts();
        // Android 11 never reports a connect service that was announced before the discovery
        // started; then look for adbd on loopback directly.
        return found.isEmpty() ? LoopbackAdbScan.find(cancellation::isCancelled) : found;
    }
}
