package de.hohnepeople.keepadb.selfpair;

import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * Switches adbd's fixed TCP port on and off (#1069) with the dedicated persistent key. It only
 * ever sends {@code tcpip:<port>} and {@code usb:} through {@link FixedPortClient} and never
 * changes Wifi-ADB itself, so a failure leaves the normal TLS Wifi-ADB running.
 *
 * <p>Every connection goes to {@code 127.0.0.1} first and then to the device's LAN IPv4 address,
 * for OEMs that block loopback. Each call blocks; run it off the main thread.
 *
 * <p>The engine is stateless. A failed activation says nothing about a port that an earlier call
 * opened: the caller owns the fixed-port state, runs {@link #teardown} to leave it, and clears its
 * state only on {@link FixedPortResult.Status#TEARDOWN_OK}.
 */
public final class FixedPortEngine {
    public static final int DEFAULT_PORT = 5555;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;
    private static final Pattern PORT_TEXT = Pattern.compile("[1-9][0-9]{3,4}");
    private static final Pattern IPV4_LITERAL =
            Pattern.compile("(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])"
                    + "(\\.(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])){3}");
    private static final int CONNECT_TIMEOUT_MS = 3_000;
    private static final int OPERATION_TIMEOUT_MS = 10_000;
    private static final long SETTLE_TIMEOUT_MS = 15_000;
    private static final long POLL_INTERVAL_MS = 250;

    private final AdbKeyStore keys;
    private final FixedPortClient client;
    private final long settleTimeoutMs;
    private final long pollIntervalMs;

    FixedPortEngine(AdbKeyStore keys, FixedPortClient client, long settleTimeoutMs,
            long pollIntervalMs) {
        this.keys = keys;
        this.client = client;
        this.settleTimeoutMs = settleTimeoutMs;
        this.pollIntervalMs = pollIntervalMs;
    }

    /** The engine with the Android Keystore key and the app's own TLS client. */
    public static FixedPortEngine create() {
        return new FixedPortEngine(new AndroidAdbKeyStore(AndroidAdbKeyStore.FIXED_PORT),
                new FixedPortClient(Tls13Channel.FACTORY, CONNECT_TIMEOUT_MS,
                        OPERATION_TIMEOUT_MS),
                SETTLE_TIMEOUT_MS, POLL_INTERVAL_MS);
    }

    /** Removes the fixed-port key from the Android Keystore; does nothing if there is none. */
    public static void deleteKey() throws GeneralSecurityException {
        new AndroidAdbKeyStore(AndroidAdbKeyStore.FIXED_PORT).delete();
    }

    public static boolean isValidPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }

    /**
     * Parses user input strictly: plain decimal digits, no sign, spaces or leading zeros, within
     * {@link #MIN_PORT}..{@link #MAX_PORT}. Returns -1 for anything else.
     */
    public static int parsePort(String text) {
        if (text == null || !PORT_TEXT.matcher(text).matches()) {
            return -1;
        }
        int port = Integer.parseInt(text);
        return isValidPort(port) ? port : -1;
    }

    static int requireValidPort(int port) {
        if (!isValidPort(port)) {
            throw new IllegalArgumentException("port out of range: " + port);
        }
        return port;
    }

    /**
     * Sends {@code tcpip:<port>} through one of Wifi-ADB's TLS ports and then waits until the
     * fixed port answers like adbd. {@code tlsPorts} are the discovered candidates, best first;
     * {@code lanIpv4} is the device's own Wi-Fi address or {@code null}. A port that is already
     * open beforehand is not activated (#1171).
     */
    public FixedPortResult activate(int port, List<Integer> tlsPorts, String lanIpv4) {
        return activate(port, tlsPorts, lanIpv4, () -> true);
    }

    /**
     * As above, but {@code allowed} is asked right before every {@code tcpip:} attempt (#1069
     * review): the caller's authorization (lock state, network policy, feature switch) may have
     * gone stale during discovery. A {@code false} ends the activation as
     * {@link FixedPortResult.Reason#NOT_ALLOWED} without sending anything further.
     */
    public FixedPortResult activate(int port, List<Integer> tlsPorts, String lanIpv4,
            BooleanSupplier allowed) {
        requireValidPort(port);
        AdbIdentity key = loadKey();
        if (key == null) {
            return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NEEDS_REPAIR);
        }
        if (tlsPorts == null || tlsPorts.isEmpty()) {
            return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NO_TLS_PORT);
        }
        List<InetAddress> hosts = hosts(lanIpv4);
        if (probeAll(port, hosts) == FixedPortClient.Probe.OPEN) {
            // #1171: something already listens there, maybe another app; its answer could not be
            // told apart from the restarted adbd's. Nothing is sent, but the port is open.
            return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NOT_VERIFIED);
        }
        FixedPortResult.Reason failure = FixedPortResult.Reason.NOT_REACHABLE;
        boolean sent = false;
        hostLoop:
        for (InetAddress host : hosts) {
            for (int tlsPort : tlsPorts) {
                if (!allowed.getAsBoolean()) {
                    return FixedPortResult.activationFailed(port,
                            FixedPortResult.Reason.NOT_ALLOWED);
                }
                try {
                    client.sendOverTls(host, tlsPort, key, FixedPortClient.Service.tcpip(port),
                            allowed);
                    sent = true;
                    break hostLoop;
                } catch (FixedPortClient.NotAllowedException e) {
                    return FixedPortResult.activationFailed(port,
                            FixedPortResult.Reason.NOT_ALLOWED);
                } catch (FixedPortClient.UnauthorizedException e) {
                    // A TLS rejection raises no system dialog, so the other candidates may still
                    // be tried; it could also be a stale port taken over by something else.
                    failure = FixedPortResult.Reason.NEEDS_REPAIR;
                } catch (FixedPortClient.RefusedException e) {
                    return FixedPortResult.activationFailed(port, FixedPortResult.Reason.REFUSED);
                } catch (IOException e) {
                    // Stale or unreachable candidate: try the next one.
                }
            }
        }
        if (!sent) {
            return FixedPortResult.activationFailed(port, failure);
        }
        return awaitActive(port, hosts);
    }

    /** As below, without a TLS port (Wifi-ADB off): only the plain-TCP fallback is left. */
    public FixedPortResult teardown(int port, String lanIpv4) {
        return teardown(port, Collections.emptyList(), lanIpv4);
    }

    /**
     * Sends {@code usb:} through one of Wifi-ADB's TLS ports (#1171). Only if none of
     * {@code tlsPorts} can be reached, for example while Wifi-ADB is off, it falls back to the
     * fixed port itself over plain TCP. That fallback signs adbd's token without knowing who sent
     * it; it is kept because nothing else closes the port without Wifi-ADB, and adbd holding the
     * port keeps other apps from listening on it. Success needs proof: every address must refuse
     * connections to the port. A timeout or any other unclear answer leaves the port possibly open
     * and fails the teardown.
     */
    public FixedPortResult teardown(int port, List<Integer> tlsPorts, String lanIpv4) {
        requireValidPort(port);
        List<InetAddress> hosts = hosts(lanIpv4);
        AdbIdentity key = loadKey();
        if (key == null) {
            return probeOnly(port, hosts);
        }
        boolean sent = false;
        FixedPortResult.Reason tlsFailure = null;
        tlsLoop:
        for (InetAddress host : hosts) {
            for (int tlsPort : tlsPorts) {
                try {
                    client.sendOverTls(host, tlsPort, key, FixedPortClient.Service.USB);
                    sent = true;
                    break tlsLoop;
                } catch (FixedPortClient.UnauthorizedException e) {
                    // No system dialog over TLS: the other candidates may still be tried.
                    tlsFailure = FixedPortResult.Reason.NEEDS_REPAIR;
                } catch (FixedPortClient.RefusedException e) {
                    return FixedPortResult.teardownFailed(port, FixedPortResult.Reason.REFUSED);
                } catch (IOException e) {
                    // Stale or unreachable candidate: try the next one.
                }
            }
        }
        if (tlsFailure != null && !sent) {
            return FixedPortResult.teardownFailed(port, tlsFailure);
        }
        // Plain-TCP fallback, only if no TLS port took the request.
        for (InetAddress host : hosts) {
            if (sent) break;
            try {
                client.sendPlain(host, port, key, FixedPortClient.Service.USB);
                sent = true;
                break;
            } catch (ConnectException e) {
                // Refused here; the closing check below proves it for every address.
            } catch (FixedPortClient.UnauthorizedException e) {
                // Every further attempt could raise a system dialog: stop here.
                return FixedPortResult.teardownFailed(port, FixedPortResult.Reason.NEEDS_REPAIR);
            } catch (FixedPortClient.RefusedException e) {
                return FixedPortResult.teardownFailed(port, FixedPortResult.Reason.REFUSED);
            } catch (IOException e) {
                // Unclear on this address; try the next one.
            }
        }
        FixedPortClient.Probe probe = sent ? awaitClosed(port, hosts) : probeAll(port, hosts);
        if (probe == FixedPortClient.Probe.REFUSED) {
            return FixedPortResult.teardownOk(port);
        }
        return FixedPortResult.teardownFailed(port, probe == FixedPortClient.Probe.OPEN
                ? FixedPortResult.Reason.STILL_OPEN : FixedPortResult.Reason.NOT_REACHABLE);
    }

    /**
     * #1089: the key-less part of {@link #teardown}, for a periodic re-check. Probes only: no
     * AUTH, no ADB command, so no system dialog. Returns {@code null} while a key exists, since
     * closing the port is then {@link #teardown}'s job and must not be retried blindly, and also
     * while the Keystore cannot say whether one exists.
     */
    public FixedPortResult recheckWithoutKey(int port, String lanIpv4) {
        requireValidPort(port);
        try {
            if (keys.load() != null) return null;
        } catch (GeneralSecurityException | RuntimeException e) {
            return null; // unreadable is not absent: only a confirmed missing key allows the probe
        }
        return probeOnly(port, hosts(lanIpv4));
    }

    /** TEARDOWN_OK only if every address refuses; an answering port needs a new pairing. */
    private FixedPortResult probeOnly(int port, List<InetAddress> hosts) {
        FixedPortClient.Probe probe = probeAll(port, hosts);
        if (probe == FixedPortClient.Probe.REFUSED) {
            return FixedPortResult.teardownOk(port);
        }
        return FixedPortResult.teardownFailed(port, probe == FixedPortClient.Probe.OPEN
                ? FixedPortResult.Reason.NEEDS_REPAIR : FixedPortResult.Reason.NOT_REACHABLE);
    }

    /**
     * Polls until the restarted adbd answers with a token challenge on the fixed port, or time
     * runs out. #1171: the token is never signed here, since plain TCP cannot show who sent it.
     */
    private FixedPortResult awaitActive(int port, List<InetAddress> hosts) {
        long end = System.nanoTime() + settleTimeoutMs * 1_000_000L;
        while (true) {
            for (InetAddress host : hosts) {
                try {
                    client.verifyChallenge(host, port);
                    return FixedPortResult.active(port);
                } catch (IOException e) {
                    // adbd is still restarting.
                }
            }
            if (System.nanoTime() >= end || !pause()) {
                return FixedPortResult.activationFailed(port, FixedPortResult.Reason.NOT_VERIFIED);
            }
        }
    }

    /** Polls until every address refuses the port; returns the last combined probe. */
    private FixedPortClient.Probe awaitClosed(int port, List<InetAddress> hosts) {
        long end = System.nanoTime() + settleTimeoutMs * 1_000_000L;
        FixedPortClient.Probe probe = probeAll(port, hosts);
        while (probe != FixedPortClient.Probe.REFUSED) {
            if (System.nanoTime() >= end || !pause()) {
                return probe;
            }
            probe = probeAll(port, hosts);
        }
        return probe;
    }

    /** OPEN if any address accepts, else UNKNOWN if any is unclear, else REFUSED. */
    private FixedPortClient.Probe probeAll(int port, List<InetAddress> hosts) {
        FixedPortClient.Probe combined = FixedPortClient.Probe.REFUSED;
        for (InetAddress host : hosts) {
            FixedPortClient.Probe probe = client.probe(host, port);
            if (probe == FixedPortClient.Probe.OPEN) {
                return probe;
            }
            if (probe == FixedPortClient.Probe.UNKNOWN) {
                combined = probe;
            }
        }
        return combined;
    }

    /** Sleeps one poll interval; {@code false} if interrupted. */
    private boolean pause() {
        try {
            Thread.sleep(pollIntervalMs);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private AdbIdentity loadKey() {
        try {
            return keys.load();
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    /** {@code 127.0.0.1}, then the LAN address if it is a different IPv4 literal. */
    static List<InetAddress> hosts(String lanIpv4) {
        List<InetAddress> hosts = new ArrayList<>();
        InetAddress loopback = ipv4(new byte[] {127, 0, 0, 1});
        hosts.add(loopback);
        if (lanIpv4 != null && IPV4_LITERAL.matcher(lanIpv4).matches()) {
            try {
                // A literal never triggers a DNS lookup.
                InetAddress lan = InetAddress.getByName(lanIpv4);
                if (lan instanceof Inet4Address && !lan.equals(loopback)) {
                    hosts.add(lan);
                }
            } catch (UnknownHostException e) {
                // Not an address after all.
            }
        }
        return hosts;
    }

    private static InetAddress ipv4(byte[] address) {
        try {
            return InetAddress.getByAddress(address);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }
}
