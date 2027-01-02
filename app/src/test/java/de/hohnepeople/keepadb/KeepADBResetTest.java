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
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import de.hohnepeople.keepadb.KeepADBSelfPairService.Phase;
import de.hohnepeople.keepadb.selfpair.FixedPortResult;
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
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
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
    private SelfPairSession.Listener pairingListener;
    private Script script = items -> new SelfPairSession.Result(null, null);

    private interface Script {
        SelfPairSession.Result run(Set<RevokeItem> items);
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.getSharedPreferences("keepadb_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE)
                .edit().clear().commit();
        Settings.Global.putInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        KeepADBSelfPairCleanup.setDeferrerForTesting(new KeepADBSelfPairCleanup.Deferrer() {
            @Override
            public void run(Runnable task) {
                task.run();
            }

            @Override
            public void later(long delayMs, Runnable task) {}
        });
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
            public void start() { pairingListener = dialog; }

            @Override
            public void stop() {}

            @Override
            public SelfPairSession.Result revoke(String code, Set<RevokeItem> items,
                    BooleanSupplier maySwitchOff) {
                switchAllowed = maySwitchOff;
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
        KeepADBFixedPort.setForTesting(null, null);
        KeepADBSelfPairCleanup.setDeferrerForTesting(null);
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

    private BooleanSupplier switchAllowed;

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

    private Intent nextStart() {
        Intent next;
        do {
            next = shadowOf((Application) context).getNextStartedService();
        } while (next != null && !KeepADBResetService.class.getName()
                .equals(next.getComponent().getClassName()));
        return next;
    }

    private KeepADBResetService deliver(Intent intent) {
        ServiceController<KeepADBResetService> controller = Robolectric.buildService(
                KeepADBResetService.class, intent).create().startCommand(0, 1);
        services.add(controller);
        return controller.get();
    }

    private KeepADBResetService startService(Set<RevokeItem> items, boolean pairing) {
        KeepADBResetService.start(context, items, pairing);
        return deliver(nextStart());
    }

    private void runWorker() {
        // A result goes to the main thread, which may send the worker off again to put things back.
        while (!worker.isEmpty()) {
            worker.poll().run();
            idle();
        }
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void settingsResetRestoresTheHomeWebhookSetupHint() {
        KeepADBPreferences.setHomeWebhookSetupDismissed(context, true);
        KeepADBReset.setClearForTesting(ctx -> {
            assertTrue(KeepADBPreferences.isHomeWebhookSetupDismissed(ctx));
            return KeepADBPreferences.prefs(ctx).edit().clear().commit();
        });

        AlertDialog dialog = openDialog(open(null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertFalse(KeepADBPreferences.isHomeWebhookSetupDismissed(context));
    }

    /** #1469/S-8: without a choice of the user only the app's data goes. */
    @Test
    public void settingsOnlyIsPreselectedAndLeavesTheAccessAlone() {
        storeKey();
        AlertDialog dialog = openDialog(open(null));
        for (RevokeItem item : RevokeItem.values()) {
            assertFalse(item.name(), box(dialog, item).isChecked());
        }
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
        String shown = text(dialog);
        assertTrue("removed", shown.contains(
                context.getString(R.string.settings_reset_app_dialog_message)));
        assertTrue("remains", shown.contains(context.getString(R.string.reset_stays_title)
                + "\n• " + context.getString(R.string.onboarding_perm_system_title)
                + "\n• " + context.getString(R.string.reset_item_battery)
                + "\n• " + context.getString(R.string.reset_stays_pairings)));

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(1, cleared);
        assertNull("no revocation", nextStart());
        assertTrue(KeepADB.hasPermission(context));
    }

    @Test
    public void onlyPairingsRemainWhenNothingIsActive() {
        active(false, false);
        AlertDialog dialog = openDialog(open(null));
        assertTrue(text(dialog).contains(context.getString(R.string.reset_stays_title)
                + "\n• " + context.getString(R.string.reset_stays_pairings)));
    }

    /** #1469: returning the permission is a choice of its own, and what it covers leaves "stays". */
    @Test
    public void tickingThePermissionSwitchesToTheRevocationAndPutsWifiAdbOffAgain() {
        AlertDialog dialog = openDialog(open(null));
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        assertEquals(context.getString(R.string.reset_action_pair), positive(dialog));
        assertTrue("it was off before", box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertTrue(text(dialog).contains(context.getString(R.string.reset_stays_title)
                + "\n• " + context.getString(R.string.reset_item_battery)
                + "\n• " + context.getString(R.string.reset_stays_pairings)));

        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
    }

    @Test
    public void anUncheckedWifiAdbOffStaysUncheckedWhenASecondAccessIsTicked() {
        AlertDialog dialog = openDialog(open(null));
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        assertTrue(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        box(dialog, RevokeItem.WIFI_ADB_OFF).performClick();
        box(dialog, RevokeItem.BATTERY).performClick();
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
    }

    /** Section 3: a key press without a look must not reset anything. */
    @Test
    public void theFocusStartsOnCancel() {
        AlertDialog dialog = openDialog(open(null));
        assertTrue(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocusedByDefault());
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).hasFocus());
    }

    private static void tickAccess(AlertDialog dialog) {
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        box(dialog, RevokeItem.BATTERY).performClick();
    }

    // ---- The service ----------------------------------------------------------------------------

    @Test
    public void resetKeepsAWindowFoundDuringSettlement() {
        gateway.setEnabledByUser(true);
        script = items -> {
            pairingListener.onPairingDialogChanged(true);
            return new SelfPairSession.Result(SelfPairSession.Failure.DISCOVERY_BUSY, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), true);
        KeepADBResetService.onCode("111111");
        runWorker();
        assertEquals(Phase.DIALOG_FOUND, KeepADBResetService.status().phase);
        assertEquals(0, cleared);
    }

    @Test
    public void blockedPairingDuringResetKeepsTheRunAndExplainsHowToRetry() {
        gateway.setEnabledByUser(true);
        script = items -> new SelfPairSession.Result(SelfPairSession.Failure.DISCOVERY_BUSY, null);
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), true);
        KeepADBResetService.onCode("111111");
        runWorker();
        KeepADBResetService.Status status = KeepADBResetService.status();
        assertTrue(status.isActive());
        assertEquals(Phase.DISCOVERY_BUSY, status.phase);
        assertEquals(R.string.selfpair_status_discovery_busy, KeepADBResetService.text(status));
        assertEquals(0, cleared);
    }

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

    @Test
    public void aKeptKeyResetMustUndoItsOwnSwitchBeforeClearingData() {
        script = takesBackEverything(null);
        KeepADBReset.setClearForTesting(ctx -> {
            assertFalse("off before losing the cleanup record", gateway.isEnabled(ctx));
            cleared++;
            return true;
        });
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), false);
        runWorker();
        assertTrue(wifiAdbOnDuringAttempt);
        assertTrue(asked.contains(RevokeItem.WIFI_ADB_OFF));
        assertEquals(1, cleared);
    }

    @Test
    public void aMissingFinalOffCommandKeepsTheDataAfterPermissionLoss() {
        script = items -> {
            active(false, true);
            gateway.setWriteSuccess(false);
            return new SelfPairSession.Result(null, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), false);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
        assertEquals(EnumSet.of(RevokeItem.WIFI_ADB_OFF), KeepADBResetService.status().left);
    }

    @Test
    public void retryAfterLossOfPermissionStillOwnsTheTemporarySwitch() {
        script = items -> {
            active(false, true);
            gateway.setWriteSuccess(false);
            return new SelfPairSession.Result(SelfPairSession.Failure.NO_ADB_SERVICE, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
        KeepADBSelfPairCleanup.forgetResetIntent(context);
        assertTrue(KeepADBSelfPairCleanup.resetOffPending(context));
        script = takesBackEverything(null);
        KeepADBReset.setClearForTesting(ctx -> {
            assertFalse(gateway.isEnabled(ctx));
            cleared++;
            return true;
        });
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(asked.contains(RevokeItem.WIFI_ADB_OFF));
        assertEquals(1, cleared);
    }

    @Test
    public void newerOnBeforeTheLastCommandSupersedesTemporaryOff() {
        script = items -> {
            assertFalse("no remote OFF can race the newer ON",
                    items.contains(RevokeItem.WIFI_ADB_OFF));
            assertTrue(switchAllowed.getAsBoolean());
            active(true, false);
            KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
            assertFalse(switchAllowed.getAsBoolean());
            return new SelfPairSession.Result(null, null);
        };
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
    }

    @Test
    public void refusedCleanupCannotClearEvenIfAccessDisappearsBeforeReadback() {
        // Without a boot count the cleanup claim cannot be persisted.
        Settings.Global.putString(context.getContentResolver(), Settings.Global.BOOT_COUNT, null);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        worker.poll().run();
        assertNull(asked);
        active(true, false);
        idle();
        runWorker();
        assertEquals(0, cleared);
    }

    @Test
    public void keepAliveAfterConfirmationBeforeWorkerPreventsReset() {
        gateway.setEnabledByUser(true);
        startService(EnumSet.of(RevokeItem.WIFI_ADB_OFF), false);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
    }

    @Test
    public void keepAliveSupersedesResetEvenWithoutANewToggleGeneration() {
        script = items -> {
            active(true, false);
            KeepADBPreferences.setKeepAliveEnabled(context, true);
            assertTrue(KeepADBPreferences.getLastDesiredOn(context));
            assertFalse(switchAllowed.getAsBoolean());
            return new SelfPairSession.Result(null, null);
        };
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
    }

    @Test
    public void reopeningAfterPartialResetDoesNotOfferPlainReset() {
        storeKey();
        script = items -> {
            active(false, false);
            gateway.setWriteSuccess(false);
            return new SelfPairSession.Result(SelfPairSession.Failure.NO_ADB_SERVICE, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(KeepADBSelfPairCleanup.resetOffPending(context));
        AlertDialog dialog = openDialog(open(null));
        assertTrue(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isEnabled());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(0, cleared);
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
    public void onlyTheTickedItemsAreTakenBackWhenWifiAdbWasAlreadyOn() {
        gateway.setEnabledByUser(true);
        script = takesBackEverything(null);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertEquals(EnumSet.of(RevokeItem.BATTERY), asked);
        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADB.hasPermission(context));
        assertEquals(1, cleared);
    }

    /** The result of the worker is already on its way to the main thread, and all looks done. */
    @Test
    public void aCancelBeforeTheResultIsHandledNeverDeletesTheData() {
        script = takesBackEverything(null);
        startService(EnumSet.allOf(RevokeItem.class), false);
        worker.poll().run();
        assertTrue("still at work", KeepADBResetService.cancel());
        idle();
        runWorker();
        assertEquals(0, cleared);
        KeepADBResetService.Status status = KeepADBResetService.status();
        assertEquals("all is gone but the data: say so", Phase.FAILED, status.phase);
        assertTrue(status.left.isEmpty());
        assertFalse(status.isActive());
    }

    @Test
    public void aCancelBeforeAndroidDeliversTheStartRunsNothing() {
        KeepADBResetService.start(context, EnumSet.of(RevokeItem.BATTERY), false);
        assertTrue("active at once", KeepADBResetService.status().isActive());
        Intent late = nextStart();
        assertFalse(KeepADBResetService.cancel());
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);

        KeepADBResetService service = deliver(late);
        assertTrue(shadowOf(service).isStoppedBySelf());
        assertEquals("Android demands it after startForegroundService",
                KeepADBResetService.NOTIFICATION_ID,
                shadowOf(service).getLastForegroundNotificationId());
        assertTrue(worker.isEmpty());
        assertEquals(0, cleared);
    }

    @Test
    public void aCancelStillReportsWhatWasTakenBack() {
        script = items -> {
            KeepADBResetService.cancel();
            active(false, true);
            return new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        runWorker();
        KeepADBResetService.Status status = KeepADBResetService.status();
        assertEquals(Phase.FAILED, status.phase);
        assertFalse(status.isActive());
        assertEquals("Wifi-ADB went on for this and the app can no longer switch it off",
                EnumSet.of(RevokeItem.BATTERY, RevokeItem.WIFI_ADB_OFF), status.left);
        assertEquals(0, cleared);
    }

    @Test
    public void accessThatIsBackBeforeTheDeletionStopsIt() {
        script = takesBackEverything(null);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        worker.poll().run();
        active(true, true);
        idle();
        runWorker();
        assertEquals(0, cleared);
        assertEquals(EnumSet.of(RevokeItem.BATTERY), KeepADBResetService.status().left);
    }

    @Test
    public void anUnreadableExemptionCountsAsStillActive() {
        Context silent = new ContextWrapper(context) {
            @Override
            public Object getSystemService(String name) {
                return POWER_SERVICE.equals(name) ? null : super.getSystemService(name);
            }
        };
        assertEquals(EnumSet.of(RevokeItem.BATTERY),
                KeepADBReset.remaining(silent, EnumSet.of(RevokeItem.BATTERY)));
        assertFalse(KeepADBBatteryOptimization.isExempt(silent));
    }

    @Test
    public void wifiAdbAloneIsSwitchedOffWithoutAdb() {
        gateway.setEnabledByUser(true);
        startService(EnumSet.of(RevokeItem.WIFI_ADB_OFF), false);
        runWorker();
        assertNull("no command was sent", asked);
        assertFalse(gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    @Test
    public void aDecisionOfTheUserDuringTheRunIsNotUndone() {
        script = items -> {
            KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
            gateway.setEnabledByUser(true);
            return new SelfPairSession.Result(SelfPairSession.Failure.NO_ADB_SERVICE, null);
        };
        KeepADB.recordExplicitIntent(context, true);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertFalse("the newer choice stays", KeepADBPreferences.getLastDesiredOn(context));
        assertTrue("not the reset's to switch any more", gateway.isEnabled(context));
        assertEquals(EnumSet.of(RevokeItem.BATTERY), KeepADBResetService.status().left);
    }

    @Test
    public void aDecisionAfterTheTapKeepsTheDataAndTheSwitch() {
        script = takesBackEverything(null);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        runWorker();
        assertNull("nothing was sent", asked);
        assertFalse("not switched on against the user", gateway.isEnabled(context));
        assertEquals(0, cleared);
        assertEquals(Phase.FAILED, KeepADBResetService.status().phase);
    }

    @Test
    public void aFailedSwitchOffAfterACancelIsReported() {
        script = items -> {
            KeepADBResetService.cancel();
            gateway.setWriteSuccess(false);
            return new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        };
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(gateway.isEnabled(context));
        assertEquals(EnumSet.of(RevokeItem.BATTERY, RevokeItem.WIFI_ADB_OFF),
                KeepADBResetService.status().left);
    }

    /** The user switches it off after the reset looked, but before it switches it on. */
    @Test
    public void anOffInTheMomentBeforeTheSwitchOnWins() {
        KeepADB.recordExplicitIntent(context, true);
        boolean[] decided = {false};
        Context racing = new ContextWrapper(context) {
            @Override
            public Context getApplicationContext() {
                return this;
            }

            @Override
            public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
                if ("keepadb_selfpair".equals(name) && !decided[0]) {
                    decided[0] = true;
                    KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
                }
                return super.getSharedPreferences(name, mode);
            }
        };
        assertFalse(KeepADBSelfPairCleanup.beginReset(racing, "run",
                KeepADB.explicitIntentGeneration(), true, false));
        assertTrue(decided[0]);
        assertFalse("not switched on against the user", gateway.isEnabled(context));
        assertTrue("#1296: no record for a later process", selfPairRecord().isEmpty());
        assertTrue(KeepADBSelfPairCleanup.endReset(context, "run"));
        assertFalse("the newer choice stays", KeepADBPreferences.getLastDesiredOn(context));
    }

    /** #1296: a decision that arrives once the claim is on disk, too. */
    @Test
    public void aDecisionAfterTheClaimWasWrittenLeavesNoClaimBehind() {
        android.content.SharedPreferences prefs =
                context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE);
        boolean[] claimed = {false};
        android.content.SharedPreferences.OnSharedPreferenceChangeListener decide = (p, key) -> {
            if (claimed[0] || !"claim_run".equals(key)) return;
            claimed[0] = true;
            KeepADB.voidUnlockContinuations(); // counts as a decision, before it takes our lock
        };
        prefs.registerOnSharedPreferenceChangeListener(decide);
        assertFalse(KeepADBSelfPairCleanup.beginReset(context, "run",
                KeepADB.explicitIntentGeneration(), true, true));
        prefs.unregisterOnSharedPreferenceChangeListener(decide);
        assertTrue(claimed[0]);
        assertTrue(selfPairRecord().isEmpty());
        assertFalse(gateway.isEnabled(context));
    }

    private java.util.Map<String, ?> selfPairRecord() {
        return context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE).getAll();
    }

    /** #1296: the process dies right after the refusal; the next one must not undo the choice. */
    @Test
    public void aResetRefusedForANewerDecisionLeavesNothingForTheNextProcess() {
        KeepADB.recordExplicitIntent(context, false);
        long tapped = KeepADB.explicitIntentGeneration();
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        gateway.setEnabledByUser(true);
        assertFalse(KeepADBSelfPairCleanup.beginReset(context, "run", tapped, true, true));
        assertTrue(selfPairRecord().isEmpty());

        KeepADBSelfPairCleanup.setDeferrerForTesting(null);
        KeepADBSelfPairCleanup.restoreResetIntent(context);
        KeepADBSelfPairCleanup.reconcile(context);
        assertTrue(gateway.isEnabled(context));
        assertTrue(KeepADBPreferences.getLastDesiredOn(context));
    }

    /** #1299: an "on" right after an "off" is written late; it must not become the last choice. */
    @Test
    public void aLateSwitchOnKeepsTheOffIntentOfTheReset() {
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        assertTrue(KeepADBSelfPairCleanup.beginReset(context, "run",
                KeepADB.explicitIntentGeneration(), true, true));
        assertFalse("still waiting", gateway.isEnabled(context));
        scheduler.advanceBy(KeepADBToggleState.TOGGLE_COOLDOWN_MS);
        assertTrue("on for the commands", gateway.isEnabled(context));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));
    }

    /** #1299: the reset ends before its late "on" was written; the old choice stays. */
    @Test
    public void aLateSwitchOnDoesNotTouchTheChoiceTheResetPutBack() {
        KeepADBFakeScheduler scheduler = new KeepADBFakeScheduler();
        scheduler.setClockMs(100_000);
        KeepADB.setSchedulerForTesting(scheduler);
        KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP);
        KeepADB.setEnabled(context, false, KeepADB.SOURCE_APP);
        KeepADB.recordExplicitIntent(context, false);
        assertTrue(KeepADBSelfPairCleanup.beginReset(context, "run",
                KeepADB.explicitIntentGeneration(), true, true));
        KeepADBSelfPairCleanup.endReset(context, "run");
        KeepADB.recordExplicitIntent(context, true);
        scheduler.advanceBy(KeepADBToggleState.TOGGLE_COOLDOWN_MS);
        assertFalse(gateway.isEnabled(context));
        assertTrue(KeepADBPreferences.getLastDesiredOn(context));
    }

    /** #1294: a cancel between the look at it and the write reaches the write. */
    @Test
    public void aCancelDuringTheStartOfASwitchOffOnlyResetKeepsWifiAdbOn() {
        gateway.setEnabledByUser(true);
        android.content.SharedPreferences prefs =
                context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE);
        android.content.SharedPreferences.OnSharedPreferenceChangeListener cancel = (p, key) -> {
            if (p.contains("reset_intent_before")) KeepADBResetService.cancel();
        };
        startService(EnumSet.of(RevokeItem.WIFI_ADB_OFF), false);
        prefs.registerOnSharedPreferenceChangeListener(cancel);
        runWorker();
        prefs.unregisterOnSharedPreferenceChangeListener(cancel);
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
    }

    /** #1294: the cancel comes while the worker waits for the locks. */
    @Test
    public void aCancelBeforeTheWriteLeavesWifiAdbOn() {
        gateway.setEnabledByUser(true);
        assertTrue(KeepADBSelfPairCleanup.beginReset(context, "run",
                KeepADB.explicitIntentGeneration(), false, true));
        KeepADBSelfPairCleanup.switchOffForReset(context, () -> true);
        assertTrue(gateway.isEnabled(context));
        KeepADBSelfPairCleanup.switchOffForReset(context, () -> false);
        assertFalse(gateway.isEnabled(context));
    }

    /** #1297: putting back after a killed reset is not a finished self-pairing. */
    @Test
    public void puttingBackAKilledResetDoesNotReportToTheSetupAssistant() {
        KeepADBSelfPairService.resetForTesting();
        assertTrue(KeepADBSelfPairCleanup.beginReset(context, "killed",
                KeepADB.explicitIntentGeneration(), true, true));
        KeepADBSelfPairCleanup.setDeferrerForTesting(new KeepADBSelfPairCleanup.Deferrer() {
            @Override
            public void run(Runnable task) {
                task.run();
            }

            @Override
            public void later(long delayMs, Runnable task) {}
        });
        KeepADBSelfPairCleanup.setObserver(KeepADBSelfPairService::onBackgroundCleanup);
        try {
            KeepADBSelfPairCleanup.reconcileAtStart(context);
            idle();
        } finally {
            KeepADBSelfPairCleanup.setObserver(null);
        }
        assertFalse("it was put back", gateway.isEnabled(context));
        assertEquals(Phase.IDLE, KeepADBSelfPairService.status().phase);
    }

    @Test
    public void anotherPairingFlowStartsOnlyOnceTheResetHasPutEverythingBack() {
        boolean[] onAtStart = {true};
        script = items -> {
            KeepADBResetService.cancelThen(() -> onAtStart[0] = gateway.isEnabled(context));
            return new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        };
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        worker.poll().run();
        idle();
        assertTrue("still waiting", onAtStart[0]);
        runWorker();
        assertTrue(wifiAdbOnDuringAttempt);
        assertFalse("off again before it started", onAtStart[0]);

        KeepADBResetService.cancelThen(() -> onAtStart[0] = true);
        assertTrue("at once without a reset", onAtStart[0]);
    }

    @Test
    public void theNextProcessPutsBackWhatAKilledResetChanged() {
        KeepADB.recordExplicitIntent(context, true);
        KeepADBPreferences.setKeepAliveEnabled(context, true);
        assertTrue(KeepADBSelfPairCleanup.beginReset(context, "killed",
                KeepADB.explicitIntentGeneration(), true, true));
        assertTrue(gateway.isEnabled(context));
        assertFalse(KeepADBPreferences.getLastDesiredOn(context));

        // A new process knows nothing but the disk.
        KeepADBSelfPairCleanup.setDeferrerForTesting(null);
        KeepADBSelfPairCleanup.restoreResetIntent(context);
        assertTrue(KeepADBPreferences.getLastDesiredOn(context));
        assertEquals(KeepADBSelfPairCleanup.Outcome.SWITCHED_OFF,
                KeepADBSelfPairCleanup.reconcile(context));
        assertFalse(gateway.isEnabled(context));
        assertTrue(KeepADBPreferences.getLastDesiredOn(context));
        assertTrue("nothing is left behind", context.getSharedPreferences("keepadb_selfpair",
                Context.MODE_PRIVATE).getAll().isEmpty());
    }

    @Test
    public void actionsOfAnEarlierRunDoNothing() {
        gateway.setEnabledByUser(true);
        startService(EnumSet.of(RevokeItem.BATTERY), true);
        KeepADBResetService.cancel();
        KeepADBResetService second = startService(EnumSet.of(RevokeItem.BATTERY), true);
        second.onStartCommand(new Intent("de.hohnepeople.keepadb.reset.CANCEL")
                .setIdentifier("an earlier run"), 0, 2);
        assertEquals(Phase.WAITING, KeepADBResetService.status().phase);

        android.app.Notification shown = shadowOf(second).getLastForegroundNotification();
        Intent cancel = shadowOf(shown.actions[shown.actions.length - 1].actionIntent)
                .getSavedIntent();
        second.onStartCommand(cancel, 0, 3);
        assertEquals("its own action works", Phase.IDLE, KeepADBResetService.status().phase);
    }

    @Test
    public void expiryWhileSavingTheIntentDropsOnlyTheInheritedOff() {
        active(false, true);
        gateway.setEnabledByUser(true);
        android.content.SharedPreferences record =
                context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE);
        record.edit().putString("claim_run", "previous").putString("reset_claim_owner", "previous")
                .putLong("claim_elapsed", android.os.SystemClock.elapsedRealtime())
                .putInt("claim_boot", 7).commit();
        assertTrue(KeepADBSelfPairCleanup.resetOffPending(context));
        android.content.SharedPreferences.OnSharedPreferenceChangeListener expire = (prefs, key) -> {
            if ("reset_intent_before".equals(key)) {
                prefs.edit().putLong("claim_elapsed", android.os.SystemClock.elapsedRealtime()
                        - KeepADBSelfPairCleanup.WINDOW_MS - 1).commit();
            }
        };
        record.registerOnSharedPreferenceChangeListener(expire);
        try {
            script = takesBackEverything(null);
            startService(EnumSet.of(RevokeItem.BATTERY), false);
            runWorker();
            assertEquals(EnumSet.of(RevokeItem.BATTERY), asked);
            assertTrue(gateway.isEnabled(context));
            assertEquals(1, cleared);
        } finally {
            record.unregisterOnSharedPreferenceChangeListener(expire);
        }
    }

    @Test
    public void anExpiredCleanupAloneDoesNotAuthorizeAnotherCommand() {
        gateway.setEnabledByUser(true);
        active(false, false);
        KeepADBResetService.start(context, EnumSet.of(RevokeItem.WIFI_ADB_OFF), true, true);
        deliver(nextStart());
        KeepADBResetService.onCode("111111");
        runWorker();
        assertNull(asked);
        assertTrue(gateway.isEnabled(context));
        assertEquals(0, cleared);
    }

    @Test
    public void aSecondCodeDoesNotInheritAnExpiredSwitchOff() {
        active(false, true);
        gateway.setEnabledByUser(true);
        android.content.SharedPreferences record =
                context.getSharedPreferences("keepadb_selfpair", Context.MODE_PRIVATE);
        record.edit().putString("claim_run", "previous").putString("reset_claim_owner", "previous")
                .putLong("claim_elapsed", android.os.SystemClock.elapsedRealtime())
                .putInt("claim_boot", Settings.Global.getInt(
                        context.getContentResolver(), Settings.Global.BOOT_COUNT, 0)).commit();
        assertTrue(KeepADBSelfPairCleanup.resetOffPending(context));
        script = items -> new SelfPairSession.Result(SelfPairSession.Failure.WRONG_CODE, null);
        startService(EnumSet.of(RevokeItem.BATTERY), true);
        KeepADBResetService.onCode("111111");
        runWorker();
        assertTrue(asked.contains(RevokeItem.WIFI_ADB_OFF));
        record.edit().putLong("claim_elapsed", android.os.SystemClock.elapsedRealtime()
                - KeepADBSelfPairCleanup.WINDOW_MS - 1).commit();
        assertFalse(KeepADBSelfPairCleanup.resetOffPending(context));
        script = takesBackEverything(null);
        KeepADBResetService.onCode("222222");
        runWorker();
        assertFalse(asked.contains(RevokeItem.WIFI_ADB_OFF));
        assertTrue(gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    @Test
    public void thePairingRunSurvivesAWrongCodeAndUsesTheNextOne() {
        gateway.setEnabledByUser(true);
        script = items -> new SelfPairSession.Result(SelfPairSession.Failure.WRONG_CODE, null);
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), true);
        assertEquals(Phase.WAITING, KeepADBResetService.status().phase);
        KeepADBResetService.onCode("12");
        assertTrue("no attempt without six digits", worker.isEmpty());
        KeepADBResetService.onCode("111111");
        runWorker();
        assertEquals(Phase.WRONG_CODE, KeepADBResetService.status().phase);
        assertTrue(KeepADBResetService.status().isActive());
        assertEquals(0, cleared);

        script = takesBackEverything(null);
        KeepADBResetService.onCode("222222");
        runWorker();
        assertEquals("222222", usedCode);
        assertEquals(1, cleared);
        assertTrue("left on: switching it off was not ticked", gateway.isEnabled(context));
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // real text widths
    @Config(qualifiers = "de-w320dp-h600dp-mdpi")
    public void stackedButtonsAreNotCutOffByALongText() {
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        idle();
        View bar = (View) dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getParent();
        assertEquals(View.VISIBLE, dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
        assertTrue("the buttons are stacked", bar.getHeight()
                > 2 * dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getHeight());
        assertEquals("nothing to scroll in the button bar",
                bar.getHeight(), ((View) bar.getParent()).getHeight());
        int stacked = bar.getHeight();
        openFixedPort(true);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick(); // at work: only Cancel
        idle();
        assertTrue("no empty room left behind", bar.getHeight() < stacked * 2 / 3);
    }

    // ---- The fixed port (#1293) -----------------------------------------------------------------

    private final List<Integer> closings = new ArrayList<>();
    private RuntimeException closingError;

    /** An open fixed port whose closing ends as told. */
    private void openFixedPort(boolean closes) {
        KeepADBFixedPort.setForTesting(new KeepADBFixedPort.Engine() {
            @Override
            public FixedPortResult activate(Context app, int port,
                    java.util.function.BooleanSupplier allowed) {
                throw new AssertionError("a reset never opens it");
            }

            @Override
            public FixedPortResult teardown(Context app, int port) {
                assertEquals("closed before the data goes", 0, cleared);
                closings.add(port);
                if (closingError != null) throw closingError;
                return closes ? FixedPortResult.teardownOk(port) : FixedPortResult
                        .teardownFailed(port, FixedPortResult.Reason.NEEDS_REPAIR);
            }

            @Override
            public FixedPortResult recheckWithoutKey(Context app, int port) {
                return null;
            }

            @Override
            public void deleteKey() {}
        }, Runnable::run);
        KeepADBPreferences.prefs(context).edit()
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_ACTIVE_PORT, 5678)
                .putInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, 7)
                .putBoolean(KeepADBPreferences.KEY_FIXED_PORT_MAY_BE_OPEN, true).commit();
    }

    @Test
    public void anOpenFixedPortIsClosedAfterTheCommandsAndBeforeTheDeletion() {
        openFixedPort(true);
        script = items -> {
            assertTrue("closing it restarts adbd", closings.isEmpty());
            return takesBackEverything(null).run(items);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        runWorker();
        assertEquals(java.util.Collections.singletonList(5678), closings);
        assertEquals(1, cleared);
    }

    @Test
    public void appDataOnlyClosesTheFixedPortFirstWithoutAnyCommand() {
        openFixedPort(true);
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        click(dialog, AlertDialog.BUTTON_NEUTRAL);
        assertEquals("not yet", 0, cleared);
        idle();
        assertTrue(text(dialog).contains(context.getString(R.string.reset_status_closing_port)));
        deliver(nextStart());
        runWorker();
        assertEquals(1, closings.size());
        assertNull("no command was sent", asked);
        assertFalse("Wifi-ADB stays as it was", gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    @Test
    public void successfulPortOnlyResetWithRefusedDataDeletionDoesNotReportRevocation() {
        openFixedPort(true);
        KeepADBReset.setClearForTesting(ctx -> false);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        idle();
        deliver(nextStart());
        runWorker();
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
        assertNull(asked);
        assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
        Bundle saved = new Bundle();
        activities.get(0).saveInstanceState(saved);
        dialog = open(saved).getActiveResetAppDialog();
        assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        idle();
        assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
    }

    @Test
    public void rotatingDuringPortOnlyResetDoesNotReportRevocation() {
        openFixedPort(true);
        KeepADBReset.setClearForTesting(ctx -> false);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        idle();
        Bundle saved = new Bundle();
        activities.get(0).saveInstanceState(saved);
        activities.remove(0).pause().stop().destroy();
        dialog = open(saved).getActiveResetAppDialog();
        deliver(nextStart());
        runWorker();
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
        assertNull(asked);
        assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
    }

    @Test
    public void theDefaultResetClosesTheFixedPortFirstWithoutAnyCommand() {
        openFixedPort(true);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals("not yet", 0, cleared);
        idle();
        deliver(nextStart());
        runWorker();
        assertEquals(1, closings.size());
        assertNull("no command was sent", asked);
        assertEquals(1, cleared);
    }

    /** A hidden button must not act. */
    @Test
    public void theHiddenAppDataButtonDoesNothing() {
        AlertDialog dialog = openDialog(open(null));
        assertEquals(View.GONE,
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility());
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        idle();
        assertEquals(0, cleared);
    }

    @Test
    public void aFixedPortThatCannotBeClosedLeavesTheDecisionToTheUser() {
        openFixedPort(false);
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        deliver(nextStart());
        runWorker();
        assertEquals(0, cleared);
        assertTrue(text(dialog).contains(
                context.getString(R.string.fixed_port_teardown_failed_text, 5678)));
        assertTrue(text(dialog).contains(context.getString(R.string.reset_port_open)));
        View report = dialog.getWindow().getDecorView().findViewWithTag("context_report");
        assertNotNull(report);
        report.performClick();
        Intent reportIntent = shadowOf(activity)
                .getNextStartedActivity();
        assertEquals(KeepADBContextReport.PORT,
                reportIntent.getStringExtra(KeepADBContextReport.EXTRA));
        assertEquals(context.getString(R.string.reset_action_app_only), positive(dialog));

        click(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals("not tried again", 1, closings.size());
        assertEquals("the user's choice", 1, cleared);
    }

    @Test
    public void aDoubleTapDoesNotDeleteTheDataWhileThePortIsStillOpen() {
        openFixedPort(true);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        click(dialog, AlertDialog.BUTTON_POSITIVE); // not rendered yet
        assertEquals(0, cleared);
        assertTrue(closings.isEmpty());
    }

    @Test
    public void aPortOpenedAgainAfterAFailedCloseIsClosedAgainFirst() {
        openFixedPort(false);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        deliver(nextStart());
        runWorker();
        KeepADBFixedPort.record(context, FixedPortResult.active(5678), true);
        openFixedPort(true);
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals("the failure is out of date", 0, cleared);
        deliver(nextStart());
        runWorker();
        assertEquals(2, closings.size());
        assertEquals(1, cleared);
    }

    @Test
    public void anActivationUnderWayMakesTheFailedCloseOutOfDate() {
        openFixedPort(false);
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        deliver(nextStart());
        runWorker();
        org.robolectric.util.ReflectionHelpers.<java.util.concurrent.atomic.AtomicInteger>
                getStaticField(KeepADBFixedPort.class, "ACTIVATING").set(1);
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals(0, cleared);
    }

    @Test
    public void anUnexpectedErrorWhileClosingCountsAsAFailedClose() {
        openFixedPort(true);
        closingError = new IllegalStateException("keystore");
        AlertDialog dialog = openDialog(open(null));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        deliver(nextStart());
        runWorker();
        assertEquals(0, cleared);
        assertTrue(text(dialog).contains(context.getString(R.string.reset_port_open)));
        click(dialog, AlertDialog.BUTTON_POSITIVE);
        assertEquals("never stuck", 1, cleared);
    }

    @Test
    public void aPortOpenedAgainWhileTheResultWaitsKeepsTheDataWithoutAFalseReport() {
        openFixedPort(true);
        startService(EnumSet.noneOf(RevokeItem.class), false);
        worker.poll().run();
        openFixedPort(true);
        idle();
        runWorker();
        assertEquals(0, cleared);
        assertEquals("nothing was taken back", Phase.IDLE, KeepADBResetService.status().phase);
    }

    @Test
    public void aCancelWhileThePortIsClosingKeepsTheData() {
        openFixedPort(true);
        startService(EnumSet.noneOf(RevokeItem.class), false);
        worker.poll().run();
        KeepADBResetService.cancel();
        idle();
        runWorker();
        assertEquals(1, closings.size());
        assertEquals(0, cleared);
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
    }

    @Test
    public void thePortStaysAsItIsWhileOtherAccessCouldNotBeTakenBack() {
        openFixedPort(true);
        gateway.setEnabledByUser(true);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        runWorker();
        assertTrue(closings.isEmpty());
        assertFalse(KeepADBResetService.status().port);
        assertEquals(EnumSet.of(RevokeItem.BATTERY), KeepADBResetService.status().left);
    }

    // ---- The kept key ---------------------------------------------------------------------------

    @Test
    public void theStoredStateFollowsTheKeystoreAndSurvivesAnUnreadableOne() {
        assertFalse(KeepADBResetKey.isStored(context));
        assertTrue(KeepADBResetKey.expect(context));
        assertTrue("there may be a key, so it can be deleted", KeepADBResetKey.isStored(context));
        assertNull(KeepADBResetKey.fingerprint(context));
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
        waitUntil(() -> !KeepADBResetKey.isStored(context));
        assertNull(keystoreFingerprint);
        assertEquals(View.GONE, activity.findViewById(R.id.settings_reset_key).getVisibility());
    }

    @Test
    public void aKeyWithoutAReportedGrantIsDeletedAtTheNextStart() throws Exception {
        KeepADBResetKey.expect(context);
        keystoreFingerprint = "AA:BB";
        KeepADBResetKey.syncAtStart(context);
        waitUntil(() -> !KeepADBResetKey.isStored(context));
        assertNull(keystoreFingerprint);

        storeKey();
        KeepADBResetKey.syncAtStart(context);
        assertEquals("AA:BB", KeepADBResetKey.fingerprint(context));
    }

    private static void waitUntil(java.util.function.BooleanSupplier done) throws Exception {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(done.getAsBoolean());
        Thread.sleep(50); // the thread's last step hands over to the main thread
        idle();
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

    private static void click(AlertDialog dialog, int which) {
        assertEquals(View.VISIBLE, dialog.getButton(which).getVisibility());
        dialog.getButton(which).performClick();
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
        tickAccess(dialog);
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
    public void aTemporaryKeptKeySwitchCannotBeLeftOnInTheDialog() {
        storeKey();
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        assertTrue(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isEnabled());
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
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(0, cleared);

        deliver(nextStart());
        runWorker();
        assertEquals("with the kept key", "", usedCode);
        assertEquals(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), asked);
    }

    @Test
    public void wifiAdbThatIsOnCanBeTheOnlyTick() {
        gateway.setEnabledByUser(true);
        AlertDialog dialog = openDialog(open(null));
        box(dialog, RevokeItem.WIFI_ADB_OFF).performClick();
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("not a plain reset", 0, cleared);
        deliver(nextStart());
        runWorker();
        assertFalse(gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    @Test
    public void wifiAdbLeftOnWithoutThePermissionIsStillOffered() {
        gateway.setEnabledByUser(true);
        active(false, false);
        AlertDialog dialog = openDialog(open(null));
        assertFalse(box(dialog, RevokeItem.WIFI_ADB_OFF).isChecked());
        assertEquals(context.getString(R.string.settings_reset_app_confirm), positive(dialog));
        box(dialog, RevokeItem.WIFI_ADB_OFF).performClick();
        assertEquals(context.getString(R.string.reset_action_pair), positive(dialog));
        assertTrue(text(dialog).contains("adb shell settings put global adb_wifi_enabled 0"));
    }

    @Test
    public void aPlainResetLooksAgainAtWhatIsTicked() {
        gateway.setEnabledByUser(true);
        AlertDialog dialog = openDialog(open(null));
        box(dialog, RevokeItem.WIFI_ADB_OFF).performClick();
        gateway.setEnabledByUser(false);
        activities.get(0).pause().resume(); // redraws: nothing left to switch off
        idle();
        gateway.setEnabledByUser(true); // a computer switches it on while the dialog is open
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("its box is still ticked", 0, cleared);
        assertTrue(box(dialog, RevokeItem.WIFI_ADB_OFF).isEnabled());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        deliver(nextStart());
        runWorker();
        assertFalse(gateway.isEnabled(context));
        assertEquals(1, cleared);
    }

    @Test
    public void aFixedPortPairingThatWaitsForTheResetIsDroppedOnceItIsSwitchedOff() {
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        KeepADBFixedPortPairService.start(context);
        KeepADBFixedPort.disable(context);
        runWorker();
        Intent next;
        while ((next = shadowOf((Application) context).getNextStartedService()) != null) {
            assertFalse(KeepADBFixedPortPairService.class.getName()
                    .equals(next.getComponent().getClassName()));
        }
    }

    /** Between the last look and the tap, Android may stop answering or change its mind. */
    @Test
    public void theRunGetsExactlyWhatWasTicked() {
        storeKey();
        KeepADBNetwork.setWifiConnectivityOverrideForTesting(() -> true);
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        active(true, false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        deliver(nextStart());
        runWorker();
        assertEquals(EnumSet.allOf(RevokeItem.class), asked);
    }

    @Test
    public void backAtWorkCancelsBeforeAResultThatIsAlreadyQueued() {
        script = takesBackEverything(null);
        AlertDialog dialog = openDialog(open(null));
        startService(EnumSet.allOf(RevokeItem.class), false);
        worker.poll().run(); // its result now waits in the main thread's queue
        dialog.cancel();
        idle();
        runWorker();
        assertEquals(0, cleared);
        assertTrue(text(dialog).contains(context.getString(R.string.reset_data_kept)));
    }

    @Test
    public void aKeyThatWasNeverConfirmedIsNotUsed() {
        KeepADBResetKey.expect(context);
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        assertEquals(context.getString(R.string.reset_action_pair), positive(dialog));
    }

    @Test
    public void cancellingAtWorkWaitsForTheResultAndThenCloses() {
        storeKey();
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        startService(EnumSet.of(RevokeItem.BATTERY), false);
        idle();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertTrue(dialog.isShowing());
        runWorker();
        assertNull("nothing was taken back", activity.getActiveResetAppDialog());

        dialog = openDialog(activity);
        script = items -> {
            active(false, true);
            return new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        worker.poll().run();
        idle();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        runWorker();
        assertTrue("part of it is gone: say what is left", text(dialog)
                .contains(context.getString(R.string.reset_nothing_deleted)));
        assertEquals(0, cleared);
    }

    @Test
    public void nothingTickedOrNothingActiveIsAPlainReset() {
        AlertDialog dialog = openDialog(open(null));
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
        tickAccess(dialog);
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
    public void dataOnlyFailureDoesNotOfferRevocationReport() {
        storeKey();
        AlertDialog dialog = openDialog(open(null));
        script = takesBackEverything(null);
        KeepADBReset.setClearForTesting(ctx -> false);
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), false);
        runWorker();
        assertEquals(Phase.FAILED, KeepADBResetService.status().phase);
        assertTrue(KeepADBResetService.status().left.isEmpty());
        assertTrue(text(dialog).contains(context.getString(R.string.reset_data_kept)));
        assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
        for (int retry = 0; retry < 2; retry++) {
            click(dialog, AlertDialog.BUTTON_POSITIVE);
            idle();
            assertTrue(dialog.isShowing());
            assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
            assertNull(dialog.getWindow().getDecorView().findViewWithTag("context_report"));
        }
    }

    @Test
    public void twoReportTapsStartOnlyOneSettingsAndReturnAllowsAnother() {
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, false,
                SelfPairSession.Failure.KEY_REFUSED, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        View report = dialog.getWindow().getDecorView().findViewWithTag("context_report");
        assertNotNull(report);
        report.performClick();
        report.performClick();
        Intent launched = shadowOf(activity).getNextStartedActivity();
        assertNotNull(launched);
        assertEquals(0, launched.getFlags() & (Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK));
        assertNull(shadowOf(activity).getNextStartedActivity());
        activities.get(0).pause().resume();
        assertTrue(dialog.isShowing());
        report.performClick();
        assertNotNull(shadowOf(activity).getNextStartedActivity());
    }

    /** #1294: a cancelled run left something behind, the user picks "App data only". */
    @Test
    public void aRefusedDeletionAfterACancelKeepsTheDialogOpen() {
        storeKey();
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        script = items -> {
            active(false, true);
            return new SelfPairSession.Result(SelfPairSession.Failure.CANCELLED, null);
        };
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), false);
        worker.poll().run();
        idle();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        runWorker();
        KeepADBReset.setClearForTesting(ctx -> false);
        box(dialog, RevokeItem.BATTERY).performClick();
        click(dialog, AlertDialog.BUTTON_NEUTRAL);
        idle();
        assertTrue(dialog.isShowing());
        assertNotNull(activity.getActiveResetAppDialog());
    }

    /** #1444: without the flag a tap opens a second Settings page or none. */
    @Test
    public void resetNotificationReusesOpenSettings() {
        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION), true);
        Intent link = resetLink();
        assertEquals(SettingsActivity.class.getName(), link.getComponent().getClassName());
        assertTrue((link.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0);
        assertTrue(link.getBooleanExtra(SettingsActivity.EXTRA_SHOW_RESET, false));
    }

    private Intent resetLink() {
        List<android.app.Notification> shown = shadowOf(context.getSystemService(
                android.app.NotificationManager.class)).getAllNotifications();
        return shadowOf(shown.get(shown.size() - 1).contentIntent).getSavedIntent();
    }

    /** P-2: the link shows the dialog, starting the reset stays the user's own tap. */
    @Test
    public void resetLinkDeliveredToOpenSettingsShowsDialogWithoutStartingReset() {
        SettingsActivity activity = open(null);
        activity.openTopic("webhook");
        idle();
        assertNull(activity.getActiveResetAppDialog());

        Intent link = new Intent(context, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_SHOW_RESET, true);
        activities.get(0).newIntent(link);
        idle();
        AlertDialog dialog = activity.getActiveResetAppDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals("diagnostics", activity.currentTopic());
        assertEquals(Phase.IDLE, KeepADBResetService.status().phase);
        assertNull("no reset was started", nextStart());
        assertEquals(0, cleared);

        // A second tap on the notification does not stack a second dialog.
        activities.get(0).newIntent(new Intent(link).putExtra(SettingsActivity.EXTRA_SHOW_RESET, true));
        idle();
        org.junit.Assert.assertSame(dialog, activity.getActiveResetAppDialog());
        dialog.dismiss();
        idle();
        activity.onBackPressed();
        assertEquals("the page the link interrupted", "webhook", activity.currentTopic());
    }

    @Test
    public void aRotationKeepsTheDialogAndTheTicks() {
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        tickAccess(dialog);
        box(dialog, RevokeItem.BATTERY).performClick();
        Bundle saved = new Bundle();
        activities.get(0).saveInstanceState(saved);
        dialog = open(saved).getActiveResetAppDialog();
        assertNotNull(dialog);
        assertTrue(box(dialog, RevokeItem.SYSTEM_PERMISSION).isChecked());
        assertFalse(box(dialog, RevokeItem.BATTERY).isChecked());
    }

    @Test
    public void withoutAKeyWebUsbHintAppearsOnlyForPermissionOrBattery() {
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        String initial = text(dialog);
        assertTrue(initial.contains("USB"));
        assertTrue(initial.contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue(initial.contains(context.getString(R.string.reset_webusb_hint)));
        assertTrue(initial.contains("keepadb.roteson.de/setup"));
        assertTrue(revokeCommand(dialog).isTextSelectable());

        // Still shown when only the battery exemption remains ticked.
        box(dialog, RevokeItem.SYSTEM_PERMISSION).performClick();
        assertTrue(text(dialog).contains(context.getString(R.string.reset_webusb_hint)));

        // Omitted when only Wifi-ADB switch-off is ticked (without permission, ADB is needed).
        gateway.setEnabledByUser(true);
        active(false, false);
        dialog = openDialog(open(null));
        box(dialog, RevokeItem.WIFI_ADB_OFF).performClick();
        String wifiOnly = text(dialog);
        assertTrue(wifiOnly.contains("adb shell settings put global adb_wifi_enabled 0"));
        assertFalse(wifiOnly.contains(context.getString(R.string.reset_webusb_hint)));
    }

    @Test
    public void failedKeptKeyResetSurfacesComputerFallbackAndWebUsbHint() {
        storeKey();
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        assertFalse(text(dialog).contains(context.getString(R.string.reset_computer_fallback)));

        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, false,
                SelfPairSession.Failure.NO_ADB_SERVICE, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        String shown = text(dialog);
        assertEquals(context.getString(R.string.home_action_retry), positive(dialog));
        assertTrue(shown.contains(context.getString(R.string.reset_action_pair)));
        assertTrue(shown.contains(context.getString(R.string.reset_computer_fallback)));
        assertTrue(shown.contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue(shown.contains(context.getString(R.string.reset_webusb_hint)));
        assertTrue(revokeCommand(dialog).isTextSelectable());
    }

    @Test
    @Config(qualifiers = "en-w960dp-h540dp-television")
    public void tvResetCommandsAreReadOnlyBeforePairingAndAfterFailure() {
        AlertDialog dialog = openDialog(open(null));
        tickAccess(dialog);
        boolean planSelectable = revokeCommand(dialog).isTextSelectable();

        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, true,
                SelfPairSession.Failure.PAIRING_FAILED, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        assertTrue(text(dialog).contains(context.getString(R.string.reset_computer_fallback)));
        assertFalse("manual fallback", revokeCommand(dialog).isTextSelectable());
        assertFalse("manual plan", planSelectable);
    }

    private static TextView revokeCommand(AlertDialog dialog) {
        ArrayList<View> commands = new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(commands, "adb shell pm revoke",
                View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, commands.size());
        return (TextView) commands.get(0);
    }

    @Test
    public void failedInDialogPairingSurfacesComputerFallbackAndWebUsbHint() {
        AlertDialog dialog = openDialog(open(null));
        KeepADBResetService.publishForTesting(new KeepADBResetService.Status(Phase.FAILED, true,
                SelfPairSession.Failure.PAIRING_FAILED, EnumSet.of(RevokeItem.SYSTEM_PERMISSION)));
        idle();
        String shown = text(dialog);
        assertTrue(shown.contains(context.getString(R.string.settings_issue_report_button)));
        assertTrue(shown.contains(context.getString(R.string.reset_nothing_deleted)));
        assertTrue(shown.contains(context.getString(R.string.reset_computer_fallback)));
        assertTrue(shown.contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertFalse("only remaining items are listed",
                shown.contains("cmd deviceidle whitelist -"));
        assertTrue(shown.contains(context.getString(R.string.reset_webusb_hint)));
    }

    @Test
    public void cancelledActivePairingRunShowsComputerFallbackAndSurvivesRotation() {
        storeKey();
        SettingsActivity activity = open(null);
        AlertDialog dialog = openDialog(activity);
        tickAccess(dialog);
        assertFalse("fresh IDLE open with kept key hides fallback",
                text(dialog).contains(context.getString(R.string.reset_computer_fallback)));

        startService(EnumSet.of(RevokeItem.SYSTEM_PERMISSION, RevokeItem.BATTERY), true);
        idle();
        KeepADBResetService.cancel();
        idle();

        assertTrue(dialog.isShowing());
        String afterCancel = text(dialog);
        assertTrue(afterCancel.contains(context.getString(R.string.settings_issue_report_button)));
        assertTrue(afterCancel.contains(context.getString(R.string.reset_computer_fallback)));
        assertTrue(afterCancel.contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue(afterCancel.contains(context.getString(R.string.reset_webusb_hint)));

        Bundle saved = new Bundle();
        activities.get(0).saveInstanceState(saved);
        dialog = open(saved).getActiveResetAppDialog();
        assertNotNull(dialog);
        String afterRotate = text(dialog);
        assertTrue(afterRotate.contains(context.getString(R.string.reset_computer_fallback)));
        assertTrue(afterRotate.contains("adb shell pm revoke --user 0 " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS"));
        assertTrue(afterRotate.contains(context.getString(R.string.reset_webusb_hint)));
        View report = dialog.getWindow().getDecorView().findViewWithTag("context_report");
        assertNotNull(report);
        report.performClick();
        Intent intent = shadowOf(activities.get(1).get()).getNextStartedActivity();
        assertEquals(KeepADBContextReport.RESET,
                intent.getStringExtra(KeepADBContextReport.EXTRA));
    }

    /** #1325: a refused revocation is traceable, does not skip the others and never stops the clearing. */
    @Test
    public void aRefusedPermissionRevocationIsLoggedAndTheDataIsStillCleared() {
        List<String> asked = new ArrayList<>();
        boolean[] cleared = {false};
        KeepADBReset.setClearForTesting(ctx -> cleared[0] = true);
        Context refusing = new android.content.ContextWrapper(context) {
            @Override
            public void revokeSelfPermissionOnKill(String permission) {
                asked.add(permission);
                throw new SecurityException("refused");
            }
        };

        assertTrue(KeepADBReset.clearAppData(refusing));

        assertTrue(cleared[0]);
        assertEquals(3, asked.size());
        List<org.robolectric.shadows.ShadowLog.LogItem> warnings =
                org.robolectric.shadows.ShadowLog.getLogsForTag("KeepADBReset");
        assertEquals(3, warnings.size());
        assertTrue(warnings.get(0).throwable instanceof SecurityException);
        assertTrue(KeepADBDiagnostics.export(context).contains("revoke_failed"));
    }
}
