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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.LinkedHashMap;
import java.util.Map;

import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/**
 * The settings (#1441): an overview with one row per topic of {@link KeepADBSettingsCatalog}, each
 * with its current value, and one {@link SettingsPage} behind each row. All pages live in this one
 * activity, so drafts, dialogs and the scroll container survive a change of page and a rotation.
 * {@link SettingsNavigation} decides which page is open and where Back leads.
 */
public class SettingsActivity extends Activity implements SettingsNavigation.Host {
    /**
     * #763: opens the Keep-Alive page at the force mode. Only a notification of an older version
     * still carries it.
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
    static final String EXTRA_ENTRY = SettingsNavigation.EXTRA_DESTINATION;
    /** The overview in {@link #currentTopic}; no topic has an empty ID. */
    private static final String OVERVIEW = "";

    /**
     * #672: flag for the language dialog showing at the time of a {@code recreate()} (rotation).
     * Every other dialog keeps its state in the class that shows it.
     */
    static final String STATE_LANGUAGE_SELECTION_SHOWING = "settings_language_selection_showing";

    private SettingsNavigation navigation;
    private KeepADBSettingsSearch search;
    private String currentTopic = OVERVIEW;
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
        setContentView(R.layout.activity_settings);
        // #324: keep header and content clear of the system bars and the keyboard under forced
        // edge-to-edge.
        KeepADBWindowInsets.apply(
                getWindow(),
                findViewById(R.id.header_bar),
                findViewById(R.id.settings_scroll_view));

        findViewById(R.id.btn_back).setOnClickListener(v -> {
            if (!goBack()) finish();
        });
        // #725: same eye as on the main view; refresh() redraws what it masks.
        KeepADBPrivacyToggle.bind(this, this::refresh);
        scrollView = findViewById(R.id.settings_scroll_view);
        title = findViewById(R.id.settings_title);
        overview = findViewById(R.id.settings_overview);
        permissionPanel = findViewById(R.id.settings_permission_panel);
        configureColumns();
        buildOverviewAndPages();

        search = new KeepADBSettingsSearch(this, KeepADBSettingsCatalog.CATALOG,
                findViewById(R.id.settings_groups), (entry, row) -> openEntry(entry.id, row));
        ((ViewGroup) findViewById(R.id.settings_search_container)).addView(search);

        // Before the framework restores the focus and the scroll position (#1336), which both need
        // the right page to be visible.
        if (savedInstanceState != null) {
            for (SettingsPage page : pages.values()) page.restore(savedInstanceState);
        }
        navigation = new SettingsNavigation(this, KeepADBSettingsCatalog.CATALOG, this);
        navigation.start(savedInstanceState);
        useUp(getIntent());
    }

    /** #1444: a notification reuses the open page, which stays the way back. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String before = currentTopic;
        boolean linked = SettingsNavigation.destination(intent) != null;
        navigation.onNewIntent(intent);
        boolean samePage = before.equals(currentTopic);
        // The header offers the language on every page, so any page can be under its dialog.
        if (!samePage || linked) page("appearance").onLeft();
        // A link to the open page: its destination must not stay under a dialog of that page.
        SettingsPage open = pages.get(currentTopic);
        if (samePage && linked && open != null) open.uncover(intent);
        useUp(intent);
    }

    /** A link is followed once. */
    private static void useUp(Intent intent) {
        intent.replaceExtras((Bundle) null);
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
                        v -> navigation.open(topic.id, v));
                row.setTag("topic:" + topic.id); // how Back and a rotation find it again
                panel.addView(row);
                rows.put(topic, row);
                SettingsPage page = KeepADBSettingsCatalog.createPage(this, container, topic);
                if (page != null) pages.put(topic.id, page);
            }
        }
    }

    private void configureColumns() {
        boolean wide = AdaptiveWidth.twoColumns(this);
        KeepADBContentColumnLayout columns = findViewById(R.id.settings_columns);
        columns.setUncapped(wide);
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wide) {
            ViewGroup pages = findViewById(R.id.settings_pages);
            overview.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams detail = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            detail.setMarginStart(KeepADBUiKit.dp(this, 16));
            pages.setLayoutParams(detail);
        }
    }

    /** Opens the page of a topic; the current page stays on the way back. */
    void openTopic(String topicId) {
        navigation.open(topicId, null);
    }

    /** Opens the page of a catalog entry at its control; an ID that no longer exists is ignored. */
    void openEntry(String entryId) {
        openEntry(entryId, null);
    }

    /** @param from the row that was used; Back focuses it again */
    void openEntry(String entryId, View from) {
        navigation.open(entryId, from);
    }

    /** One step back: to the page before, then out of the search. False when neither is left. */
    private boolean goBack() {
        if (navigation.back()) {
            refresh(); // not every page redraws the others when it changes something
            return true;
        }
        return currentTopic.equals(OVERVIEW) && search.clear();
    }

    @Override
    public void onBackPressed() {
        if (!goBack()) super.onBackPressed();
    }

    /** The ID of the visible topic, empty on the overview. */
    String currentTopic() {
        return currentTopic;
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

    @Override
    public void showPage(String topicId, Catalog.Entry target) {
        currentTopic = topicId == null ? OVERVIEW : topicId;
        overview.setVisibility(topicId == null || AdaptiveWidth.twoColumns(this) ? View.VISIBLE : View.GONE);
        title.setText(R.string.title_settings);
        for (Map.Entry<String, SettingsPage> entry : pages.entrySet()) {
            entry.getValue().setShown(entry.getKey().equals(topicId));
        }
        for (Catalog.Topic topic : rows.keySet()) {
            if (topic.id.equals(topicId)) title.setText(topic.titleRes);
        }
    }

    @Override
    public boolean hasPage(String topicId) {
        return pages.containsKey(topicId);
    }

    @Override
    public ScrollView scroller() {
        return scrollView;
    }

    /**
     * #763: the force mode is a group; the button that fits its state takes the focus. #904: while
     * the webhook URL is masked, the button that would show it does.
     */
    @Override
    public int anchor(Catalog.Entry entry) {
        if (entry.anchorId == R.id.settings_force_panel) {
            return KeepADBForceMode.isActive(this)
                    ? R.id.settings_force_end : R.id.settings_force_activate;
        }
        if (entry.anchorId == R.id.settings_webhook_url
                && !findViewById(R.id.settings_webhook_url).isShown()) {
            return findViewById(R.id.settings_webhook_url_show).isShown()
                    ? R.id.settings_webhook_url_show : R.id.settings_webhook_url_masked;
        }
        return entry.anchorId;
    }

    @Override
    public void showResetDialog() {
        diagnosticsPage().showReset();
    }

    @Override
    protected void onResume() {
        super.onResume();
        navigation.onResume();
        KeepADBPrivacyToggle.update(this);
        for (SettingsPage page : pages.values()) page.onResume();
        refresh();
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
        navigation.save(outState);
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
        search.refresh();
    }
}
