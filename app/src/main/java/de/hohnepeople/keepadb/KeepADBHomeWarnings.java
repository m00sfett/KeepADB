package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;

/**
 * Which warning cards the home screen shows (#764, UX concept #758 section 5.2). The home screen
 * shows the status and only the real problems; every setup card it used to carry now lives in the
 * setup assistant, and each warning here leads to the matching step of it.
 *
 * <p>The cards, by severity (the force card, W2, belongs to {@link KeepADBForceMode} and is drawn
 * by {@link MainActivity} itself):
 * <ul>
 *   <li><b>W1</b> the system permission is missing; it stands above everything and silences W4
 *       and W5, because without it the rest is secondary.</li>
 *   <li><b>W6</b> (#1069) a teardown of the fixed TCP port failed, so the unencrypted port may
 *       still be open; it shows until a teardown succeeds or the phone restarts.</li>
 *   <li><b>W3</b> a setting that reads "less secure" is left as it is (the force mode has its own
 *       card and is not counted here).</li>
 *   <li><b>W4</b> Keep-Alive is on, but the network cannot be read, so nothing switches on by
 *       itself.</li>
 *   <li><b>W5</b> Keep-Alive is on and a permission it needs for reliable work is missing. W4
 *       silences W5.</li>
 * </ul>
 *
 * <p>Pure reads. Display acknowledgments and mutes live in KeepADBWarningState.
 */
final class KeepADBHomeWarnings {
    /** W1: the system permission is missing. */
    final boolean systemPermissionMissing;
    /** W3: how many settings read "less secure" (not counting the force mode); 0 = no card. */
    final int lessSecureCount;
    /** W3: the step of the heaviest marked setting; null when {@link #lessSecureCount} is 0. */
    final KeepADBOnboarding.Step lessSecureStep;
    /** W4: Keep-Alive is paused because the network cannot be read. */
    final boolean keepAlivePaused;
    /** W5: how many permissions Keep-Alive misses; 0 = no card. */
    final int keepAliveLimitedCount;
    /** W5: the item of the permissions step to open first; null when there is no W5. */
    final String keepAliveLimitedItem;

    private KeepADBHomeWarnings(boolean systemPermissionMissing, int lessSecureCount,
            KeepADBOnboarding.Step lessSecureStep, boolean keepAlivePaused,
            int keepAliveLimitedCount, String keepAliveLimitedItem) {
        this.systemPermissionMissing = systemPermissionMissing;
        this.lessSecureCount = lessSecureCount;
        this.lessSecureStep = lessSecureStep;
        this.keepAlivePaused = keepAlivePaused;
        this.keepAliveLimitedCount = keepAliveLimitedCount;
        this.keepAliveLimitedItem = keepAliveLimitedItem;
    }

    boolean showLessSecure() {
        return lessSecureCount > 0;
    }

    boolean showLimited() {
        return keepAliveLimitedCount > 0;
    }

    /** Raw causes, independent of display suppression. Never writes preferences. */
    static java.util.Set<KeepADBWarningState.Reason> reasons(Context context) {
        java.util.Set<KeepADBWarningState.Reason> result = java.util.EnumSet.noneOf(
                KeepADBWarningState.Reason.class);
        // Called under the display-state monitor: do not query the endpoint coordinator here.
        // These are exactly getState's permission/read-failure cases, independent of its endpoint.
        Context app = context.getApplicationContext();
        if (!KeepADB.hasPermission(app) || KeepADB.isEnabledOrNull(app, "get_state") == null) {
            result.add(KeepADBWarningState.Reason.SYSTEM_PERMISSION);
        }
        // #1069: the fixed TCP port may still be open after a failed teardown.
        if (KeepADBFixedPort.isTeardownFailed(app)) {
            result.add(KeepADBWarningState.Reason.FIXED_PORT_TEARDOWN_FAILED);
        }
        for (KeepADBOnboarding.LessSecure reason : KeepADBOnboarding.lessSecure(context)) {
            result.add(KeepADBWarningState.Reason.valueOf(reason.name()));
        }
        // #1120: whoever turned it off; the system value decides, as for Wifi-ADB.
        if (KeepADBPairingTimeout.isOff(app)) {
            result.add(KeepADBWarningState.Reason.PAIRING_TIMEOUT_OFF);
        }
        // #1268: a key with full ADB access to this phone stays until the user deletes it.
        if (KeepADBResetKey.isStored(app)) {
            result.add(KeepADBWarningState.Reason.RESET_KEY_STORED);
        }
        if (KeepADBPreferences.isKeepAliveEnabled(context)) {
            if (KeepADBService.isWifiConnected(context)
                    && KeepADBTrustedNetwork.getBlockReason(context)
                    == KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE) {
                result.add(KeepADBWarningState.Reason.NETWORK_IDENTITY_UNAVAILABLE);
            }
            if (OnboardingPermissions.hasNotificationPermission()
                    && OnboardingPermissions.isNotificationMissing(context)) {
                result.add(KeepADBWarningState.Reason.NOTIFICATIONS_MISSING);
            }
            if (!KeepADBForceMode.isActive(context)
                    && KeepADBBackgroundLocation.isSetupNeeded(context)) {
                result.add(KeepADBWarningState.Reason.BACKGROUND_LOCATION_MISSING);
            }
            if (!KeepADBBatteryOptimization.isExempt(context)) {
                result.add(KeepADBWarningState.Reason.BATTERY_EXEMPTION_MISSING);
            }
        }
        return result;
    }

