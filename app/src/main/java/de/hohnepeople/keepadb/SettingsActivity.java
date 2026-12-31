package de.hohnepeople.keepadb;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/**
 * The settings (#1441): an overview with one row per topic of {@link KeepADBSettingsCatalog}, each
 * with its current value, and one {@link SettingsPage} behind each row. All pages live in this one
 * activity, so drafts, dialogs and the scroll container survive a change of page and a rotation.
 */
public class SettingsActivity extends Activity {
    /**
     * #763: opens the Keep-Alive page at the force mode. Only a notification of an older version
     * still carries it; current senders go through {@link ProtectionActivity#forceIntent}.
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
    /** Formerly the "Other" card; its content is spread over the topics, so it opens the overview. */
    public static final String EXTRA_FOCUS_MISC = "focus_misc";
    /** #941: opens the Privacy page (eye long-press menu, home menu). */
    public static final String EXTRA_FOCUS_PRIVACY = "focus_privacy";
    /** #940: opens the Diagnostics and Maintenance page (home menu). */
    public static final String EXTRA_FOCUS_DIAGNOSTICS = "focus_diagnostics";
    /** #999: opens the Automation page, the plugin edit screen links here while it is off. */
    public static final String EXTRA_FOCUS_AUTOMATION = "focus_automation";
    /** #1069: opens the fixed TCP port (pairing and teardown-warning notifications). */
    public static final String EXTRA_FOCUS_FIXED_PORT = "focus_fixed_port";
    /** #1120: opens the computer pairings (their warning card and the endpoint hint). */
    public static final String EXTRA_FOCUS_PAIRING_TIMEOUT = "focus_pairing_timeout";
    /** #1268: shows the "Reset App" dialog (the notification of a running reset). */
    static final String EXTRA_SHOW_RESET = "show_reset";
    /** Formerly the heading of the Network card; since #959 it opens the Protection page. */
    public static final String EXTRA_FOCUS_NETWORK_CARD = "focus_network_card";
    /** #1441: the ID of a catalog entry; opens its page at its control. */
    static final String EXTRA_ENTRY = "settings_entry";
    private static final String STATE_CONSUMED_FOCUS = "settings_consumed_focus";
    private static final String STATE_TRAIL = "settings_trail";
    private static final String STATE_OVERVIEW_SCROLL = "settings_overview_scroll";
    private static final String STATE_STARTED_ONLY_TO_FORWARD = "settings_started_only_to_forward";
    /** The overview's place in {@link #trail}; no topic has an empty ID. */
    private static final String OVERVIEW = "";

    /** True when this instance was started only to forward an old extra to the Protection page. */
    private boolean startedOnlyToForward;
    private final ArrayList<String> consumedFocus = new ArrayList<>();
    /**
     * #672: flag for the language dialog showing at the time of a {@code recreate()} (rotation).
     * Every other dialog keeps its state in the class that shows it.
     */
    static final String STATE_LANGUAGE_SELECTION_SHOWING = "settings_language_selection_showing";

    /**
     * The pages the user came through, the visible one last. An entry point from outside starts
     * with its topic instead of the overview, so Back returns to where the user came from (S-4).
     */
    private final ArrayList<String> trail = new ArrayList<>(List.of(OVERVIEW));
    private int overviewScroll;
    private ScrollView scrollView;
    private TextView title;
    private View overview;
    private View permissionPanel;
    /** Every topic that has its page here, in catalog order. */
    private final Map<String, SettingsPage> pages = new LinkedHashMap<>();
    private final Map<Catalog.Topic, KeepADBValueRow> rows = new LinkedHashMap<>();

