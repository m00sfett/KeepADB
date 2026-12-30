package de.hohnepeople.keepadb;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * #1068: the Quick Settings tile of one profile switch ({@link KeepADBProfiles}). Three static
 * subclasses in the manifest are the slots; this class holds the whole behavior.
 *
 * <ul>
 *   <li>Not set up: a tap opens the profile screen instead of acting.</li>
 *   <li>Active: a tap is the explicit off, immediate even on the lock screen (#586: an off only
 *       ever reduces exposure).</li>
 *   <li>Otherwise: a tap activates the profile. On a locked device the tap goes to
 *       {@link KeepADBServiceStartActivity}, which asks for the unlock first (#586, #1108), and the
 *       activation is dropped when a newer explicit decision was made meanwhile (#1022). A profile with a force mode
 *       then opens the force dialog with its warnings; it never starts the mode itself.</li>
 *   <li>A profile with the fixed TCP port (#1068 b) requests it after the switch-on through
 *       {@link KeepADBProfiles#requestFixedPort}. The tile never asks for a confirmation: without a
 *       valid one, or while the port may not open, the profile stays on without it and a toast
 *       says why.</li>
 * </ul>
 */
public abstract class KeepADBProfileTileService extends TileService {

    private static final Object LISTENING_LOCK = new Object();
    private static final List<KeepADBProfileTileService> listening = new ArrayList<>();

    /** The profile slot of this tile, 1..{@link KeepADBProfiles#SLOTS}. */
    abstract int slot();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    public void onStartListening() {
        synchronized (LISTENING_LOCK) {
            if (!listening.contains(this)) listening.add(this);
        }
        updateTile();
    }

    @Override
    public void onStopListening() {
        discard();
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        discard();
        super.onDestroy();
    }

    private void discard() {
        synchronized (LISTENING_LOCK) {
            listening.remove(this);
        }
    }

    @Override
    public void onClick() {
        int slot = slot();
        if (KeepADBProfiles.load(this, slot) == null) {
            KeepADBDiagnostics.event(this, "user_action", KeepADB.SOURCE_PROFILE, "open_setup",
                    "slot=" + slot);
            openProfileScreen(false);
            return;
        }
        if (KeepADBProfiles.isActive(this, slot)) {
            KeepADB.ToggleResult result = KeepADBProfiles.deactivate(this, slot);
            if (!result.isSuccess()) KeepADBToggleGate.showToggleErrorToast(this, result);
            updateTile();
            return;
        }
        long intentGenerationAtTap = KeepADB.explicitIntentGeneration();
        boolean locked = isDeviceLockedForEnable();
        if (locked) {
            KeepADBDiagnostics.event(this, "user_action", KeepADB.SOURCE_PROFILE, "unlock_required",
                    "slot=" + slot);
        }
        // #1099: on Android 14+ the activity activates the profile from the foreground, waiting for
        // the unlock when locked. Activating here would start the watcher from the background, which
        // a Keep-Alive change inside the profile can still trigger after the tap. #1102, #1108:
        // locked, it always goes there, so the activation and the force dialog survive the unlock.
        // unlockAndRun below is only the fallback when the tile is no longer bound.
        if (KeepADBServiceStartActivity.launchProfile(this, slot, intentGenerationAtTap)) {
            updateTile();
            return;
        }
        if (locked) {
            requestUnlockAndRun(() -> activateAfterUnlock(intentGenerationAtTap));
            return;
        }
        activate();
    }

    /** #586: see {@link KeepADBToggleGate#isDeviceLockedForEnable}. */
    boolean isDeviceLockedForEnable() {
        return KeepADBToggleGate.isDeviceLockedForEnable(this);
    }

    /** Seam around {@link #unlockAndRun(Runnable)} so tests can hold the callback back. */
    void requestUnlockAndRun(Runnable afterUnlock) {
        unlockAndRun(afterUnlock);
    }

    /**
     * Runs after a successful unlock. Unlike the main tile it does not re-derive on/off from the
     * state: activating a profile while Wifi-ADB is already on still applies its bundle. A newer
     * explicit decision (another surface, a second tap) wins (#1022).
     */
    private void activateAfterUnlock(long intentGenerationAtTap) {
        if (KeepADBToggleGate.newerIntentSince(this, KeepADB.SOURCE_PROFILE, intentGenerationAtTap)) {
            updateTile();
            return;
        }
        activate();
    }

    private void activate() {
        int slot = slot();
        KeepADBProfiles.Profile profile = KeepADBProfiles.load(this, slot);
        if (profile == null) {
            openProfileScreen(false); // Removed while the unlock prompt was showing.
            return;
        }
        // The bundle and the force confirmation follow only once the write went through, also
        // when it was debounced (#1068 review): a failed or superseded activation changes nothing.
        KeepADBProfiles.activate(this, slot, result -> {
            if (result == KeepADB.ToggleResult.APPLIED) {
                String skipped = KeepADBProfiles.requestFixedPort(this, profile);
                if (skipped != null) showFixedPortSkipped(skipped);
                if (profile.force != null) openProfileScreen(true);
            } else if (result != KeepADB.ToggleResult.SUPERSEDED) {
                KeepADBToggleGate.showToggleErrorToast(this, result);
            }
            updateTile();
        }, true);
        // #1099: still inside the tap, where a collapse to an activity is allowed.
        KeepADBServiceStartActivity.launchFromTile(this);
        updateTile();
    }

    /** Seam for tests: tells why the profile went on without the fixed port. */
    void showFixedPortSkipped(String reason) {
        Toast.makeText(this, fixedPortSkippedText(this, reason), Toast.LENGTH_LONG).show();
    }

    /** The toast text of {@link #showFixedPortSkipped}; shared with the #1099 trampoline. */
    static String fixedPortSkippedText(Context context, String reason) {
        if (KeepADBFixedPort.REASON_IDENTITY.equals(reason)) {
            return context.getString(R.string.profile_fixed_port_identity_toast,
                    context.getString(R.string.fixed_port_activate));
        }
        if (KeepADBFixedPort.REASON_NETWORK.equals(reason)) {
            return context.getString(R.string.profile_fixed_port_network_toast);
        }
        String why;
        if (KeepADBProfiles.REASON_NOT_CONFIRMED.equals(reason)) {
            why = context.getString(R.string.profile_fixed_port_reason_unconfirmed);
        } else if (KeepADBFixedPort.REASON_NOT_ENABLED.equals(reason)) {
            why = context.getString(R.string.profile_fixed_port_reason_off);
        } else {
            why = context.getString(KeepADBFixedPortSection.reasonText(reason));
        }
        return context.getString(R.string.profile_fixed_port_skipped_toast, why);
    }

    /** Opens the profile screen; with {@code confirmForce} it shows the force dialog there. */
    void openProfileScreen(boolean confirmForce) {
        Intent intent = ProfileActivity.intent(this, slot(), confirmForce)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, slot(), intent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            } else {
                startLegacy(intent);
            }
        } catch (RuntimeException notBound) {
            // #1157: a debounced callback or unlockAndRun continuation may run after SystemUI
            // unbound the tile service; log and abort instead of crashing the process.
            KeepADBDiagnostics.event(this, "profile", KeepADB.SOURCE_PROFILE, "open_screen_failed",
                    "slot=" + slot() + " confirmForce=" + confirmForce);
        }
    }

    /** Android 11 to 13 only (guarded by the caller); the PendingIntent form needs API 34. */
    @SuppressWarnings("deprecation")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void startLegacy(Intent intent) {
        startActivityAndCollapse(intent);
    }

    void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        int slot = slot();
        KeepADBProfiles.Profile profile = KeepADBProfiles.load(this, slot);
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb));
        if (profile == null) {
            tile.setLabel(defaultName(this, slot));
            tile.setSubtitle(getString(R.string.profile_tile_set_up));
            tile.setState(Tile.STATE_INACTIVE);
        } else if (!KeepADB.hasPermission(this)) {
            tile.setLabel(profile.label);
            tile.setSubtitle(getString(R.string.tile_state_permission_missing));
            tile.setState(Tile.STATE_UNAVAILABLE);
        } else {
            boolean active = KeepADBProfiles.isActive(this, slot);
            tile.setLabel(profile.label);
            tile.setSubtitle(getString(active ? R.string.menu_item_state_on : R.string.tile_state_off));
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        }
        tile.updateTile();
    }

    /** "Profile 1" etc., the name of a slot that is not set up (also the manifest label). */
    static String defaultName(Context context, int slot) {
        switch (slot) {
            case 2:
                return context.getString(R.string.profile_tile_label_2);
            case 3:
                return context.getString(R.string.profile_tile_label_3);
            case 1:
            default:
                return context.getString(R.string.profile_tile_label_1);
        }
    }

    /** Re-renders every profile tile whose QS tile is valid right now. */
    static void refreshListening() {
        List<KeepADBProfileTileService> tiles;
        synchronized (LISTENING_LOCK) {
            tiles = new ArrayList<>(listening);
        }
        for (KeepADBProfileTileService tile : tiles) {
            try {
                tile.updateTile();
            } catch (RuntimeException ignored) {
                // The system may invalidate a tile while an asynchronous callback is in flight.
            }
        }
    }

    /** The component class of {@code slot}, for the manifest-backed tile requests. */
    static Class<? extends KeepADBProfileTileService> tileClass(int slot) {
        switch (slot) {
            case 2:
                return Slot2.class;
            case 3:
                return Slot3.class;
            case 1:
            default:
                return Slot1.class;
        }
    }

    /** Slot 1. */
    public static class Slot1 extends KeepADBProfileTileService {
        @Override
        int slot() {
            return 1;
        }
    }

    /** Slot 2. */
    public static class Slot2 extends KeepADBProfileTileService {
        @Override
        int slot() {
            return 2;
        }
    }

    /** Slot 3. */
    public static class Slot3 extends KeepADBProfileTileService {
        @Override
        int slot() {
            return 3;
        }
    }
}
