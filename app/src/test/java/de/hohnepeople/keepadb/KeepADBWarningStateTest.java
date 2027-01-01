package de.hohnepeople.keepadb;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.PowerManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Real setters, force transitions and persistent display state, in both invariant directions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBWarningStateTest {
    @Rule public final KeepADBNetworkResetRule networkReset = new KeepADBNetworkResetRule();
    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBForceTestSupport.TestClock clock;
    private SharedPreferences prefs() { return context.getSharedPreferences("keepadb_prefs", 0); }
    @Before public void setUp() {
        prefs().edit().clear().commit();
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
        KeepADB.resetForTesting(context);
        KeepADBForceMode.resetForTesting();
        clock = new KeepADBForceTestSupport.TestClock();
        KeepADBForceMode.setClockForTesting(clock);
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), true);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> false);
    }
    @After public void tearDown() {
        KeepADBRegisterClient.resetHttpTransport();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting();
        prefs().edit().clear().commit();
    }
    private KeepADBWarningState.Snapshot snapshot() { return KeepADBWarningState.observe(context); }
    private void dismiss(KeepADBWarningState.Card card) {
        assertTrue(KeepADBWarningState.dismiss(context, card, snapshot()));
    }
    private boolean shown(KeepADBWarningState.Card card) { return snapshot().visible.contains(card); }
    private void http(boolean enabled) {
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://localhost/register/test");
        KeepADBPreferences.setRegisterWebhookEnabled(context, enabled);
    }
    @Test public void warningObservationNeverWaitsForTheEndpointMonitor() throws Exception {
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        java.util.concurrent.CountDownLatch held = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Thread coordinator = new Thread(() -> {
            synchronized (KeepADBEndpointCoordinator.class) {
                held.countDown();
                try { release.await(); } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        java.util.concurrent.ExecutorService reader = java.util.concurrent.Executors.newSingleThreadExecutor();
        coordinator.start();
        try {
            assertTrue(held.await(5, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.Future<KeepADBWarningState.Snapshot> reading = reader.submit(this::snapshot);
            try {
                assertFalse(reading.get(2, java.util.concurrent.TimeUnit.SECONDS).active
                        .contains(KeepADBWarningState.Reason.SYSTEM_PERMISSION));
            } catch (java.util.concurrent.TimeoutException deadlocked) {
                throw new AssertionError("warning observation must not acquire the endpoint monitor", deadlocked);
            }
        } finally {
            release.countDown();
            coordinator.join(5_000);
            reader.shutdownNow();
        }
    }
    @Test public void signaturesSurviveSameStateAndOnlyShrinkOnRemoval() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        http(true);
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
        http(false);
        assertFalse("only removal must keep the remaining acknowledgment", shown(KeepADBWarningState.Card.LESS_SECURE));
        http(true);
        assertTrue("returning reason is new", shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void equalCountWithDifferentReasonsCannotInheritAcknowledgment() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        http(true);
        assertEquals(1, snapshot().reasons(KeepADBWarningState.Card.LESS_SECURE).size());
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void ownChangesWithHomeClosedStartNewEpisodes() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void staleCloseAcknowledgesOnlyTheRenderedSnapshot() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBWarningState.Snapshot shown = snapshot();
        http(true);
        assertTrue(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.LESS_SECURE, shown));
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
        http(false);
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void staleCloseCannotAcknowledgeAReturnedEpisodeButKeepsUnchangedReasons() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        http(true);
        KeepADBWarningState.Snapshot old = snapshot();
        http(false);
        http(true);
        assertTrue(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.LESS_SECURE, old));
        assertTrue("returned HTTP reason was never shown in this episode", shown(KeepADBWarningState.Card.LESS_SECURE));
        assertFalse("old mute feedback cannot mute a returned episode", KeepADBWarningState.muteClosed(context,
                KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, KeepADBWarningState.Card.LESS_SECURE, old));
        http(false);
        assertFalse("unchanged details reason was acknowledged", shown(KeepADBWarningState.Card.LESS_SECURE));
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        assertTrue(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.LESS_SECURE, old));
        assertTrue("full inactivity creates a new details episode", shown(KeepADBWarningState.Card.LESS_SECURE));
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
        assertTrue(KeepADBWarningState.undo(context, KeepADBWarningState.Card.LESS_SECURE, old));
        assertFalse("stale undo cannot erase the new episode's dismissal", shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void mutedNewReasonDoesNotWakeAcknowledgedOtherReasons() {
        http(true);
        assertTrue(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, true));
        http(false);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        http(true);
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
        assertEquals(1, snapshot().security().size());
        assertTrue(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, false));
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void resetOnlyInvalidatesPreviouslyMutedReasons() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        assertTrue(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.BATTERY_EXEMPTION_MISSING, true));
        KeepADBWarningState.resetMutes(context);
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void inactiveMuteSurvivesReturnAndResetRevealsActiveReason() {
        http(true);
        KeepADBWarningState.mute(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, true);
        http(false);
        assertTrue(snapshot().muted.contains(KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT));
        http(true);
        assertTrue(snapshot().security().isEmpty());
        KeepADBWarningState.resetMutes(context);
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void closedFeedbackCannotMuteAnUnseenOrResolvedReason() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBWarningState.Snapshot shown = snapshot();
        http(true);
        assertFalse(KeepADBWarningState.muteClosed(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT,
                KeepADBWarningState.Card.LESS_SECURE, shown));
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
        assertFalse(KeepADBWarningState.muteClosed(context, KeepADBWarningState.Reason.PROTECTION_ALL_WIFI,
                KeepADBWarningState.Card.LESS_SECURE, shown));
        assertTrue(snapshot().muted.isEmpty());
    }
    @Test public void mixedMutesDoNotHideAnUnmutedReason() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        http(true);
        KeepADBWarningState.mute(context, KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, true);
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
        assertEquals(java.util.EnumSet.of(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI),
                snapshot().reasons(KeepADBWarningState.Card.LESS_SECURE));
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        assertEquals(1, snapshot().security().size());
        KeepADBWarningState.undo(context, KeepADBWarningState.Card.LESS_SECURE, snapshot());
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void operationalEqualCountChangesAndPureRemovalFollowTheSameRule() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        dismiss(KeepADBWarningState.Card.LIMITED);
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertTrue(shown(KeepADBWarningState.Card.LIMITED));
        dismiss(KeepADBWarningState.Card.LIMITED);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), true);
        assertFalse(shown(KeepADBWarningState.Card.LIMITED));
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        snapshot();
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        assertTrue(shown(KeepADBWarningState.Card.LIMITED));
    }
    @Test public void legacyActiveForceWithoutWarningKeysIsShownOnceAndInvalidSchemaCannotHideIt() {
        prefs().edit().putString(KeepADBForceMode.KEY_STATE, KeepADBForceMode.encode(
                new KeepADBForceMode.State(KeepADBForceMode.Span.HOURS_24,
                        KeepADBForceTestSupport.DAY, clock.wall, clock.elapsed, clock.boot))).commit();
        assertTrue(shown(KeepADBWarningState.Card.FORCE));
        String token = snapshot().forceEpisode;
        assertEquals(token, snapshot().forceEpisode);
        prefs().edit().putString(KeepADBWarningState.KEY, "{\"schema\":2}").commit();
        assertTrue(shown(KeepADBWarningState.Card.FORCE));
        assertEquals("{\"schema\":2}", prefs().getString(KeepADBWarningState.KEY, ""));
    }

    @Test public void criticalMutesAreRejectedOnBothReadAndWrite() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertFalse(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.SYSTEM_PERMISSION, true));
        assertFalse(KeepADBWarningState.mute(context, KeepADBWarningState.Reason.FORCE_MODE, true));
        prefs().edit().putString(KeepADBWarningState.KEY,
                "{\"schema\":1,\"muted\":\"system_permission|force_mode\"}").commit();
        assertTrue(shown(KeepADBWarningState.Card.SYSTEM));
        assertTrue(snapshot().muted.isEmpty());
    }
    @Test public void invalidSchemasAndTypesFailVisibleWithoutDestroyingStorage() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        for (String raw : new String[]{"{\"schema\":99,\"muted\":\"future_reason\"}", "broken",
                "{\"schema\":1,\"SYSTEM_dismissed\":\"future_reason\"}"}) {
            prefs().edit().putString(KeepADBWarningState.KEY, raw).commit();
            assertTrue(shown(KeepADBWarningState.Card.SYSTEM));
            assertFalse(KeepADBWarningState.dismiss(context, KeepADBWarningState.Card.SYSTEM, snapshot()));
            assertEquals(raw, prefs().getString(KeepADBWarningState.KEY, ""));
        }
        prefs().edit().putInt(KeepADBWarningState.KEY, 1).commit();
        assertTrue(shown(KeepADBWarningState.Card.SYSTEM));
        assertEquals(1, prefs().getInt(KeepADBWarningState.KEY, 0));
    }
    @Test public void failedPersistenceCannotClaimCloseSucceeded() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        SharedPreferences delegate = prefs();
        SharedPreferences failing = (SharedPreferences) java.lang.reflect.Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    if (method.getName().equals("edit")) {
                        SharedPreferences.Editor editor = delegate.edit();
                        return java.lang.reflect.Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
                                new Class<?>[]{SharedPreferences.Editor.class}, (ep, em, ea) -> {
                                    if (em.getName().equals("commit")) return false;
                                    Object result = em.invoke(editor, ea);
                                    return result == editor ? ep : result;
                                });
                    }
                    return method.invoke(delegate, args);
                });
        Context failedContext = new ContextWrapper(context) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return failing; }
        };
        assertFalse(KeepADBWarningState.dismiss(failedContext, KeepADBWarningState.Card.LESS_SECURE, snapshot()));
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    /** #1466 (O-1): a missing grant, Force mode and a port that failed to close stay until resolved. */
    @Test public void criticalCardsCannotBeDismissed() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        prefs().edit().putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_TEARDOWN_FAILED, true).commit();
        java.util.Set<KeepADBWarningState.Card> critical = java.util.EnumSet.of(KeepADBWarningState.Card.SYSTEM,
                KeepADBWarningState.Card.FORCE, KeepADBWarningState.Card.FIXED_PORT);
        for (KeepADBWarningState.Card card : KeepADBWarningState.Card.values()) {
            assertEquals(card.name(), !critical.contains(card), KeepADBWarningState.dismissible(card));
        }
        for (KeepADBWarningState.Card card : critical) {
            assertFalse(card.name(), KeepADBWarningState.dismiss(context, card, snapshot()));
            assertTrue(card.name(), shown(card));
        }
    }
    /** #1466: 1.18.0 could close these two; what it stored must not hide them after the update. */
    @Test public void aDismissalStoredBy118NoLongerHidesACriticalWarning() throws Exception {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        String episode = snapshot().forceEpisode;
        prefs().edit().putString(KeepADBWarningState.KEY, stored()
                .put("SYSTEM_dismissed", "system_permission").put("FORCE_dismissed", "force_mode")
                .put("force_dismissed_episode", episode).toString()).commit();

        KeepADBWarningState.Snapshot updated = snapshot();
        assertTrue(updated.visible.containsAll(java.util.EnumSet.of(
                KeepADBWarningState.Card.SYSTEM, KeepADBWarningState.Card.FORCE)));
        assertEquals("and both are spoken", 1, KeepADBWarningState.claimAnnouncement(
                context, KeepADBWarningState.Card.FORCE, updated).size());
        assertEquals("", stored().getString("SYSTEM_dismissed"));
        assertEquals("", stored().getString("FORCE_dismissed"));
        assertEquals("the same Force session", episode, updated.forceEpisode);

        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertTrue(KeepADBForceMode.endNow(context));
        assertTrue("gone once resolved", snapshot().visible.isEmpty());
    }
    @Test public void everyNewForceActivationIsANewEpisode() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        String token = snapshot().forceEpisode;
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        assertNotEquals(token, snapshot().forceEpisode);
        assertTrue(shown(KeepADBWarningState.Card.FORCE));
    }
    @Test public void forceRebootAndClockRebasePreserveEpisode() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOURS_24, false));
        String episode = snapshot().forceEpisode;
        clock.reboot(60_000, 1_000);
        KeepADBForceMode.finishIfExpired(context);
        assertEquals(episode, snapshot().forceEpisode);
        clock.advance(60_000);
        clock.setWallClock(clock.wall - 30_000);
        KeepADBForceMode.finishIfExpired(context);
        assertEquals(episode, snapshot().forceEpisode);
        assertTrue(shown(KeepADBWarningState.Card.FORCE));
        clock.advance(2 * KeepADBForceTestSupport.DAY);
        KeepADBForceMode.finishIfExpired(context);
        assertFalse(snapshot().active.contains(KeepADBWarningState.Reason.FORCE_MODE));
    }
    @Test public void unknownLegacyForceWriteStartsExactlyOneNewEpisode() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        String episode = snapshot().forceEpisode;
        prefs().edit().putString(KeepADBForceMode.KEY_STATE, KeepADBForceMode.encode(
                new KeepADBForceMode.State(KeepADBForceMode.Span.HOURS_24,
                        KeepADBForceTestSupport.DAY, clock.wall, clock.elapsed, clock.boot))).commit();
        assertTrue(shown(KeepADBWarningState.Card.FORCE));
        String renewed = snapshot().forceEpisode;
        assertNotEquals(episode, renewed);
        assertEquals(renewed, snapshot().forceEpisode);
    }
    @Test public void suppressionIsNotRecoveryOfTheUnderlyingCause() {
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), false);
        dismiss(KeepADBWarningState.Card.LIMITED);
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertFalse(shown(KeepADBWarningState.Card.LIMITED));
        assertTrue(snapshot().active.contains(KeepADBWarningState.Reason.BATTERY_EXEMPTION_MISSING));
        shadowOf((Application) context).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        assertFalse("suppression must not create a new episode", shown(KeepADBWarningState.Card.LIMITED));
    }
    @Test public void rawEvaluationRemainsPureAndAppResetDropsOnlyDisplayMemory() {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        java.util.Map<String, ?> before = prefs().getAll();
        KeepADBHomeWarnings.evaluate(context);
        KeepADBHomeWarnings.reasons(context);
        assertEquals(before, prefs().getAll());
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        prefs().edit().remove(KeepADBWarningState.KEY).commit();
        assertTrue(shown(KeepADBWarningState.Card.LESS_SECURE));
    }

    // ---- #1464: spoken warnings ----

    private org.json.JSONObject stored() {
        try { return new org.json.JSONObject(prefs().getString(KeepADBWarningState.KEY, "{}")); }
        catch (org.json.JSONException e) { throw new AssertionError(e); }
    }
    private java.util.Set<KeepADBWarningState.Reason> claim(KeepADBWarningState.Snapshot shown) {
        return KeepADBWarningState.claimAnnouncement(context, KeepADBWarningState.Card.LESS_SECURE, shown);
    }
    @Test public void aSpokenWarningAddsOnlyItsEpisodeInsideTheExistingState() throws Exception {
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBWarningState.Snapshot shown = snapshot();
        java.util.Map<String, Object> before = new java.util.HashMap<>(prefs().getAll());
        org.json.JSONObject expected = stored();
        assertEquals(java.util.EnumSet.of(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI), claim(shown));
        expected.put("reason_announced_protection_all_wifi",
                expected.getString("reason_episode_protection_all_wifi"));
        assertEquals(expected.toString(), stored().toString());
        java.util.Map<String, Object> after = new java.util.HashMap<>(prefs().getAll());
        before.remove(KeepADBWarningState.KEY);
        after.remove(KeepADBWarningState.KEY);
        assertEquals("no other preference, so no startup check sees a new key", before, after);

        assertTrue(claim(shown).isEmpty());
        assertTrue("a later observation keeps it", claim(snapshot()).isEmpty());
        assertTrue("speaking is no acknowledgement", shown(KeepADBWarningState.Card.LESS_SECURE));
        dismiss(KeepADBWarningState.Card.LESS_SECURE);
        assertTrue(claim(snapshot()).isEmpty());
        assertFalse(shown(KeepADBWarningState.Card.LESS_SECURE));
    }
    @Test public void everyReturnReplacesTheSpokenEpisodeInsteadOfAddingOne() {
        int size = -1;
        for (int i = 0; i < 5; i++) {
            http(true);
            assertEquals(java.util.EnumSet.of(KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT), claim(snapshot()));
            if (size >= 0) assertEquals(size, stored().toString().length());
            size = stored().toString().length();
            http(false);
            snapshot();
        }
    }
    @Test public void anOutdatedSnapshotClaimsNothingAndNeverRestoresClearedState() {
        http(true);
        KeepADBWarningState.Snapshot old = snapshot();
        http(false);
        snapshot();
        http(true);
        KeepADBWarningState.Snapshot current = snapshot();
        assertTrue(claim(old).isEmpty());
        assertEquals("the returned one is still news", 1, claim(current).size());

        prefs().edit().clear().commit();
        assertTrue(claim(current).isEmpty());
        assertTrue("a reset stays empty", prefs().getAll().isEmpty());
    }
    @Test public void aQueuedAnnouncementSkipsAnEndedReason() {
        http(true);
        KeepADBWarningState.Snapshot queued = snapshot();
        http(false);
        snapshot();
        String before = stored().toString();
        assertTrue(claim(queued).isEmpty());
        assertEquals(before, stored().toString());
    }
    @Test public void aQueuedAnnouncementSkipsOnlyTheMutedReason() {
        http(true);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        KeepADBWarningState.Snapshot queued = snapshot();
        KeepADBWarningState.Reason webhook = KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT;
        assertTrue(KeepADBWarningState.mute(context, webhook, true));
        assertEquals(java.util.EnumSet.of(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI), claim(queued));
        assertTrue(KeepADBWarningState.mute(context, webhook, false));
        assertEquals(java.util.EnumSet.of(webhook), claim(snapshot()));
    }
    @Test public void dismissalCancelsTheQueuedAnnouncementWithoutConsumingIt() {
        http(true);
        KeepADBWarningState.Snapshot queued = snapshot();
        KeepADBWarningState.Card card = KeepADBWarningState.Card.LESS_SECURE;
        dismiss(card);
        assertTrue(claim(queued).isEmpty());
        assertTrue(KeepADBWarningState.undo(context, card, queued));
        assertEquals(1, claim(snapshot()).size());
    }
    @Test public void aQueuedForceAnnouncementRespectsReactivation() {
        KeepADBWarningState.Card card = KeepADBWarningState.Card.FORCE;
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBWarningState.Snapshot queued = snapshot();
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        assertTrue(KeepADBWarningState.claimAnnouncement(context, card, queued).isEmpty());
        assertEquals(1, KeepADBWarningState.claimAnnouncement(context, card, snapshot()).size());
    }
    @Test public void forceExpiryCancelsQueuedSpeechBeforeTheNextObservation() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBWarningState.Snapshot queued = snapshot();
        clock.advance(KeepADBForceTestSupport.DAY);
        assertTrue(KeepADBWarningState.claimAnnouncement(
                context, KeepADBWarningState.Card.FORCE, queued).isEmpty());
    }
    @Test public void aSurvivingForceTokenCannotRecreateClearedWarningState() {
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        KeepADBWarningState.Snapshot queued = snapshot();
        prefs().edit().remove(KeepADBWarningState.KEY).commit();
        assertEquals(queued.forceEpisode, prefs().getString(KeepADBWarningState.FORCE_EPISODE, ""));
        assertTrue(KeepADBWarningState.claimAnnouncement(
                context, KeepADBWarningState.Card.FORCE, queued).isEmpty());
        assertFalse(prefs().contains(KeepADBWarningState.KEY));
    }
    @Test public void unusableStateIsSpokenOncePerProcessAndLeftAlone() {
        shadowOf((Application) context).denyPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        prefs().edit().putString(KeepADBWarningState.KEY, "{\"schema\":2}").commit();
        assertEquals(1, KeepADBWarningState.claimAnnouncement(
                context, KeepADBWarningState.Card.SYSTEM, snapshot()).size());
        assertTrue(KeepADBWarningState.claimAnnouncement(
                context, KeepADBWarningState.Card.SYSTEM, snapshot()).isEmpty());
        assertEquals("{\"schema\":2}", prefs().getString(KeepADBWarningState.KEY, ""));
    }
    @Test public void aSpokenWarningNeverWaitsForTheDisk() {
        http(true);
        KeepADBWarningState.Snapshot shown = snapshot();
        SharedPreferences delegate = prefs();
        java.util.List<String> writes = new java.util.ArrayList<>();
        SharedPreferences watched = (SharedPreferences) java.lang.reflect.Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("edit")) return method.invoke(delegate, args);
                    SharedPreferences.Editor editor = delegate.edit();
                    return java.lang.reflect.Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
                            new Class<?>[]{SharedPreferences.Editor.class}, (ep, em, ea) -> {
                                if (!em.getName().startsWith("put")) writes.add(em.getName());
                                Object result = em.invoke(editor, ea);
                                return result == editor ? ep : result;
                            });
                });
        Context watchedContext = new ContextWrapper(context) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return watched; }
        };
        KeepADBWarningState.claimAnnouncement(watchedContext, KeepADBWarningState.Card.LESS_SECURE, shown);
        KeepADBWarningState.claimAnnouncement(watchedContext, KeepADBWarningState.Card.LESS_SECURE, shown);
        assertEquals("one write, in the background", java.util.List.of("apply"), writes);
    }
    // ---- #1466: one announcement per network, also while nothing observes in between ----

    private static final String CAFE = "02:11:22:33:44:55";
    private static final String HOTEL = "02:11:22:33:44:66";

    private void connect(String ssid, String bssid) {
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        shadowOf((android.net.wifi.WifiManager) context.getSystemService(Context.WIFI_SERVICE))
                .setConnectionInfo(new android.net.wifi.WifiInfo.Builder()
                        .setSsid(ssid.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .setBssid(bssid).build());
    }

    /** What Home does on a redraw; nothing is in memory, as in a new process. */
    private boolean spokenByHome(KeepADBWarningState.Live warning) {
        assertTrue(snapshot().live.contains(warning));
        return KeepADBWarningState.claimAnnouncement(context, warning);
    }

    @Test public void anotherUnknownNetworkIsNewsWithoutKeepAlive() {
        KeepADBWarningState.Live unknown = KeepADBWarningState.Live.NETWORK_UNKNOWN;
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        connect("CafeWifi", CAFE);
        assertTrue(spokenByHome(unknown));
        assertFalse(spokenByHome(unknown));
        connect("CafeWifi", CAFE.toUpperCase(java.util.Locale.ROOT));
        assertFalse("the same network", spokenByHome(unknown));

        connect("HotelWifi", HOTEL);
        assertTrue(spokenByHome(unknown));
        assertFalse(spokenByHome(unknown));
    }

    @Test public void anotherBlockedNetworkIsNewsAlsoWhenOnlyItsNameIsReadable() {
        KeepADBWarningState.Live blocked = KeepADBWarningState.Live.NETWORK_BLOCKED;
        assertTrue(KeepADBNetworkBlocklist.blockSsid(context, "CafeWifi"));
        assertTrue(KeepADBNetworkBlocklist.blockSsid(context, "HotelWifi"));
        connect("CafeWifi", KeepADBNetworkIdentity.REDACTED_BSSID);
        assertTrue(spokenByHome(blocked));
        assertFalse(spokenByHome(blocked));
        connect("HotelWifi", KeepADBNetworkIdentity.REDACTED_BSSID);
        assertTrue(spokenByHome(blocked));
        assertFalse(spokenByHome(blocked));
    }

    @Test public void theFixedPortOnAnotherPortIsNews() {
        KeepADBWarningState.Live port = KeepADBWarningState.Live.FIXED_PORT_ACTIVE;
        KeepADBFixedPort.record(context,
                de.hohnepeople.keepadb.selfpair.FixedPortResult.active(5555), false);
        assertTrue(spokenByHome(port));
        assertFalse(spokenByHome(port));
        prefs().edit().putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 5556).commit();
        assertTrue(spokenByHome(port));
        assertFalse(spokenByHome(port));
    }

    @Test public void theStoredStateNeverNamesTheNetwork() throws Exception {
        String key = KeepADBWarningState.Live.NETWORK_UNKNOWN.announcedKey;
        java.util.Set<String> tokens = new java.util.HashSet<>();
        for (int install = 0; install < 2; install++) {
            prefs().edit().clear().commit();
            connect("CafeWifi", CAFE);
            assertTrue(spokenByHome(KeepADBWarningState.Live.NETWORK_UNKNOWN));
            String stored = prefs().getString(KeepADBWarningState.KEY, "");
            String lower = stored.toLowerCase(java.util.Locale.ROOT);
            assertFalse(stored, lower.contains("cafewifi") || lower.contains(CAFE)
                    || lower.contains(CAFE.replace(":", "")));
            tokens.add(new org.json.JSONObject(stored).getString(key));
            assertTrue("still accepted as schema 1", KeepADBWarningState.mute(context,
                    KeepADBWarningState.Reason.WEBHOOK_CLEARTEXT, true));
        }
        assertEquals("salted, so equal networks do not look equal", 2, tokens.size());
    }
}
