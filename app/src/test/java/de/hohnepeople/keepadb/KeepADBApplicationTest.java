package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;

import java.util.Arrays;
import java.util.TreeSet;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * #904: what the application object does at the first start of the process. These tests must not
 * clear the preferences first: they look at what the start itself left behind.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBApplicationTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void theManifestApplicationDerivesThePrivacySwitchesBeforeAnythingElseWrites() {
        assertTrue(RuntimeEnvironment.getApplication() instanceof KeepADBApplication);

        assertEquals("a new installation stores the theme (#1464), the marker, the open-network default (#997),"
                        + " the trusted-AP security check default (#1139), and the frozen"
                        + " onboarding classification (#1184) and nothing else after its first start",
                new TreeSet<>(Arrays.asList(
                        "app_theme",
                        "privacy_split_initialized",
                        "open_network_shutdown_enabled",
                        "trusted_network_security_check",
                        "onboarding_existing_install")),
                new TreeSet<>(context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                        .getAll().keySet()));
        assertFalse("#1184: frozen as a new installation at Application.onCreate",
                KeepADBOnboarding.isExistingInstall(context));
        assertFalse(KeepADBPreferences.isAppPrivacyEnabled(context));
        assertFalse(KeepADBPreferences.isNotificationPrivacyEnabled(context));
        assertFalse(KeepADBPreferences.isWidgetPrivacyEnabled(context));
        assertTrue("#997: on for a new installation",
                KeepADBPreferences.isOpenNetworkShutdownEnabled(context));
        assertTrue("#1139: on for a new installation",
                KeepADBTrustedNetwork.isSecurityCheckEnabled(context));
    }

    private static final String LIST = KeepADBPrivacy.SCOPE_NETWORK_LIST;
    private static final String WEBHOOK = KeepADBPrivacy.SCOPE_WEBHOOK;

    @Test
    public void aRevealEndsWhenTheScreenStops() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        assertTrue(KeepADBPrivacy.isMasked(screen, LIST));

        KeepADBPrivacy.reveal(screen, LIST);
        assertFalse(KeepADBPrivacy.isMasked(screen, LIST));
        assertTrue(KeepADBPrivacy.isRevealed(screen, LIST));
        assertTrue("the stored switch is untouched", KeepADBPreferences.isAppPrivacyEnabled(context));

        controller.pause().stop();
        assertTrue("the application's lifecycle callback ended the reveal",
                KeepADBPrivacy.isMasked(screen, LIST));
        controller.destroy();
    }

    @Test
    public void aRevealBelongsToOneScopeAndOneScreenAndNeverToAPlainContext() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> first = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        ActivityController<SettingsActivity> second = Robolectric.buildActivity(
                SettingsActivity.class).setup();

        KeepADBPrivacy.reveal(second.get(), WEBHOOK);

        assertFalse(KeepADBPrivacy.isMasked(second.get(), WEBHOOK));
        assertTrue("another scope of the same screen stays masked",
                KeepADBPrivacy.isMasked(second.get(), KeepADBPrivacy.SCOPE_ASSISTANT));
        assertTrue("an eye-only surface (plain activity) reads the switch alone",
                KeepADBPrivacy.isAppMasked(second.get()));
        assertTrue("another screen stays masked", KeepADBPrivacy.isMasked(first.get(), WEBHOOK));
        assertTrue("a context without a screen can never be revealed", KeepADBPrivacy.isAppMasked(context));
        first.pause().stop().destroy();
        second.pause().stop().destroy();
    }

    @Test
    public void aRevealNeedsTheSwitchAndTurningItOnAgainMasksTheScreenAgain() {
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        KeepADBPrivacy.reveal(screen, LIST);
        assertFalse("with the switch off there is nothing to reveal",
                KeepADBPrivacy.isRevealed(screen, LIST));

        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        KeepADBPrivacy.reveal(screen, LIST);
        KeepADBPrivacy.reveal(screen, WEBHOOK);
        assertFalse(KeepADBPrivacy.isMasked(screen, LIST));
        KeepADBPrivacy.conceal(screen, LIST);
        assertTrue(KeepADBPrivacy.isMasked(screen, LIST));
        assertFalse("conceal ends one scope only", KeepADBPrivacy.isMasked(screen, WEBHOOK));
        KeepADBPrivacy.concealAll(screen);
        assertTrue(KeepADBPrivacy.isMasked(screen, WEBHOOK));
        controller.pause().stop().destroy();
    }

    @Test
    public void firstStartViaSettingsShortcutStillClassifiesFreshInstallAsNew() {
        assertFalse(KeepADBOnboarding.isExistingInstall(context));
        ActivityController<SettingsActivity> settings = Robolectric.buildActivity(
                SettingsActivity.class).setup();
        settings.pause().stop().destroy();
        KeepADBPreferences.setLastDesiredOn(context, true);

        assertFalse("#1184: non-MainActivity first launch must not reclassify fresh install",
                KeepADBOnboarding.isExistingInstall(context));

        ActivityController<MainActivity> main = Robolectric.buildActivity(
                MainActivity.class).create();
        assertFalse("frozen classification survives into MainActivity launch",
                KeepADBOnboarding.isExistingInstall(context));
        main.destroy();
    }

    @Test
    @Config(sdk = 31)
    public void revealTogglesFlagSecureOnApi31To32AndClearsWhenConcealed() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        int flagSecure = android.view.WindowManager.LayoutParams.FLAG_SECURE;

        assertEquals(0, screen.getWindow().getAttributes().flags & flagSecure);
        KeepADBPrivacy.reveal(screen, LIST);
        assertTrue(KeepADBPrivacy.isRecentsProtected(screen));
        assertEquals(flagSecure, screen.getWindow().getAttributes().flags & flagSecure);

        KeepADBPrivacy.conceal(screen, LIST);
        assertFalse(KeepADBPrivacy.isRecentsProtected(screen));
        // #1222: the flag goes only once a frame without the revealed value was committed.
        assertEquals(flagSecure, screen.getWindow().getAttributes().flags & flagSecure);
        KeepADBPrivacy.onFrameCommitted(screen);
        assertEquals(0, screen.getWindow().getAttributes().flags & flagSecure);

        KeepADBPrivacy.setScreenMasked(screen, false);
        assertTrue(KeepADBPrivacy.isRecentsProtected(screen));
        assertEquals(flagSecure, screen.getWindow().getAttributes().flags & flagSecure);

        controller.pause().stop().destroy();
        assertFalse(KeepADBPrivacy.isRecentsProtected(screen));
        assertEquals(0, screen.getWindow().getAttributes().flags & flagSecure);
    }

    @Test
    @Config(sdk = 31)
    public void leavingARevealedScreenKeepsProtectionUntilAMaskedFrameWasCommitted() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        int flagSecure = android.view.WindowManager.LayoutParams.FLAG_SECURE;
        KeepADBPrivacy.reveal(screen, LIST);

        // #1222: the snapshot of a screen being left may be taken from its last drawn frame,
        // which still showed the value; no frame is drawn while stopped.
        controller.pause().stop();
        assertFalse(KeepADBPrivacy.isRecentsProtected(screen));
        assertTrue(KeepADBPrivacy.isRecentsProtectionApplied(screen));
        assertEquals(flagSecure, screen.getWindow().getAttributes().flags & flagSecure);

        controller.restart().start().resume();
        KeepADBPrivacy.onFrameCommitted(screen);
        assertFalse(KeepADBPrivacy.isRecentsProtectionApplied(screen));
        assertEquals(0, screen.getWindow().getAttributes().flags & flagSecure);
    }

    @Test
    @Config(sdk = 31)
    public void anotherProtectionReasonKeepsTheFlagWhenOneRevealEnds() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        KeepADBPrivacy.reveal(screen, LIST);
        KeepADBPrivacy.setSensitiveRevealActive(screen, true);

        KeepADBPrivacy.conceal(screen, LIST);
        KeepADBPrivacy.onFrameCommitted(screen);
        assertTrue(KeepADBPrivacy.isRecentsProtectionApplied(screen));

        KeepADBPrivacy.setSensitiveRevealActive(screen, false);
        KeepADBPrivacy.onFrameCommitted(screen);
        assertFalse(KeepADBPrivacy.isRecentsProtectionApplied(screen));
    }

    @Test
    @Config(sdk = 31)
    public void aDialogOfARevealedScreenIsSecureBelowApi33() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        int flagSecure = android.view.WindowManager.LayoutParams.FLAG_SECURE;

        android.app.AlertDialog masked = new android.app.AlertDialog.Builder(screen).create();
        KeepADBPrivacy.followScreenProtection(screen, masked);
        assertEquals("nothing revealed: no protection", 0,
                masked.getWindow().getAttributes().flags & flagSecure);

        // #1221: the dialog is its own window; the screen's FLAG_SECURE does not cover it.
        KeepADBPrivacy.setScreenMasked(screen, false);
        android.app.AlertDialog shown = new android.app.AlertDialog.Builder(screen).create();
        KeepADBPrivacy.followScreenProtection(screen, shown);
        shown.show();
        assertEquals(flagSecure, shown.getWindow().getAttributes().flags & flagSecure);
        assertEquals(flagSecure, masked.getWindow().getAttributes().flags & flagSecure);

        KeepADBPrivacy.setScreenMasked(screen, true);
        KeepADBPrivacy.onFrameCommitted(screen);
        assertEquals(0, shown.getWindow().getAttributes().flags & flagSecure);
        shown.dismiss();

        // Reopened after the release: follows the current state again.
        KeepADBPrivacy.setScreenMasked(screen, false);
        android.app.AlertDialog reopened = new android.app.AlertDialog.Builder(screen).create();
        KeepADBPrivacy.followScreenProtection(screen, reopened);
        assertEquals(flagSecure, reopened.getWindow().getAttributes().flags & flagSecure);
    }

    @Test
    @Config(sdk = 34)
    public void dialogsKeepScreenshotsOnApi33AndLater() {
        KeepADBPreferences.setAppPrivacyEnabled(context, true);
        ActivityController<NetworkListActivity> controller = Robolectric.buildActivity(
                NetworkListActivity.class, NetworkListActivity.intent(context)).setup();
        Activity screen = controller.get();
        KeepADBPrivacy.setScreenMasked(screen, false);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(screen).create();
        KeepADBPrivacy.followScreenProtection(screen, dialog);
        // The task snapshot covers the dialog through setRecentsScreenshotEnabled(false).
        assertEquals(0, dialog.getWindow().getAttributes().flags
                & android.view.WindowManager.LayoutParams.FLAG_SECURE);
    }
}
