package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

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
 * Behavior tests for {@link KeepADBWebhookForm} in isolation from {@link SettingsActivity}'s own
 * lifecycle. {@link SettingsActivityTest#unsavedWebhookDraftSurvivesActivityRecreation()} and
 * {@link SettingsActivityTest#emptyWebhookDraftSurvivesActivityRecreation()} already cover the
 * end-to-end wiring through a real activity recreation and {@code onCreate}/{@code onResume}; these
 * pin the form's own {@link Bundle} contract and the normalization it now performs once instead of
 * twice, driven directly against a bare {@link Activity} carrying only the settings layout -- proof
 * that a future normalization change only needs to touch this one class.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBWebhookFormTest {

    @Rule
    public final KeepADBRegisterClientResetRule registerClientResetRule =
            new KeepADBRegisterClientResetRule();

    @Before
    public void setUp() {
        RuntimeEnvironment.getApplication()
                .getSharedPreferences("keepadb_prefs", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @After
    public void tearDown() {
        android.content.Context app = RuntimeEnvironment.getApplication();
        KeepADBPeriodicReport.cancel(app);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADBEndpointCoordinator.resetForTesting();
        KeepADBRegisterClientResetRule.awaitIdle();
        app.getSharedPreferences("keepadb_prefs", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit();
        KeepADBRegisterClient.resetForTesting();
        KeepADB.resetForTesting();
    }

    private Activity newActivityWithSettingsLayout() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(R.layout.page_settings_webhook);
        return activity;
    }

    @Test
    public void restoreDraftAndSaveStateRoundTripTheUrlWithoutChangingPersistedState() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://saved.example/register/device");
        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);

        int[] changeCount = {0};
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> changeCount[0]++);

        Bundle incoming = new Bundle();
        incoming.putString(KeepADBWebhookForm.STATE_WEBHOOK_DRAFT_URL, "https://draft.example/boundary");
        form.restoreDraft(incoming);

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        assertEquals("restoreDraft must write the draft into the field, not the saved URL",
                "https://draft.example/boundary", input.getText().toString());

        Bundle outgoing = new Bundle();
        form.saveState(outgoing);
        assertEquals("https://draft.example/boundary",
                outgoing.getString(KeepADBWebhookForm.STATE_WEBHOOK_DRAFT_URL));

        assertEquals("Restoring/saving the draft must not persist it",
                "https://saved.example/register/device", KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertTrue("Restoring/saving the draft must not toggle the enabled flag",
                KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertTrue("Restoring/saving the draft must not trigger a webhook network request",
                transport.recordedRequests.isEmpty());
        assertEquals("Neither restoreDraft nor saveState is an action and must not run the "
                + "onChange callback", 0, changeCount[0]);
    }

    @Test
    public void ensureDraftInitializedFallsBackToTheSavedUrlOnlyOnce() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://saved.example/register/device");
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });
        EditText input = activity.findViewById(R.id.settings_webhook_url);

        form.ensureDraftInitialized();
        assertEquals("https://saved.example/register/device", input.getText().toString());

        // Simulate the field having since been edited by the user; a second call (as onResume
        // would trigger on e.g. a config change without a real recreation) must be a no-op.
        input.setText("https://edited.example/still-unsaved");
        form.ensureDraftInitialized();
        assertEquals("A second ensureDraftInitialized() call must not clobber an edited draft",
                "https://edited.example/still-unsaved", input.getText().toString());
    }

    @Test
    public void savingWithCredentialsNormalizesOnceAndStripsUserinfo() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        Button save = activity.findViewById(R.id.settings_webhook_save);
        input.setText("http://user:secret@100.111.111.21:50829/register/s20#frag");
        save.performClick();

        assertEquals("http://100.111.111.21:50829/register/s20", input.getText().toString());
        assertEquals("http://100.111.111.21:50829/register/s20",
                KeepADBPreferences.getRegisterWebhookUrl(activity));
    }

    @Test
    public void enablingWithCredentialsNormalizesTheSameWayAsSaving() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        Switch toggle = activity.findViewById(R.id.settings_webhook_toggle);
        input.setText("http://admin:pass@100.111.111.21:50829/register/s20");
        toggle.performClick();

        assertEquals("http://100.111.111.21:50829/register/s20", input.getText().toString());
        assertEquals("http://100.111.111.21:50829/register/s20",
                KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(activity));
    }

    @Test
    public void refreshVisualRendersTheToggleAndCleartextWarningFromPersistedState() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setRegisterWebhookUrl(activity, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        Switch toggle = activity.findViewById(R.id.settings_webhook_toggle);
        View warning = activity.findViewById(R.id.settings_webhook_cleartext_warning);
        // Matches the real onResume -> refresh() order: the draft is seeded from the persisted
        // URL first, then refreshVisual() derives the cleartext check from that field content.
        form.ensureDraftInitialized();
        form.refreshVisual();

        assertTrue("Toggle must reflect the persisted enabled flag", toggle.isChecked());
        assertEquals("Cleartext warning must be shown for a persisted http:// URL",
                View.VISIBLE, warning.getVisibility());
    }

    /** #891: the VPN battery hint follows the enabled flag and opens only system screens. */
    @Test
    public void vpnBatteryHintIsShownOnlyWhileTheWebhookIsEnabled() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });
        View hint = activity.findViewById(R.id.settings_webhook_vpn_hint);

        form.refreshVisual();
        assertEquals("Hint must stay hidden while the webhook is off", View.GONE, hint.getVisibility());

        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        form.refreshVisual();
        assertEquals(View.VISIBLE, hint.getVisibility());

        activity.findViewById(R.id.settings_webhook_vpn_battery).performClick();
        android.content.Intent battery = org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                battery.getAction());
        assertEquals("No package may be addressed: KeepADB detects no VPN product",
                null, battery.getData());
        activity.findViewById(R.id.settings_webhook_vpn_settings).performClick();
        assertEquals(android.provider.Settings.ACTION_VPN_SETTINGS,
                org.robolectric.Shadows.shadowOf(activity).getNextStartedActivity().getAction());

        KeepADBPreferences.setRegisterWebhookEnabled(activity, false);
        form.refreshVisual();
        assertEquals(View.GONE, hint.getVisibility());
    }

    /**
     * #595 AC2, save side of the empty-input rules: with the webhook disabled, saving an empty
     * (whitespace-only) field is an explicit "forget the URL" and succeeds.
     */
    @Test
    public void savingAnEmptyInputClearsTheSavedUrlWhileTheWebhookIsDisabled() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://saved.example/register/device");
        int[] changeCount = {0};
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> changeCount[0]++);

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        TextView error = activity.findViewById(R.id.settings_webhook_error);
        input.setText("   ");
        activity.findViewById(R.id.settings_webhook_save).performClick();

        assertNull("An empty save while disabled must clear the persisted URL",
                KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertFalse("An empty save must not switch the toggle on",
                ((Switch) activity.findViewById(R.id.settings_webhook_toggle)).isChecked());
        assertEquals(View.GONE, error.getVisibility());
        assertEquals(1, changeCount[0]);
    }

    /**
     * #595 AC2, the other side of the same save rule: while the webhook is enabled an empty save
     * is rejected and must neither drop the persisted URL nor disable the webhook.
     */
    @Test
    public void savingAnEmptyInputIsRejectedWhileTheWebhookIsEnabled() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://saved.example/register/device");
        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        int[] changeCount = {0};
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> changeCount[0]++);

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        TextView error = activity.findViewById(R.id.settings_webhook_error);
        input.setText("");
        activity.findViewById(R.id.settings_webhook_save).performClick();

        assertEquals("https://saved.example/register/device",
                KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertEquals(View.VISIBLE, error.getVisibility());
        assertEquals(activity.getString(R.string.settings_webhook_error_missing_url),
                error.getText().toString());
        assertTrue(transport.recordedRequests.isEmpty());
        assertEquals(0, changeCount[0]);
    }

    /**
     * #595 AC2, enable side: unlike save, enabling never accepts an empty input -- the toggle
     * snaps back off and nothing is persisted.
     */
    @Test
    public void enablingWithAnEmptyInputIsRejectedAndSnapsTheToggleBack() {
        Activity activity = newActivityWithSettingsLayout();
        int[] changeCount = {0};
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> changeCount[0]++);

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        Switch toggle = activity.findViewById(R.id.settings_webhook_toggle);
        TextView error = activity.findViewById(R.id.settings_webhook_error);
        input.setText("  ");
        toggle.performClick();

        assertFalse("The toggle must snap back off", toggle.isChecked());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertNull(KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertEquals(View.VISIBLE, error.getVisibility());
        assertEquals(activity.getString(R.string.settings_webhook_error_missing_url),
                error.getText().toString());
        assertEquals(0, changeCount[0]);
    }

    /** Counts coordinator refreshes that reach the endpoint listener (cached endpoint seeded). */
    private int[] observeCoordinatorRefreshes() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        org.robolectric.Shadows.shadowOf(app)
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBEndpointCoordinator.setReachabilityProbeForTesting((host, port, timeoutMs) -> true);
        KeepADBEndpointCoordinator.setWorkerStarterForTesting(Thread::run);
        java.lang.reflect.Field host = KeepADBEndpointCoordinator.class.getDeclaredField("currentHost");
        host.setAccessible(true);
        host.set(null, "192.168.1.50");
        java.lang.reflect.Field port = KeepADBEndpointCoordinator.class.getDeclaredField("currentPort");
        port.setAccessible(true);
        port.set(null, 39123);
        int[] refreshes = {0};
        KeepADBEndpointCoordinator.setEndpointListener(new KeepADBEndpointCoordinator.EndpointListener() {
            @Override public void onEndpoint(String h, int p) { refreshes[0]++; }
            @Override public void onUnavailable() { }
        });
        refreshes[0] = 0;
        return refreshes;
    }

    @Test
    public void savingAValidUrlWhileDisabledAlsoActivatesTheWebhook() throws Exception {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        int[] refreshes = observeCoordinatorRefreshes();
        int[] changeCount = {0};
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> changeCount[0]++);

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        Switch toggle = activity.findViewById(R.id.settings_webhook_toggle);
        TextView error = activity.findViewById(R.id.settings_webhook_error);
        input.setText("http://user:pw@100.111.111.21:50829/register/s20");
        activity.findViewById(R.id.settings_webhook_save).performClick();
        assertTrue("The register request must finish before test teardown replaces its transport",
                KeepADBRegisterClient.awaitIdleForTesting(2000));

        assertEquals("http://100.111.111.21:50829/register/s20",
                KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertTrue("The toggle must show 'on'", toggle.isChecked());
        assertEquals(View.GONE, error.getVisibility());
        assertEquals("The coordinator must be refreshed exactly once", 1, refreshes[0]);
        assertEquals(1, changeCount[0]);
        assertEquals("The queued report must use this test's fake transport", 1,
                transport.getRequestCount());
        assertEquals("Only the enabled toast, not a second 'saved' toast",
                activity.getString(R.string.settings_webhook_enabled_toast),
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        assertEquals(1, org.robolectric.shadows.ShadowToast.shownToastCount());
    }

    @Test
    public void savingAValidUrlWhileAlreadyEnabledKeepsTheSavedToastAndRefreshes() throws Exception {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBFakeHttpTransport transport = new KeepADBFakeHttpTransport();
        KeepADBRegisterClient.setHttpTransport(transport);
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://old.example/register/a");
        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        int[] refreshes = observeCoordinatorRefreshes();
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        input.setText("https://new.example/register/a");
        activity.findViewById(R.id.settings_webhook_save).performClick();
        assertTrue("The register request must finish before test teardown replaces its transport",
                KeepADBRegisterClient.awaitIdleForTesting(2000));

        assertEquals("https://new.example/register/a", KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertEquals(1, transport.getRequestCount());
        assertEquals(1, refreshes[0]);
        assertEquals(activity.getString(R.string.settings_webhook_saved_toast),
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void savingAnInvalidUrlWhileDisabledActivatesNothing() throws Exception {
        Activity activity = newActivityWithSettingsLayout();
        int[] refreshes = observeCoordinatorRefreshes();
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        EditText input = activity.findViewById(R.id.settings_webhook_url);
        Switch toggle = activity.findViewById(R.id.settings_webhook_toggle);
        TextView error = activity.findViewById(R.id.settings_webhook_error);
        input.setText("not a url");
        activity.findViewById(R.id.settings_webhook_save).performClick();

        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(activity));
        assertNull(KeepADBPreferences.getRegisterWebhookUrl(activity));
        assertFalse(toggle.isChecked());
        assertEquals(View.VISIBLE, error.getVisibility());
        assertEquals(activity.getString(R.string.settings_webhook_error_invalid_url),
                error.getText().toString());
        assertEquals(0, refreshes[0]);
    }

    /**
     * #793: a test that calls the reset itself stays green if the {@code @Rule} field is deleted.
     * This pins that {@link KeepADBRegisterClientResetRule} is really applied to the class.
     */
    @Test
    public void theRegisterClientResetRuleIsAppliedToThisClass() {
        boolean applied = false;
        for (java.lang.reflect.Field field : KeepADBWebhookFormTest.class.getFields()) {
            if (field.getType() == KeepADBRegisterClientResetRule.class
                    && field.isAnnotationPresent(org.junit.Rule.class)) {
                applied = true;
            }
        }
        org.junit.Assert.assertTrue(
                "KeepADBRegisterClientResetRule must be a public @Rule field", applied);
    }

    @Test
    public void enterKeyOfTheUrlFieldIsDoneActionAndStillFiltersLineBreaks() {
        Activity activity = newActivityWithSettingsLayout();
        new KeepADBWebhookForm(activity, activity.findViewById(android.R.id.content), () -> {});
        EditText url = activity.findViewById(R.id.settings_webhook_url);

        android.view.inputmethod.EditorInfo info = new android.view.inputmethod.EditorInfo();
        url.onCreateInputConnection(info);
        assertEquals("IME offers Done instead of a newline key",
                android.view.inputmethod.EditorInfo.IME_ACTION_DONE,
                info.imeOptions & android.view.inputmethod.EditorInfo.IME_MASK_ACTION);
        assertEquals("Enter is not suppressed as an action key", 0,
                info.imeOptions & android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION);

        url.setText("https://a.example/\nregister");
        assertEquals("https://a.example/register", url.getText().toString());
        assertTrue("field still wraps",
                !(url.getTransformationMethod()
                        instanceof android.text.method.SingleLineTransformationMethod));
    }

    @Test
    public void periodicSwitchDefaultsOffAndIntervalSelectionReschedulesAlarm() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setKeepAliveEnabled(activity, true);
        KeepADBPreferences.setRegisterWebhookUrl(activity, "https://register.example/dev");
        KeepADBPreferences.setRegisterWebhookEnabled(activity, true);
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });
        form.refreshVisual();

        Switch periodicToggle = activity.findViewById(R.id.settings_webhook_periodic_toggle);
        android.widget.RadioGroup intervals =
                activity.findViewById(R.id.settings_webhook_periodic_intervals);
        android.app.AlarmManager alarms = activity.getSystemService(android.app.AlarmManager.class);

        assertFalse(periodicToggle.isChecked());
        assertEquals(View.GONE, intervals.getVisibility());
        assertFalse(KeepADBPeriodicReport.isArmed(activity));

        // Turning periodic refresh on reveals presets with 4 h (3 h 59 m) selected and arms.
        periodicToggle.performClick();
        assertTrue(KeepADBPreferences.isPeriodicWebhookReportEnabled(activity));
        assertEquals(View.VISIBLE, intervals.getVisibility());
        assertEquals(R.id.settings_webhook_periodic_4h, intervals.getCheckedRadioButtonId());
        assertTrue(KeepADBPeriodicReport.isArmed(activity));
        long start = android.os.SystemClock.elapsedRealtime();
        assertEquals(start + KeepADBPeriodicReport.Interval.HOURS_4.durationMs,
                org.robolectric.Shadows.shadowOf(alarms).peekNextScheduledAlarm().getTriggerAtMs());

        // Picking 15 min immediately reschedules the armed alarm to 15 min.
        activity.findViewById(R.id.settings_webhook_periodic_15m).performClick();
        assertEquals(KeepADBPeriodicReport.Interval.MIN_15,
                KeepADBPreferences.getPeriodicWebhookInterval(activity));
        assertEquals(start + KeepADBPeriodicReport.Interval.MIN_15.durationMs,
                org.robolectric.Shadows.shadowOf(alarms).peekNextScheduledAlarm().getTriggerAtMs());

        // Picking 24 h (23 h 59 m) reschedules again.
        activity.findViewById(R.id.settings_webhook_periodic_24h).performClick();
        assertEquals(KeepADBPeriodicReport.Interval.HOURS_24,
                KeepADBPreferences.getPeriodicWebhookInterval(activity));
        assertEquals(start + KeepADBPeriodicReport.Interval.HOURS_24.durationMs,
                org.robolectric.Shadows.shadowOf(alarms).peekNextScheduledAlarm().getTriggerAtMs());

        // Turning periodic refresh back off hides intervals and cancels the alarm.
        periodicToggle.performClick();
        assertFalse(KeepADBPreferences.isPeriodicWebhookReportEnabled(activity));
        assertEquals(View.GONE, intervals.getVisibility());
        assertFalse(KeepADBPeriodicReport.isArmed(activity));
    }

    @Test
    public void recreatingSettingsActivityDoesNotPersistPeriodicDefaultOrPushActiveAlarm() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        android.content.SharedPreferences prefs = context.getSharedPreferences(
                "keepadb_prefs", android.content.Context.MODE_PRIVATE);

        // Fresh install: opening SettingsActivity and recreating must never write the interval key.
        org.robolectric.android.controller.ActivityController<SettingsActivity> fresh =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        fresh.recreate();
        assertFalse(prefs.contains("register_webhook_periodic_interval"));
        assertFalse(KeepADBPreferences.isPeriodicWebhookReportEnabled(context));
        fresh.pause().stop().destroy();

        // Active schedule: SettingsActivity recreation after elapsed time must keep the alarm due
        // timestamp untouched and must not overwrite the saved interval.
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(true));
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBPreferences.setRegisterWebhookUrl(context, "https://register.example/dev");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        KeepADBPreferences.setPeriodicWebhookReportEnabled(context, true);
        KeepADBPreferences.setPeriodicWebhookInterval(
                context, KeepADBPeriodicReport.Interval.HOUR_1);
        KeepADBPeriodicReport.arm(context);
        android.app.AlarmManager alarms = context.getSystemService(android.app.AlarmManager.class);
        long dueAt = org.robolectric.Shadows.shadowOf(alarms).peekNextScheduledAlarm()
                .getTriggerAtMs();

        org.robolectric.android.controller.ActivityController<SettingsActivity> active =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(10));
        active.recreate();

        assertEquals(dueAt, org.robolectric.Shadows.shadowOf(alarms).peekNextScheduledAlarm()
                .getTriggerAtMs());
        assertEquals(KeepADBPeriodicReport.Interval.HOUR_1,
                KeepADBPreferences.getPeriodicWebhookInterval(context));
        active.pause().stop().destroy();
    }

    @Test
    public void refreshVisualReflectsPersistedPeriodicStateWithoutMutatingPreferences() {
        Activity activity = newActivityWithSettingsLayout();
        KeepADBPreferences.setPeriodicWebhookReportEnabled(activity, true);
        KeepADBPreferences.setPeriodicWebhookInterval(
                activity, KeepADBPeriodicReport.Interval.HOURS_12);
        KeepADBWebhookForm form = new KeepADBWebhookForm(activity, () -> { });

        form.refreshVisual();

        Switch periodicToggle = activity.findViewById(R.id.settings_webhook_periodic_toggle);
        android.widget.RadioGroup intervals =
                activity.findViewById(R.id.settings_webhook_periodic_intervals);
        assertTrue(periodicToggle.isChecked());
        assertEquals(View.VISIBLE, intervals.getVisibility());
        assertEquals(R.id.settings_webhook_periodic_12h, intervals.getCheckedRadioButtonId());
        assertEquals(KeepADBPeriodicReport.Interval.HOURS_12,
                KeepADBPreferences.getPeriodicWebhookInterval(activity));
    }
}
