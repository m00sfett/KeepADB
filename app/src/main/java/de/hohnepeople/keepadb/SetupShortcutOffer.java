package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * #1467 (E-1): a computer purpose set up before the first pairing starts with the pairing
 * shortcut. Once the user says that the computer is paired, Home offers the shortcuts of the
 * purpose itself, one time in all. KeepADB cannot see a pairing and never concludes one.
 */
final class SetupShortcutOffer {
    private static final String READY = ":ready";
    /** Answered, or not needed: a later setup does not bring the offer back. */
    private static final String DONE = "done";

    private SetupShortcutOffer() {}

    /** A setup was applied; an offer that waits for another purpose is out of date. */
    static void onApplied(Context context, SetupDraft draft) {
        String offer = stored(context);
        if (draft.goal == SetupGoal.ONLY || DONE.equals(offer)) return;
        if (!draft.goal.asksPaired) {
            store(context, null);
        } else if (draft.paired == SetupDraft.Paired.YES) {
            // The preview itself proposed the shortcuts of the purpose.
            store(context, DONE);
        } else if (!(draft.goal.name() + READY).equals(offer)) {
            store(context, draft.goal.name());
        }
    }

    /** The first pairing is known and the user has already been offered the purpose shortcuts. */
    static boolean pairingOfferResolved(Context context) {
        return DONE.equals(stored(context));
    }

    /** Whether the user can still say that the computer is paired. */
    static boolean awaitsPairing(Context context) {
        return goal(stored(context)) != null;
    }

    /** The user says so. */
    static void confirmPaired(Context context) {
        if (awaitsPairing(context)) store(context, stored(context) + READY);
    }

    /** The shortcuts to offer now; empty without an offer. One that Home already meets is over. */
    static List<HomeShortcut> due(Context context) {
        String offer = stored(context);
        SetupGoal goal = offer == null || !offer.endsWith(READY) ? null
                : goal(offer.substring(0, offer.length() - READY.length()));
        if (goal == null) return List.of();
        List<HomeShortcut> wanted = new ArrayList<>(goal.shortcuts(null));
        wanted.retainAll(HomeShortcuts.offered(context));
        if (!HomeShortcuts.additions(context, wanted).isEmpty()) return wanted;
        finish(context);
        return List.of();
    }

    /** Home with the offered shortcuts. */
    static List<HomeShortcut> after(Context context) {
        List<HomeShortcut> wanted = due(context);
        return HomeShortcuts.after(context, wanted, wanted);
    }

    static void accept(Context context) {
        HomeShortcuts.store(context, after(context));
        finish(context);
    }

    /** Accepted or declined: never again. */
    static void finish(Context context) {
        store(context, DONE);
    }

    private static SetupGoal goal(String name) {
        for (SetupGoal goal : SetupGoal.values()) {
            if (goal.asksPaired && goal.name().equals(name)) return goal;
        }
        return null;
    }

    private static String stored(Context context) {
        return KeepADBPreferences.getSetupShortcutOffer(context);
    }

    private static void store(Context context, String offer) {
        KeepADBPreferences.setSetupShortcutOffer(context, offer);
    }
}
