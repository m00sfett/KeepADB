package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * #1099: Android 14+ no longer lets a Quick Settings tile start a foreground service from the
 * background, unless KeepADB is exempt from battery optimization. In that case a tap that needs the
 * Keep-Alive watcher collapses the panel into this invisible activity, which syncs the service
 * from the foreground and finishes. Not exported, no UI, not in recents.
 *
 * <p>On a locked device the collapse from an {@code unlockAndRun} continuation is ignored by the
 * system, so the tile starts this activity right away instead. It is not shown over the lock
 * screen: the system asks for the credential first (#586), and only a successful unlock brings it
 * up, where it performs the enable or the profile activation itself. A newer explicit decision
 * since the tap wins (#1022).
 */
public class KeepADBServiceStartActivity extends Activity {

    private static final String EXTRA_ACTION = "de.hohnepeople.keepadb.extra.START_ACTION";
    private static final String EXTRA_SLOT = "de.hohnepeople.keepadb.extra.START_SLOT";
    private static final String EXTRA_GENERATION = "de.hohnepeople.keepadb.extra.START_GENERATION";
    private static final String ACTION_SYNC = "sync";
    private static final String ACTION_ENABLE = "enable";
    private static final String ACTION_PROFILE = "profile";

    /** Long enough for the activity to come up before a refused background start would hint. */
    private static final long HINT_SUPPRESS_MS = 5_000L;

    private boolean handled;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // A recreated instance must never act a second time.
        if (savedInstanceState != null) handled = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (handled) {
            finish();
            return;
        }
        handled = true;
        Intent intent = getIntent();
        String action = intent.getStringExtra(EXTRA_ACTION);
        long generation = intent.getLongExtra(EXTRA_GENERATION, 0L);
        KeepADBDiagnostics.event(this, "service_start", "tile", "trampoline", String.valueOf(action));
        if ((ACTION_ENABLE.equals(action) || ACTION_PROFILE.equals(action))
                && KeepADBToggleGate.isDeviceLockedForEnable(this)) {
            // The system may resume it while the keyguard still settles; ask for the unlock
            // (#586) like the shortcuts do, and act only after it succeeded.
            requestUnlock(() -> act(intent, action, generation), () -> {
                if (KeepADBToggleGate.isDeviceLockedForEnable(this)) {
                    KeepADBDiagnostics.event(this, "user_action", "tile", "skipped",
                            "trampoline unlock_failed");
                    finish();
                    return;
                }
                act(intent, action, generation);
            });
            return;
        }
        act(intent, action, generation);
    }

    private void act(Intent intent, String action, long generation) {
        if (ACTION_ENABLE.equals(action)) {
            if (KeepADBToggleGate.enableStillWanted(this, "tile", generation)) {
                KeepADBDiagnostics.event(this, "user_action", "tile", "enable", "after_unlock");
                KeepADB.ToggleResult result = KeepADB.setEnabled(this, true, "tile");
                if (!result.isSuccess()) KeepADBToggleGate.showToggleErrorToast(this, result);
            }
        } else if (ACTION_PROFILE.equals(action)) {
            if (activateProfile(intent.getIntExtra(EXTRA_SLOT, 0), generation)) return;
        }
        finishWithSync();
    }

    /** Same unlock request as {@link KeepADBTimerShortcutActivity}. */
    private void requestUnlock(Runnable onUnlocked, Runnable onNotUnlocked) {
        KeyguardManager keyguardManager = getSystemService(KeyguardManager.class);
        if (keyguardManager == null) {
            onNotUnlocked.run();
            return;
        }
        keyguardManager.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                onUnlocked.run();
            }

            @Override
            public void onDismissCancelled() {
                onNotUnlocked.run();
            }

            @Override
            public void onDismissError() {
                onNotUnlocked.run();
            }
        });
    }

    private void finishWithSync() {
        KeepADBService.sync(this);
        KeepADBTileService.requestRefresh(this);
        KeepADBProfileTileService.refreshListening();
        finish();
    }

    /** Returns whether it finishes itself later, once the activation settled. */
    private boolean activateProfile(int slot, long generation) {
        if (KeepADBToggleGate.newerIntentSince(this, KeepADB.SOURCE_PROFILE, generation)) {
            return false;
        }
        KeepADBProfiles.Profile profile = KeepADBProfiles.load(this, slot);
        if (profile == null) {
            startActivity(ProfileActivity.intent(this, slot, false));
            return false;
        }
        // Same order as the tile (#1068): bundle and force confirmation only after APPLIED.
        KeepADBProfiles.activate(this, slot, result -> {
            if (result == KeepADB.ToggleResult.APPLIED) {
                String skipped = KeepADBProfiles.requestFixedPort(this, profile);
                if (skipped != null) {
                    Toast.makeText(this, KeepADBProfileTileService.fixedPortSkippedText(this,
                            skipped), Toast.LENGTH_LONG).show();
                }
                if (profile.force != null) startActivity(ProfileActivity.intent(this, slot, true));
            } else if (result != KeepADB.ToggleResult.SUPERSEDED) {
                KeepADBToggleGate.showToggleErrorToast(this, result);
            }
            finishWithSync();
        });
        return true;
    }

    /**
     * Collapses {@code tile} into this activity when the watcher should run but a background start
     * would be refused. Call it from within the tap. Returns whether it did.
     */
    static boolean launchFromTile(TileService tile) {
        if (!backgroundStartRefused(tile) || !KeepADBService.shouldRun(tile)) return false;
        return launch(tile, new Intent().putExtra(EXTRA_ACTION, ACTION_SYNC));
    }

    /** Locked main tile: the enable runs here after the unlock. Returns whether it launched. */
    static boolean launchEnableAfterUnlock(TileService tile, long generation) {
        if (!backgroundStartRefused(tile) || !KeepADBPreferences.isKeepAliveEffective(tile)) {
            return false;
        }
        return launch(tile, new Intent().putExtra(EXTRA_ACTION, ACTION_ENABLE)
                .putExtra(EXTRA_GENERATION, generation));
    }

    /** Locked profile tile: the activation runs here after the unlock. */
    static boolean launchProfileAfterUnlock(TileService tile, int slot, long generation) {
        if (!backgroundStartRefused(tile)) return false;
        return launch(tile, new Intent().putExtra(EXTRA_ACTION, ACTION_PROFILE)
                .putExtra(EXTRA_SLOT, slot).putExtra(EXTRA_GENERATION, generation));
    }

    private static boolean launch(TileService tile, Intent extras) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false;
        Intent intent = new Intent(tile, KeepADBServiceStartActivity.class)
                .putExtras(extras)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            tile.startActivityAndCollapse(PendingIntent.getActivity(tile, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } catch (RuntimeException notBound) {
            // The tile is not bound to SystemUI (any more); the caller goes on as before.
            return false;
        }
        KeepADBService.suppressBackgroundStartHint(HINT_SUPPRESS_MS);
        return true;
    }

    private static boolean backgroundStartRefused(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && !KeepADBBatteryOptimization.isExempt(context)
                && !KeepADBService.isForegroundRunning();
    }
}
