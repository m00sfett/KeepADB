package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.widget.TextView;

import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * #1187: the fixed-port pairing service hands the fixed TCP port key to a computer, so its run
 * lifecycle is pinned: one pairing per run, no pairing attempt for a malformed code, and a cancel
 * or a stale key generation ends the run and stops the session.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortPairServiceTest {
    @Rule
    public final KeepADBNetworkResetRule networkReset = new KeepADBNetworkResetRule();

    private static final String AP = "aa:bb:cc:dd:ee:10";
    private final KeepADBFixedPortTest.FakeEngine engine = new KeepADBFixedPortTest.FakeEngine();
    private final Application app = RuntimeEnvironment.getApplication();
    private SelfPairSession.Result result = new SelfPairSession.Result(
            SelfPairSession.Failure.WRONG_CODE, null);
    private int created;
    private int started;
    private int stopped;
    private int paired;
    private KeepADBFixedPortPairService service;

    @Before
    public void setUp() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        KeepADBFixedPortPairService.setSeamsForTesting(context -> {
            created++;
            return new KeepADBFixedPortPairService.Pairing() {
                @Override
                public void start() {
                    started++;
                }

                @Override
                public void stop() {
                    stopped++;
                }

                @Override
                public SelfPairSession.Result pair(String code) {
                    paired++;
                    return result;
                }
            };
        });
        service = Robolectric.buildService(KeepADBFixedPortPairService.class).create().get();
    }

    @After
    public void tearDown() {
        KeepADBFixedPortPairService.setSeamsForTesting(null);
        service.onDestroy();
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
        KeepADBOpenNetwork.setProbeForTesting(null);
        KeepADB.resetForTesting();
    }

    @Test
    public void aRunCreatesOnePairingAndAsksForTheCode() {
        begin();
        begin();

        assertEquals("a second start keeps the running pairing", 1, created);
        assertEquals(1, started);
        assertEquals(app.getString(R.string.fixed_port_pair_waiting), notificationText());
    }

    @Test
    public void aMalformedCodeNeverReachesThePairing() {
        begin();

        service.onCode("12ab56");

        assertEquals(0, paired);
        assertEquals(app.getString(R.string.selfpair_status_wrong_code), notificationText());
    }

    @Test
    public void cancelStopsThePairingAndTheService() {
        begin();

        KeepADBFixedPortPairService.cancel(app);
        Intent cancel = shadowOf(app).getNextStartedService();
        assertNotNull("cancel() reaches a running service", cancel);
        service.onStartCommand(cancel, 0, 2);

        assertEquals(1, stopped);
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void aStaleKeyGenerationEndsTheRunInsteadOfPairing() throws Exception {
        begin();
        // The key was deleted or the feature switched off while the code prompt was open.
        Field generation = KeepADBFixedPort.class.getDeclaredField("PAIRING_GENERATION");
        generation.setAccessible(true);
        ((AtomicLong) generation.get(null)).incrementAndGet();

        service.onCode("123456");

        assertEquals(0, paired);
        assertEquals(1, stopped);
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    /** #1294: switched off between the tap and the delivery of the start. */
    @Test
    public void aStartDeliveredAfterTheSwitchOffShowsNoInstructionsAndEnds() {
        KeepADBFixedPortPairService.start(app);
        Intent late = shadowOf(app).getNextStartedService();
        KeepADBFixedPort.disable(app);
        service.onStartCommand(late, 0, 1);

        assertEquals(0, created);
        assertFalse(KeepADBFixedPortPairService.isRunning());
        assertTrue(shadowOf(service).isForegroundStopped());
        assertNull("nothing stays in the shade", shadowOf(app
                .getSystemService(NotificationManager.class))
                .getNotification(KeepADBFixedPortPairService.NOTIFICATION_ID));
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    @Test
    public void aStaleStartEndsAnEarlierRunToo() {
        begin();
        KeepADBFixedPortPairService.start(app);
        Intent late = shadowOf(app).getNextStartedService();
        KeepADBFixedPort.disable(app);
        service.onStartCommand(late, 0, 2);
        assertEquals(1, created);
        assertEquals(1, stopped);
        assertFalse(KeepADBFixedPortPairService.isRunning());
        assertTrue(shadowOf(service).isStoppedBySelf());
    }

    private void preparePairing() {
        shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBFixedPort.setForTesting(engine, Runnable::run);
        KeepADBFixedPort.setWatcherForTesting(new KeepADBFixedPortTest.FakeWatcher());
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.PROTECTED);
        KeepADBTrustedNetwork.setMode(app, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.addBssid(app, AP, "Home");
        KeepADBPreferences.setFixedPortEnabled(app, true);
        KeepADBPreferences.setFixedPortConfirmations(app, true, false);
        result = new SelfPairSession.Result(null, "AA:BB:CC");
        begin();
    }

    private void connect(String bssid) {
        shadowOf(app.getSystemService(WifiManager.class))
                .setConnectionInfo(new WifiInfo.Builder().setBssid(bssid).build());
    }

    private void completePairing() {
        service.onCode("123456");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(KeepADBPreferences.isFixedPortPaired(app));
        assertTrue(notificationText().contains("KeepADB-fixed-port"));
        assertTrue(notificationText().contains("AA:BB:CC"));
    }

    private void assertSkipped(String reason) {
        completePairing();
        assertTrue(engine.calls.isEmpty());
        assertFalse(KeepADBFixedPort.portMayBeOpen(app));
        assertEquals(reason, KeepADBFixedPort.lastReason(app));
        assertTrue(notificationText(), notificationText().startsWith(
                "Key paired. The fixed port was not activated. Tap to see why."));
    }

    @Test
    public void unreadableDuringPairing_returningToSettingsNeedsAnExplicitRetry() {
        preparePairing();
        connect("02:00:00:00:00:00");
        assertSkipped("IDENTITY_UNAVAILABLE");

        connect(AP);
        Notification done = skippedNotification();
        Intent open = shadowOf(done.contentIntent).getSavedIntent();
        assertEquals(SettingsActivity.class.getName(), open.getComponent().getClassName());
        assertTrue(open.getBooleanExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, false));
        assertTrue("reuses an open Settings page",
                (open.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0);
        try (var controller = Robolectric.buildActivity(SettingsActivity.class, open).setup()) {
            SettingsActivity settings = controller.get();
            TextView status = settings.findViewById(R.id.settings_fixed_port_status);
            assertEquals(app.getString(R.string.fixed_port_status_not_active,
                    app.getString(R.string.fixed_port_reason_identity)), status.getText().toString());
            assertTrue(engine.calls.isEmpty());
            settings.findViewById(R.id.settings_fixed_port_activate).performClick();
            assertTrue(engine.calls.contains("tcpip:5555"));
            shadowOf(Looper.getMainLooper()).idle();
            assertNull("an activation must retire the refusal even without a tap",
                    skippedNotification());
        }
    }

    @Test
    public void completionDismissesOnTapButCodeInputDoesNot() {
        preparePairing();
        var notifications = shadowOf(app.getSystemService(NotificationManager.class));
        assertEquals(0, notifications.getNotification(KeepADBFixedPortPairService.NOTIFICATION_ID)
                .flags & Notification.FLAG_AUTO_CANCEL);
        connect("02:00:00:00:00:00");
        assertSkipped(KeepADBFixedPort.REASON_IDENTITY);
        assertTrue((skippedNotification().flags & Notification.FLAG_AUTO_CANCEL) != 0);
        assertNull(notifications.getNotification(KeepADBFixedPortPairService.NOTIFICATION_ID));
        KeepADBFixedPort.disable(app);
        assertNull(skippedNotification());
    }

    @Test
    public void activationCompletingDuringPairing_preservesTheCodePrompt() {
        preparePairing();
        connect(AP);
        KeepADBPreferences.setFixedPortPaired(app, true);
        KeepADBFixedPort.requestActivation(app);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(KeepADBFixedPort.isActive(app));
        assertEquals(app.getString(R.string.fixed_port_pair_waiting), notificationText());
    }

    private void assertCardReason(int reason) {
        try (var controller = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            TextView status = controller.get().findViewById(R.id.settings_fixed_port_status);
            assertEquals(app.getString(R.string.fixed_port_status_not_active, app.getString(reason)),
                    status.getText().toString());
        }
    }

    @Test
    public void untrustedDuringPairing_keyIsKeptButPortIsSkipped() {
        preparePairing();
        connect("aa:bb:cc:dd:ee:20");
        assertSkipped("UNTRUSTED_NETWORK");
        assertCardReason(R.string.fixed_port_reason_untrusted);
    }

    @Test
    public void openDuringPairing_evenATrustedAccessPointIsRefused() {
        preparePairing();
        connect(AP);
        KeepADBOpenNetwork.setProbeForTesting(
                KeepADBFixedPortTest.probe(KeepADBNetworkSecurity.TIER_OPEN, false));
        assertSkipped("OPEN_NETWORK");
        assertCardReason(R.string.fixed_port_reason_open);
    }

    @Test
    public void captivePortalOffersNetworkChecksWithoutGuessingTheCause() {
        preparePairing();
        connect(AP);
        KeepADBOpenNetwork.setProbeForTesting(
                KeepADBFixedPortTest.probe(KeepADBNetworkSecurity.TIER_PERSONAL, true));
        assertSkipped(KeepADBFixedPort.REASON_NETWORK);
        assertNetworkGuidance();
    }

    @Test
    public void trustedNameWithoutSecurityInformationUsesTheSameGuidance() {
        preparePairing();
        KeepADBTrustedNetwork.setTrustByNameEnabled(app, true);
        WifiInfo info = new WifiInfo.Builder().setBssid("aa:bb:cc:dd:ee:20").build();
        shadowOf(info).setSSID("Home");
        shadowOf(app.getSystemService(WifiManager.class)).setConnectionInfo(info);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.probe(null, false));
        assertEquals(KeepADBTrustedNetwork.Decision.TRUSTED_NAME,
                KeepADBTrustedNetwork.evaluateTrustLists(app));
        assertSkipped(KeepADBFixedPort.REASON_NETWORK);
        assertNetworkGuidance();
    }

    private void assertNetworkGuidance() {
        assertCardReason(R.string.fixed_port_reason_network);
        assertEquals("Check Wi-Fi sign-in and network rules.",
                app.getString(R.string.fixed_port_reason_network));
    }

    @Test
    public void blockedAccessPointCannotBeActivatedEvenAfterPairing() {
        preparePairing();
        connect(AP);
        KeepADBNetworkBlocklist.blockBssid(app, AP);
        assertSkipped(KeepADBFixedPort.REASON_NETWORK);
    }

    @Test
    public void trustedDuringPairing_activatesWithoutPromisingSuccessInTheNotification() {
        preparePairing();
        connect(AP);
        completePairing();
        assertTrue(engine.calls.contains("tcpip:5555"));
        assertTrue(KeepADBFixedPort.isActive(app));
        assertTrue(notificationText().contains(app.getString(R.string.fixed_port_pair_check)));
    }

    @Test
    public void lockedDuringPairing_doesNotAnnounceActivation() {
        preparePairing();
        connect(AP);
        shadowOf(app.getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        assertSkipped(KeepADBFixedPort.REASON_LOCKED);
    }

    @Test
    public void trustedDuringPairing_queuedActivationCanStillLoseTrust() {
        preparePairing();
        connect(AP);
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        KeepADBFixedPort.setForTesting(engine, work::add, Runnable::run);
        completePairing();
        assertTrue(KeepADBFixedPort.isActivating());
        assertTrue(notificationText(), notificationText().startsWith(
                "Key paired. Tap to check the fixed port status."));
        connect("aa:bb:cc:dd:ee:20");
        work.remove().run();
        assertTrue(engine.calls.isEmpty());
        assertEquals("UNTRUSTED_NETWORK", KeepADBFixedPort.lastReason(app));
    }

    private void begin() {
        KeepADBFixedPortPairService.start(app);
        Intent start = shadowOf(app).getNextStartedService();
        assertNotNull(start);
        service.onStartCommand(start, 0, 1);
    }

    private Notification skippedNotification() {
        return shadowOf(app.getSystemService(NotificationManager.class))
                .getNotification(KeepADBFixedPortPairService.SKIPPED_ID);
    }

    private String notificationText() {
        Notification notification = shadowOf(app.getSystemService(NotificationManager.class))
                .getNotification(KeepADBFixedPortPairService.NOTIFICATION_ID);
        if (notification == null) notification = skippedNotification();
        assertNotNull(notification);
        return notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    }
}
