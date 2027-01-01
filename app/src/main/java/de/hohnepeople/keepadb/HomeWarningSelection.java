package de.hohnepeople.keepadb;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * #1466: which warnings Home shows, in which order, with which words and which next action.
 * {@link HomeWarningsController} draws them; whether one is active, hidden or muted is decided by
 * {@link KeepADBWarningState}.
 */
final class HomeWarningSelection {
    /** The rows of Home: one per card of {@link KeepADBWarningState}, by name, and the live ones. */
    enum Row { SYSTEM, FORCE, LESS_SECURE, FIXED_PORT, FIXED_PORT_ACTIVE, NETWORK, PAUSED, LIMITED }

    /** One warning to draw. */
    static final class Item {
        final Row row;
        /** Exactly one of these two is set. */
        final KeepADBWarningState.Card card;
        final KeepADBWarningState.Live live;
        final int title;
        /** The explanation; null for Force mode, whose card has its own texts and actions. */
        final String text;
        final int action;
        /** Asked when the action is tapped, so it leads where the state then needs it. */
        final Supplier<Intent> target;

        private Item(KeepADBWarningState.Card card, String text, int action, Supplier<Intent> target) {
            this(row(card), card, null, title(card), text, action, target);
        }

        private Item(Row row, KeepADBWarningState.Live live, int title, String text, int action,
                Supplier<Intent> target) {
            this(row, null, live, title, text, action, target);
        }

        private Item(Row row, KeepADBWarningState.Card card, KeepADBWarningState.Live live, int title,
                String text, int action, Supplier<Intent> target) {
            this.row = row;
            this.card = card;
            this.live = live;
            this.title = title;
            this.text = text;
            this.action = action;
            this.target = target;
        }
    }

    private final Context context;
    private final KeepADBWarningState.Snapshot snapshot;
    private final List<Item> items = new ArrayList<>();

    private HomeWarningSelection(Context context, KeepADBWarningState.Snapshot snapshot) {
        this.context = context;
        this.snapshot = snapshot;
    }

    /** The visible warnings of {@code snapshot}, in the order of Home (W-1). */
    static List<Item> of(Context context, KeepADBWarningState.Snapshot snapshot) {
        HomeWarningSelection selection = new HomeWarningSelection(context, snapshot);
        selection.choose();
        return selection.items;
    }

    private void choose() {
        addSystem();
        if (shown(KeepADBWarningState.Card.FORCE)) {
            items.add(new Item(KeepADBWarningState.Card.FORCE, null, 0, null));
        }
        if (allWifi(snapshot)) {
            addReasons(KeepADBWarningState.Card.LESS_SECURE, R.string.home_warning_action_review);
        }
        addFixedPort();
        addNetwork();
        if (!allWifi(snapshot)) {
            addReasons(KeepADBWarningState.Card.LESS_SECURE, R.string.home_warning_action_review);
        }
        addReasons(KeepADBWarningState.Card.LIMITED, R.string.home_warning_action_fix);
    }

    private boolean shown(KeepADBWarningState.Card card) {
        return snapshot.visible.contains(card);
    }

    private void addSystem() {
        if (!shown(KeepADBWarningState.Card.SYSTEM)) return;
        items.add(new Item(KeepADBWarningState.Card.SYSTEM,
                context.getString(R.string.home_warning_system_text), R.string.home_warning_action_guide,
                () -> KeepADBHomeWarnings.systemIntent(context)));
    }

    private void addFixedPort() {
        Supplier<Intent> settings = () -> KeepADBWarningState.reviewIntent(context,
                KeepADBWarningState.Reason.FIXED_PORT_TEARDOWN_FAILED);
        if (shown(KeepADBWarningState.Card.FIXED_PORT)) {
            items.add(new Item(KeepADBWarningState.Card.FIXED_PORT,
                    context.getString(R.string.fixed_port_teardown_failed_text,
                            KeepADBFixedPort.activePort(context)),
                    R.string.home_warning_action_review, settings));
        }
        if (snapshot.live.contains(KeepADBWarningState.Live.FIXED_PORT_ACTIVE)) {
            items.add(new Item(Row.FIXED_PORT_ACTIVE, KeepADBWarningState.Live.FIXED_PORT_ACTIVE,
                    R.string.home_warning_fixed_port_active_title,
                    context.getString(R.string.fixed_port_warning),
                    R.string.home_warning_action_review, settings));
        }
    }

