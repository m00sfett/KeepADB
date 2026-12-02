package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * #1069 Phase 2b: the fixed TCP port on the endpoint surfaces. While it is active and verified,
 * the fixed endpoint is primary with the label "TCP (unencrypted)"; otherwise every surface is
 * exactly as before. The webhook event only gains fields, and only while the port is active.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortSurfacesTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private static final String HOST = "192.168.1.50";
    private static final int TLS_PORT = 41234;
    private static final String LABEL = "TCP (unencrypted)";
    /** The shipped WLAN event, byte for byte (see KeepADBRegisterWireFormatContractTest). */
    private static final String WLAN_ACTIVE = "{\"contract_version\":2,\"method\":\"wlan-adb\","
            + "\"active\":true,\"endpoint\":\"192.168.1.50:41234\",\"source\":\"keepadb-app\","
            + "\"observed_at\":\"2023-11-14T22:13:20Z\","
            + "\"event_id\":\"keepadb-v2-wlan-adb-fd1dbf686603c790\"}";

    private final Context context = ApplicationProvider.getApplicationContext();
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs = context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        KeepADB.resetForTesting(context);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBEndpointCoordinator.seedEndpointForTesting(HOST, TLS_PORT, 1L);
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
    }

    @After
    public void tearDown() {
        KeepADBEndpointCoordinator.resetForTesting();
        prefs.edit().clear().commit();
        KeepADB.resetForTesting();
    }

    private void activate(int port) {
        prefs.edit().putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, port).commit();
        KeepADBFixedPort.record(context, FixedPortResult.active(port), false);
        assertTrue(KeepADBFixedPort.isActive(context));
    }

    // ---- Inactive: everything as before ------------------------------------------------------

    @Test
    public void inactive_everySurfaceKeepsTheWifiAdbEndpoint() {
        assertEquals(TLS_PORT, snap().port(TLS_PORT));
        assertEquals("Port 41234 @ 192.168.1.50", snap().label(context,
                KeepADBEndpointText.display(context, HOST, TLS_PORT)));
        assertEquals("adb connect 192.168.1.50:41234", KeepADBConnectHelp.connectCommand(context));
        assertEquals("", KeepADBConnectHelp.transportLabel(context, snap()));
        assertNull(snap().fixedEndpoint(HOST + ":" + TLS_PORT));
        assertFalse(notificationText().contains(LABEL));
        assertTrue(notificationText().contains("41234"));
        KeepADBWidgetState projection = KeepADBWidgetState.project(context, false);
        assertFalse(projection.fixedPort.active);
        assertEquals(TLS_PORT, projection.endpointPort);
        assertEquals("Port 41234 @ 192.168.1.50",
                KeepADBWidgetContent.details(context, projection).lead);
    }

    @Test
    public void aFailedActivation_orAFailedTeardown_isNotActive() {
        KeepADBFixedPort.record(context, FixedPortResult.activationFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), false);
        assertFalse(snap().active);
        activate(5555);
        KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), true);
        assertFalse("a port that may be open is not a verified endpoint",
                snap().active);
        assertEquals(TLS_PORT, snap().port(TLS_PORT));
    }

    // ---- Active: the fixed endpoint with its label -------------------------------------------

    @Test
    public void active_everySurfaceShowsTheFixedEndpointWithTheLabel() {
        activate(5555);
        assertEquals(5555, snap().port(TLS_PORT));
        assertEquals("Port 5555 @ 192.168.1.50 · " + LABEL,
                snap().label(context,
                        KeepADBEndpointText.display(context, HOST, 5555)));
        assertEquals("adb connect 192.168.1.50:5555", KeepADBConnectHelp.connectCommand(context));
        assertEquals(LABEL, KeepADBConnectHelp.transportLabel(context, snap()));
        String notification = notificationText();
        assertTrue(notification, notification.contains("Port 5555 @ 192.168.1.50"));
        assertTrue(notification, notification.contains(LABEL));
        KeepADBWidgetState projection = KeepADBWidgetState.project(context, false);
        assertTrue(projection.fixedPort.active);
        assertEquals(5555, projection.endpointPort);
        assertEquals("Port 5555 @ 192.168.1.50 · " + LABEL,
                KeepADBWidgetContent.details(context, projection).lead);
    }

    @Test
    public void active_withDetailsHidden_theLabelIsStillAState() {
        activate(5555);
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        String notification = notificationText();
        assertFalse(notification, notification.contains("5555"));
        assertTrue(notification, notification.contains(LABEL));
    }

    // ---- Webhook ----------------------------------------------------------------------------

    @Test
    public void webhook_withoutAFixedEndpoint_theEventIsByteForByteTheShippedOne() {
        assertEquals(WLAN_ACTIVE, KeepADBRegisterPayload.wlanEvent(HOST + ":" + TLS_PORT, null,
                1_700_000_000_000L).json);
        assertEquals(WLAN_ACTIVE, KeepADBRegisterPayload.wlanEvent(HOST + ":" + TLS_PORT,
                1_700_000_000_000L).json);
    }

    @Test
    public void webhook_whileActive_addsTheFixedEndpointAndItsTransportAfterTheEndpoint() {
        activate(5555);
        String fixed = snap().fixedEndpoint(HOST + ":" + TLS_PORT);
        assertEquals("192.168.1.50:5555", fixed);
        KeepADBRegisterPayload.Event event = KeepADBRegisterPayload.wlanEvent(
                HOST + ":" + TLS_PORT, fixed, 1_700_000_000_000L);
        String expectedId = KeepADBRegisterPayload.eventIdFor("wlan-adb", HOST + ":" + TLS_PORT,
                fixed, true);
        assertEquals("{\"contract_version\":2,\"method\":\"wlan-adb\",\"active\":true,"
                + "\"endpoint\":\"192.168.1.50:41234\","
                + "\"fixed_endpoint\":\"192.168.1.50:5555\",\"fixed_transport\":\"tcp-unencrypted\","
                + "\"source\":\"keepadb-app\",\"observed_at\":\"2023-11-14T22:13:20Z\","
                + "\"event_id\":\"" + expectedId + "\"}", event.json);
        assertNotEquals("a receiver deduplicating by event id sees the change",
                "keepadb-v2-wlan-adb-fd1dbf686603c790", event.eventId);
        assertEquals(KeepADBRegisterPayload.eventIdFor("wlan-adb", HOST + ":" + TLS_PORT, true),
                KeepADBRegisterPayload.eventIdFor("wlan-adb", HOST + ":" + TLS_PORT, null, true));
    }

    @Test
    public void webhook_fixedEndpointKeepsAnIpv6HostBracketed() {
        activate(5555);
        assertEquals("[fe80::1]:5555",
                snap().fixedEndpoint("[fe80::1]:41234"));
        assertNull(snap().fixedEndpoint(null));
    }

    // ---- Teardown-failure card --------------------------------------------------------------

    @Test
    public void teardownFailureCard_showsOnlyWhileTheTeardownFailed() {
        assertFalse(KeepADBWarningState.observe(context).visible
                .contains(KeepADBWarningState.Card.FIXED_PORT));
        activate(5555);
        assertFalse("an active port is a label, not a warning card",
                KeepADBWarningState.observe(context).visible
                        .contains(KeepADBWarningState.Card.FIXED_PORT));

        KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), true);
        KeepADBWarningState.Snapshot failed = KeepADBWarningState.observe(context);
        assertTrue(failed.visible.contains(KeepADBWarningState.Card.FIXED_PORT));
        assertTrue("it counts as a security warning", failed.security()
                .contains(KeepADBWarningState.Reason.FIXED_PORT_TEARDOWN_FAILED));
        assertFalse("critical: it cannot be muted",
                KeepADBWarningState.Reason.FIXED_PORT_TEARDOWN_FAILED.mutable);

        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertFalse(KeepADBWarningState.observe(context).visible
                .contains(KeepADBWarningState.Card.FIXED_PORT));
    }

    @Test
    public void teardownFailureCard_cannotBeDismissedWhileThePortMayBeOpen() {
        activate(5555);
        KeepADBFixedPort.record(context, FixedPortResult.teardownFailed(5555,
                FixedPortResult.Reason.NEEDS_REPAIR), true);
        KeepADBWarningState.Snapshot shown = KeepADBWarningState.observe(context);
        assertFalse(KeepADBWarningState.dismissible(KeepADBWarningState.Card.FIXED_PORT));
        assertFalse(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.FIXED_PORT, shown));
        assertTrue("still shown, also on the next refresh", KeepADBWarningState.observe(context)
                .visible.contains(KeepADBWarningState.Card.FIXED_PORT));
        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertFalse("gone once the condition clears", KeepADBWarningState.observe(context)
                .visible.contains(KeepADBWarningState.Card.FIXED_PORT));
    }

    // ---- One snapshot per render ------------------------------------------------------------

    @Test
    public void snapshot_isImmutable_portAndLabelNeverDisagree() {
        activate(5555);
        KeepADBFixedPortSurfaces.Snapshot render = snap();
        // A teardown finishes after the render took its snapshot.
        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        assertEquals(5555, render.port(TLS_PORT));
        assertTrue(render.label(context, "x").contains(LABEL));
        KeepADBFixedPortSurfaces.Snapshot next = snap();
        assertEquals(TLS_PORT, next.port(TLS_PORT));
        assertEquals("x", next.label(context, "x"));
    }

    /**
     * Deterministic interleaving: a teardown result recorded while a snapshot is being read waits
     * for it (both use the {@link KeepADBFixedPort} monitor), so the snapshot is either entirely
     * before or entirely after the change, never half of each.
     */
    @Test
    public void snapshot_aConcurrentRecordWaitsUntilTheSnapshotIsComplete() throws Exception {
        activate(5555);
        Thread teardown = new Thread(() -> KeepADBFixedPort.record(context,
                FixedPortResult.teardownOk(5555), true));
        KeepADBFixedPortSurfaces.Snapshot during;
        synchronized (KeepADBFixedPort.class) {
            teardown.start();
            long deadline = System.currentTimeMillis() + 5_000L;
            while (teardown.getState() != Thread.State.BLOCKED
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(5L);
            }
            assertEquals("the record waits for the monitor", Thread.State.BLOCKED, teardown.getState());
            during = snap();
        }
        teardown.join(5_000L);
        assertTrue(during.active);
        assertEquals(5555, during.port(TLS_PORT));
        assertFalse(snap().active);
    }

    private KeepADBFixedPortSurfaces.Snapshot snap() {
        return KeepADBFixedPortSurfaces.snapshot(context);
    }

    private String notificationText() {
        Notification notification = KeepADBNotification.getServiceNotification(context);
        return notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    }
}