    /** The page and control of a catalog entry that lives in the settings. */
    static Intent entryIntent(Context context, String entryId) {
        return new Intent(context, SettingsActivity.class).putExtra(EXTRA_ENTRY, entryId);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBTheme.wrapScreen(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startedOnlyToForward = savedInstanceState != null
                ? savedInstanceState.getBoolean(STATE_STARTED_ONLY_TO_FORWARD, false)
                : getIntent().hasExtra(EXTRA_FOCUS_NETWORK)
                        || getIntent().hasExtra(EXTRA_FOCUS_NETWORK_CARD);
        setContentView(R.layout.activity_settings);
        // #324: keep header and content clear of the system bars and the keyboard under forced
        // edge-to-edge.
        KeepADBWindowInsets.apply(
                getWindow(),
                findViewById(R.id.header_bar),
                findViewById(R.id.settings_scroll_view));

        findViewById(R.id.btn_back).setOnClickListener(v -> back());
        // #725: same eye as on the main view; refresh() redraws what it masks.
        KeepADBPrivacyToggle.bind(this, this::refresh);
        scrollView = findViewById(R.id.settings_scroll_view);
        title = findViewById(R.id.settings_title);
        overview = findViewById(R.id.settings_overview);
        permissionPanel = findViewById(R.id.settings_permission_panel);
        buildOverviewAndPages();

        // Before the framework restores the focus and the scroll position (#1336), which both need
        // the right page to be visible.
        if (savedInstanceState != null) {
            ArrayList<String> restoredFocus =
                    savedInstanceState.getStringArrayList(STATE_CONSUMED_FOCUS);
            if (restoredFocus != null) consumedFocus.addAll(restoredFocus);
            ArrayList<String> restoredTrail = savedInstanceState.getStringArrayList(STATE_TRAIL);
            if (restoredTrail != null) {
                // An update may have removed a topic in the meantime.
                restoredTrail.removeIf(id -> !OVERVIEW.equals(id) && !pages.containsKey(id));
                if (!restoredTrail.isEmpty()) {
                    trail.clear();
                    trail.addAll(restoredTrail);
                }
            }
            overviewScroll = savedInstanceState.getInt(STATE_OVERVIEW_SCROLL);
            for (SettingsPage page : pages.values()) page.restore(savedInstanceState);
        }
        showCurrent();
    }

    /** One heading and one panel of rows per group, and the hidden page of every topic. */
    private void buildOverviewAndPages() {
        LinearLayout groups = findViewById(R.id.settings_groups);
        ViewGroup container = findViewById(R.id.settings_pages);
        for (Catalog.Group group : KeepADBSettingsCatalog.CATALOG.groups) {
            TextView heading = KeepADBUiKit.text(this, getString(group.titleRes), 14, R.color.ui_mut);
            heading.setAccessibilityHeading(true);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = KeepADBUiKit.dp(this, 16);
            params.bottomMargin = KeepADBUiKit.dp(this, 8);
            groups.addView(heading, params);
            LinearLayout panel = KeepADBUiKit.panel(this, R.drawable.bg_panel);
            // The rows bring their own side padding.
            int inset = KeepADBUiKit.dp(this, 2);
            panel.setPadding(inset, inset, inset, inset);
            groups.addView(panel);
            for (Catalog.Topic topic : group.topics) {
                KeepADBValueRow row = new KeepADBValueRow(this, getString(topic.titleRes),
                        v -> openTopic(topic.id));
                panel.addView(row);
                rows.put(topic, row);
                SettingsPage page = KeepADBSettingsCatalog.createPage(this, container, topic);
                if (page != null) pages.put(topic.id, page);
            }
        }
    }

    /** Opens the page of a topic; the current page stays on the way back. */
    void openTopic(String topicId) {
        if (!pages.containsKey(topicId)) {
            // Its page is a screen of its own.
            for (Catalog.Topic topic : rows.keySet()) {
                if (topic.id.equals(topicId)) {
                    startActivity(topic.entries.get(0).page.intent(this));
                }
            }
            return;
        }
        if (currentTopic().equals(topicId)) return;
        if (currentTopic().equals(OVERVIEW)) overviewScroll = scrollView.getScrollY();
        trail.add(topicId);
        showCurrent();
        scrollView.scrollTo(0, 0);
        focusForScreenReader(title);
    }

    /** Opens the page of a catalog entry at its control; an ID that no longer exists is ignored. */
    void openEntry(String entryId) {
        Catalog.Entry entry = KeepADBSettingsCatalog.CATALOG.entry(entryId);
        if (entry == null) return;
        Intent intent = entry.page.intent(this);
        if (!intent.hasExtra(EXTRA_ENTRY)) {
            startActivity(intent);
            return;
        }
        openTopic(KeepADBSettingsCatalog.CATALOG.topicOf(entry).id);
        focusEntry(entry);
    }

    /** The same for an entry point from outside: Back then leaves the settings. */
    private void startAtTopic(String topicId) {
        trail.clear();
        trail.add(topicId);
        showCurrent();
        focusForScreenReader(title);
    }

    /** One page back; false on the first one. */
    private boolean goBack() {
        if (trail.size() < 2) return false;
        String left = trail.remove(trail.size() - 1);
        showCurrent();
        if (currentTopic().equals(OVERVIEW)) {
            int target = overviewScroll;
            scrollView.post(() -> scrollView.scrollTo(0, target));
            View row = topicRow(left);
            if (row != null) focusForScreenReader(row);
        } else {
            scrollView.scrollTo(0, 0);
            focusForScreenReader(title);
        }
        return true;
    }

    private void back() {
        if (!goBack()) finish();
    }

    @Override
    public void onBackPressed() {
        if (!goBack()) super.onBackPressed();
    }

    /** The ID of the visible topic, empty on the overview. */
    String currentTopic() {
        return trail.get(trail.size() - 1);
    }

    /** The overview's row of a topic, or null. */
    KeepADBValueRow topicRow(String topicId) {
        for (Map.Entry<Catalog.Topic, KeepADBValueRow> row : rows.entrySet()) {
            if (row.getKey().id.equals(topicId)) return row.getValue();
        }
        return null;
    }

    /** The page of a topic, or null for a topic with a screen of its own. */
    SettingsPage page(String topicId) {
        return pages.get(topicId);
    }

    private void showCurrent() {
        String current = currentTopic();
        overview.setVisibility(current.equals(OVERVIEW) ? View.VISIBLE : View.GONE);
        title.setText(R.string.title_settings);
        for (Map.Entry<String, SettingsPage> entry : pages.entrySet()) {
            entry.getValue().setShown(entry.getKey().equals(current));
        }
        for (Catalog.Topic topic : rows.keySet()) {
            if (topic.id.equals(current)) title.setText(topic.titleRes);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepADBPrivacyToggle.update(this);
        for (SettingsPage page : pages.values()) page.onResume();
        refresh();

        // #959: two extras of the former Network card lead to the Protection page. Current
        // senders open it directly; these only come from a notification an older version posted.
        boolean forwarded = false;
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
        // #966: the page title takes the focus, not the URL field. Focusing the EditText raises the
        // keyboard over the page the user came to read; typing starts with a tap on it.
        if (consumeFocus(EXTRA_FOCUS_WEBHOOK)) startAtTopic("webhook");
        if (consumeFocus(EXTRA_FOCUS_WEBHOOK_VPN_HINT)) {
            startAtTopic("webhook");
            // Hidden while the webhook is off; the page itself is the target then.
            focusTarget(findViewById(R.id.settings_webhook_vpn_hint_text));
        }
        if (consumeFocus(EXTRA_FOCUS_DETAILS)) {
            startAtTopic("privacy");
            focusTarget(findViewById(R.id.privacy_switch_notifications));
        }
        if (consumeFocus(EXTRA_FOCUS_PRIVACY)) startAtTopic("privacy");
        if (consumeFocus(EXTRA_FOCUS_AUTOMATION)) startAtTopic("automation");
        if (consumeFocus(EXTRA_FOCUS_DIAGNOSTICS)) startAtTopic("diagnostics");
        if (consumeFocus(EXTRA_FOCUS_PAIRING_TIMEOUT)) {
            startAtTopic("connection");
            focusTarget(findViewById(R.id.settings_pairing_header));
        }
        if (consumeFocus(EXTRA_FOCUS_FIXED_PORT)) {
            startAtTopic("connection");
            focusTarget(findViewById(R.id.settings_fixed_port_header));
        }
        if (consumeFocus(EXTRA_SHOW_RESET)) {
            startAtTopic("diagnostics");
            diagnosticsPage().showReset();
        }
        if (consumeFocus(EXTRA_FOCUS_FORCE)) startAtEntry("keep_alive.force");
        consumeFocus(EXTRA_FOCUS_MISC);
        String entryId = getIntent().getStringExtra(EXTRA_ENTRY);
        if (consumeFocus(EXTRA_ENTRY)) startAtEntry(entryId);
    }

    private void startAtEntry(String entryId) {
        Catalog.Entry entry = KeepADBSettingsCatalog.CATALOG.entry(entryId);
        if (entry == null) return;
        String topicId = KeepADBSettingsCatalog.CATALOG.topicOf(entry).id;
        if (!pages.containsKey(topicId)) return;
        startAtTopic(topicId);
        focusEntry(entry);
    }

    private void focusEntry(Catalog.Entry entry) {
        int id = entry.anchorId;
        // #763: the force mode is a group; the button that fits its state takes the focus.
        if (id == R.id.settings_force_panel) {
            id = KeepADBForceMode.isActive(this)
                    ? R.id.settings_force_end : R.id.settings_force_activate;
        }
        focusTarget(findViewById(id));
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (SettingsPage page : pages.values()) page.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (!diagnosticsPage().onActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList(STATE_CONSUMED_FOCUS, new ArrayList<>(consumedFocus));
        outState.putStringArrayList(STATE_TRAIL, new ArrayList<>(trail));
        outState.putInt(STATE_OVERVIEW_SCROLL, overviewScroll);
        outState.putBoolean(STATE_STARTED_ONLY_TO_FORWARD, startedOnlyToForward);
        for (SettingsPage page : pages.values()) page.save(outState);
    }

    @Override
    protected void onDestroy() {
        for (SettingsPage page : pages.values()) page.destroy();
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

    /** Scrolls to a control and gives it the focus; one that is hidden right now is left alone. */
    private void focusTarget(View target) {
        if (target == null) return;
        target.post(() -> {
            if (!target.isShown()) return;
            android.graphics.Rect rect = new android.graphics.Rect();
            target.getDrawingRect(rect);
            scrollView.offsetDescendantRectToMyCoords(target, rect);
            scrollView.smoothScrollTo(0, rect.top);
            ReviewTargetFocus.request(target);
        });
    }

    /** Without a screen reader this does nothing, so a touch user sees no focus ring. */
    private static void focusForScreenReader(View target) {
        target.post(() -> target.performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null));
    }

    /** Opens a web link; devices without a browser get a neutral toast instead of a crash. */
    void openWebLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.settings_no_browser_found, Toast.LENGTH_SHORT).show();
        }
    }

