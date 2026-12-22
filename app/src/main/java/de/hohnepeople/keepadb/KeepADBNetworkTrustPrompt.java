package de.hohnepeople.keepadb;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Asks the user -- once per access point, not once per heartbeat -- whether a newly seen,
 * untrusted Wi-Fi access point should become trusted (#446, #450).
 *
 * <p>Before this, automatic Keep-Alive re-enable on an unlisted network failed silently: the only
 * trace was an {@code outcome=blocked detail=untrusted_network} diagnostics event nobody sees
 * until adb has already stopped working. This class turns that block into a notification with an
 * explicit "allow"/"block" choice, and records the access point in {@link
 * KeepADBBlockedNetworkHistory} so it stays reviewable in Settings afterwards.
 *
 * <p><strong>Never fails open.</strong> Nothing here trusts a network on its own; only the user's
 * explicit tap on the allow action -- or on "Trust" in the decision dialog the notification opens
 * (#766, {@link NetworkDecisionActivity}) -- reaches {@link KeepADBTrustedNetwork#addBssid}, which
 * is the same entry point the manual "add current network" button and the mesh convenience already
 * use. Showing, updating, throttling, tapping, swiping away or cancelling the prompt has no effect
 * on the allowlist and none on the blocklist: only the explicit "block" choices write there.
 *
 * <h2>Throttling</h2>
 * Both block sites in {@link KeepADBService} are reached repeatedly -- the content observer on
 * every {@code adb_wifi_enabled} change and {@code recheckAndEnable()} on every 60s heartbeat --
 * so the raised prompt is remembered per BSSID in {@code keepadb_prefs} and not raised again for
 * the same access point. It is persisted rather than kept in a static so a service restart (boot,
 * process death) does not re-alert for an access point the user already answered.
 *
 * <p>#450: A bounded history of recently prompted BSSIDs is retained (up to {@link
 * #MAX_PROMPTED_BSSIDS}) so roaming/flapping between two untrusted access points does not cause
 * repeated notification alerts on every switch.
 *
 * <p>The suppression deliberately expires after {@link #PROMPT_REPEAT_INTERVAL_MS} (24 hours, #766;
 * it was 6): a permanent "don't ask again" that no user action can clear would be a silently
 * switched-off alarm, and the block it hides is exactly the failure the issue is about. Swiping the
 * notification away or choosing "decide later" therefore decides nothing and only keeps the
 * question quiet until the interval has passed; it never creates a persistent block. Blocks (#760,
 * {@link KeepADBNetworkBlocklist}) are the user's explicit "never" and the opposite case: a
 * blocked network is never asked about at all, see {@link #onBlockedByUntrustedNetwork} and {@link
 * #show}. The block choices of the notification and the dialog ({@link KeepADBNetworkDecision})
 * are what write them.
 *
 * <h2>#460: already active, and an unreadable identity</h2>
 * Two gaps remained after #446/#450. First, {@link KeepADBService} only ever called {@link
 * #onBlockedByUntrustedNetwork} from its "Wireless Debugging is currently off, should it be
 * turned back on" paths -- roaming onto a new, untrusted access point while it was already on
 * raised nothing. {@link KeepADBService}'s network callback now also calls this method while
 * active (see {@code checkNetworkTrustWhileActive()}), reusing the exact same throttled,
 * BSSID-keyed prompt. Second, an unreadable identity ({@link KeepADBNetworkIdentity#isKnown()}
 * false -- under C2 (#606), {@link KeepADBService} unmasks BSSID only once its foreground
 * promotion actually originated from the foreground, so this indicates missing/revoked location
 * permissions, location services turned off, no association, or -- measured for #626/#628/#629 on
 * API 33 and 34+ (see {@code docs/archive/trusted-networks-measurements-2026-09.md}) -- a
 * Keep-Alive service that was started from the background and never received a While-in-Use
 * location grant for its foreground-service record)
 * used to return here silently, leaving the user with no idea why Keep-Alive was blocked. It now
 * raises its own notification instead, throttled the same way under a fixed sentinel key rather
 * than a BSSID, and its content intent points directly at the likely fix.
 */
final class KeepADBNetworkTrustPrompt {
    static final String CHANNEL_ID = "keepadb_network_prompt";
    static final int NOTIFICATION_ID = 3;

    static final String EXTRA_BSSID = "de.hohnepeople.keepadb.extra.PROMPT_BSSID";
    static final String EXTRA_LABEL = "de.hohnepeople.keepadb.extra.PROMPT_LABEL";

    private static final String PREFS_NAME = "keepadb_prefs";
    private static final String KEY_PROMPTED_BSSID = "network_prompt_bssid";
    private static final String KEY_PROMPTED_AT = "network_prompt_at";
    /**
     * #1280: the access point the posted prompt asks about, so trusting another one leaves it.
     * Kept in private storage, not in the notification, which listeners could read in privacy mode.
     */
    private static final String KEY_POSTED_BSSID = "network_prompt_posted_bssid";
    /** #1281: the label of the posted prompt, so a name block can tell whether it covers it. */
    private static final String KEY_POSTED_LABEL = "network_prompt_posted_label";
    static final String KEY_PROMPTED_HISTORY = "network_prompt_history";

    /** Maximum number of recently prompted BSSIDs remembered to prevent flapping (#450). */
    static final int MAX_PROMPTED_BSSIDS = 8;

    /**
     * How long a raised prompt suppresses further prompts for the same access point: 24 hours
     * (#766, decision of #758; it was 6 hours before).
     */
    static final long PROMPT_REPEAT_INTERVAL_MS = 24L * 60L * 60L * 1000L;

    /**
     * #598/#766: action of the content intent that opens {@link NetworkDecisionActivity}, the
     * "Trust this network?" decision for exactly the prompted access point. #766 moved it from
     * {@link SettingsActivity} (where #598/#759 hosted an in-app confirmation) to the activity of
     * its own, with its own action and request code.
     */
    static final String ACTION_DECIDE = "de.hohnepeople.keepadb.action.DECIDE_NETWORK_TRUST";

    private static final int REQUEST_CODE_TRUST = 10;
    // #603: distinct request code for the remaining extras-free getActivity PendingIntent in this
    // class -- PendingIntent#filterEquals ignores extras, so it must not share an identity with
    // another extras-free SettingsActivity PendingIntent, or FLAG_UPDATE_CURRENT would let one
    // silently overwrite the other.
    private static final int REQUEST_CODE_IDENTITY_UNAVAILABLE = 14;
    // #766 (N6): the decision dialog and the block action get request codes of their own. 11
    // (declined), 12 (in-app confirmation, #598/#759) and 13 are retired and must not be reused:
    // a PendingIntent that outlived an update under such a code could otherwise match.
    private static final int REQUEST_CODE_DECISION = 15;
    private static final int REQUEST_CODE_BLOCK = 16;

    /**
     * Throttle key for the identity-unavailable notification (#460). It shares {@link
     * #shouldPrompt}/{@link #markPrompted}'s BSSID-keyed history rather than a real BSSID --
     * there is no access point to remember here, only "we already told the user about this".
     * Not a valid BSSID string, so it can never collide with a real one.
     */
    private static final String IDENTITY_UNAVAILABLE_KEY = "identity_unavailable";

    /**
     * #872: waits between the checks of an unreadable identity before its notification is posted:
     * the first check is the call that found it unreadable, then one after 5 s and one 10 s later.
     * About 15 s in total covers the few seconds of an access-point roam (measured on s20: 3.4 s).
     */
    static final long[] IDENTITY_RECHECK_DELAYS_MS = {5_000L, 10_000L};

    private static volatile KeepADBScheduler recheckScheduler = new KeepADBAndroidScheduler();
    /** The scheduled recheck of a running confirmation, or null; guarded by the class lock. */
    private static Runnable pendingIdentityRecheck;

    static void setSchedulerForTesting(KeepADBScheduler testScheduler) {
        recheckScheduler = testScheduler;
    }

    static synchronized void resetForTesting() {
        if (pendingIdentityRecheck != null) {
            recheckScheduler.removeCallbacks(pendingIdentityRecheck);
            pendingIdentityRecheck = null;
        }
        recheckScheduler = new KeepADBAndroidScheduler();
    }

    private static final class PromptEntry {
        final String bssid;
        final long promptedAt;

        PromptEntry(String bssid, long promptedAt) {
            this.bssid = bssid;
            this.promptedAt = promptedAt;
        }
    }

    private KeepADBNetworkTrustPrompt() {}

    /**
     * Called from every site that blocks automatic re-enable because the current network is not
     * trusted. Records the access point for the Settings transparency list and raises the prompt
     * unless one was already raised for this access point recently.
     *
     * @return true if a notification was actually posted by this call.
     */
    static boolean onBlockedByUntrustedNetwork(Context context) {
        if (context == null) return false;
        Context appContext = context.getApplicationContext();
        // #997: the open-network rule blocks a connection, not an access point. Trusting the
        // network (or fixing location access) cannot lift it, so nothing is asked.
        if (KeepADBTrustedNetwork.evaluateCurrent(appContext).isOpenNetwork()) {
            KeepADBDiagnostics.event(appContext, "network_trust_prompt", "trusted_network",
                    "skipped", "open_network");
            return false;
        }
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(appContext);
        // #760: a blocked network is the user's answer already -- never ask, never record it as
        // "recently prevented". Checked before the unreadable-identity branch because a block on
        // the name also holds when only the SSID could be read.
        if (KeepADBTrustedNetwork.evaluate(appContext, identity).isBlocked()) {
            KeepADBDiagnostics.event(appContext, "network_trust_prompt", "trusted_network",
                    "skipped", "network_blocked");
            return false;
        }
        // An unreadable identity is not actionable as a trust choice: there is no BSSID the user
        // could allow, so the allow/block prompt below would offer a choice that cannot be
        // carried out. #460: that used to be the end of it -- the block stayed silent, and
        // Settings only explained it if the user happened to go looking. Under C2 (#606), normal
        // background keep-alive provides an unmasked identity once its foreground promotion
        // originated from the foreground; reaching this branch indicates missing location
        // permissions, disabled location services, or a still background-originated service
        // record (#629/#630). Raise the distinct
        // identity-unavailable notification instead, which names the problem and links straight
        // to the fix.
        if (!identity.isKnown()) {
            KeepADBDiagnostics.event(appContext, "network_trust_prompt", "trusted_network",
                    "skipped", "identity_unavailable");
            return onIdentityUnavailable(appContext);
        }
        long now = System.currentTimeMillis();
        KeepADBBlockedNetworkHistory.record(appContext, identity, now);

        if (!shouldPrompt(appContext, identity.bssid, now)) {
            KeepADBDiagnostics.event(appContext, "network_trust_prompt", "trusted_network",
                    "throttled", "already_prompted");
            return false;
        }
        String label = labelFor(identity);
        boolean shown = show(appContext, identity.bssid, label);
        if (shown) {
            markPrompted(appContext, identity.bssid, now);
            KeepADBDiagnostics.event(appContext, "network_trust_prompt", "trusted_network",
                    "shown", "bssid=" + identity.bssid);
        }
        return shown;
    }

    /**
     * #460: the non-silent counterpart of the {@code !identity.isKnown()} branch above. Reuses
     * {@link #shouldPrompt}/{@link #markPrompted} under {@link #IDENTITY_UNAVAILABLE_KEY} so the
     * same throttle interval and history mechanism applies -- no separate throttling logic.
     *
     * <p>#872: an access-point roam drops the association for a few seconds while the network
     * callback still reports Wi-Fi, so a single unreadable read is not proof of a lasting problem.
     * This call only starts a confirmation: the identity is checked again after each delay in
     * {@link #IDENTITY_RECHECK_DELAYS_MS}, and the notification is posted only if every check
     * still finds it unreadable. Further calls while a confirmation runs join it.
     *
     * @return always false: a notification is never posted by this call itself.
     */
    private static boolean onIdentityUnavailable(Context context) {
        if (!shouldPrompt(context, IDENTITY_UNAVAILABLE_KEY, System.currentTimeMillis())) {
            KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                    "throttled", "already_notified");
            return false;
        }
        synchronized (KeepADBNetworkTrustPrompt.class) {
            if (pendingIdentityRecheck != null) {
                KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                        "joined", "recheck_pending");
                return false;
            }
            scheduleIdentityRecheck(context, 0);
        }
        return false;
    }

    /** Must be called while holding the class lock. */
    private static void scheduleIdentityRecheck(Context context, int attempt) {
        long delayMs = IDENTITY_RECHECK_DELAYS_MS[attempt];
        Runnable recheck = new Runnable() {
            @Override
            public void run() {
                runIdentityRecheck(context, attempt, this);
            }
        };
        pendingIdentityRecheck = recheck;
        recheckScheduler.postDelayed(recheck, delayMs);
        KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                "recheck_scheduled", "attempt=" + (attempt + 2) + " delayMs=" + delayMs);
    }

    private static void runIdentityRecheck(Context context, int attempt, Runnable self) {
        synchronized (KeepADBNetworkTrustPrompt.class) {
            if (pendingIdentityRecheck != self) return;
            pendingIdentityRecheck = null;
            if (!isIdentityStillUnavailable(context)) {
                KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                        "resolved", "attempt=" + (attempt + 2));
                return;
            }
            if (attempt + 1 < IDENTITY_RECHECK_DELAYS_MS.length) {
                scheduleIdentityRecheck(context, attempt + 1);
                return;
            }
        }
        notifyIdentityUnavailable(context);
    }

    /**
     * The situation the first call reported, re-derived now: Keep-Alive still on, still on Wi-Fi,
     * and the current evaluation still ends at an unreadable identity. Keep-Alive on is the one
     * condition all callers share; the explicit-off intent is deliberately not checked, because
     * the Keep-Alive switch in {@link MainActivity} and the while-active check both report after
     * an explicit off. Anything else (Keep-Alive switched off, Wi-Fi gone, readable identity,
     * force mode, policy changed) ends the confirmation silently, so an irrelevant notification
     * cannot consume the throttle; a readable but untrusted network is left to the next callback
     * or heartbeat, which raises its own prompt.
     */
    private static boolean isIdentityStillUnavailable(Context context) {
        return KeepADBPreferences.isKeepAliveEffective(context)
                && KeepADBService.isWifiConnected(context)
                && KeepADBTrustedNetwork.getBlockReason(context)
                        == KeepADBTrustedNetwork.BlockReason.IDENTITY_UNAVAILABLE;
    }

    private static boolean notifyIdentityUnavailable(Context context) {
        long now = System.currentTimeMillis();
        if (!shouldPrompt(context, IDENTITY_UNAVAILABLE_KEY, now)) {
            KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                    "throttled", "already_notified");
            return false;
        }
        boolean shown = showIdentityUnavailable(context);
        if (shown) {
            markPrompted(context, IDENTITY_UNAVAILABLE_KEY, now);
            KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                    "shown", "reason=identity_unavailable");
        }
        return shown;
    }

    /** Raw SSID or BSSID fallback for trust actions; casing is applied only when rendered. */
    static String labelFor(KeepADBNetworkIdentity identity) {
        String ssid = identity.displaySsid();
        return (ssid == null || ssid.isEmpty()) ? identity.bssid : ssid;
    }

    /**
     * Whether a prompt for {@code bssid} may be raised now: not while the remembered prompt is
     * for the same access point and still within {@link #PROMPT_REPEAT_INTERVAL_MS}. A remembered
     * timestamp in the future (the user moved the clock backwards) is treated as expired rather
     * than as suppressing forever.
     */
    static boolean shouldPrompt(Context context, String bssid, long nowMillis) {
        if (bssid == null || bssid.trim().isEmpty()) return false;
        String cleanBssid = bssid.trim();
        SharedPreferences preferences = prefs(context);
        List<PromptEntry> history = readPromptHistory(preferences);
        for (PromptEntry entry : history) {
            if (entry.bssid.equalsIgnoreCase(cleanBssid)) {
                long elapsed = nowMillis - entry.promptedAt;
                return elapsed < 0 || elapsed >= PROMPT_REPEAT_INTERVAL_MS;
            }
        }
        return true;
    }

    private static void markPrompted(Context context, String bssid, long nowMillis) {
        if (bssid == null || bssid.trim().isEmpty()) return;
        String cleanBssid = bssid.trim();
        SharedPreferences preferences = prefs(context);
        List<PromptEntry> history = readPromptHistory(preferences);
        history.removeIf(entry -> entry.bssid.equalsIgnoreCase(cleanBssid));
        history.add(new PromptEntry(cleanBssid, nowMillis));
        while (history.size() > MAX_PROMPTED_BSSIDS) {
            history.remove(0);
        }
        writePromptHistory(preferences, history);
    }

    private static List<PromptEntry> readPromptHistory(SharedPreferences preferences) {
        List<PromptEntry> result = new ArrayList<>();
        String raw = preferences.getString(KEY_PROMPTED_HISTORY, null);
        if (raw != null && !raw.trim().isEmpty()) {
            for (String token : raw.split(",")) {
                int pipeIndex = token.indexOf('|');
                if (pipeIndex > 0 && pipeIndex < token.length() - 1) {
                    String bssid = token.substring(0, pipeIndex).trim();
                    try {
                        long at = Long.parseLong(token.substring(pipeIndex + 1).trim());
                        if (!bssid.isEmpty()) {
                            result.add(new PromptEntry(bssid, at));
                        }
                    } catch (NumberFormatException ignored) {
                        // ignore malformed timestamp
                    }
                }
            }
            if (!result.isEmpty()) return result;
        }
        // Backward-compatibility fallback to single-key pair
        String legacyBssid = preferences.getString(KEY_PROMPTED_BSSID, null);
        if (legacyBssid != null && !legacyBssid.trim().isEmpty()) {
            long legacyAt = preferences.getLong(KEY_PROMPTED_AT, 0L);
            result.add(new PromptEntry(legacyBssid.trim(), legacyAt));
        }
        return result;
    }

    private static void writePromptHistory(SharedPreferences preferences, List<PromptEntry> entries) {
        SharedPreferences.Editor editor = preferences.edit();
        if (entries == null || entries.isEmpty()) {
            editor.remove(KEY_PROMPTED_HISTORY)
                    .remove(KEY_PROMPTED_BSSID)
                    .remove(KEY_PROMPTED_AT)
                    .apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (PromptEntry entry : entries) {
            if (sb.length() > 0) sb.append(',');
            sb.append(entry.bssid).append('|').append(entry.promptedAt);
        }
        PromptEntry last = entries.get(entries.size() - 1);
        editor.putString(KEY_PROMPTED_HISTORY, sb.toString())
                .putString(KEY_PROMPTED_BSSID, last.bssid)
                .putLong(KEY_PROMPTED_AT, last.promptedAt)
                .apply();
    }

    /** Forgets the remembered prompt history so the next block on any access point prompts again. */
    static void clearPromptState(Context context) {
        prefs(context).edit()
                .remove(KEY_PROMPTED_HISTORY)
                .remove(KEY_PROMPTED_BSSID)
                .remove(KEY_PROMPTED_AT)
                .apply();
    }

    /**
     * #474: forgets the remembered prompt marker for exactly one access point, leaving any other
     * BSSID's history entry untouched. Trusting access point A must not silently erase the
     * anti-spam marker for a *different*, still-untrusted access point B that happens to have a
     * pending or recently-shown prompt at the same time -- the previous behavior ({@link
     * #clearPromptState(Context)}) wiped the whole history on every trust action, so B would fail
     * to be re-prompted after roaming back onto it even though it was never trusted.
     */
    static void clearPromptState(Context context, String bssid) {
        if (bssid == null || bssid.trim().isEmpty()) return;
        String cleanBssid = bssid.trim();
        SharedPreferences preferences = prefs(context);
        List<PromptEntry> history = readPromptHistory(preferences);
        boolean removed = history.removeIf(entry -> entry.bssid.equalsIgnoreCase(cleanBssid));
        if (removed) {
            writePromptHistory(preferences, history);
        }
    }

    /**
     * #904: the notification privacy switch was turned on. A prompt that is already posted with
     * the network name, the BSSID and the Allow/Block buttons would stay that way until it is
     * posted again, so it is cancelled at once. It is not re-posted in the neutral form: the
     * prompt history does not reliably name the access point of the posted notification (a
     * locked-device re-show posts without recording it), and a neutral prompt for the wrong
     * access point would open the wrong decision. Cancelling decides nothing (#766); the question
     * comes back in the neutral form after the repeat interval. A neutral prompt, or another
     * notification under the same id, is left alone.
     */
    static void applyNotificationPrivacy(Context context) {
        NotificationManager manager = context.getApplicationContext()
                .getSystemService(NotificationManager.class);
        if (manager == null) return;
        Notification posted = null;
        for (android.service.notification.StatusBarNotification active
                : manager.getActiveNotifications()) {
            if (active.getId() == NOTIFICATION_ID) posted = active.getNotification();
        }
        // Only the form with details has buttons; the neutral form has nothing to take away.
        if (posted == null || posted.actions == null || posted.actions.length == 0) return;
        cancel(context);
    }

    static void cancel(Context context) {
        NotificationManager manager = context.getApplicationContext()
                .getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }

    /**
     * #1280: cancels the posted prompt only if it asks about {@code bssid}. A prompt for another
     * access point is still an open question and stays. A notification under this id without an
     * access point (identity unavailable, or posted by an older version) is cancelled as before.
     * A stale record of a prompt already swiped away is harmless: cancelling it changes nothing.
     */
    static void cancel(Context context, String bssid) {
        NotificationManager manager = context.getApplicationContext()
                .getSystemService(NotificationManager.class);
        if (manager == null) return;
        String posted = prefs(context).getString(KEY_POSTED_BSSID, null);
        if (posted != null && (bssid == null || !posted.equalsIgnoreCase(bssid.trim()))) return;
        manager.cancel(NOTIFICATION_ID);
    }

    /**
     * #1281: after a block, cancels the posted prompt only if the block now covers its access
     * point or Wi-Fi name. A prompt for a network the block does not cover is still an open
     * question and stays. A notification without a recorded access point or label is cancelled as
     * before. When in doubt it is cancelled: hiding a question is safe, showing one for a blocked
     * network is not.
     */
    static void cancelIfBlocked(Context context) {
        SharedPreferences preferences = prefs(context);
        String posted = preferences.getString(KEY_POSTED_BSSID, null);
        String label = preferences.getString(KEY_POSTED_LABEL, null);
        // A label equal to the BSSID can also be a real Wi-Fi name, which ssidFromLabel drops.
        if (posted != null && label != null && !isBlocked(context, posted, label)
                && !KeepADBNetworkBlocklist.isSsidBlocked(context, label)) {
            return;
        }
        cancel(context);
    }

    private static boolean show(Context context, String bssid, String label) {
        // #760: the one place every prompt is posted through -- including #578's re-show after a
        // locked-device tap -- so a network blocked in the meantime can never be asked about.
        if (isBlocked(context, bssid, label)) {
            KeepADBDiagnostics.event(context, "network_trust_prompt", "trusted_network",
                    "skipped", "network_blocked");
            return false;
        }
        Context localized = KeepADBLocaleHelper.wrapContext(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !hasNotificationPermission(context)) {
            KeepADBDiagnostics.event(context, "network_trust_prompt", "trusted_network", "skipped",
                    "permission_missing");
            return false;
        }
        ensureChannel(localized, manager);
        // #592/#904: network name and BSSID go into the notification unless the notification privacy
        // switch is on.
        // #598/#766: without the opt-in the user could not see which network an action would
        // affect, so that mode has no action buttons at all (F3 of #758): the neutral text points
        // to the app, and tapping the notification opens the decision dialog, which names the
        // network before anything can be trusted or blocked (see decisionIntent).
        boolean details = !KeepADBPreferences.isNotificationPrivacyEnabled(context);
        String displayBssid = bssid.toUpperCase(Locale.ROOT);
        String displayLabel = label != null && label.equalsIgnoreCase(bssid)
                ? displayBssid : label;
        // #860: a trusted access point that failed the security check gets its own explanation.
        boolean security = KeepADBTrustedNetwork.isSecurityMismatchForCurrent(context, bssid);
        String text = details
                ? localized.getString(security ? R.string.network_prompt_security_text
                        : R.string.network_prompt_text, displayLabel, displayBssid)
                : localized.getString(security ? R.string.network_prompt_security_confirm_in_app_text
                        : R.string.network_prompt_confirm_in_app_text);
        // #759/#766: both forms open the decision dialog for exactly this access point. With
        // details on, the user already saw the name in the notification.
        PendingIntent contentIntent = PendingIntent.getActivity(context,
                REQUEST_CODE_DECISION, decisionIntent(context, bssid),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // #578: the lock screen shows this notification (default VISIBILITY_PRIVATE, redacted by
        // the platform unless the user opted into showing private content there -- which the
        // device tested against had). publicVersion carries neither the label nor the BSSID. #592:
        // publicVersion is only used while Android redacts; with sensitive lock-screen content
        // allowed, the private text above is shown, hence the opt-in check there.
        Notification publicVersion = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_keepadb)
                .setContentTitle(localized.getString(security
                        ? R.string.network_prompt_security_title : R.string.network_prompt_title))
                .setContentText(details
                        ? localized.getString(R.string.network_prompt_public_text)
                        : text)
                .setCategory(Notification.CATEGORY_STATUS)
                .build();
        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_keepadb)
                .setContentTitle(localized.getString(security
                        ? R.string.network_prompt_security_title : R.string.network_prompt_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setCategory(Notification.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPublicVersion(publicVersion);
        // #766: no delete intent on purpose -- swiping the notification away decides nothing; the
        // question comes back after PROMPT_REPEAT_INTERVAL_MS. The block action really blocks the
        // access point (it used to only close the notification, N1).
        if (details) {
            builder.addAction(action(context, localized.getString(R.string.network_prompt_allow),
                    KeepADBReceiver.ACTION_TRUST_NETWORK, REQUEST_CODE_TRUST, bssid, label,
                    true));
            builder.addAction(action(context, localized.getString(R.string.network_prompt_block),
                    KeepADBReceiver.ACTION_BLOCK_NETWORK, REQUEST_CODE_BLOCK, bssid, label,
                    false));
        }
        prefs(context).edit().putString(KEY_POSTED_BSSID, bssid.trim())
                .putString(KEY_POSTED_LABEL, label == null ? "" : label).apply();
        KeepADBLockScreen.post(context, manager, NOTIFICATION_ID, builder.build());
        return true;
    }

    /**
     * #598/#766: the content intent of the prompt (both forms). It carries only the BSSID the
     * prompt was raised for -- never a label -- and only as a selector: {@link KeepADBNetworkDecision#resolve}
     * resolves it against the app's own blocked-network record, which supplies the name the dialog
     * shows. {@link NetworkDecisionActivity} is not exported and the PendingIntent is IMMUTABLE, so
     * no other app can start the dialog with a substituted BSSID. The activity does not show over
     * the lock screen, so Android asks for the unlock before it opens (see the manifest contract
     * test), and it re-checks the keyguard itself before it shows a name.
     */
    static Intent decisionIntent(Context context, String bssid) {
        return new Intent(context, NetworkDecisionActivity.class)
                .setAction(ACTION_DECIDE)
                .putExtra(EXTRA_BSSID, bssid)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /**
     * #760: whether the network a prompt is about is blocked. A prompt carries the BSSID and a
     * label that is the SSID or, without one, the BSSID itself.
     */
    private static boolean isBlocked(Context context, String bssid, String label) {
        return KeepADBNetworkBlocklist.isBlocked(context, bssid,
                KeepADBTrustedNetwork.ssidFromLabel(label, bssid));
    }

    /**
     * #578: re-posts the same prompt (in the form the current #592/#598 details setting selects)
     * after {@link
     * KeepADBReceiver#handleTrustNetworkAction} rejects a trust action taken while the device was
     * locked. Deliberately calls {@link #show} directly rather than going through {@link
     * #onBlockedByUntrustedNetwork} -- this is not a new access-point sighting, it is the same
     * still-open question the user tried and failed to answer, so it must not touch {@link
     * #shouldPrompt}/{@link #markPrompted}'s throttle history or wait out {@link
     * #PROMPT_REPEAT_INTERVAL_MS} again.
     *
     * @return true if a notification was actually posted by this call.
     */
    static boolean reshow(Context context, String bssid, String label) {
        return show(context, bssid, label);
    }

    /**
     * #460: no BSSID means no allow/block choice -- this only tells the user what is wrong and
     * gets them to the fix in one tap, via {@link #identityUnavailableFixIntent}.
     */
    private static boolean showIdentityUnavailable(Context context) {
        Context localized = KeepADBLocaleHelper.wrapContext(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !hasNotificationPermission(context)) {
            KeepADBDiagnostics.event(context, "network_trust_prompt", "identity_unavailable",
                    "skipped", "permission_missing");
            return false;
        }
        ensureChannel(localized, manager);
        String text = localized.getString(R.string.network_prompt_identity_unavailable_text);
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_keepadb)
                .setContentTitle(localized.getString(R.string.network_prompt_identity_unavailable_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, REQUEST_CODE_IDENTITY_UNAVAILABLE,
                        identityUnavailableFixIntent(context),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setCategory(Notification.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        prefs(context).edit().remove(KEY_POSTED_BSSID).remove(KEY_POSTED_LABEL).apply();
        KeepADBLockScreen.post(context, manager, NOTIFICATION_ID, notification);
        return true;
    }

    /**
     * #460/#628: sends the user straight at the likely cause instead of just Settings. A missing
     * (or revoked) {@code ACCESS_FINE_LOCATION} grant opens this app's system permission page; a
     * granted permission with location services turned off opens the system location toggle.
     *
     * <p>#628: if permission and location are both fine, the remaining cause is the one measured
     * for #626 (see {@code docs/archive/trusted-networks-measurements-2026-09.md},
     * "Addendum 3"): on API 33 the
     * Keep-Alive service was started from the background (boot, a sticky restart after the
     * service originally started from the background, or a background {@code sync()}) and never
     * received a While-in-Use location grant for its foreground-service record -- Android ties
     * that grant to how the *service record* was created, not to whether the app currently holds
     * the permission. Such a service keeps running -- masked, but otherwise functional -- and no
     * amount of re-checking permission or location fixes it; only promoting the service through a
     * foreground start does, and only {@link MainActivity#onResume()} (it unconditionally calls
     * {@link KeepADBService#sync}) and, since #759 phase 2, the permissions step of the setup
     * assistant ({@link OnboardingPermissionsStep#onResume}, the same call) do that.
     * {@link SettingsActivity} does not call {@code sync()} on resume, so it cannot re-promote the
     * service. So this branch opens the assistant's step instead of falling back to {@link
     * SettingsActivity}, which used to describe the state via {@code
     * settings_trusted_network_status_identity_unavailable} without offering a working fix. (On API 34+ this background-start case still applies: a background
     * start with a location-typed foreground service throws {@code SecurityException}, but since
     * #629 {@link KeepADBService#onStartCommand} catches it and retries with {@code
     * connectedDevice} alone instead of stopping the service, so the masked-but-running state
     * described above is reached there too.)
     *
     * <p>#643: the permanent alternative is the background location grant ({@code
     * ACCESS_BACKGROUND_LOCATION}, "Allow all the time"): with it the identity is readable after a
     * background start too (measurement "Addendum 5", API 30 to 36.1), so this notification only
     * appears without it. The tap target for the "permission and location fine" case is the
     * assistant's permissions step at the background-detection row (#759 phase 2): it re-promotes
     * the service at once and leads to "Allow all the time". The notification text names that
     * option as the lasting fix.
     */
    static Intent identityUnavailableFixIntent(Context context) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + context.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        boolean locationEnabled = true;
        try {
            LocationManager locationManager = context.getSystemService(LocationManager.class);
            locationEnabled = locationManager == null || locationManager.isLocationEnabled();
        } catch (RuntimeException ignored) {
            // Unknown -- don't send the user chasing a toggle that might already be fine.
        }
        if (!locationEnabled) {
            return new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        // #759 phase 2: the assistant's permissions step at the background-detection row. Like
        // MainActivity it re-promotes the service through sync() whenever it resumes (#628), and
        // the row leads to "Allow all the time" instead of a card the user has to find.
        return OnboardingActivity.notificationIntent(context, KeepADBOnboarding.Step.PERMISSIONS,
                KeepADBOnboarding.ITEM_BACKGROUND_LOCATION);
    }

    private static Notification.Action action(Context context, String title, String action,
            int requestCode, String bssid, String label, boolean requiresAuthentication) {
        // The receiver is not exported and the PendingIntent is IMMUTABLE, so the BSSID these
        // extras carry cannot be substituted by another app on its way back to us.
        Intent intent = new Intent(context, KeepADBReceiver.class)
                .setAction(action)
                .putExtra(EXTRA_BSSID, bssid)
                .putExtra(EXTRA_LABEL, label);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Action.Builder builder =
                new Notification.Action.Builder(null, title, pendingIntent);
        if (requiresAuthentication && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // #578: trusting a network can re-enable Wireless Debugging, so the platform should
            // reauthenticate the user before firing this PendingIntent if the notification is
            // reached from a locked screen (setAuthenticationRequired, API 31). This flag is
            // enforced by SystemUI, not by this app, and does not exist below API 31 (minSdk 30)
            // -- KeepADBReceiver#handleTrustNetworkAction re-checks KeyguardManager itself as
            // defense in depth on every version, including this one, since neither this app nor
            // its tests can observe whether the platform actually gated a given OEM's lock screen.
            builder.setAuthenticationRequired(true);
        }
        return builder.build();
    }

    /**
     * Own channel rather than {@link KeepADBNotification#CHANNEL_ID}: that channel is
     * {@code IMPORTANCE_LOW} because it carries the permanent, deliberately silent foreground
     * service notification, and a question the user has to answer before adb works again must be
     * allowed to surface. {@code IMPORTANCE_DEFAULT} also keeps the two independently mutable by
     * the user -- silencing the always-present endpoint notification must not silence this prompt.
     */
    private static void ensureChannel(Context context, NotificationManager manager) {
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.network_prompt_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(context.getString(R.string.network_prompt_channel_desc));
        manager.createNotificationChannel(channel);
    }

    private static boolean hasNotificationPermission(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
