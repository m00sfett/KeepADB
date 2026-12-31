package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Central settings screen for KeepADB options (Keep-Alive, Language, Webhook, etc.). */
public class SettingsActivity extends Activity {
    /**
     * #763: formerly the request to expand the force-mode row of the Network card. The card is the
     * Protection page since #959 ({@link ProtectionActivity#EXTRA_FOCUS_FORCE}); a stale
     * notification of an older version that still carries this extra is forwarded there.
     */
    public static final String EXTRA_FOCUS_FORCE = "focus_force";
    /**
     * #801: formerly the request to expand the Network card at its protection level row. Since
     * #959 it is forwarded to {@link ProtectionActivity#EXTRA_FOCUS_LEVEL}, like the other two
     * extras of the former card.
     */
    public static final String EXTRA_FOCUS_NETWORK = "focus_network";
    public static final String EXTRA_FOCUS_DETAILS = "focus_notification_details";
    public static final String EXTRA_FOCUS_WEBHOOK = "focus_webhook";
    /** #891/#893: the webhook alert's "Battery tips" action lands on the VPN battery hint. */
    public static final String EXTRA_FOCUS_WEBHOOK_VPN_HINT = "focus_webhook_vpn_hint";
    public static final String EXTRA_FOCUS_MISC = "focus_misc";
    /** #941: expands and scrolls to the Privacy card (eye long-press menu, home menu). */
    public static final String EXTRA_FOCUS_PRIVACY = "focus_privacy";
    /** #940: expands and scrolls to the Diagnostics and Maintenance card (home menu). */
    public static final String EXTRA_FOCUS_DIAGNOSTICS = "focus_diagnostics";
    /** #999: opens the Automation card, the plugin edit screen links here while it is off. */
    public static final String EXTRA_FOCUS_AUTOMATION = "focus_automation";
    /** #1069: opens the Fixed TCP port card (pairing and teardown-warning notifications). */
    public static final String EXTRA_FOCUS_FIXED_PORT = "focus_fixed_port";
    /** #1120: opens the Computer pairings card (its warning card and the endpoint hint). */
    public static final String EXTRA_FOCUS_PAIRING_TIMEOUT = "focus_pairing_timeout";
    /** #1268: shows the "Reset App" dialog (the notification of a running reset). */
    static final String EXTRA_SHOW_RESET = "show_reset";
    /** Formerly the heading of the Network card; since #959 it opens the Protection page. */
    public static final String EXTRA_FOCUS_NETWORK_CARD = "focus_network_card";
    private static final String STATE_CONSUMED_FOCUS = "settings_consumed_focus";
    private static final String STATE_EXPANDED_CARDS = "settings_expanded_cards";
    private static final String STATE_STARTED_ONLY_TO_FORWARD = "settings_started_only_to_forward";
    /** True when this instance was started only to forward an old extra to the Protection page. */
    private boolean startedOnlyToForward;
    private final java.util.ArrayList<String> consumedFocus = new java.util.ArrayList<>();
    /**
     * #672: flag for the language dialog showing at the time of a {@code recreate()} (rotation).
     * The reset-app dialog keeps its own state in {@link KeepADBResetDialog}. The Bundle keys of the feedback
     * report dialog are owned by {@link KeepADBDiagnosticsController} (#698); those of the
     * background-location dialog by {@link KeepADBNetworkCard}, on the Protection page (#959).
     */
    static final String STATE_LANGUAGE_SELECTION_SHOWING = "settings_language_selection_showing";

    private ScrollView scrollView;

    private SettingsConnectionPage connectionPage;
    private SettingsTimerPage timerPage;
    private SettingsWebhookPage webhookPage;
    private SettingsDiagnosticsPage diagnosticsPage;
    private SettingsHelpPage helpPage;
    /** #1441: every topic, in the order in which they are redrawn and restored. */
    private SettingsPage[] pages;
    private TextView protectionSummary;

    private static final String CARD_COLLAPSED_SYMBOL = "+";
    private static final String CARD_EXPANDED_SYMBOL = "−";

