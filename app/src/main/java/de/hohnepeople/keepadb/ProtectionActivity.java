package de.hohnepeople.keepadb;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import java.util.LinkedHashMap;
import java.util.Map;
import de.hohnepeople.keepadb.catalog.Catalog;
import de.hohnepeople.keepadb.ui.KeepADBUiKit;
import de.hohnepeople.keepadb.ui.KeepADBValueRow;

/**
 * #959: the Protection page, opened from the "Protection" row of {@link SettingsActivity}. It holds
 * what the collapsible Network card of Settings held, in the order the user reads it: the current
 * connection, the protection level (chosen right here, #959), the automatic behavior, the entry to
 * the Wi-Fi networks list and the detection in the background. The force mode is on the Keep-Alive
 * page since #1441.
 *
 * <p>Nothing is decided here. What each part shows and does is owned by the classes that owned it
 * before: {@link KeepADBNetworkCard} (connection, switches, networks entry, background access) and
 * {@link KeepADBProtectionLevelSection} (level). Whether a network is trusted still decides {@link KeepADBTrustedNetwork} alone.
 *
 * <p>Entry points land on a section through one of the {@code EXTRA_FOCUS_*} extras below; each is
 * consumed once. Their predecessors in {@link SettingsActivity} are forwarded here for
 * notifications that were posted by an older version and still carry them.
 */
public class ProtectionActivity extends Activity {
    /** #1186: one instance, so onPause() clears exactly what onResume() set. */
    private final Runnable refreshListener = this::refresh;
    /** #763: forwarded to the force mode on the Keep-Alive page (#1441), before anything is drawn. */
    public static final String EXTRA_FOCUS_FORCE = "focus_protection_force";
    /**
     * The protection level section, scrolled into view with the stored level focused (#801: the
     * Keep-Alive line of the home screen, the "all Wi-Fi networks" warning, the widget).
     */
    public static final String EXTRA_FOCUS_LEVEL = "focus_protection_level";

    private static final String STATE_CONSUMED_FOCUS = "protection_consumed_focus";
    private final java.util.ArrayList<String> consumedFocus = new java.util.ArrayList<>();

    static final String EXTRA_FROM_SETTINGS = "protection_from_settings";
    private static final String EXTRA_FROM_NETWORK_LIST = "protection_from_network_list";
    static final String EXTRA_LIST_QUERY = "protection_initial_list_query";
    private static final String NETWORKS_ENTRY = "protection.networks";
    private static final String PROTECTION_ROW = "topic:protection";
    private static final String STATE_LEVEL_FOCUS = "protection_level_focus";
    private static final String STATE_LIST_QUERY = "protection_list_query";
    private static final String STATE_LIST_ACCESSIBILITY = "list_accessibility";
    private String listAccessibility;
    private static final String STATE_LIST_SCROLL = "protection_list_scroll";
    private static final String STATE_LIST_FOCUS = "protection_list_focus";
    private final Map<Catalog.Topic, KeepADBValueRow> topicRows = new LinkedHashMap<>();
    private KeepADBSettingsSearch topicSearch;
    private ScrollView topicScroll;
    private static final String STATE_LIST_SELECTION = "protection_list_selection";
    private int[] listSelection;
    private String listQuery = "";
    private String listFocus;
    private int listScroll;
    private ScrollView scrollView;
    private KeepADBNetworkCard networkCard;
    private KeepADBProtectionLevelSection levelSection;

    /** Opens the page at its top. */
    static Intent intent(Context context) {
        return new Intent(context, ProtectionActivity.class);
    }

    /** Opens the page at the protection level section. */
    static Intent levelIntent(Context context) {
        return intent(context).putExtra(EXTRA_FOCUS_LEVEL, true);
    }

    static Intent levelIntentFromNetworkList(Context context) {
        return levelIntent(context).putExtra(EXTRA_FROM_NETWORK_LIST, true);
    }

