package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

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
    private final List<String> missing;
    private final boolean force;
    /** Set by {@link #apply}: whether Keep-Alive may act on its own once it is switched on. */
    private boolean keepAliveMayStart = true;
    /** Set by {@link #apply}: the start was included, but Android or the protection refused it. */
    boolean startFailed;
    /** The selected trust change no longer matches the current association. */
    boolean trustStale;

    SetupPlan(Context context, SetupDraft draft) {
        this.context = context;
        this.draft = draft;
        on = KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_APP);
        decision = KeepADBTrustedNetwork.evaluateCurrent(context);
        missing = List.copyOf(draft.missing(context));
        force = isRecovery() && KeepADBForceMode.isActive(context);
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
            add(TRUST, text(R.string.purpose_change_trust,
                    KeepADBNetworkDisplay.quoted(context, draft.trustLabel, draft.trustBssid)),
                    text(R.string.network_decision_text), () -> { }); // Uses the validated association in apply().
        }
        if (draft.goal == SetupGoal.REACHABLE
                && !KeepADBPreferences.isUntrustedShutdownEnabled(context)) {
            add(SHUTDOWN, text(R.string.untrusted_shutdown_title),
                    text(R.string.untrusted_shutdown_hint_short) + " "
                            + text(R.string.purpose_change_shutdown),
                    () -> KeepADBPreferences.setUntrustedShutdownEnabled(context, true));
        }
    }

    private void addShortcuts() {
        HomeShortcuts.additions(context, draft.shortcuts(context)).forEach((shortcut, replaced) ->
                add(SHORTCUT + shortcut.id,
                        text(R.string.purpose_change_shortcut, text(shortcut.titleRes)),
                        replaced == null ? "" : text(
                                R.string.purpose_change_shortcut_replaces, text(replaced.titleRes)),
                        () -> { })); // written together, see apply()
    }

    /** The shortcuts on Home once the changes are written. */
    List<HomeShortcut> shortcutsAfter(Set<String> excluded) {
        List<HomeShortcut> wanted = draft.shortcuts(context);
        return HomeShortcuts.after(context, wanted, wanted.stream().filter(shortcut ->
                has(SHORTCUT + shortcut.id) && !excluded.contains(SHORTCUT + shortcut.id))
                .collect(Collectors.toList()));
    }

    private void addKeepAlive() {
        boolean keepAlive = KeepADBPreferences.isKeepAliveEnabled(context);
        if (isRecovery() && !keepAlive) {
            add(KEEP_ALIVE, text(R.string.purpose_change_keep_alive_on),
                    text(R.string.purpose_session_recovery_body),
                    () -> KeepADBOnboarding.commitKeepAlive(context, true, keepAliveMayStart));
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
        // Also where only the exclusion of a stricter level allows it; canStart() follows that.
        if (!KeepADBService.isWifiConnected(context) || isRefused(decision)
                || isRecovery() && !isAllowedAfter(Set.of()) && !isAllowedAfter(Set.of(LEVEL))) return;
        changes.add(new Change(START, timer ? text(R.string.purpose_change_start_timer, duration())
                : text(R.string.purpose_change_start), "", timer ? this::startTimer : this::start));
    }

    private boolean start() {
        if (isOn(context)) return true;
        // Like a restart (#1177): a start the protection allowed is no exemption from it.
        KeepADB.ToggleResult result = isRecovery()
                ? KeepADB.setEnabled(context, true, KeepADB.SOURCE_AUTOMATION, this::mayStart)
                : KeepADB.setEnabled(context, true, KeepADB.SOURCE_APP, this::mayStart);
        return result.isSuccess();
    }

    private boolean startTimer() {
        KeepADB.ToggleResult result = KeepADBTimer.start(context, draft.duration, KeepADB.SOURCE_APP,
                Boolean.TRUE.equals(on) ? SetupPlan::isOn : this::mayStart, null);
        return result != null && result.isSuccess(); // null: its state could not be stored
    }

    /** {@link #canStart} against the live Wi-Fi and lists; asked under the lock of the write. */
    private boolean mayStart(Context app) {
        KeepADBTrustedNetwork.Decision now = KeepADBTrustedNetwork.evaluateCurrent(app);
        return KeepADBService.isWifiConnected(app)
                && (isRecovery() ? now.allowsAutomaticEnable : !isRefused(now));
    }

    private static boolean isOn(Context context) {
        return Boolean.TRUE.equals(KeepADB.isEnabledOrNull(context, KeepADB.SOURCE_APP));
    }

    // ---- Whether Wifi-ADB starts (E-3) --------------------------------------------------------------

    /** False when the start depends on a change that was switched off. */
    boolean canStart(Set<String> excluded) {
        return has(START) && (on || !isRecovery() || isAllowedAfter(excluded));
    }

    boolean starts(Set<String> excluded) {
        return canStart(excluded) && !excluded.contains(START);
    }

    /** Whether anything would be written. */
    private boolean writes(Set<String> excluded, boolean canStart) {
        return changes.stream().anyMatch(change -> !excluded.contains(change.id)
                && (!change.id.equals(START) || canStart));
    }

    /** One or two sentences: whether Wifi-ADB starts or stops now, and if not, why. */
    private String startNotice(Set<String> excluded, boolean canStart, boolean starts,
            KeepADBTrustedNetwork.Decision shutdown, boolean writes) {
        if (Boolean.TRUE.equals(on)) {
            if (shutdown == KeepADBTrustedNetwork.Decision.IDENTITY_UNAVAILABLE) {
                return text(R.string.purpose_start_stops_after_check);
            }
            return shutdown == null ? text(R.string.purpose_start_running)
                    : text(R.string.purpose_start_stops, text(reasonOrUntrusted(shutdown)));
        }
        if (starts) return text(R.string.purpose_start_now);
        boolean unexplained = draft.session == SetupGoal.Session.NONE || canStart
                || on == null && KeepADB.hasPermission(context);
        String notice = unexplained ? text(R.string.purpose_start_no)
                : text(R.string.purpose_start_no_reason, text(reasonOrUntrusted(decision)));
        return keepAliveAfter(excluded) && KeepADB.hasPermission(context)
                ? notice + " " + text(staysOff(excluded, writes) ? R.string.purpose_start_waits
                        : R.string.purpose_start_later) : notice;
    }

    /**
     * P-4: Wifi-ADB as it is now, after {@link #apply}, and what is to be said about it. Nothing
     * here is concluded from what was applied.
     *
     * @param startFailed the field of the plan that was applied
     */
    List<String> observed(boolean startFailed) {
        if (Boolean.TRUE.equals(on)) return List.of(text(R.string.home_state_on));
        if (isPending()) return List.of(text(R.string.status_pending));
        if (on == null) return List.of(text(R.string.purpose_done_unreadable));
        List<String> lines = new ArrayList<>(List.of(text(R.string.home_state_off)));
        int reason = draft.session == SetupGoal.Session.NONE || draft.excluded.contains(START)
                ? 0 : reason();
        if (reason != 0) lines.add(text(R.string.purpose_done_no_start, text(reason)));
        else if (startFailed) lines.add(text(R.string.purpose_done_start_failed));
        if (KeepADBPreferences.isKeepAliveEnabled(context) && KeepADB.hasPermission(context)) {
            lines.add(text(KeepADB.wasLastExplicitIntentOff(context) ? R.string.purpose_start_waits
                    : R.string.purpose_start_later));
        }
        return lines;
    }

    /** Whether a switch-on was asked for and Android has not shown its result yet. */
    static boolean isPending() {
        return KeepADB.isManualEnablePending() || KeepADB.isManualOnUnconfirmed();
    }

    /** What keeps Wifi-ADB from starting right now, or 0. */
    private int reason() {
        return reason(decision);
    }

    private int reason(KeepADBTrustedNetwork.Decision decision) {
        return !KeepADB.hasPermission(context) ? R.string.purpose_reason_permission
                : !KeepADBService.isWifiConnected(context) ? R.string.overview_reason_no_wifi
                : decision.isBlocked() ? R.string.purpose_reason_blocked
                : decision.isOpenNetwork() ? R.string.overview_reason_open_network
                : !isRecovery() || decision.allowsAutomaticEnable ? 0
                : decision == KeepADBTrustedNetwork.Decision.IDENTITY_UNAVAILABLE
                        ? R.string.overview_reason_identity : R.string.overview_reason_untrusted;
    }

    /** For a Wi-Fi that is trusted now and not once the changes are written. */
    private int reasonOrUntrusted(KeepADBTrustedNetwork.Decision decision) {
        int reason = reason(decision);
        return reason == 0 ? R.string.overview_reason_untrusted : reason;
    }

    /**
     * Whether the changes let the network protection switch a running Wifi-ADB off right here. A
     * session switched on by hand is exempt while Keep-Alive already watches it; switching
     * Keep-Alive on ends an older exemption ({@link KeepADBUntrustedShutdown#onObservationResumed}).
     */
    private KeepADBTrustedNetwork.Decision shutdownAfter(Set<String> excluded, boolean writes,
            boolean starts) {
        boolean startsTimer = starts && draft.session == SetupGoal.Session.TIMER;
        boolean willObserve = keepAliveAfter(excluded) || startsTimer;
        if (!Boolean.TRUE.equals(on) || !writes || !willObserve
                || !KeepADBService.isWifiConnected(context)) return null;
        // A timer start renews the manual exemption. With a masked BSSID it covers open Wi-Fi only.
        if (startsTimer && KeepADBNetworkIdentity.current(context).isKnown()) return null;
        boolean alreadyObserving = KeepADBPreferences.isKeepAliveEffective(context);
        KeepADBTrustedNetwork.Decision actionable = alreadyObserving
                ? KeepADBUntrustedShutdown.actionableDecision(context, decision) : decision;
        if (startsTimer && actionable.isOpenNetwork()) {
            actionable = KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(context);
        }
        if (actionable == KeepADBTrustedNetwork.Decision.LEGACY_ALL_WIFI
                && has(LEVEL) && !excluded.contains(LEVEL)) {
            actionable = KeepADBTrustedNetwork.evaluateCurrentListsOnly(context);
        }
        boolean covered = actionable.isOpenNetwork()
                || KeepADBPreferences.isUntrustedShutdownEnabled(context)
                || has(SHUTDOWN) && !excluded.contains(SHUTDOWN);
        if (!covered || isAllowedAfter(excluded, actionable)
                || alreadyObserving && KeepADBUntrustedShutdown.isManuallyExempt(context, actionable)) {
            return null;
        }
        return actionable;
    }

    /** Keep-Alive follows the last explicit on or off; leaving the offered start out is an "off". */
    private boolean staysOff(Set<String> excluded, boolean writes) {
        return KeepADB.wasLastExplicitIntentOff(context)
                || writes && has(START) && excluded.contains(START);
    }

    /** E-4: a block or the open-Wi-Fi rule says no; an unknown Wi-Fi does not stop a manual start. */
    private static boolean isRefused(KeepADBTrustedNetwork.Decision decision) {
        return decision.isBlocked() || decision.isOpenNetwork();
    }

    /** Whether the protection lets Keep-Alive act in the current Wi-Fi once the changes are written. */
    private boolean isAllowedAfter(Set<String> excluded) {
        return isAllowedAfter(excluded, decision);
    }

    private boolean isAllowedAfter(Set<String> excluded, KeepADBTrustedNetwork.Decision decision) {
        if (decision == KeepADBTrustedNetwork.Decision.FORCE_MODE) return true;
        if (!decision.allowsAutomaticEnable
                && decision != KeepADBTrustedNetwork.Decision.UNKNOWN_NETWORK) return false;
        KeepADBNetworkIdentity current = KeepADBNetworkIdentity.current(context);
        if (isListed(current.bssid) || has(TRUST) && !excluded.contains(TRUST)
                && matchesTrust(current)) return true;
        if (!has(LEVEL) || excluded.contains(LEVEL)) return decision.allowsAutomaticEnable;
        String name = current.displaySsid();
        return draft.level == KeepADBTrustedNetwork.ProtectionLevel.BALANCED && name != null
                && KeepADBTrustedNetwork.getEntries(context).stream().anyMatch(entry ->
                        name.equals(entry.ssid())
                                && !KeepADBNetworkBlocklist.isBssidBlocked(context, entry.bssid));
    }

    private boolean keepAliveAfter(Set<String> excluded) {
        if (KeepADBTimer.isExpiryPending(context) || KeepADBTimer.isShutdownPending(context)) {
            return false;
        }
        boolean storedAfter = KeepADBPreferences.isKeepAliveEnabled(context)
                != (has(KEEP_ALIVE) && !excluded.contains(KEEP_ALIVE));
        return storedAfter || KeepADBTimer.isActive(context);
    }

    boolean needsTrustConfirmation(Set<String> excluded) {
        return selectsTrust(excluded) && !matchesTrust(KeepADBNetworkIdentity.current(context));
    }

    private boolean selectsTrust(Set<String> excluded) {
        return has(TRUST) && !excluded.contains(TRUST);
    }

    private boolean matchesTrust(KeepADBNetworkIdentity identity) {
        return SetupDraft.canConfirmTrust(context, identity) && draft.hasTrustAnswer(identity);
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
     * Writes every change that is not in {@code excluded}. An "off" the user gave before holds
     * unless a start is included and allowed when it is written.
     *
     * @return the titles of the settings that failed; the others hold. See {@link #startFailed}
     */
    List<String> apply(Set<String> excluded) {
        return apply(excluded, preview(excluded));
    }

    /** Apply the confirmed selection and effects. Live checks can still veto an on or off. */
    List<String> apply(Set<String> excluded, Preview confirmed) {
        List<String> failed = new ArrayList<>();
        if (!confirmed.writes()) return failed;
        KeepADBNetworkIdentity trustIdentity = selectsTrust(excluded)
                ? KeepADBNetworkIdentity.current(context) : null;
        if (trustIdentity != null && !matchesTrust(trustIdentity)) {
            trustStale = true;
            return failed;
        }
        if (!Boolean.TRUE.equals(on) && keepAliveAfter(excluded) && staysOff(excluded, true)) {
            keepAliveMayStart = false;
            KeepADB.recordExplicitIntent(context, false); // before the first write that lets it act
        }
        // The trust grant uses the association just checked, before other writes can change it.
        if (trustIdentity != null
                && KeepADBReceiver.allowSetupAccessPoint(context, trustIdentity, draft.trustLabel) == null) {
            changes.stream().filter(change -> change.id.equals(TRUST)).findFirst()
                    .ifPresent(change -> failed.add(change.title));
        }
        for (Change change : changes) {
            if (change.id.equals(TRUST) || excluded.contains(change.id)
                    || change.id.equals(START) && !confirmed.starts()) continue;
            if (change.write.getAsBoolean()) continue;
            if (change.id.equals(START)) startFailed = true;
            else failed.add(change.title);
        }
        if (confirmed.rows().stream().anyMatch(row -> row.checked() && row.id().startsWith(SHORTCUT))
                && !confirmed.shortcuts().equals(HomeShortcuts.selected(context))) {
            HomeShortcuts.store(context, confirmed.shortcuts());
        }
        if (confirmed.starts()) KeepADBService.sync(context); // the start lifted an "off" Keep-Alive waited on
        if (confirmed.stops()) KeepADBUntrustedShutdown.evaluate(context, "settings_network");
        return failed;
    }

    /** What the preview shows, including the effect of the switches the user actually chose. */
    record Preview(List<Row> rows, boolean canStart, boolean starts, boolean stops, boolean writes,
                   String notice, List<HomeShortcut> shortcuts, List<String> missing, boolean force) {
        record Row(String id, String title, String detail, boolean checked) {}
    }

    Preview preview(Set<String> excluded) {
        List<Preview.Row> rows = changes.stream().map(change -> new Preview.Row(
                change.id, change.title, change.detail, !excluded.contains(change.id)))
                .collect(Collectors.toList());
        List<HomeShortcut> shortcuts = changes.stream().anyMatch(change -> change.id.startsWith(SHORTCUT))
                ? shortcutsAfter(excluded) : List.of();
        boolean canStart = canStart(excluded);
        boolean starts = canStart && !excluded.contains(START);
        boolean writes = writes(excluded, canStart);
        KeepADBTrustedNetwork.Decision shutdown = shutdownAfter(excluded, writes, starts);
        return new Preview(rows, canStart, starts, shutdown != null, writes,
                startNotice(excluded, canStart, starts, shutdown, writes), shortcuts, missing, force);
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