    // Card expansion lives in the view tree and, across a rotation or unfold (#1336), in the
    // instance state; it is never stored, so opening Settings starts cards collapsed.
    // The permission notice remains visible when applicable, while the version entry is static.
    private static final int[][] COLLAPSIBLE_CARDS = {
            {R.id.settings_webhook_header, R.id.settings_webhook_body, R.id.settings_webhook_arrow},
            {R.id.settings_automation_header, R.id.settings_automation_body,
                    R.id.settings_automation_arrow},
            {R.id.settings_pairing_header, R.id.settings_pairing_body,
                    R.id.settings_pairing_arrow},
            {R.id.settings_fixed_port_header, R.id.settings_fixed_port_body,
                    R.id.settings_fixed_port_arrow},
            {R.id.settings_privacy_header, R.id.settings_privacy_body,
                    R.id.settings_privacy_arrow},
            {R.id.settings_misc_header, R.id.settings_misc_body, R.id.settings_misc_arrow},
            {R.id.settings_backup_header, R.id.settings_backup_body, R.id.settings_backup_arrow},
            {R.id.settings_diagnostics_header, R.id.settings_diagnostics_body, R.id.settings_diagnostics_arrow},
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBTheme.wrapScreen(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startedOnlyToForward = savedInstanceState != null
                ? savedInstanceState.getBoolean(STATE_STARTED_ONLY_TO_FORWARD, false)
                : getIntent().hasExtra(EXTRA_FOCUS_FORCE)
                        || getIntent().hasExtra(EXTRA_FOCUS_NETWORK)
                        || getIntent().hasExtra(EXTRA_FOCUS_NETWORK_CARD);
        setContentView(R.layout.activity_settings);
        // #324: keep header and content clear of the system bars and the keyboard under forced
        // edge-to-edge.
        KeepADBWindowInsets.apply(
                getWindow(),
                findViewById(R.id.header_bar),
                findViewById(R.id.settings_scroll_view));

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        // #725: same eye as on the main view; refresh() redraws the masked card and webhook.
        KeepADBPrivacyToggle.bind(this, this::refresh);
        scrollView = findViewById(R.id.settings_scroll_view);

        // #471: wire every card's header to toggle its own body, independently of the others.
        for (int[] card : COLLAPSIBLE_CARDS) {
            bindCollapsibleCard(card[0], card[1], card[2]);
        }
        // #1336: here, before the framework restores the focus and the scroll position, which
        // both need the expanded content.
        if (savedInstanceState != null) restoreExpandedCards(savedInstanceState);

        // #959: the Protection page holds the former Network card; the level is chosen there.
        protectionSummary = findViewById(R.id.settings_protection_summary);
        findViewById(R.id.settings_protection_row).setOnClickListener(v ->
                startActivity(ProtectionActivity.intent(this)));

        connectionPage = new SettingsConnectionPage(this);
        timerPage = new SettingsTimerPage(this);
        webhookPage = new SettingsWebhookPage(this);
        diagnosticsPage = new SettingsDiagnosticsPage(this, webhookPage::reloadFromPreferences);
        helpPage = new SettingsHelpPage(this);
        pages = new SettingsPage[]{connectionPage, timerPage, new SettingsProfilesPage(this),
                new SettingsAutomationPage(this), webhookPage, new SettingsHomePage(this),
                new SettingsNotificationsPage(this), new SettingsPrivacyPage(this),
                new SettingsAppearancePage(this), diagnosticsPage, helpPage};

        if (savedInstanceState != null) {
            java.util.ArrayList<String> restoredFocus =
                    savedInstanceState.getStringArrayList(STATE_CONSUMED_FOCUS);
            if (restoredFocus != null) consumedFocus.addAll(restoredFocus);
            for (SettingsPage page : pages) page.restore(savedInstanceState);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepADBPrivacyToggle.update(this);
        for (SettingsPage page : pages) page.onResume();
        refresh();

        // #959: the three extras of the former Network card lead to the Protection page. Current
        // senders open it directly; these only come from a notification an older version posted.
        boolean forwarded = false;
        if (consumeFocus(EXTRA_FOCUS_FORCE)) {
            startActivity(ProtectionActivity.forceIntent(this));
            forwarded = true;
        }
        if (consumeFocus(EXTRA_FOCUS_NETWORK)) {
            startActivity(ProtectionActivity.levelIntent(this));
            forwarded = true;
        }
        if (consumeFocus(EXTRA_FOCUS_NETWORK_CARD)) {
            startActivity(ProtectionActivity.intent(this));
            forwarded = true;
        }
        // Back from the Protection page then returns to where the user came from, not to a
        // Settings page they never asked for.
        if (forwarded && startedOnlyToForward) {
            finish();
            return;
        }
        if (consumeFocus(EXTRA_FOCUS_WEBHOOK)) {
            focusCard(R.id.settings_webhook_header, R.id.settings_webhook_body,
                    R.id.settings_webhook_arrow);
            // #966: the card header, not the URL field. Focusing the EditText raises the
            // keyboard over the section the user came to read; typing starts with a tap on it.
            focusWarningTarget(findViewById(R.id.settings_webhook_header));
        }
        if (consumeFocus(EXTRA_FOCUS_WEBHOOK_VPN_HINT)) {
            focusCard(R.id.settings_webhook_header, R.id.settings_webhook_body,
                    R.id.settings_webhook_arrow);
            // Hidden while the webhook is off; the expanded section is the target then.
            View hint = findViewById(R.id.settings_webhook_vpn_hint);
            if (hint.getVisibility() == View.VISIBLE) {
                focusWarningTarget(findViewById(R.id.settings_webhook_vpn_hint_text));
            }
        }
        if (consumeFocus(EXTRA_FOCUS_DETAILS)) {
            focusPrivacyCard();
            focusWarningTarget(findViewById(R.id.privacy_switch_notifications));
        }
        if (consumeFocus(EXTRA_FOCUS_PRIVACY)) {
            focusPrivacyCard();
        }
        if (consumeFocus(EXTRA_FOCUS_AUTOMATION)) {
            focusCard(R.id.settings_automation_header, R.id.settings_automation_body,
                    R.id.settings_automation_arrow);
        }
        if (consumeFocus(EXTRA_FOCUS_DIAGNOSTICS)) {
            focusCard(R.id.settings_diagnostics_header, R.id.settings_diagnostics_body,
                    R.id.settings_diagnostics_arrow);
        }
        if (consumeFocus(EXTRA_FOCUS_PAIRING_TIMEOUT)) {
            focusCard(R.id.settings_pairing_header, R.id.settings_pairing_body,
                    R.id.settings_pairing_arrow);
        }
        if (consumeFocus(EXTRA_FOCUS_FIXED_PORT)) {
            focusCard(R.id.settings_fixed_port_header, R.id.settings_fixed_port_body,
                    R.id.settings_fixed_port_arrow);
        }
        if (consumeFocus(EXTRA_SHOW_RESET)) diagnosticsPage.showReset();
        if (consumeFocus(EXTRA_FOCUS_MISC)) {
            focusCard(R.id.settings_misc_header, R.id.settings_misc_body,
                    R.id.settings_misc_arrow);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (SettingsPage page : pages) page.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (!diagnosticsPage.onActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(STATE_CONSUMED_FOCUS, new java.util.ArrayList<>(consumedFocus));
        outState.putBoolean(STATE_STARTED_ONLY_TO_FORWARD, startedOnlyToForward);
        java.util.ArrayList<Integer> expandedCards = new java.util.ArrayList<>();
        for (int[] card : COLLAPSIBLE_CARDS) {
            if (findViewById(card[1]).getVisibility() == View.VISIBLE) expandedCards.add(card[0]);
        }
        outState.putIntegerArrayList(STATE_EXPANDED_CARDS, expandedCards);
        for (SettingsPage page : pages) page.save(outState);
    }

    @Override
    protected void onDestroy() {
        for (SettingsPage page : pages) page.destroy();
        super.onDestroy();
    }

    static String resolveWebhookDraft(String savedUrl, String currentDraft, boolean hasCurrentDraft) {
        if (hasCurrentDraft) {
            return currentDraft == null ? "" : currentDraft;
        }
        return savedUrl == null ? "" : savedUrl;
    }

    private boolean consumeFocus(String extra) {
        if (!getIntent().hasExtra(extra)) return false;
        getIntent().removeExtra(extra);
        if (consumedFocus.contains(extra)) return false;
        consumedFocus.add(extra);
        return true;
    }

    /** #941: expands the Privacy card and scrolls to it (also the eye menu's link on this page). */
    void focusPrivacyCard() {
        focusCard(R.id.settings_privacy_header, R.id.settings_privacy_body,
                R.id.settings_privacy_arrow);
    }

    private void focusCard(int headerId, int bodyId, int arrowId) {
        View header = findViewById(headerId);
        setCardExpanded(this, header, findViewById(bodyId), findViewById(arrowId), true);
        scrollView.post(() -> {
            android.graphics.Rect rect = new android.graphics.Rect();
            header.getDrawingRect(rect);
            scrollView.offsetDescendantRectToMyCoords(header, rect);
            scrollView.smoothScrollTo(0, rect.top);
            header.requestFocus();
        });
    }

    private void focusWarningTarget(View target) {
        if (target == null) return;
        target.post(() -> {
            android.graphics.Rect rect = new android.graphics.Rect();
            target.getDrawingRect(rect);
            scrollView.offsetDescendantRectToMyCoords(target, rect);
            scrollView.smoothScrollTo(0, rect.top);
            ReviewTargetFocus.request(target);
        });
    }

    /**
     * #471: wires one settings card's header to independently toggle its body's visibility
     * (and flip the +/− arrow to match) on click. See {@link #COLLAPSIBLE_CARDS} for how long
     * this expand state lives.
     */
    private void bindCollapsibleCard(int headerId, int bodyId, int arrowId) {
        View header = findViewById(headerId);
        View body = findViewById(bodyId);
        TextView arrow = findViewById(arrowId);
        setCardExpanded(this, header, body, arrow, body.getVisibility() == View.VISIBLE);
        header.setOnClickListener(v -> setCardExpanded(
                this, header, body, arrow, body.getVisibility() != View.VISIBLE));
    }

    private void restoreExpandedCards(Bundle state) {
        java.util.ArrayList<Integer> expandedCards = state.getIntegerArrayList(STATE_EXPANDED_CARDS);
        if (expandedCards == null) return;
        for (int[] card : COLLAPSIBLE_CARDS) {
            if (expandedCards.contains(card[0])) {
                setCardExpanded(this, findViewById(card[0]), findViewById(card[1]),
                        findViewById(card[2]), true);
            }
        }
    }

    /**
     * Renders one collapsible card header, body and arrow so every card announces and shows its
     * state alike.
     */
    static void setCardExpanded(Activity activity, View header, View body, TextView arrow,
                                boolean expanded) {
        // TalkBack: announce the expanded/collapsed state like the Wi-Fi-name section header (#655).
        header.setStateDescription(activity.getString(expanded
                ? R.string.card_state_expanded : R.string.card_state_collapsed));
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        arrow.setText(expanded ? CARD_EXPANDED_SYMBOL : CARD_COLLAPSED_SYMBOL);
    }

    /** Opens a web link; devices without a browser get a neutral toast instead of a crash. */
    void openWebLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.settings_no_browser_found, Toast.LENGTH_SHORT).show();
        }
    }

    AlertDialog getActiveResetAppDialog() {
        return diagnosticsPage.getResetDialog();
    }

    AlertDialog getActiveBackupDialog() {
        return diagnosticsPage.getBackupDialog();
    }

    AlertDialog getFixedPortDialogForTesting() {
        return connectionPage.getFixedPortDialog();
    }

    AlertDialog getActiveIssueReportDialog() {
        return helpPage.getIssueReportDialog();
    }

    /** Test hook (#1047): the default-duration choice while it is open, or null. */
    AlertDialog getActiveTimerDefaultDialog() {
        return timerPage.getActiveDefaultDialog();
    }

    void refresh() {
        KeepADBWarningState.observe(this);
        for (SettingsPage page : pages) page.refresh();
        // #959: the one Protection row; the page itself is drawn by ProtectionActivity.
        protectionSummary.setText(KeepADBProtectionSummary.text(this));
    }
}