    /** Opens the force mode. */
    static Intent forceIntent(Context context) {
        return intent(context).putExtra(EXTRA_FOCUS_FORCE, true);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(KeepADBTheme.wrapScreen(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getIntent().hasExtra(EXTRA_FOCUS_FORCE)) {
            // This page is gone right away, so the Settings below it count as the top and are reused.
            startActivity(SettingsActivity.entryIntent(this, "keep_alive.force").addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP));
            // Back then returns to where the user came from, not to this page.
            finish();
            return;
        }
        setContentView(R.layout.activity_protection);
        AdaptiveWidth.watchWindow(this);
        scrollView = findViewById(R.id.protection_scroll);
        if (savedInstanceState != null) {
            listAccessibility = savedInstanceState.getString(STATE_LIST_ACCESSIBILITY);
            listSelection = savedInstanceState.getIntArray(STATE_LIST_SELECTION);
            listQuery = savedInstanceState.getString(STATE_LIST_QUERY, "");
            listScroll = savedInstanceState.getInt(STATE_LIST_SCROLL);
            listFocus = savedInstanceState.getString(STATE_LIST_FOCUS);
        } else if (getIntent().hasExtra(EXTRA_LIST_QUERY)) {
            listQuery = getIntent().getStringExtra(EXTRA_LIST_QUERY);
        }
        View content = AdaptiveWidth.twoColumns(this) ? addTopicList() : scrollView;
        KeepADBWindowInsets.apply(getWindow(), findViewById(R.id.header_bar), content);

        findViewById(R.id.btn_back).setOnClickListener(v -> onBackPressed());
        // #725: same eye as on the main view; refresh() redraws the masked page.
        KeepADBPrivacyToggle.bind(this, this::refresh);

        levelSection = new KeepADBProtectionLevelSection(this, this::refresh);
        networkCard = new KeepADBNetworkCard(this, this::refresh, this::focusLevel);

        if (savedInstanceState != null) {
            java.util.ArrayList<String> restoredFocus =
                    savedInstanceState.getStringArrayList(STATE_CONSUMED_FOCUS);
            if (restoredFocus != null) consumedFocus.addAll(restoredFocus);
            // #672/#682: the page re-shows its own background-location dialog.
            networkCard.restore(savedInstanceState);
        }
        // The level extra has its own target, the card of the stored level.
        if (!getIntent().hasExtra(EXTRA_FOCUS_LEVEL)) {
            SettingsNavigation.reveal(this, KeepADBSettingsCatalog.CATALOG, savedInstanceState);
        }
    }

    @Override
    public void onBackPressed() {
        if (!TelevisionUi.isTelevision(this) || fromSettings()) {
            super.onBackPressed();
        } else if (fromNetworkList()) {
            // The existing network list already has the route back to its own origin.
            finish();
        } else {
            replaceWithSettings(new Intent(this, SettingsActivity.class)
                    .putExtra(SettingsNavigation.EXTRA_SOURCE_ROW, PROTECTION_ROW)
                    .putExtra(EXTRA_LIST_QUERY, ""));
        }
    }