    private SettingsDiagnosticsPage diagnosticsPage() {
        return (SettingsDiagnosticsPage) page("diagnostics");
    }

    AlertDialog getActiveResetAppDialog() {
        return diagnosticsPage().getResetDialog();
    }

    AlertDialog getActiveBackupDialog() {
        return diagnosticsPage().getBackupDialog();
    }

    AlertDialog getFixedPortDialogForTesting() {
        return ((SettingsConnectionPage) page("connection")).getFixedPortDialog();
    }

    AlertDialog getActiveIssueReportDialog() {
        return ((SettingsHelpPage) page("help")).getIssueReportDialog();
    }

    /** Test hook (#1047): the default-duration choice while it is open, or null. */
    AlertDialog getActiveTimerDefaultDialog() {
        return ((SettingsTimerPage) page("timer")).getActiveDefaultDialog();
    }

    /** After a settings import (#1001): input that is not saved yet follows the imported values. */
    void onSettingsImported() {
        for (SettingsPage page : pages.values()) page.onSettingsImported();
    }

    void refresh() {
        KeepADBWarningState.observe(this);
        permissionPanel.setVisibility(KeepADB.hasPermission(this) ? View.GONE : View.VISIBLE);
        for (SettingsPage page : pages.values()) page.refresh();
        for (Map.Entry<Catalog.Topic, KeepADBValueRow> row : rows.entrySet()) {
            row.getValue().setValue(KeepADBSettingsCatalog.value(this, row.getKey()));
        }
    }
}
