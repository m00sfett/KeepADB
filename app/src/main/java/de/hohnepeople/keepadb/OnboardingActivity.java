package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

import java.util.ArrayList;
import java.util.List;

/**
 * The setup assistant (#761, UX concept #758 section 1): intro, the steps, a closing summary.
 *
 * <h2>Modes</h2>
 * <ul>
 *   <li><b>Full</b>: intro, every step, summary. Opened by the home screen the first time (see
 *       {@link KeepADBOnboarding#shouldAutoStart}) and from the Settings. Every way out (Later, the
 *       close button, Back on the intro, Done) marks the assistant closed; none of them writes
 *       anything the user did not choose.</li>
 *   <li><b>Single step</b>: {@link #EXTRA_STEP} names one step; the screen shows only that step
 *       with "Done". It never marks the assistant closed, and Back leaves without taking the
 *       choice over.</li>
 * </ul>
 *
 * <h2>Writing</h2>
 * A step writes when it is left forward ("Next", "Done"), and only what differs from what it
 * loaded ({@link OnboardingStep#commit}). Back and the close button leave the pending choice of the
 * page that is showing behind; earlier steps keep what they took over.
 *
 * <p>The intent carries no setting and no value, only the step to show.
 */
public class OnboardingActivity extends Activity {
    /** Single-step mode: the {@link KeepADBOnboarding.Step#id} of the one step to show. */
    public static final String EXTRA_STEP = "onboarding_step";
    /**
     * Single-step mode, optional: the item of that step a deep link points at (a row of the
     * permissions step, for instance {@link KeepADBOnboarding#ITEM_BACKGROUND_LOCATION}).
     * The step brings it into view; an item the step does not know changes nothing.
     */
    public static final String EXTRA_FOCUS_ITEM = "onboarding_focus_item";
    /** Set by the home screen's hand-over: leaving the assistant opens the home screen. */
    static final String EXTRA_OPEN_HOME = "onboarding_open_home";

    private static final String STATE_PAGE = "onboarding_page";
    private static final String STATE_PRIVACY_EXPANDED = "onboarding_privacy_expanded";
    private static final String STATE_CONNECT_HELP = "onboarding_connect_help_showing";
    private static final int PAGE_INTRO = 0;

    private List<OnboardingStep> steps;
    /** The one step of the single-step mode, or null in the full assistant. */
    private OnboardingStep single;
    private boolean openHome;
    private boolean existing;
    /** #1331: what the summary showed last, to notice a change made while it is open. */
    private List<String> shownSummary;
    private final Runnable summaryRefresh = this::refreshSummary;
    /** 0 = intro, 1..steps = a step, steps + 1 = summary. Always 0 in the single-step mode. */
    private int page;
    /** #958: whether the privacy switches of the intro are open; survives a rotation. */
    private boolean privacyExpanded;
    private OnboardingPrivacyRow privacyRow;
    private boolean upgradeNoticeShown;
    /** #1093: the Settings backup's import path, offered on the intro of the full assistant. */
    private KeepADBSettingsBackupController backupController;
    private android.app.AlertDialog activeConnectHelpDialog;
    private boolean followingEndpoint;
    /** #1186: kept so stopFollowingEndpoint() clears only its own listener. */
    private KeepADBEndpointCoordinator.EndpointListener endpointListener;

    private TextView headerTitle;
    private TextView headerCounter;
    private LinearLayout progress;
    private OnboardingPageLayout pageRoot;
    private TextView pageTitle;
    private TextView pageQuestion;
    private LinearLayout pageContent;
    private View scroll;
    private Button backButton;
    private Button secondaryButton;
    private Button nextButton;

    /** The intent the home screen uses to hand over to the assistant. */
    static Intent autoStartIntent(Context context) {
        return new Intent(context, OnboardingActivity.class).putExtra(EXTRA_OPEN_HOME, true);
    }

    /** The full assistant, as the Settings open it. */
    static Intent fullIntent(Context context) {
        return new Intent(context, OnboardingActivity.class);
    }

