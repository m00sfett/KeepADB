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
    /** One warning to draw. */
    static final class Item {
        final KeepADBWarningState.Card card;
        final int title;
        /** The explanation; null for Force mode, whose card has its own texts and actions. */
        final String text;
        final int action;
        /** Asked when the action is tapped, so it leads where the state then needs it. */
        final Supplier<Intent> target;

        private Item(KeepADBWarningState.Card card, String text, int action, Supplier<Intent> target) {
            this.card = card;
            this.title = title(card);
            this.text = text;
            this.action = action;
            this.target = target;
        }
    }

    private HomeWarningSelection() {}

    /** The visible warnings of {@code snapshot}, in the order of Home (W-1). */
    static List<Item> of(Context context, KeepADBWarningState.Snapshot snapshot) {
        List<Item> items = new ArrayList<>();
        add(items, context, snapshot, KeepADBWarningState.Card.SYSTEM);
        add(items, context, snapshot, KeepADBWarningState.Card.FORCE);
        if (allWifi(snapshot)) add(items, context, snapshot, KeepADBWarningState.Card.LESS_SECURE);
        add(items, context, snapshot, KeepADBWarningState.Card.FIXED_PORT);
        add(items, context, snapshot, KeepADBWarningState.Card.PAUSED);
        if (!allWifi(snapshot)) add(items, context, snapshot, KeepADBWarningState.Card.LESS_SECURE);
        add(items, context, snapshot, KeepADBWarningState.Card.LIMITED);
        return items;
    }

    /** "All Wi-Fi" weighs as much as Force mode and lifts the card that collects it. */
    static boolean allWifi(KeepADBWarningState.Snapshot snapshot) {
        return snapshot.reasons(KeepADBWarningState.Card.LESS_SECURE)
                .contains(KeepADBWarningState.Reason.PROTECTION_ALL_WIFI);
    }

    private static void add(List<Item> items, Context context, KeepADBWarningState.Snapshot snapshot,
            KeepADBWarningState.Card card) {
        if (snapshot.visible.contains(card)) items.add(item(context, snapshot, card));
    }

    private static Item item(Context context, KeepADBWarningState.Snapshot snapshot,
            KeepADBWarningState.Card card) {
        switch (card) {
            case SYSTEM:
                return new Item(card, context.getString(R.string.home_warning_system_text),
                        R.string.home_warning_action_guide, () -> KeepADBHomeWarnings.systemIntent(context));
            case FORCE:
                return new Item(card, null, 0, null);
            case FIXED_PORT:
                return new Item(card, context.getString(R.string.fixed_port_teardown_failed_text,
                        KeepADBFixedPort.activePort(context)), R.string.home_warning_action_review,
                        () -> firstReview(context, snapshot, card));
            case LESS_SECURE:
                return new Item(card, reasonText(context, snapshot, card),
                        R.string.home_warning_action_review, () -> firstReview(context, snapshot, card));
            case PAUSED:
                return new Item(card, context.getString(R.string.home_warning_paused_text),
                        R.string.home_warning_action_fix,
                        () -> KeepADBNetworkTrustPrompt.identityUnavailableFixIntent(context));
            default:
                return new Item(card, reasonText(context, snapshot, card),
                        R.string.home_warning_action_fix, () -> firstReview(context, snapshot, card));
        }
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

    private static Intent firstReview(Context context, KeepADBWarningState.Snapshot snapshot,
            KeepADBWarningState.Card card) {
        return KeepADBWarningState.reviewIntent(context, snapshot.reasons(card).iterator().next());
    }

    private static String reasonText(Context context, KeepADBWarningState.Snapshot snapshot,
            KeepADBWarningState.Card card) {
        List<String> labels = new ArrayList<>();
        if (card == KeepADBWarningState.Card.LIMITED) {
            labels.add(context.getString(R.string.home_warning_limited_text));
        }
        for (KeepADBWarningState.Reason reason : snapshot.reasons(card)) {
            labels.add(context.getString(reason.label));
        }
        return TextUtils.join("\n", labels);
    }
}
