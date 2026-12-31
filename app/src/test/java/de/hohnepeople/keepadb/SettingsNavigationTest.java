package de.hohnepeople.keepadb;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;

import de.hohnepeople.keepadb.catalog.Catalog;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** #1444: destinations, the way back, and what survives a rotation or a resize. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, qualifiers = "w320dp-h480dp-port-mdpi")
public class SettingsNavigationTest {
    private static final int ROW = 200;
    private static final int SEARCH = R.id.settings_webhook_url;
    private static final int TOGGLE = R.id.settings_fixed_port_toggle;
    private static final int HIDDEN = R.id.settings_fixed_port_pair;
    private static final int INPUT = R.id.settings_fixed_port_port;

    private static Intent here(Context context) {
        return new Intent(context, Page.class);
    }

    private static final Catalog CATALOG = new Catalog(new Catalog.Group("group", 0,
            new Catalog.Topic("first", R.string.networks_title,
                    new Catalog.Entry("first.toggle", R.string.networks_title,
                            SettingsNavigationTest::here, TOGGLE),
                    new Catalog.Entry("first.hidden", R.string.networks_title,
                            SettingsNavigationTest::here, HIDDEN)),
            new Catalog.Topic("second", R.string.protection_title,
                    new Catalog.Entry("second.input", R.string.networks_title,
                            SettingsNavigationTest::here, INPUT),
                    new Catalog.Entry("second.elsewhere", R.string.networks_title,
                            ProtectionActivity::levelIntent, R.id.protection_level_panel)),
            new Catalog.Topic("diagnostics", 0,
                    new Catalog.Entry("diagnostics.reset", R.string.networks_title,
                            SettingsNavigationTest::here, R.id.settings_reset_app))));

    /** Overview and pages in one scroll view, the way the Settings screen shows them. */
    public static class Page extends Activity implements SettingsNavigation.Host {
        SettingsNavigation navigation;
        ScrollView scroll;
        final List<String> shown = new ArrayList<>();
        int clicks;
        int resets;

        @Override
        protected void onCreate(Bundle saved) {
            super.onCreate(saved);
            scroll = new ScrollView(this);
            scroll.setId(R.id.settings_scroll_view);
            setContentView(scroll);
            navigation = new SettingsNavigation(this, CATALOG, this);
            navigation.start(saved);
        }

        @Override
        protected void onNewIntent(Intent intent) {
            super.onNewIntent(intent);
            navigation.onNewIntent(intent);
        }

        @Override
        protected void onSaveInstanceState(Bundle out) {
            super.onSaveInstanceState(out);
            navigation.save(out);
        }

        @Override
        public void showPage(String topicId, Catalog.Entry target) {
            shown.add(topicId + (target == null ? "" : ">" + target.id));
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            // Text above wraps into fewer lines on a wide window.
            boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
            add(column, new View(this), wide ? ROW : 4 * ROW);
            if (topicId == null) {
                EditText search = new EditText(this);
                search.setId(SEARCH);
                add(column, search, ROW);
                for (String id : new String[]{"first", "second", "diagnostics"}) {
                    View row = new View(this);
                    row.setTag(id);
                    row.setFocusable(true);
                    row.setOnClickListener(v -> navigation.open(id, v));
                    add(column, row, ROW);
                }
            } else if (topicId.equals("first")) {
                Switch toggle = new Switch(this);
                toggle.setId(TOGGLE);
                toggle.setOnClickListener(v -> clicks++);
                add(column, toggle, ROW);
                View hidden = new View(this);
                hidden.setId(HIDDEN);
                hidden.setVisibility(View.GONE);
                add(column, hidden, ROW);
            } else if (topicId.equals("second")) {
                EditText input = new EditText(this);
                input.setId(INPUT);
                add(column, input, ROW);
            }
            add(column, new View(this), 10 * ROW);
            scroll.removeAllViews();
            scroll.addView(column);
        }

        private static void add(ViewGroup column, View view, int height) {
            column.addView(view, new LinearLayout.LayoutParams(-1, height));
        }

        @Override
        public ScrollView scroller() {
            return scroll;
        }

        @Override
        public void showResetDialog() {
            resets++;
        }

        String page() {
            return shown.get(shown.size() - 1);
        }
    }

    private static ActivityController<Page> launch(Intent intent) {
        ActivityController<Page> controller = Robolectric.buildActivity(Page.class, intent).setup();
        ShadowLooper.idleMainLooper();
        return controller;
    }