    /** #1466 (W-5): the live warnings beside the raw causes {@code active}. Never writes. */
    static java.util.Set<KeepADBWarningState.Live> live(Context context,
            java.util.Set<KeepADBWarningState.Reason> active) {
        java.util.Set<KeepADBWarningState.Live> result = java.util.EnumSet.noneOf(
                KeepADBWarningState.Live.class);
        Context app = context.getApplicationContext();
        if (KeepADBFixedPort.isActive(app)
                && !active.contains(KeepADBWarningState.Reason.FIXED_PORT_TEARDOWN_FAILED)) {
            result.add(KeepADBWarningState.Live.FIXED_PORT_ACTIVE);
        }
        // Trust matters while KeepADB may switch on here or Wifi-ADB already is on.
        boolean inUse = KeepADBPreferences.isKeepAliveEnabled(context)
                || Boolean.TRUE.equals(KeepADB.isEnabledOrNull(app, "get_state"));
        if (active.contains(KeepADBWarningState.Reason.SYSTEM_PERMISSION) || !inUse
                || !KeepADBService.isWifiConnected(context)) return result;
        // Without the open-network rule: an open network can be unknown or blocked as well.
        switch (KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(context)) {
            case BLOCKED_ACCESS_POINT:
            case BLOCKED_NAME:
                result.add(KeepADBWarningState.Live.NETWORK_BLOCKED);
                break;
            case UNKNOWN_NETWORK:
            case SECURITY_MISMATCH:
                result.add(KeepADBWarningState.Live.NETWORK_UNKNOWN);
                break;
            default:
                // Trusted, overridden by Force mode, or unreadable, which has its own warning.
                break;
        }
        return result;
    }

    /**
     * #1466: what tells one episode of a live warning from the next without an observation in
     * between. It may name the network, so store it only as a salted hash.
     */
    static String liveEpisode(Context context, KeepADBWarningState.Live warning) {
        if (warning == KeepADBWarningState.Live.FIXED_PORT_ACTIVE) {
            return KeepADBFixedPort.activePort(context) + "/" + KeepADBPreferences.prefs(context)
                    .getInt(KeepADBPreferences.KEY_FIXED_PORT_BOOT, -1);
        }
        // Trust is decided per access point; a network blocked by its name may have no address.
        KeepADBNetworkIdentity network = KeepADBNetworkIdentity.current(context);
        return network.isKnown() ? network.bssid.toLowerCase(java.util.Locale.ROOT)
                : String.valueOf(network.displaySsid());
    }

    /** The warnings that hold right now. */
    static KeepADBHomeWarnings evaluate(Context context) {
        // The same read that disables the main switch, so card and switch can never disagree.
        boolean system = KeepADB.getState(context) == KeepADB.State.PERMISSION_MISSING;

        int lessSecure = 0;
        KeepADBOnboarding.Step lessSecureStep = null;
        for (KeepADBOnboarding.LessSecure value : KeepADBOnboarding.lessSecure(context)) {
            if (value == KeepADBOnboarding.LessSecure.FORCE_MODE) continue;
            lessSecure++;
            if (lessSecureStep == null) lessSecureStep = stepOf(value);
        }

        boolean keepAlive = KeepADBPreferences.isKeepAliveEnabled(context);
        boolean paused = false;
        int limited = 0;
        String limitedItem = null;
        if (keepAlive && !system) {
            paused = KeepADBService.isWifiConnected(context)
                    && KeepADBTrustedNetwork.getBlockReason(context)
                            == KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE;
            if (!paused) {
                if (OnboardingPermissions.hasNotificationPermission()
                        && OnboardingPermissions.isNotificationMissing(context)) {
                    limited++;
                    limitedItem = KeepADBOnboarding.ITEM_NOTIFICATIONS;
                }
                // Without force: the background grant only matters where trust is decided.
                if (!KeepADBForceMode.isActive(context)
                        && KeepADBBackgroundLocation.isSetupNeeded(context)) {
                    limited++;
                    if (limitedItem == null) {
                        limitedItem = KeepADBOnboarding.ITEM_BACKGROUND_LOCATION;
                    }
                }
                if (!KeepADBBatteryOptimization.isExempt(context)) {
                    limited++;
                    if (limitedItem == null) {
                        limitedItem = KeepADBOnboarding.ITEM_BATTERY;
                    }
                }
            }
        }
        return new KeepADBHomeWarnings(system, lessSecure, lessSecureStep, paused, limited,
                limitedItem);
    }

    /** The assistant step that changes a marked setting. */
    private static KeepADBOnboarding.Step stepOf(KeepADBOnboarding.LessSecure value) {
        switch (value) {
            case WEBHOOK_CLEARTEXT:
                return KeepADBOnboarding.Step.WEBHOOK;
            default:
                return KeepADBOnboarding.Step.PROTECTION;
        }
    }

    // ---- Where each card leads ---------------------------------------------------------------

    /** W1: the permissions step, at the row with the command for the computer. */
    static Intent systemIntent(Context context) {
        return OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS)
                .putExtra(OnboardingActivity.EXTRA_FOCUS_ITEM,
                        KeepADBOnboarding.ITEM_SYSTEM);
    }

    /** W3: the step of the marked setting. */
    Intent lessSecureIntent(Context context) {
        return OnboardingActivity.stepIntent(context, lessSecureStep);
    }

    /** W5: the permissions step, at the first missing row. */
    Intent limitedIntent(Context context) {
        return OnboardingActivity.stepIntent(context, KeepADBOnboarding.Step.PERMISSIONS)
                .putExtra(OnboardingActivity.EXTRA_FOCUS_ITEM, keepAliveLimitedItem);
    }
}
