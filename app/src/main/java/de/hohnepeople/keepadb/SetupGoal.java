package de.hohnepeople.keepadb;

import java.util.List;

/**
 * #1467: what the setup can be for, each purpose described once: its questions, how its session
 * ends by default, which permissions that needs and which shortcuts it suggests for Home. The
 * first screen, the preview and a later change of the purpose all read this list.
 */
enum SetupGoal {
    /** E-4: no purpose, just the switch; it never touches another setting. */
    ONLY(R.string.purpose_only_title, R.string.purpose_only_body, false, Session.MANUAL, false),
    PC(R.string.purpose_goal_pc_title, R.string.purpose_goal_pc_body, true, null, true,
            HomeShortcut.COPY_COMMAND, HomeShortcut.TIMER, HomeShortcut.PROTECTION),
    DEVELOP(R.string.purpose_goal_develop_title, R.string.purpose_goal_develop_body,
            true, Session.MANUAL, true,
            HomeShortcut.COPY_COMMAND, HomeShortcut.PAIR_PC, HomeShortcut.TIMER),
    REACHABLE(R.string.purpose_goal_reachable_title, R.string.purpose_goal_reachable_body,
            false, Session.RECOVERY, false,
            HomeShortcut.COPY_COMMAND, HomeShortcut.PROTECTION, HomeShortcut.DIAGNOSTICS),
    LOCAL_APP(R.string.purpose_goal_local_title, R.string.purpose_goal_local_body,
            false, Session.MANUAL, true,
            HomeShortcut.APP_GUIDE, HomeShortcut.TIMER, HomeShortcut.PROTECTION),
    /** The app integration adds its own shortcut, see {@link #shortcuts}. */
    AUTOMATE(R.string.purpose_goal_automate_title, R.string.purpose_goal_automate_body,
            false, Session.NONE, false,
            HomeShortcut.DIAGNOSTICS, HomeShortcut.PROTECTION);

    /** How a session of Wifi-ADB ends, and the permissions that takes (E-2), in asking order. */
    enum Session {
        MANUAL(KeepADBOnboarding.ITEM_SYSTEM),
        TIMER(KeepADBOnboarding.ITEM_SYSTEM),
        RECOVERY(KeepADBOnboarding.ITEM_SYSTEM, KeepADBOnboarding.ITEM_NOTIFICATIONS,
                KeepADBOnboarding.ITEM_LOCATION, KeepADBOnboarding.ITEM_BACKGROUND_LOCATION,
                KeepADBOnboarding.ITEM_BATTERY, KeepADBOnboarding.ITEM_UNUSED_APP),
        /** Setup starts nothing; what switches Wifi-ADB later still needs the permission. */
        NONE(KeepADBOnboarding.ITEM_SYSTEM, KeepADBOnboarding.ITEM_UNUSED_APP);

        final List<String> permissions;

        Session(String... permissions) {
            this.permissions = List.of(permissions);
        }
    }

    enum Integration { APP, SERVER }

    final int titleRes;
    final int bodyRes;
    /** Asks whether the computer is paired. */
    final boolean asksPaired;
    /** Preselected, or null while the user has to say it. */
    final Session defaultSession;
    final boolean asksSession;
    private final List<HomeShortcut> shortcuts;

    SetupGoal(int titleRes, int bodyRes, boolean asksPaired, Session defaultSession,
              boolean asksSession, HomeShortcut... shortcuts) {
        this.titleRes = titleRes;
        this.bodyRes = bodyRes;
        this.asksPaired = asksPaired;
        this.defaultSession = defaultSession;
        this.asksSession = asksSession;
        this.shortcuts = List.of(shortcuts);
    }

    /** The shortcuts of the purpose itself, without regard to a pending pairing (E-1). */
    List<HomeShortcut> shortcuts(Integration integration) {
        if (this != AUTOMATE) return shortcuts;
        // For a server integration, the webhook already has its own Home row.
        if (integration == Integration.SERVER) return shortcuts;
        return List.of(HomeShortcut.AUTOMATION, shortcuts.get(0), shortcuts.get(1));
    }
}
