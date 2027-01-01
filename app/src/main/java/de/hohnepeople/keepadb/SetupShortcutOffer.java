package de.hohnepeople.keepadb;

import android.content.Context;

import java.util.List;

/**
 * #1467 (E-1): a computer purpose set up before the first pairing starts with the pairing
 * shortcut. Once the user has opened the connect help, Home offers the shortcuts of the purpose
 * itself, one time. KeepADB cannot see a pairing, so the user says whether it worked.
 */
final class SetupShortcutOffer {
    private static final String READY = ":ready";

    private SetupShortcutOffer() {}

    static void arm(Context context, SetupGoal goal) {
        KeepADBPreferences.setSetupShortcutOffer(context, goal.name());
    }

    static void onConnectHelpShown(Context context) {
        String offer = KeepADBPreferences.getSetupShortcutOffer(context);
        if (offer != null && !offer.endsWith(READY)) {
            KeepADBPreferences.setSetupShortcutOffer(context, offer + READY);
        }
    }

    /** The shortcuts to offer now; empty without an offer or when Home has them already. */
    static List<HomeShortcut> due(Context context) {
        String offer = KeepADBPreferences.getSetupShortcutOffer(context);
        for (SetupGoal goal : SetupGoal.values()) {
            if ((goal.name() + READY).equals(offer)) {
                List<HomeShortcut> wanted = new java.util.ArrayList<>(goal.shortcuts(null));
                wanted.retainAll(HomeShortcuts.offered(context));
                return HomeShortcuts.additions(context, wanted).isEmpty() ? List.of() : wanted;
            }
        }
        return List.of();
    }

    static void accept(Context context) {
        List<HomeShortcut> wanted = due(context);
        boolean ownOrder = KeepADBPreferences.getHomeShortcuts(context) != null;
        HomeShortcuts.additions(context, wanted).forEach(
                (shortcut, replaced) -> HomeShortcuts.put(context, shortcut, replaced));
        if (!ownOrder) HomeShortcuts.sort(context, wanted);
        decline(context);
    }

    static void decline(Context context) {
        KeepADBPreferences.setSetupShortcutOffer(context, null);
    }
}
