package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.KeyguardManager;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * #1099: Android 14+ no longer lets a Quick Settings tile start a foreground service from the
 * background, unless KeepADB is exempt from battery optimization. In that case a tap that needs the
 * Keep-Alive watcher collapses the panel into this invisible activity, which syncs the service
 * from the foreground and finishes. Not exported, no UI, not in recents.
 *
 * <p>On a locked device the collapse from an {@code unlockAndRun} continuation is ignored by the
 * system on Android 14+, and on any version the continuation is lost when SystemUI destroys the
 * tile service while the prompt is up (#1108). A locked profile tile therefore starts this activity
 * right away instead, on every version, and so does a locked enable on the main tile (#1110). It is not shown over the lock
 * screen: the system asks for the credential first (#586), and only a successful unlock brings it
 * up, where it performs the enable or the profile activation itself. A newer explicit decision
 * since the tap wins (#1022).
 *
 * <p>#1101: the state below lives only in this instance. Configuration changes do not recreate it
 * (see the manifest). If the process dies while the prompt is up, the restored activity does not
 * act on an enable or a profile: the in-memory intent generation of #1022 starts over in a new
 * process, so the request carries a per-process token and is skipped as {@code process_restarted}
 * (#1109 review). A cancelled prompt ends the request, nothing acts while the device is locked
 * again, even after an earlier unlock, and only a keyguard answer acts: a request without one
 * expires.
 */
public class KeepADBServiceStartActivity extends Activity {

    private static final String EXTRA_ACTION = "de.hohnepeople.keepadb.extra.START_ACTION";
    private static final String EXTRA_SLOT = "de.hohnepeople.keepadb.extra.START_SLOT";
    private static final String EXTRA_GENERATION = "de.hohnepeople.keepadb.extra.START_GENERATION";
    private static final String EXTRA_PROCESS = "de.hohnepeople.keepadb.extra.START_PROCESS";
    /**
     * #1109 review: the intent generation lives in memory only, so a tap from an earlier process
     * could pass the #1022 check after a restart. Requests carry this token and run only in the
     * process that captured them.
     */
    private static final String PROCESS_TOKEN = java.util.UUID.randomUUID().toString();
    /**
     * #1219: one id per launch. The instance fields below reset when the system recreates this
     * activity while the process (and its token) lives on, so the id is what keeps a request from
     * acting twice: the first instance that acts on it or gives it up claims it for the process.
     */
    private static final String EXTRA_REQUEST = "de.hohnepeople.keepadb.extra.START_REQUEST";
    private static final int MAX_CLAIMED = 32;
    private static final java.util.LinkedHashSet<String> CLAIMED = new java.util.LinkedHashSet<>();
    private static final String ACTION_SYNC = "sync";
    private static final String ACTION_ENABLE = "enable";
    private static final String ACTION_PROFILE = "profile";

    /** Polls the lock state while a keyguard request is pending. */
    private static final long UNLOCK_RECHECK_MS = 1_500L;
    /** How long an unlocked device may go without a keyguard answer before the request expires. */
    static final long UNLOCK_RESULT_GRACE_MS = 5_000L;
    /** Overall limit for a keyguard request, ample for entering a PIN or pattern. */
    static final long UNLOCK_REQUEST_TIMEOUT_MS = 120_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable expireResume = () -> {
        if (!this.done) skip("trampoline resume_timeout");
    };

    /** Set once the action ran or the activity gave up; nothing acts after that. */
    private boolean done;
    /** Set once the keyguard request was made; the activity waits for its callback. */
    private boolean requested;
    private boolean unlockDone;
    private boolean resumed;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        // Never finish here: a pending keyguard callback or an async profile write still needs
        // this activity alive. Every path that sets done finishes the activity itself.
        if (done) return;
        if (isClaimed(getIntent())) {
            // #1219: an earlier instance of this activity already acted on it or gave it up.
            skip("trampoline already_handled");
            return;
        }
        String action = getIntent().getStringExtra(EXTRA_ACTION);
        if (isEnableAction(action)
                && !PROCESS_TOKEN.equals(getIntent().getStringExtra(EXTRA_PROCESS))) {
            skip("trampoline process_restarted");
            return;
        }
        if (!requested && needsUnlock(action)) {
            // Ask for the unlock (#586) like the shortcuts do, and act only after it succeeded. A
            // second resume while the prompt is up must not finish the activity (#1099 review).
            requested = true;
            requestUnlock();
            // If no keyguard answer ever comes, the request must not keep this activity alive.
            handler.postDelayed(this::recheckUnlocked, UNLOCK_RECHECK_MS);
            handler.postDelayed(this::expireWithoutResult, UNLOCK_REQUEST_TIMEOUT_MS);
            return;
        }
        if (requested && !unlockDone) return;
        run();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    private boolean needsUnlock(String action) {
        return isEnableAction(action) && KeepADBToggleGate.isDeviceLockedForEnable(this);
    }

    private static boolean isEnableAction(String action) {
        return ACTION_ENABLE.equals(action) || ACTION_PROFILE.equals(action);
    }

    /**
     * #1109 review: never acts on its own. An unlocked device is no proof that this request was
     * granted: the prompt may have been cancelled and the device unlocked another way, with the
     * cancellation still on its way. Only a keyguard answer acts; without one the request expires.
     */
    private void recheckUnlocked() {
        if (unlockDone || done) return;
        if (KeepADBToggleGate.isDeviceLockedForEnable(this)) {
            handler.postDelayed(this::recheckUnlocked, UNLOCK_RECHECK_MS);
        } else {
            handler.postDelayed(this::expireWithoutResult, UNLOCK_RESULT_GRACE_MS);
        }
    }

    private void expireWithoutResult() {
        if (!unlockDone && !done) skip("trampoline no_unlock_result");
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Keyguard answer: acts only once the activity is resumed, so the start counts as foreground. */
    private void onUnlockResult(boolean succeeded) {
        // #1219: the answer to a destroyed instance's prompt; its recreated successor asked again.
        if (done || isDestroyed()) return;
        unlockDone = true;
        if (!succeeded && KeepADBToggleGate.isDeviceLockedForEnable(this)) {
            skip("trampoline unlock_failed");
            return;
        }
        if (resumed) {
            run();
        } else {
            // #1162: if another screen covers the trampoline after unlock, expire the request
            // instead of running it arbitrarily late when the user returns to the task.
            handler.removeCallbacks(expireResume);
            handler.postDelayed(expireResume, UNLOCK_RESULT_GRACE_MS);
        }
    }

    /** #1109 review: a cancelled prompt ends the request, even if the device is unlocked later. */
    private void onUnlockCancelled() {
        if (!done && !isDestroyed()) skip("trampoline unlock_cancelled");
    }

    private void skip(String detail) {
        KeepADBDiagnostics.event(this, "user_action", "tile", "skipped", detail);
        claim(getIntent());
        done = true;
        finish();
    }

    private void run() {
        if (done) return;
        Intent intent = getIntent();
        if (!claim(intent)) {
            skip("trampoline already_handled");
            return;
        }
        done = true;
        handler.removeCallbacks(expireResume);
        String action = intent.getStringExtra(EXTRA_ACTION);
        long generation = intent.getLongExtra(EXTRA_GENERATION, 0L);
        // #586, #1109 review: an unlock seen earlier does not count if the device locked again.
        if (isEnableAction(action) && KeepADBToggleGate.isDeviceLockedForEnable(this)) {
            skip("trampoline still_locked");
            return;
        }
        KeepADBDiagnostics.event(this, "service_start", "tile", "trampoline", String.valueOf(action));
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
    private void requestUnlock() {
        KeyguardManager keyguardManager = getSystemService(KeyguardManager.class);
        if (keyguardManager == null) {
            onUnlockResult(false);
            return;
        }
        keyguardManager.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                onUnlockResult(true);
            }

            @Override
            public void onDismissCancelled() {
                onUnlockCancelled();
            }

            @Override
            public void onDismissError() {
                // No terminal skip: the system may report an error when the keyguard went away
                // before the request was handled; onUnlockResult checks the lock state.
                onUnlockResult(false);
            }
        });
    }

    private void finishWithSync() {
        // #1105: cancel any refusal hint queued by a debounced toggle before the foreground sync.
        KeepADBService.cancelPendingBackgroundStartHint();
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
                if (profile.force != null && !isFinishing() && !isDestroyed()) {
                    startActivity(ProfileActivity.intent(this, slot, true));
                }
            } else if (result != KeepADB.ToggleResult.SUPERSEDED) {
                KeepADBToggleGate.showToggleErrorToast(this, result);
            }
            finishWithSync();
        }, true);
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

    /**
     * Locked main tile: the enable runs here after the unlock. Returns whether it launched.
     * #1110: every locked enable comes here, on every version, because SystemUI may destroy the
     * tile service while the unlock prompt is up and the unlockAndRun continuation dies with it.
     */
    static boolean launchEnableAfterUnlock(TileService tile, long generation) {
        return launch(tile, new Intent().putExtra(EXTRA_ACTION, ACTION_ENABLE)
                .putExtra(EXTRA_GENERATION, generation));
    }

    /** Profile tile: the activation runs here, after the unlock when the device is locked. */
    static boolean launchProfile(TileService tile, int slot, long generation) {
        // #1102: a locked tap comes here even when a background start would be allowed, because
        // Android 14+ ignores the collapse from an unlockAndRun continuation, which would drop the
        // force dialog after the unlock. #1108: on every version, because SystemUI may unbind and
        // destroy the tile service while the unlock prompt is up (it binds only a few tiles at a
        // time), and the unlockAndRun continuation dies with that instance.
        if (!backgroundStartRefused(tile) && !KeepADBToggleGate.isDeviceLockedForEnable(tile)) {
            return false;
        }
        return launch(tile, new Intent().putExtra(EXTRA_ACTION, ACTION_PROFILE)
                .putExtra(EXTRA_SLOT, slot).putExtra(EXTRA_GENERATION, generation));
    }

    /** #1219: false when another instance claimed this request already. */
    private static boolean claim(Intent intent) {
        String id = intent.getStringExtra(EXTRA_REQUEST);
        if (id == null) return true;
        synchronized (CLAIMED) {
            if (!CLAIMED.add(id)) return false;
            if (CLAIMED.size() > MAX_CLAIMED) {
                CLAIMED.remove(CLAIMED.iterator().next());
            }
            return true;
        }
    }

    private static boolean isClaimed(Intent intent) {
        String id = intent.getStringExtra(EXTRA_REQUEST);
        if (id == null) return false;
        synchronized (CLAIMED) {
            return CLAIMED.contains(id);
        }
    }

    private static boolean launch(TileService tile, Intent extras) {
        // A distinct action per request keeps a pending PendingIntent of another tile or slot from
        // being updated by this one (PendingIntent identity ignores extras).
        Intent intent = new Intent(tile, KeepADBServiceStartActivity.class)
                .setAction("de.hohnepeople.keepadb.START_" + extras.getStringExtra(EXTRA_ACTION)
                        + "_" + extras.getIntExtra(EXTRA_SLOT, 0))
                .putExtras(extras)
                .putExtra(EXTRA_PROCESS, PROCESS_TOKEN)
                .putExtra(EXTRA_REQUEST, java.util.UUID.randomUUID().toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                tile.startActivityAndCollapse(PendingIntent.getActivity(tile, 0, intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startLegacy(tile, intent);
            }
        } catch (RuntimeException notBound) {
            // The tile is not bound to SystemUI (any more); the caller goes on as before.
            return false;
        }
        KeepADBService.cancelPendingBackgroundStartHint();
        return true;
    }

    /** Android 11 to 13 only (guarded by the caller); the PendingIntent form needs API 34. */
    @SuppressWarnings("deprecation")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private static void startLegacy(TileService tile, Intent intent) {
        tile.startActivityAndCollapse(intent);
    }

    private static boolean backgroundStartRefused(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && !KeepADBBatteryOptimization.isExempt(context)
                && !KeepADBService.isForegroundRunning();
    }
}
