package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import de.hohnepeople.keepadb.ui.KeepADBUiKit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * The setup assistant (#761): by purpose since #1467.
 *
 * <h2>Modes</h2>
 * <ul>
 *   <li><b>Full</b>: the purposes, then the pages the chosen one needs ({@link SetupPage}), a
 *       preview and the result. Opened by the home screen the first time (see
 *       {@link KeepADBOnboarding#shouldAutoStart}), from the Settings, and by Home to continue.</li>
 *   <li><b>Single step</b>: {@link #EXTRA_STEP} names one setting; the screen shows only that
 *       {@link OnboardingStep} with "Done". It never marks the assistant closed, and Back leaves
 *       without taking the choice over.</li>
 * </ul>
 *
 * <h2>Writing</h2>
 * In the full mode an answer only goes into the {@link SetupDraft}, which is stored at once, so
 * leaving keeps it (E-6). Settings change in one place, {@link #apply}, after the preview; "only
 * Wifi-ADB" has nothing to preview (E-4). The permissions page and the privacy switches act at
 * once, as everywhere. A single step writes on "Done", and only what differs from what it loaded.
 *
 * <p>The intent carries no setting and no value, only what to show.
 */
public class OnboardingActivity extends Activity implements SetupPages.Host {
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
    /** #1467: open the page the stored draft was left on. */
    static final String EXTRA_RESUME = "onboarding_resume";

    private static final String STATE_PAGE = "onboarding_page";
    private static final String STATE_DRAFT = "onboarding_draft";
    private static final String STATE_RESULT = "onboarding_result";
    private static final String STATE_RESULT_TAB = "onboarding_result_tab";
    private static final String STATE_START_FAILED = "onboarding_start_failed";
    private static final String STATE_PRIVACY_EXPANDED = "onboarding_privacy_expanded";
    private static final String STATE_CONNECT_HELP = "onboarding_connect_help_showing";
    private static final String STATE_FOCUS_TAG = "onboarding_focus_tag";

    /** The one step of the single-step mode, or null in the full assistant. */
    private OnboardingStep single;
    private boolean openHome;
    private SetupPage page = SetupPage.START;
    private final EnumMap<SetupPage, String> televisionPageFocus = new EnumMap<>(SetupPage.class);
    /** The purpose and its answers; null before one was chosen. */
    private SetupDraft draft;
    private SetupPages pages;
    private final OnboardingPermissionsStep permissions = new OnboardingPermissionsStep();
    /** The {@link #deviceState} the page was drawn from. */
    private List<String> shown;
    private SetupPlan.Preview previewShown;
    /** The settings {@link #apply} could not write, and whether the start failed: for the last page. */
    private ArrayList<String> failed;
    private boolean startFailed;
    private int resultTab;
    private final Runnable refresh = this::refreshPage;
    private final SetupStateWatch stateWatch = new SetupStateWatch(this, refresh);
    /** #958: whether the privacy switches are open; survives a rotation. */
    private boolean privacyExpanded;
    private OnboardingPrivacyRow privacyRow;
    private boolean upgradeNoticeShown;
    /** #1093: the Settings backup's import path, offered on the first page. */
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

    /** The full assistant where the user left it. */
    static Intent resumeIntent(Context context) {
        return fullIntent(context).putExtra(EXTRA_RESUME, true);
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

    /** The step for {@link #EXTRA_STEP}, or null for the full assistant. */
    static OnboardingStep buildStep(KeepADBOnboarding.Step step) {
        if (step == null) return null;
        switch (step) {
            case KEEP_ALIVE: return new OnboardingSteps.KeepAlive();
            case PROTECTION: return new OnboardingSteps.Protection();
            case PERMISSIONS: return new OnboardingPermissionsStep();
            case NETWORK: return new OnboardingNetworkStep();
            case WEBHOOK: return new OnboardingWebhookStep();
            case APP_GUIDE: return new SetupGuideStep();
            default: return null;
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBTheme.wrapScreen(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        AdaptiveWidth.watchWindow(this);
        KeepADBWindowInsets.apply(getWindow(), findViewById(R.id.header_bar),
                findViewById(R.id.onboarding_body));

        Intent intent = getIntent();
        single = buildStep(KeepADBOnboarding.Step.fromId(intent.getStringExtra(EXTRA_STEP)));
        if (single != null) single.setFocusItem(intent.getStringExtra(EXTRA_FOCUS_ITEM));
        openHome = intent.getBooleanExtra(EXTRA_OPEN_HOME, false);
        // Decided before anything is written, and kept: it must read the same after a restart.
        KeepADBOnboarding.isExistingInstall(this);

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
        secondaryButton.setOnClickListener(v -> close()); // "Later"
        nextButton.setOnClickListener(v -> goForward());
        KeepADBTouchGuard.guard(nextButton); // applies the setup, or the single step
        bottomBar = new OnboardingBottomBar(this, pageRoot);
        connectHelp = new OnboardingConnectHelp(this);
        pages = new SetupPages(this, this);

        // An import rewrites the settings behind the assistant: start over from the stored values.
        backupController = new KeepADBSettingsBackupController(this, () -> showPage(SetupPage.START));
        if (savedInstanceState != null) restore(savedInstanceState);
        else if (single == null && intent.getBooleanExtra(EXTRA_RESUME, false)) resume();
        showPage(page);
        if (savedInstanceState != null) {
            String focusedTag = savedInstanceState.getString(STATE_FOCUS_TAG);
            View focused = findTaggedFocus(pageContent, focusedTag);
            if (focused != null) focused.post(focused::requestFocus);
        }
        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_CONNECT_HELP, false)) {
            connectHelp.show();
        }
    }

    private void restore(Bundle state) {
        backupController.restore(state);
        privacyExpanded = state.getBoolean(STATE_PRIVACY_EXPANDED);
        if (single != null) {
            single.restoreState(state);
            return;
        }
        permissions.restoreState(state);
        draft = SetupDraft.decode(state.getString(STATE_DRAFT));
        failed = state.getStringArrayList(STATE_RESULT);
        startFailed = state.getBoolean(STATE_START_FAILED);
        resultTab = state.getInt(STATE_RESULT_TAB);
        page = SetupPage.valueOf(state.getString(STATE_PAGE, SetupPage.START.name()));
    }

    /** E-6: the page the draft was left on, or the next one that still applies. Applies nothing. */
    private void resume() {
        draft = SetupDraft.load(this);
        if (draft == null) return;
        page = draft.page.applies(this, draft) ? draft.page : draft.page.next(this, draft);
        if (page == SetupPage.DONE) page = SetupPage.START;
    }

    @Override
    protected void onPause() {
        KeepADBSelfPairService.stopObserving(refresh);
        stateWatch.stop();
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
        KeepADBSelfPairService.observe(refresh);
        stateWatch.start();
        refreshPage();
    }

    /** #1331: a grant from a computer can arrive while a system window covers the assistant. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) refreshPage();
    }

    @Override
    protected void onDestroy() {
        connectHelp.onDestroy();
        backupController.destroy();
        if (single != null) single.onDestroy();
        permissions.onDestroy();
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
        String focusedTag = focusedPageTag();
        if (focusedTag != null) outState.putString(STATE_FOCUS_TAG, focusedTag);
        outState.putString(STATE_PAGE, page.name());
        if (draft != null) outState.putString(STATE_DRAFT, draft.encode());
        outState.putStringArrayList(STATE_RESULT, failed);
        outState.putBoolean(STATE_START_FAILED, startFailed);
        outState.putInt(STATE_RESULT_TAB, resultTab);
        outState.putBoolean(STATE_PRIVACY_EXPANDED, privacyExpanded);
        outState.putBoolean(STATE_CONNECT_HELP, connectHelp.isShowing());
        OnboardingStep current = currentStep();
        if (current != null) current.saveState(outState);
    }

    private String focusedPageTag() {
        View focused = pageContent.findFocus();
        while (focused != null && focused != pageContent) {
            if (focused.getTag() != null) return focusTag(focused.getTag());
            focused = focused.getParent() instanceof View ? (View) focused.getParent() : null;
        }
        return null;
    }

    private static String focusTag(Object tag) {
        return tag.getClass().getName() + ":" + tag;
    }

    private static View findTaggedFocus(View view, String tag) {
        if (tag == null) return null;
        Object value = view.getTag();
        if (value != null && tag.equals(focusTag(value))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findTaggedFocus(group.getChildAt(i), tag);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * The system Back gesture: one page back; on the first and the last page it closes; in the
     * single-step mode it leaves without taking the choice over. ({@code onBackPressed} is the
     * dispatch of every supported release while the manifest does not opt into predictive back.)
     */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (single != null) {
            leave();
        } else if (page == SetupPage.START || page == SetupPage.DONE) {
            close();
        } else {
            goBack();
        }
    }

    // ---- Navigation -------------------------------------------------------------------------------

    /** The same purpose keeps its stored answers, another one starts with its own. */
    @Override
    public void choose(SetupGoal goal) {
        SetupDraft stored = SetupDraft.load(this);
        draft = stored != null && stored.goal == goal ? stored : SetupDraft.start(this, goal);
        goTo(SetupPage.START.next(this, draft));
    }

    @Override
    public void open(SetupPage target) {
        showPage(target);
    }

    @Override
    public void answered() {
        draft.save(this);
        updateButtons();
        updateProgress();
    }

    @Override
    public void redraw() {
        drawPage();
    }

    @Override
    public void showConnectHelp() {
        connectHelp.show();
    }

    private void goForward() {
        if (single != null) {
            if (!single.beforeNext()) return;
            single.commit(this);
            leave();
        } else if (page == SetupPage.DONE) {
            close();
        } else if (page.isAnswered(this, draft)) {
            if (page == SetupPage.TRUST && !SetupDraft.canConfirmTrust(
                    this, KeepADBNetworkIdentity.current(this))) {
                draft.clearTrustAnswer();
            }
            goTo(page.next(this, draft));
        } else {
            drawPage(); // the Wi-Fi changed under the trust question
        }
    }

    private void goBack() {
        showPage(page.previous(this, draft));
    }

    private void goTo(SetupPage target) {
        if (target == SetupPage.DONE) {
            apply();
            return;
        }
        if (target == SetupPage.PERMISSIONS) {
            draft.asked.clear();
            draft.asked.addAll(draft.missing(this));
        }
        showPage(target);
    }

    /** The one place where the setup changes settings, on the user's tap. */
    private void apply() {
        SetupPlan plan = new SetupPlan(this, draft);
        if (plan.needsTrustConfirmation(draft.excluded)) {
            reopenTrust();
            return;
        }
        SetupPlan.Preview current = plan.preview(draft.excluded);
        if (page == SetupPage.PREVIEW && !current.equals(previewShown)) {
            drawPage(); // never apply something the user did not see
            return;
        }
        failed = new ArrayList<>(plan.apply(draft.excluded, current));
        if (plan.trustStale) {
            reopenTrust();
            return;
        }
        startFailed = plan.startFailed;
        SetupDraft.discard(this);
        SetupShortcutOffer.onApplied(this, draft);
        KeepADBOnboarding.markCompleted(this);
        showPage(SetupPage.DONE);
        stateWatch.check();
    }

    private void reopenTrust() {
        draft.clearTrustAnswer();
        showPage(SetupPage.TRUST.applies(this, draft) ? SetupPage.TRUST : SetupPage.PREVIEW);
    }

    /** Later, the close button, Back on the first page and Done: the assistant does not return by itself. */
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

    private OnboardingStep currentStep() {
        if (single != null) return single;
        return page == SetupPage.PERMISSIONS ? permissions : null;
    }

    boolean isShowing(OnboardingStep step) {
        return !isDestroyed() && currentStep() == step;
    }

    // ---- Pages ------------------------------------------------------------------------------------

    private void showPage(SetupPage target) {
        boolean television = TelevisionUi.isTelevision(this) && single == null;
        if (television && page != target) {
            String focus = focusedPageTag();
            if (focus != null) televisionPageFocus.put(page, focus);
        }
        page = target;
        if (draft != null && target.ordinal() > SetupPage.HELP_COMPUTER.ordinal()
                && target != SetupPage.DONE) {
            draft.page = target;
            draft.save(this);
        }
        // #904: a "Show" belongs to the page it was chosen on; no page inherits another's reveal.
        KeepADBPrivacy.concealAll(this);
        scroll.scrollTo(0, 0);
        drawPage();
        if (television) {
            View previousFocus = findTaggedFocus(pageContent, televisionPageFocus.get(target));
            if (previousFocus != null) {
                previousFocus.requestFocusFromTouch();
            } else {
                TelevisionUi.focusFirstControl(pageContent);
            }
        }
        announcePage();
    }

    private void drawPage() {
        pageContent.removeAllViews();
        if (single != null) {
            drawSingleStep();
        } else {
            pageRoot.setComparisonPage(page == SetupPage.START && AdaptiveWidth.twoColumns(this));
            headerTitle.setText(draft == null || page.ordinal() <= SetupPage.HELP_COMPUTER.ordinal()
                    ? R.string.onboarding_title : draft.goal.titleRes);
            // The mark stands above the title (#791).
            findViewById(R.id.onboarding_page_icon).setVisibility(
                    page == SetupPage.START ? View.VISIBLE : View.GONE);
            pageTitle.setText(SetupPages.titleOf(page));
            int question = SetupPages.questionOf(page);
            pageQuestion.setVisibility(question == 0 ? View.GONE : View.VISIBLE);
            if (question != 0) pageQuestion.setText(question);
            if (page == SetupPage.DONE && !OnboardingPermissions.isSystemPermissionGranted(this)) {
                // #1331: nothing KeepADB does works yet, so the setup is not called complete.
                pageTitle.setText(R.string.onboarding_summary_title_incomplete);
                pageQuestion.setVisibility(View.VISIBLE);
                pageQuestion.setText(getString(R.string.onboarding_summary_system_missing,
                        getString(R.string.onboarding_permissions_title)));
            }
            shown = deviceState();
            fillPage();
            updateProgress();
        }
        updateButtons();
        bottomBar.applyOrder();
    }

    private void fillPage() {
        switch (page) {
            case START:
                fillStart();
                break;
            case HELP:
                pages.addHelp(pageContent);
                break;
            case HELP_COMPUTER:
                pages.addHelpComputer(pageContent);
                break;
            case PAIRED:
                pages.addPaired(pageContent, draft);
                break;
            case SESSION:
                pages.addSession(pageContent, draft);
                break;
            case DURATION:
                pages.addDuration(pageContent, draft);
                break;
            case LEVEL:
                pages.addLevel(pageContent, draft);
                break;
            case INTEGRATION:
                pages.addIntegration(pageContent, draft);
                break;
            case PERMISSIONS:
                permissions.limitTo(draft.permissions(this),
                        draft.session == SetupGoal.Session.RECOVERY);
                permissions.build(this, pageContent);
                break;
            case TRUST:
                pages.addTrust(pageContent, draft);
                break;
            case PREVIEW:
                pages.addPreview(pageContent, draft, new SetupPlan(this, draft),
                        preview -> previewShown = preview);
                break;
            case DONE:
                pages.addDone(pageContent, draft, startFailed, failed, resultTab, tab -> resultTab = tab);
                break;
            default: // KEEP_ALIVE_NOTE is its text
        }
    }

    private void fillStart() {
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
        // #958: everyone passes this page on a first start, including with "Later".
        pageContent.addView(OnboardingRows.securityAdviceRow(this));
        if (!KeepADBOnboarding.lessSecure(this).isEmpty()) {
            pageContent.addView(OnboardingRows.adviceRow(this,
                    getString(R.string.onboarding_intro_less_secure)));
        }
        pages.addStart(pageContent, () -> backupController.startImport());
        // #904: the privacy switches sit here, before any page shows a network name or an address.
        // They write at once. #958: collapsed to one row that opens in place.
        privacyRow = OnboardingPrivacyRow.create(this, privacyExpanded,
                () -> privacyExpanded = privacyRow.isExpanded());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        pageContent.addView(privacyRow.view(), params);
    }

    private void drawSingleStep() {
        pageRoot.setComparisonPage(single.id == KeepADBOnboarding.Step.KEEP_ALIVE
                || single.id == KeepADBOnboarding.Step.PROTECTION);
        findViewById(R.id.onboarding_page_icon).setVisibility(View.GONE);
        headerCounter.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        headerTitle.setText(single.titleRes);
        headerTitle.setAccessibilityHeading(true);
        pageTitle.setVisibility(View.GONE);
        pageQuestion.setText(single.questionRes);
        single.build(this, pageContent);
    }

    /** Redraws only what depends on the device and only if it changed, so the focus stays. */
    private void refreshPage() {
        if (single != null || draft == null) return;
        boolean same = page == SetupPage.PREVIEW
                ? new SetupPlan(this, draft).preview(draft.excluded).equals(previewShown)
                : deviceState().equals(shown);
        if (same) updateButtons();
        else drawPage();
    }

    /** What the page shows of the device itself and not of the answers. */
    private List<String> deviceState() {
        if (page == SetupPage.DONE) return pages.observed(draft, startFailed);
        if (page != SetupPage.TRUST) return List.of();
        KeepADBNetworkIdentity identity = KeepADBNetworkIdentity.current(this);
        return identity.isKnown()
                ? List.of(identity.bssid, KeepADBNetworkTrustPrompt.labelFor(identity),
                        String.valueOf(identity.securityTier), String.valueOf(SetupDraft.canConfirmTrust(this, identity)))
                : List.of("");
    }

    private void updateButtons() {
        boolean first = page == SetupPage.START;
        boolean chooses = page.ordinal() <= SetupPage.HELP_COMPUTER.ordinal();
        backButton.setVisibility(single != null || first || page == SetupPage.DONE
                ? View.GONE : View.VISIBLE);
        secondaryButton.setVisibility(single == null && first ? View.VISIBLE : View.GONE);
        secondaryButton.setText(R.string.onboarding_later);
        nextButton.setVisibility(single == null && chooses ? View.GONE : View.VISIBLE);
        boolean preview = single == null && page == SetupPage.PREVIEW;
        boolean applies = preview && previewShown.writes();
        bottomBar.setNextPrimary(!preview || applies);
        if (single != null || page == SetupPage.DONE) {
            nextButton.setText(R.string.onboarding_done);
            return;
        }
        if (chooses) return;
        nextButton.setEnabled(page.isAnswered(this, draft));
        boolean starts = draft.goal == SetupGoal.ONLY
                && page.next(this, draft) == SetupPage.DONE && KeepADB.hasPermission(this);
        // Without a selected change there is nothing to apply, only the last page to go to.
        nextButton.setText(applies ? R.string.purpose_apply
                : starts ? R.string.purpose_change_start : R.string.onboarding_next);
    }

    /** The pages of the purpose as far as the answers settle them. */
    private List<SetupPage> steps() {
        List<SetupPage> steps = new ArrayList<>();
        for (SetupPage step = SetupPage.START.next(this, draft); step != SetupPage.DONE;
                step = step.next(this, draft)) {
            steps.add(step);
        }
        return steps;
    }

    private void updateProgress() {
        int current = draft == null ? 0 : steps().indexOf(page) + 1;
        headerCounter.setVisibility(current == 0 ? View.GONE : View.VISIBLE);
        progress.setVisibility(current == 0 ? View.GONE : View.VISIBLE);
        if (current == 0) return;
        int count = steps().size();
        headerCounter.setText(getString(R.string.onboarding_step_counter, current, count));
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
        int current = single != null || draft == null ? 0 : steps().indexOf(page) + 1;
        if (current > 0) {
            title = getString(R.string.onboarding_pane_title, current, steps().size(), title);
        }
        pageRoot.setAccessibilityPaneTitle(title);
        View target = pageTitle.getVisibility() == View.VISIBLE ? pageTitle : headerTitle;
        target.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    private int dp(int value) {
        return KeepADBUiKit.dp(this, value);
    }
}