    /** One step on its own. */
    static Intent stepIntent(Context context, KeepADBOnboarding.Step step) {
        return new Intent(context, OnboardingActivity.class).putExtra(EXTRA_STEP, step.id);
    }

    /**
     * The tap target of a notification that points at one step (#759 phase 2): the step on its
     * own, optionally at one of its items. Leaving it opens the home screen, because the user
     * came from a notification and not from the app; and it starts in a task of its own like the
     * targets it replaces.
     */
    static Intent notificationIntent(Context context, KeepADBOnboarding.Step step, String item) {
        Intent intent = stepIntent(context, step).putExtra(EXTRA_OPEN_HOME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (item != null) intent.putExtra(EXTRA_FOCUS_ITEM, item);
        return intent;
    }

    /** The steps this build has, in the order of the concept. */
    static List<OnboardingStep> buildSteps() {
        List<OnboardingStep> list = new ArrayList<>();
        list.add(new OnboardingSteps.KeepAlive());
        list.add(new OnboardingSteps.Protection());
        list.add(new OnboardingPermissionsStep());
        list.add(new OnboardingNetworkStep());
        list.add(new OnboardingWebhookStep());
        return list;
    }

    /** The 1-based position of {@code step} in the sequence, for texts like "in step 3". */
    static int stepNumber(KeepADBOnboarding.Step step) {
        List<OnboardingStep> list = buildSteps();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == step) return i + 1;
        }
        return 0;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        KeepADBWindowInsets.apply(getWindow(), findViewById(R.id.header_bar),
                findViewById(R.id.onboarding_body));

        steps = buildSteps();
        Intent intent = getIntent();
        KeepADBOnboarding.Step requested = KeepADBOnboarding.Step.fromId(
                intent.getStringExtra(EXTRA_STEP));
        if (requested != null) {
            for (OnboardingStep step : steps) {
                if (step.id == requested) single = step;
            }
        }
        if (single != null) {
            single.standalone = true;
            single.setFocusItem(intent.getStringExtra(EXTRA_FOCUS_ITEM));
        }
        openHome = intent.getBooleanExtra(EXTRA_OPEN_HOME, false);
        // Decided before any step writes, and kept: the intro must read the same after a restart.
        existing = KeepADBOnboarding.isExistingInstall(this) || single != null || !openHome;

        headerTitle = findViewById(R.id.onboarding_header_title);
        headerCounter = findViewById(R.id.onboarding_header_counter);
        progress = findViewById(R.id.onboarding_progress);
        pageRoot = findViewById(R.id.onboarding_page);
        pageTitle = findViewById(R.id.onboarding_page_title);
        pageQuestion = findViewById(R.id.onboarding_page_question);
        pageContent = findViewById(R.id.onboarding_page_content);
        scroll = findViewById(R.id.onboarding_scroll);
        backButton = findViewById(R.id.onboarding_back);
        secondaryButton = findViewById(R.id.onboarding_secondary);
        nextButton = findViewById(R.id.onboarding_next);

        findViewById(R.id.onboarding_close).setOnClickListener(v -> close());
        backButton.setOnClickListener(v -> goBack());
        secondaryButton.setOnClickListener(v -> onSecondary());
        nextButton.setOnClickListener(v -> goForward());
        KeepADBTouchGuard.guard(nextButton); // every step commits its choice here
        arrangeBottomBar();

