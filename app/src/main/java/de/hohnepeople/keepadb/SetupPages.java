package de.hohnepeople.keepadb;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

import de.hohnepeople.keepadb.ui.KeepADBSwitchRow;
import de.hohnepeople.keepadb.ui.KeepADBTabs;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;

/**
 * #1467: what the pages of the setup show. An answer goes into the draft and nowhere else; only
 * {@link OnboardingActivity} moves between pages and applies. The permissions page is the existing
 * {@link OnboardingPermissionsStep}. Rows and choices carry their value as the view's tag.
 */
final class SetupPages {
    interface Host {
        void choose(SetupGoal goal);

        void open(SetupPage page);

        /** An answer changed: store it and let "Next" follow. */
        void answered();

        /** The page shows something else now, without an answer. */
        void redraw();

        void showConnectHelp();
    }

    private final Activity activity;
    private final Host host;

    SetupPages(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    static int titleOf(SetupPage page) {
        switch (page) {
            case HELP: return R.string.purpose_help_question;
            case HELP_COMPUTER: return R.string.purpose_help_computer_question;
            case PAIRED: return R.string.purpose_paired_title;
            case SESSION: return R.string.purpose_session_title;
            case DURATION: return R.string.timer_dialog_title_start;
            case LEVEL: return R.string.onboarding_protection_title;
            case INTEGRATION: return R.string.purpose_integration_title;
            case PERMISSIONS: return R.string.onboarding_permissions_title;
            case TRUST: return R.string.network_decision_title;
            case KEEP_ALIVE_NOTE: return R.string.purpose_keep_alive_note_title;
            case PREVIEW: return R.string.purpose_preview_title;
            case DONE: return R.string.onboarding_summary_title;
            default: return R.string.purpose_title;
        }
    }

    /** The line below the title, or 0. */
    static int questionOf(SetupPage page) {
        switch (page) {
            case START: return R.string.purpose_intro;
            case PAIRED: return R.string.purpose_paired_body;
            case LEVEL: return R.string.onboarding_protection_question;
            case PERMISSIONS: return R.string.onboarding_permissions_question;
            case TRUST: return R.string.network_decision_text;
            case KEEP_ALIVE_NOTE: return R.string.purpose_keep_alive_note_body;
            default: return 0;
        }
    }

    // ---- Choosing the purpose -----------------------------------------------------------------------

    void addStart(ViewGroup content, Runnable startImport) {
        ViewGroup actions = content;
        ViewGroup goals = content;
        if (AdaptiveWidth.twoColumns(activity)) {
            LinearLayout columns = new LinearLayout(activity);
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setBaselineAligned(false);
            LinearLayout left = new LinearLayout(activity);
            left.setOrientation(LinearLayout.VERTICAL);
            LinearLayout right = new LinearLayout(activity);
            right.setOrientation(LinearLayout.VERTICAL);
            columns.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            second.setMarginStart(KeepADBUiKit.dp(activity, 16));
            columns.addView(right, second);
            content.addView(columns);
            actions = left;
            goals = right;
        }
        View only = goal(actions, SetupGoal.ONLY);
        KeepADBTouchGuard.guard(only); // may switch Wifi-ADB on
        row(actions, SetupPage.HELP, R.string.purpose_help_title, R.string.purpose_help_body,
                () -> host.open(SetupPage.HELP));
        row(actions, "restore", R.string.purpose_restore_title, R.string.onboarding_import_hint, startImport)
                .setId(R.id.onboarding_import_settings);
        List<SetupGoal> purposes = TelevisionUi.isTelevision(activity)
                ? List.of(SetupGoal.REACHABLE, SetupGoal.AUTOMATE, SetupGoal.LOCAL_APP,
                        SetupGoal.PC, SetupGoal.DEVELOP)
                : List.of(SetupGoal.PC, SetupGoal.DEVELOP, SetupGoal.REACHABLE,
                        SetupGoal.LOCAL_APP, SetupGoal.AUTOMATE);
        for (SetupGoal purpose : purposes) goal(goals, purpose);
    }

    void addHelp(ViewGroup content) {
        row(content, SetupPage.HELP_COMPUTER, R.string.purpose_help_computer_title,
                R.string.purpose_help_computer_body, () -> host.open(SetupPage.HELP_COMPUTER));
        goal(content, SetupGoal.LOCAL_APP);
        goal(content, SetupGoal.AUTOMATE);
    }

    void addHelpComputer(ViewGroup content) {
        goal(content, SetupGoal.PC);
        goal(content, SetupGoal.DEVELOP);
        goal(content, SetupGoal.REACHABLE);
    }

    private View goal(ViewGroup content, SetupGoal goal) {
        return row(content, goal, goal.titleRes, goal.bodyRes, () -> host.choose(goal));
    }

    private View row(ViewGroup content, Object tag, int titleRes, int bodyRes, Runnable onTap) {
        View row = OnboardingRows.tapRow(activity, text(titleRes), text(bodyRes), onTap);
        row.setTag(tag);
        content.addView(row);
        return row;
    }

    // ---- Questions ------------------------------------------------------------------------------------

    void addPaired(ViewGroup content, SetupDraft draft) {
        Choices<SetupDraft.Paired> choices = new Choices<>(content, answer -> draft.paired = answer);
        choices.add(SetupDraft.Paired.YES, R.string.purpose_paired_yes, 0);
        choices.add(SetupDraft.Paired.NO, R.string.purpose_paired_no, 0);
        choices.add(SetupDraft.Paired.UNSURE, R.string.purpose_paired_unsure, 0);
        choices.select(draft.paired);
    }

    void addSession(ViewGroup content, SetupDraft draft) {
        Choices<SetupGoal.Session> choices = new Choices<>(content, answer -> draft.session = answer);
        choices.add(SetupGoal.Session.MANUAL, R.string.purpose_session_manual_title,
                R.string.purpose_session_manual_body);
        choices.add(SetupGoal.Session.TIMER, R.string.purpose_session_timer_title,
                R.string.purpose_session_timer_body);
        choices.add(SetupGoal.Session.RECOVERY, R.string.purpose_session_recovery_title,
                R.string.purpose_session_recovery_body);
        choices.select(draft.session);
    }

    void addDuration(ViewGroup content, SetupDraft draft) {
        Choices<KeepADBTimer.Duration> choices = new Choices<>(content, answer -> draft.duration = answer);
        for (KeepADBTimer.Duration duration : KeepADBTimer.Duration.values()) {
            choices.add(duration, KeepADBTimerText.duration(activity, duration), "");
        }
        choices.select(draft.duration);
    }

    void addLevel(ViewGroup content, SetupDraft draft) {
        Choices<KeepADBTrustedNetwork.ProtectionLevel> choices =
                new Choices<>(content, answer -> draft.level = answer);
        choices.add(KeepADBTrustedNetwork.ProtectionLevel.MAXIMUM_SECURITY,
                R.string.force_level_maximum, R.string.onboarding_protection_max_body);
        choices.add(KeepADBTrustedNetwork.ProtectionLevel.BALANCED,
                R.string.force_level_balanced, R.string.onboarding_protection_balanced_body);
        choices.select(draft.level);
    }

    void addIntegration(ViewGroup content, SetupDraft draft) {
        Choices<SetupGoal.Integration> choices =
                new Choices<>(content, answer -> draft.integration = answer);
        choices.add(SetupGoal.Integration.APP, R.string.purpose_integration_app_title,
                R.string.purpose_integration_app_body);
        choices.add(SetupGoal.Integration.SERVER, R.string.purpose_integration_server_title,
                R.string.purpose_integration_server_body);
        choices.select(draft.integration);
    }

    /** E-5: nothing is preselected, and only the access point named here can be trusted. */
    void addTrust(ViewGroup content, SetupDraft draft) {
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(activity);
        if (!identity.isKnown()) {
            content.addView(OnboardingActionSteps.body(activity, text(R.string.purpose_trust_unreadable)));
            return;
        }
        android.content.Context scoped =
                KeepADBPrivacy.scoped(activity, KeepADBPrivacy.SCOPE_ASSISTANT);
        String label = KeepADBNetworkTrustPrompt.labelFor(identity);
        content.addView(OnboardingActionSteps.label(activity,
                KeepADBNetworkDisplay.quoted(scoped, label, identity.bssid)));
        if (!identity.bssid.equalsIgnoreCase(label)) {
            content.addView(OnboardingActionSteps.muted(activity,
                    KeepADBNetworkDisplay.bssid(scoped, identity.bssid)));
        }
        if (KeepADBNetworkDisplay.hidden(scoped)) {
            content.addView(OnboardingActionSteps.muted(activity,
                    text(R.string.onboarding_network_privacy_note)));
            Button show = KeepADBUiKit.plainButton(activity, text(R.string.networks_hidden_show), null);
            KeepADBPrivacy.bindShowButton(show, KeepADBPrivacy.SCOPE_ASSISTANT, host::redraw);
            content.addView(show);
        }
        if (!SetupDraft.canConfirmTrust(activity, identity)) {
            content.addView(OnboardingActionSteps.body(activity, text(R.string.purpose_trust_security_unreadable)));
            return;
        }
        Choices<Boolean> choices = new Choices<>(content, answer -> draft.answerTrust(identity, answer));
        choices.add(true, R.string.network_decision_trust, 0);
        choices.add(false, R.string.network_decision_later, 0);
        choices.select(draft.hasTrustAnswer(identity) ? draft.trust : null);
    }

    // ---- Preview (E-3) ----------------------------------------------------------------------------------

    void addPreview(ViewGroup content, SetupDraft draft, SetupPlan plan,
            Consumer<SetupPlan.Preview> onShown) {
        SetupPlan.Preview initial = plan.preview(draft.excluded);
        content.addView(OnboardingActionSteps.body(activity, text(initial.rows().isEmpty()
                ? R.string.purpose_preview_none : R.string.purpose_preview_body)));
        LinearLayout noticePanel = OnboardingActionSteps.panel(activity);
        TextView notice = OnboardingActionSteps.text(
                activity, initial.notice(), 15, R.color.night_text, 0);
        notice.setId(R.id.setup_start_notice);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        noticePanel.addView(notice);
        content.addView(noticePanel);

        KeepADBSwitchRow[] start = new KeepADBSwitchRow[1];
        TextView shortcuts = OnboardingActionSteps.muted(activity, "");
        shortcuts.setId(R.id.setup_shortcuts_after);
        Consumer<SetupPlan.Preview> follow = preview -> {
            notice.setText(preview.notice());
            if (start[0] != null) start[0].setEnabled(preview.canStart());
            String names = preview.shortcuts().stream()
                    .map(shortcut -> text(shortcut.titleRes)).collect(Collectors.joining(", "));
            shortcuts.setText(activity.getString(R.string.purpose_preview_shortcuts, names));
            onShown.accept(preview);
        };
        for (SetupPlan.Preview.Row change : initial.rows()) {
            KeepADBSwitchRow row = new KeepADBSwitchRow(activity, change.title(), (view, included) -> {
                if (included) draft.excluded.remove(change.id());
                else draft.excluded.add(change.id());
                follow.accept(plan.preview(draft.excluded));
                host.answered();
            });
            row.setTag(change.id());
            row.setPadding(0, 0, 0, 0); // the panel has its own
            row.setChecked(change.checked());
            LinearLayout panel = OnboardingActionSteps.panel(activity);
            panel.addView(row);
            if (!change.detail().isEmpty()) {
                TextView detail = OnboardingActionSteps.muted(activity, change.detail());
                detail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.setContentDescription(change.title() + ". " + change.detail());
                panel.addView(detail);
            }
            content.addView(panel);
            if (change.id().equals(SetupPlan.START)) start[0] = row;
            if (change.id().startsWith(SetupPlan.SHORTCUT)) {
                content.removeView(shortcuts); // stays below the last one
                content.addView(shortcuts);
            }
        }
        follow.accept(initial);
        if (initial.force()) {
            content.addView(OnboardingActionSteps.muted(activity, text(R.string.networks_force_note)));
        }
        addMissing(content, initial.missing());
    }

    /** E-2: what a skipped permission means. */
    private void addMissing(ViewGroup content, List<String> missing) {
        if (missing.isEmpty()) return;
        TextView title = OnboardingActionSteps.label(activity, text(R.string.purpose_missing_title));
        title.setAccessibilityHeading(true);
        content.addView(title);
        for (String item : missing) {
            content.addView(OnboardingActionSteps.muted(activity, text(consequence(item))));
        }
    }

    private static int consequence(String item) {
        switch (item) {
            case KeepADBOnboarding.ITEM_SYSTEM: return R.string.purpose_missing_system;
            case KeepADBOnboarding.ITEM_NOTIFICATIONS: return R.string.purpose_missing_notifications;
            case KeepADBOnboarding.ITEM_LOCATION: return R.string.purpose_missing_location;
            case KeepADBOnboarding.ITEM_BACKGROUND_LOCATION: return R.string.purpose_missing_background;
            case KeepADBOnboarding.ITEM_BATTERY: return R.string.purpose_missing_battery;
            default: return R.string.purpose_missing_unused;
        }
    }

    // ---- Result -------------------------------------------------------------------------------------------

    /** What the result page shows of the device; a change draws it again. */
    List<String> observed(SetupDraft draft, boolean startFailed) {
        List<String> lines = new ArrayList<>(new SetupPlan(activity, draft).observed(startFailed));
        lines.add(String.valueOf(OnboardingPermissions.isSystemPermissionGranted(activity)));
        lines.add(String.valueOf(SetupShortcutOffer.awaitsPairing(activity)));
        return lines;
    }

    /**
     * Wifi-ADB as it is now, then what could not be set: two things, and neither stands for the
     * other.
     */
    void addDone(ViewGroup content, SetupDraft draft, boolean startFailed, List<String> failures,
            int resultTab, IntConsumer onTabSelected) {
        if (!OnboardingPermissions.isSystemPermissionGranted(activity)) {
            row(content, SetupPage.PERMISSIONS, R.string.onboarding_permissions_title,
                    R.string.onboarding_perm_system_title, () -> activity.startActivity(
                            OnboardingActivity.stepIntent(activity, KeepADBOnboarding.Step.PERMISSIONS)));
        }
        LinearLayout state = OnboardingActionSteps.panel(activity);
        state.setId(R.id.setup_state);
        List<String> observed = new SetupPlan(activity, draft).observed(startFailed);
        state.addView(OnboardingActionSteps.text(activity, observed.get(0), 16, R.color.night_text, 0));
        for (String line : observed.subList(1, observed.size())) {
            state.addView(OnboardingActionSteps.muted(activity, line));
        }
        content.addView(state);
        for (String failed : failures) {
            content.addView(OnboardingActionSteps.text(activity,
                    activity.getString(R.string.purpose_done_failed, failed), 14, R.color.text_yellow, 8));
        }
        switch (draft.goal) {
            case PC:
                addConnect(content, draft, false);
                addPairedConfirmation(content);
                break;
            case DEVELOP:
                // Neither way is asked about; both are one tap apart.
                LinearLayout way = new LinearLayout(activity);
                way.setOrientation(LinearLayout.VERTICAL);
                content.addView(new KeepADBTabs(activity, new CharSequence[] {
                        "Android Studio", text(R.string.purpose_next_command_line)}, resultTab, index -> {
                            onTabSelected.accept(index);
                            way.removeAllViews();
                            addConnect(way, draft, index == 0);
                        }));
                addConnect(way, draft, resultTab == 0);
                content.addView(way);
                addPairedConfirmation(content);
                break;
            case REACHABLE:
                content.addView(OnboardingActionSteps.body(activity, text(R.string.purpose_next_reachable)));
                break;
            case LOCAL_APP:
                addGuide(activity, content);
                break;
            case AUTOMATE:
                HomeShortcut target = draft.integration == SetupGoal.Integration.SERVER
                        ? HomeShortcut.WEBHOOK : HomeShortcut.AUTOMATION;
                content.addView(OnboardingActionSteps.body(activity, text(R.string.purpose_next_automate)));
                content.addView(OnboardingActionSteps.button(activity, text(target.titleRes), false,
                        v -> target.command(activity, host::showConnectHelp).run()));
                break;
            default: // ONLY: the line about Wifi-ADB says it all
        }
    }

    private void addConnect(ViewGroup content, SetupDraft draft, boolean studio) {
        // Decision 37: a refused connection is no sign of a missing pairing.
        int[] lines;
        SetupDraft.Paired paired = draft.paired == null ? SetupDraft.Paired.UNSURE : draft.paired;
        switch (paired) {
            case YES:
                lines = new int[] {studio ? R.string.purpose_next_studio_paired
                        : R.string.purpose_next_paired};
                break;
            case NO:
                lines = new int[] {studio ? R.string.purpose_next_studio : R.string.purpose_next_pair};
                break;
            default:
                lines = new int[] {R.string.purpose_next_unsure,
                        studio ? R.string.purpose_check_studio : R.string.purpose_check_address,
                        R.string.purpose_check_paired};
        }
        for (int line : lines) content.addView(OnboardingActionSteps.body(activity, text(line)));
        Button help = OnboardingActionSteps.button(activity, text(R.string.connect_help_link), false,
                v -> host.showConnectHelp());
        help.setId(R.id.onboarding_connect_help);
        content.addView(help);
    }

    /** E-1: KeepADB cannot see a pairing, so the shortcut offer waits for the user to say so. */
    private void addPairedConfirmation(ViewGroup content) {
        if (SetupShortcutOffer.awaitsPairing(activity)) {
            content.addView(OnboardingActionSteps.button(activity, text(R.string.purpose_offer_confirm),
                    false, v -> {
                        SetupShortcutOffer.confirmPaired(activity);
                        host.redraw();
                    }));
        } else if (!SetupShortcutOffer.due(activity).isEmpty()) {
            TextView offered = OnboardingActionSteps.muted(activity, text(R.string.purpose_offer_confirmed));
            offered.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            content.addView(offered);
        }
    }

    /** How an app on this device is connected; also the page of the Home shortcut. */
    static void addGuide(Activity activity, ViewGroup content) {
        for (int line : new int[] {R.string.purpose_guide_start, R.string.purpose_guide_open,
                R.string.purpose_guide_pair}) {
            content.addView(OnboardingActionSteps.body(activity, activity.getString(line)));
        }
    }

    private String text(int res) {
        return activity.getString(res);
    }

    /** One choice out of a few; nothing is selected while the question has no answer. */
    private final class Choices<T> {
        private final ViewGroup content;
        private final OnboardingChoiceCard.Group group = new OnboardingChoiceCard.Group();
        private final List<T> values = new ArrayList<>();

        Choices(ViewGroup content, Consumer<T> answer) {
            this.content = content;
            group.setListener(index -> {
                answer.accept(values.get(index));
                host.answered();
            });
        }

        void add(T value, int titleRes, int bodyRes) {
            add(value, text(titleRes), bodyRes == 0 ? "" : text(bodyRes));
        }

        void add(T value, String title, String body) {
            values.add(value);
            OnboardingChoiceCard card = OnboardingChoiceCard.add(
                    activity, content, title, body, OnboardingChoiceCard.Badge.NONE);
            card.view.setTag(value);
            group.register(card);
        }

        void select(T value) {
            group.selectQuietly(values.indexOf(value));
        }
    }
}
