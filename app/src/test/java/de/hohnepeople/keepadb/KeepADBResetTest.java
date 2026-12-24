package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.KeepADBSelfPairService.Phase;
import de.hohnepeople.keepadb.selfpair.RevokeItem;
import de.hohnepeople.keepadb.selfpair.SelfPairSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * #1268: "Reset App" deletes the app's data only once Android really shows that the ticked access
 * is gone. The ADB session is a script; the commands on a real adbd are a device check.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class KeepADBResetTest {
    @org.junit.Rule
    public final KeepADBNetworkResetRule keepADBNetworkResetRule = new KeepADBNetworkResetRule();

    private Context context;
    private KeepADBFakeSettingsGateway gateway;
    private final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    private final List<ServiceController<KeepADBResetService>> services = new ArrayList<>();
    private final List<ActivityController<SettingsActivity>> activities = new ArrayList<>();
    private int cleared;
    private String keystoreFingerprint;
    private boolean keystoreBroken;
    /** The code of the last attempt ("" = kept key) and what it was asked to take back. */
    private String usedCode;
    private Set<RevokeItem> asked;
    private boolean wifiAdbOnDuringAttempt;
    private Script script = items -> new SelfPairSession.Result(null, null);

    private interface Script {
        SelfPairSession.Result run(Set<RevokeItem> items);
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
        KeepADB.resetForTesting();
        gateway = new KeepADBFakeSettingsGateway(false);
        KeepADB.setGatewayForTesting(gateway);
        active(true, true);
        KeepADBReset.setClearForTesting(ctx -> {
            cleared++;
            return true;
        });
        KeepADBResetKey.setStoreForTesting(new KeepADBResetKey.Store() {
            @Override
            public String fingerprint() throws java.security.GeneralSecurityException {
                if (keystoreBroken) throw new java.security.KeyStoreException("busy");
                return keystoreFingerprint;
            }

            @Override
            public void delete() throws java.security.GeneralSecurityException {
                if (keystoreBroken) throw new java.security.KeyStoreException("busy");
                keystoreFingerprint = null;
            }
        });
        KeepADBResetService.setSeamsForTesting((ctx, dialog) -> new KeepADBResetService.Runner() {
            @Override
            public void start() {}

            @Override
            public void stop() {}

            @Override
            public SelfPairSession.Result revoke(String code, Set<RevokeItem> items) {
                usedCode = code == null ? "" : code;
                asked = items;
                wifiAdbOnDuringAttempt = gateway.isEnabled(context);
                return script.run(items);
            }
        }, new AbstractExecutorService() {
            @Override
            public void execute(Runnable command) {
                worker.add(command);
            }

            @Override
            public void shutdown() {}

            @Override
            public List<Runnable> shutdownNow() {
                return new ArrayList<>();
            }

            @Override
            public boolean isShutdown() {
                return false;
            }

            @Override
            public boolean isTerminated() {
                return false;
            }

            @Override
            public boolean awaitTermination(long timeout, TimeUnit unit) {
                return false;
            }
        });
    }

    @After
    public void tearDown() {
        for (ActivityController<SettingsActivity> controller : activities) controller.destroy();
        for (ServiceController<KeepADBResetService> controller : services) controller.destroy();
        KeepADBResetService.setSeamsForTesting(null, null);
        KeepADBResetKey.setStoreForTesting(null);
        KeepADBReset.setClearForTesting(null);
        KeepADB.resetForTesting();
    }

    private void active(boolean permission, boolean battery) {
        if (permission) {
            shadowOf((Application) context)
                    .grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        } else {
            shadowOf((Application) context)
                    .denyPermissions(Manifest.permission.WRITE_SECURE_SETTINGS);
        }
        shadowOf((PowerManager) context.getSystemService(Context.POWER_SERVICE))
                .setIgnoringBatteryOptimizations(context.getPackageName(), battery);
    }

    private void storeKey() {
        keystoreFingerprint = "AA:BB";
        KeepADBResetKey.sync(context);
    }

    /** What adbd does with the commands. */
    private Script takesBackEverything(SelfPairSession.Failure reported) {
        return items -> {
            active(!items.contains(RevokeItem.SYSTEM_PERMISSION),
                    !items.contains(RevokeItem.BATTERY));
            if (items.contains(RevokeItem.WIFI_ADB_OFF)) gateway.setEnabledByUser(false);
            return new SelfPairSession.Result(reported, null);
        };
    }

    private KeepADBResetService startService(Set<RevokeItem> items, boolean pairing) {
        ArrayList<String> names = new ArrayList<>();
        for (RevokeItem item : items) names.add(item.name());
        ServiceController<KeepADBResetService> controller = Robolectric.buildService(
                KeepADBResetService.class, new Intent(context, KeepADBResetService.class)
                        .setAction("de.hohnepeople.keepadb.reset.START")
                        .putStringArrayListExtra("items", names).putExtra("pairing", pairing))
                .create().startCommand(0, 0);
        services.add(controller);
        return controller.get();
    }

    private void runWorker() {
        while (!worker.isEmpty()) worker.poll().run();
        idle();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    // ---- The service ----------------------------------------------------------------------------

    @Test
    public void theKeptKeyTakesTheAccessBackAndOnlyThenTheDataGoes() {
        script = items -> {
            assertEquals("the data must still be there during the commands", 0, cleared);
            return takesBackEverything(null).run(items);
        };
        startService(EnumSet.allOf(RevokeItem.class), false);
        runWorker();

        assertEquals("", usedCode);
        assertTrue("Wifi-ADB was switched on for the commands", wifiAdbOnDuringAttempt);
        assertFalse(gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    /** adbd may run the commands and drop the connection before it says so. */
    @Test
    public void aLostConnectionCountsAsDoneIfAndroidShowsTheAccessIsGone() {
        script = takesBackEverything(SelfPairSession.Failure.GRANT_UNCONFIRMED);
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), false);
        runWorker();
        assertEquals(1, cleared);
    }

    @Test
    public void commandsWithoutEffectDeleteNothingAndPutWifiAdbBack() {
        KeepADB.recordExplicitIntent(context, true);
        startService(EnumSet.allOf(RevokeItem.class), false);
        runWorker();

        assertEquals(0, cleared);
        KeepADBResetService.Status status = KeepADBResetService.status();
        assertEquals(Phase.FAILED, status.phase);
        assertFalse(status.isActive());
        assertEquals("Wifi-ADB is off again and must not be named as still active",
                EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), status.left);
        assertFalse("off again, as it was found", gateway.isEnabled(context));
        assertTrue("the user's last choice stays", KeepADBPreferences.getLastDesiredOn(context));
    }

    @Test
    public void onlyTheTickedItemsAreTakenBackAndDecideTheResult() {
        script = takesBackEverything(null);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertEquals(EnumSet.of(RevokeItem.BATTERY), asked);
        assertTrue(KeepADB.hasPermission(context));
        assertEquals(1, cleared);
    }

    @Test
    public void aCancelDuringTheAttemptNeverDeletesTheData() {
        script = takesBackEverything(null);
        KeepADBResetService service =
                startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), false);
        service.onStartCommand(new Intent("de.hohnepeople.keepadb.reset.CANCEL"), 0, 0);
        runWorker();
        assertEquals(0, cleared);
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
    }

    @Test
    public void thePairingRunSurvivesAWrongCodeAndUsesTheNextOne() {
        gateway.setEnabledByUser(true);
        script = items -> new SelfPairSession.Result(SelfPairSession.Failure.WRONG_CODE, null);
        KeepADBResetService service =
                startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), true);
        assertEquals(Phase.WAITING, KeepADBResetService.status().phase);
        service.onCode("12");
        assertTrue("no attempt without six digits", worker.isEmpty());
        service.onCode("111111");
        runWorker();
        assertEquals(Phase.WRONG_CODE, KeepADBResetService.status().phase);
        assertTrue(KeepADBResetService.status().isActive());
        assertEquals(0, cleared);

        script = takesBackEverything(null);
        service.onCode("222222");
        runWorker();
        assertEquals("222222", usedCode);
        assertEquals(1, cleared);
        assertTrue("left on: switching it off was not ticked", gateway.isEnabled(context));
    }

    // ---- The kept key ---------------------------------------------------------------------------

    @Test
    public void theStoredStateFollowsTheKeystoreAndSurvivesAnUnreadableOne() {
        assertFalse(KeepADBResetKey.isStored(context));
        KeepADBResetKey.expect(context);
        assertFalse("a mark is not a key", KeepADBResetKey.isStored(context));
        storeKey();
        assertEquals("AA:BB", KeepADBResetKey.fingerprint(context));

        keystoreBroken = true;
        KeepADBResetKey.sync(context);
        assertTrue(KeepADBResetKey.isStored(context));
        assertFalse(KeepADBResetKey.delete(context));
        assertTrue("still there, so still shown", KeepADBResetKey.isStored(context));

        keystoreBroken = false;
        assertTrue(KeepADBResetKey.delete(context));
        assertFalse(KeepADBResetKey.isStored(context));
    }

    @Test
    public void theSettingsShowAndDeleteTheKeyAndTheWarningFollows() throws Exception {
        SettingsActivity activity = open(null);
        assertEquals(View.GONE, activity.findViewById(R.id.settings_reset_key).getVisibility());
        assertFalse(KeepADBHomeWarnings.reasons(context)
                .contains(KeepADBWarningState.Reason.RESET_KEY_STORED));

        storeKey();
        activity = open(null);
        assertEquals(View.VISIBLE, activity.findViewById(R.id.settings_reset_key).getVisibility());
        assertTrue(((TextView) activity.findViewById(R.id.settings_reset_key_text)).getText()
                .toString().contains("AA:BB"));
        assertTrue(KeepADBHomeWarnings.reasons(context)
                .contains(KeepADBWarningState.Reason.RESET_KEY_STORED));
        assertTrue(KeepADBWarningState.Reason.RESET_KEY_STORED.mutable);
        assertFalse("the export does not carry it", KeepADBSettingsBackup
                .export(context, false, 0L, "test").contains("reset_key"));

        activity.findViewById(R.id.settings_reset_key_delete).performClick();
        assertNull(keystoreFingerprint);
        assertEquals(View.GONE, activity.findViewById(R.id.settings_reset_key).getVisibility());
    }

    // ---- The dialog -----------------------------------------------------------------------------

    private SettingsActivity open(Bundle saved) {
        ActivityController<SettingsActivity> controller =
                Robolectric.buildActivity(SettingsActivity.class);
        activities.add(controller);
        if (saved == null) controller.setup(); else controller.setup(saved);
        return controller.get();
    }

    private AlertDialog openDialog(SettingsActivity activity) {
        activity.findViewById(R.id.settings_reset_app).performClick();
        idle();
        return activity.getActiveResetAppDialog();
    }

    private static CheckBox box(AlertDialog dialog, RevokeItem item) {
        return dialog.getWindow().getDecorView().findViewWithTag(item);
    }

    private static String text(AlertDialog dialog) {
        StringBuilder all = new StringBuilder();
        collect(dialog.getWindow().getDecorView(), all);
        return all.toString();
    }

    private static void collect(View view, StringBuilder all) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView) all.append(((TextView) view).getText()).append('\n');
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                collect(((ViewGroup) view).getChildAt(i), all);
            }
        }
    }

    private String positive(AlertDialog dialog) {
        return dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString();
    }

    @Test
    public void withoutAKeyTheDialogExplainsWhyAndOffersPairingAppDataAndTheCommand() {
        AlertDialog dialog = openDialog(open(null));
        assertTrue(box(dialog, RevokeItem.SYSTEM_PERMISSION).isChecked());
        assertTrue(box(dialog, RevokeItem.BATTERY).isChecked());
        assertTrue("it was off before", box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertTrue(text(dialog).contains(context.getString(R.string.reset_key_missing)));
        assertTrue(text(dialog).contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertEquals(context.getString(R.string.reset_action_pair), positive(dialog));

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        assertEquals("app data only", 1, cleared);
        assertNull("no command was sent", asked);
    }

    @Test
    public void withAKeyOneTapStartsTheRunWithTheTickedItems() {
        storeKey();
        gateway.setEnabledByUser(true);
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        assertFalse("it was on before", box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
        box(dialog, RevokeItem.BATTERY).performClick();
        while (shadowOf((Application) context).getNextStartedService() != null) {
            // earlier starts of other services
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();

        Intent started = shadowOf((Application) context).getNextStartedService();
        assertNotNull(started);
        assertEquals(java.util.Collections.singletonList("SYSTEM_PERMISSION"),
                started.getStringArrayListExtra("items"));
        assertFalse(started.getBooleanExtra("pairing", true));
        assertEquals(0, cleared);
    }

    @Test
    public void nothingTickedOrNothingActiveIsAPlainReset() {
        AlertDialog dialog = openDialog(open(null));
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        box(dialog, RevokeItem.BATTERY).performClick();
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isEnabled());
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(1, cleared);

        active(false, false);
        dialog = openDialog(open(null));
        assertNull(box(dialog, RevokeItem.SYSTEM_PERMISSION));
        assertNull(box(dialog, RevokeItem.WIFI_ADB_OFF));
        assertEquals(View.GONE,
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
    }

    @Test
    public void aRefusedKeySaysSoAndOffersPairingInstead() {
        storeKey();
        AlertDialog dialog = openDialog(open(null));
        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, false,
                SelfPairSession.Failure.KEY_REFUSED, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        assertTrue(text(dialog).contains(context.getString(R.string.reset_failed_key)));
        assertTrue(text(dialog).contains(context.getString(R.string.reset_nothing_deleted)));
        assertEquals(context.getString(R.string.reset_action_pair), positive(dialog));

        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, false,
                SelfPairSession.Failure.NO_ADB_SERVICE, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        assertEquals(context.getString(R.string.home_action_retry), positive(dialog));
        assertTrue(text(dialog).contains(context.getString(R.string.reset_action_pair)));

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertEquals("a cancel forgets the failure",
                Phase.IDLE, KeepADBResetService.status().phase);
        assertEquals(0, cleared);
    }

    @Test
    public void aRotationKeepsTheDialogAndTheTicks() {
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        box(dialog, RevokeItem.BATTERY).performClick();
        Bundle saved = new Bundle();
        activities.get(0).saveInstanceState(saved);
        dialog = open(saved).getActiveResetAppDialog();
        assertNotNull(dialog);
        assertTrue(box(dialog, RevokeItem.SYSTEM_PERMISSION).isChecked());
        assertFalse(box(dialog, RevokeItem.BATTERY).isChecked());
    }
}