    void openNetworks(String bssid) {
        if (!TelevisionUi.isTelevision(this)) {
            startActivity(NetworkListActivity.intent(this, bssid));
            return;
        }
        if (isFinishing()) return;
        if (fromNetworkList()) {
            if (bssid != null) {
                setResult(RESULT_OK, new Intent().putExtra(NetworkListActivity.EXTRA_FOCUS_BSSID, bssid));
            }
            finish();
        } else if (fromSettings()) {
            // Settings already holds the TV topic list and its focus underneath this page.
            startActivity(NetworkListActivity.intent(this, bssid));
            finish();
        } else {
            Intent destination = SettingsActivity.entryIntent(this, NETWORKS_ENTRY)
                    .putExtra(SettingsNavigation.EXTRA_SOURCE_ROW, PROTECTION_ROW)
                    .putExtra(EXTRA_LIST_QUERY, "");
            if (bssid != null) destination.putExtra(NetworkListActivity.EXTRA_FOCUS_BSSID, bssid);
            replaceWithSettings(destination);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        networkCard.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeepADBPrivacyToggle.update(this);
        // #763: finish an expired force mode before drawing, and redraw when it starts or ends.
        KeepADBForceMode.finishIfExpired(this);
        KeepADBForceMode.setStateListener(refreshListener);
        refresh();

        if (consumeFocus(EXTRA_FOCUS_LEVEL)) {
            focusLevel();
        }
    }

    @Override
    protected void onPause() {
        KeepADBForceMode.clearStateListener(refreshListener);
        super.onPause();
    }

    @Override
    protected void onStop() {
        networkCard.stop();
        super.onStop();
    }

    /**
     * #697: every permission result is handed to the network card; the card owns the request code
     * it asks for and acts only on that.
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        networkCard.onRequestPermissionsResult(requestCode);
        KeepADBWarningState.observe(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (topicSearch != null) {
            EditText field = topicSearch.findViewById(R.id.settings_search_field);
            listSelection = new int[]{field.getSelectionStart(), field.getSelectionEnd()};
            listQuery = field.getText().toString();
            listScroll = topicScroll.getScrollY();
            View focus = topicScroll.findFocus();
            listFocus = focus == field ? "field" : focus != null && focus.getTag() instanceof String
                    ? (String) focus.getTag() : null;
        }
        View focused = scrollView.findFocus();
        if (focused != null && focused.getParent() == findViewById(R.id.protection_level_options)) {
            outState.putInt(STATE_LEVEL_FOCUS, focused.getId());
        }
        outState.putString(STATE_LIST_ACCESSIBILITY, topicScroll == null
                ? listAccessibility : SettingsTopicList.accessibilityTarget(topicScroll));
        outState.putIntArray(STATE_LIST_SELECTION, listSelection);
        outState.putString(STATE_LIST_QUERY, listQuery);
        outState.putInt(STATE_LIST_SCROLL, listScroll);
        outState.putString(STATE_LIST_FOCUS, listFocus);
        outState.putStringArrayList(STATE_CONSUMED_FOCUS, new java.util.ArrayList<>(consumedFocus));
        networkCard.saveState(outState);
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        View focused = findViewById(state.getInt(STATE_LEVEL_FOCUS, View.NO_ID));
        if (focused != null) {
            // The window and the refreshed cards need to be attached before taking focus.
            focused.post(() -> {
                if (focused.isShown() && !isDestroyed()) focused.requestFocusFromTouch();
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (networkCard != null) networkCard.destroy(); // null after the forwarding in onCreate
        super.onDestroy();
    }

    void refresh() {
        KeepADBWarningState.observe(this);
        networkCard.refresh();
        levelSection.refresh();
        if (topicSearch != null) {
            SettingsTopicList.refresh(this, topicRows);
            topicSearch.refresh();
        }
    }

    /** Adds the shared list beside the existing page; the page keeps its own lifecycle. */
    private View addTopicList() {
        LinearLayout parent = (LinearLayout) scrollView.getParent();
        int index = parent.indexOfChild(scrollView);
        ViewGroup.LayoutParams original = scrollView.getLayoutParams();
        parent.removeView(scrollView);
        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        columns.setBaselineAligned(false);
        parent.addView(columns, index, original);

        topicScroll = new ScrollView(this);
        topicScroll.setId(R.id.settings_scroll_view);
        topicScroll.setFillViewport(true);
        LinearLayout list = new LinearLayout(this);
        list.setId(R.id.settings_overview);
        list.setOrientation(LinearLayout.VERTICAL);
        int padding = KeepADBUiKit.dp(this, 16);
        list.setPadding(padding, padding, padding, padding);
        LinearLayout groups = new LinearLayout(this);
        groups.setId(R.id.settings_groups);
        groups.setOrientation(LinearLayout.VERTICAL);
        SettingsTopicList.build(this, groups, topicRows, (topic, row) -> {
            if (!topic.id.equals("protection")) {
                openTopicDestination(SettingsActivity.entryIntent(this, topic.id), null);
            }
        });
        topicSearch = new KeepADBSettingsSearch(this, KeepADBSettingsCatalog.forScreen(this), groups,
                this::openListEntry);
        list.addView(topicSearch);
        list.addView(groups);
        topicScroll.addView(list);
        columns.addView(topicScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        columns.addView(scrollView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        EditText field = topicSearch.findViewById(R.id.settings_search_field);
        field.setText(listQuery);
        topicScroll.post(() -> {
            topicScroll.scrollTo(0, listScroll);
            View focus = "field".equals(listFocus) ? field
                    : listFocus == null ? null : topicScroll.findViewWithTag(listFocus);
            if (focus != null) focus.requestFocus();
            SettingsTopicList.restoreAccessibility(topicScroll, listAccessibility);
            if (listSelection != null && listSelection[0] >= 0 && listSelection[1] >= 0) {
                field.setSelection(Math.min(field.length(), listSelection[0]),
                        Math.min(field.length(), listSelection[1]));
            }
        });
        return columns;
    }

    private void openListEntry(Catalog.Entry entry, View row) {
        if (NETWORKS_ENTRY.equals(entry.id) && fromNetworkList() && TelevisionUi.isTelevision(this)) {
            openNetworks(null);
            return;
        }
        Intent destination = entry.page.intent(this);
        if (destination.getComponent() != null
                && getClass().getName().equals(destination.getComponent().getClassName())) {
            View target = findViewById(entry.anchorId);
            if (target != null && target.isShown()) {
                scrollTo(target);
                focusTarget(target);
            }
            return;
        }
        if (TelevisionUi.isTelevision(this)
                && (NETWORKS_ENTRY.equals(entry.id)
                    || !"protection".equals(KeepADBSettingsCatalog.CATALOG.topicOf(entry).id))) {
            // Settings keeps the result visible on Back from Wi-Fi networks or another topic.
            destination = SettingsActivity.entryIntent(this, entry.id);
        }
        destination.putExtra(SettingsNavigation.EXTRA_DESTINATION, entry.id);
        openTopicDestination(destination, (String) row.getTag());
    }

    private void openTopicDestination(Intent destination, String sourceRow) {
        boolean settings = destination.getComponent() != null
                && SettingsActivity.class.getName().equals(destination.getComponent().getClassName());
        if (settings) {
            EditText field = topicSearch.findViewById(R.id.settings_search_field);
            destination.putExtra(EXTRA_LIST_QUERY, field.getText().toString());
            if (TelevisionUi.isTelevision(this)) {
                destination.putExtra(SettingsNavigation.EXTRA_SOURCE_ROW, sourceRow);
            }
        }
        if (settings && (fromSettings() || TelevisionUi.isTelevision(this))) {
            replaceWithSettings(destination);
        } else {
            startActivity(destination);
        }
    }

    private boolean fromSettings() {
        return getIntent().getBooleanExtra(EXTRA_FROM_SETTINGS, false);
    }

    private boolean fromNetworkList() {
        return getIntent().getBooleanExtra(EXTRA_FROM_NETWORK_LIST, false);
    }

    private void replaceWithSettings(Intent destination) {
        // Reuse Settings if it stayed underneath this screen.
        startActivity(destination.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP));
        finish();
    }

    private boolean consumeFocus(String extra) {
        if (!getIntent().hasExtra(extra)) return false;
        getIntent().removeExtra(extra);
        if (consumedFocus.contains(extra)) return false;
        consumedFocus.add(extra);
        return true;
    }

    /**
     * #801/#959: brings the protection level section into view and puts the screen reader on the
     * card of the stored level. Also the way the background-location dialog's "Choose protection
     * level" button leads to the choice.
     */
    private void focusLevel() {
        View panel = levelSection.getPanel();
        if (panel == null) return;
        // The panel's heading stays in view; the stored level's card takes the focus without
        // scrolling the heading away.
        scrollTo(panel);
        focusTarget(levelSection.selectedCard());
    }

    private void scrollTo(View target) {
        scrollView.post(() -> {
            android.graphics.Rect rect = new android.graphics.Rect();
            target.getDrawingRect(rect);
            scrollView.offsetDescendantRectToMyCoords(target, rect);
            scrollView.smoothScrollTo(0, rect.top);
        });
    }

    private void focusTarget(View target) {
        if (target == null) return;
        target.post(() -> ReviewTargetFocus.request(target));
    }
}
