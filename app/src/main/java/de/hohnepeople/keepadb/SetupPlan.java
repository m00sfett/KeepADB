package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * #1467: what applying a {@link SetupDraft} changes on this device, and nothing else (E-3, E-7). A
 * stored value that already fits is no change, and a setting the purpose does not name is never
 * touched. Needs no screen: the preview draws {@link #changes}, {@link #apply} writes them.
 */
final class SetupPlan {
    static final String LEVEL = "level";
    static final String TRUST = "trust";
    static final String SHUTDOWN = "untrusted_shutdown";
    static final String TIMER = "timer_length";
    static final String SHORTCUT = "shortcut:";
    static final String KEEP_ALIVE = "keep_alive";
    static final String START = "start";

    /** One proposed change; the user can switch it off in the preview. */
    static final class Change {
        final String id;
        final String title;
        /** What it means, or "". */
        final String detail;
        private final BooleanSupplier write;

        private Change(String id, String title, String detail, BooleanSupplier write) {
            this.id = id;
            this.title = title;
            this.detail = detail;
            this.write = write;
        }
    }

    /** In the order they are written: everything that decides where Keep-Alive acts comes first. */
    final List<Change> changes = new ArrayList<>();
    private final Context context;
    private final SetupDraft draft;
    private final Boolean on;
    private final KeepADBTrustedNetwork.Decision decision;

    SetupPlan(Context context, SetupDraft draft) {
        this.context = context;
        this.draft = draft;
        on = KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_APP);
        decision = KeepADBTrustedNetwork.evaluateCurrent(context);
        if (draft.goal != SetupGoal.ONLY) {
            if (isRecovery()) addRecovery();
            if (draft.session == SetupGoal.Session.TIMER
                    && draft.duration != KeepADBPreferences.getTimerDefaultDuration(context)) {
                add(TIMER, text(R.string.purpose_change_timer, duration()), "", () ->
                        KeepADBPreferences.setTimerDefaultDuration(context, draft.duration));
            }
            addShortcuts();
            addKeepAlive();
        }
        addStart();
    }

    // ---- The changes ------------------------------------------------------------------------------

    private void addRecovery() {
        if (draft.level != null && draft.level != KeepADBTrustedNetwork.getProtectionLevel(context)) {
            boolean balanced = draft.level == KeepADBTrustedNetwork.ProtectionLevel.BALANCED;
            add(LEVEL, text(R.string.networks_level, text(balanced ? R.string.force_level_balanced
                            : R.string.force_level_maximum)),
                    text(balanced ? R.string.purpose_change_protection_balanced
                            : R.string.purpose_change_protection_strict),
                    () -> KeepADBOnboarding.commitProtection(context, draft.level));
        }
        if (Boolean.TRUE.equals(draft.trust) && !isListed(draft.trustBssid)) {
            changes.add(new Change(TRUST, text(R.string.purpose_change_trust,
                    KeepADBNetworkDisplay.quoted(context, draft.trustLabel, draft.trustBssid)),
                    text(R.string.network_decision_text),
                    () -> KeepADBReceiver.allowBssidOnly(
                            context, draft.trustBssid, draft.trustLabel) != null));
        }
        if (draft.goal == SetupGoal.REACHABLE
                && !KeepADBPreferences.isUntrustedShutdownEnabled(context)) {
            add(SHUTDOWN, text(R.string.untrusted_shutdown_title),
                    text(R.string.untrusted_shutdown_hint_short) + " "
                            + text(R.string.purpose_change_shutdown), () -> {
                        KeepADBPreferences.setUntrustedShutdownEnabled(context, true);
                        KeepADBUntrustedShutdown.evaluate(context, "settings_network");
                    });
        }
    }

    private void addShortcuts() {
        HomeShortcuts.additions(context, draft.shortcuts(context)).forEach((shortcut, replaced) ->
                add(SHORTCUT + shortcut.id,
                        text(R.string.purpose_change_shortcut, text(shortcut.titleRes)),
                        replaced == null ? "" : text(
                                R.string.purpose_change_shortcut_replaces, text(replaced.titleRes)),
                        () -> HomeShortcuts.put(context, shortcut, replaced)));
    }

    private void addKeepAlive() {
        boolean keepAlive = KeepADBPreferences.isKeepAliveEnabled(context);
        if (isRecovery() && !keepAlive) {
            add(KEEP_ALIVE, text(R.string.purpose_change_keep_alive_on),
                    text(R.string.purpose_session_recovery_body),
                    () -> KeepADBOnboarding.commitKeepAlive(context, true));
        } else if (draft.session == SetupGoal.Session.MANUAL && keepAlive) {
            add(KEEP_ALIVE, text(R.string.purpose_change_keep_alive_off),
                    text(R.string.purpose_session_manual_body),
                    () -> KeepADBOnboarding.commitKeepAlive(context, false));
        }
    }

    private void addStart() {
        if (draft.session == SetupGoal.Session.NONE || on == null
                || !KeepADB.hasPermission(context)) return;
        boolean timer = draft.session == SetupGoal.Session.TIMER;
        if (on) {
            // A running timer keeps its deadline.
            if (timer && !KeepADBTimer.isActive(context)) {
                changes.add(new Change(START, text(R.string.purpose_change_limit_timer, duration()), "",
                        this::startTimer));
            }
            return;
        }
        if (!KeepADBService.isWifiConnected(context) || isRefused()
                || isRecovery() && !isAllowedAfter(Set.of())) return;
        changes.add(new Change(START, timer ? text(R.string.purpose_change_start_timer, duration())
                : text(R.string.purpose_change_start), "", timer ? this::startTimer
                : () -> Boolean.TRUE.equals(KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_APP))
                        || KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP).isSuccess()));
    }

    private boolean startTimer() {
        KeepADB.ToggleResult result =
                KeepADBTimer.start(context, draft.duration, KeepADB.SOURCE_APP);
        return result != null && result.isSuccess(); // null: its state could not be stored
    }

    // ---- Whether Wifi-ADB starts (E-3) --------------------------------------------------------------

    /** False when the start depends on a change that was switched off. */
    boolean canStart(Set<String> excluded) {
        return has(START) && (on || !isRecovery() || isAllowedAfter(excluded));
    }

    boolean starts(Set<String> excluded) {
        return canStart(excluded) && !excluded.contains(START);
    }

    /** One or two sentences: whether Wifi-ADB starts now, and if not, why. */
    String startNotice(Set<String> excluded) {
        if (Boolean.TRUE.equals(on)) return text(R.string.purpose_start_running);
        if (starts(excluded)) return text(R.string.purpose_start_now);
        if (draft.session == SetupGoal.Session.NONE || canStart(excluded)) {
            return text(R.string.purpose_start_no);
        }
        int reason = !KeepADB.hasPermission(context) ? R.string.purpose_reason_permission
                : !KeepADBService.isWifiConnected(context) ? R.string.overview_reason_no_wifi
                : decision.isBlocked() ? R.string.purpose_reason_blocked
                : decision.isOpenNetwork() ? R.string.overview_reason_open_network
                : decision == KeepADBTrustedNetwork.Decision.IDENTITY_UNAVAILABLE
                        ? R.string.overview_reason_identity : R.string.overview_reason_untrusted;
        String notice = on == null && reason != R.string.purpose_reason_permission
                ? text(R.string.purpose_start_no) : text(R.string.purpose_start_no_reason, text(reason));
        return isRecovery() && keepAliveAfter(excluded) && KeepADB.hasPermission(context)
                ? notice + " " + text(R.string.purpose_start_later) : notice;
    }

    /** E-4: a block or the open-Wi-Fi rule says no; an unknown Wi-Fi does not stop a manual start. */
    private boolean isRefused() {
        return decision.isBlocked() || decision.isOpenNetwork();
    }

    /** Whether the protection lets Keep-Alive act in the current Wi-Fi once the changes are written. */
    private boolean isAllowedAfter(Set<String> excluded) {
        if (decision == KeepADBTrustedNetwork.Decision.FORCE_MODE) return true;
        if (!decision.allowsAutomaticEnable
                && decision != KeepADBTrustedNetwork.Decision.UNKNOWN_NETWORK) return false;
        KeepADBNetworkIdentity current = KeepADBNetworkIdentity.current(context);
        if (isListed(current.bssid) || has(TRUST) && !excluded.contains(TRUST)
                && draft.trustBssid.equalsIgnoreCase(current.bssid)) return true;
        if (!has(LEVEL) || excluded.contains(LEVEL)) return decision.allowsAutomaticEnable;
        String name = current.displaySsid();
        return draft.level == KeepADBTrustedNetwork.ProtectionLevel.BALANCED && name != null
                && KeepADBTrustedNetwork.getEntries(context).stream().anyMatch(entry ->
                        name.equals(entry.ssid())
                                && !KeepADBNetworkBlocklist.isBssidBlocked(context, entry.bssid));
    }

    private boolean keepAliveAfter(Set<String> excluded) {
        return KeepADBPreferences.isKeepAliveEnabled(context)
                != (has(KEEP_ALIVE) && !excluded.contains(KEEP_ALIVE));
    }

    /** E-5: whether the current Wi-Fi still has to be asked about for the chosen level. */
    static boolean trustIsOpen(Context context, SetupDraft draft) {
        KeepADBTrustedNetwork.Decision lists = KeepADBTrustedNetwork.evaluateTrustLists(context);
        return !lists.isBlocked()
                && lists != KeepADBTrustedNetwork.Decision.TRUSTED_ACCESS_POINT
                && lists != KeepADBTrustedNetwork.Decision.SECURITY_MISMATCH
                && !(lists == KeepADBTrustedNetwork.Decision.TRUSTED_NAME
                        && draft.level == KeepADBTrustedNetwork.ProtectionLevel.BALANCED);
    }

    // ---- Applying -----------------------------------------------------------------------------------

    /**
     * Writes every change that is not in {@code excluded}.
     *
     * @return the titles of the changes that failed; the others hold
     */
    List<String> apply(Set<String> excluded) {
        boolean starts = starts(excluded);
        // Keep-Alive follows the last explicit on or off. The answer about the start is recorded
        // before the first write that lets it act, and again after: switching it on records "on".
        boolean acts = Boolean.FALSE.equals(on) && keepAliveAfter(excluded);
        boolean holdOff = acts && has(START) && excluded.contains(START);
        if (holdOff) KeepADB.recordExplicitIntent(context, false);
        else if (acts && isRecovery()) KeepADB.recordExplicitIntent(context, true);
        boolean ownOrder = KeepADBPreferences.getHomeShortcuts(context) != null;
        List<String> failed = new ArrayList<>();
        for (Change change : changes) {
            if (excluded.contains(change.id) || change.id.equals(START) && !starts) continue;
            if (!change.write.getAsBoolean()) failed.add(change.title);
        }
        if (holdOff) KeepADB.recordExplicitIntent(context, false);
        if (!ownOrder && KeepADBPreferences.getHomeShortcuts(context) != null) {
            HomeShortcuts.sort(context, draft.shortcuts(context));
        }
        return failed;
    }

    /** What the preview says, to notice that the device changed while it was open. */
    List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (Change change : changes) lines.add(change.id + "\n" + change.title + "\n" + change.detail);
        lines.add(startNotice(Set.of())); // the exclusions are the user's, not the device's
        lines.addAll(draft.missing(context));
        return lines;
    }

    // ---- Helpers --------------------------------------------------------------------------------------

    boolean has(String id) {
        return changes.stream().anyMatch(change -> change.id.equals(id));
    }

    private boolean isRecovery() {
        return draft.session == SetupGoal.Session.RECOVERY;
    }

    private boolean isListed(String bssid) {
        return KeepADBTrustedNetwork.getEntries(context).stream()
                .anyMatch(entry -> entry.bssid.equalsIgnoreCase(bssid));
    }

    private String duration() {
        return KeepADBTimerText.duration(context, draft.duration);
    }

    private void add(String id, String title, String detail, Runnable write) {
        changes.add(new Change(id, title, detail, () -> {
            write.run();
            return true;
        }));
    }

    private String text(int res, Object... args) {
        return context.getString(res, args);
    }
}