    private static ActivityController<Page> launch() {
        return launch(here(RuntimeEnvironment.getApplication()));
    }

    private static ActivityController<Page> launchAt(String id) {
        return launch(here(RuntimeEnvironment.getApplication())
                .putExtra(SettingsNavigation.EXTRA_DESTINATION, id));
    }

    private static void open(Page page, String id, View from) {
        page.navigation.open(id, from);
        ShadowLooper.idleMainLooper();
    }

    private static boolean back(Page page) {
        boolean handled = page.navigation.back();
        ShadowLooper.idleMainLooper();
        return handled;
    }

    /** A new instance from the saved state, like after a rotation or the end of the process. */
    private static ActivityController<Page> recreate(ActivityController<Page> old, String qualifiers) {
        Bundle state = new Bundle();
        Intent intent = old.get().getIntent();
        old.pause().stop().saveInstanceState(state).destroy();
        if (qualifiers != null) RuntimeEnvironment.setQualifiers(qualifiers);
        ActivityController<Page> next = Robolectric.buildActivity(Page.class, intent).setup(state);
        ShadowLooper.idleMainLooper();
        return next;
    }

    private static int top(Page page, View view) {
        android.graphics.Rect rect = new android.graphics.Rect();
        view.getDrawingRect(rect);
        page.scroll.offsetDescendantRectToMyCoords(view, rect);
        return rect.top - page.scroll.getScrollY();
    }

    // Entry points

    @Test
    public void aPlainStartShowsTheOverviewAndBackLeaves() {
        Page page = launch().get();
        assertEquals(List.of("null"), page.shown);
        assertFalse(back(page));
    }

    @Test
    public void aLinkShowsItsControlFocusedAndBackLeavesToTheOrigin() {
        Page page = launchAt("first.toggle").get();
        assertEquals("first>first.toggle", page.page());
        View toggle = page.findViewById(TOGGLE);
        assertEquals(0, top(page, toggle));
        assertTrue(toggle.isFocused());
        assertEquals(0, page.clicks);
        assertFalse(((Switch) toggle).isChecked());
        assertFalse("The origin is outside Settings", back(page));
    }

    @Test
    public void aLinkToAHiddenControlShowsTheTopOfItsPage() {
        Page page = launchAt("first.hidden").get();
        assertEquals("first>first.hidden", page.page());
        assertEquals(0, page.scroll.getScrollY());
    }

    @Test
    public void aLinkToATopicOpensItAndAnUnknownOneTheOverview() {
        assertEquals("second", launchAt("second").get().page());
        assertEquals("null", launchAt("gone.after_an_update").get().page());
    }

    @Test
    public void aLinkToAnotherScreenLeavesNoSettingsPageBehind() {
        Page page = launchAt("second.elsewhere").get();
        Intent started = shadowOf(page).getNextStartedActivity();
        assertEquals(ProtectionActivity.class.getName(), started.getComponent().getClassName());
        assertTrue(started.hasExtra(ProtectionActivity.EXTRA_FOCUS_LEVEL));
        assertEquals("second.elsewhere",
                started.getStringExtra(SettingsNavigation.EXTRA_DESTINATION));
        assertTrue(page.isFinishing());
    }

    @Test
    public void openingAnotherScreenFromSettingsKeepsThePage() {
        Page page = launch().get();
        open(page, "second.elsewhere", null);
        assertNotNull(shadowOf(page).getNextStartedActivity());
        assertFalse(page.isFinishing());
        assertEquals(List.of("null"), page.shown);
    }

    @Test
    public void theResetLinkShowsItsDialogOnce() {
        Intent intent = here(RuntimeEnvironment.getApplication())
                .putExtra(SettingsActivity.EXTRA_SHOW_RESET, true);
        ActivityController<Page> controller = launch(intent);
        assertEquals("diagnostics>diagnostics.reset", controller.get().page());
        assertEquals(1, controller.get().resets);
        assertEquals("The dialog restores itself", 0, recreate(controller, null).get().resets);
    }

    @Test
    public void aLinkIntoAnOpenPageKeepsThatPageAsTheWayBack() {
        ActivityController<Page> controller = launchAt("first");
        Page page = controller.get();
        page.scroll.scrollTo(0, 500);
        Intent link = here(page).putExtra(SettingsNavigation.EXTRA_DESTINATION, "second.input");
        controller.newIntent(link);
        ShadowLooper.idleMainLooper();
        assertTrue(page.findViewById(INPUT).isFocused());
        // The same link again, e.g. a second tap on the notification.
        controller.newIntent(link);
        ShadowLooper.idleMainLooper();
        assertTrue(back(page));
        assertEquals("first", page.page());
        assertEquals(500, page.scroll.getScrollY());
        assertFalse(back(page));
    }

