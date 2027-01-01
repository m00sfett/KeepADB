package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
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

    private OnboardingConnectHelp connectHelp;
    private OnboardingBottomBar bottomBar;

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
        super.attachBaseContext(KeepADBTheme.wrapScreen(newBase));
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
        bottomBar = new OnboardingBottomBar(this, pageRoot);
        connectHelp = new OnboardingConnectHelp(this);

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
            connectHelp.show();
        }
    }

    @Override
    protected void onPause() {
        KeepADBSelfPairService.stopObserving(summaryRefresh);
        connectHelp.stopFollowing();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepADBWarningState.observe(this);
        connectHelp.onResume();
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
        connectHelp.onDestroy();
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
        outState.putBoolean(STATE_CONNECT_HELP, connectHelp.isShowing());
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
        pageContent.addView(OnboardingRows.securityAdviceRow(this));
        // #904: the privacy switches sit here, before any step shows a network name or an
        // address, so the rest of the assistant respects them. #958: collapsed to one row that
        // opens in place. They write at once, like the buttons of the action steps; "Later" and
        // "Next" write nothing on top.
        addPrivacyRow();
        if (existing && !marked.isEmpty()) {
            pageContent.addView(OnboardingRows.adviceRow(this,
                    getString(R.string.onboarding_intro_less_secure)));
        }
        pageContent.addView(OnboardingRows.importRow(this, () -> backupController.startImport()));
        backButton.setVisibility(View.GONE);
        secondaryButton.setVisibility(View.VISIBLE);
        secondaryButton.setText(R.string.onboarding_later);
        nextButton.setText(R.string.onboarding_start);
        bottomBar.applyOrder();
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
        bottomBar.applyOrder();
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
        bottomBar.applyOrder();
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
            OnboardingStep step = steps.get(i);
            int stepPage = i + 1;
            pageContent.addView(OnboardingRows.tapRow(this, getString(step.titleRes),
                    step.summary(this), () -> showPage(stepPage)));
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
        help.setOnClickListener(v -> connectHelp.show());
        LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        helpParams.topMargin = dp(8);
        helpParams.gravity = Gravity.START;
        pageContent.addView(help, helpParams);
        backButton.setVisibility(View.VISIBLE);
        secondaryButton.setVisibility(View.GONE);
        nextButton.setText(R.string.onboarding_done);
        bottomBar.applyOrder();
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

    private int dp(int value) {
        return KeepADBUiKit.dp(this, value);
    }
}
