package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;

import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.After;
import org.junit.Before;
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
    private final Application app = RuntimeEnvironment.getApplication();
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
                    return new SelfPairSession.Result(SelfPairSession.Failure.WRONG_CODE, null);
                }
            };
        });
        service = Robolectric.buildService(KeepADBFixedPortPairService.class).create().get();
    }

    @After
    public void tearDown() {
        KeepADBFixedPortPairService.setSeamsForTesting(null);
        service.onDestroy();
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

    private void begin() {
        KeepADBFixedPortPairService.start(app);
        Intent start = shadowOf(app).getNextStartedService();
        assertNotNull(start);
        service.onStartCommand(start, 0, 1);
    }

    private String notificationText() {
        Notification notification = shadowOf(app.getSystemService(NotificationManager.class))
                .getNotification(KeepADBFixedPortPairService.NOTIFICATION_ID);
        assertNotNull(notification);
        return notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString();
    }
}