    @Test
    public void returningToAnEarlierPageDoesNotListItTwice() {
        Page page = launch().get();
        open(page, "first", null);
        open(page, "second", null);
        open(page, "first", null);
        assertTrue(back(page));
        assertEquals("second", page.page());
        assertTrue(back(page));
        assertEquals("null", page.page());
        assertFalse(back(page));
    }

    // Back

    @Test
    public void backRestoresScrollPositionAndTheRowThatWasOpened() {
        Page page = launch().get();
        page.scroll.scrollTo(0, 700);
        View row = page.scroll.findViewWithTag("first");
        row.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("first", page.page());
        assertEquals("A page opens at its top", 0, page.scroll.getScrollY());
        assertTrue(back(page));
        assertEquals(700, page.scroll.getScrollY());
        assertTrue(page.scroll.findViewWithTag("first").isFocused());
    }

    @Test
    public void theScreenReaderHearsWhichPageOpened() {
        Page page = launch().get();
        open(page, "second", null);
        assertEquals(page.getString(R.string.protection_title),
                String.valueOf(page.scroll.getAccessibilityPaneTitle()));
        back(page);
        assertEquals(page.getString(R.string.action_settings),
                String.valueOf(page.scroll.getAccessibilityPaneTitle()));
    }

    // Rotation and resizing

    @Test
    public void rotationKeepsPageInputFocusAndTheWayBack() {
        ActivityController<Page> controller = launch();
        controller.get().scroll.scrollTo(0, 700);
        open(controller.get(), "second", controller.get().scroll.findViewWithTag("second"));
        EditText input = controller.get().findViewById(INPUT);
        input.requestFocus();
        input.setText("55");

        Page page = recreate(controller, null).get();
        assertEquals(List.of("second"), page.shown);
        input = page.findViewById(INPUT);
        assertEquals("55", input.getText().toString());
        assertTrue(input.isFocused());
        assertTrue(back(page));
        assertEquals(700, page.scroll.getScrollY());
        assertTrue(page.scroll.findViewWithTag("second").isFocused());
    }

    @Test
    public void rotationDoesNotFollowTheLinkAgain() {
        ActivityController<Page> controller = launchAt("first.toggle");
        controller.get().scroll.scrollTo(0, 100);
        Page page = recreate(controller, null).get();
        assertEquals(List.of("first"), page.shown);
        assertEquals(100, page.scroll.getScrollY());
        assertFalse(back(page));
    }

    @Test
    public void rotationKeepsTheFocusOnAControlThatALinkMadeFocusable() {
        Page page = recreate(launchAt("first.toggle"), null).get();
        assertTrue(page.findViewById(TOGGLE).isFocused());
    }

    @Test
    public void rotationBeforeTheFirstLayoutKeepsTheTarget() {
        ActivityController<Page> controller = Robolectric.buildActivity(Page.class,
                here(RuntimeEnvironment.getApplication())
                        .putExtra(SettingsNavigation.EXTRA_DESTINATION, "first.toggle")).create();
        Page page = recreate(controller.start().resume(), null).get();
        assertEquals("first>first.toggle", page.page());
        assertEquals(0, top(page, page.findViewById(TOGGLE)));
    }

    @Test
    public void resizingKeepsTheSameControlAtTheTop() {
        ActivityController<Page> controller = launchAt("first");
        Page page = controller.get();
        page.scroll.scrollTo(0, 4 * ROW + 30);
        assertEquals(-30, top(page, page.findViewById(TOGGLE)));
        page = recreate(controller, "w640dp-h360dp-land-mdpi").get();
        assertEquals(-30, top(page, page.findViewById(TOGGLE)));
        assertEquals(ROW + 30, page.scroll.getScrollY());
    }

    @Test
    public void navigatingNeverActivatesAControl() {
        ActivityController<Page> controller = launch();
        open(controller.get(), "first.toggle", null);
        assertEquals(0, controller.get().clicks);
        Page page = recreate(controller, null).get();
        assertEquals(0, page.clicks);
        assertFalse(((Switch) page.findViewById(TOGGLE)).isChecked());
    }

    // The real catalog