    /** The texts never name the network, so there is nothing to mask in privacy mode. */
    private void addNetwork() {
        if (snapshot.live.contains(KeepADBWarningState.Live.NETWORK_BLOCKED)) {
            items.add(new Item(Row.NETWORK, KeepADBWarningState.Live.NETWORK_BLOCKED,
                    R.string.home_warning_network_blocked_title,
                    context.getString(R.string.network_cause_blocked),
                    R.string.home_warning_action_review,
                    () -> ProtectionActivity.intent(context)));
        } else if (snapshot.live.contains(KeepADBWarningState.Live.NETWORK_UNKNOWN)) {
            // A trusted access point whose Wi-Fi security got weaker is no open question of trust.
            boolean weaker = KeepADBTrustedNetwork.evaluateCurrentWithoutOpenRule(context)
                    == KeepADBTrustedNetwork.Decision.SECURITY_MISMATCH;
            items.add(new Item(Row.NETWORK, KeepADBWarningState.Live.NETWORK_UNKNOWN,
                    R.string.home_warning_network_unknown_title,
                    context.getString(weaker ? R.string.network_cause_security_mismatch
                            : R.string.network_decision_text),
                    R.string.networks_recent_decide, this::networkIntent));
        }
        if (shown(KeepADBWarningState.Card.PAUSED)) {
            items.add(new Item(KeepADBWarningState.Card.PAUSED,
                    context.getString(R.string.home_warning_paused_text), R.string.home_warning_action_fix,
                    () -> KeepADBNetworkTrustPrompt.identityUnavailableFixIntent(context)));
        }
    }

    /**
     * The open question about this unknown access point, or the Protection page with the current
     * connection: a question never asked would end in "expired".
     */
    private Intent networkIntent() {
        String bssid = KeepADBNetworkIdentity.current(context).bssid;
        return KeepADBNetworkDecision.resolve(context, bssid).status == KeepADBNetworkDecision.Status.PENDING
                ? KeepADBNetworkTrustPrompt.decisionIntent(context, bssid)
                : ProtectionActivity.intent(context);
    }

    /** A card that collects several reasons: it names each and leads to the first. */
    private void addReasons(KeepADBWarningState.Card card, int action) {
        if (!shown(card)) return;
        List<String> labels = new ArrayList<>();
        if (card == KeepADBWarningState.Card.LIMITED) {
            labels.add(context.getString(R.string.home_warning_limited_text));
        }
        for (KeepADBWarningState.Reason reason : snapshot.reasons(card)) {
            labels.add(context.getString(reason.label));
        }
        items.add(new Item(card, TextUtils.join("\n", labels), action,
                () -> KeepADBWarningState.reviewIntent(context, snapshot.reasons(card).iterator().next())));
    }

    /** "All Wi-Fi" weighs as much as Force mode and lifts the card that collects it. */
    static boolean allWifi(KeepADBWarningState.Snapshot snapshot) {
        return snapshot.reasons(KeepADBWarningState.Card.LESS_SECURE)
                .contains(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI);
    }

    static Row row(KeepADBWarningState.Card card) {
        return Row.valueOf(card.name());
    }

    static int title(KeepADBWarningState.Card card) {
        switch (card) {
            case SYSTEM: return R.string.home_warning_system_title;
            case FORCE: return R.string.force_card_title;
            case FIXED_PORT: return R.string.fixed_port_teardown_failed_title;
            case LESS_SECURE: return R.string.home_warning_less_secure_title;
            case PAUSED: return R.string.home_warning_paused_title;
            default: return R.string.home_warning_limited_title;
        }
    }
}
