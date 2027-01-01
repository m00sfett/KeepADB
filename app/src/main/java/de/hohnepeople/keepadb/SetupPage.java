package de.hohnepeople.keepadb;

import android.content.Context;

/** #1467: the pages of the setup in their order; a purpose passes only those that apply to it. */
enum SetupPage {
    START, HELP, HELP_COMPUTER, PAIRED, SESSION, DURATION, LEVEL, INTEGRATION, PERMISSIONS, TRUST,
    KEEP_ALIVE_NOTE, PREVIEW, DONE;

    /** Whether the purpose and the answers so far need this page. */
    boolean applies(Context context, SetupDraft draft) {
        boolean recovery = draft.session == SetupGoal.Session.RECOVERY;
        switch (this) {
            case PAIRED:
                return draft.goal.asksPaired;
            case SESSION:
                return draft.goal.asksSession;
            case DURATION:
                return draft.session == SetupGoal.Session.TIMER;
            case LEVEL:
                return recovery;
            case INTEGRATION:
                return draft.goal == SetupGoal.AUTOMATE;
            case PERMISSIONS:
                return !draft.permissions(context).isEmpty();
            case TRUST:
                return recovery && SetupPlan.trustIsOpen(context, draft);
            case KEEP_ALIVE_NOTE:
                return draft.goal == SetupGoal.ONLY && KeepADBPreferences.isKeepAliveEnabled(context)
                        && !Boolean.TRUE.equals(KeepADB.isEnabledOrNull(context, "app"));
            case PREVIEW:
                return draft.goal != SetupGoal.ONLY;
            case DONE:
                return true;
            default:
                return false; // START and the help pages have no purpose yet
        }
    }

    /** Whether "Next" may leave the page: nothing is assumed for a question without an answer. */
    boolean isAnswered(Context context, SetupDraft draft) {
        switch (this) {
            case PAIRED:
                return draft.paired != null;
            case SESSION:
                return draft.session != null;
            case LEVEL:
                return draft.level != null;
            case INTEGRATION:
                return draft.integration != null;
            case TRUST:
                KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(context);
                return !SetupDraft.canConfirmTrust(context, identity) || draft.hasTrustAnswer(identity);
            default:
                return true;
        }
    }

    SetupPage next(Context context, SetupDraft draft) {
        for (int i = ordinal() + 1; i < values().length; i++) {
            if (values()[i].applies(context, draft)) return values()[i];
        }
        return DONE;
    }

    SetupPage previous(Context context, SetupDraft draft) {
        if (this == HELP_COMPUTER) return HELP;
        for (int i = ordinal() - 1; i > HELP_COMPUTER.ordinal(); i--) {
            if (values()[i].applies(context, draft)) return values()[i];
        }
        return START;
    }
}
