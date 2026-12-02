package de.hohnepeople.keepadb;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * #1069 Phase 2b: what the endpoint surfaces (home screen, notification, widgets, connect dialog,
 * webhook) show of the fixed TCP port. While {@link KeepADBFixedPort#isActive} (active and
 * verified) they show the fixed port as the primary endpoint with the status label
 * "TCP (unencrypted)" (owner decision 2026-12-02: a label only, no extra warning card). Otherwise
 * every method returns its input unchanged, so the surfaces stay exactly as before.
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

    static boolean isActive(Context context) {
        return context != null && KeepADBFixedPort.isActive(context);
    }

    /** The port a surface shows: the fixed port while it is active, else {@code port}. */
    static int shownPort(Context context, int port) {
        return isActive(context) ? KeepADBFixedPort.activePort(context) : port;
    }

    /** "{@code text} · TCP (unencrypted)" while the fixed port is active, else {@code text}. */
    static String withLabel(Context context, String text) {
        return withLabel(context, text, isActive(context));
    }

    /** For a projection that already read the state (widgets). */
    static String withLabel(Context context, String text, boolean active) {
        return active ? context.getString(R.string.endpoint_fixed_port_format, text) : text;
    }

    /**
     * The webhook's {@code fixed_endpoint}: the host of the verified Wifi-ADB {@code endpoint} with
     * the fixed port, or null while the fixed port is not active (the event then stays as before).
     */
    static String fixedEndpoint(Context context, String endpoint) {
        if (endpoint == null || !isActive(context)) return null;
        int colon = endpoint.lastIndexOf(':');
        if (colon <= 0) return null;
        String host = endpoint.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        return KeepADBEndpoint.formatEndpoint(host, KeepADBFixedPort.activePort(context));
    }

    /**
     * Called after every fixed-port state change: redraws the notification, the home screen (via
     * the endpoint listener) and the widgets, and reports the endpoint again when the active state
     * flipped, so a receiver learns of the fixed endpoint even if the Wifi-ADB port did not change.
     */
    static void onStateChanged(Context context) {
        Context app = context.getApplicationContext();
        boolean active = isActive(app);
        Boolean before = lastActive;
        lastActive = active;
        MAIN.post(() -> {
            KeepADBEndpointCoordinator.refresh(app);
            KeepADBWidget.refreshAll(app);
            if (before == null || before != active) KeepADBRegisterClient.requestResyncAsync(app);
        });
    }
}
