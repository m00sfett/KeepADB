package de.hohnepeople.keepadb.selfpair;

import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds this device's own ADB mDNS services of one type (#962) and keeps their ports. Services
 * that other devices on the network announce are ignored: only a service whose resolved address
 * belongs to a local interface counts, and the caller then connects to loopback.
 *
 * <p>mDNS can still hold records of services that are gone, so the result is a list of
 * candidates, newest first, not a single truth.
 *
 * <p>The change callback runs outside the lock, so one that was already under way when
 * {@link #stop} returns can still arrive; it carries no data and must tolerate that.
 */
final class LocalAdbDiscovery implements NsdManager.DiscoveryListener {
    static final String PAIRING = "_adb-tls-pairing._tcp";
    static final String CONNECT = "_adb-tls-connect._tcp";
    private static final String TAG = "KeepADBSelfPair";

    interface Bridge {
        void discoverServices(String serviceType, NsdManager.DiscoveryListener listener);
        void stopServiceDiscovery(NsdManager.DiscoveryListener listener);
        void resolveService(NsdServiceInfo serviceInfo, NsdManager.ResolveListener listener);

        /** #1212: Android 14+ can end a resolve that timed out; earlier releases cannot. */
        default void stopServiceResolution(NsdManager.ResolveListener listener) {
        }
    }

    private final Bridge nsd;
    private final String type;
    private final Runnable onChange;
    /** Bounds for what a flood of announcements can make this object hold. */
    private static final int MAX_PENDING = 32;
    static final int MAX_SERVICES = 16;
    private static final int MAX_ALREADY_ACTIVE_RETRIES = 4;
    static final long RETRY_DELAY_MS = 250;
    /** #1212: a resolve whose callback never arrives must not block the queue for the session. */
    static final long RESOLVE_TIMEOUT_MS = 5_000;
    /** #1212: how long a queued entry waits for a timed-out resolve to free the platform slot. */
    static final long ORPHAN_WAIT_MS = 30_000;
    private static final int ACTIVE = 0;
    private static final int ORPHAN = 1;
    private static final int DONE = 2;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    /** The announcement each queued entry belongs to, in the same order as {@link #pending}. */
    private final ArrayDeque<Integer> pendingTokens = new ArrayDeque<>();
    private final ArrayDeque<Integer> pendingRetries = new ArrayDeque<>();
    /** Names currently announced; a resolution that finishes after the loss is dropped. */
    private final Map<String, Integer> announced = new HashMap<>();
    // #1352: before Android 13 a silent connect resolve can occupy the only platform
    // slot for the entire pairing window. Remember live announcements without resolving
    // them until the session actually needs an ADB connection. Null means resolve now.
    private Map<String, NsdServiceInfo> deferredConnect;
    // A previous connect lookup can still hold the one Android 11/12 slot. Track
    // rejected pairing announcements until resolution, loss or session stop.
    private final Set<String> blocked = new HashSet<>();
    private int generation;
    /** Service name to port, in the order the services were resolved. */
    private final Map<String, Integer> ports = new LinkedHashMap<>();
    private boolean resolving;
    private boolean stopped;
    /** Resolves that timed out but have not answered the platform yet (#1212). */
    private int orphanedResolves;
    /** The head of the queue waits for an orphan to free the platform's resolve slot (#1212). */
    private boolean waitingForPlatform;
    private int platformWaits;

    LocalAdbDiscovery(NsdManager nsd, String type, Runnable onChange) {
        this(nsd == null ? null : new Bridge() {
            @Override
            public void discoverServices(String serviceType, NsdManager.DiscoveryListener listener) {
                nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener);
            }

            @Override
            public void stopServiceDiscovery(NsdManager.DiscoveryListener listener) {
                nsd.stopServiceDiscovery(listener);
            }

            @Override
            public void resolveService(
                    NsdServiceInfo serviceInfo, NsdManager.ResolveListener listener) {
                nsd.resolveService(serviceInfo, listener);
            }

            @Override
            public void stopServiceResolution(NsdManager.ResolveListener listener) {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    return;
                }
                try {
                    nsd.stopServiceResolution(listener);
                } catch (RuntimeException e) {
                    Log.w(TAG, "cannot stop a timed-out resolve: " + e);
                }
            }
        }, type, onChange);
    }

    LocalAdbDiscovery(Bridge nsd, String type, Runnable onChange) {
        this.nsd = nsd;
        this.type = type;
        this.onChange = onChange;
        if (CONNECT.equals(type) && android.os.Build.VERSION.SDK_INT < 33) {
            deferredConnect = new LinkedHashMap<>();
        }
    }

    void start() {
        try {
            if (nsd != null) {
                nsd.discoverServices(type, this);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "cannot start discovery for " + type + ": " + e);
        }
    }

    synchronized void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        blocked.clear();
        deferredConnect = null;
        handler.removeCallbacksAndMessages(null);
        try {
            if (nsd != null) {
                nsd.stopServiceDiscovery(this);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "discovery was not running or failed to stop: " + type);
        }
    }

    /** Ports of the local services currently known, most recently resolved first. */
    synchronized List<Integer> candidatePorts() {
        List<Integer> out = new ArrayList<>();
        for (Integer port : ports.values()) {
            if (!out.contains(port)) {
                out.add(port);
            }
        }
        Collections.reverse(out);
        return out;
    }

    /**
     * Android 11/12 can omit the loss event for a closed window (#1352). Capture the
     * announcements before connecting so a refusal cannot evict a newer window that
     * reused the same name and port while the connection was in flight.
     */
    synchronized Runnable onPairingRefusal(int port) {
        if (android.os.Build.VERSION.SDK_INT >= 33) return () -> {};
        Map<String, Integer> snapshot = new HashMap<>();
        ports.forEach((name, value) -> {
            if (value == port) snapshot.put(name, announced.get(name));
        });
        return () -> {
            boolean changed = false;
            synchronized (LocalAdbDiscovery.this) {
                if (stopped) return;
                for (Map.Entry<String, Integer> entry : snapshot.entrySet()) {
                    if (announced.remove(entry.getKey(), entry.getValue())) {
                        ports.remove(entry.getKey());
                        changed = true;
                    }
                }
            }
            notifyIfChanged(changed);
        };
    }

    synchronized boolean discoveryBusy() {
        return !blocked.isEmpty() && ports.isEmpty();
    }

    /** A cached port can still be listed after its window closed without a loss callback. */
    synchronized boolean hasBlockedWindow() {
        return !blocked.isEmpty();
    }

    /** Also used by reset with an existing key, which skips pairing entirely. */
    synchronized void resolveConnectServices() {
        if (stopped || deferredConnect == null) return;
        Map<String, NsdServiceInfo> services = deferredConnect;
        deferredConnect = null;
        for (NsdServiceInfo service : services.values()) {
            onServiceFound(service);
        }
    }

    @Override
    public synchronized void onServiceFound(NsdServiceInfo info) {
        String name = info.getServiceName();
        if (stopped || name == null || pending.size() >= MAX_PENDING
                || announced.size() >= MAX_SERVICES || announced.containsKey(name)) {
            return;
        }
        if (deferredConnect != null) {
            if (deferredConnect.size() < MAX_SERVICES) {
                deferredConnect.putIfAbsent(name, info);
            }
            return;
        }
        announced.put(name, ++generation);
        pending.add(info);
        pendingTokens.add(generation);
        pendingRetries.add(0);
        resolveNext();
    }

    @Override
    public void onServiceLost(NsdServiceInfo info) {
        boolean changed;
        synchronized (this) {
            if (deferredConnect != null) deferredConnect.remove(info.getServiceName());
            announced.remove(info.getServiceName());
            boolean wasBlocked = blocked.remove(info.getServiceName());
            changed = (ports.remove(info.getServiceName()) != null || wasBlocked) && !stopped;
        }
        if (changed) {
            onChange.run();
        }
    }

    /** NsdManager resolves one service at a time on older releases, so queue them. */
    private void resolveNext() {
        if (resolving || stopped || waitingForPlatform || pending.isEmpty()) {
            return;
        }
        resolving = true;
        NsdServiceInfo next = pending.poll();
        final String name = next.getServiceName();
        // The announcement this entry was queued for; a later one of the same name differs.
        final Integer token = pendingTokens.poll();
        final int attempt = pendingRetries.isEmpty() ? 0 : pendingRetries.poll();
        if (!token.equals(announced.get(name))) {
            // Lost (and possibly announced again) while it waited: not ours to resolve.
            resolving = false;
            resolveNext();
            return;
        }
        // #1212: ACTIVE until the platform answers or the timeout frees the queue. A timed-out
        // resolve stays an orphan until its callback arrives: on Android < 13 it still holds the
        // platform's single resolve slot, and a late answer is still a valid candidate.
        final int[] phase = {ACTIVE};
        final NsdManager.ResolveListener listener = new NsdManager.ResolveListener() {
            @Override
            public void onResolveFailed(NsdServiceInfo info, int errorCode) {
                int was = finish(phase);
                if (was == DONE) {
                    return;
                }
                if (attempt == 0) Log.w(TAG, "resolve failed for " + type + ": " + errorCode);
                if (was == ORPHAN) {
                    release();
                    return;
                }
                // Android will not re-announce a window just because the slot became free.
                // Only retry discovery, never a pairing code. Back off after the short burst.
                boolean keepWindow = PAIRING.equals(type) && android.os.Build.VERSION.SDK_INT < 33;
                if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE && !keepWindow
                        && waitForOrphan(next, token, attempt)) {
                    return;
                }
                if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE
                        && (keepWindow || attempt < MAX_ALREADY_ACTIVE_RETRIES)
                        && requeue(next, token, attempt + 1, keepWindow)) {
                    scheduleDeferredRetry(attempt < MAX_ALREADY_ACTIVE_RETRIES ? RETRY_DELAY_MS : 1000);
                    return;
                }
                release();
                done(false);
            }

            @Override
            public void onResolutionStopped(NsdServiceInfo info) {
                // Android 14+: the answer to stopServiceResolution() after a timeout.
                if (finish(phase) == ORPHAN) {
                    release();
                }
            }

            /** Re-queues when NsdManager reports FAILURE_ALREADY_ACTIVE (Android < 13 single-resolve limit). */
            private boolean requeue(NsdServiceInfo service, Integer entryToken, int nextAttempt,
                    boolean keepWindow) {
                synchronized (LocalAdbDiscovery.this) {
                    if (stopped || pending.size() >= MAX_PENDING
                            || entryToken == null || !entryToken.equals(announced.get(name))) {
                        return false;
                    }
                    if (keepWindow && blocked.add(name)) {
                        handler.post(() -> notifyIfChanged(discoveryBusy()));
                    }
                    pending.add(service);
                    pendingTokens.add(entryToken);
                    pendingRetries.add(nextAttempt);
                    return true;
                }
            }

            /**
             * #1212: the slot is held by a timed-out resolve, not by a competitor that finishes
             * soon; this entry waits at the head of the queue for that orphan's answer instead of
             * spending its retries.
             */
            private boolean waitForOrphan(NsdServiceInfo service, Integer entryToken, int sameAttempt) {
                synchronized (LocalAdbDiscovery.this) {
                    if (stopped || orphanedResolves == 0
                            || entryToken == null || !entryToken.equals(announced.get(name))) {
                        return false;
                    }
                    pending.addFirst(service);
                    pendingTokens.addFirst(entryToken);
                    pendingRetries.addFirst(sameAttempt);
                    resolving = false;
                    waitingForPlatform = true;
                    final int wait = ++platformWaits;
                    handler.postDelayed(() -> {
                        synchronized (LocalAdbDiscovery.this) {
                            if (!waitingForPlatform || wait != platformWaits || stopped) {
                                return;
                            }
                            // The orphan never answered: fall back to the bounded retries.
                            Log.w(TAG, "orphaned resolve never answered for " + type);
                            orphanedResolves = 0;
                            waitingForPlatform = false;
                            resolveNext();
                        }
                    }, ORPHAN_WAIT_MS);
                    return true;
                }
            }

            private void scheduleDeferredRetry(long delayMs) {
                handler.postDelayed(() -> {
                    synchronized (LocalAdbDiscovery.this) {
                        resolving = false;
                        if (!stopped) {
                            resolveNext();
                        }
                    }
                }, delayMs);
            }

            /** A rejected candidate must not keep occupying one of the bounded slots. */
            private void release() {
                synchronized (LocalAdbDiscovery.this) {
                    if (token != null && token.equals(announced.get(name))) {
                        announced.remove(name);
                        if (blocked.remove(name)) handler.post(() -> notifyIfChanged(true));
                    }
                }
            }

            @Override
            public void onServiceResolved(NsdServiceInfo info) {
                int was = finish(phase);
                if (was == DONE) {
                    return;
                }
                boolean local = isLocalAddress(info.getHost());
                boolean changed = false;
                int resolved = info.getPort();
                if (local && resolved > 0 && resolved <= 65535) {
                    synchronized (LocalAdbDiscovery.this) {
                        if (!stopped && token != null && token.equals(announced.get(name))) {
                            blocked.remove(name);
                            Integer port = resolved;
                            changed = !port.equals(ports.remove(name));
                            ports.put(name, port);
                        }
                    }
                } else {
                    release();
                }
                if (was == ACTIVE) {
                    done(changed);
                } else {
                    notifyIfChanged(changed);
                }
            }

            private void done(boolean changed) {
                synchronized (LocalAdbDiscovery.this) {
                    resolving = false;
                    resolveNext();
                }
                notifyIfChanged(changed);
            }
        };
        handler.postDelayed(() -> {
            synchronized (LocalAdbDiscovery.this) {
                if (phase[0] != ACTIVE || stopped) {
                    return;
                }
                phase[0] = ORPHAN;
                orphanedResolves++;
                Log.w(TAG, "resolve timed out for " + type);
                resolving = false;
                resolveNext();
            }
            nsd.stopServiceResolution(listener);
        }, RESOLVE_TIMEOUT_MS);
        try {
            nsd.resolveService(next, listener);
        } catch (RuntimeException e) {
            Log.w(TAG, "resolve threw for " + type + ": " + e);
            synchronized (this) {
                phase[0] = DONE;
                if (token != null && token.equals(announced.get(name))) {
                    announced.remove(name);
                    if (blocked.remove(name)) handler.post(() -> notifyIfChanged(true));
                }
                resolving = false;
                resolveNext();
            }
        }
    }

    /**
     * Ends one resolve and returns the phase it was in. A late answer from an orphan lets an entry
     * that waits for the platform slot go on.
     */
    private int finish(int[] phase) {
        synchronized (this) {
            int was = phase[0];
            phase[0] = DONE;
            if (was == ORPHAN) {
                orphanedResolves = Math.max(0, orphanedResolves - 1);
                if (orphanedResolves == 0 && waitingForPlatform) {
                    waitingForPlatform = false;
                    resolveNext();
                }
            }
            return was;
        }
    }

    private void notifyIfChanged(boolean changed) {
        boolean notify;
        synchronized (this) {
            notify = changed && !stopped;
        }
        if (notify) {
            onChange.run();
        }
    }

    static boolean isLocalAddress(InetAddress address) {
        if (address == null) {
            return false;
        }
        if (address.isLoopbackAddress()) {
            return true;
        }
        try {
            // #1212: no interface list means no local match, not a crash.
            java.util.Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            if (nics == null) {
                return false;
            }
            for (NetworkInterface nic : Collections.list(nics)) {
                for (InetAddress own : Collections.list(nic.getInetAddresses())) {
                    if (own.equals(address)) {
                        return true;
                    }
                }
            }
        } catch (SocketException e) {
            Log.w(TAG, "cannot list interfaces", e);
        }
        return false;
    }

    @Override
    public void onDiscoveryStarted(String serviceType) {
    }

    @Override
    public void onDiscoveryStopped(String serviceType) {
    }

    @Override
    public void onStartDiscoveryFailed(String serviceType, int errorCode) {
        Log.w(TAG, "discovery failed to start: " + serviceType + " " + errorCode);
    }

    @Override
    public void onStopDiscoveryFailed(String serviceType, int errorCode) {
    }
}
