package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The setup assistant (#761) through its real entry points: the home screen's hand-over, the
 * Settings rows and the activity's own buttons. The invariants of the issue each get both sides:
 * "Next" without input changes nothing, and a changed card is stored.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OnboardingActivityTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Context context;
    private final List<ActivityController<?>> controllers = new ArrayList<>();

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        resetPrefs();
        KeepADB.resetForTesting();
        KeepADBOnboarding.setAutoStartEnabledForTesting(true);
    }

    @After
    public void tearDown() {
        for (int i = controllers.size() - 1; i >= 0; i--) {
            try {
                controllers.get(i).pause().stop().destroy();
            } catch (RuntimeException ignored) {
                // Already finished.
            }
        }
        resetPrefs();
        KeepADB.resetForTesting();
        KeepADBForceMode.resetForTesting();
    }

    // ---- Hand-over from the home screen -----------------------------------------------------------

    @Test
    public void homeScreenHandsOverUntilTheAssistantWasClosed() {
        ActivityController<MainActivity> main = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(main);
        Intent handOver = shadowOf(main.get()).getNextStartedActivity();

        assertTrue("the home screen steps aside", main.get().isFinishing());
        assertEquals(OnboardingActivity.class.getName(), handOver.getComponent().getClassName());

        OnboardingActivity assistant = start(handOver);
        click(assistant, R.id.onboarding_secondary); // Later
        assertTrue(assistant.isFinishing());
        assertEquals(KeepADBOnboarding.CURRENT_VERSION,
                KeepADBPreferences.getOnboardingCompletedVersion(context));
        // Closing opens the home screen; take that start off the queue before the next check.
        assertEquals(MainActivity.class.getName(),
                shadowOf(assistant).getNextStartedActivity().getComponent().getClassName());

        // The other side: once closed, the home screen stays.
        ActivityController<MainActivity> again =
                Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(again);
        assertFalse(again.get().isFinishing());
        assertNull(shadowOf(again.get()).peekNextStartedActivity());
    }

    @Test
    public void closingTheAssistantOpensTheHomeScreenOnlyAfterTheHandOver() {
        OnboardingActivity handedOver = start(OnboardingActivity.autoStartIntent(context));
        click(handedOver, R.id.onboarding_secondary);
        Intent next = shadowOf(handedOver).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), next.getComponent().getClassName());

        // From the Settings the same close returns to the Settings, not to a second home screen.
        OnboardingActivity fromSettings = start(OnboardingActivity.fullIntent(context));
        click(fromSettings, R.id.onboarding_secondary);
        assertNull(shadowOf(fromSettings).getNextStartedActivity());
        assertTrue(fromSettings.isFinishing());
    }

    // ---- New installation: Next on every step == Later on the intro ---------------------------------

    @Test
    public void newInstallNextOnEveryStepStoresWhatLaterStores() {
        Map<String, String> later = runNewInstall(false);
        resetPrefs();
        KeepADB.resetForTesting();
        Map<String, String> walkedThrough = runNewInstall(true);

        assertEquals("Next without input must store exactly what Later stores", later, walkedThrough);
        assertEquals("false", walkedThrough.get(KeepADBPreferences.KEY_ONBOARDING_EXISTING_INSTALL));
        assertFalse("no setting key is written by a step", walkedThrough.containsKey("keep_alive_enabled"));
        assertFalse(walkedThrough.containsKey(KeepADBPreferences.KEY_NOTIFICATION_PRIVACY_ENABLED));
    }

    @Test
    public void newInstallStartsOnTheSafeChoices() {
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next); // to Keep-Alive
        assertEquals("Off", checkedTitle(assistant)); // F2: Keep-Alive preselected Off
        click(assistant, R.id.onboarding_next); // to protection
        assertEquals(context.getString(R.string.force_level_maximum), checkedTitle(assistant));
    }

    @Test
    public void newInstallChangedCardIsStored() {
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next);
        cards(assistant).get(1).performClick(); // Keep-Alive: On
        click(assistant, R.id.onboarding_next);
        cards(assistant).get(1).performClick(); // Balanced
        advanceTo(assistant, KeepADBOnboarding.Step.WEBHOOK); // past permissions and Wi-Fi
        click(assistant, R.id.onboarding_next);
        click(assistant, R.id.onboarding_next); // Done

        assertTrue(KeepADBPreferences.isKeepAliveEnabled(context));
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.BALANCED,
                KeepADBTrustedNetwork.getProtectionLevel(context));
    }

    private Map<String, String> runNewInstall(boolean walkThrough) {
        OnboardingActivity assistant = startHandedOver();
        if (!walkThrough) {
            click(assistant, R.id.onboarding_secondary);
        } else {
            click(assistant, R.id.onboarding_next); // intro -> keep-alive
            for (int i = 0; i < OnboardingActivity.buildSteps().size(); i++) {
                click(assistant, R.id.onboarding_next);
            }
            click(assistant, R.id.onboarding_next); // Done on the summary
        }
        assertTrue(assistant.isFinishing());
        // Both ends are followed by the same read of the home screen.
        KeepADBTrustedNetwork.getMode(context);
        Map<String, String> result = snapshot();
        // Independent installs have independent display episodes, but identical settings/causes.
        String warningState = result.get(KeepADBWarningState.KEY);
        if (warningState != null) {
            try {
                org.json.JSONObject state = new org.json.JSONObject(warningState);
                java.util.Iterator<String> keys = state.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (key.startsWith("reason_episode_")) {
                        assertFalse("an observed episode has a token", state.getString(key).isEmpty());
                        state.put(key, "independent-episode");
                    }
                }
                result.put(KeepADBWarningState.KEY, state.toString());
            } catch (org.json.JSONException invalid) {
                throw new AssertionError("warning display state must remain valid", invalid);
            }
        }
        return result;
    }

    // ---- Existing installation: Next changes nothing -----------------------------------------------

    @Test
    public void existingInstallNextWithoutInputLeavesEveryKeyUnchanged() {
        for (int variant = 0; variant < 3; variant++) {
            resetPrefs();
            KeepADB.resetForTesting();
            seedExisting(variant);
            OnboardingActivity assistant = startHandedOver();
            Map<String, String> before = snapshotWithoutAssistantKeys();
            assertFalse(before.isEmpty());

            click(assistant, R.id.onboarding_next);
            for (int i = 0; i < OnboardingActivity.buildSteps().size(); i++) {
                click(assistant, R.id.onboarding_next);
            }
            click(assistant, R.id.onboarding_next);

            assertEquals("variant " + variant + ": Next must not move any stored key", before,
                    snapshotWithoutAssistantKeys());
            assertEquals(KeepADBOnboarding.CURRENT_VERSION,
                    KeepADBPreferences.getOnboardingCompletedVersion(context));
        }
    }

    @Test
    public void existingInstallChangedCardIsStoredAndKeepsTheOldLists() {
        seedExisting(0); // all Wi-Fi, webhook over http
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next);
        click(assistant, R.id.onboarding_next); // protection: legacy card is preselected
        List<View> protection = cards(assistant);
        assertEquals(4, protection.size()); // legacy card, two presets, force
        assertEquals(context.getString(R.string.force_level_legacy_all), title(protection.get(0)));
        assertTrue(protection.get(0).isActivated());
        protection.get(1).performClick(); // Maximum security
        advanceTo(assistant, KeepADBOnboarding.Step.WEBHOOK);
        click(assistant, R.id.onboarding_next);
        click(assistant, R.id.onboarding_next);

        assertEquals(KeepADBTrustedNetwork.MODE_ALLOWLIST, KeepADBTrustedNetwork.getMode(context));
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        assertTrue("Keep-Alive was not touched", KeepADBPreferences.isKeepAliveEnabled(context));
        assertFalse(KeepADBTrustedNetwork.isSsidMatchingEnabled(context));
        assertEquals("the name list stays stored", 1, KeepADBTrustedNetwork.getSsidEntries(context).size());
        assertEquals(1, KeepADBTrustedNetwork.getEntries(context).size());
    }

    @Test
    public void leavingThePreviousNameListSwitchesItOffButKeepsItsEntries() {
        seedExisting(1); // allowlist + name list
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        OnboardingActivity assistant = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        List<View> cards = cards(assistant);
        assertEquals(context.getString(R.string.force_level_legacy_names), title(cards.get(0)));
        cards.get(2).performClick(); // Balanced
        click(assistant, R.id.onboarding_next);

        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.BALANCED,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        assertFalse(KeepADBTrustedNetwork.isSsidMatchingEnabled(context));
        assertEquals(1, KeepADBTrustedNetwork.getSsidEntries(context).size());
    }

    // ---- Markings ------------------------------------------------------------------------------------

    @Test
    public void lessSecureIsMarkedForExactlyTheThreeListedValues() {
        assertTrue("defaults carry no mark", KeepADBOnboarding.lessSecure(context).isEmpty());

        // Values the concept does NOT list must stay unmarked.
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBTrustedNetwork.setTrustByNameEnabled(context, true);
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        KeepADBPreferences.setRegisterWebhookUrl(context, "https://example.org/register/x");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        assertTrue(KeepADBOnboarding.lessSecure(context).isEmpty());
        KeepADBPreferences.setRegisterWebhookUrl(context, "http://example.org/register/x");
        KeepADBPreferences.setRegisterWebhookEnabled(context, false);
        assertTrue("a disabled webhook sends nothing", KeepADBOnboarding.lessSecure(context).isEmpty());
        resetPrefs();

        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        assertEquals(List.of(KeepADBOnboarding.LessSecure.PROTECTION_ALL_WIFI),
                KeepADBOnboarding.lessSecure(context));
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);

        // #904: details in notifications are the default now and no longer marked, whichever way
        // the notification privacy switch stands.
        KeepADBPreferences.setNotificationPrivacyEnabled(context, false);
        assertTrue(KeepADBOnboarding.lessSecure(context).isEmpty());
        KeepADBPreferences.setNotificationPrivacyEnabled(context, true);
        assertTrue(KeepADBOnboarding.lessSecure(context).isEmpty());

        KeepADBPreferences.setRegisterWebhookUrl(context, "http://example.org/register/x");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        assertEquals(List.of(KeepADBOnboarding.LessSecure.WEBHOOK_CLEARTEXT),
                KeepADBOnboarding.lessSecure(context));
        KeepADBPreferences.setRegisterWebhookEnabled(context, false);

        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.DEFAULT, true));
        assertEquals(List.of(KeepADBOnboarding.LessSecure.FORCE_MODE),
                KeepADBOnboarding.lessSecure(context));
    }

    @Test
    public void badgesFollowTheStoredValueOnTheCards() {
        // All Wi-Fi: its card carries "Less secure", the neutral cards do not.
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        OnboardingActivity protection = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        assertEquals(List.of("Less secure", "Recommended", "", "Not recommended"), badges(protection));

        // Balanced and the name list are a note, never "Less secure".
        resetPrefs();
        KeepADBTrustedNetwork.setTrustByNameEnabled(context, true);
        assertEquals(List.of("Recommended", "Note", "Not recommended"), badges(start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION))));

        // The previous name list is a note as well: its card carries "Note", not "Less secure".
        resetPrefs();
        KeepADBTrustedNetwork.addSsid(context, "Garten");
        KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST,
                KeepADBTrustedNetwork.getProtectionLevel(context));
        assertEquals(List.of("Note", "Recommended", "", "Not recommended"), badges(start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION))));

        // Defaults: nothing is marked less secure on any step.
        resetPrefs();
        for (KeepADBOnboarding.Step step : KeepADBOnboarding.Step.values()) {
            for (String badge : badges(start(OnboardingActivity.stepIntent(context, step)))) {
                assertFalse(step.id, "Less secure".equals(badge));
            }
        }
    }

    @Test
    public void existingIntroCountsTheMarkedSettings() {
        seedExisting(0);
        OnboardingActivity assistant = startHandedOver();
        assertEquals(context.getString(R.string.onboarding_intro_title_existing), pageTitle(assistant));
        assertEquals(context.getString(R.string.onboarding_intro_body_existing), introBody(assistant));
        assertTrue(allText(assistant).contains(
                context.getString(R.string.onboarding_intro_less_secure)));

        resetPrefs();
        KeepADB.resetForTesting();
        OnboardingActivity fresh = startHandedOver();
        assertEquals(context.getString(R.string.onboarding_intro_title_new,
                OnboardingActivity.buildSteps().size()), pageTitle(fresh));
        assertEquals(context.getString(R.string.onboarding_intro_body_new), introBody(fresh));
    }

    private static String introBody(OnboardingActivity assistant) {
        return ((TextView) assistant.findViewById(R.id.onboarding_page_question)).getText().toString();
    }

    /**
     * #797 (point 4 of #782): the intro of an existing installation counts the webhook over
     * {@code http://} and an active force mode, and since #768 the assistant can change both (the
     * webhook step, the force row of the protection step). Each marks the intro alone, and a
     * stored setting without either mark does not.
     */
    @Test
    public void existingIntroMarksAnHttpWebhookAndAnActiveForceEachOnItsOwn() {
        KeepADBPreferences.setKeepAliveEnabled(context, true); // an existing installation, nothing marked
        assertFalse("control: nothing less secure", allText(startHandedOver()).contains(
                context.getString(R.string.onboarding_intro_less_secure)));

        KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.64.0.1:5000/register/x");
        KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        assertEquals(List.of(KeepADBOnboarding.LessSecure.WEBHOOK_CLEARTEXT),
                KeepADBOnboarding.lessSecure(context));
        assertTrue("webhook alone", allText(startHandedOver()).contains(
                context.getString(R.string.onboarding_intro_less_secure)));

        KeepADBPreferences.setRegisterWebhookEnabled(context, false);
        KeepADBForceMode.setClockForTesting(new KeepADBForceTestSupport.TestClock());
        assertTrue(KeepADBForceMode.activate(context, KeepADBForceMode.Span.HOUR_1, false));
        assertEquals(List.of(KeepADBOnboarding.LessSecure.FORCE_MODE),
                KeepADBOnboarding.lessSecure(context));
        assertTrue("force alone", allText(startHandedOver()).contains(
                context.getString(R.string.onboarding_intro_less_secure)));
    }

    // ---- Single-step mode ---------------------------------------------------------------------------

    @Test
    public void singleStepModeWorksForEveryStep() {
        for (KeepADBOnboarding.Step step : KeepADBOnboarding.Step.values()) {
            resetPrefs();
            OnboardingStep expected = null;
            for (OnboardingStep candidate : OnboardingActivity.buildSteps()) {
                if (candidate.id == step) expected = candidate;
            }
            assertNotNull("a step without a class: " + step, expected);

            OnboardingActivity assistant = start(OnboardingActivity.stepIntent(context, step));
            assertEquals(step.id, context.getString(expected.titleRes),
                    text(assistant, R.id.onboarding_header_title));
            assertEquals(View.GONE, assistant.findViewById(R.id.onboarding_header_counter).getVisibility());
            assertEquals(View.GONE, assistant.findViewById(R.id.onboarding_progress).getVisibility());
            assertEquals(View.GONE, assistant.findViewById(R.id.onboarding_back).getVisibility());
            assertEquals(View.GONE, assistant.findViewById(R.id.onboarding_secondary).getVisibility());
            assertEquals(context.getString(R.string.onboarding_done),
                    text(assistant, R.id.onboarding_next));
            assertTrue("a step shows something: " + step,
                    ((ViewGroup) assistant.findViewById(R.id.onboarding_page_content))
                            .getChildCount() > 0);

            click(assistant, R.id.onboarding_next);
            assertTrue(assistant.isFinishing());
            assertEquals("the single step never marks the assistant closed", 0,
                    KeepADBPreferences.getOnboardingCompletedVersion(context));
        }
    }

    /**
     * A notification target tapped before the assistant was ever closed (#782): leaving the single
     * step opens the home screen, which stays -- the one answered question does not turn into the
     * full assistant. Only the next plain start hands over, once; every way out of that (here Back
     * on its intro) marks it closed. No detour after the step, and no loop.
     */
    @Test
    public void aNotificationTargetBeforeTheFirstCloseDoesNotHandOverAfterTheStepAndNoLoop() {
        OnboardingActivity single = start(OnboardingActivity.notificationIntent(context,
                KeepADBOnboarding.Step.PERMISSIONS, "system"));
        click(single, R.id.onboarding_next); // Done
        Intent home = shadowOf(single).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), home.getComponent().getClassName());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));

        ActivityController<MainActivity> main =
                Robolectric.buildActivity(MainActivity.class, home).setup();
        controllers.add(main);
        assertFalse("the home screen stays after the single step", main.get().isFinishing());
        assertNull(shadowOf(main.get()).peekNextStartedActivity());
        assertEquals("the assistant is still not closed", 0,
                KeepADBPreferences.getOnboardingCompletedVersion(context));

        // The next plain start hands over to the full assistant once, as before.
        ActivityController<MainActivity> plain = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(plain);
        Intent handOver = shadowOf(plain.get()).getNextStartedActivity();
        assertTrue(plain.get().isFinishing());
        assertEquals(OnboardingActivity.class.getName(), handOver.getComponent().getClassName());
        assertNull("the hand-over is the full assistant", handOver.getStringExtra(OnboardingActivity.EXTRA_STEP));

        OnboardingActivity full = start(handOver);
        full.onBackPressed(); // Back on the intro acts as Later
        Intent again = shadowOf(full).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), again.getComponent().getClassName());
        ActivityController<MainActivity> second =
                Robolectric.buildActivity(MainActivity.class, again).setup();
        controllers.add(second);
        assertFalse("the home screen stays: no second hand-over", second.get().isFinishing());
        assertNull(shadowOf(second.get()).peekNextStartedActivity());
    }

    /** Single-step mode: the close button leaves too, and never marks the assistant closed. */
    @Test
    public void theCloseButtonOfASingleStepDoesNotMarkTheAssistantClosed() {
        OnboardingActivity single = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        click(single, R.id.onboarding_close);
        assertTrue(single.isFinishing());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));
    }

    @Test
    public void singleStepDoneStoresTheChoiceAndBackDoesNot() {
        OnboardingActivity done = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        cards(done).get(1).performClick(); // Balanced
        click(done, R.id.onboarding_next);
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.BALANCED,
                KeepADBTrustedNetwork.getProtectionLevel(context));

        resetPrefs();
        OnboardingActivity back = start(
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PROTECTION));
        cards(back).get(1).performClick();
        back.onBackPressed();
        assertTrue(back.isFinishing());
        assertEquals(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                KeepADBTrustedNetwork.getProtectionLevel(context));
    }

    @Test
    public void unknownStepFallsBackToTheFullAssistant() {
        OnboardingActivity assistant = start(
                OnboardingActivity.fullIntent(context).putExtra(OnboardingActivity.EXTRA_STEP, "nope"));
        assertEquals(context.getString(R.string.onboarding_intro_title_new,
                OnboardingActivity.buildSteps().size()), pageTitle(assistant));
    }

    /** #1347: opened by the user, the intro neither announces an update nor promises safe defaults. */
    @Test
    public void openedByTheUserTheIntroSaysThatCurrentValuesAreKept() {
        for (boolean existing : new boolean[] {false, true}) {
            resetPrefs();
            KeepADB.resetForTesting();
            if (existing) seedExisting(0);
            OnboardingActivity assistant = start(OnboardingActivity.fullIntent(context));
            assertEquals(context.getString(R.string.onboarding_intro_title_new,
                    OnboardingActivity.buildSteps().size()), pageTitle(assistant));
            assertEquals(context.getString(R.string.onboarding_intro_body_reopened), introBody(assistant));
            assertEquals(existing, allText(assistant).contains(
                    context.getString(R.string.onboarding_intro_less_secure)));
        }
    }

    // ---- Back --------------------------------------------------------------------------------------

    @Test
    public void systemBackGoesOneStepBackAndOnTheIntroActsAsLater() {
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next); // Keep-Alive
        click(assistant, R.id.onboarding_next); // protection
        assertEquals(context.getString(R.string.onboarding_protection_title), pageTitle(assistant));

        assistant.onBackPressed();
        assertEquals(context.getString(R.string.settings_section_keep_alive), pageTitle(assistant));
        assistant.onBackPressed();
        assertEquals(context.getString(R.string.onboarding_intro_title_new,
                OnboardingActivity.buildSteps().size()), pageTitle(assistant));
        assertFalse(assistant.isFinishing());
        assertEquals(0, KeepADBPreferences.getOnboardingCompletedVersion(context));

        assistant.onBackPressed(); // on the intro: Later
        assertTrue(assistant.isFinishing());
        assertEquals(KeepADBOnboarding.CURRENT_VERSION,
                KeepADBPreferences.getOnboardingCompletedVersion(context));
    }

    @Test
    public void backDiscardsThePendingChoiceOfTheLeftPage() {
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next);
        cards(assistant).get(1).performClick(); // Keep-Alive On, not yet taken over
        assistant.onBackPressed();
        assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        click(assistant, R.id.onboarding_next);
        assertEquals("Off", checkedTitle(assistant));
    }

    // ---- Settings entries ---------------------------------------------------------------------------

    @Test
    public void settingsRowsOpenTheAssistantAndTheProtectionPage() {
        ActivityController<SettingsActivity> settings =
                Robolectric.buildActivity(SettingsActivity.class).setup();
        controllers.add(settings);
        SettingsActivity activity = settings.get();

        assertTrue(text(activity, R.id.settings_onboarding_summary).contains(
                context.getString(R.string.force_level_maximum)));
        activity.findViewById(R.id.settings_onboarding_row).performClick();
        Intent whole = shadowOf(activity).getNextStartedActivity();
        assertEquals(new ComponentName(context, OnboardingActivity.class), whole.getComponent());
        assertFalse(whole.hasExtra(OnboardingActivity.EXTRA_STEP));

        // #959: the level is chosen on the Protection page, not in the assistant's step.
        activity.findViewById(R.id.settings_protection_row).performClick();
        Intent page = shadowOf(activity).getNextStartedActivity();
        assertEquals(new ComponentName(context, ProtectionActivity.class), page.getComponent());
        assertFalse(page.hasExtra(OnboardingActivity.EXTRA_STEP));
        assertTrue(activity.findViewById(R.id.settings_protection_row).isClickable());
    }

    // ---- Rotation and accessibility -----------------------------------------------------------------

    @Test
    public void rotationKeepsThePageAndThePendingChoice() {
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.fullIntent(context)).setup();
        controllers.add(controller);
        click(controller.get(), R.id.onboarding_next);
        cards(controller.get()).get(1).performClick(); // Keep-Alive On, pending
        controller.recreate();
        OnboardingActivity again = controller.get();

        assertEquals(context.getString(R.string.settings_section_keep_alive), pageTitle(again));
        assertEquals("On", checkedTitle(again));
        assertFalse("pending, not stored", KeepADBPreferences.isKeepAliveEnabled(context));
    }

    /** #1337: every card shares one indicator ID, so a restored view state must not reach it. */
    @Test
    public void recreationKeepsTheRadioIndicatorOfEveryChoice() {
        for (KeepADBOnboarding.Step step : new KeepADBOnboarding.Step[] {
                KeepADBOnboarding.Step.KEEP_ALIVE, KeepADBOnboarding.Step.PROTECTION}) {
            ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                    OnboardingActivity.class, OnboardingActivity.fullIntent(context)).setup();
            controllers.add(controller);
            advanceTo(controller.get(), step);
            int count = cards(controller.get()).size();
            for (int choice = -1; choice < count; choice++) { // -1: the default, nothing tapped
                if (choice >= 0) cards(controller.get()).get(choice).performClick();
                String chosen = checkedTitle(controller.get());
                assertIndicatorsMatch(controller.get(), chosen);
                controller.recreate();
                assertEquals(chosen, checkedTitle(controller.get()));
                assertIndicatorsMatch(controller.get(), chosen);
            }
        }
        assertFalse("pending, not stored", KeepADBPreferences.isKeepAliveEnabled(context));
    }

    private void assertIndicatorsMatch(OnboardingActivity activity, String chosen) {
        for (View card : cards(activity)) {
            boolean expected = title(card).equals(chosen);
            assertEquals("circle of " + title(card), expected,
                    ((android.widget.RadioButton) card.findViewById(R.id.choice_indicator)).isChecked());
            assertEquals("spoken state of " + title(card), expected,
                    card.createAccessibilityNodeInfo().isChecked());
        }
    }

    @Test
    @Config(qualifiers = "w599dp-h900dp")
    public void resizingReflowsThePendingChoiceWithoutSavingOrAdvancing() {
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class, OnboardingActivity.fullIntent(context)).setup();
        controllers.add(controller);
        click(controller.get(), R.id.onboarding_next);
        cards(controller.get()).get(1).performClick();
        for (int width : new int[] {600, 840, 599}) {
            RuntimeEnvironment.setQualifiers("w" + width + "dp-h900dp");
            controller.recreate();
            OnboardingActivity again = controller.get();
            assertEquals(context.getString(R.string.settings_section_keep_alive), pageTitle(again));
            assertEquals("On", checkedTitle(again));
            assertFalse("resize does not commit", KeepADBPreferences.isKeepAliveEnabled(context));
            assertComparison(again, width);
        }
    }

    @Test
    @Config(qualifiers = "w599dp-h900dp")
    public void standaloneWebhookDraftSurvivesWideResizeAndRotationWithoutSaving() {
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class,
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.WEBHOOK)).setup();
        controllers.add(controller);
        String draft = "https://example.org/register/pending";
        android.widget.EditText input = controller.get().findViewById(R.id.settings_webhook_url);
        input.setText(draft);
        input.requestFocus();
        for (String qualifiers : new String[] {"w840dp-h900dp", "w1024dp-h600dp-land",
                "w599dp-h900dp-port"}) {
            RuntimeEnvironment.setQualifiers(qualifiers);
            controller.recreate();
            OnboardingActivity again = controller.get();
            assertEquals(draft, text(again, R.id.settings_webhook_url));
            assertEquals(context.getString(R.string.onboarding_done),
                    text(again, R.id.onboarding_next));
            assertEquals(View.GONE, again.findViewById(R.id.onboarding_header_counter).getVisibility());
            assertFalse("draft does not enable", KeepADBPreferences.isRegisterWebhookEnabled(context));
            assertNull("draft does not save", KeepADBPreferences.getRegisterWebhookUrl(context));
            assertTrue(again.findViewById(R.id.settings_webhook_url).isFocusable());
        }
    }

    private OnboardingActivity webhookStepWith(String typed) {
        ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                OnboardingActivity.class,
                OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.WEBHOOK)).setup();
        controllers.add(controller);
        ((android.widget.EditText) controller.get().findViewById(R.id.settings_webhook_url)).setText(typed);
        return controller.get();
    }

    /** #888 (s20 beta test): "Next" saves a typed URL like "Save URL" and switches sync on. */
    @Test
    public void nextSavesATypedWebhookUrlAndEnablesSync() {
        OnboardingActivity assistant = webhookStepWith("https://example.org/register/s20");

        click(assistant, R.id.onboarding_next);

        assertEquals("https://example.org/register/s20", KeepADBPreferences.getRegisterWebhookUrl(context));
        assertTrue(KeepADBPreferences.isRegisterWebhookEnabled(context));
        assertTrue(assistant.isFinishing());
    }

    /** #888: an invalid URL is not discarded: the step stays open with the error. */
    @Test
    public void nextKeepsTheStepOpenOnAnInvalidWebhookUrl() {
        OnboardingActivity assistant = webhookStepWith("not a url");

        click(assistant, R.id.onboarding_next);

        assertFalse(assistant.isFinishing());
        assertEquals(View.VISIBLE, assistant.findViewById(R.id.settings_webhook_error).getVisibility());
        assertNull(KeepADBPreferences.getRegisterWebhookUrl(context));
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(context));
    }

    /** #888: an unchanged URL of a webhook switched off on purpose is not switched back on. */
    @Test
    public void nextLeavesAnUnchangedUrlOfADisabledWebhookOff() {
        KeepADBPreferences.setRegisterWebhookUrl(context, "https://example.org/register/s20");
        KeepADBPreferences.setRegisterWebhookEnabled(context, false);
        OnboardingActivity assistant = webhookStepWith("https://example.org/register/s20");

        click(assistant, R.id.onboarding_next);

        assertTrue(assistant.isFinishing());
        assertFalse(KeepADBPreferences.isRegisterWebhookEnabled(context));
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp")
    public void legacyAndForceStayOutsideTheNormalProtectionComparison() {
        seedExisting(1); // allowlist + name list
        OnboardingActivity assistant = start(OnboardingActivity.stepIntent(context,
                KeepADBOnboarding.Step.PROTECTION));
        List<View> choices = cards(assistant);
        ViewGroup content = assistant.findViewById(R.id.onboarding_page_content);
        assertEquals(4, choices.size());
        assertEquals(content, choices.get(0).getParent());
        assertEquals(choices.get(1).getParent(), choices.get(2).getParent());
        assertEquals(content, choices.get(3).getParent());
        assertTrue(choices.get(0).isActivated());
        choices.get(2).performClick();
        assertTrue(choices.get(2).isActivated());
        assertEquals("selection remains pending", KeepADBTrustedNetwork.ProtectionLevel.LEGACY_NAME_LIST,
                KeepADBTrustedNetwork.getProtectionLevel(context));
    }

    @Test
    @Config(qualifiers = "w599dp-h900dp")
    public void protectionKeepsItsPendingChoiceAcrossTheWideBoundary() {
        for (KeepADBOnboarding.Step step : new KeepADBOnboarding.Step[] {
                KeepADBOnboarding.Step.PROTECTION}) {
            RuntimeEnvironment.setQualifiers("w599dp-h900dp");
            ActivityController<OnboardingActivity> controller = Robolectric.buildActivity(
                    OnboardingActivity.class, OnboardingActivity.stepIntent(context, step)).setup();
            controllers.add(controller);
            cards(controller.get()).get(1).performClick();
            String pendingTitle = checkedTitle(controller.get());
            RuntimeEnvironment.setQualifiers("w840dp-h600dp-land");
            controller.recreate();
            assertEquals(pendingTitle, checkedTitle(controller.get()));
            assertComparison(controller.get(), 840);
            assertEquals(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                    KeepADBTrustedNetwork.getProtectionLevel(context));
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h900dp")
    public void assistantWidthAndFontMatrixKeepsEveryTaskInsideItsReadablePage() {
        for (int width : new int[] {360, 599, 600, 601, 840, 1024}) {
            for (boolean landscape : new boolean[] {false, true}) {
                RuntimeEnvironment.setQualifiers("w" + width + "dp-h"
                        + (landscape ? 360 : 1100) + "dp-" + (landscape ? "land" : "port"));
                for (float fontScale : new float[] {1f, 1.3f, 2f}) {
                    RuntimeEnvironment.setFontScale(fontScale);
                    OnboardingActivity assistant = start(OnboardingActivity.fullIntent(context));
                    int steps = OnboardingActivity.buildSteps().size();
                    for (int page = 0; page <= steps + 1; page++) {
                        View root = assistant.getWindow().getDecorView();
                        float density = assistant.getResources().getDisplayMetrics().density;
                        int pixels = Math.round(width * density);
                        root.measure(View.MeasureSpec.makeMeasureSpec(pixels, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(Math.round(
                                        (landscape ? 360 : 1100) * density), View.MeasureSpec.EXACTLY));
                        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
                        String where = width + "dp, " + fontScale + ", page " + page;
                        assertInside(root, 0, pixels, where);
                        View task = assistant.findViewById(R.id.onboarding_page);
                        boolean comparison = page == 1 || page == 2;
                        int maximum = Math.round((comparison ? 840 : 640) * density);
                        assertTrue(where + ": bounded task", task.getWidth() <= maximum);
                        View viewport = assistant.findViewById(R.id.onboarding_scroll);
                        assertEquals(where + ": centered task", (viewport.getWidth() - task.getWidth()) / 2,
                                task.getLeft(), 1);
                        if (comparison) assertComparison(assistant, width);
                        if (page <= steps) click(assistant, R.id.onboarding_next);
                    }
                }
            }
        }
    }

    private void assertComparison(OnboardingActivity assistant, int width) {
        List<View> choices = cards(assistant);
        View first = choices.get(0);
        View second = choices.get(1);
        assertEquals(first.getParent(), second.getParent());
        android.widget.LinearLayout pair = (android.widget.LinearLayout) first.getParent();
        assertEquals(width >= 600 ? android.widget.LinearLayout.HORIZONTAL
                : android.widget.LinearLayout.VERTICAL, pair.getOrientation());
        assertTrue("both cards remain focus targets", first.isFocusable() && second.isFocusable());
        if (width >= 600 && first.getWidth() > 0) {
            assertEquals("equal comparison widths", first.getWidth(), second.getWidth(), 1);
            assertEquals("aligned options", first.getTop(), second.getTop());
            assertTrue("options have a gap", second.getLeft() > first.getRight());
        }
    }

    @Test
    public void choiceCardIsOneRadioButtonNodeWithItsTextAndState() {
        OnboardingActivity assistant = startHandedOver();
        click(assistant, R.id.onboarding_next);
        List<View> cards = cards(assistant);
        AccessibilityNodeInfo off = cards.get(0).createAccessibilityNodeInfo();
        AccessibilityNodeInfo on = cards.get(1).createAccessibilityNodeInfo();

        assertEquals("android.widget.RadioButton", off.getClassName().toString());
        assertTrue(off.isCheckable());
        assertTrue(off.isChecked());
        assertFalse(on.isChecked());
        assertTrue(off.getContentDescription().toString().contains(
                context.getString(R.string.onboarding_keep_alive_off_body)));
    }

    @Test
    @Config(sdk = 34, qualifiers = "w320dp-h640dp")
    public void narrowDisplayWithLargeFontKeepsEverythingInsideAndStacksTheBar() {
        RuntimeEnvironment.setFontScale(2.0f);
        OnboardingActivity assistant = startHandedOver();
        assertEquals(2.0f, assistant.getResources().getConfiguration().fontScale, 0.001f);
        assertEquals(320, assistant.getResources().getConfiguration().screenWidthDp);
        int steps = OnboardingActivity.buildSteps().size();
        for (int page = 0; page <= steps + 1; page++) {
            View root = assistant.getWindow().getDecorView();
            int width = Math.round(320 * context.getResources().getDisplayMetrics().density);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(8000, View.MeasureSpec.AT_MOST));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
            assertInside(root, 0, width, "page " + page);

            android.widget.LinearLayout bar = assistant.findViewById(R.id.onboarding_bottom_bar);
            assertEquals("stacked bar", android.widget.LinearLayout.VERTICAL, bar.getOrientation());
            View next = assistant.findViewById(R.id.onboarding_next);
            assertEquals("Next fills the bar", bar.getMeasuredWidth() - bar.getPaddingLeft()
                    - bar.getPaddingRight(), next.getMeasuredWidth());
            if (page <= steps) click(assistant, R.id.onboarding_next);
        }
    }

    // ---- Helpers ---------------------------------------------------------------------------------------

    /** Every visible view lies within the screen width; no text is cut by an ellipsis or a line cap. */
    private void assertInside(View view, int parentLeft, int width, String where) {
        if (view.getVisibility() != View.VISIBLE) return;
        int left = parentLeft + view.getLeft();
        assertTrue(where + ": " + view.getClass().getSimpleName() + " ends at " + (left + view.getWidth())
                + " of " + width, left + view.getWidth() <= width + 1);
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            assertNull(where + ": no ellipsis", text.getEllipsize());
            // An input field is one line on purpose (a URL scrolls sideways); it cuts no text.
            if (!(view instanceof android.widget.EditText)) {
                assertTrue(where + ": no line cap", text.getMaxLines() >= 100);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                assertInside(group.getChildAt(i), left - view.getScrollX(), width, where);
            }
        }
    }

    /**
     * A new installation as the application leaves it at its first start: nothing stored but the
     * marker of the privacy migration (#904). Clearing alone would drop that marker, and the first
     * read of a privacy switch would then migrate the half-built state as an "existing" one.
     */
    private void resetPrefs() {
        prefs().edit().clear().commit();
        KeepADBPreferencesMigrations.migratePrivacySplit(context);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private OnboardingActivity start(Intent intent) {
        ActivityController<OnboardingActivity> controller =
                Robolectric.buildActivity(OnboardingActivity.class, intent).setup();
        controllers.add(controller);
        return controller.get();
    }

    /** Opens the assistant the way a user reaches it: through the home screen's hand-over. */
    private OnboardingActivity startHandedOver() {
        ActivityController<MainActivity> main = Robolectric.buildActivity(MainActivity.class).setup();
        controllers.add(main);
        Intent handOver = shadowOf(main.get()).peekNextStartedActivity();
        assertNotNull("the home screen did not hand over", handOver);
        return start(handOver);
    }

    /** Presses "Next" until the page of {@code step} shows (from the intro or from an earlier step). */
    private void advanceTo(OnboardingActivity assistant, KeepADBOnboarding.Step step) {
        String wanted = null;
        for (OnboardingStep candidate : OnboardingActivity.buildSteps()) {
            if (candidate.id == step) wanted = context.getString(candidate.titleRes);
        }
        assertNotNull(step.id, wanted);
        for (int i = 0; i < 12 && !wanted.equals(pageTitle(assistant)); i++) {
            click(assistant, R.id.onboarding_next);
        }
        assertEquals(wanted, pageTitle(assistant));
    }

    private void click(android.app.Activity activity, int id) {
        View view = activity.findViewById(id);
        assertEquals("button " + id + " must be visible", View.VISIBLE, view.getVisibility());
        view.performClick();
    }

    private String text(android.app.Activity activity, int id) {
        return ((TextView) activity.findViewById(id)).getText().toString();
    }

    private String pageTitle(OnboardingActivity activity) {
        return text(activity, R.id.onboarding_page_title);
    }

    private List<View> cards(android.app.Activity activity) {
        List<View> result = new ArrayList<>();
        collect(activity.findViewById(R.id.onboarding_page_content), result);
        return result;
    }

    private void collect(View view, List<View> out) {
        if (view.getId() == R.id.choice_card) out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
        }
    }

    private String title(View card) {
        return ((TextView) card.findViewById(R.id.choice_title)).getText().toString();
    }

    private String checkedTitle(android.app.Activity activity) {
        String found = null;
        for (View card : cards(activity)) {
            if (card.isActivated()) {
                assertNull("exactly one card is chosen", found);
                found = title(card);
            }
        }
        return found;
    }

    private List<String> badges(android.app.Activity activity) {
        List<String> result = new ArrayList<>();
        for (View card : cards(activity)) {
            TextView badge = card.findViewById(R.id.choice_badge);
            result.add(badge.getVisibility() == View.VISIBLE ? badge.getText().toString() : "");
        }
        return result;
    }

    private String allText(android.app.Activity activity) {
        StringBuilder out = new StringBuilder();
        appendText(activity.findViewById(R.id.onboarding_page), out);
        return out.toString();
    }

    private void appendText(View view, StringBuilder out) {
        if (view instanceof TextView) out.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) appendText(group.getChildAt(i), out);
        }
    }

    /**
     * An existing installation, three flavours. 0: all Wi-Fi, details on, Keep-Alive on, webhook
     * over http, previous name list stored; 1: allowlist plus an active name list; 2: balanced,
     * everything else default except unrelated settings.
     */
    private void seedExisting(int variant) {
        SharedPreferences.Editor editor = prefs().edit();
        editor.putBoolean("last_desired_on", true);
        editor.putString("app_language", "");
        editor.putBoolean("privacy_mode_enabled", variant == 2);
        editor.putBoolean("advice_banner_visible", false);
        editor.commit();
        KeepADBTrustedNetwork.addBssid(context, "AA:BB:CC:11:22:33", "Heimnetz");
        KeepADBTrustedNetwork.addSsid(context, "Garten");
        if (variant == 0) {
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
            KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
            prefs().edit().putBoolean("keep_alive_enabled", true)
                    .commit();
            KeepADBPreferences.setRegisterWebhookUrl(context, "http://100.111.111.21:50829/register/s20");
            KeepADBPreferences.setRegisterWebhookEnabled(context, true);
        } else if (variant == 1) {
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
            KeepADBTrustedNetwork.setSsidMatchingEnabled(context, true);
        } else {
            KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALLOWLIST);
            KeepADBTrustedNetwork.setTrustByNameEnabled(context, true);
            prefs().edit().putBoolean("keep_alive_enabled", true).commit();
        }
    }

    private Map<String, String> snapshot() {
        Map<String, String> result = new TreeMap<>();
        for (Map.Entry<String, ?> entry : prefs().getAll().entrySet()) {
            Object value = entry.getValue();
            result.put(entry.getKey(), value instanceof Set
                    ? new TreeSet<>((Set<?>) value).toString() : String.valueOf(value));
        }
        return result;
    }

    private Map<String, String> snapshotWithoutAssistantKeys() {
        Map<String, String> result = snapshot();
        result.remove(KeepADBPreferences.KEY_ONBOARDING_COMPLETED_VERSION);
        result.remove(KeepADBPreferences.KEY_ONBOARDING_EXISTING_INSTALL);
        return result;
    }
}
