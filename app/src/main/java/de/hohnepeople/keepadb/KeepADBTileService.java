package de.hohnepeople.keepadb;

import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public class KeepADBTileService extends TileService {

    private static final Object LISTENING_INSTANCE_LOCK = new Object();
    private static KeepADBTileService listeningInstance;
    private boolean listening;

    // Issue #267 (3): a brief Quick Settings panel open/close (e.g. an accidental swipe)
    // must not abort a discovery that is still in flight. onStopListening() therefore only
    // *schedules* the cancellation after this grace period; onStartListening() cancels the
    // pending cancellation if the panel is reopened before it fires. onDestroy() always
    // cancels immediately, since the service is actually going away there.
    private static final long STOP_LISTENING_CANCEL_GRACE_MS = 3000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingDiscoveryCancel;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    public void onStartListening() {
        cancelPendingDiscoveryCancel();
        registerListeningInstance(this);
        KeepADBEndpointCoordinator.refreshForTile(this, this);
        updateTile();
    }

    @Override
    public void onStopListening() {
        discardListeningInstance(this);
        schedulePendingDiscoveryCancel();
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        discardListeningInstance(this);
        cancelPendingDiscoveryCancel();
        KeepADBEndpointCoordinator.cancelTileDiscovery(this);
        super.onDestroy();
    }

    @Override
    public void onClick() {
        KeepADB.State state = KeepADB.getState(this);
        // THE ONE DELIBERATE EXCEPTION to the shared click semantics of #318, kept by explicit
        // user decision on issue #318 (comment 5605497911) so the behavior introduced by #267
        // survives. Scope of the exception: this surface, this state, nothing else.
        //
        // Why the tile and not the other two: the tile is the surface a user reaches *while*
        // waiting for an endpoint, and #267 established that a tap there must retry discovery
        // rather than switch Wifi-ADB off. MainActivity's switch and the widget stay on the
        // uniform semantics -- a switch that refuses to switch off would be worse than the
        // inconsistency #318 set out to remove.
        //
        // Note what is *not* special-cased here any more: since #318 split the enum, reaching
        // ENABLED_DISCONNECTED proves adb_wifi_enabled == 1, so refreshForTile() genuinely
        // retriggers discovery instead of being the no-op that #267's follow-up review found.
        // The "Wifi-ADB actually off, Keep-Alive merely waiting" sub-case is now
        // OFF_KEEP_ALIVE_WAITING and is handled by desiredOnForClick() as a plain enable, on
        // all three surfaces alike.
        if (state == KeepADB.State.ENABLED_DISCONNECTED) {
            KeepADBDiagnostics.event(this, "user_action", "tile", "reconnect", "tap");
            KeepADBEndpointCoordinator.refreshForTile(this, this);
            updateTile();
            return;
        }
        // Everything below is the shared definition, identical to MainActivity and the widget.
        boolean want = KeepADB.desiredOnForToggle(state);
        // #586: Quick Settings tiles are reachable from the lock screen, and the platform leaves
        // the lock check to the TileService itself. Enabling wireless debugging lets an already
        // paired host connect, so an enable request on a locked device waits for a successful
        // unlock first (the trampoline below, or unlockAndRun() as its fallback). Disabling stays immediate even when locked (explicit user
        // decision on #586) -- it only ever reduces exposure.
        if (want && isDeviceLockedForEnable()) {
            KeepADBDiagnostics.event(this, "user_action", "tile", "unlock_required",
                    "device_locked");
            long intentGenerationAtTap = KeepADB.explicitIntentGeneration();
            // #1099, #1110: see KeepADBServiceStartActivity; it waits for the unlock itself and
            // outlives this service. unlockAndRun is only the fallback when the tile is not bound.
            if (KeepADBServiceStartActivity.launchEnableAfterUnlock(this, intentGenerationAtTap)) {
                return;
            }
            requestUnlockAndRun(() -> enableAfterUnlock(intentGenerationAtTap));
            return;
        }
        KeepADBDiagnostics.event(this, "user_action", "tile", want ? "enable" : "disable", "tap");
        applyToggle(want);
    }

    /** #586: see {@link KeepADBToggleGate#isDeviceLockedForEnable}; shared with the shortcut. */
    boolean isDeviceLockedForEnable() {
        return KeepADBToggleGate.isDeviceLockedForEnable(this);
    }

    /** Seam around {@link #unlockAndRun(Runnable)} so tests can hold the callback back. */
    void requestUnlockAndRun(Runnable afterUnlock) {
        unlockAndRun(afterUnlock);
    }

    /**
     * #586: runs only after the system reported a successful unlock. The target state is derived
     * again instead of reusing the {@code want} from the tap: Keep-Alive, another surface or a
     * second tile tap may have switched wireless debugging on while the unlock prompt was
     * showing, and this callback must never turn into a disable. It only ever enables, and only
     * while the state still asks for an enable. #1022: and only while no explicit decision was
     * accepted since the tap.
     */
    private void enableAfterUnlock(long intentGenerationAtTap) {
        if (!KeepADBToggleGate.enableStillWanted(this, "tile", intentGenerationAtTap)) {
            updateTile();
            return;
        }
        KeepADBDiagnostics.event(this, "user_action", "tile", "enable", "after_unlock");
        applyToggle(true);
    }

    private void applyToggle(boolean want) {
        KeepADB.ToggleResult result = KeepADB.setEnabled(this, want, "tile");
        if (!result.isSuccess()) {
            KeepADBToggleGate.showToggleErrorToast(this, result);
        }
        if (!want || !KeepADBServiceStartActivity.launchFromTile(this)) {
            KeepADBService.sync(this);
        }
        updateTile();
        KeepADBWidget.refreshAll(this);
        KeepADBEndpointCoordinator.refresh(this);
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        // #1446: without Keep-Alive no service sees an "on" from Android's settings.
        KeepADB.dropSessionEndWhileOn(this);
        // #910: one read-only projection; it also decides what the tile may reveal (#904).
        KeepADBWidgetState projection = KeepADBWidgetState.project(this);
        KeepADB.State state = projection.systemState;
        tile.setLabel(getString(R.string.tile_label));
        switch (state) {
            case PERMISSION_MISSING:
                tile.setState(Tile.STATE_UNAVAILABLE);
                tile.setSubtitle(getString(R.string.tile_state_permission_missing));
                tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb_disconnected));
                break;
            case OFF:
                tile.setState(Tile.STATE_INACTIVE);
                tile.setSubtitle(getString(R.string.tile_state_off));
                tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb));
                break;
            case OFF_KEEP_ALIVE_WAITING:
                // #318: off is off. The tile stays INACTIVE like any other off state; only the
                // subtitle says that Keep-Alive will switch it back on by itself.
                tile.setState(Tile.STATE_INACTIVE);
                tile.setSubtitle(getString(R.string.tile_state_keep_alive_waiting));
                tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb_disconnected));
                break;
            case ENABLED_DISCONNECTED:
                // #318: adb_wifi_enabled is 1 here, so the tile reads ACTIVE. It used to render
                // INACTIVE, which is what made a tap that disables wireless debugging feel wrong.
                tile.setState(Tile.STATE_ACTIVE);
                tile.setSubtitle(getString(isSearchingForEndpoint()
                        ? R.string.tile_state_searching : R.string.tile_state_disconnected));
                tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb_disconnected));
                break;
            case ENABLED_CONNECTED:
                tile.setState(Tile.STATE_ACTIVE);
                tile.setSubtitle(connectedSubtitle(this, projection));
                tile.setIcon(Icon.createWithResource(this, R.drawable.ic_keepadb));
                break;
        }
        // #318: a scheduled but not yet written toggle overrides the subtitle, so the debounce
        // window is visible instead of silently showing the old value.
        if (projection.adb == KeepADBWidgetState.Adb.PENDING) {
            tile.setSubtitle(getString(R.string.state_pending));
        }
        // #1069: the subtitle has room for the short marker only; TalkBack hears the full label.
        tile.setContentDescription(state == KeepADB.State.ENABLED_CONNECTED
                && projection.adb != KeepADBWidgetState.Adb.PENDING
                ? connectedDescription(this, projection) : null);
        tile.updateTile();
    }

    /**
     * The subtitle while connected. #904: with the widget privacy switch on, the projection carries
     * no host and no port and the tile shows the state only (the app switch does not apply here).
     * #965: the narrow subtitle names the port only ("Port 34697"). #1069: the fixed port adds the
     * short marker ("Port 5555 · TCP").
     */
    static String connectedSubtitle(Context context, KeepADBWidgetState projection) {
        String text = projection.endpointHost != null && projection.endpointPort > 0
                ? context.getString(R.string.endpoint_port_only, projection.endpointPort)
                : context.getString(R.string.tile_state_connected);
        return projection.fixedPort.shortLabel(context, text);
    }

    /** #1069: the spoken form; null (the system default) unless the fixed port is active. */
    static String connectedDescription(Context context, KeepADBWidgetState projection) {
        if (!projection.fixedPort.active) return null;
        String subtitle = projection.endpointHost != null && projection.endpointPort > 0
                ? context.getString(R.string.endpoint_port_only, projection.endpointPort)
                : context.getString(R.string.tile_state_connected);
        return context.getString(R.string.tile_label) + ", "
                + projection.fixedPort.label(context, subtitle);
    }

    /**
     * Issue #267 (1): tells the two {@code ENABLED_DISCONNECTED} sub-cases apart -- only one is a
     * genuine dead end:
     * <ul>
     *     <li>Wifi-ADB is on and Wi-Fi is connected, but mDNS discovery has not found an endpoint
     *         yet -- transitional, so it should read as "searching", not "disconnected".</li>
     *     <li>Wifi-ADB is on but there is no Wi-Fi connection at all -- nothing is in flight, so
     *         "disconnected" remains accurate.</li>
     * </ul>
     *
     * <p>#318 moved the third former sub-case (Wifi-ADB off, Keep-Alive waiting) out of
     * {@code ENABLED_DISCONNECTED} into {@code OFF_KEEP_ALIVE_WAITING}, which has its own subtitle.
     * The check below (via {@link KeepADB#isEnabledOrNull}, #582) is kept as a defensive fallback:
     * state and this helper read {@code adb_wifi_enabled} at two different moments, so the setting
     * can flip in between, and "searching" is the better reading of that race than "disconnected".
     */
    private boolean isSearchingForEndpoint() {
        // #582: an unreadable value is treated the same as the "off" branch already was --
        // "searching" is still the better reading of that race (see the javadoc above) than
        // asserting a subtitle that implies a confirmed state we don't actually have.
        Boolean enabledOrNull = KeepADB.isEnabledOrNull(this, "tile");
        if (enabledOrNull == null || !enabledOrNull) {
            return true;
        }
        return KeepADBService.isWifiConnected(this);
    }

    private void schedulePendingDiscoveryCancel() {
        cancelPendingDiscoveryCancel();
        pendingDiscoveryCancel = () -> {
            pendingDiscoveryCancel = null;
            KeepADBEndpointCoordinator.cancelTileDiscovery(this);
        };
        handler.postDelayed(pendingDiscoveryCancel, STOP_LISTENING_CANCEL_GRACE_MS);
    }

    private void cancelPendingDiscoveryCancel() {
        if (pendingDiscoveryCancel != null) {
            handler.removeCallbacks(pendingDiscoveryCancel);
            pendingDiscoveryCancel = null;
        }
    }

    /** Refreshes the only tile instance whose QS tile is valid at this moment, and the profile tiles. */
    static void refreshListeningTile() {
        // #1068: the profile tiles follow the same signals.
        KeepADBProfileTileService.refreshListening();
        synchronized (LISTENING_INSTANCE_LOCK) {
            KeepADBTileService instance = listeningInstance;
            if (instance == null || !instance.listening) return;
            try {
                instance.updateTile();
            } catch (RuntimeException ignored) {
                // The system may invalidate a tile while an asynchronous callback is in flight.
            }
        }
    }

    static void requestRefresh(Context context) {
        if (context == null) return;
        refreshListeningTile();
    }

    private static void registerListeningInstance(KeepADBTileService instance) {
        synchronized (LISTENING_INSTANCE_LOCK) {
            if (listeningInstance != null && listeningInstance != instance) {
                listeningInstance.listening = false;
            }
            listeningInstance = instance;
            instance.listening = true;
        }
    }

    private static void discardListeningInstance(KeepADBTileService instance) {
        synchronized (LISTENING_INSTANCE_LOCK) {
            instance.listening = false;
            if (listeningInstance == instance) {
                listeningInstance = null;
            }
        }
    }
}