        // An import rewrites the settings behind the assistant: every page is built again from the
        // stored values, so the imported ones are the baseline and a step commits only a change.
        backupController = new KeepADBSettingsBackupController(this, () -> showPage(PAGE_INTRO));
        if (savedInstanceState != null) {
            backupController.restore(savedInstanceState);
            page = savedInstanceState.getInt(STATE_PAGE, PAGE_INTRO);
            privacyExpanded = savedInstanceState.getBoolean(STATE_PRIVACY_EXPANDED);
            for (OnboardingStep step : steps) step.restoreState(savedInstanceState);
        }
        showPage(single != null ? PAGE_INTRO : clampPage(page));
        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_CONNECT_HELP, false)) {
            showConnectHelp();
        }
    }

    /** #952: how to connect a new computer, from the last page; the dialog survives a rotation. */
    private void showConnectHelp() {
        if (activeConnectHelpDialog != null && activeConnectHelpDialog.isShowing()) return;
        android.app.AlertDialog help = KeepADBConnectHelp.show(this);
        activeConnectHelpDialog = help;
        help.setOnDismissListener(d -> {
            if (activeConnectHelpDialog == d) activeConnectHelpDialog = null;
            stopFollowingEndpoint();
        });
        followEndpoint();
    }

    /**
     * #1081: while the help is open in front, a replaced or lost endpoint updates its connect
     * command, as on the home screen. The coordinator has one listener slot; the home screen takes
     * it on its own resume and gives it back on pause.
     */
    private void followEndpoint() {
        if (activeConnectHelpDialog == null || followingEndpoint) return;
        followingEndpoint = true;
        endpointListener = new KeepADBEndpointCoordinator.EndpointListener() {
                    @Override
                    public void onEndpoint(String host, int port) {
                        KeepADBEndpointCoordinator.postToMain(
                                () -> KeepADBConnectHelp.refresh(activeConnectHelpDialog));
                    }

                    @Override
                    public void onUnavailable() {
                        KeepADBEndpointCoordinator.postToMain(
                                () -> KeepADBConnectHelp.refresh(activeConnectHelpDialog));
                    }
                };
        KeepADBEndpointCoordinator.setEndpointListener(endpointListener);
    }

    private void stopFollowingEndpoint() {
        if (!followingEndpoint) return;
        followingEndpoint = false;
        KeepADBEndpointCoordinator.clearEndpointListener(endpointListener);
    }

    @Override
    protected void onPause() {
        KeepADBSelfPairService.stopObserving(summaryRefresh);
        stopFollowingEndpoint();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepADBWarningState.observe(this);
        // #1066: the screen may hide addresses again; the open help must follow.
        KeepADBConnectHelp.refresh(activeConnectHelpDialog);
        followEndpoint();
        if (!KeepADBLocaleHelper.isSelectedLanguageApplied(this)) {
            KeepADBLocaleHelper.recreate(this);
            return;
        }
        OnboardingStep current = currentStep();
        if (current != null) current.onResume(this);
        // A self-pairing run can finish behind the notification shade, without a pause.
        KeepADBSelfPairService.observe(summaryRefresh);
        refreshSummary();
    }

    /** #1331: a grant from a computer can arrive while a system window covers the assistant. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refreshSummary();
    }

    @Override
    protected void onDestroy() {
        if (activeConnectHelpDialog != null) activeConnectHelpDialog.dismiss();
        activeConnectHelpDialog = null;
        backupController.destroy();
        for (OnboardingStep step : steps) step.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        KeepADBWarningState.observe(this);
        // The result arrays are not trusted (they can be empty): the step re-reads the platform.
        OnboardingStep current = currentStep();
        if (current != null) current.onPermissionResult(requestCode);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (!backupController.onActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        backupController.saveState(outState);
        outState.putInt(STATE_PAGE, page);
        outState.putBoolean(STATE_PRIVACY_EXPANDED, privacyExpanded);
        outState.putBoolean(STATE_CONNECT_HELP,
                activeConnectHelpDialog != null && activeConnectHelpDialog.isShowing());
        // Only the page that is showing has a pending choice; a left page's is discarded (Back).
        OnboardingStep current = currentStep();
        if (current != null) current.saveState(outState);
    }

    /**
     * The system Back gesture: one page back; on the intro it is "Later"; in the single-step mode
     * it leaves without taking the choice over. ({@code onBackPressed} is the dispatch of every
     * supported release while the manifest does not opt into predictive back.)
     */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (single != null) {
            leave();
        } else if (page == PAGE_INTRO) {
            close();
        } else {
            goBack();
        }
    }

    // ---- Navigation -------------------------------------------------------------------------------

    private void goForward() {
        if (single != null) {
            if (!single.beforeNext()) return;
            single.commit(this);
            leave();
            return;
        }
        if (page == PAGE_INTRO) {
            showPage(1);
            return;
        }
        if (page == summaryPage()) {
            close();
            return;
        }
        if (!steps.get(page - 1).beforeNext()) return;
        steps.get(page - 1).commit(this);
        showPage(page + 1);
    }

    /** The second button: "Later" on the intro, "Skip" on a step with an action. Both write nothing. */
    private void onSecondary() {
        if (page == PAGE_INTRO) {
            close();
        } else if (single == null && page <= steps.size()) {
            // Skipping is "Next" without the commit: the step has nothing the user chose.
            showPage(page + 1);
        }
    }

    private void goBack() {
        if (single != null || page == PAGE_INTRO) return;
        showPage(page - 1);
    }

    /** Later, the close button, Back on the intro and Done: the assistant is closed for good. */
    private void close() {
        if (single == null) KeepADBOnboarding.markCompleted(this);
        leave();
    }

    private void leave() {
        if (openHome) {
            Intent home = new Intent(this, MainActivity.class);
            // #782: a notification target answered one question; the home screen it opens must not
            // turn that into the full assistant once more. The next plain start still hands over.
            if (single != null) home.putExtra(MainActivity.EXTRA_SKIP_ASSISTANT_ONCE, true);
            startActivity(home);
        }
        finish();
    }

    private int summaryPage() {
        return steps.size() + 1;
    }

    private int clampPage(int value) {
        return Math.max(PAGE_INTRO, Math.min(value, summaryPage()));
    }

    private OnboardingStep currentStep() {
        if (single != null) return single;
        return page >= 1 && page <= steps.size() ? steps.get(page - 1) : null;
    }

    boolean isShowing(OnboardingStep step) {
        return !isDestroyed() && currentStep() == step;
    }

    // ---- Pages ------------------------------------------------------------------------------------

    private void showPage(int target) {
        page = target;
        // #904: a "Show" belongs to the page it was chosen on; no page inherits another's reveal.
        KeepADBPrivacy.concealAll(this);
        OnboardingStep current = currentStep();
        pageRoot.setComparisonPage(current != null
                && (current.id == KeepADBOnboarding.Step.KEEP_ALIVE
                || current.id == KeepADBOnboarding.Step.PROTECTION));
        pageContent.removeAllViews();
        findViewById(R.id.onboarding_page_icon).setVisibility(View.GONE);
        scroll.scrollTo(0, 0);
        if (single != null) {
            showSingleStep();
        } else if (page == PAGE_INTRO) {
            showIntro();
        } else if (page == summaryPage()) {
            showSummary();
        } else {
            showStep(steps.get(page - 1));
        }
        announcePage();
    }

    private void showIntro() {
        int count = steps.size();
        headerCounter.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        headerTitle.setText(R.string.onboarding_title);
        List<KeepADBOnboarding.LessSecure> marked = KeepADBOnboarding.lessSecure(this);

        // The mark stands above the title (#791), not below the body text.
        findViewById(R.id.onboarding_page_icon).setVisibility(View.VISIBLE);

        pageTitle.setVisibility(View.VISIBLE);
        // #1347: only the hand-over after an update announces the assistant as new.
        pageTitle.setText(existing && openHome
                ? getString(R.string.onboarding_intro_title_existing)
                : getString(R.string.onboarding_intro_title_new, count));
        pageQuestion.setVisibility(View.VISIBLE);
        pageQuestion.setText(!openHome ? R.string.onboarding_intro_body_reopened
                : existing ? R.string.onboarding_intro_body_existing
                : R.string.onboarding_intro_body_new);
        // Kept across a re-render (#1093): an import rebuilds this page, and the notice is consumed once.
        if (upgradeNoticeShown || KeepADBOnboarding.consumeUpgradeNotice(this)) {
            upgradeNoticeShown = true;
            TextView notice = new TextView(this);
            notice.setId(R.id.onboarding_upgrade_notice);
            notice.setText(R.string.onboarding_upgrade_notice);
            notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            notice.setTextColor(getColor(R.color.night_text));
            notice.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            notice.setAccessibilityTraversalAfter(R.id.onboarding_page_question);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(16);
            pageContent.addView(notice, params);
        }
        // #958: the general security advice, a static row. It used to be a card on the home
        // screen; everyone passes this page on a first start, including with "Later".
        pageContent.addView(securityAdviceRow());
        // #904: the privacy switches sit here, before any step shows a network name or an
        // address, so the rest of the assistant respects them. #958: collapsed to one row that
        // opens in place. They write at once, like the buttons of the action steps; "Later" and
        // "Next" write nothing on top.
        addPrivacyRow();
        if (existing && !marked.isEmpty()) {
            pageContent.addView(adviceRow(getString(R.string.onboarding_intro_less_secure)));
        }
        pageContent.addView(importRow());
        backButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.onboarding_later);
        nextButton.setText(R.string.onboarding_start);
        applyBarOrder();
    }

    /** #1093: the optional "Import settings" action and what it restores; the intro only. */
    private View importRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setId(R.id.onboarding_import_settings);
        button.setText(R.string.settings_backup_import);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setPadding(0, 0, dp(16), 0);
        button.setTextColor(getColor(R.color.text_yellow));
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        button.setOnClickListener(v -> backupController.startImport());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.gravity = Gravity.START;
        row.addView(button, buttonParams);
        TextView hint = new TextView(this);
        hint.setId(R.id.onboarding_import_hint);
        hint.setText(R.string.onboarding_import_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(getColor(R.color.night_muted));
        hint.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        row.addView(hint);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        row.setLayoutParams(params);
        return row;
    }

    private void addPrivacyRow() {
        privacyRow = OnboardingPrivacyRow.create(this, privacyExpanded,
                () -> privacyExpanded = privacyRow.isExpanded());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        pageContent.addView(privacyRow.view(), params);
    }

    private void showStep(OnboardingStep step) {
        int count = steps.size();
        headerTitle.setText(R.string.onboarding_title);
        headerCounter.setVisibility(View.VISIBLE);
        headerCounter.setText(getString(R.string.onboarding_step_counter, page, count));
        buildProgress(count, page);
        pageTitle.setVisibility(View.VISIBLE);
        pageTitle.setText(step.titleRes);
        pageQuestion.setVisibility(View.VISIBLE);
        pageQuestion.setText(step.questionRes);
        step.build(this, pageContent);
        // Back is hidden on the first step; the system gesture still goes back to the intro.
        backButton.setVisibility(page == 1 ? View.GONE : View.VISIBLE);
        secondaryButton.setVisibility(step.hasSkip() ? View.VISIBLE : View.GONE);
        secondaryButton.setText(R.string.onboarding_skip);
        nextButton.setText(R.string.onboarding_next);
        applyBarOrder();
    }

    private void showSingleStep() {
        headerCounter.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        headerTitle.setText(single.titleRes);
        headerTitle.setAccessibilityHeading(true);
        pageTitle.setVisibility(View.GONE);
        pageQuestion.setVisibility(View.VISIBLE);
        pageQuestion.setText(single.questionRes);
        single.build(this, pageContent);
        backButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.GONE);
        nextButton.setText(R.string.onboarding_done);
        applyBarOrder();
    }

    private List<String> summaryValues() {
        List<String> values = new ArrayList<>();
        for (OnboardingStep step : steps) values.add(step.summary(this));
        return values;
    }

    /** #1331: redraws the summary only when a value changed, so an unchanged page keeps its focus. */
    private void refreshSummary() {
        if (single != null || page != summaryPage() || summaryValues().equals(shownSummary)) return;
        pageContent.removeAllViews();
        showSummary();
        announcePage();
    }

    private void showSummary() {
        shownSummary = summaryValues();
        boolean systemGranted = OnboardingPermissions.isSystemPermissionGranted(this);
        headerTitle.setText(R.string.onboarding_title);
        headerCounter.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        pageTitle.setVisibility(View.VISIBLE);
        pageTitle.setText(systemGranted ? R.string.onboarding_summary_title
                : R.string.onboarding_summary_title_incomplete);
        pageQuestion.setVisibility(systemGranted ? View.GONE : View.VISIBLE);
        if (!systemGranted) {
            pageQuestion.setText(getString(R.string.onboarding_summary_system_missing,
                    getString(R.string.onboarding_permissions_title)));
        }
        for (int i = 0; i < steps.size(); i++) {
            pageContent.addView(summaryRow(steps.get(i), i + 1));
        }
        TextView hint = new TextView(this);
        hint.setText(R.string.onboarding_summary_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hint.setTextColor(getColor(R.color.night_muted));
        hint.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintParams.topMargin = dp(16);
        pageContent.addView(hint, hintParams);
        // Without the system permission the home screen's switch is disabled (#1331).
        if (systemGranted && !KeepADBPreferences.isKeepAliveEnabled(this)) {
            TextView off = new TextView(this);
            off.setText(R.string.onboarding_summary_keep_alive_off);
            off.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            off.setTextColor(getColor(R.color.night_text));
            off.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            LinearLayout.LayoutParams offParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            offParams.topMargin = dp(8);
            pageContent.addView(off, offParams);
        }
        // #952: the one place of the assistant that says how to connect a computer afterwards.
        Button help = new Button(this, null, android.R.attr.borderlessButtonStyle);
        help.setId(R.id.onboarding_connect_help);
        help.setText(R.string.connect_help_link);
        help.setAllCaps(false);
        help.setMinHeight(dp(48));
        help.setPadding(0, 0, dp(16), 0);
        help.setTextColor(getColor(R.color.text_yellow));
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        help.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        help.setOnClickListener(v -> showConnectHelp());
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helpParams.topMargin = dp(8);
        helpParams.gravity = Gravity.START;
        pageContent.addView(help, helpParams);
        backButton.setVisibility(View.VISIBLE);
        secondaryButton.setVisibility(View.GONE);
        nextButton.setText(R.string.onboarding_done);
        applyBarOrder();
    }

    private View summaryRow(OnboardingStep step, int stepPage) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card_clickable);
        row.setMinimumHeight(dp(72));
        row.setPadding(dp(16), dp(8), dp(12), dp(8));
        row.setClickable(true);
        row.setFocusable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView label = new TextView(this);
        label.setText(step.titleRes);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        label.setTextColor(getColor(R.color.night_text));
        label.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        TextView value = new TextView(this);
        String valueText = step.summary(this);
        value.setText(valueText);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        value.setTextColor(getColor(R.color.night_muted));
        value.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        texts.addView(label);
        texts.addView(value);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));

        row.setContentDescription(getString(step.titleRes) + ", " + valueText);
        row.setOnClickListener(v -> showPage(stepPage));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        row.setLayoutParams(params);
        return row;
    }

    /**
     * #958: the general security and network advice (the text of the former home card, unchanged)
     * in the style of {@link #adviceRow}: a title above the text, no dismiss button. Paddings are
     * a little tighter than the card's so the intro text, this row and the collapsed privacy row
     * fit one phone screen.
     */
    private View securityAdviceRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setBackgroundResource(R.drawable.bg_panel_advice);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_warning);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(24));
        iconParams.setMarginEnd(dp(12));
        row.addView(icon, iconParams);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setId(R.id.onboarding_advice_title);
        title.setText(R.string.advice_banner_title);
        title.setAccessibilityHeading(true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTextColor(getColor(R.color.title_yellow));
        title.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                android.graphics.Typeface.BOLD));
        texts.addView(title);
        TextView body = new TextView(this);
        body.setId(R.id.onboarding_advice_text);
        body.setText(R.string.advice_banner_text);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        body.setTextColor(getColor(R.color.night_text));
        body.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        body.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyParams.topMargin = dp(4);
        texts.addView(body, bodyParams);
        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        row.setLayoutParams(params);
        return row;
    }

    private View adviceRow(String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_panel_advice);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_warning);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(24));
        iconParams.setMarginEnd(dp(12));
        row.addView(icon, iconParams);
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setTextColor(getColor(R.color.night_text));
        label.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(16);
        row.setLayoutParams(params);
        return row;
    }

    private void buildProgress(int count, int current) {
        progress.setVisibility(View.VISIBLE);
        progress.removeAllViews();
        for (int i = 1; i <= count; i++) {
            View segment = new View(this);
            segment.setBackgroundColor(getColor(i <= current ? R.color.title_yellow
                    : R.color.muted_red));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(4), 1f);
            if (i > 1) params.setMarginStart(dp(4));
            progress.addView(segment, params);
        }
    }

    /** The pane title (a page change is announced) and the heading the screen reader lands on. */
    private void announcePage() {
        CharSequence title = single != null ? getString(single.titleRes) : pageTitle.getText();
        if (single == null && page >= 1 && page <= steps.size()) {
            title = getString(R.string.onboarding_pane_title, page, steps.size(), title);
        }
        pageRoot.setAccessibilityPaneTitle(title);
        View target = pageTitle.getVisibility() == View.VISIBLE ? pageTitle : headerTitle;
        target.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    // ---- Bottom bar -------------------------------------------------------------------------------

    /**
     * Side by side on a normal display; stacked, full width, "Next" on top, when the display is
     * narrower than 360dp or the font is scaled to 1.3 or more (UX concept 7.3): three buttons in
     * a row would cut their labels.
     */
    private boolean stackedBar;
    /** #1335: the bar scrolls as the end of the page instead of being pinned below it. */
    private boolean barInPage;

    private void arrangeBottomBar() {
        Configuration config = getResources().getConfiguration();
        stackedBar = config.screenWidthDp < 360 || config.fontScale >= 1.3f;
        // Below 480dp (compact height) the header and a pinned stacked bar leave no room to read.
        barInPage = stackedBar && config.screenHeightDp < 480;
        if (barInPage) {
            View bar = findViewById(R.id.onboarding_bottom_bar);
            ((ViewGroup) bar.getParent()).removeView(bar);
            pageRoot.addView(bar);
            findViewById(R.id.onboarding_bar_divider).setVisibility(View.GONE);
        }
    }

    private void applyBarOrder() {
        LinearLayout bar = findViewById(R.id.onboarding_bottom_bar);
        View spacer = findViewById(R.id.onboarding_bar_spacer);
        // The buttons may sit in the pair row of an earlier arrangement; free them first.
        for (Button button : new Button[] {backButton, secondaryButton, nextButton}) {
            if (button.getParent() instanceof ViewGroup) {
                ((ViewGroup) button.getParent()).removeView(button);
            }
        }
        bar.removeAllViews();
        int barPadding = stackedBar ? dp(12) : dp(16);
        // In the page, its own padding already keeps the buttons off the other three edges.
        if (barInPage) bar.setPadding(0, barPadding, 0, 0);
        else bar.setPadding(barPadding, barPadding, barPadding, barPadding);
        if (stackedBar) {
            bar.setOrientation(LinearLayout.VERTICAL);
            addStacked(bar, nextButton, false);
            if (secondaryButton.getVisibility() == View.VISIBLE
                    && backButton.getVisibility() == View.VISIBLE) {
                // #791: "Skip" and "Back" share one row, so the bar takes two rows, not three
                // (at 200 % on 320 dp three full-width buttons filled 40 % of the screen).
                LinearLayout pair = new LinearLayout(this);
                pair.setOrientation(LinearLayout.HORIZONTAL);
                pair.addView(backButton, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                second.setMarginStart(dp(8));
                pair.addView(secondaryButton, second);
                LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                row.topMargin = dp(8);
                bar.addView(pair, row);
            } else {
                addStacked(bar, secondaryButton, true);
                addStacked(bar, backButton, true);
            }
        } else {
            bar.setOrientation(LinearLayout.HORIZONTAL);
            for (Button button : new Button[] {backButton, secondaryButton, nextButton}) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (button == nextButton && secondaryButton.getVisibility() == View.VISIBLE) {
                    params.setMarginStart(dp(8));
                }
                if (button == backButton) {
                    bar.addView(button, params);
                    bar.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1f));
                } else {
                    bar.addView(button, params);
                }
            }
        }
    }

    private void addStacked(LinearLayout bar, Button button, boolean gapAbove) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (gapAbove) params.topMargin = dp(8);
        bar.addView(button, params);
    }

    private int dp(int value) {
        return KeepADBUiKit.dp(this, value);
    }
}
