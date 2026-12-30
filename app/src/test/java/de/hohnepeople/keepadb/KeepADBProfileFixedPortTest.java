package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.app.Application;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

/**
 * #1068 b: the fixed TCP port as a profile option. Gated by the global confirmation and the
 * pairing; a typed-port confirmation per profile that a port change or a revoked global
 * confirmation invalidates; the tile requests the port through the user-action path only with a
 * valid confirmation and never asks; nothing from the lock screen; the backup carries the option
 * but never the confirmation; the no-timer warning; and the explicit off closing the port.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KeepADBProfileFixedPortTest {

    @Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private final Context context = RuntimeEnvironment.getApplication();
    private KeepADBFakeSettingsGateway gateway;
    private KeepADBFixedPortTest.FakeEngine engine;
    private KeepADBFixedPortTest.FakeWatcher watcher;

    @Before
    public void setUp() {
        shadowOf((Application) context).grantPermissions(
                android.Manifest.permission.WRITE_SECURE_SETTINGS,
                android.Manifest.permission.POST_NOTIFICATIONS);
        prefs().edit().clear().commit();
        KeepADBTimer.resetForTesting();
        KeepADBForceMode.resetForTesting();
        KeepADB.resetForTesting(context);
        KeepADB.setSurfaceRefresherForTesting(new KeepADBFakeSurfaceRefresher());
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        KeepADB.recordExplicitIntent(context, false);
        engine = new KeepADBFixedPortTest.FakeEngine();
        KeepADBFixedPort.setForTesting(engine, Runnable::run);
        watcher = new KeepADBFixedPortTest.FakeWatcher();
        KeepADBFixedPort.setWatcherForTesting(watcher);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.PROTECTED);
        KeepADBTrustedNetwork.setMode(context, KeepADBTrustedNetwork.MODE_ALL_WIFI);
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 3);
    }

    @After
    public void tearDown() {
        setDeviceLocked(false);
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBFixedPort.setWatcherForTesting(null);
        KeepADBOpenNetwork.setProbeForTesting(null);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(null);
        KeepADBTimer.resetForTesting();
        KeepADB.resetForTesting(context);
        prefs().edit().clear().commit();
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE);
    }

    private void setDeviceLocked(boolean locked) {
        KeyguardManager keyguardManager = context.getSystemService(KeyguardManager.class);
        shadowOf(keyguardManager).setIsKeyguardSecure(locked);
        shadowOf(keyguardManager).setIsDeviceLocked(locked);
    }

    /** The global side as Settings leaves it: on, confirmed (with "All Wi-Fi networks"), paired. */
    private void setUpGlobal() {
        KeepADBPreferences.setFixedPortEnabled(context, true);
        KeepADBPreferences.setFixedPortPaired(context, true);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);
    }

    private static KeepADBProfiles.Profile profile(int slot, KeepADBTimer.Duration timer,
            boolean fixedPort) {
        return new KeepADBProfiles.Profile(slot, "P" + slot, KeepADBProfiles.Choice.UNCHANGED,
                timer, null, KeepADBProfiles.Choice.UNCHANGED, fixedPort);
    }

    private KeepADBProfilesTest.TestTile clickTile(int slot) {
        KeepADBProfilesTest.TestTile tile =
                Robolectric.buildService(KeepADBProfilesTest.TestTile.class).create().get();
        tile.slot = slot;
        tile.onStartListening();
        try {
            tile.onClick();
        } finally {
            tile.onStopListening();
        }
        shadowOf(Looper.getMainLooper()).idle();
        return tile;
    }

    @Test
    @org.robolectric.annotation.Config(sdk = 31)
    public void theManualAddTileHintClosesWithTheScreen() {
        // #1220: below API 33 the hint was a local dialog that outlived ProfileActivity.
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        org.robolectric.android.controller.ActivityController<ProfileActivity> controller =
                Robolectric.buildActivity(ProfileActivity.class,
                        ProfileActivity.intent(context, 1, false)).setup();
        controller.get().findViewById(R.id.profile_add_tile).performClick();
        AlertDialog hint = controller.get().getAddTileHintForTesting();
        assertNotNull(hint);
        assertTrue(hint.isShowing());

        controller.pause().stop().destroy();
        assertFalse(hint.isShowing());
    }

    private ProfileActivity openScreen(int slot) {
        return Robolectric.buildActivity(ProfileActivity.class,
                ProfileActivity.intent(context, slot, false)).setup().get();
    }

    private static boolean visible(ProfileActivity activity, int id) {
        return activity.findViewById(id).getVisibility() == View.VISIBLE;
    }

    private static EditText firstEditText(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText found = firstEditText(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean containsText(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(text)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), text)) return true;
            }
        }
        return false;
    }

    // ---- Gating and the per-profile confirmation -------------------------------------------

    @Test
    public void theOptionNeedsTheGlobalConfirmationAndThePairing() {
        assertFalse(KeepADBProfiles.isFixedPortAvailable(context));
        KeepADBPreferences.setFixedPortConfirmations(context, true, false);
        assertFalse("confirmed but not paired", KeepADBProfiles.isFixedPortAvailable(context));
        assertFalse(KeepADBProfiles.confirmFixedPort(context, 1));
        KeepADBPreferences.setFixedPortPaired(context, true);
        assertTrue(KeepADBProfiles.isFixedPortAvailable(context));
    }

    @Test
    public void theScreenDisablesTheOptionAndLinksToSettingsWhileNotAvailable() {
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        ProfileActivity activity = openScreen(1);
        CheckBox option = activity.findViewById(R.id.profile_fixed_port);
        assertFalse(option.isEnabled());
        assertTrue(visible(activity, R.id.profile_fixed_port_unavailable));
        assertTrue(visible(activity, R.id.profile_fixed_port_settings));

        activity.findViewById(R.id.profile_fixed_port_settings).performClick();
        android.content.Intent started = shadowOf(activity).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(started.getBooleanExtra(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, false));
    }

    @Test
    public void turningTheOptionOn_asksForTheTypedPortOnceAndStoresItPerProfile() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        ProfileActivity activity = openScreen(1);
        CheckBox option = activity.findViewById(R.id.profile_fixed_port);
        assertTrue(option.isEnabled());
        assertFalse(visible(activity, R.id.profile_fixed_port_unavailable));

        option.performClick();
        AlertDialog dialog = activity.getFixedPortDialog();
        assertNotNull("turning it on asks", dialog);
        View content = dialog.getWindow().getDecorView();
        assertTrue("the approved warning",
                containsText(content, context.getString(R.string.fixed_port_warning)));
        assertTrue("the profile's name is shown", containsText(content, "P1"));
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        EditText typed = firstEditText(content);
        assertNotNull(typed);
        assertFalse(confirm.isEnabled());
        typed.setText("5556");
        assertFalse("a wrong port does not confirm", confirm.isEnabled());
        typed.setText("5555");
        assertTrue(confirm.isEnabled());
        confirm.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(option.isChecked());
        assertFalse("stored with Save only", KeepADBProfiles.isFixedPortConfirmed(context, 1));

        activity.findViewById(R.id.profile_save).performClick();
        assertTrue(KeepADBProfiles.load(context, 1).fixedPort);
        assertTrue(KeepADBProfiles.isFixedPortConfirmed(context, 1));
        assertFalse("per profile", KeepADBProfiles.isFixedPortConfirmed(context, 2));

        ProfileActivity again = openScreen(1);
        assertNull("a later visit does not ask again", again.getFixedPortDialog());
        assertFalse(visible(again, R.id.profile_fixed_port_confirm));
    }

    /** Opens the dialog of a saved profile with the option off and types {@code port}. */
    private AlertDialog openDialogAndType(ProfileActivity activity, String port) {
        activity.findViewById(R.id.profile_fixed_port).performClick();
        AlertDialog dialog = activity.getFixedPortDialog();
        firstEditText(dialog.getWindow().getDecorView()).setText(port);
        return dialog;
    }

    @Test
    public void aPortChangedWhileTheDialogIsOpen_rejectsTheConfirmation() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        ProfileActivity activity = openScreen(1);
        AlertDialog dialog = openDialogAndType(activity, "5555");
        assertTrue(KeepADBPreferences.setFixedPort(context, "5556"));

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        activity.findViewById(R.id.profile_save).performClick();

        assertFalse("the typed 5555 never confirms 5556",
                KeepADBProfiles.isFixedPortConfirmed(context, 1));
    }

    @Test
    public void aGlobalRevokeAndReconfirmWhileTheDialogIsOpen_rejectsTheConfirmation() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        ProfileActivity activity = openScreen(1);
        AlertDialog dialog = openDialogAndType(activity, "5555");
        KeepADBPreferences.setFixedPortConfirmations(context, false, false);
        KeepADBPreferences.setFixedPortConfirmations(context, true, true);

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        activity.findViewById(R.id.profile_save).performClick();

        assertFalse(KeepADBProfiles.isFixedPortConfirmed(context, 1));
    }

    @Test
    public void anUnsavedConfirmation_doesNotSurviveAnImport() throws Exception {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, false));
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        org.robolectric.android.controller.ActivityController<ProfileActivity> controller =
                Robolectric.buildActivity(ProfileActivity.class,
                        ProfileActivity.intent(context, 1, false)).setup();
        AlertDialog dialog = openDialogAndType(controller.get(), "5555");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(((CheckBox) controller.get().findViewById(R.id.profile_fixed_port)).isChecked());

        // Not saved; an import elsewhere, then the user returns to a recreated screen.
        KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(file));
        controller.pause().stop();
        controller.recreate();
        ProfileActivity recreated = controller.get();
        assertTrue("the option itself is kept",
                ((CheckBox) recreated.findViewById(R.id.profile_fixed_port)).isChecked());
        recreated.findViewById(R.id.profile_save).performClick();

        assertTrue(KeepADBProfiles.load(context, 1).fixedPort);
        assertFalse("Save does not restore the consent",
                KeepADBProfiles.isFixedPortConfirmed(context, 1));
        assertTrue(visible(recreated, R.id.profile_fixed_port_confirm));
    }

    @Test
    public void cancellingTheConfirmation_turnsTheOptionOffAgain() {
        setUpGlobal();
        ProfileActivity activity = openScreen(1);
        CheckBox option = activity.findViewById(R.id.profile_fixed_port);
        option.performClick();
        activity.getFixedPortDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(option.isChecked());
    }

    @Test
    public void aPortChangeOrARevokedGlobalConfirmation_invalidatesTheProfileConfirmation() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, null, true));
        assertTrue(KeepADBProfiles.confirmFixedPort(context, 1));
        assertTrue(KeepADBProfiles.isFixedPortConfirmed(context, 1));

        assertTrue(KeepADBPreferences.setFixedPort(context, "5556"));
        assertFalse("a new port", KeepADBProfiles.isFixedPortConfirmed(context, 1));
        assertTrue(KeepADBPreferences.setFixedPort(context, "5555"));
        assertTrue("the same port and global confirmation again",
                KeepADBProfiles.isFixedPortConfirmed(context, 1));

        // "Delete key & disable" forgets the global confirmation and the pairing.
        KeepADBFixedPort.deleteKeyAndDisable(context, null);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(KeepADBPreferences.isFixedPortRiskConfirmed(context));
        assertFalse(KeepADBProfiles.isFixedPortConfirmed(context, 1));
        setUpGlobal();
        assertFalse("a new global confirmation does not revive the old profile one",
                KeepADBProfiles.isFixedPortConfirmed(context, 1));
        assertTrue("the option itself stays", KeepADBProfiles.load(context, 1).fixedPort);
    }

    @Test
    public void turningTheOptionOff_forgetsTheConfirmation() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, null, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        KeepADBProfiles.save(context, profile(1, null, false));
        KeepADBProfiles.save(context, profile(1, null, true));
        assertFalse(KeepADBProfiles.isFixedPortConfirmed(context, 1));
    }

    // ---- Activation from the tile ------------------------------------------------------------

    @Test
    public void theTile_requestsTheFixedPortWithAValidConfirmationAndNeverAsks() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);

        KeepADBProfilesTest.TestTile tile = clickTile(1);

        assertTrue(KeepADBProfiles.isActive(context, 1));
        assertEquals("the watcher starts first, in the user action", 1, watcher.starts);
        assertTrue(engine.calls.contains("tcpip:5555"));
        assertTrue(KeepADBFixedPort.isActive(context));
        assertTrue("no screen, no confirmation", tile.openedScreens.isEmpty());
        assertNull(ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void theTile_withoutAValidConfirmation_turnsTheProfileOnWithoutThePortAndSaysWhy() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));

        KeepADBProfilesTest.TestTile tile = clickTile(1);

        assertTrue("the profile itself is on", KeepADBProfiles.isActive(context, 1));
        assertEquals(0, watcher.starts);
        assertTrue(engine.calls.isEmpty());
        assertTrue("never asks", tile.openedScreens.isEmpty());
        assertEquals(context.getString(R.string.profile_fixed_port_skipped_toast,
                        context.getString(R.string.profile_fixed_port_reason_unconfirmed)),
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void unreadableWifiOffersAShortProfileRetryInEnglishAndGerman() {
        for (String language : new String[] {"en", "de"}) {
            var config = new android.content.res.Configuration(context.getResources().getConfiguration());
            config.setLocale(java.util.Locale.forLanguageTag(language));
            Context localized = context.createConfigurationContext(config);
            String toast = KeepADBProfileTileService.fixedPortSkippedText(localized,
                    KeepADBFixedPort.REASON_IDENTITY);
            assertTrue(toast, toast.contains("KeepADB"));
            assertTrue(toast, toast.contains(localized.getString(R.string.fixed_port_activate)));
            assertTrue(toast, toast.length() <= 75);
        }
    }

    @Test
    public void genericNetworkRefusalGivesCompactGuidanceWithoutReusingTheCardText() {
        for (String language : new String[] {"en", "de"}) {
            var config = new android.content.res.Configuration(context.getResources().getConfiguration());
            config.setLocale(java.util.Locale.forLanguageTag(language));
            Context localized = context.createConfigurationContext(config);
            String toast = KeepADBProfileTileService.fixedPortSkippedText(localized,
                    KeepADBFixedPort.REASON_NETWORK);
            String card = localized.getString(R.string.fixed_port_reason_network);
            assertFalse(toast, toast.contains(card));
            assertTrue(toast, toast.contains(language.equals("de") ? "WLAN" : "Wi-Fi"));
            assertTrue(toast, toast.contains(language.equals("de") ? "Regeln" : "rules"));
        }
    }

    @Test
    public void theTile_whileThePortMayNotOpen_showsTheExistingReason() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        KeepADBOpenNetwork.setProbeForTesting(KeepADBFixedPortTest.probe(
                KeepADBNetworkSecurity.TIER_OPEN, false));

        clickTile(1);

        assertTrue(KeepADBProfiles.isActive(context, 1));
        assertFalse(engine.calls.contains("tcpip:5555"));
        assertEquals("recorded through the coordinator", KeepADBFixedPort.REASON_OPEN,
                KeepADBFixedPort.lastReason(context));
        assertEquals(context.getString(R.string.profile_fixed_port_skipped_toast,
                        context.getString(R.string.fixed_port_reason_open)),
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void anImportDuringDiscovery_stopsTheProfilesTcpip() throws Exception {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        engine.duringDiscovery = () -> {
            try {
                KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(file));
            } catch (KeepADBSettingsBackup.ImportException e) {
                throw new AssertionError(e);
            }
        };

        clickTile(1);

        assertTrue("the activation was under way", engine.calls.contains("activate:5555"));
        assertFalse("the profile guard refused right before tcpip:",
                engine.calls.contains("tcpip:5555"));
        assertFalse(KeepADBFixedPort.isActive(context));
    }

    @Test
    public void theOptionSavedOffDuringDiscovery_stopsTheProfilesTcpip() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        engine.duringDiscovery = () -> KeepADBProfiles.save(context,
                profile(1, KeepADBTimer.Duration.HOUR_1, false));

        clickTile(1);

        assertTrue(engine.calls.contains("activate:5555"));
        assertFalse(engine.calls.contains("tcpip:5555"));
        assertFalse(KeepADBFixedPort.isActive(context));
    }

    @Test
    public void aSettingsActivation_isNotAffectedByTheProfileGuard() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, null, false));
        assertTrue(KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP).isSuccess());
        KeepADBFixedPort.requestActivation(context);
        assertTrue(engine.calls.contains("tcpip:5555"));
    }

    @Test
    public void aLockedDevice_neverOpensTheFixedPort() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        setDeviceLocked(true);

        KeepADBProfilesTest.TestTile tile = clickTile(1);
        assertEquals("the profile waits for the unlock", 1, tile.pendingUnlock.size());
        assertEquals(0, watcher.starts);
        assertTrue(engine.calls.isEmpty());

        // Also the profile path itself refuses while locked (the fixed-port precondition).
        assertEquals(KeepADBFixedPort.REASON_LOCKED,
                KeepADBProfiles.requestFixedPort(context, KeepADBProfiles.load(context, 1)));
        assertEquals(0, watcher.starts);
        assertTrue(engine.calls.isEmpty());
    }

    @Test
    public void theExplicitOff_closesTheFixedPort() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        clickTile(1);
        assertTrue(KeepADBFixedPort.isActive(context));
        engine.calls.clear();

        clickTile(1);

        assertFalse(KeepADBProfiles.isActive(context, 1));
        assertTrue(engine.calls.contains("teardown:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    // ---- Settings backup ---------------------------------------------------------------------

    @Test
    public void theBackupCarriesTheOptionButNeverRestoresTheConfirmation() throws Exception {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, null, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        String file = KeepADBSettingsBackup.export(context, false, 1_000L, "test");
        JSONObject settings = new JSONObject(file).getJSONObject("settings");
        assertTrue(settings.getBoolean("profile_1_fixed_port"));
        assertFalse(file, file.contains(KeepADBProfiles.FIELD_FIXED_PORT_CONFIRMED));

        // A forged file with a confirmation, imported on the same phone.
        settings.put("profile_1_fixed_port_confirmed", "5555:1");
        JSONObject root = new JSONObject(file).put("settings", settings);
        KeepADBSettingsBackup.apply(context, KeepADBSettingsBackup.parse(root.toString()));

        assertTrue(KeepADBProfiles.load(context, 1).fixedPort);
        assertFalse("an import never restores it, and removes the stored one",
                KeepADBProfiles.isFixedPortConfirmed(context, 1));
        ProfileActivity activity = openScreen(1);
        assertTrue("shown as needing confirmation",
                visible(activity, R.id.profile_fixed_port_confirm));
        assertEquals(context.getString(R.string.profile_fixed_port_unconfirmed),
                ((TextView) activity.findViewById(R.id.profile_fixed_port_status)).getText()
                        .toString());
    }

    // ---- No-timer warning --------------------------------------------------------------------

    @Test
    public void withoutATimer_theScreenShowsADismissableWarning() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, null, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        ProfileActivity activity = openScreen(1);
        assertTrue(visible(activity, R.id.profile_fixed_port_no_timer));

        activity.findViewById(R.id.profile_fixed_port_no_timer_dismiss).performClick();
        assertFalse(visible(activity, R.id.profile_fixed_port_no_timer));
        activity.findViewById(R.id.profile_save).performClick();
        assertTrue("not blocking: saving works", KeepADBProfiles.load(context, 1).fixedPort);

        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        assertFalse("with a timer there is no warning",
                visible(openScreen(1), R.id.profile_fixed_port_no_timer));
    }

    // ---- Cross-profile transitions & watcher lifecycle (#1151, #1152) ------------------------

    @Test
    public void switchingToProfileWithoutFixedPort_closesActiveFixedPort() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        KeepADBProfiles.save(context, profile(2, null, false));

        clickTile(1);
        assertTrue(KeepADBFixedPort.isActive(context));
        assertTrue(KeepADBTimer.isActive(context));
        engine.calls.clear();

        clickTile(2);

        assertEquals(2, KeepADBProfiles.activeSlot(context));
        assertFalse("profile 1's timer ended", KeepADBTimer.isActive(context));
        assertTrue("switching to a non-fixed-port profile must close the fixed port (#1151)",
                engine.calls.contains("teardown:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void switchingToProfileWithoutFixedPort_abortsInFlightActivationOfOldProfile() {
        setUpGlobal();
        KeepADBProfiles.save(context, profile(1, KeepADBTimer.Duration.HOUR_1, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        KeepADBProfiles.save(context, profile(2, null, false));
        // While profile 1's activation is still discovering, user switches to profile 2.
        engine.duringDiscovery = () -> {
            engine.duringDiscovery = null;
            KeepADBProfiles.activate(context, 2);
        };

        clickTile(1);

        assertEquals(2, KeepADBProfiles.activeSlot(context));
        assertFalse("in-flight activation of superseded profile 1 must abort before tcpip: (#1151)",
                engine.calls.contains("tcpip:5555"));
        assertFalse(KeepADBFixedPort.portMayBeOpen(context));
    }

    @Test
    public void profileWithKeepAliveOffAndFixedPortOn_doesNotStopRunningWatcherBeforeRequestingPort() {
        setUpGlobal();
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBService.setForegroundRunningForTests(true);
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(
                1, "FixedOnly", KeepADBProfiles.Choice.OFF, null, null,
                KeepADBProfiles.Choice.UNCHANGED, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        while (shadowOf((Application) context).getNextStoppedService() != null) {
            // Drain prior service stops from setup.
        }

        try {
            clickTile(1);

            assertEquals("must not stop KeepADBService before requestFixedPort claims it (#1152)",
                    null, shadowOf((Application) context).getNextStoppedService());
            assertTrue(KeepADBFixedPort.isActive(context));
            assertFalse(KeepADBPreferences.isKeepAliveEnabled(context));
        } finally {
            KeepADBService.setForegroundRunningForTests(false);
        }
    }

    @Test
    public void profileWithKeepAliveOffAndFixedPortOn_stopsRunningWatcherWhenWatcherStartRefused() {
        setUpGlobal();
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        KeepADBService.setForegroundRunningForTests(true);
        KeepADBProfiles.save(context, new KeepADBProfiles.Profile(
                1, "FixedOnly", KeepADBProfiles.Choice.OFF, null, null,
                KeepADBProfiles.Choice.UNCHANGED, true));
        KeepADBProfiles.confirmFixedPort(context, 1);
        watcher.startAccepted = false;
        while (shadowOf((Application) context).getNextStoppedService() != null) {
            // Drain prior service stops from setup.
        }

        try {
            clickTile(1);

            android.content.Intent stopped = shadowOf((Application) context).getNextStoppedService();
            assertNotNull("leftover running watcher must be stopped on REASON_NO_WATCHER (#1152)",
                    stopped);
            assertEquals(KeepADBService.class.getName(), stopped.getComponent().getClassName());
            assertFalse(KeepADBFixedPort.isActive(context));
        } finally {
            KeepADBService.setForegroundRunningForTests(false);
        }
    }
}
