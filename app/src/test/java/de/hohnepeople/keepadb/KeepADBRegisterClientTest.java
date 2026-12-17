package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBRegisterClientTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private ServerSocket testServer;
    private int testServerPort;
    private Thread serverThread;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final List<String> recordedRequests = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger responseCode = new AtomicInteger(200);

    @Before
    public void setUp() throws Exception {
        clearPreferences();
        KeepADBRegisterClient.resetHttpTransport();
        KeepADBRegisterClient.resetForTesting();
        KeepADB.resetForTesting();
        testServer = new ServerSocket(0);
        testServerPort = testServer.getLocalPort();
        running.set(true);
        recordedRequests.clear();
        responseCode.set(200);

        serverThread = new Thread(() -> {
            while (running.get() && !testServer.isClosed()) {
                try (Socket socket = testServer.accept()) {
                    socket.setSoTimeout(2000);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    String line = reader.readLine();
                    if (line != null) {
                        recordedRequests.add(line);
                    }
                    int contentLength = 0;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        if (line.toLowerCase().startsWith("content-length:")) {
                            contentLength = Integer.parseInt(line.substring(15).trim());
                        }
                    }
                    if (contentLength > 0) {
                        char[] bodyChars = new char[contentLength];
                        int read = reader.read(bodyChars, 0, contentLength);
                        if (read > 0) {
                            recordedRequests.add(new String(bodyChars, 0, read));
                        }
                    }
                    OutputStream out = socket.getOutputStream();
                    int code = responseCode.get();
                    String statusText = (code == 200) ? "OK" : "Error";
                    String response = "HTTP/1.1 " + code + " " + statusText + "\r\nContent-Length: 0\r\n\r\n";
                    out.write(response.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                } catch (Exception ignored) {
                }
            }
        });
        serverThread.start();
    }

    @After
    public void tearDown() {
        running.set(false);
        if (testServer != null) {
            try {
                testServer.close();
            } catch (Exception ignored) {
            }
        }
        if (serverThread != null) {
            serverThread.interrupt();
        }
        clearPreferences();
        KeepADBRegisterClient.resetHttpTransport();
        KeepADBRegisterClient.resetForTesting();
        KeepADB.resetForTesting();
    }

    private void clearPreferences() {
        Context context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void testPostEndpointSuccess() {
        String url = "http://127.0.0.1:" + testServerPort + "/register";
        boolean success = RegisterTransport.postEndpoint(url, "192.168.1.50:41234").ok;
        assertTrue(success);
        assertFalse(recordedRequests.isEmpty());
        assertTrue(recordedRequests.get(0).startsWith("POST"));
        assertTrue(recordedRequests.toString().contains("192.168.1.50:41234"));
    }

    @Test
    public void testPostEndpointDoesNotLogEndpointInCleartext() {
        ShadowLog.clear();
        String url = "http://127.0.0.1:" + testServerPort + "/register";
        assertTrue(RegisterTransport.postEndpoint(url, "192.168.1.50:41234").ok);
        StringBuilder logged = new StringBuilder();
        for (ShadowLog.LogItem item : ShadowLog.getLogs()) logged.append(item.msg).append('\n');
        assertTrue(logged.toString().contains("returned HTTP 200"));
        assertFalse(logged.toString(), logged.toString().contains("192.168.1.50"));
    }

    @Test
    public void testDeleteEndpointSuccess() {
        String url = "http://127.0.0.1:" + testServerPort + "/register";
        boolean success = RegisterTransport.deleteEndpoint(url).ok;
        assertTrue(success);
        assertFalse(recordedRequests.isEmpty());
        assertTrue(recordedRequests.get(0).startsWith("DELETE"));
    }

    @Test
    public void testPostEndpointFailureOn500() {
        responseCode.set(500);
        String url = "http://127.0.0.1:" + testServerPort + "/register";
        boolean success = RegisterTransport.postEndpoint(url, "192.168.1.50:41234").ok;
        assertFalse(success);
    }

    @Test
    public void testWebhookUrlValidation() {
        assertTrue(WebhookUrlCodec.isValid("http://192.168.1.1:8080/hook"));
        assertTrue(WebhookUrlCodec.isValid("https://example.com/api/register"));
        assertFalse(WebhookUrlCodec.isValid("ftp://example.com"));
        assertFalse(WebhookUrlCodec.isValid("invalid-url"));
        assertFalse(WebhookUrlCodec.isValid(null));
        assertFalse(WebhookUrlCodec.isValid(""));
    }

    @Test
    public void testSanitizeUrl() {
        assertEquals("https://example.com:8443",
                KeepADBRegisterClient.sanitizeUrl("https://user:password@example.com:8443/api/register?token=secret#fragment"));
        // #350: logs now apply the same host rule as the UI, so an IPv4 literal is masked here too.
        assertEquals("http://192.168.*.**:8080",
                KeepADBRegisterClient.sanitizeUrl("http://192.168.1.10:8080/hook?secret=12345"));
        // #350: an IPv6 literal used to reach the log intact -- java.net.URI even threw on an
        // un-encoded zone id, so the whole raw string was replaced by a useless placeholder.
        assertEquals("https://[***]:8443",
                KeepADBRegisterClient.sanitizeUrl("https://user:pw@[fe80::1%eth0]:8443/hook?token=secret"));
        assertEquals("null", KeepADBRegisterClient.sanitizeUrl(null));
        assertEquals("[redacted-url]", KeepADBRegisterClient.sanitizeUrl("not-a-url"));
    }

    @Test
    public void testNetworkSecurityConfigPermitsCleartextTraffic() throws Exception {
        java.nio.file.Path directory = java.nio.file.Paths.get("").toAbsolutePath();
        while (directory != null && !java.nio.file.Files.exists(directory.resolve("settings.gradle"))) {
            directory = directory.getParent();
        }
        if (directory == null) {
            throw new IllegalStateException("Could not locate project root");
        }
        String xml = new String(java.nio.file.Files.readAllBytes(directory.resolve("app/src/main/res/xml/network_security_config.xml")), StandardCharsets.UTF_8);
        assertTrue(xml.contains("<base-config cleartextTrafficPermitted=\"true\">"));
    }

    @Test
    public void testFakeSettingsGatewayDefaultSuccess() {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
        assertFalse(gateway.isEnabled(context));

        boolean ok = gateway.write(context, true);
        assertTrue(ok);
        assertTrue(gateway.isEnabled(context));
        assertEquals(1, gateway.writes.size());
        assertTrue(gateway.writes.get(0));
    }

    @Test
    public void testFakeSettingsGatewayWriteFailureInjection() {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
        gateway.setWriteSuccess(false);

        boolean ok = gateway.write(context, true);
        assertFalse(ok);
        assertFalse(gateway.isEnabled(context));
        assertEquals(1, gateway.writes.size());
        assertTrue(gateway.writes.get(0));

        // State remains false on subsequent read
        assertFalse(gateway.isEnabled(context));

        // Test with initially enabled = true attempting to write false
        KeepADBFakeSettingsGateway gatewayEnabled = new KeepADBFakeSettingsGateway(true);
        gatewayEnabled.setWriteSuccess(false);

        boolean okDisable = gatewayEnabled.write(context, false);
        assertFalse(okDisable);
        assertTrue(gatewayEnabled.isEnabled(context));
        assertEquals(1, gatewayEnabled.writes.size());
        assertFalse(gatewayEnabled.writes.get(0));
    }

    @Test
    public void testKeepADBApplyDesiredStateWithFailingGateway() {
        Context context = ApplicationProvider.getApplicationContext();
        org.robolectric.Shadows.shadowOf((android.app.Application) context)
                .grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);

        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);

        KeepADBFakeSettingsGateway gateway = new KeepADBFakeSettingsGateway(false);
        gateway.setWriteSuccess(false);
        KeepADB.setGatewayForTesting(gateway);

        // Apply toggle ON: gateway rejects the write. #309: this used to return true -- the
        // rejected write was reported to the caller as a successful toggle; it now fails.
        boolean applied = KeepADB.setEnabled(context, true, "test").isSuccess();
        assertFalse(applied);
        assertFalse(KeepADB.isEnabled(context));
        assertEquals(1, gateway.writes.size());
        assertTrue(gateway.writes.get(0));
    }

    @Test
    public void testFakeHttpTransportConfigurationAndRecording() {
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        assertTrue(transport.postJson("http://test.url/post", "{\"key\":\"value\"}", "label").ok);
        assertTrue(transport.delete("http://test.url/delete").ok);

        assertEquals(2, transport.getRequestCount());
        assertEquals("POST", transport.recordedRequests.get(0).method);
        assertEquals("http://test.url/post", transport.recordedRequests.get(0).url);
        assertEquals("{\"key\":\"value\"}", transport.recordedRequests.get(0).payload);
        assertEquals("label", transport.recordedRequests.get(0).logLabel);

        assertEquals("DELETE", transport.recordedRequests.get(1).method);
        assertEquals("http://test.url/delete", transport.recordedRequests.get(1).url);
        assertEquals(transport.recordedRequests.get(1), transport.getLastRequest());

        // Test failure injection for POST
        transport.setPostSuccess(false);
        assertFalse(transport.postJson("http://test.url/post2", "{}", "label2").ok);

        // Test response codes
        transport.setPostResponseCode(500);
        assertEquals(500, transport.getPostResponseCode());
        assertFalse(transport.postJson("http://test.url/post3", "{}", "label3").ok);

        transport.setPostResponseCode(200);
        assertTrue(transport.postJson("http://test.url/post4", "{}", "label4").ok);

        // Test failure injection for DELETE
        transport.setDeleteResponseCode(404);
        assertFalse(transport.delete("http://test.url/delete2").ok);

        // Test callbacks
        AtomicBoolean failureCallbackRan = new AtomicBoolean(false);
        transport.setFailureCallback(() -> failureCallbackRan.set(true));
        transport.setPostSuccess(false);
        transport.postJson("http://test.url/fail", "{}", "fail");
        assertTrue(failureCallbackRan.get());

        List<KeepADBFakeHttpTransport.Request> callbackRequests = new ArrayList<>();
        transport.setRequestCallback(callbackRequests::add);
        transport.setPostSuccess(true);
        transport.postJson("http://test.url/cb", "{\"a\":1}", "cb");
        assertEquals(1, callbackRequests.size());
        assertEquals("http://test.url/cb", callbackRequests.get(0).url);

        // Test simulated latency
        long start = System.currentTimeMillis();
        transport.setSimulatedLatencyMs(30);
        transport.delete("http://test.url/latency");
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed >= 25);

        transport.clearRequests();
        assertEquals(0, transport.getRequestCount());
        assertNull(transport.getLastRequest());
    }

    @Test
    public void testPostEndpointFailureWithFakeTransport() {
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setPostSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        boolean success = RegisterTransport.postEndpoint("http://test.url/register", "192.168.1.50:41234").ok;
        assertFalse(success);
        assertEquals(1, transport.getRequestCount());
        assertEquals("POST", transport.getLastRequest().method);
    }

    @Test
    public void testDeleteEndpointFailureWithFakeTransport() {
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        boolean success = RegisterTransport.deleteEndpoint("http://test.url/register").ok;
        assertFalse(success);
        assertEquals(1, transport.getRequestCount());
        assertEquals("DELETE", transport.getLastRequest().method);
    }

    @Test
    public void testUpdateEndpointAsyncFailureUpdatesStatusAndNotifiesListener() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setPostSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        AtomicBoolean listenerNotified = new AtomicBoolean(false);
        RegisterStateNotifier.setListener(() -> listenerNotified.set(true));

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);

        waitUntil(() -> WebhookReportPrefs.WEBHOOK_STATUS_FAILED.equals(
                WebhookReportPrefs.getWebhookLastReportStatus(context)), 3000);

        waitUntil(() -> {
            ShadowLooper.idleMainLooper();
            return listenerNotified.get();
        }, 3000);

        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_FAILED,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertTrue(listenerNotified.get());
        assertEquals(1, transport.getRequestCount());
    }

    /**
     * #552: the actual register-side stale rejection is fixed in {@code phone_register_common.py}
     * (a same-state confirmation is no longer judged solely by cross-clock {@code observed_at}
     * ordering). That fix only helps if the app keeps sending a fresh, ever-advancing
     * {@code observed_at} on every retry of an unchanged endpoint -- if a failed attempt cached
     * and replayed its original timestamp, a genuinely later confirmation could never overtake a
     * host-recorded event with a later clock reading. This locks in the app's half of that
     * contract: a retry of the very same, still-failing endpoint is not a no-op and does not reuse
     * the previous attempt's {@code observed_at}.
     */
    @Test
    public void testFailedRetryOfSameEndpointSendsFreshObservedAtEachTime() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setPostSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBRegisterClient.setCoordinatorEndpointForTesting("192.168.178.24:41649");

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.178.24", 41649);
        waitUntil(() -> transport.getRequestCount() >= 1, 3000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        Thread.sleep(5);

        // #866: a failed POST never marks the endpoint as registered; the scheduled retry for the
        // exact same, still-unchanged host:port re-sends its own event.
        ShadowLooper.idleMainLooper(5_000L, TimeUnit.MILLISECONDS);
        waitUntil(() -> transport.getRequestCount() >= 2, 3000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals(2, transport.getRequestCount());
        String firstObservedAt = extractObservedAt(transport.recordedRequests.get(0).payload);
        String secondObservedAt = extractObservedAt(transport.recordedRequests.get(1).payload);
        assertNotNull(firstObservedAt);
        assertNotNull(secondObservedAt);
        assertTrue("retry must not resend the first attempt's observed_at ("
                        + firstObservedAt + " vs " + secondObservedAt + ")",
                java.time.Instant.parse(secondObservedAt).isAfter(java.time.Instant.parse(firstObservedAt)));
        // Both attempts still describe the exact same endpoint -- only the timestamp advances.
        assertTrue(transport.recordedRequests.get(0).payload.contains("192.168.178.24:41649"));
        assertTrue(transport.recordedRequests.get(1).payload.contains("192.168.178.24:41649"));
    }

    private static String extractObservedAt(String json) {
        if (json == null) return null;
        java.util.regex.Matcher matcher =
                java.util.regex.Pattern.compile("\"observed_at\":\"([^\"]+)\"").matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    @Test
    public void testMarkUnavailableAsyncFailureUpdatesStatusAndNotifiesListener() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        WebhookReportPrefs.setWebhookLastReportStatus(context, WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        AtomicBoolean listenerNotified = new AtomicBoolean(false);
        RegisterStateNotifier.setListener(() -> listenerNotified.set(true));

        KeepADBRegisterClient.markUnavailableAsync(context);

        waitUntil(() -> WebhookReportPrefs.WEBHOOK_STATUS_FAILED.equals(
                WebhookReportPrefs.getWebhookLastReportStatus(context)), 3000);

        waitUntil(() -> {
            ShadowLooper.idleMainLooper();
            return listenerNotified.get();
        }, 3000);

        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_FAILED,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertTrue(listenerNotified.get());
        assertEquals(1, transport.getRequestCount());
    }

    /**
     * #562: the coordinated retry staffing agreed in the issue -- immediate first attempt, then
     * 5s/10s/15s/30s/1min/3min after each consecutive failure, settling into a 5min ceiling. Uses
     * the injectable {@code markUnavailableNowForTesting} clock (#576 part B: this in-memory gate
     * has its own monotonic seam, separate from the persisted #317 pending-cleanup backoff's
     * wall-clock seam) instead of real sleeps, so the whole progression runs instantly.
     */
    @Test
    public void testMarkUnavailableAsyncRetryFollowsApprovedBackoffStaffing() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        long t0 = 1_000_000_000L;
        // #576 part B: this in-memory-only #562 gate now uses its own monotonic clock seam,
        // separate from the persisted pending-cleanup queue's wall-clock seam.
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t0);

        // First attempt for a newly-unavailable endpoint is immediate, regardless of backoff.
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(1, transport.getRequestCount());
        assertEquals(1, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());
        long[] expectedBackoffsMs = {5_000L, 10_000L, 15_000L, 30_000L, 60_000L, 180_000L};
        long expectedNextAt = t0 + expectedBackoffsMs[0];
        assertEquals(expectedNextAt, KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());

        long now = t0;
        int expectedRequestCount = 1;
        for (int i = 0; i < expectedBackoffsMs.length; i++) {
            // Repeated calls inside the current backoff window must not re-issue the DELETE --
            // this is exactly the request storm #562 reports (51 failures, mostly ~60s apart).
            KeepADBRegisterClient.setMarkUnavailableNowForTesting(now);
            KeepADBRegisterClient.markUnavailableAsync(context);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            assertEquals("no retry before backoff #" + i + " elapses",
                    expectedRequestCount, transport.getRequestCount());

            KeepADBRegisterClient.setMarkUnavailableNowForTesting(now + expectedBackoffsMs[i] - 1);
            KeepADBRegisterClient.markUnavailableAsync(context);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            assertEquals("no retry 1ms before backoff #" + i + " elapses",
                    expectedRequestCount, transport.getRequestCount());

            now = now + expectedBackoffsMs[i];
            KeepADBRegisterClient.setMarkUnavailableNowForTesting(now);
            KeepADBRegisterClient.markUnavailableAsync(context);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            expectedRequestCount++;
            assertEquals("retry fires once its backoff elapses",
                    expectedRequestCount, transport.getRequestCount());
            assertEquals(i + 2, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());

            long nextBackoffMs = (i + 1 < expectedBackoffsMs.length)
                    ? expectedBackoffsMs[i + 1]
                    : 300_000L; // 5min ceiling once the table is exhausted (#562).
            assertEquals(now + nextBackoffMs,
                    KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());
        }

        // One more failure beyond the table: settles into the flat 5min ceiling, not a further
        // escalation and not an unbounded/age-based cutoff.
        now = now + 300_000L;
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(now);
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        expectedRequestCount++;
        assertEquals(expectedRequestCount, transport.getRequestCount());
        assertEquals(now + 300_000L, KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());
    }

    /**
     * #562: once the register actually confirms the DELETE, the retry counter must not linger --
     * a later, independent unavailability must again get its immediate first attempt rather than
     * inheriting a stale backoff from an unrelated earlier failure sequence.
     */
    @Test
    public void testMarkUnavailableAsyncRetryResetsAfterSuccessfulCleanup() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        long t0 = 2_000_000_000L;
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t0);
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(1, transport.getRequestCount());
        assertEquals(1, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());

        // The next attempt (once its backoff has elapsed) succeeds.
        transport.setDeleteSuccess(true);
        long t1 = t0 + 5_000L;
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t1);
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(2, transport.getRequestCount());
        assertEquals(0, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());
        assertEquals(0L, KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());

        // A brand-new registration/unavailability cycle afterwards is not throttled by the
        // resolved, unrelated earlier sequence.
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.60:9000");
        KeepADBRegisterClient.setWlanStateForTesting("http://fake.url/register", "192.168.1.60:9000");
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(3, transport.getRequestCount());
        assertEquals(1, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());
    }

    /**
     * #562: a confirmed new registration must never be blocked or overridden by a stale
     * "unavailable" retry that is still waiting out its own backoff for the previous resource.
     */
    @Test
    public void testMarkUnavailableAsyncRetryDoesNotBlockNewRegistration() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        long t0 = 3_000_000_000L;
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t0);
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(1, transport.getRequestCount());
        assertTrue(KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting() > t0);

        // The device reconnects while still inside the pending-DELETE backoff window: the new
        // registration must go through unaffected by the still-open retry gate.
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 55555);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals("192.168.1.50:55555", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        // The stale retry state for the old resource must be cleared by the confirmed
        // registration, not left to fire a delayed DELETE against the now-live endpoint.
        assertEquals(0, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());
        assertEquals(0L, KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());
    }

    @Test
    public void testInFlightUpdateSupersededByNewerUpdate() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        CountDownLatch firstRequestStarted = new CountDownLatch(1);
        CountDownLatch canFinishFirstRequest = new CountDownLatch(1);

        transport.setRequestCallback(req -> {
            if (req.payload != null && req.payload.contains("41234")) {
                firstRequestStarted.countDown();
                try {
                    canFinishFirstRequest.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        // Trigger in-flight POST with port 41234
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);
        assertTrue(firstRequestStarted.await(3, TimeUnit.SECONDS));

        // While first POST is in-flight, trigger newer update with port 41235
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41235);

        // Allow first in-flight POST to finish
        canFinishFirstRequest.countDown();

        // Wait until second update completes
        waitUntil(() -> "192.168.1.50:41235".equals(
                WebhookReportPrefs.getWebhookLastReportedEndpoint(context)), 3000);

        ShadowLooper.idleMainLooper();

        // Verify the final registered endpoint is the newer one (41235), not the stale one (41234)
        assertEquals("192.168.1.50:41235", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
        assertEquals("192.168.1.50:41235", WebhookReportPrefs.getWebhookLastReportedEndpoint(context));
    }



    @Test
    public void testInFlightUpdateSupersededByDisconnect() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String targetUrl = "http://fake.url/register/" + testServerPort;
        KeepADBPreferences.setRegisterWebhookUrl(context, targetUrl);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        CountDownLatch firstRequestStarted = new CountDownLatch(1);
        CountDownLatch canFinishFirstRequest = new CountDownLatch(1);
        CountDownLatch deleteRequestStarted = new CountDownLatch(1);
        CountDownLatch deregistrationNotified = new CountDownLatch(1);

        RegisterStateNotifier.setListener(() -> {
            if (WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED.equals(
                    WebhookReportPrefs.getWebhookLastReportStatus(context))) {
                deregistrationNotified.countDown();
            }
        });

        transport.setRequestCallback(req -> {
            if ("POST".equals(req.method) && req.payload != null && req.payload.contains("41234")) {
                firstRequestStarted.countDown();
                try {
                    canFinishFirstRequest.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            } else if ("DELETE".equals(req.method)
                    && targetUrl.equals(req.url)) {
                deleteRequestStarted.countDown();
            }
        });

        try {
            // Trigger in-flight POST with port 41234
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);
            assertTrue(firstRequestStarted.await(3, TimeUnit.SECONDS));

            // While first POST is still in-flight, disconnect/turn off wireless debugging
            KeepADBRegisterClient.markUnavailableAsync(context);

            // Allow first in-flight POST to finish
            canFinishFirstRequest.countDown();

            // Synchronize on the operation itself, then on its terminal state. A request is
            // recorded before its transport call returns, so request count alone is not a
            // completion signal.
            assertTrue(deleteRequestStarted.await(3, TimeUnit.SECONDS));
            awaitMainLooperSignal(deregistrationNotified, 3000);

            // Verify the in-flight update did not revive the endpoint after disconnect
            assertNull(KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
            assertNull(WebhookReportPrefs.getWebhookLastReportedEndpoint(context));
            assertNull(KeepADBRegisterClient.getLastRegisteredUrlForTesting());
            assertNull(WebhookReportPrefs.getWebhookLastReportedUrl(context));
            List<KeepADBFakeHttpTransport.Request> requests;
            synchronized (transport.recordedRequests) {
                requests = new ArrayList<>(transport.recordedRequests);
            }
            assertEquals(2, requests.size());
            KeepADBFakeHttpTransport.Request updateRequest = null;
            KeepADBFakeHttpTransport.Request disconnectRequest = null;
            for (KeepADBFakeHttpTransport.Request request : requests) {
                if ("POST".equals(request.method) && request.payload != null
                        && request.payload.contains("41234")) {
                    updateRequest = request;
                } else if ("DELETE".equals(request.method)
                        && targetUrl.equals(request.url)) {
                    disconnectRequest = request;
                }
            }
            assertNotNull(updateRequest);
            assertEquals(targetUrl, updateRequest.url);
            // #539: contract-v2 event. method/endpoint keep their pre-v2 place so the register's
            // legacy projection is unchanged; the remaining fields are additive.
            assertTrue(updateRequest.payload.contains("\"contract_version\":2"));
            assertTrue(updateRequest.payload.contains("\"method\":\"wlan-adb\""));
            assertTrue(updateRequest.payload.contains("\"endpoint\":\"192.168.1.50:41234\""));
            assertTrue(updateRequest.payload.contains("\"event_id\":\""
                    + KeepADBRegisterPayload.eventIdFor("wlan-adb", "192.168.1.50:41234", true)
                    + "\""));
            assertNotNull(disconnectRequest);
            assertEquals(targetUrl, disconnectRequest.url);
            assertNull(disconnectRequest.payload);
            assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED,
                    WebhookReportPrefs.getWebhookLastReportStatus(context));
            assertFalse(KeepADBRegisterClient.isWlanUpdateInFlightForTesting());
        } finally {
            // Do not leave the blocked worker or a test listener behind when an assertion fails.
            canFinishFirstRequest.countDown();
            RegisterStateNotifier.clearListener();
        }
    }



    @Test
    public void testMarkUnavailableAsyncWhenNothingRegisteredOrInFlightIsNoOp() {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        KeepADBRegisterClient.markUnavailableAsync(context);

        assertEquals(0, transport.getRequestCount());
        assertNull(KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    /**
     * #831: when the persisted report status is deregistered or the last reported endpoint is empty/blank,
     * markUnavailableAsync must treat it as having no prior registration and remain a no-op instead of
     * queueing a redundant DELETE transaction.
     */
    @Test
    public void testMarkUnavailableAsyncWhenDeregisteredOrBlankEndpointIsNoOp() {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportStatus(context, WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED);
        WebhookReportPrefs.setWebhookLastReportedAtNow(context);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        KeepADBRegisterClient.markUnavailableAsync(context);

        assertEquals(0, transport.getRequestCount());
        assertNull(KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    @Test
    public void testDefaultHttpTransportPostFailureOnUnreachableHost() {
        String url = "http://127.0.0.1:1/register";
        boolean success = RegisterTransport.postEndpoint(url, "192.168.1.50:41234").ok;
        assertFalse(success);
    }

    @Test
    public void testDefaultHttpTransportDeleteFailureOn500() {
        responseCode.set(500);
        String url = "http://127.0.0.1:" + testServerPort + "/register";
        boolean success = RegisterTransport.deleteEndpoint(url).ok;
        assertFalse(success);
    }

    /**
     * #576 (NET-01 / part A) main criterion: a migration whose old-URL DELETE succeeds but is
     * then superseded by a second, overtaking migration (different webhook URL dispatched while
     * the first DELETE is still in flight) must not leave the first migration's old URL looking
     * "still registered" for the second migration to redundantly delete again -- the device log
     * in the issue showed exactly this as two successful DELETEs 13-14ms apart for one event.
     */
    @Test
    public void testOvertakingUpdatesWithDifferentUrlsRecordSingleDeleteOfOldUrl() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url1 = "http://register.example/register/dev1";
        String url2 = "http://register.example/register/dev2";
        String url3 = "http://register.example/register/dev3";

        KeepADBPreferences.setRegisterWebhookUrl(context, url1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        // Establish the initial confirmed registration at url1.
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(url1, KeepADBRegisterClient.getLastRegisteredUrlForTesting());

        CountDownLatch deleteStarted = new CountDownLatch(1);
        CountDownLatch canFinishDelete = new CountDownLatch(1);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && url1.equals(req.url)) {
                deleteStarted.countDown();
                try {
                    canFinishDelete.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        // Migrate to url2: this dispatches the DELETE of url1 first, and blocks it in flight.
        KeepADBPreferences.setRegisterWebhookUrl(context, url2);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.11", 41001);
        assertTrue(deleteStarted.await(3, TimeUnit.SECONDS));

        // While that DELETE is still in flight, the webhook URL changes again and a second,
        // overtaking migration is dispatched -- exactly the "two overtaking updateEndpointAsync
        // calls with different webhook URLs" scenario from the issue.
        KeepADBPreferences.setRegisterWebhookUrl(context, url3);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.12", 41002);

        canFinishDelete.countDown();

        waitUntil(() -> url3.equals(KeepADBRegisterClient.getLastRegisteredUrlForTesting()), 3000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        long deleteCountForUrl1;
        synchronized (transport.recordedRequests) {
            deleteCountForUrl1 = transport.recordedRequests.stream()
                    .filter(r -> "DELETE".equals(r.method) && url1.equals(r.url))
                    .count();
        }
        assertEquals("a confirmed DELETE of the superseded old URL must be booked immediately, "
                        + "so the next migration does not see it as still registered and "
                        + "redundantly delete it again",
                1, deleteCountForUrl1);
        assertEquals("192.168.1.12:41002", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    /**
     * Gegenprobe A: verifies the guard the NET-01 bookkeeping relies on
     * ({@code oldUrl.equals(lastRegisteredUrl)} right before writing, not the value read at the
     * start of the transaction) directly. Reaching this ordering through the public API alone is
     * structurally impossible -- the single-threaded EXECUTOR never lets a second real
     * transaction complete while this DELETE is still in flight, since any competing dispatch is
     * simply queued behind it (see the "Gruen-Frage" writeup in the issue pass report for the
     * full argument) -- so this drives the guard with the test-only opGen/state seams instead of
     * a second real transaction.
     */
    @Test
    public void testStaleDeleteConfirmationDoesNotOverwriteADifferentCurrentRegistration()
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url1 = "http://register.example/register/dev1";
        String url2 = "http://register.example/register/dev2";
        String newerUrl = "http://register.example/register/newer";
        String newerEndpoint = "192.168.9.9:9999";

        KeepADBPreferences.setRegisterWebhookUrl(context, url1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(url1, KeepADBRegisterClient.getLastRegisteredUrlForTesting());

        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && url1.equals(req.url)) {
                // Model "a different, already-confirmed registration took over while this DELETE
                // was still in flight, and this migration is now superseded" directly: bump the
                // opGen and install a different registered state without dispatching a second
                // real transaction, since the single-threaded EXECUTOR structurally prevents one
                // from ever completing before this DELETE returns.
                KeepADBRegisterClient.bumpOpGenerationForTesting();
                KeepADBRegisterClient.setWlanStateForTesting(newerUrl, newerEndpoint);
            }
        });

        KeepADBPreferences.setRegisterWebhookUrl(context, url2);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.11", 41001);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals("a confirmed deletion of a now-superseded URL must not clear a different, "
                        + "already-registered resource",
                newerUrl, KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        assertEquals(newerEndpoint, KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    /**
     * #671: a generation change during the primary WLAN POST must abort the transaction before
     * any secondary transport (here VPN) is sent. The VPN transport is made verifiable through a
     * VPN network with a reachable ADB port and accepted by the server through the existing
     * {@code setServerSupportedMethodsForTesting} seam (production is shielded by
     * SERVER_SUPPORTED_METHODS, which only lists wlan-adb).
     */
    @Test
    public void testGenerationChangeDuringPrimaryPostSkipsSecondaryTransports() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register/dev1";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBRegisterPayload.setServerSupportedMethodsForTesting(
                new java.util.HashSet<>(java.util.Arrays.asList("wlan-adb", "vpn-adb")));
        try {
            setSecondaryTransportVerifiedForTesting(context, true);
            KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
            KeepADBRegisterClient.setHttpTransport(transport);
            transport.setRequestCallback(req -> {
                if ("POST".equals(req.method) && req.payload != null
                        && req.payload.contains("wlan-adb")) {
                    // Model "a disconnect/newer endpoint superseded this operation while the
                    // primary POST was in flight".
                    KeepADBRegisterClient.bumpOpGenerationForTesting();
                }
            });

            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
            KeepADBRegisterClient.awaitIdleForTesting(3000);

            assertEquals("only the primary POST may have been sent", 1, transport.getRequestCount());
            assertNull("a superseded transaction must not move the registered state",
                    KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        } finally {
            setSecondaryTransportVerifiedForTesting(context, false);
            KeepADBRegisterPayload.setServerSupportedMethodsForTesting(null);
        }
    }

    /** Control for the #671 test: without a generation change the VPN report really is sent, so
     * the test above cannot pass merely because the secondary path is unreachable. */
    @Test
    public void testSecondaryTransportIsSentWhenOperationStaysCurrent() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register/dev1";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBRegisterPayload.setServerSupportedMethodsForTesting(
                new java.util.HashSet<>(java.util.Arrays.asList("wlan-adb", "vpn-adb")));
        try {
            setSecondaryTransportVerifiedForTesting(context, true);
            KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
            KeepADBRegisterClient.setHttpTransport(transport);

            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
            KeepADBRegisterClient.awaitIdleForTesting(3000);

            assertEquals(2, transport.getRequestCount());
            assertTrue(transport.getLastRequest().payload.contains("vpn-adb"));
            assertEquals(url, KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        } finally {
            setSecondaryTransportVerifiedForTesting(context, false);
            KeepADBRegisterPayload.setServerSupportedMethodsForTesting(null);
        }
    }

    /**
     * #701: the commit monitor only commits state. No request -- the cleanup flush, the old-URL
     * DELETE, the primary POST, a secondary transport, the markUnavailable DELETE or the
     * unregister DELETE -- may run while the register thread holds the class monitor, or every
     * other register call and every reader of the report state would block behind a slow host.
     * Asserted inside the transport, on the thread that performs each request.
     */
    @Test
    public void testNoRequestRunsWhileTheClassMonitorIsHeld() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url1 = "http://register.example/register/dev1";
        String url2 = "http://register.example/register/dev2";
        String stale = "http://stale.example/register";
        KeepADBPreferences.setRegisterWebhookUrl(context, url1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        PendingWebhookCleanupStore.add(context, stale);
        KeepADBRegisterPayload.setServerSupportedMethodsForTesting(
                new java.util.HashSet<>(java.util.Arrays.asList("wlan-adb", "vpn-adb")));
        List<String> requests = Collections.synchronizedList(new ArrayList<>());
        List<String> madeWhileHoldingTheMonitor = Collections.synchronizedList(new ArrayList<>());
        try {
            setSecondaryTransportVerifiedForTesting(context, true);
            KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
            // The stale cleanup stays unreachable, so it is queued again for every transaction.
            transport.setFailingUrl(stale);
            transport.setRequestCallback(req -> {
                boolean vpn = req.payload != null && req.payload.contains("vpn-adb");
                requests.add(req.method + " " + req.url + (vpn ? " vpn" : ""));
                if (Thread.holdsLock(KeepADBRegisterClient.class)) {
                    madeWhileHoldingTheMonitor.add(req.toString());
                }
            });
            KeepADBRegisterClient.setHttpTransport(transport);

            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            KeepADBPreferences.setRegisterWebhookUrl(context, url2);
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.11", 41001);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            // Let the unreachable stale cleanup fall due again, so that the flush of the two
            // delete transactions below really sends its request as well.
            long wallClock = System.currentTimeMillis();
            KeepADBRegisterClient.setPendingCleanupNowForTesting(wallClock + 60_000L);
            KeepADBRegisterClient.markUnavailableAsync(context);
            KeepADBRegisterClient.awaitIdleForTesting(3000);
            KeepADBRegisterClient.setPendingCleanupNowForTesting(wallClock + 400_000L);
            KeepADBRegisterClient.unregisterAndDisableAsync(context);
            KeepADBRegisterClient.awaitIdleForTesting(3000);

            assertEquals("the stale cleanup was attempted by the first update and by both delete transactions", 3L,
                    requests.stream().filter(r -> r.equals("DELETE " + stale)).count());
            for (String expected : new String[] {"DELETE " + stale, "POST " + url1,
                    "POST " + url1 + " vpn", "DELETE " + url1, "POST " + url2,
                    "POST " + url2 + " vpn", "DELETE " + url2}) {
                assertTrue("the scenario must exercise '" + expected + "': " + requests,
                        requests.contains(expected));
            }
            assertTrue("the scenario must have run the whole sequence: " + requests,
                    requests.size() >= 10);
            assertEquals("no request may be made inside the class monitor",
                    new ArrayList<String>(), new ArrayList<>(madeWhileHoldingTheMonitor));
        } finally {
            setSecondaryTransportVerifiedForTesting(context, false);
            KeepADBRegisterPayload.setServerSupportedMethodsForTesting(null);
        }
    }

    /**
     * #701: a legacy pending entry may still carry userinfo and a token. Every line the retry
     * record writes about it -- the DELETE failures and the drop once the budget is used up --
     * must be redacted, and the entry's own key in the preferences file is the only place its raw
     * text lives.
     */
    @Test
    public void testDroppedLegacyCredentialCleanupIsLoggedWithoutItsCredentials() {
        Context context = ApplicationProvider.getApplicationContext();
        String legacy = "http://admin:secret@legacy.example/register?token=abc";
        PendingWebhookCleanupStore.add(context, legacy);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);
        ShadowLog.clear();

        for (long now : new long[] {1_000L, 31_000L, 91_000L}) {
            KeepADBRegisterClient.setPendingCleanupNowForTesting(now);
            KeepADBRegisterClient.flushPendingCleanupsForTesting(context);
        }

        boolean droppedLineSeen = false;
        for (ShadowLog.LogItem item : ShadowLog.getLogs()) {
            String line = String.valueOf(item.msg);
            if (line.contains("Dropping pending register cleanup (attempt_limit)")) {
                droppedLineSeen = true;
            }
            for (String secret : new String[] {"admin", "secret", "token", "abc"}) {
                assertFalse("log line leaks '" + secret + "': " + line, line.contains(secret));
            }
        }
        assertTrue("the drop must be logged", droppedLineSeen);
        assertTrue(PendingWebhookCleanupStore.get(context).isEmpty());
    }

    // ---- #701: an older operation never overwrites or outlives a newer registration. ----

    private static final String URL1 = "http://register.example/register/dev1";
    private static final String URL2 = "http://register.example/register/dev2";

    /**
     * Registers at {@link #URL1}, blocks the register thread inside a further update, queues the
     * two given operations behind it (the second supersedes the first) and lets everything run.
     * Returns what was sent after the first registration, as {@code METHOD url} lines.
     */
    private List<String> requestsOfAnOperationSupersededWhileQueued(Context context,
            Runnable staleOperation, Runnable newerOperation) throws Exception {
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(URL1, KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        transport.clearRequests();

        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        transport.setRequestCallback(req -> {
            if ("POST".equals(req.method) && req.payload != null && req.payload.contains("41001")) {
                blockerStarted.countDown();
                try {
                    releaseBlocker.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });
        try {
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41001);
            assertTrue(blockerStarted.await(3, TimeUnit.SECONDS));
            staleOperation.run();
            newerOperation.run();
        } finally {
            releaseBlocker.countDown();
        }
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        List<String> requests = new ArrayList<>();
        synchronized (transport.recordedRequests) {
            for (KeepADBFakeHttpTransport.Request request : transport.recordedRequests) {
                requests.add(request.method + " " + request.url);
            }
        }
        return requests;
    }

    private static void assertOnlyTheBlockerAndTheNewerPostWereSent(List<String> requests) {
        assertEquals("the superseded operation must send nothing, not even a cleanup",
                java.util.Arrays.asList("POST " + URL1, "POST " + URL1), requests);
    }

    @Test
    public void testQueuedUpdateSupersededBeforeItStartsSendsNothing() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        // The user switches the webhook to another URL and back while the thread is busy. The
        // first switch would DELETE the live registration if it still ran.
        List<String> requests = requestsOfAnOperationSupersededWhileQueued(context, () -> {
            KeepADBPreferences.setRegisterWebhookUrl(context, URL2);
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41002);
        }, () -> {
            KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41003);
        });

        assertOnlyTheBlockerAndTheNewerPostWereSent(requests);
        assertEquals("192.168.1.10:41003", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    @Test
    public void testQueuedDisconnectSupersededBeforeItStartsSendsNoDelete() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        List<String> requests = requestsOfAnOperationSupersededWhileQueued(context,
                () -> KeepADBRegisterClient.markUnavailableAsync(context),
                () -> KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41002));

        assertOnlyTheBlockerAndTheNewerPostWereSent(requests);
        assertEquals("192.168.1.10:41002", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    @Test
    public void testQueuedUnregisterSupersededBeforeItStartsSendsNoDelete() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        List<String> requests = requestsOfAnOperationSupersededWhileQueued(context,
                () -> KeepADBRegisterClient.unregisterAndDisableAsync(context),
                () -> KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41002));

        assertOnlyTheBlockerAndTheNewerPostWereSent(requests);
        assertEquals("192.168.1.10:41002", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
    }

    /**
     * An update superseded while its old-URL DELETE was in flight must stop right there. If it went
     * on it would register the endpoint at its own, already outdated target -- a registration
     * nobody would ever clean up, because the newer operation only knows the URL it moves to.
     */
    @Test
    public void testSupersededMigrationNeverPostsToItsOwnTargetAfterItsOldUrlDelete()
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url3 = "http://register.example/register/dev3";
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        CountDownLatch deleteStarted = new CountDownLatch(1);
        CountDownLatch releaseDelete = new CountDownLatch(1);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && URL1.equals(req.url)) {
                deleteStarted.countDown();
                try {
                    releaseDelete.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });
        try {
            KeepADBPreferences.setRegisterWebhookUrl(context, URL2);
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.11", 41001);
            assertTrue(deleteStarted.await(3, TimeUnit.SECONDS));
            KeepADBPreferences.setRegisterWebhookUrl(context, url3);
            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.12", 41002);
        } finally {
            releaseDelete.countDown();
        }
        waitUntil(() -> url3.equals(KeepADBRegisterClient.getLastRegisteredUrlForTesting()), 3000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        synchronized (transport.recordedRequests) {
            for (KeepADBFakeHttpTransport.Request request : transport.recordedRequests) {
                assertFalse("a superseded migration must not register at its own target: " + request,
                        URL2.equals(request.url));
            }
        }
    }

    /**
     * The commit block guards its own generation: the secondary transports are sent after the
     * primary POST and can take seconds, so the operation may be superseded after the check that
     * precedes them.
     */
    @Test
    public void testUpdateSupersededDuringItsSecondaryTransportsDoesNotCommit() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBRegisterPayload.setServerSupportedMethodsForTesting(
                new java.util.HashSet<>(java.util.Arrays.asList("wlan-adb", "vpn-adb")));
        try {
            setSecondaryTransportVerifiedForTesting(context, true);
            KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
            transport.setRequestCallback(req -> {
                if ("POST".equals(req.method) && req.payload != null
                        && req.payload.contains("vpn-adb")) {
                    KeepADBRegisterClient.bumpOpGenerationForTesting();
                }
            });
            KeepADBRegisterClient.setHttpTransport(transport);

            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
            KeepADBRegisterClient.awaitIdleForTesting(3000);

            assertEquals("the secondary transport was sent while the operation was current", 2,
                    transport.getRequestCount());
            assertNull("a superseded update must not commit its registration",
                    KeepADBRegisterClient.getLastRegisteredUrlForTesting());
            assertNull(WebhookReportPrefs.getWebhookLastReportedUrl(context));
            assertNull(WebhookReportPrefs.getWebhookLastReportedEndpoint(context));
        } finally {
            setSecondaryTransportVerifiedForTesting(context, false);
            KeepADBRegisterPayload.setServerSupportedMethodsForTesting(null);
        }
    }

    /**
     * #707: the same guard covers what the commit block does to the cleanup backlog. The update
     * would queue its unreachable old URL and evict the oldest of four entries together with that
     * entry's retry record; superseded during its secondary transports, it must do none of it.
     */
    @Test
    public void testUpdateSupersededDuringItsSecondaryTransportsDoesNotEvictOrQueue() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        String[] backlog = {"http://e0.example/register", "http://e1.example/register",
                "http://e2.example/register", "http://e3.example/register"};
        String recordKeyPrefix = "register_webhook_pending_cleanup_retry_state:";
        for (String entry : backlog) {
            PendingWebhookCleanupStore.add(context, entry);
            context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE).edit()
                    .putString(recordKeyPrefix + entry, "2,91000,86401000").commit();
        }
        // None of them is due or expired at 1 s, so the flush in front of the update leaves them be.
        KeepADBRegisterClient.setPendingCleanupNowForTesting(1_000L);
        KeepADBRegisterClient.setWlanStateForTesting(URL2, "192.168.1.9:40999");
        KeepADBRegisterPayload.setServerSupportedMethodsForTesting(
                new java.util.HashSet<>(java.util.Arrays.asList("wlan-adb", "vpn-adb")));
        try {
            setSecondaryTransportVerifiedForTesting(context, true);
            KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
            transport.setDeleteSuccess(false);
            transport.setRequestCallback(req -> {
                if ("POST".equals(req.method) && req.payload != null
                        && req.payload.contains("vpn-adb")) {
                    KeepADBRegisterClient.bumpOpGenerationForTesting();
                }
            });
            KeepADBRegisterClient.setHttpTransport(transport);

            KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
            KeepADBRegisterClient.awaitIdleForTesting(3000);

            assertEquals("the old URL's DELETE, the WLAN POST and the VPN POST were sent while the "
                    + "operation was current", 3, transport.getRequestCount());
            assertNull("a superseded update must not commit its registration",
                    WebhookReportPrefs.getWebhookLastReportedUrl(context));
            assertEquals("and must not queue its cleanup, which would evict the oldest entry",
                    java.util.Arrays.asList(backlog),
                    new ArrayList<>(PendingWebhookCleanupStore.get(context)));
            for (String entry : backlog) {
                assertEquals("nor drop a retry record: " + entry, "2,91000,86401000",
                        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                                .getString(recordKeyPrefix + entry, null));
            }
        } finally {
            setSecondaryTransportVerifiedForTesting(context, false);
            KeepADBRegisterPayload.setServerSupportedMethodsForTesting(null);
        }
    }

    @Test
    public void testFailedUpdateSupersededDuringItsPostRecordsNoFailure() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        String statusBefore = WebhookReportPrefs.getWebhookLastReportStatus(context);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setPostSuccess(false);
        transport.setRequestCallback(req -> KeepADBRegisterClient.bumpOpGenerationForTesting());
        KeepADBRegisterClient.setHttpTransport(transport);
        AtomicBoolean listenerNotified = new AtomicBoolean(false);
        RegisterStateNotifier.setListener(() -> listenerNotified.set(true));

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        ShadowLooper.idleMainLooper();

        assertEquals(1, transport.getRequestCount());
        assertEquals("the newer operation owns the status", statusBefore,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertTrue("and the in-flight flag it set", KeepADBRegisterClient.isWlanUpdateInFlightForTesting());
        assertFalse(listenerNotified.get());
    }

    /**
     * A DELETE that succeeds after a newer registration took over must neither clear that
     * registration nor write a "deregistered" report over it.
     */
    @Test
    public void testDeleteSupersededByANewerRegistrationLeavesItAlone() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String newerUrl = "http://register.example/register/newer";
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && URL1.equals(req.url)) {
                KeepADBRegisterClient.bumpOpGenerationForTesting();
                KeepADBRegisterClient.setWlanStateForTesting(newerUrl, "192.168.9.9:9999");
            }
        });

        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals("a confirmed DELETE must not clear a different, newer registration",
                newerUrl, KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        assertEquals("nor report the endpoint as deregistered", WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertEquals(URL1, WebhookReportPrefs.getWebhookLastReportedUrl(context));
    }

    @Test
    public void testFailedDeleteSupersededByANewerOperationBooksNoRetryAndNoFailure() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, URL1);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.10", 41000);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        transport.setDeleteSuccess(false);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method)) {
                KeepADBRegisterClient.bumpOpGenerationForTesting();
            }
        });

        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals("a superseded DELETE must not start the #562 retry gate", 0,
                KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
    }

    /** A VPN next to the WLAN endpoint that answers on the ADB port: the one secondary transport
     * the overview can report; the allowlist seam decides whether it is sent. */
    private static void setSecondaryTransportVerifiedForTesting(Context context, boolean verified)
            throws Exception {
        if (verified) {
            KeepADBVpnTestSupport.deliverVerifiedVpn(context, "192.168.1.10", 41000, "100.101.2.3");
        } else {
            KeepADBVpnTestSupport.resetVerifiedVpn();
        }
    }

    /**
     * #576 (NET-02 / part B): the in-memory #562 retry gate must stay on the monotonic clock even
     * when the wall clock jumps backward (NTP correction, manual change) -- otherwise the gate
     * reads "no time has passed yet" and blocks the next attempt far longer than the real elapsed
     * time justifies. Drives {@code pendingCleanupNowForTesting} (the wall-clock seam, shared with
     * the persisted #317 queue) and {@code markUnavailableNowForTesting} (the monotonic seam)
     * apart to prove the retry gate only reacts to the latter.
     */
    @Test
    public void testMarkUnavailableRetryGateIgnoresBackwardWallClockJump() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        long t0 = 5_000_000_000L;
        KeepADBRegisterClient.setPendingCleanupNowForTesting(t0);
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t0);

        // First attempt: immediate, fails -- schedules the next attempt 5s later on the
        // monotonic clock (backoff table's first entry).
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(1, transport.getRequestCount());
        assertEquals(t0 + 5_000L, KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting());

        // 5 real (monotonic) seconds actually pass...
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(t0 + 5_000L);
        // ...but the wall clock jumps an hour into the past in the meantime (NTP correction). If
        // the gate were still reading the wall clock, "now" would be far earlier than the
        // scheduled nextAttemptAt and the retry would be blocked for another hour of app time.
        KeepADBRegisterClient.setPendingCleanupNowForTesting(t0 - 3_600_000L);

        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals("the backward wall-clock jump must not extend the in-memory #562 gate",
                2, transport.getRequestCount());
    }

    /**
     * #701: no clock seam here. The in-memory #562 gate really runs on the monotonic clock, a
     * retry circle of its own that shares nothing with the wall-clock times of the persisted
     * pending-cleanup record; the seam-driven tests around it cannot see which clock is behind it.
     */
    @Test
    public void testMarkUnavailableGateRunsOnTheMonotonicClockWithoutASeam() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://fake.url/register");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, "http://fake.url/register");
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        long before = android.os.SystemClock.elapsedRealtime();
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        long after = android.os.SystemClock.elapsedRealtime();

        long nextAttemptAt = KeepADBRegisterClient.getMarkUnavailableNextAttemptAtForTesting();
        assertEquals(1, transport.getRequestCount());
        assertTrue("the first retry is due 5s after the monotonic clock, was " + nextAttemptAt
                        + " for a monotonic clock of " + before,
                nextAttemptAt >= before + 5_000L && nextAttemptAt <= after + 5_000L);
    }

    /**
     * #576 part C main criterion: repeated markUnavailableAsync calls reacting to the same
     * disconnect (toggle path, lifecycle observer, service_sync) within milliseconds of each
     * other must coalesce into the single DELETE already queued or running, not each dispatch
     * their own -- the device log in the issue showed two successful DELETEs 13-14ms apart for
     * one manual toggle.
     */
    @Test
    public void testRapidMarkUnavailableCallsCoalesceIntoOneRequest() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register/dev1";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, url);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        KeepADBRegisterClient.setWlanStateForTesting(url, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        CountDownLatch deleteStarted = new CountDownLatch(1);
        CountDownLatch canFinishDelete = new CountDownLatch(1);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && url.equals(req.url)) {
                deleteStarted.countDown();
                try {
                    canFinishDelete.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        KeepADBRegisterClient.markUnavailableAsync(context);
        assertTrue(deleteStarted.await(3, TimeUnit.SECONDS));

        // Two more calls arrive while the first DELETE is still in flight -- the exact request
        // storm the #576 device observation describes.
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.markUnavailableAsync(context);

        canFinishDelete.countDown();
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals(1, transport.getRequestCount());
        assertNull(KeepADBRegisterClient.getLastRegisteredUrlForTesting());
    }

    /**
     * Gegenprobe C: markUnavailableAsync must not be swallowed just because an older,
     * already-superseded DELETE for a different state happens to still be in flight. Race: while
     * the first disconnect's DELETE is still in flight, a new confirmed registration is
     * dispatched, and immediately after it a second disconnect call arrives for that fresh
     * registration -- all three ops queue up behind the first DELETE (single-threaded EXECUTOR).
     * A coalescing flag that only tracks "is *a* markUnavailableAsync DELETE outstanding" (rather
     * than "is it for the *current* registered state") would swallow that second disconnect,
     * leaving the fresh registration recorded as live on the server even though the device
     * actually disconnected again.
     */
    @Test
    public void testMarkUnavailableAsyncForNewerRegistrationIsNotSwallowedByStaleInFlightDelete()
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register/dev1";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, url);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        KeepADBRegisterClient.setWlanStateForTesting(url, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        CountDownLatch deleteStarted = new CountDownLatch(1);
        CountDownLatch canFinishDelete = new CountDownLatch(1);
        AtomicBoolean firstDeleteSeen = new AtomicBoolean(false);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && firstDeleteSeen.compareAndSet(false, true)) {
                deleteStarted.countDown();
                try {
                    canFinishDelete.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        // First disconnect: dispatches the DELETE and blocks it in flight.
        KeepADBRegisterClient.markUnavailableAsync(context);
        assertTrue(deleteStarted.await(3, TimeUnit.SECONDS));

        // While that DELETE is still in flight, the device reconnects with a new endpoint (a
        // genuinely new confirmed registration is queued behind the in-flight DELETE)...
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 55555);
        // ...and immediately disconnects again. This second disconnect must still reach the
        // server once the fresh registration is superseded -- not be swallowed just because the
        // first, now-stale DELETE has not returned yet.
        KeepADBRegisterClient.markUnavailableAsync(context);

        canFinishDelete.countDown();
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        // #1216: the reconnect's POST was superseded before it was sent, so it registered nothing
        // and the second disconnect has nothing to withdraw; only the first DELETE goes out.
        assertEquals("the first DELETE only; the queued POST was never sent",
                1, transport.getRequestCount());
        assertNull("the device disconnected again after the fresh registration -- nothing must "
                        + "be left registered",
                KeepADBRegisterClient.getLastRegisteredUrlForTesting());
    }

    /**
     * unregisterAndDisableAsync is the explicit "turn the feature off" path and must never be
     * coalesced or delayed by the markUnavailableAsync-only in-flight tracking added for part C.
     */
    @Test
    public void testUnregisterAndDisableAsyncIsNotAffectedByMarkUnavailableInFlightTracking()
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register/dev1";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, url);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        KeepADBRegisterClient.setWlanStateForTesting(url, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        CountDownLatch deleteStarted = new CountDownLatch(1);
        CountDownLatch canFinishDelete = new CountDownLatch(1);
        transport.setRequestCallback(req -> {
            if ("DELETE".equals(req.method) && deleteStarted.getCount() > 0) {
                deleteStarted.countDown();
                try {
                    canFinishDelete.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        KeepADBRegisterClient.markUnavailableAsync(context);
        assertTrue(deleteStarted.await(3, TimeUnit.SECONDS));

        // Called while a markUnavailableAsync DELETE is in flight for the same resource: this
        // must still dispatch its own DELETE once it runs, not be coalesced away.
        KeepADBRegisterClient.unregisterAndDisableAsync(context);

        canFinishDelete.countDown();
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals(2, transport.getRequestCount());
        assertNull(KeepADBRegisterClient.getLastRegisteredUrlForTesting());
    }

    @Test
    public void queryOnlyWebhookUrlChangeKeepsOldUrlPendingCleanup() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String oldUrl = "https://example.com/register?device=phone";
        String newUrl = "https://example.com/register?device=tablet";
        KeepADBPreferences.setRegisterWebhookUrl(context, newUrl);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportedUrl(context, oldUrl);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "192.168.1.50:41234");
        KeepADBRegisterClient.setWlanStateForTesting(oldUrl, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        transport.setPostSuccess(true);
        KeepADBRegisterClient.setHttpTransport(transport);

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertEquals(newUrl, WebhookReportPrefs.getWebhookLastReportedUrl(context));
        assertTrue("query-only change must preserve pending DELETE for old query (#1182)",
                PendingWebhookCleanupStore.get(context).contains(oldUrl));
        assertFalse(PendingCleanupCoordinator.sameRegistrationResource(oldUrl, newUrl));
    }

    @Test
    public void endpointLossDuringDeleteBackoffSupersedesInFlightPost() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBRegisterClient.setMarkUnavailableNowForTesting(1_000L);
        KeepADBRegisterClient.setWlanStateForTesting(url, "192.168.1.50:41234");

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        transport.setDeleteSuccess(false);
        KeepADBRegisterClient.setHttpTransport(transport);

        // Engage DELETE backoff (#562).
        KeepADBRegisterClient.markUnavailableAsync(context);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        assertEquals(1, KeepADBRegisterClient.getMarkUnavailableRetryAttemptsForTesting());

        // Start a new POST and lose the endpoint while it is in flight during DELETE backoff.
        CountDownLatch postStarted = new CountDownLatch(1);
        CountDownLatch releasePost = new CountDownLatch(1);
        transport.setPostSuccess(true);
        transport.setRequestCallback(req -> {
            if ("POST".equals(req.method) && postStarted.getCount() > 0) {
                postStarted.countDown();
                try {
                    releasePost.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            }
        });

        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.51", 41235);
        assertTrue(postStarted.await(3, TimeUnit.SECONDS));

        KeepADBRegisterClient.markUnavailableAsync(context);
        assertFalse("in-flight flag must be cleared on endpoint loss during backoff (#1182)",
                KeepADBRegisterClient.isWlanUpdateInFlightForTesting());

        releasePost.countDown();
        KeepADBRegisterClient.awaitIdleForTesting(3000);

        assertFalse("superseded POST must not commit SUCCESS after endpoint loss (#1182)",
                WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS.equals(
                        WebhookReportPrefs.getWebhookLastReportStatus(context)));
        assertEquals("superseded POST must not overwrite last registered endpoint (#1182)",
                "192.168.1.50:41234", KeepADBRegisterClient.getLastRegisteredEndpointForTesting());
        assertNull("superseded POST cleared dispatch marker because registeredUrl still covers it",
                WebhookReportPrefs.getWebhookDispatchedUrl(context));
    }

    @Test
    public void returningToLastRegisteredEndpointAfterFailedPostReDispatchesAndClosesEpisode()
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String url = "http://register.example/register";
        KeepADBPreferences.setRegisterWebhookUrl(context, url);
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        // 1. E1 succeeds.
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        ShadowLooper.idleMainLooper();
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));

        // 2. E2 fails, opening a failure episode and leaving lastRegisteredEndpoint on E1.
        transport.setPostSuccess(false);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41235);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        ShadowLooper.idleMainLooper();
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_FAILED,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertTrue("failure episode must be open",
                WebhookReportPrefs.getWebhookFailureSince(context) > 0L);

        // 3. adbd returns to E1 while transport recovers: must NOT deduplicate!
        transport.setPostSuccess(true);
        KeepADBRegisterClient.updateEndpointAsync(context, "192.168.1.50", 41234);
        KeepADBRegisterClient.awaitIdleForTesting(3000);
        ShadowLooper.idleMainLooper();

        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_SUCCESS,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        assertEquals("returning to E1 must close the failure episode (#1182)",
                0L, WebhookReportPrefs.getWebhookFailureSince(context));
        assertFalse("retry series must be cancelled (#1182)",
                KeepADBRegisterClient.hasPendingPostRetryForTesting());
    }

    private static void waitUntil(Callable<Boolean> condition, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(condition.call())) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Condition timed out after " + timeoutMs + " ms");
    }

    private static void awaitMainLooperSignal(CountDownLatch signal, long timeoutMs) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (true) {
            ShadowLooper.idleMainLooper();
            long remainingNanos = deadline - System.nanoTime();
            if (remainingNanos <= 0) {
                throw new AssertionError("Signal timed out after " + timeoutMs + " ms");
            }
            if (signal.await(Math.min(remainingNanos, TimeUnit.MILLISECONDS.toNanos(20)),
                    TimeUnit.NANOSECONDS)) {
                return;
            }
        }
    }
}