    @Test
    public void everyShippedLinkStillHasItsDestination() throws Exception {
        Map<String, String> expected = Map.ofEntries(
                Map.entry(SettingsActivity.EXTRA_FOCUS_FORCE, "keep_alive.force"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_NETWORK, "protection.level"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_NETWORK_CARD, "protection.current_network"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_DETAILS, "privacy.notifications"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_WEBHOOK, "webhook.switch"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_WEBHOOK_VPN_HINT, "webhook.vpn_battery"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_PRIVACY, "privacy"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_DIAGNOSTICS, "diagnostics"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_AUTOMATION, "automation.access"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_FIXED_PORT, "connection.fixed_port"),
                Map.entry(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, "connection.pairing_expiry"),
                Map.entry(SettingsActivity.EXTRA_SHOW_RESET, "diagnostics.reset"));
        List<String> topics = new ArrayList<>();
        KeepADBSettingsCatalog.CATALOG.groups.forEach(
                group -> group.topics.forEach(topic -> topics.add(topic.id)));
        for (Field field : SettingsActivity.class.getDeclaredFields()) {
            if (!field.getName().startsWith("EXTRA_")) continue;
            field.setAccessible(true);
            String extra = (String) field.get(null);
            // Only the catalog itself used it; its card held entries of several topics.
            if (extra.equals(SettingsActivity.EXTRA_FOCUS_MISC)) continue;
            // Carries the destination itself.
            if (extra.equals(SettingsActivity.EXTRA_ENTRY)) {
                assertEquals("privacy.app", SettingsNavigation.destination(
                        SettingsActivity.entryIntent(RuntimeEnvironment.getApplication(), "privacy.app")));
                continue;
            }
            String id = SettingsNavigation.destination(new Intent().putExtra(extra, true));
            assertEquals(extra, expected.get(extra), id);
            assertTrue(id, topics.contains(id) || KeepADBSettingsCatalog.CATALOG.entry(id) != null);
        }
        assertNull(SettingsNavigation.destination(new Intent()));
        assertEquals("An exact destination wins over the card", "connection.reset_key",
                SettingsNavigation.destination(new Intent()
                        .putExtra(SettingsActivity.EXTRA_FOCUS_PAIRING_TIMEOUT, true)
                        .putExtra(SettingsNavigation.EXTRA_DESTINATION, "connection.reset_key")));
    }

    @Test
    public void homeFocusesTheControlOfALinkOnceAndLeavesItUnused() {
        android.app.Application app = RuntimeEnvironment.getApplication();
        // Without the grant Home locks the switch.
        KeepADB.setGatewayForTesting(new KeepADBFakeSettingsGateway(false));
        shadowOf(app).grantPermissions(android.Manifest.permission.WRITE_SECURE_SETTINGS);
        Intent intent = new Intent(app, MainActivity.class)
                .putExtra(MainActivity.EXTRA_SKIP_ASSISTANT_ONCE, true)
                .putExtra(SettingsNavigation.EXTRA_DESTINATION, "connection.wifi_adb");
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, intent).setup();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.get().findViewById(R.id.toggle).isFocused());
        assertFalse(((Switch) controller.get().findViewById(R.id.toggle)).isChecked());
        assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
        controller.pause().stop().destroy();
        KeepADB.resetForTesting(app);
    }

    // Rows used before the page was laid out, and rows that lead to another screen

    /** A tap right after Back, before its position was applied, is the row the next Back focuses. */
    @Test
    public void aRowTappedBeforeTheLayoutIsTheOneBackFocuses() {
        Page page = launch().get();
        page.scroll.scrollTo(0, 800);
        open(page, "diagnostics", page.scroll.findViewWithTag("diagnostics"));
        assertTrue(page.navigation.back());
        page.scroll.findViewWithTag("first").performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("first", page.page());
        assertTrue(back(page));
        assertTrue(page.scroll.findViewWithTag("first").isFocused());
        assertEquals("the stored position stays", 800, page.scroll.getScrollY());
    }

    /** The process may end while the other screen is open; the search field still has the focus. */
    @Test
    public void theRowThatLedToAnotherScreenIsFocusedAfterARecreation() {
        ActivityController<Page> controller = launch();
        Page page = controller.get();
        page.scroll.scrollTo(0, 800);
        assertTrue(page.findViewById(SEARCH).requestFocus());
        open(page, "second.elsewhere", page.scroll.findViewWithTag("first"));
        assertNotNull(shadowOf(page).getNextStartedActivity());
        page = recreate(controller, null).get();
        assertTrue(page.scroll.findViewWithTag("first").isFocused());
        assertEquals(800, page.scroll.getScrollY());
    }
}
