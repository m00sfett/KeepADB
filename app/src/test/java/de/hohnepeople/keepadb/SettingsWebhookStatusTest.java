package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Tests that SettingsActivity masks the webhook URL and never displays plaintext credentials (Issue #319). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SettingsWebhookStatusTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    /** #785: SettingsActivity.onResume may dispatch a register DELETE; start from clean static state. */
    @Rule
    public final KeepADBRegisterClientResetRule registerClientResetRule =
            new KeepADBRegisterClientResetRule();

    @Before
    public void setUp() {
        RuntimeEnvironment.getApplication()
                .getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
    }

    @After
    public void tearDown() {
        RuntimeEnvironment.getApplication()
                .getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
        KeepADB.resetForTesting();
    }

    /**
     * #550: privacy mode off is an explicit "show me everything" choice for the webhook display,
     * so the host is no longer masked at all -- unlike the pre-#550 behaviour, which still applied
     * the #350 default two-octet IPv4 mask here.
     */
    @Test
    public void webhookStatusShowsFullUrlWhenPrivacyModeIsOff() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        SettingsActivity activity = controller.get();

        String text = statusText(activity);

        assertTrue("Expected the full URL in status text with privacy mode off: " + text,
                text.contains("http://100.111.111.21:50829/register/s20"));
    }

    /** #483: privacy mode on keeps masking the host down to its first IPv4 octet, unchanged. */
    @Test
    public void webhookStatusMasksUrlWhenPrivacyModeIsOn() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        SettingsActivity activity = controller.get();

        String text = statusText(activity);

        assertTrue("Expected masked URL in status text with privacy mode on: " + text,
                text.contains("http://100.*.*.*:50829/register/s20"));
        assertFalse("Raw IP should not be exposed while privacy mode is on: " + text,
                text.contains("100.111.111.21"));
    }

    /**
     * Credentials and the fragment are secret material unrelated to the privacy toggle (#350/#378)
     * and must stay hidden in both toggle states -- even with privacy mode off, where the host
     * itself is now shown in full (#550).
     */
    @Test
    public void webhookStatusNeverExposesCredentialsEvenIfStored() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setAppPrivacyEnabled(context, false);
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit()
                .putString("register_webhook_url", "http://user:secret123@100.111.111.21:50829/register/s20#section")
                .putBoolean("register_webhook_enabled", true)
                .commit();

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        SettingsActivity activity = controller.get();

        String text = statusText(activity);

        assertFalse("Username must not be exposed: " + text, text.contains("user"));
        assertFalse("Password must not be exposed: " + text, text.contains("secret123"));
        assertFalse("Fragment must not be exposed: " + text, text.contains("#section"));
        assertTrue("Expected the full host in status text with privacy mode off: " + text,
                text.contains("http://100.111.111.21:50829/register/s20"));
    }

    /**
     * #596: replaces {@code KeepADBAsyncSurfaceRefreshContractTest}'s removed {@code
     * activityRendersEveryPersistedWebhookReportState}, which only grepped {@code
     * refreshWebhookStatus()}'s source for the {@code WEBHOOK_STATUS_FAILED}/{@code
     * R.string.webhook_status_failed} constant names. This drives the three distinct last-report
     * outcomes through a real {@link SettingsActivity} and asserts on the actually rendered text.
     */
    @Test
    public void webhookStatusRendersTheFailedReportText() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportStatus(context, WebhookReportPrefs.WEBHOOK_STATUS_FAILED);

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        String text = statusText(controller.get());

        assertTrue("Expected the failed-report text: " + text,
                text.contains(context.getString(R.string.webhook_status_failed)));
        controller.pause().close();
    }

    /** See {@link #webhookStatusRendersTheFailedReportText()}. */
    @Test
    public void webhookStatusRendersTheDeregisteredEndpointTextAfterASuccessfulDeregistration() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportStatus(context, WebhookReportPrefs.WEBHOOK_STATUS_DEREGISTERED);
        WebhookReportPrefs.setWebhookLastReportedAtNow(context);
        WebhookReportPrefs.setWebhookLastReportedEndpoint(context, "");

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        String text = statusText(controller.get());

        assertTrue("Expected the deregistered-endpoint text (distinct from 'never reported'): " + text,
                text.contains(context.getString(R.string.webhook_status_deregistered)));
        controller.pause().close();
    }

    /** See {@link #webhookStatusRendersTheFailedReportText()}. */
    @Test
    public void webhookStatusRendersTheNoEndpointTextWhenNothingWasEverReported() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        // Default state: no report status, no reported-at timestamp, no reported endpoint yet.

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        String text = statusText(controller.get());

        assertTrue("Expected the no-endpoint-yet text: " + text,
                text.contains(context.getString(R.string.webhook_status_no_endpoint)));
        controller.pause().close();
    }

    /**
     * #785: pins the reset rule. Leftover registered state from an earlier test class (poisoned
     * here with a registration and a succeeding fake transport) makes {@code onResume} dispatch a
     * DELETE that flips the persisted {@code failed} report to {@code deregistered}. After the
     * rule's reset the same sequence must keep rendering the failed-report text.
     */
    @Test
    public void failedReportSurvivesLeftoverRegisterStateOnceTheResetRuleRan() {
        Context context = RuntimeEnvironment.getApplication();
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        WebhookReportPrefs.setWebhookLastReportStatus(context, WebhookReportPrefs.WEBHOOK_STATUS_FAILED);

        // Poison: what a previous test class may leave behind.
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));
        KeepADBRegisterClient.setWlanStateForTesting(
                "http://100.111.111.21:50829/register/s20", "192.168.0.2:40000");
        // The rule's reset (what @Rule runs before each test) must neutralise the poison.
        KeepADBRegisterClientResetRule.reset();
        assertEquals(null, KeepADBRegisterClient.getLastRegisteredUrlForTesting());
        // Install a succeeding fake again so a surviving DELETE would visibly flip the status.
        KeepADBRegisterClient.setHttpTransport(new KeepADBFakeHttpTransport(true));

        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class, SettingsActivity.entryIntent(
                        RuntimeEnvironment.getApplication(), "webhook")).setup();
        KeepADBRegisterClient.awaitIdleForTesting(2000);
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        String text = statusText(controller.get());

        assertTrue("Expected the failed-report text: " + text,
                text.contains(context.getString(R.string.webhook_status_failed)));
        assertEquals(WebhookReportPrefs.WEBHOOK_STATUS_FAILED,
                WebhookReportPrefs.getWebhookLastReportStatus(context));
        controller.pause().close();
    }

    /**
     * #785: the pin test above calls the reset itself, so it stays green if the {@code @Rule}
     * field is deleted. This pins that the rule is really applied to the class.
     */
    @Test
    public void theRegisterClientResetRuleIsAppliedToThisClass() {
        boolean applied = false;
        for (java.lang.reflect.Field field : SettingsWebhookStatusTest.class.getFields()) {
            if (field.getType() == KeepADBRegisterClientResetRule.class
                    && field.isAnnotationPresent(Rule.class)) {
                applied = true;
            }
        }
        assertTrue("KeepADBRegisterClientResetRule must be a public @Rule field", applied);
    }

    /** #1036: the status rows (URL, last reported endpoint, last reported), one line each. */
    private static String statusText(SettingsActivity activity) {
        assertEquals(android.view.View.VISIBLE,
                activity.findViewById(R.id.webhook_status_details).getVisibility());
        return ((TextView) activity.findViewById(R.id.webhook_url_value)).getText() + "\n"
                + ((TextView) activity.findViewById(R.id.webhook_endpoint_value)).getText() + "\n"
                + ((TextView) activity.findViewById(R.id.webhook_last_reported)).getText();
    }
}
