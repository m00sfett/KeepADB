package de.hohnepeople.keepadb;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * #1069 Phase 2b: what the endpoint surfaces (home screen, notification, widgets, Quick Settings
 * tile, connect dialog, webhook) show of the fixed TCP port. While {@link KeepADBFixedPort#isActive}
 * (active and verified) they show the fixed port as the primary endpoint with the status label
 * "TCP (unencrypted)" (owner decision 2026-12-02: a label only, no extra warning card). Otherwise
 * every method returns its input unchanged, so the surfaces stay exactly as before.
 *
 * <p>A render takes one {@link Snapshot} and derives both the port and the label from it, so a
 * teardown finishing in the middle can never pair the fixed port with no label or the Wifi-ADB
 * port with the label (Sol review of PR #1088, finding 4).
 *
 * <p>The fixed port listens on every interface, so the host stays the one the surface already
 * knows (the discovered Wifi-ADB endpoint); only the port is replaced.
 */
final class KeepADBFixedPortSurfaces {
    /** The value of {@code fixed_transport} in the webhook event; technical, never translated. */
    static final String WEBHOOK_TRANSPORT = "tcp-unencrypted";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** The state the surfaces were last told about; null before the first change in this process. */
    private static volatile Boolean lastActive;

    private KeepADBFixedPortSurfaces() {}

    /** The fixed-port state of one render: immutable, read in one step. */
    static final class Snapshot {
        static final Snapshot INACTIVE = new Snapshot(false, 0);

        final boolean active;
        /** The fixed port while {@link #active}, else 0. */
        final int port;

        Snapshot(boolean active, int port) {
            this.active = active;
            this.port = active ? port : 0;
        }

        /** The port to show: the fixed port while active, else {@code tlsPort}. */
        int port(int tlsPort) {
            return active ? port : tlsPort;
        }

        /** "{@code text} · TCP (unencrypted)" while active, else {@code text}. */
        String label(Context context, String text) {
            return active ? context.getString(R.string.endpoint_fixed_port_format, text) : text;
        }

        /** "{@code text} · TCP" for the narrow places (tile, small widgets), else {@code text}. */
        String shortLabel(Context context, String text) {
            return active ? context.getString(R.string.endpoint_fixed_port_short_format, text) : text;
        }

        /**
         * The webhook's {@code fixed_endpoint}: the host of the verified Wifi-ADB {@code endpoint}
         * with the fixed port, or null while not active (the event then stays as before).
         */
        String fixedEndpoint(String endpoint) {
            if (!active || endpoint == null) return null;
            int colon = endpoint.lastIndexOf(':');
            if (colon <= 0) return null;
            String host = endpoint.substring(0, colon);
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            return KeepADBEndpoint.formatEndpoint(host, port);
        }
    }

    /**
     * Reads active state and port under the monitor {@link KeepADBFixedPort} records results with,
     * so no state change lands between the two reads.
     */
    static Snapshot snapshot(Context context) {
        if (context == null) return Snapshot.INACTIVE;
        synchronized (KeepADBFixedPort.class) {
            if (!KeepADBFixedPort.isActive(context)) return Snapshot.INACTIVE;
            return new Snapshot(true, KeepADBFixedPort.activePort(context));
        }
    }

    /**
     * Called after every fixed-port state change: redraws the notification, the home screen (via
     * the endpoint listener) and the widgets, and reports the endpoint again when the active state
     * flipped, so a receiver learns of the fixed endpoint even if the Wifi-ADB port did not change.
     */
    static void onStateChanged(Context context) {
        Context app = context.getApplicationContext();
        boolean active = snapshot(app).active;
        Boolean before = lastActive;
        lastActive = active;
        MAIN.post(() -> {
            KeepADBEndpointCoordinator.refresh(app);
            KeepADBWidget.refreshAll(app);
            KeepADBTileService.requestRefresh(app);
            if (before == null || before != active) KeepADBRegisterClient.requestResyncAsync(app);
        });
    }
}
