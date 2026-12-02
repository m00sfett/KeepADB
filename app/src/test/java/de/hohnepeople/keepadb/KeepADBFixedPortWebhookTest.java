package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.selfpair.FixedPortResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * #1069 (Sol review of PR #1088, finding 1): a fixed-port change with an unchanged Wifi-ADB
 * endpoint reaches the receiver, also when it happens while a POST with the old state is in
 * flight (the resync of that moment is dropped; the newer revision follows the POST).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBFixedPortWebhookTest {

    @Rule
    public final KeepADBNetworkResetRule networkResetRule = new KeepADBNetworkResetRule();
    @Rule
    public final KeepADBRegisterClientResetRule registerResetRule = new KeepADBRegisterClientResetRule();

    private static final String URL = "http://127.0.0.1:50829/register/s20";
    private static final String HOST = "192.168.1.50";
    private static final int TLS_PORT = 41234;

    private final Context context = ApplicationProvider.getApplicationContext();
    private final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    private volatile CountDownLatch gate;
    private final CountDownLatch firstPostStarted = new CountDownLatch(1);

    @Before
    public void setUp() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting(context);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBEndpointCoordinator.seedEndpointForTesting(HOST, TLS_PORT, 1L);
        KeepADBRegisterClient.setHttpTransport(new RegisterTransport.HttpTransport() {
            @Override
            public TransportResult postJson(String targetUrl, String payload, String logLabel) {
                sent.add(payload);
                firstPostStarted.countDown();
                CountDownLatch blocker = gate;
                if (blocker != null) {
                    try {
                        blocker.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return TransportResult.http(200);
            }

            @Override
            public TransportResult delete(String targetUrl) {
                return TransportResult.http(200);
            }
        });
        KeepADBPreferences.setRegisterWebhookUrl(context, URL);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
    }

    @After
    public void tearDown() {
        CountDownLatch blocker = gate;
        if (blocker != null) blocker.countDown();
        KeepADBEndpointCoordinator.resetForTesting();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
        KeepADB.resetForTesting();
    }

    private void activate() {
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 5555).commit();
        KeepADBFixedPort.record(context, FixedPortResult.active(5555), false);
    }

    @Test
    public void aFixedPortChangeDuringABlockedPost_isReportedAfterIt() throws Exception {
        gate = new CountDownLatch(1);
        KeepADBRegisterClient.updateEndpointAsync(context, HOST, TLS_PORT);
        assertTrue(firstPostStarted.await(5, TimeUnit.SECONDS));
        assertFalse("the first POST carries the old state", sent.get(0).contains("fixed_endpoint"));

        // The port becomes active while that POST hangs; its resync is dropped (POST in flight).
        activate();
        KeepADBRegisterClient.requestResyncAsync(context);
        ShadowLooper.idleMainLooper(KeepADBRegisterClient.RESYNC_DEBOUNCE_MS + 100,
                TimeUnit.MILLISECONDS);
        assertEquals(1, sent.size());

        gate.countDown();
        waitUntil(() -> sent.size() >= 2);
        String second = sent.get(1);
        assertTrue(second, second.contains("\"endpoint\":\"192.168.1.50:41234\""));
        assertTrue(second, second.contains("\"fixed_endpoint\":\"192.168.1.50:5555\""));
        assertTrue(second, second.contains("\"fixed_transport\":\"tcp-unencrypted\""));
    }

    @Test
    public void deduplication_includesTheFixedPortRevision() throws Exception {
        KeepADBRegisterClient.updateEndpointAsync(context, HOST, TLS_PORT);
        waitUntil(() -> sent.size() == 1 && "192.168.1.50:41234".equals(
                WebhookReportPrefs.getWebhookLastReportedEndpoint(context)));
        KeepADBRegisterClientResetRule.awaitIdle();
        KeepADBRegisterClient.updateEndpointAsync(context, HOST, TLS_PORT);
        KeepADBRegisterClientResetRule.awaitIdle();
        assertEquals("an unchanged state is not sent again", 1, sent.size());

        activate();
        KeepADBRegisterClient.updateEndpointAsync(context, HOST, TLS_PORT);
        waitUntil(() -> sent.size() == 2);
        assertTrue(sent.get(1).contains("fixed_endpoint"));
        KeepADBRegisterClientResetRule.awaitIdle();

        KeepADBFixedPort.record(context, FixedPortResult.teardownOk(5555), true);
        KeepADBRegisterClient.updateEndpointAsync(context, HOST, TLS_PORT);
        waitUntil(() -> sent.size() == 3);
        assertFalse("after the teardown the receiver hears the plain event again",
                sent.get(2).contains("fixed_endpoint"));
    }

    private static void waitUntil(Callable<Boolean> condition) throws Exception {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper(Duration.ofMillis(500).toMillis(), TimeUnit.MILLISECONDS);
            if (Boolean.TRUE.equals(condition.call())) return;
            Thread.sleep(10L);
        }
        throw new AssertionError("Condition not met within 5000ms");
    }
}
